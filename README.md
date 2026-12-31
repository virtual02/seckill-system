# 高并发秒杀系统（Seckill System）

> 面向 JavaWeb 求职简历的**高并发实战项目**：不是增删改查套壳，而是围绕「**零超卖、抗洪峰、最终一致、可观测**」四个工程目标构建的完整闭环。

## 一、简历定位与技术栈

| 层次 | 技术选型 | 解决的问题 |
|---|---|---|
| 基础框架 | Spring Boot 2.7.18 / Java 8 / Maven | 分层架构、统一异常、参数校验 |
| 持久层 | MyBatis-Plus 3.5.5 + MySQL 8（H2 本地模式） | 条件扣减防超卖、唯一索引兜底一人一单 |
| 缓存 | Redis 7（Lua 原子脚本）+ Caffeine 2.9.3 | 原子预扣库存、分布式限流、多级缓存 |
| 消息 | RabbitMQ 3.12（TTL + 死信队列）/ 内存削峰队列 | 异步下单削峰、超时关单、消息补偿 |
| 一致性 | 本地消息表 + 定时补偿 + 消费端 CAS 幂等 | Redis 预扣与订单落库的最终一致性 |
| 可观测 | Spring Actuator + Micrometer + MDC traceId | 秒杀漏斗指标、全链路日志追踪 |
| 部署 | Docker Compose 一键拉起 MySQL / Redis / RabbitMQ | 环境标准化 |

## 二、核心链路

```
用户请求
   │
   ├─ 1. 分布式滑动窗口限流（Redis ZSET + Lua，商品维度 + 用户维度）
   │        └─ 超限 → 429 快速失败
   ├─ 2. 商品详情多级缓存（Caffeine L1 → Redis L2 → MySQL）
   │        └─ 空值防穿透 / 逻辑过期防击穿 / 随机 TTL 防雪崩
   ├─ 3. Redis Lua 原子预扣（库存扣减 + 活动时间 + 一人一单，一次执行）
   │        └─ 售罄 / 重复购买 / 未开始 → 毫秒级返回
   ├─ 4. 落本地消息表 seckill_record（唯一索引 uk_activity_sku_user 兜底）
   └─ 5. 投递 MQ 异步下单，立即返回 QUEUED
            │
            ▼
      消费者幂等落单（流水 CAS → DB 条件扣库存 → 插订单）
            │
            ├─ 投递延迟消息（TTL + 死信队列 / 内存延迟调度）
            └─ 15 分钟未支付 → 关闭订单 + 回补 DB 库存 + 幂等回补 Redis 库存

    补偿任务：扫描 PENDING 流水重投 MQ，保障最终一致性
```

**关键取舍**：同步链路只做「争抢库存」，把慢操作（DB 事务、订单落库、超时关单）全部异步化，因此同步 RT 保持在毫秒级，而数据库只承受匀速消费压力。

## 三、快速启动

### 方式 A：本地零依赖启动（推荐用于快速验证）

本机只需 **JDK 8 + Maven 3.6 + Redis**（若连 Redis 也没有，把 `application-local.yml` 的 `seckill.stock.backend` 改为 `memory` 即可纯内存运行）：

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

- H2 内存数据库自动建表并写入演示数据；Redis 执行**真实 Lua 原子脚本**
- 内存异步队列模拟 MQ 削峰，无需安装 RabbitMQ
- 访问演示页：<http://localhost:8080/>
- 接口文档：<http://localhost:8080/swagger-ui.html>
- 实时监控：<http://localhost:8080/api/seckill/metrics>

### 方式 B：完整生产栈（MySQL + Redis + RabbitMQ）

```bash
docker compose -f docker-compose.yml up -d
mvn spring-boot:run -Dspring-boot.run.profiles=docker
```

切换 `application-docker.yml` 后自动启用 RabbitMQ 削峰与死信队列延迟关单。

### 运行测试

```bash
mvn test
```

`SeckillConcurrencyTest` 会用 **200 个并发线程抢 50 件库存**，验证：
- 成功数严格等于 50、零超卖、DB 与 Redis 库存均为 0
- 同一用户 20 次并发请求只能成功 1 次
- MQ 消息重复消费只生成 1 笔订单
- 超时关单幂等回补库存

