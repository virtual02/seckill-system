package com.example.seckill.service;

import com.example.seckill.domain.entity.SeckillRecord;
import com.example.seckill.domain.entity.SeckillSku;
import com.example.seckill.dto.OrderMessage;
import com.example.seckill.mapper.SeckillRecordMapper;
import com.example.seckill.mapper.SeckillSkuMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 本地消息表补偿任务：扫描 PENDING 流水重新投递 MQ，保证「Redis 预扣」与「订单落库」最终一致
 * 消费端基于流水 CAS 幂等，因此重投不会产生重复订单
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingRecordRetryJob {

    private final SeckillRecordMapper recordMapper;
    private final SeckillSkuMapper skuMapper;
    private final OrderQueue orderQueue;

    @Scheduled(fixedDelayString = "${seckill.retry-interval-ms:5000}")
    public void retryPendingRecords() {
        List<SeckillRecord> records = recordMapper.selectPendingRecords(100);
        LocalDateTime threshold = LocalDateTime.now().minusSeconds(5);
        for (SeckillRecord record : records) {
            if (record.getCreateTime() != null && record.getCreateTime().isAfter(threshold)) {
                continue;
            }
            SeckillSku sku = skuMapper.selectById(record.getSkuId());
            if (sku == null) {
                continue;
            }
            OrderMessage message = OrderMessage.builder()
                    .messageId(record.getMessageId())
                    .orderNo(record.getOrderNo())
                    .activityId(record.getActivityId())
                    .skuId(record.getSkuId())
                    .userId(record.getUserId())
                    .skuName(sku.getSkuName())
                    .amount(sku.getPrice())
                    .quantity(1)
                    .createTime(System.currentTimeMillis())
                    .build();
            try {
                orderQueue.publishOrder(message);
                log.info("补偿重发下单消息, orderNo={}", record.getOrderNo());
            } catch (Exception e) {
                log.warn("补偿重发失败，等待下轮重试, orderNo={}", record.getOrderNo(), e.getMessage());
            }
        }
    }
}
