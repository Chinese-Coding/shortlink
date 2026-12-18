-- 注册邮箱验证码：校验并消费验证码
-- KEYS[1] 验证码  KEYS[2] 输错次数
-- ARGV[1] 用户输入的验证码  ARGV[2] 最多可输错次数
-- 返回：1 正确（验证码已删除，只能用一次）  0 错误  -1 不存在或已过期  -2 输错次数达到上限（验证码已作废）
local code = redis.call('GET', KEYS[1])
if not code then
    return -1
end

if code == ARGV[1] then
    redis.call('DEL', KEYS[1], KEYS[2])
    return 1
end

local attempts = redis.call('INCR', KEYS[2])
if attempts == 1 then
    -- 输错计数和验证码同时过期
    local ttl = redis.call('PTTL', KEYS[1])
    if ttl > 0 then
        redis.call('PEXPIRE', KEYS[2], ttl)
    end
end

if attempts >= tonumber(ARGV[2]) then
    redis.call('DEL', KEYS[1], KEYS[2])
    return -2
end
return 0