## 四、接口速览

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/seckill/execute` | 秒杀下单，`{"activityId":1,"skuId":1,"userId":"u1001"}`，支持 `X-User-Id` 网关注入 |
| GET | `/api/seckill/stock?activityId=1&skuId=1` | 查询 Redis 实时剩余库存 |
| GET | `/api/seckill/metrics` | 秒杀漏斗指标快照 |
| GET | `/api/goods/{skuId}` | 商品详情（多级缓存） |
| GET | `/api/orders/{orderNo}` | 轮询异步订单状态 |
| POST | `/api/orders/{orderNo}/pay` | 模拟支付 |

示例：

```bash
curl -X POST http://localhost:8080/api/seckill/execute \
  -H "Content-Type: application/json" \
  -H "X-User-Id: user-1001" \
  -d '{"activityId":1,"skuId":1,"userId":"ignored"}'
```

## 五、面试高频考点对应表

| 面试官常问 | 本项目中的落地方案 | 代码位置 |
|---|---|---|
| 如何防止超卖？ | Redis Lua 原子预扣 + DB `UPDATE ... WHERE stock >= n` 双保险 | `lua/seckill.lua`、`SeckillSkuMapper#deductStock` |
| 如何防止一人多单？ | Lua 内 `SISMEMBER` 校验 + `seckill_record` 唯一索引兜底 | `lua/seckill.lua`、`schema.sql` |
| 缓存穿透/击穿/雪崩？ | 空值占位 + 逻辑过期单线程重建 + 随机 TTL 抖动 | `CacheService` |
| 流量洪峰怎么削峰？ | Redis 预扣后投递 MQ，异步匀速落单，有界队列快速失败 | `OrderQueue`、`MemoryOrderQueue`、`RabbitOrderQueue` |
| Redis 扣了库存但订单没创建怎么办？ | 本地消息表 `seckill_record` + 定时补偿重投 + 消费端 CAS 幂等 | `PendingRecordRetryJob`、`OrderService#createOrder` |
| MQ 重复消费如何处理？ | 流水状态 CAS `0→1` + 订单唯一索引 + 事务内扣库存落单 | `OrderService#createOrder` |
| 订单超时未支付库存怎么回收？ | RabbitMQ TTL + 死信队列；Lua 幂等回补（SETNX 标记 + 上限校验） | `RabbitMqConfig`、`lua/release_stock.lua` |
| 如何防刷接口？ | Redis ZSET 滑动窗口限流（用户维度 + 商品维度） | `lua/rate_limit.lua`、`RateLimiterService` |
| 如何定位线上问题？ | MDC traceId 全链路透传 + Actuator/Micrometer 秒杀漏斗指标 | `TraceIdFilter`、`SeckillMetrics` |

## 六、压测方法

使用 `jmeter/seckill-test.jmx`（200 线程并发抢购），观察 `/api/seckill/metrics` 的漏斗数据：

| 指标 | 含义 |
|---|---|
| `totalRequests` | 总请求数 |
| `acceptedRequests` | Lua 预扣成功数（应 = 库存数） |
| `soldOut` | 售罄拦截数 |
| `rateLimited` | 限流拦截数 |
| `duplicatePurchase` | 重复购买拦截数 |
| `ordersCreated` | 异步落库订单数（最终应 = acceptedRequests） |

> 压测前请清理 Redis 中 `seckill:*` 键并重置库存，避免历史数据影响结果。

## 七、简历写法参考

> **高并发秒杀系统** | Java 后端开发 | Spring Boot / Redis / RabbitMQ / MySQL
> - 设计并实现了基于 **Redis Lua 原子预扣 + MQ 异步削峰** 的秒杀链路，同步链路仅完成限流与库存预扣，将订单落库、超时关单异步化；
> - 通过 **Caffeine + Redis 多级缓存**（空值防穿透、逻辑过期防击穿、随机 TTL 防雪崩）与 **Redis ZSET 滑动窗口限流**，有效保护热点商品与数据库；
> - 引入 **本地消息表 + 定时补偿 + 消费端 CAS 幂等**，解决缓存预扣与订单落库的最终一致性问题；基于 **TTL + 死信队列** 实现超时关单与库存幂等回补；
> - 使用 **200 并发线程压测验证零超卖**，并通过 Actuator/Micrometer 暴露秒杀漏斗指标、MDC traceId 支撑线上问题定位。

详细设计见 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)。
