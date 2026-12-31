package com.example.seckill.service;

import com.example.seckill.config.SeckillProperties;
import com.example.seckill.dto.SeckillRequest;
import com.example.seckill.util.RedisKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.UUID;

/**
 * 分布式滑动窗口限流：用户维度防刷 + 商品维度削峰保护
 * 基于 Redis ZSET + Lua，原子完成「清理过期窗口 -> 统计 -> 放行」，无临界区竞态
 */
@Service
@RequiredArgsConstructor
public class RateLimiterService {

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<Long> rateLimitScript;
    private final SeckillProperties properties;

    public boolean allow(SeckillRequest request) {
        SeckillProperties.RateLimit config = properties.getRateLimit();
        if (!config.isEnabled()) {
            return true;
        }
        long now = System.currentTimeMillis();
        String member = UUID.randomUUID().toString();

        // 商品维度：保护热点 SKU 不会被瞬时洪峰打垮
        boolean skuAllowed = pass(RedisKeys.rateLimitSku(request.getActivityId(), request.getSkuId()),
                now, config.getSkuWindowMs(), config.getSkuMaxRequests(), member);
        if (!skuAllowed) {
            return false;
        }
        // 用户维度：拦截脚本刷单
        return pass(RedisKeys.rateLimitUser(request.getActivityId(), request.getSkuId(), request.getUserId()),
                now, config.getUserWindowMs(), config.getUserMaxRequests(), member);
    }

    private boolean pass(String key, long now, long windowMs, int maxRequests, String member) {
        Long result = redisTemplate.execute(rateLimitScript, Collections.singletonList(key),
                String.valueOf(now), String.valueOf(windowMs), String.valueOf(maxRequests), member);
        return result != null && result == 1L;
    }
}
