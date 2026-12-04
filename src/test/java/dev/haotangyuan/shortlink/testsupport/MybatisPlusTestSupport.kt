package dev.haotangyuan.shortlink.testsupport

import com.baomidou.mybatisplus.core.MybatisConfiguration
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper
import dev.haotangyuan.shortlink.dao.entity.AdminAuditLogDO
import dev.haotangyuan.shortlink.dao.entity.AiMessageDO
import dev.haotangyuan.shortlink.dao.entity.AiSessionDO
import dev.haotangyuan.shortlink.dao.entity.GroupDO
import dev.haotangyuan.shortlink.dao.entity.LinkDO
import dev.haotangyuan.shortlink.dao.entity.LinkGotoDO
import dev.haotangyuan.shortlink.dao.entity.TokenDO
import dev.haotangyuan.shortlink.dao.entity.UserDO
import org.apache.ibatis.builder.MapperBuilderAssistant

/**
 * 单元测试中不会启动 Spring 容器，MyBatis-Plus 的 TableInfo 缓存是空的。
 * KtQueryWrapper / KtUpdateWrapper 在构造时就会读取该缓存，
 * 所以需要在测试里手动初始化被用到的实体。
 */
object MybatisPlusTestSupport {

    private val entities = listOf(
        AiMessageDO::class.java,
        AiSessionDO::class.java,
        GroupDO::class.java,
        LinkDO::class.java,
        LinkGotoDO::class.java,
        TokenDO::class.java,
        AdminAuditLogDO::class.java,
        UserDO::class.java,
    )

    @Synchronized
    fun initTableInfo() {
        val assistant = MapperBuilderAssistant(MybatisConfiguration(), "")
        for (entity in entities) {
            if (TableInfoHelper.getTableInfo(entity) == null) {
                TableInfoHelper.initTableInfo(assistant, entity)
            }
        }
    }
}
