# 高并发秒杀系统架构设计说明书

## 1. 设计目标与容量模型

| 目标 | 手段 | 可量化指标 |
|---|---|---|
| 零超卖 | Redis Lua 原子预扣 + DB 条件更新 | 成功订单数 ≤ 库存数，恒等 |
| 一人一单 | Lua `SISMEMBER` + DB 唯一索引 | 单用户成功次数 ≤ 1 |
| 抗洪峰 | 同步仅访问 Redis，DB 异步匀速消费 | 同步 RT 毫秒级，DB QPS 与流量解耦 |
| 最终一致 | 本地消息表 + 补偿任务 + 消费端 CAS 幂等 | PENDING 流水最终必然被消费 |
| 可观测 | Micrometer 漏斗指标 + MDC traceId | 每个请求可按 traceId 回溯全链路 |

**瓶颈分析（面试常问）**：
- 同步链路瓶颈在 Redis 单实例读写（单机可达 8~10 万 QPS），可按 `skuId` 分片到 Redis Cluster 水平扩展；
- 异步链路瓶颈在 MySQL 写入，可通过增加消费者并发、批量落库或分库分表缓解；
- 热点 SKU 的商品详情读压力由 Caffeine 本地缓存承接，不回源 Redis/DB。

## 2. Redis Key 规范

| Key | 类型 | 用途 | 过期 |
|---|---|---|---|
| `seckill:stock:{activityId}:{skuId}` | String | 剩余库存，Lua `DECR` 原子扣减 | 不主动过期（活动结束清理） |
| `seckill:stock:init:{activityId}:{skuId}` | String | 初始总库存，回补时做上限校验 | 同上 |
| `seckill:bought:{activityId}:{skuId}` | Set | 已购买用户集合，一人一单判定 | 7 天 |
| `seckill:release:{orderNo}` | String | 回补幂等标记（`SETNX`） | 7 天 |
| `seckill:limit:user:{activityId}:{skuId}:{userId}` | ZSET | 用户维度滑动窗口限流 | 窗口时长 |
| `seckill:limit:sku:{activityId}:{skuId}` | ZSET | 商品维度滑动窗口限流 | 窗口时长 |
| `seckill:cache:sku:{skuId}` | String(JSON) | 商品详情二级缓存，含逻辑过期时间 | 随机抖动 TTL |
| `seckill:lock:warmup` | String | 库存预热分布式锁 | 30 秒 |

## 3. Lua 脚本为什么是必须的

错误做法（非原子）：

```java
int stock = get("stock");       // 线程 A、B 同时读到 1
if (stock > 0) decr("stock");   // 两次扣减 -> -1，超卖
```

正确做法（`lua/seckill.lua`）：Redis 以单线程执行命令，Lua 脚本在服务端一次性执行完毕，中间不会被其他命令插入，因此「活动时间校验 → 重复购买校验 → 库存校验 → 扣减库存 → 记录已购用户」整体具备原子性，无需分布式锁，性能远高于 `SETNX` 互斥锁方案。

返回码设计：`1` 成功 / `0` 售罄 / `-1` 重复购买 / `-2` 不在活动时间窗 / `-3` 未预热。业务异常通过明确返回码表达，避免用异常栈做正常流量分支。

## 4. 一致性模型

```
Redis 预扣成功 ──> 写 seckill_record(PENDING) ──> 投递 MQ
                                                    │
                                          消费端 CAS 流水 0→1
                                                    │
                                    事务内：DB 条件扣库存 + 插入订单
                                                    │
                                          事务提交后调度超时关单
```

三种异常场景处理：

1. **MQ 投递失败**：`seckill_record` 已落 PENDING，由 `PendingRecordRetryJob` 定时重投；消费端幂等。
2. **消费端重复收到消息**：`UPDATE seckill_record SET status=1 WHERE ... AND status=0` 行锁 CAS，仅一个消费者返回 1；订单表唯一索引 `(activity_id, sku_id, user_id)` 二次兜底。
3. **DB 扣库存失败**：事务回滚同时回滚流水状态，流水保持 PENDING 等待补偿；同时告警监控 Redis 与 DB 库存偏差。

> 这是「本地消息表 + 最终一致性」模式，不依赖 XA 分布式事务，在秒杀场景下吞吐与可靠性兼顾。

## 5. 缓存三大问题策略

- **穿透**：查询不存在的 skuId 时写入 `NULL` 占位值（短 TTL 60s），避免反复打穿 DB。
- **击穿**：不依赖物理 TTL 触发失效，而在缓存值中存储 `logicExpireAt`。逻辑过期后仅抢到 `SETNX` 重建锁的线程回源 DB 重建，其余线程直接返回旧值，热点 key 永不被瞬时并发打穿。
- **雪崩**：Redis 物理 TTL 叠加 `0~120s` 随机抖动，避免批量 key 同时失效；Caffeine 一级缓存进一步隔离 Redis 抖动。

## 6. 限流设计

采用 Redis ZSET 滑动窗口 Lua（`lua/rate_limit.lua`），相比固定窗口计数器不会出现「窗口边界两倍流量」突刺，相比漏桶/令牌桶更易按用户维度独立计数。

双层维度：
- 商品维度：保护热点 SKU，防止单品洪峰打垮整个系统；
- 用户维度：拦截脚本刷单，默认 1 秒最多 20 次。

超限直接返回 `429 RATE_LIMITED`，不触碰库存 Lua，保护 Redis。

## 7. 超时关单方案对比

| 方案 | 优点 | 缺点 |
|---|---|---|
| 定时轮询 DB `expire_time` | 实现简单 | 随着订单量增长扫描压力大、延迟不可控 |
| **RabbitMQ TTL + 死信队列（本项目）** | 消息驱动、无轮询、天然分布式 | 固定 TTL 队列存在队头阻塞（同一队列 TTL 需一致） |
| RocketMQ 任意延迟消息 | 支持任意延迟等级 | 引入 heavier 中间件 |

关单流程用 `UPDATE seckill_order SET status=3 WHERE order_no=? AND status=0` 状态机 CAS 保证幂等；回补 Redis 库存用 `lua/release_stock.lua` 的 `SETNX` 幂等标记 + `stock + qty <= initStock` 上限校验，防止重复回补导致库存凭空变多。

## 8. 降级与扩展

- **Redis 不可用**：`seckill.stock.backend=memory` 切换为 JVM 内原子库存实现（单实例可用，需配合限流）；生产应部署 Redis Sentinel/Cluster。
- **RabbitMQ 不可用**：`seckill.mq.backend=memory` 切换为有界内存队列，队列满时快速失败；消息可靠落库依赖本地消息表。
- **热点 SKU 分片**：按 `skuId` 哈希路由到不同 Redis 分片，避免单 key 成为热点。
- **异步落单扩容**：提高消费者并发数或按 `activityId` 分区消费。
