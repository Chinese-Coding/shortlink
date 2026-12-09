package dev.haotangyuan.shortlink.service.impl

import com.baomidou.mybatisplus.core.metadata.IPage
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.baomidou.mybatisplus.extension.kotlin.KtUpdateWrapper
import com.baomidou.mybatisplus.extension.plugins.pagination.Page
import com.github.benmanes.caffeine.cache.Cache
import dev.haotangyuan.shortlink.common.biz.user.Role
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.config.RedirectCacheEntry
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.API_TOKEN_HASH_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.BANNED_GID_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.GOTO_SHORT_LINK_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SESSION_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USER_LOGIN_KEY
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_USERNAME
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.STATUS_DISABLED
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.STATUS_NORMAL
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.AdminAuditLogDO
import dev.haotangyuan.shortlink.dao.entity.GroupDO
import dev.haotangyuan.shortlink.dao.entity.LinkDO
import dev.haotangyuan.shortlink.dao.entity.LinkGotoDO
import dev.haotangyuan.shortlink.dao.entity.TokenDO
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.AdminAuditLogMapper
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkGotoMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkMapper
import dev.haotangyuan.shortlink.dao.mapper.TokenMapper
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.dto.req.AdminLinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminLinkTakedownReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminPasswordResetReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminUserPageReqDTO
import dev.haotangyuan.shortlink.dto.req.PageReqDTO
import dev.haotangyuan.shortlink.service.SuperAdminService
import dev.haotangyuan.shortlink.toolkit.HashUtil
import dev.haotangyuan.shortlink.vo.AdminAuditLogVO
import dev.haotangyuan.shortlink.vo.AdminLinkVO
import dev.haotangyuan.shortlink.vo.AdminUserVO
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Service
import java.util.Date

/**
 * 超级管理员服务实现
 *
 * 写操作的顺序约定：先提交数据库状态，再清理 Redis 和本地缓存，不使用事务把两者包在一起。
 * 原因是事务提交前，别的请求仍会读到旧状态并把旧数据写回缓存，导致清理失效。
 * 清理失败会抛异常提示重试，所有写操作都支持重复调用。
 *
 * @author haotangyuan
 */
