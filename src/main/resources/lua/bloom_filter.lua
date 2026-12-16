-- 布隆过滤器操作，使用 Redis 8 内置的 RedisBloom（BF.* 命令）
-- 不用 BF.ADD 的自动创建：过滤器缺失时自动建出的是默认小容量的空过滤器，会把已有数据全部判为不存在。
-- 所以 exists、add 在过滤器不存在时都返回 -1，由调用方按“可能存在”处理，等下次启动回填。
--
-- KEYS[1] = 布隆过滤器 key
-- ARGV[1] = 操作：reserve | exists | add | madd
-- reserve：ARGV[2] = 误判率，ARGV[3] = 初始容量，返回 1
-- exists： ARGV[2] = 元素，返回 1 可能存在，0 一定不存在，-1 过滤器不存在
-- add：    ARGV[2] = 元素，返回 1 新加入，0 已存在，-1 过滤器不存在
-- madd：   ARGV[2..] = 元素（调用方控制批量大小），返回本批元素数，-1 过滤器不存在

local key = KEYS[1]
local op = ARGV[1]

if op == 'reserve' then
    redis.call('BF.RESERVE', key, ARGV[2], ARGV[3])
    return 1
end

if redis.call('EXISTS', key) == 0 then
    return -1
end

if op == 'exists' then
    return redis.call('BF.EXISTS', key, ARGV[2])
elseif op == 'add' then
    return redis.call('BF.ADD', key, ARGV[2])
elseif op == 'madd' then
    local result = redis.call('BF.MADD', key, unpack(ARGV, 2))
    return #result
end

return redis.error_reply('未知的布隆过滤器操作: ' .. tostring(op))
