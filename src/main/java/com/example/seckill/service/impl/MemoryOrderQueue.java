package com.example.seckill.service.impl;

import com.example.seckill.common.BizException;
import com.example.seckill.common.ErrorCode;
import com.example.seckill.config.SeckillProperties;
import com.example.seckill.dto.OrderMessage;
import com.example.seckill.service.OrderQueue;
import com.example.seckill.service.OrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 内存异步削峰队列：预扣成功后立即返回，后台消费线程按数据库承载能力匀速落单
 * 使用有界队列防止流量洪峰撑爆内存，队列满时快速失败（降级保护）
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "seckill.mq.backend", havingValue = "memory")
public class MemoryOrderQueue implements OrderQueue {

    private final ArrayBlockingQueue<OrderMessage> queue;
    private final ExecutorService consumers;
    private final ScheduledExecutorService timeoutScheduler;
    private final int consumerCount;
    private final AtomicInteger inFlight = new AtomicInteger();

    @Autowired
    @Lazy
    private OrderService orderService;

    public MemoryOrderQueue(SeckillProperties properties) {
        int capacity = properties.getMq().getMemoryQueueCapacity();
        this.consumerCount = Math.max(1, properties.getMq().getMemoryConsumers());
        this.queue = new ArrayBlockingQueue<>(capacity);
        this.consumers = Executors.newFixedThreadPool(consumerCount, r -> {
            Thread t = new Thread(r, "seckill-order-consumer");
            t.setDaemon(true);
            return t;
        });
        this.timeoutScheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "seckill-order-timeout");
            t.setDaemon(true);
            return t;
        });
    }

    @PostConstruct
    public void start() {
        for (int i = 0; i < consumerCount; i++) {
            consumers.submit(this::consumeLoop);
        }
        log.info("内存异步削峰队列已启动，消费者={}，容量={}", consumerCount, queue.remainingCapacity());
    }

    @PreDestroy
    public void shutdown() {
        consumers.shutdownNow();
        timeoutScheduler.shutdownNow();
    }

    private void consumeLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                OrderMessage message = queue.take();
                inFlight.incrementAndGet();
                try {
                    orderService.createOrder(message);
                } finally {
                    inFlight.decrementAndGet();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("异步下单消费异常", e);
            }
        }
    }

    /**
     * 等待队列中消息全部消费完成（用于优雅停机与测试隔离）
     */
    public void awaitIdle(long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (queue.isEmpty() && inFlight.get() == 0) {
                return;
            }
            Thread.sleep(20);
        }
    }

    @Override
    public void publishOrder(OrderMessage message) {
        if (!queue.offer(message)) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "下单队列已满，请稍后重试");
        }
    }

    @Override
    public void scheduleTimeout(OrderMessage message, long delaySeconds) {
        timeoutScheduler.schedule(() -> {
            try {
                orderService.closeExpiredOrder(message);
            } catch (Exception e) {
                log.error("超时关单处理异常, orderNo={}", message.getOrderNo(), e);
            }
        }, delaySeconds, TimeUnit.SECONDS);
    }
}
