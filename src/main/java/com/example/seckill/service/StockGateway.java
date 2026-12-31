package com.example.seckill.service;

import com.example.seckill.domain.enums.SeckillCode;

import java.time.LocalDateTime;

/**
 * 库存预扣网关：隔离 Redis Lua 原子实现与内存实现，便于测试与降级
 */
public interface StockGateway {

    /**
     * 原子预扣库存并校验活动时间、一人一单
     */
    SeckillCode tryDeduct(Long activityId, Long skuId, String userId, LocalDateTime startTime, LocalDateTime endTime);

    /**
     * 幂等回补库存（超时关单时调用）
     */
    boolean release(Long activityId, Long skuId, String userId, String orderNo, int quantity);

    /**
     * 查询 Redis 剩余库存
     */
    int getAvailableStock(Long activityId, Long skuId);
}
