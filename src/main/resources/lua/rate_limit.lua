-- ============================================================
-- 分布式滑动窗口限流（ZSET 实现，精确到毫秒级时间窗）
-- 返回：1 放行，0 限流
-- KEYS[1] = seckill:limit:{dim}:{key}
-- ARGV[1] = nowMillis
-- ARGV[2] = windowMillis
-- ARGV[3] = maxRequests
-- ARGV[4] = member(唯一请求标识)
-- ============================================================
local now = tonumber(ARGV[1])
local window = tonumber(ARGV[2])
local limit = tonumber(ARGV[3])

redis.call('ZREMRANGEBYSCORE', KEYS[1], 0, now - window)
local count = redis.call('ZCARD', KEYS[1])
if count >= limit then
    return 0
end

redis.call('ZADD', KEYS[1], now, ARGV[4])
redis.call('PEXPIRE', KEYS[1], window)
return 1
