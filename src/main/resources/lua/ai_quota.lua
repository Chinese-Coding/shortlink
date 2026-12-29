-- AI 对话每日额度：检查通过后原子地占用一次
-- KEYS[1] 该用户当天的对话次数
-- ARGV[1] 每日上限  ARGV[2] 计数 key 的过期秒数
-- 返回：1 允许  0 今日额度用完
local count = tonumber(redis.call('GET', KEYS[1]) or '0')
if count >= tonumber(ARGV[1]) then
    return 0
end
redis.call('INCR', KEYS[1])
redis.call('EXPIRE', KEYS[1], ARGV[2])
return 1
