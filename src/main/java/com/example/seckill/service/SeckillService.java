package com.example.seckill.service;

import org.springframework.dao.DataIntegrityViolationException;
import com.example.seckill.common.BizException;
import com.example.seckill.common.ErrorCode;
import com.example.seckill.config.SeckillProperties;
import com.example.seckill.domain.entity.SeckillRecord;
import com.example.seckill.domain.enums.RecordStatus;
import com.example.seckill.domain.enums.SeckillCode;
import com.example.seckill.dto.GoodsVO;
import com.example.seckill.dto.OrderMessage;
import com.example.seckill.dto.SeckillRequest;
import com.example.seckill.dto.SeckillResultDTO;
import com.example.seckill.mapper.SeckillRecordMapper;
import com.example.seckill.metrics.SeckillMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 秒杀核心编排：限流 -> 多级缓存 -> Redis Lua 原子预扣 -> 本地消息表 -> MQ 异步下单
 *
 * 关键设计：只把「扣库存」这一真正争抢资源的动作放在同步链路，
 * 订单落库、库存 DB 扣减、超时关单全部异步化，从而把同步 RT 压到毫秒级。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SeckillService {

    private static final DateTimeFormatter ORDER_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private final AtomicLong sequence = new AtomicLong(0);

    private final StockGateway stockGateway;
    private final RateLimiterService rateLimiterService;
    private final CacheService cacheService;
    private final SeckillRecordMapper recordMapper;
    private final OrderQueue orderQueue;
    private final SeckillProperties properties;
    private final SeckillMetrics metrics;

    public SeckillResultDTO seckill(SeckillRequest request) {
        long start = System.nanoTime();
        metrics.getTotalRequests().incrementAndGet();

        // 1. 分布式滑动窗口限流（商品维度 + 用户维度）
        if (!rateLimiterService.allow(request)) {
            metrics.getRateLimited().incrementAndGet();
            throw new BizException(ErrorCode.RATE_LIMITED);
        }

        // 2. 读取活动与商品信息（Caffeine + Redis 二级缓存，防空/防击穿/防雪崩）
        GoodsVO goods = cacheService.getGoods(request.getSkuId());
        if (goods == null || !goods.getActivityId().equals(request.getActivityId())) {
            throw new BizException(ErrorCode.SKU_NOT_FOUND);
        }
        if (goods.getEndTime().isBefore(LocalDateTime.now())) {
            throw new BizException(ErrorCode.ACTIVITY_ENDED);
        }

        // 3. Redis Lua 原子预扣：库存 + 活动时间 + 一人一单一次判定，杜绝超卖与超买
        SeckillCode code = stockGateway.tryDeduct(
                request.getActivityId(), request.getSkuId(), request.getUserId(),
                goods.getStartTime(), goods.getEndTime());
        if (code != SeckillCode.SUCCESS) {
            metrics.recordReject(code);
            throw new BizException(code.getErrorCode());
        }

        // 4. 落本地消息表：唯一索引兜底「一人一单」，并为 MQ 失败提供补偿依据
        String orderNo = generateOrderNo();
        String messageId = UUID.randomUUID().toString().replace("-", "");
        SeckillRecord record = new SeckillRecord();
        record.setActivityId(request.getActivityId());
        record.setSkuId(request.getSkuId());
        record.setUserId(request.getUserId());
        record.setOrderNo(orderNo);
        record.setStatus(RecordStatus.PENDING.getCode());
        record.setMessageId(messageId);
        try {
            recordMapper.insert(record);
        } catch (DataIntegrityViolationException e) {
            // 数据库唯一索引兜底命中：回滚 Redis 预扣，保证缓存与 DB 一致
            stockGateway.release(request.getActivityId(), request.getSkuId(),
                    request.getUserId(), orderNo, 1);
            metrics.recordReject(SeckillCode.DUPLICATE);
            throw new BizException(ErrorCode.DUPLICATE_PURCHASE);
        }

        // 5. 异步投递 MQ 削峰；投递失败不回滚，由补偿任务保证最终一致性
        OrderMessage message = OrderMessage.builder()
                .messageId(messageId)
                .orderNo(orderNo)
                .activityId(request.getActivityId())
                .skuId(request.getSkuId())
                .userId(request.getUserId())
                .skuName(goods.getSkuName())
                .amount(goods.getPrice())
                .quantity(1)
                .createTime(System.currentTimeMillis())
                .build();
        try {
            orderQueue.publishOrder(message);
        } catch (Exception e) {
            metrics.getMqFailed().incrementAndGet();
            log.error("MQ投递失败，等待补偿任务重发, orderNo={}", orderNo, e);
        }

        metrics.getAcceptedRequests().incrementAndGet();
        long costMs = (System.nanoTime() - start) / 1_000_000;
        log.info("秒杀预扣成功 orderNo={} skuId={} userId={} costMs={}", orderNo, request.getSkuId(), request.getUserId(), costMs);
        return SeckillResultDTO.builder()
                .orderNo(orderNo)
                .activityId(request.getActivityId())
                .skuId(request.getSkuId())
                .userId(request.getUserId())
                .status("QUEUED")
                .message("抢购成功，订单异步处理中")
                .build();
    }

    private String generateOrderNo() {
        return "SK" + LocalDateTime.now().format(ORDER_TIME)
                + String.format("%04d", sequence.getAndIncrement() % 10000)
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}
