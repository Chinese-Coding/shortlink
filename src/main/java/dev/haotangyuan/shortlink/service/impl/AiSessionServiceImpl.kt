package dev.haotangyuan.shortlink.service.impl

import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.baomidou.mybatisplus.extension.kotlin.KtUpdateWrapper
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.AiMessageDO
import dev.haotangyuan.shortlink.dao.entity.AiSessionDO
import dev.haotangyuan.shortlink.dao.mapper.AiMessageMapper
import dev.haotangyuan.shortlink.dao.mapper.AiSessionMapper
import dev.haotangyuan.shortlink.service.AiSessionService
import dev.haotangyuan.shortlink.vo.AiMessageVO
import dev.haotangyuan.shortlink.vo.AiSessionVO
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Objects

/**
 * AI 会话管理服务实现
 */
@Service
class AiSessionServiceImpl(
    private val aiMessageMapper: AiMessageMapper,
) : ServiceImpl<AiSessionMapper, AiSessionDO>(), AiSessionService {

    @Transactional(rollbackFor = [Exception::class])
    override fun getOrCreateSession(sessionId: String) {
        validateSessionId(sessionId)
        val username = UserContext.getUsername() ?: throw NullPointerException("用户未登录")
        // 查询是否已存在
        val qw = KtQueryWrapper(AiSessionDO::class.java)
            .eq(AiSessionDO::sessionId, sessionId)
            .eq(AiSessionDO::delFlag, 0)
        val existingSession: AiSessionDO? = baseMapper.selectOne(qw)
        if (existingSession != null) {
            if (existingSession.username != username) {
                throw ClientException("会话不存在")
            }
            return
        }
        // 不存在则创建
        val session = AiSessionDO.builder()
            .sessionId(sessionId)
            .username(username)
            .title("新对话")
            .build()
        if (baseMapper.insert(session) < 1) {
            throw ClientException("创建会话失败")
        }
    }

    override fun listSessions(): List<AiSessionVO> {
        val username = UserContext.getUsername() ?: throw NullPointerException("用户未登录")
        val qw = KtQueryWrapper(AiSessionDO::class.java)
            .eq(AiSessionDO::username, username)
            .eq(AiSessionDO::delFlag, 0)
            .orderByDesc(AiSessionDO::updateTime)
        return baseMapper.selectList(qw).map { s ->
            AiSessionVO.builder()
                .sessionId(s.sessionId)
                .title(s.title)
                .createTime(s.createTime)
                .updateTime(s.updateTime)
                .build()
        }
    }

    override fun getSessionMessages(sessionId: String): List<AiMessageVO> {
        verifySessionOwnership(sessionId)
        val qw = KtQueryWrapper(AiMessageDO::class.java)
            .eq(AiMessageDO::sessionId, sessionId)
            .eq(AiMessageDO::delFlag, 0)
            .orderByAsc(AiMessageDO::createTime)
            .orderByAsc(AiMessageDO::id)
        return aiMessageMapper.selectList(qw).map { m ->
            AiMessageVO.builder()
                .role(m.role)
                .content(m.content)
                .createTime(m.createTime)
                .build()
        }
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun saveMessage(sessionId: String, role: String, content: String) {
        validateSessionId(sessionId)
        if (!("user" == role || "assistant" == role) || content.isBlank()) {
            throw ClientException("消息内容不正确")
        }
        val message = AiMessageDO.builder()
            .sessionId(sessionId)
            .role(role)
            .content(content)
            .build()
        if (aiMessageMapper.insert(message) < 1) {
            throw ClientException("保存消息失败")
        }
        // 更新会话的 update_time
        val uw = KtUpdateWrapper(AiSessionDO::class.java)
            .eq(AiSessionDO::sessionId, sessionId)
            .eq(AiSessionDO::delFlag, 0)
            .setSql("update_time = NOW()")
        if (baseMapper.update(null, uw) < 1) {
            throw ClientException("会话不存在")
        }
    }

    override fun updateSessionTitle(sessionId: String, title: String) {
        val uw = KtUpdateWrapper(AiSessionDO::class.java)
            .eq(AiSessionDO::sessionId, sessionId)
            .eq(AiSessionDO::delFlag, 0)
            .set(AiSessionDO::title, title)
        baseMapper.update(null, uw)
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun deleteSession(sessionId: String) {
        verifySessionOwnership(sessionId)
        // 逻辑删除会话
        val suw = KtUpdateWrapper(AiSessionDO::class.java)
            .eq(AiSessionDO::sessionId, sessionId)
            .set(AiSessionDO::delFlag, 1)
        if (baseMapper.update(null, suw) < 1) {
            throw ClientException("会话不存在")
        }
        // 逻辑删除消息
        val muw = KtUpdateWrapper(AiMessageDO::class.java)
            .eq(AiMessageDO::sessionId, sessionId)
            .set(AiMessageDO::delFlag, 1)
        aiMessageMapper.update(null, muw)
    }

    override fun getMessageCount(sessionId: String): Long {
        val qw = KtQueryWrapper(AiMessageDO::class.java)
            .eq(AiMessageDO::sessionId, sessionId)
            .eq(AiMessageDO::delFlag, 0)
        return aiMessageMapper.selectCount(qw)
    }

    private fun verifySessionOwnership(sessionId: String) {
        validateSessionId(sessionId)
        val username = UserContext.getUsername() ?: throw NullPointerException("用户未登录")
        val qw = KtQueryWrapper(AiSessionDO::class.java)
            .eq(AiSessionDO::sessionId, sessionId)
            .eq(AiSessionDO::username, username)
            .eq(AiSessionDO::delFlag, 0)
        if (baseMapper.selectCount(qw) == 0L) {
            throw ClientException("会话不存在")
        }
    }

    private fun validateSessionId(sessionId: String) {
        if (sessionId.isBlank() || sessionId.length > 36) {
            throw ClientException("会话标识格式不正确")
        }
    }
}
