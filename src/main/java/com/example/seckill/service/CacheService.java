package com.example.seckill.service;

import com.example.seckill.config.SeckillProperties;
import com.example.seckill.domain.entity.SeckillActivity;
import com.example.seckill.domain.entity.SeckillSku;
import com.example.seckill.dto.GoodsVO;
import com.example.seckill.mapper.SeckillActivityMapper;
import com.example.seckill.mapper.SeckillSkuMapper;
import com.example.seckill.util.RedisKeys;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

/**
 * 多级缓存：Caffeine(L1) + Redis(L2) + DB
 *
 * 三大缓存问题解决策略：
 *   1. 穿透：DB 不存在时缓存空值（短 TTL）并拦截非法 skuId
 *   2. 击穿：缓存值携带「逻辑过期时间」，过期时仅一个线程通过 SETNX 重建，其余线程返回旧值
 *   3. 雪崩：Redis 过期时间叠加随机抖动，避免批量同时失效
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CacheService {

    private final Cache<Long, CacheWrapper> localGoodsCache;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final SeckillProperties properties;
    private final SeckillSkuMapper skuMapper;
    private final SeckillActivityMapper activityMapper;

    private static final String NULL_PLACEHOLDER = "NULL";
    private static final long LOGICAL_TTL_MS = 30_000;
    private static final long REBUILD_LOCK_SECONDS = 5;

    public GoodsVO getGoods(Long skuId) {
        CacheWrapper local = localGoodsCache.getIfPresent(skuId);
        if (local != null) {
            if (!local.isExpired()) {
                return local.data;
            }
            return rebuild(skuId, local);
        }

        String json = redisTemplate.opsForValue().get(RedisKeys.skuCache(skuId));
        if (NULL_PLACEHOLDER.equals(json)) {
            return null;
        }
        if (json != null) {
            CacheWrapper wrapper = parse(json);
            if (wrapper != null) {
                localGoodsCache.put(skuId, wrapper);
                return wrapper.isExpired() ? rebuild(skuId, wrapper) : wrapper.data;
            }
        }
        return rebuild(skuId, null);
    }

    public void invalidate(Long skuId) {
        localGoodsCache.invalidate(skuId);
        redisTemplate.delete(RedisKeys.skuCache(skuId));
    }

    private GoodsVO rebuild(Long skuId, CacheWrapper stale) {
        Boolean locked = redisTemplate.opsForValue()
                .setIfAbsent(RedisKeys.skuCache(skuId) + ":lock", "1", REBUILD_LOCK_SECONDS, TimeUnit.SECONDS);
        if (!Boolean.TRUE.equals(locked)) {
            // 已有旧值（逻辑过期）：直接返回旧值，避免热点 key 击穿时所有线程回源 DB
            if (stale != null) {
                return stale.data;
            }
            // 冷启动缓存未命中：短暂等待持锁线程重建，避免并发首屏误判商品不存在
            for (int i = 0; i < 30; i++) {
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                String cached = redisTemplate.opsForValue().get(RedisKeys.skuCache(skuId));
                if (cached != null && !NULL_PLACEHOLDER.equals(cached)) {
                    CacheWrapper wrapper = parse(cached);
                    if (wrapper != null) {
                        localGoodsCache.put(skuId, wrapper);
                        return wrapper.data;
                    }
                }
            }
            return loadFromDb(skuId);
        }
        try {
            GoodsVO goods = loadFromDb(skuId);
            if (goods == null) {
                redisTemplate.opsForValue().set(RedisKeys.skuCache(skuId), NULL_PLACEHOLDER, 60, TimeUnit.SECONDS);
                return null;
            }
            CacheWrapper fresh = new CacheWrapper(goods, System.currentTimeMillis() + LOGICAL_TTL_MS);
            String json = toJson(fresh);
            long ttl = LOGICAL_TTL_MS / 1000 + (long) (Math.random() * 120);
            redisTemplate.opsForValue().set(RedisKeys.skuCache(skuId), json, ttl, TimeUnit.SECONDS);
            localGoodsCache.put(skuId, fresh);
            return goods;
        } finally {
            redisTemplate.delete(RedisKeys.skuCache(skuId) + ":lock");
        }
    }

    private GoodsVO loadFromDb(Long skuId) {
        SeckillSku sku = skuMapper.selectById(skuId);
        if (sku == null) {
            return null;
        }
        SeckillActivity activity = activityMapper.selectById(sku.getActivityId());
        if (activity == null) {
            return null;
        }
        return GoodsVO.builder()
                .skuId(sku.getId())
                .activityId(sku.getActivityId())
                .activityName(activity.getActivityName())
                .skuCode(sku.getSkuCode())
                .skuName(sku.getSkuName())
                .price(sku.getPrice())
                .originalPrice(sku.getOriginalPrice())
                .totalStock(sku.getTotalStock())
                .stock(sku.getStock())
                .startTime(activity.getStartTime())
                .endTime(activity.getEndTime())
                .build();
    }

    private String toJson(CacheWrapper wrapper) {
        try {
            return objectMapper.writeValueAsString(wrapper);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("缓存序列化失败", e);
        }
    }

    private CacheWrapper parse(String json) {
        try {
            return objectMapper.readValue(json, CacheWrapper.class);
        } catch (JsonProcessingException e) {
            log.warn("缓存反序列化失败，触发重建: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 逻辑过期包装：不依赖物理 TTL 控制失效，从而彻底规避热点 key 过期击穿
     */
    public static class CacheWrapper {
        public GoodsVO data;
        public long logicExpireAt;

        public CacheWrapper() {
        }

        public CacheWrapper(GoodsVO data, long logicExpireAt) {
            this.data = data;
            this.logicExpireAt = logicExpireAt;
        }

        public boolean isExpired() {
            return System.currentTimeMillis() >= logicExpireAt;
        }
    }
}
