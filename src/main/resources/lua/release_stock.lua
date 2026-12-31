-- ============================================================
-- 超时关单回补库存（幂等 + 上限校验，防止重复回补导致库存凭空增加）
-- 返回：1 回补成功，0 已回补（幂等跳过）
-- KEYS[1] = seckill:stock:{activityId}:{skuId}
-- KEYS[2] = seckill:stock:init:{activityId}:{skuId}
-- KEYS[3] = seckill:bought:{activityId}:{skuId}
-- KEYS[4] = seckill:release:{orderNo}
-- ARGV[1] = userId
-- ARGV[2] = quantity
-- ============================================================
if redis.call('SET', KEYS[4], '1', 'NX', 'EX', 604800) == false then
    return 0
end

local stock = tonumber(redis.call('GET', KEYS[1]) or '-1')
local initStock = tonumber(redis.call('GET', KEYS[2]) or '-1')
local quantity = tonumber(ARGV[2])

if stock >= 0 and initStock >= 0 and stock + quantity <= initStock then
    redis.call('INCRBY', KEYS[1], quantity)
end

redis.call('SREM', KEYS[3], ARGV[1])
return 1
