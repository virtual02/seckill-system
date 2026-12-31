-- ============================================================
-- 秒杀原子预扣脚本：库存扣减 + 一人一单校验 在 Redis 单线程内一次完成
-- 返回值：
--   1  成功
--   0  已售罄
--  -1  重复购买（一人一单）
--  -2  活动未开始或已结束
--  -3  库存未预热（数据异常）
-- KEYS[1] = seckill:stock:{activityId}:{skuId}
-- KEYS[2] = seckill:bought:{activityId}:{skuId}
-- ARGV[1] = userId
-- ARGV[2] = nowEpochSeconds
-- ARGV[3] = activityStartEpochSeconds
-- ARGV[4] = activityEndEpochSeconds
-- ============================================================
local stockStr = redis.call('GET', KEYS[1])
if stockStr == false then
    return -3
end

local now = tonumber(ARGV[2])
local startTime = tonumber(ARGV[3])
local endTime = tonumber(ARGV[4])
if now < startTime or now > endTime then
    return -2
end

if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
    return -1
end

local stock = tonumber(stockStr)
if stock == nil or stock <= 0 then
    return 0
end

redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
redis.call('EXPIRE', KEYS[2], 604800)
return 1
