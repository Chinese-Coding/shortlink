-- 注册邮箱验证码：发送前的频率检查，检查通过后原子地占用名额
-- KEYS[1] 邮箱冷却标记  KEYS[2] 当天该 IP 的发送次数  KEYS[3] 当天全站发送次数
-- ARGV[1] 冷却秒数  ARGV[2] 单 IP 每日上限  ARGV[3] 全站每日上限  ARGV[4] 计数 key 的过期秒数
-- 返回：0 允许发送  1 该邮箱还在冷却  2 该 IP 今日次数用完  3 全站今日次数用完
if redis.call('EXISTS', KEYS[1]) == 1 then
    return 1
end

local ipCount = tonumber(redis.call('GET', KEYS[2]) or '0')
if ipCount >= tonumber(ARGV[2]) then
    return 2
end

local globalCount = tonumber(redis.call('GET', KEYS[3]) or '0')
if globalCount >= tonumber(ARGV[3]) then
    return 3
end

redis.call('SET', KEYS[1], '1', 'EX', ARGV[1])
redis.call('INCR', KEYS[2])
redis.call('EXPIRE', KEYS[2], ARGV[4])
redis.call('INCR', KEYS[3])
redis.call('EXPIRE', KEYS[3], ARGV[4])
return 0
