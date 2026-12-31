package com.example.seckill.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 秒杀业务可配置参数
 */
@Data
@Component
@ConfigurationProperties(prefix = "seckill")
public class SeckillProperties {
    private Stock stock = new Stock();
    private Mq mq = new Mq();
    private RateLimit rateLimit = new RateLimit();
    private long orderTimeoutSeconds = 900;
    private long localCacheTtlMs = 30000;
    private long retryIntervalMs = 5000;

    @Data
    public static class Stock {
        private String backend = "redis";
    }

    @Data
    public static class Mq {
        private String backend = "memory";
        private int memoryConsumers = 4;
        private int memoryQueueCapacity = 20000;
    }

    @Data
    public static class RateLimit {
        private boolean enabled = true;
        private long userWindowMs = 1000;
        private int userMaxRequests = 20;
        private long skuWindowMs = 1000;
        private int skuMaxRequests = 2000;
    }
}
