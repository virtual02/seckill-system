package com.example.seckill.util;

/**
 * Redis Key 统一命名规范，便于按业务域排查与清理
 */
public final class RedisKeys {
    private static final String PREFIX = "seckill:";

    private RedisKeys() {
    }

    public static String stock(Long activityId, Long skuId) {
        return PREFIX + "stock:" + activityId + ":" + skuId;
    }

    public static String initStock(Long activityId, Long skuId) {
        return PREFIX + "stock:init:" + activityId + ":" + skuId;
    }

    public static String bought(Long activityId, Long skuId) {
        return PREFIX + "bought:" + activityId + ":" + skuId;
    }

    public static String releaseFlag(String orderNo) {
        return PREFIX + "release:" + orderNo;
    }

    public static String rateLimitUser(Long activityId, Long skuId, String userId) {
        return PREFIX + "limit:user:" + activityId + ":" + skuId + ":" + userId;
    }

    public static String rateLimitSku(Long activityId, Long skuId) {
        return PREFIX + "limit:sku:" + activityId + ":" + skuId;
    }

    public static String skuCache(Long skuId) {
        return PREFIX + "cache:sku:" + skuId;
    }

    public static String warmupLock() {
        return PREFIX + "lock:warmup";
    }
}
