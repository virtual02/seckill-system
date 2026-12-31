package com.example.seckill;

import com.example.seckill.common.BizException;
import com.example.seckill.common.ErrorCode;
import com.example.seckill.config.CacheWarmupRunner;
import com.example.seckill.domain.entity.SeckillActivity;
import com.example.seckill.domain.entity.SeckillOrder;
import com.example.seckill.domain.entity.SeckillRecord;
import com.example.seckill.domain.entity.SeckillSku;
import com.example.seckill.domain.enums.OrderStatus;
import com.example.seckill.dto.OrderMessage;
import com.example.seckill.dto.SeckillRequest;
import com.example.seckill.dto.SeckillResultDTO;
import com.example.seckill.mapper.SeckillActivityMapper;
import com.example.seckill.domain.enums.RecordStatus;
import com.example.seckill.mapper.SeckillOrderMapper;
import com.example.seckill.mapper.SeckillRecordMapper;
import com.example.seckill.mapper.SeckillSkuMapper;
import com.example.seckill.service.OrderService;
import com.example.seckill.service.impl.MemoryOrderQueue;
import com.example.seckill.service.SeckillService;
import com.example.seckill.service.StockGateway;
import com.example.seckill.util.RedisKeys;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 秒杀核心并发验证（真实 Redis Lua + H2 MySQL 模式）
 *
 * 覆盖面试最常问的四个问题：
 *   1. 高并发下会不会超卖？
 *   2. 同一用户并发点击能不能买多件？
 *   3. MQ 消息重复消费会不会生成重复订单？
 *   4. 超时关单后库存是否正确回补？
 */
@SpringBootTest
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "seckill.rate-limit.enabled=false",
        "seckill.retry-interval-ms=600000"
})
class SeckillConcurrencyTest {

    private static final long ACTIVITY_ID = 99001L;
    private static final long SKU_ID = 99001L;
    private static final int STOCK = 50;
    private static final int CONCURRENCY = 200;

    @Autowired private SeckillService seckillService;
    @Autowired private OrderService orderService;
    @Autowired private StockGateway stockGateway;
    @Autowired private SeckillActivityMapper activityMapper;
    @Autowired private SeckillSkuMapper skuMapper;
    @Autowired private SeckillOrderMapper orderMapper;
    @Autowired private SeckillRecordMapper recordMapper;
    @Autowired private CacheWarmupRunner warmupRunner;
    @Autowired private StringRedisTemplate redisTemplate;
    @Autowired private ObjectProvider<MemoryOrderQueue> memoryQueueProvider;

    @BeforeEach
    void prepare() throws Exception {
        // 等待上一用例的异步消费线程排空，避免消息跨用例产生脏数据
        MemoryOrderQueue queue = memoryQueueProvider.getIfAvailable();
        if (queue != null) {
            queue.awaitIdle(5000);
        }
        // 清理 Redis 与 DB 中的测试隔离数据
        redisTemplate.delete(Arrays.asList(
                RedisKeys.stock(ACTIVITY_ID, SKU_ID),
                RedisKeys.initStock(ACTIVITY_ID, SKU_ID),
                RedisKeys.bought(ACTIVITY_ID, SKU_ID),
                RedisKeys.rateLimitSku(ACTIVITY_ID, SKU_ID),
                RedisKeys.skuCache(SKU_ID),
                RedisKeys.skuCache(SKU_ID) + ":lock"));
        orderMapper.delete(new LambdaQueryWrapper<SeckillOrder>().eq(SeckillOrder::getActivityId, ACTIVITY_ID));
        recordMapper.delete(new LambdaQueryWrapper<SeckillRecord>().eq(SeckillRecord::getActivityId, ACTIVITY_ID));
        skuMapper.deleteById(SKU_ID);
        activityMapper.deleteById(ACTIVITY_ID);

        SeckillActivity activity = new SeckillActivity();
        activity.setId(ACTIVITY_ID);
        activity.setActivityName("并发压测专用活动");
        activity.setStartTime(LocalDateTime.now().minusHours(1));
        activity.setEndTime(LocalDateTime.now().plusDays(1));
        activity.setStatus(1);
        activityMapper.insert(activity);

        SeckillSku sku = new SeckillSku();
        sku.setId(SKU_ID);
        sku.setActivityId(ACTIVITY_ID);
        sku.setSkuCode("TEST-SKU-99001");
        sku.setSkuName("压测商品");
        sku.setPrice(new BigDecimal("99.00"));
        sku.setOriginalPrice(new BigDecimal("199.00"));
        sku.setTotalStock(STOCK);
        sku.setStock(STOCK);
        sku.setVersion(0);
        skuMapper.insert(sku);

        warmupRunner.warmup(ACTIVITY_ID, SKU_ID, STOCK, STOCK);
    }

