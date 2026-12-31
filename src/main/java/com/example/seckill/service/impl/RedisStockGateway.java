package com.example.seckill.service.impl;

import com.example.seckill.domain.enums.SeckillCode;
import com.example.seckill.service.StockGateway;
import com.example.seckill.util.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

/**
 * 生产实现：Redis Lua 脚本原子预扣库存
 *
 * 为什么必须用 Lua？
 *   若拆成 GET 库存 -> 判断 -> DECR 三步，高并发下多个线程会同时读到 stock=1，
 *   导致扣成负数（超卖）。Lua 在 Redis 单线程中一次性执行，天然串行且无锁竞争。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "seckill.stock.backend", havingValue = "redis", matchIfMissing = true)
public class RedisStockGateway implements StockGateway {

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<Long> seckillScript;
    private final DefaultRedisScript<Long> releaseStockScript;

    @Override
    public SeckillCode tryDeduct(Long activityId, Long skuId, String userId,
                                 LocalDateTime startTime, LocalDateTime endTime) {
        List<String> keys = Arrays.asList(
                RedisKeys.stock(activityId, skuId),
                RedisKeys.bought(activityId, skuId));

        long now = System.currentTimeMillis() / 1000;
        long start = startTime.atZone(ZoneId.systemDefault()).toEpochSecond();
        long end = endTime.atZone(ZoneId.systemDefault()).toEpochSecond();

        Long result = redisTemplate.execute(seckillScript, keys,
                userId, String.valueOf(now), String.valueOf(start), String.valueOf(end));
        return SeckillCode.of(result == null ? -3 : result.intValue());
    }

    @Override
    public boolean release(Long activityId, Long skuId, String userId, String orderNo, int quantity) {
        List<String> keys = Arrays.asList(
                RedisKeys.stock(activityId, skuId),
                RedisKeys.initStock(activityId, skuId),
                RedisKeys.bought(activityId, skuId),
                RedisKeys.releaseFlag(orderNo));
        Long result = redisTemplate.execute(releaseStockScript, keys, userId, String.valueOf(quantity));
        return result != null && result == 1L;
    }

    @Override
    public int getAvailableStock(Long activityId, Long skuId) {
        String value = redisTemplate.opsForValue().get(RedisKeys.stock(activityId, skuId));
        return value == null ? 0 : Integer.parseInt(value);
    }
}
