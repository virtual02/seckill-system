package com.example.seckill.config;

import com.example.seckill.service.CacheService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * 一级本地缓存（Caffeine）：承接热点商品详情，抗住 Redis 读压力
 * 使用「逻辑过期」而非固定 TTL，彻底避免热点 key 过期瞬间的缓存击穿
 */
@Configuration
public class CacheConfig {

    @Bean
    public Cache<Long, CacheService.CacheWrapper> localGoodsCache(SeckillProperties properties) {
        return Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(properties.getLocalCacheTtlMs() * 2, TimeUnit.MILLISECONDS)
                .build();
    }
}