    @Test
    void testNoOversellUnderHighConcurrency() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(64);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(CONCURRENCY);
        Map<ErrorCode, AtomicInteger> results = new ConcurrentHashMap<>();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < CONCURRENCY; i++) {
            final String userId = "user-" + i;
            futures.add(pool.submit(() -> {
                try {
                    start.await();
                    SeckillResultDTO dto = seckillService.seckill(request(userId));
                    assertNotNull(dto.getOrderNo());
                    results.computeIfAbsent(ErrorCode.SUCCESS, k -> new AtomicInteger()).incrementAndGet();
                } catch (BizException e) {
                    results.computeIfAbsent(e.getErrorCode(), k -> new AtomicInteger()).incrementAndGet();
                } catch (Exception e) {
                    results.computeIfAbsent(ErrorCode.SYSTEM_ERROR, k -> new AtomicInteger()).incrementAndGet();
                } finally {
                    done.countDown();
                }
            }));
        }
        start.countDown();
        assertTrue(done.await(30, TimeUnit.SECONDS), "并发请求未在 30 秒内完成");
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        int success = results.getOrDefault(ErrorCode.SUCCESS, new AtomicInteger()).get();
        int soldOut = results.getOrDefault(ErrorCode.SOLD_OUT, new AtomicInteger()).get();
        assertEquals(STOCK, success, "成功数必须等于库存数，不能超卖");
        assertEquals(CONCURRENCY - STOCK, soldOut, "其余请求应全部返回售罄");
        assertEquals(0, stockGateway.getAvailableStock(ACTIVITY_ID, SKU_ID), "Redis 剩余库存应为 0");

        waitForOrders(STOCK);
        assertEquals(STOCK, orderMapper.selectCount(
                new LambdaQueryWrapper<SeckillOrder>().eq(SeckillOrder::getActivityId, ACTIVITY_ID)),
                "异步落库订单数必须严格等于库存数");
        assertEquals(0, skuMapper.selectById(SKU_ID).getStock(), "数据库库存不能被扣成负数");
    }

    @Test
    void testOneUserOneOrderUnderConcurrency() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(20);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger duplicate = new AtomicInteger();

        for (int i = 0; i < 20; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    seckillService.seckill(request("same-user"));
                    success.incrementAndGet();
                } catch (BizException e) {
                    if (e.getErrorCode() == ErrorCode.DUPLICATE_PURCHASE) {
                        duplicate.incrementAndGet();
                    }
                } catch (Exception ignored) {
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertTrue(done.await(15, TimeUnit.SECONDS));
        pool.shutdown();

        assertEquals(1, success.get(), "同一用户并发抢购只能成功一次");
        assertEquals(19, duplicate.get(), "其余全部应返回重复购买");
        assertEquals(STOCK - 1, stockGateway.getAvailableStock(ACTIVITY_ID, SKU_ID));
    }

    @Test
    void testOrderCreationIsIdempotent() {
        String orderNo = "TEST-IDEMPOTENT-ORDER-001";
        OrderMessage message = OrderMessage.builder()
                .messageId("msg-idem-001")
                .orderNo(orderNo)
                .activityId(ACTIVITY_ID)
                .skuId(SKU_ID)
                .userId("idem-user")
                .amount(new BigDecimal("99.00"))
                .quantity(1)
                .createTime(System.currentTimeMillis())
                .build();

        insertPendingRecord(message);
        orderService.createOrder(message);
        orderService.createOrder(message);

        assertEquals(1, orderMapper.selectCount(new LambdaQueryWrapper<SeckillOrder>()
                .eq(SeckillOrder::getOrderNo, orderNo)), "重复消费同一消息只能生成一笔订单");
        assertEquals(STOCK - 1, skuMapper.selectById(SKU_ID).getStock(), "数据库库存只能扣减一次");
    }

    @Test
    void testTimeoutCloseRestoresStock() {
        String orderNo = "TEST-TIMEOUT-ORDER-001";
        OrderMessage message = OrderMessage.builder()
                .messageId("msg-timeout-001")
                .orderNo(orderNo)
                .activityId(ACTIVITY_ID)
                .skuId(SKU_ID)
                .userId("timeout-user")
                .amount(new BigDecimal("99.00"))
                .quantity(1)
                .createTime(System.currentTimeMillis())
                .build();

        insertPendingRecord(message);
        orderService.createOrder(message);
        assertEquals(STOCK - 1, skuMapper.selectById(SKU_ID).getStock());

        orderService.closeExpiredOrder(message);
        orderService.closeExpiredOrder(message); // 幂等校验

        SeckillOrder order = orderService.getByOrderNo(orderNo);
        assertEquals(OrderStatus.EXPIRED.getCode(), order.getStatus());
        assertEquals(STOCK, skuMapper.selectById(SKU_ID).getStock(), "数据库库存应完整回补");
        assertEquals(STOCK, stockGateway.getAvailableStock(ACTIVITY_ID, SKU_ID), "Redis 库存应完整回补");
    }

    private void insertPendingRecord(OrderMessage message) {
        SeckillRecord record = new SeckillRecord();
        record.setActivityId(message.getActivityId());
        record.setSkuId(message.getSkuId());
        record.setUserId(message.getUserId());
        record.setOrderNo(message.getOrderNo());
        record.setMessageId(message.getMessageId());
        record.setStatus(RecordStatus.PENDING.getCode());
        recordMapper.insert(record);
    }

    @AfterEach
    void drainAsyncQueue() throws Exception {
        MemoryOrderQueue queue = memoryQueueProvider.getIfAvailable();
        if (queue != null) {
            queue.awaitIdle(5000);
        }
    }

    private SeckillRequest request(String userId) {
        SeckillRequest req = new SeckillRequest();
        req.setActivityId(ACTIVITY_ID);
        req.setSkuId(SKU_ID);
        req.setUserId(userId);
        return req;
    }

    private void waitForOrders(int expected) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            long count = orderMapper.selectCount(
                    new LambdaQueryWrapper<SeckillOrder>().eq(SeckillOrder::getActivityId, ACTIVITY_ID));
            if (count >= expected) {
                return;
            }
            Thread.sleep(50);
        }
    }
}
