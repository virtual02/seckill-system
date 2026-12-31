package com.example.seckill.service;

import com.example.seckill.common.BizException;
import com.example.seckill.common.ErrorCode;
import com.example.seckill.config.SeckillProperties;
import com.example.seckill.domain.entity.SeckillOrder;
import com.example.seckill.domain.entity.SeckillSku;
import com.example.seckill.domain.enums.OrderStatus;
import com.example.seckill.domain.enums.RecordStatus;
import com.example.seckill.dto.OrderMessage;
import com.example.seckill.mapper.SeckillOrderMapper;
import com.example.seckill.mapper.SeckillRecordMapper;
import com.example.seckill.mapper.SeckillSkuMapper;
import com.example.seckill.metrics.SeckillMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;

/**
 * 订单服务：消息消费端幂等落单 + 超时关单与库存回补
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final SeckillSkuMapper skuMapper;
    private final SeckillOrderMapper orderMapper;
    private final SeckillRecordMapper recordMapper;
    private final StockGateway stockGateway;
    private final CacheService cacheService;
    private final OrderQueue orderQueue;
    private final SeckillProperties properties;
    private final SeckillMetrics metrics;

    /**
     * 幂等创建订单：
     *   1. 流水 CAS (status 0 -> 1) 抢占消费资格，重复消息直接跳过
     *   2. 条件更新扣减 DB 库存（stock >= quantity），最后一道防超卖防线
     *   3. 插入订单（唯一索引兜底）
     *   4. 事务提交后调度超时关单
     */
    @Transactional(rollbackFor = Exception.class)
    public void createOrder(OrderMessage message) {
        int claimed = recordMapper.markProcessed(
                message.getActivityId(), message.getSkuId(), message.getUserId());
        if (claimed == 0) {
            log.debug("重复下单消息已幂等跳过, orderNo={}", message.getOrderNo());
            return;
        }

        SeckillSku sku = skuMapper.selectById(message.getSkuId());
        if (sku == null) {
            throw new BizException(ErrorCode.SKU_NOT_FOUND);
        }
        int deducted = skuMapper.deductStock(message.getSkuId(), message.getQuantity());
        if (deducted != 1) {
            throw new BizException(ErrorCode.ORDER_CREATE_FAILED, "数据库库存不足，订单创建失败");
        }

        SeckillOrder order = new SeckillOrder();
        order.setOrderNo(message.getOrderNo());
        order.setActivityId(message.getActivityId());
        order.setSkuId(message.getSkuId());
        order.setUserId(message.getUserId());
        order.setQuantity(message.getQuantity());
        order.setAmount(sku.getPrice());
        order.setStatus(OrderStatus.PENDING_PAY.getCode());
        order.setExpireTime(LocalDateTime.now().plusSeconds(properties.getOrderTimeoutSeconds()));
        orderMapper.insert(order);

        metrics.getOrdersCreated().incrementAndGet();
        log.info("订单创建成功, orderNo={}, amount={}", message.getOrderNo(), order.getAmount());

        // 事务提交后再调度超时关单，避免消息先于订单落库
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                orderQueue.scheduleTimeout(message, properties.getOrderTimeoutSeconds());
            }
        });
    }

    /**
     * 超时关单：CAS 关闭待支付订单 -> 回补 DB 库存 -> 幂等回补 Redis 库存与购买资格
     */
    @Transactional(rollbackFor = Exception.class)
    public void closeExpiredOrder(OrderMessage message) {
        int closed = orderMapper.closeOrderIfPending(
                message.getOrderNo(), OrderStatus.EXPIRED.getCode());
        if (closed == 0) {
            return;
        }
        skuMapper.restoreStock(message.getSkuId(), message.getQuantity());
        recordMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.example.seckill.domain.entity.SeckillRecord>()
                .eq(com.example.seckill.domain.entity.SeckillRecord::getOrderNo, message.getOrderNo())
                .eq(com.example.seckill.domain.entity.SeckillRecord::getStatus, RecordStatus.PROCESSED.getCode()));
        stockGateway.release(message.getActivityId(), message.getSkuId(),
                message.getUserId(), message.getOrderNo(), message.getQuantity());
        cacheService.invalidate(message.getSkuId());
        metrics.getOrdersExpired().incrementAndGet();
        log.info("订单超时已关闭并回补库存, orderNo={}", message.getOrderNo());
    }

    /**
     * 支付成功：状态机 CAS 0 -> 1
     */
    public void payOrder(String orderNo) {
        int updated = orderMapper.payOrder(orderNo);
        if (updated == 0) {
            throw new BizException(ErrorCode.ORDER_NOT_FOUND, "订单不存在或已关闭");
        }
        log.info("订单支付成功, orderNo={}", orderNo);
    }

    public SeckillOrder getByOrderNo(String orderNo) {
        return orderMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SeckillOrder>()
                .eq(SeckillOrder::getOrderNo, orderNo));
    }
}
