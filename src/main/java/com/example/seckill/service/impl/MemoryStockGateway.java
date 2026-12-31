package com.example.seckill.service.impl;

import com.example.seckill.domain.entity.SeckillSku;
import com.example.seckill.domain.enums.SeckillCode;
import com.example.seckill.mapper.SeckillSkuMapper;
import com.example.seckill.service.StockGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存实现：与 RedisStockGateway 等价的原子语义（单 JVM 内 synchronized 保证串行）
 * 用于无 Redis 环境运行与纯单元测试，生产环境使用 redis backend
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "seckill.stock.backend", havingValue = "memory")
public class MemoryStockGateway implements StockGateway {

    private final SeckillSkuMapper skuMapper;
    private final Map<String, StockState> states = new ConcurrentHashMap<>();

    @Override
    public SeckillCode tryDeduct(Long activityId, Long skuId, String userId,
                                 LocalDateTime startTime, LocalDateTime endTime) {
        StockState state = states.computeIfAbsent(key(activityId, skuId), k -> loadFromDb(activityId, skuId));
        long now = System.currentTimeMillis() / 1000;
        synchronized (state) {
            if (now < startTime.atZone(ZoneId.systemDefault()).toEpochSecond()
                    || now > endTime.atZone(ZoneId.systemDefault()).toEpochSecond()) {
                return SeckillCode.OUT_OF_WINDOW;
            }
            if (state.bought.contains(userId)) {
                return SeckillCode.DUPLICATE;
            }
            if (state.stock <= 0) {
                return SeckillCode.SOLD_OUT;
            }
            state.stock--;
            state.bought.add(userId);
            return SeckillCode.SUCCESS;
        }
    }

    @Override
    public boolean release(Long activityId, Long skuId, String userId, String orderNo, int quantity) {
        StockState state = states.get(key(activityId, skuId));
        if (state == null) {
            return false;
        }
        synchronized (state) {
            if (!state.releasedOrders.add(orderNo)) {
                return false;
            }
            if (state.stock + quantity <= state.initStock) {
                state.stock += quantity;
            }
            state.bought.remove(userId);
            return true;
        }
    }

    @Override
    public int getAvailableStock(Long activityId, Long skuId) {
        StockState state = states.get(key(activityId, skuId));
        return state == null ? 0 : state.stock;
    }

    public void reset(Long activityId, Long skuId, int stock) {
        StockState state = new StockState(stock, stock);
        states.put(key(activityId, skuId), state);
    }

    private StockState loadFromDb(Long activityId, Long skuId) {
        SeckillSku sku = skuMapper.selectById(skuId);
        if (sku == null) {
            return new StockState(0, 0);
        }
        return new StockState(sku.getStock(), sku.getTotalStock());
    }

    private String key(Long activityId, Long skuId) {
        return activityId + ":" + skuId;
    }

    private static class StockState {
        private int stock;
        private final int initStock;
        private final Set<String> bought = new HashSet<>();
        private final Set<String> releasedOrders = new HashSet<>();

        private StockState(int stock, int initStock) {
            this.stock = stock;
            this.initStock = initStock;
        }
    }
}