@Service
class SuperAdminServiceImpl(
    private val userMapper: UserMapper,
    private val groupMapper: GroupMapper,
    private val linkMapper: LinkMapper,
    private val linkGotoMapper: LinkGotoMapper,
    private val tokenMapper: TokenMapper,
    private val auditLogMapper: AdminAuditLogMapper,
    private val stringRedisTemplate: StringRedisTemplate,
    // 短链接跳转目标 URL 本地缓存，下架时要清掉当前实例上的条目
    private val redirectCache: Cache<String, RedirectCacheEntry>,
) : SuperAdminService {

    override fun pageUsers(req: AdminUserPageReqDTO): IPage<AdminUserVO> {
        val wrapper = KtQueryWrapper(UserDO::class.java)
            .eq(UserDO::delFlag, 0)
            .like(!req.keyword.isNullOrBlank(), UserDO::username, req.keyword)
            .orderByDesc(UserDO::createTime)
        return userMapper.selectPage(Page(req.current, req.size), wrapper).convert { each ->
            AdminUserVO(
                id = each.id,
                username = each.username,
                realName = each.realName,
                role = Role.fromCode(each.role).code,
                status = each.status ?: STATUS_NORMAL,
                createTime = each.createTime,
            )
        }
    }

    override fun disableUser(username: String) {
        requireManageableUser(username)
        updateUserStatus(username, STATUS_DISABLED)
        // 先让数据库状态生效，再清理会话：登录接口会拒绝已禁用用户，不会在清理期间产生新会话
        audit(ACTION_USER_DISABLE, "USER", username, null)
        revokeSessions(username)
        revokeApiTokens(username)
        banUserLinks(username)
    }

    override fun enableUser(username: String) {
        findUser(username)
        updateUserStatus(username, STATUS_NORMAL)
        audit(ACTION_USER_ENABLE, "USER", username, null)
        // 用户启用账号后, 可以在自己的令牌页面逐个重新启用
        unbanUserLinks(username)
    }

    override fun resetPassword(username: String, req: AdminPasswordResetReqDTO) {
        val newPassword = req.newPassword
        if (newPassword == null || newPassword.length < 8 || newPassword.length > 72) {
            throw ClientException("密码长度应为 8-72 个字符")
        }
        requireManageableUser(username)
        val entity = UserDO().apply { password = HashUtil.encryptByBcrypt(newPassword) }
        userMapper.update(
            entity,
            KtUpdateWrapper(UserDO::class.java).eq(UserDO::username, username).eq(UserDO::delFlag, 0)
        )
        // 审计日志里不记录密码
        audit(ACTION_USER_RESET_PASSWORD, "USER", username, null)
        revokeSessions(username)
    }

    override fun pageLinks(req: AdminLinkPageReqDTO): IPage<AdminLinkVO> {
        val gidList = resolveGidList(req)
        if (gidList.isEmpty()) {
            return Page(req.current, req.size)
        }
        // 不过滤 enableStatus，超管需要看到所有状态的链接
        val wrapper = KtQueryWrapper(LinkDO::class.java)
            .eq(LinkDO::delFlag, 0)
            .`in`(LinkDO::gid, gidList)
            .orderByDesc(LinkDO::updateTime)
        val bannedGids = findBannedGids(gidList)
        return linkMapper.selectPage(Page(req.current, req.size), wrapper).convert { each ->
            AdminLinkVO(
                gid = each.gid,
                fullShortUrl = each.fullShortUrl,
                originUrl = each.originUrl,
                describe = each.describe,
                enableStatus = each.enableStatus,
                validDate = each.validDate,
                createTime = each.createTime,
                banned = each.gid in bannedGids,
            )
        }
    }

    /**
     * 查出 gidList 中在封禁名单里的分组。一次 SMISMEMBER 查完，按用户查最多 20 个分组。
     * Redis 读失败时按未封禁返回，只影响列表展示，不影响跳转时的封禁判断。
     */
    private fun findBannedGids(gidList: List<String>): Set<String> {
        val flags = try {
            stringRedisTemplate.opsForSet().isMember(BANNED_GID_KEY, *gidList.toTypedArray())
        } catch (ex: Exception) {
            log.error("Read banned gids error, gidList={}", gidList, ex)
            null
        } ?: return emptySet()
        return flags.filterValues { it == true }.keys.map { it.toString() }.toSet()
    }

    override fun takedownLink(req: AdminLinkTakedownReqDTO) {
        val fullShortUrl = requireFullShortUrl(req)
        val gid = findGid(fullShortUrl)
        val updated = linkMapper.update(
            LinkDO(enableStatus = LINK_TAKEDOWN),
            linkWrapper(fullShortUrl, gid).`in`(LinkDO::enableStatus, listOf(LINK_ENABLED, LINK_RECYCLED))
        )
        // 已经是下架状态时不报错，继续往下清缓存，这样上一次清缓存失败后可以重试
        if (updated < 1 && !isTakenDown(fullShortUrl, gid)) {
            throw ClientException("短链接不存在")
        }
        audit(ACTION_LINK_TAKEDOWN, "LINK", fullShortUrl, req.reason)
        evictRedirectCache(fullShortUrl)
    }

    override fun restoreTakedownLink(req: AdminLinkTakedownReqDTO) {
        val fullShortUrl = requireFullShortUrl(req)
        val gid = findGid(fullShortUrl)
        // 撤销后放进所有者的回收站而不是直接启用，避免把所有者本来就删除过的链接重新放出来
        val updated = linkMapper.update(
            LinkDO(enableStatus = LINK_RECYCLED, delTime = System.currentTimeMillis()),
            linkWrapper(fullShortUrl, gid).eq(LinkDO::enableStatus, LINK_TAKEDOWN)
        )
        if (updated < 1) {
            throw ClientException("短链接不存在或未被下架")
        }
        audit(ACTION_LINK_RESTORE, "LINK", fullShortUrl, req.reason)
    }

    override fun pageAuditLogs(req: PageReqDTO): IPage<AdminAuditLogVO> {
        val wrapper = KtQueryWrapper(AdminAuditLogDO::class.java)
            .eq(AdminAuditLogDO::delFlag, 0)
            .orderByDesc(AdminAuditLogDO::createTime)
        return auditLogMapper.selectPage(Page(req.current, req.size), wrapper).convert { each ->
            AdminAuditLogVO(
                id = each.id,
                operatorName = each.operatorName,
                action = each.action,
                targetType = each.targetType,
                target = each.target,
                detail = each.detail,
                createTime = each.createTime,
            )
        }
    }

    private fun findUser(username: String): UserDO {
        if (username == PUBLIC_USERNAME) {
            throw ClientException("用户不存在")
        }
        return userMapper.selectOne(
            KtQueryWrapper(UserDO::class.java).eq(UserDO::username, username).eq(UserDO::delFlag, 0)
        ) ?: throw ClientException("用户不存在")
    }

    /** 超管账号不能被禁用或重置密码，防止最后一个超管被锁死，也避免超管之间互相夺权 */
    private fun requireManageableUser(username: String): UserDO {
        val user = findUser(username)
        if (Role.fromCode(user.role) == Role.SUPER_ADMIN) {
            throw ClientException("不能操作超级管理员账号")
        }
        return user
    }

    private fun updateUserStatus(username: String, status: Int) {
        userMapper.update(
            UserDO().apply { this.status = status },
            KtUpdateWrapper(UserDO::class.java).eq(UserDO::username, username).eq(UserDO::delFlag, 0)
        )
    }

    /** 删除该用户所有会话。登录时会话 token 记录在“用户名到 token”的 Hash 索引里 */
    private fun revokeSessions(username: String) {
        val loginKey = USER_LOGIN_KEY + username
        try {
            stringRedisTemplate.opsForHash<Any, Any>().keys(loginKey).forEach { token ->
                stringRedisTemplate.delete(String.format(SESSION_KEY, token.toString()))
            }
            stringRedisTemplate.delete(loginKey)
        } catch (ex: Exception) {
            log.error("Revoke sessions error, username={}", username, ex)
            throw ClientException("清理用户会话失败，请重试")
        }
    }

    /** 先删 Redis 映射再改库，和 TokenServiceImpl 的顺序一致：删映射失败时不改库状态 */
    private fun revokeApiTokens(username: String) {
        val tokens = tokenMapper.selectList(
            KtQueryWrapper(TokenDO::class.java).eq(TokenDO::username, username).eq(TokenDO::delFlag, 0)
        )
        try {
            tokens.forEach { stringRedisTemplate.delete(String.format(API_TOKEN_HASH_KEY, it.tokenHash)) }
        } catch (ex: Exception) {
            log.error("Revoke api tokens error, username={}", username, ex)
            throw ClientException("清理用户 API Token 失败，请重试")
        }
        tokenMapper.update(
            TokenDO(enableStatus = 1),
            KtUpdateWrapper(TokenDO::class.java).eq(TokenDO::username, username).eq(TokenDO::delFlag, 0)
        )
    }

    /**
     * 封禁用户的所有短链接：不改链接状态，只把分组 gid 放进封禁名单，再清掉跳转缓存。
     * 清缓存后请求会回到读库路径，在那里检查封禁名单。先写名单再清缓存，顺序不能反。
     */
    private fun banUserLinks(username: String) {
        val gids = findUserGids(username)
        if (gids.isEmpty()) {
            return
        }
        // 缓存里只可能有未过期的链接，validDate 为空表示永久有效
        val fullShortUrls = linkMapper.selectList(
            KtQueryWrapper(LinkDO::class.java)
                .select(LinkDO::fullShortUrl)
                .`in`(LinkDO::gid, gids)
                .eq(LinkDO::delFlag, 0)
                // 找到 validDate 为 Null 或者 validDate 大于(gt) 当前时间的那些短链接
                .and { w -> w.isNull(LinkDO::validDate).or().gt(LinkDO::validDate, Date()) }
        ).mapNotNull { it.fullShortUrl }
        try {
            stringRedisTemplate.opsForSet().add(BANNED_GID_KEY, *gids.toTypedArray())
            // 分批处理, 每批次最多 `EVICT_BATCH_SIZE` 避免一次性删除太多阻塞 Redis
            fullShortUrls.chunked(EVICT_BATCH_SIZE).forEach { batch ->
                stringRedisTemplate.delete(batch.map { String.format(GOTO_SHORT_LINK_KEY, it) })
            }
        } catch (ex: Exception) {
            log.error("Ban user links error, username={}", username, ex)
            throw ClientException("封禁用户短链接失败，请重试")
        }
        // 将 `Caffeine` 里面的全部缓存失效
        redirectCache.invalidateAll(fullShortUrls)
    }

    /** 解封只需从名单里移除；跳转缓存在封禁期间不会被写入，无需清理 */
    private fun unbanUserLinks(username: String) {
        val gids = findUserGids(username)
        if (gids.isEmpty()) {
            return
        }
        try {
            stringRedisTemplate.opsForSet().remove(BANNED_GID_KEY, *gids.toTypedArray<Any>())
        } catch (ex: Exception) {
            log.error("Unban user links error, username={}", username, ex)
            throw ClientException("解封用户短链接失败，请重试")
        }
    }

    /** 分组表按 username 分片，按用户名查只落一个分片 */
    private fun findUserGids(username: String): List<String> =
        groupMapper.selectList(
            KtQueryWrapper(GroupDO::class.java).eq(GroupDO::username, username).eq(GroupDO::delFlag, 0)
        ).mapNotNull { it.gid }

    private fun resolveGidList(req: AdminLinkPageReqDTO): List<String> {
        val hasUsername = !req.username.isNullOrBlank()
        val hasGid = !req.gid.isNullOrBlank()
        if (hasUsername == hasGid) {
            throw ClientException("username 和 gid 必须且只能填一个")
        }
        if (hasGid) {
            return listOf(req.gid.orEmpty())
        }
        return findUserGids(req.username.orEmpty())
    }

    private fun requireFullShortUrl(req: AdminLinkTakedownReqDTO): String =
        req.fullShortUrl?.takeIf { it.isNotBlank() } ?: throw ClientException("短链接不能为空")

    /** 短链接详情表按 gid 分片，必须带上 gid；gid 要从按完整短链分片的路由表里反查 */
    private fun findGid(fullShortUrl: String): String =
        linkGotoMapper.selectOne(
            KtQueryWrapper(LinkGotoDO::class.java).eq(LinkGotoDO::fullShortUrl, fullShortUrl)
        )?.gid ?: throw ClientException("短链接不存在")

    private fun linkWrapper(fullShortUrl: String, gid: String) =
        KtUpdateWrapper(LinkDO::class.java)
            .eq(LinkDO::fullShortUrl, fullShortUrl)
            .eq(LinkDO::gid, gid)
            .eq(LinkDO::delFlag, 0)

    private fun isTakenDown(fullShortUrl: String, gid: String): Boolean =
        linkMapper.selectCount(
            KtQueryWrapper(LinkDO::class.java)
                .eq(LinkDO::fullShortUrl, fullShortUrl)
                .eq(LinkDO::gid, gid)
                .eq(LinkDO::delFlag, 0)
                .eq(LinkDO::enableStatus, LINK_TAKEDOWN)
        ) > 0

    /**
     * 先删 Redis 再删本机 Caffeine。
     * 只能清掉当前实例的本地缓存，多实例部署时其他实例的本地缓存要靠自己过期（最长约 5 分钟空闲后）。
     */
    private fun evictRedirectCache(fullShortUrl: String) {
        try {
            stringRedisTemplate.delete(String.format(GOTO_SHORT_LINK_KEY, fullShortUrl))
        } catch (ex: Exception) {
            log.error("Evict redirect cache error, fullShortUrl={}", fullShortUrl, ex)
            throw ClientException("清理跳转缓存失败，请重试")
        }
        redirectCache.invalidate(fullShortUrl)
    }

    private fun audit(action: String, targetType: String, target: String, detail: String?) {
        val operator = UserContext.requireUsername()
        auditLogMapper.insert(
            AdminAuditLogDO(
                operatorName = operator,
                action = action,
                targetType = targetType,
                target = target,
                // 表字段长度为 512
                detail = detail?.take(500),
            )
        )
    }

    private companion object {
        private val log = LoggerFactory.getLogger(SuperAdminServiceImpl::class.java)

        /** 短链接状态：0 启用，1 在回收站，2 已被管理员下架 */
        const val LINK_ENABLED = 0
        const val LINK_RECYCLED = 1
        const val LINK_TAKEDOWN = 2

        /** 批量删除跳转缓存时每批的 key 数量 */
        const val EVICT_BATCH_SIZE = 500

        const val ACTION_USER_DISABLE = "USER_DISABLE"
        const val ACTION_USER_ENABLE = "USER_ENABLE"
        const val ACTION_USER_RESET_PASSWORD = "USER_RESET_PASSWORD"
        const val ACTION_LINK_TAKEDOWN = "LINK_TAKEDOWN"
        const val ACTION_LINK_RESTORE = "LINK_TAKEDOWN_RESTORE"
    }
}
