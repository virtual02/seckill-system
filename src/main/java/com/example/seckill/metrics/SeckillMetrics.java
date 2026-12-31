package com.example.seckill.metrics;

import com.example.seckill.domain.enums.SeckillCode;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.Getter;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 秒杀业务指标：同时暴露到 Actuator/Prometheus 与内部监控接口
 * 压测时可直观看到「请求数 / 成功数 / 售罄数 / 限流数 / 重复购买数」的完整漏斗
 */
@Component
public class SeckillMetrics {

    @Getter private final AtomicLong totalRequests = new AtomicLong();
    @Getter private final AtomicLong acceptedRequests = new AtomicLong();
    @Getter private final AtomicLong rateLimited = new AtomicLong();
    @Getter private final AtomicLong soldOut = new AtomicLong();
    @Getter private final AtomicLong duplicatePurchase = new AtomicLong();
    @Getter private final AtomicLong mqFailed = new AtomicLong();
    @Getter private final AtomicLong ordersCreated = new AtomicLong();
    @Getter private final AtomicLong ordersExpired = new AtomicLong();

    private final MeterRegistry meterRegistry;

    public SeckillMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @PostConstruct
    public void registerGauges() {
        register("seckill.requests.total", totalRequests);
        register("seckill.requests.accepted", acceptedRequests);
        register("seckill.requests.rate_limited", rateLimited);
        register("seckill.requests.sold_out", soldOut);
        register("seckill.requests.duplicate", duplicatePurchase);
        register("seckill.mq.failed", mqFailed);
        register("seckill.orders.created", ordersCreated);
        register("seckill.orders.expired", ordersExpired);
    }

    private void register(String name, AtomicLong counter) {
        meterRegistry.gauge(name, counter, AtomicLong::get);
    }

    public void recordReject(SeckillCode code) {
        switch (code) {
            case SOLD_OUT:
                soldOut.incrementAndGet();
                break;
            case DUPLICATE:
                duplicatePurchase.incrementAndGet();
                break;
            default:
                break;
        }
    }

    public Map<String, Long> snapshot() {
        Map<String, Long> result = new LinkedHashMap<>();
        result.put("totalRequests", totalRequests.get());
        result.put("acceptedRequests", acceptedRequests.get());
        result.put("rateLimited", rateLimited.get());
        result.put("soldOut", soldOut.get());
        result.put("duplicatePurchase", duplicatePurchase.get());
        result.put("mqFailed", mqFailed.get());
        result.put("ordersCreated", ordersCreated.get());
        result.put("ordersExpired", ordersExpired.get());
        return result;
    }
}
