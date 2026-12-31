package com.example.seckill.config;

import com.example.seckill.domain.entity.SeckillActivity;
import com.example.seckill.domain.entity.SeckillSku;
import com.example.seckill.mapper.SeckillActivityMapper;
import com.example.seckill.mapper.SeckillSkuMapper;
import com.example.seckill.util.RedisKeys;
import lombok.RequiredArgsConstructor;

import javax.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 库存预热：系统启动/活动开始前把 DB 库存同步到 Redis，避免瞬时流量直接打穿数据库
 * 采用 SETNX，多实例部署或重启时不会覆盖已扣减的库存状态
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CacheWarmupRunner implements ApplicationRunner {

    private final StringRedisTemplate redisTemplate;
    private final SeckillActivityMapper activityMapper;
    private final SeckillSkuMapper skuMapper;

    /**
     * 在 Tomcat 开始接收请求前完成预热，避免启动瞬间读到「库存未初始化」
     */
    @PostConstruct
    public void init() {
        run(null);
    }

    @Override
    public void run(ApplicationArguments args) {
        Boolean locked = redisTemplate.opsForValue()
                .setIfAbsent(RedisKeys.warmupLock(), "1", 30, TimeUnit.SECONDS);
        if (!Boolean.TRUE.equals(locked)) {
            log.info("其他实例正在执行库存预热，跳过");
            return;
        }
        try {
            List<SeckillActivity> activities = activityMapper.selectList(null);
            int count = 0;
            for (SeckillActivity activity : activities) {
                List<SeckillSku> skus = skuMapper.selectList(
                        new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SeckillSku>()
                                .eq(SeckillSku::getActivityId, activity.getId()));
                for (SeckillSku sku : skus) {
                    warmup(sku.getActivityId(), sku.getId(), sku.getStock(), sku.getTotalStock());
                    count++;
                }
            }
            log.info("库存预热完成，共预热 {} 个 SKU", count);
        } finally {
            redisTemplate.delete(RedisKeys.warmupLock());
        }
    }

    public void warmup(Long activityId, Long skuId, int stock, int totalStock) {
        redisTemplate.opsForValue().setIfAbsent(RedisKeys.stock(activityId, skuId), String.valueOf(stock));
        redisTemplate.opsForValue().setIfAbsent(RedisKeys.initStock(activityId, skuId), String.valueOf(totalStock));
    }
}
