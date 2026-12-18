package dev.haotangyuan.shortlink

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper
import com.fasterxml.jackson.databind.ObjectMapper
import dev.haotangyuan.shortlink.common.config.MyMetaObjectHandler
import dev.haotangyuan.shortlink.common.database.BaseDO
import dev.haotangyuan.shortlink.dao.entity.GroupDO
import dev.haotangyuan.shortlink.dao.entity.LinkAccessLogsDO
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dto.req.LinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.PageReqDTO
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import dev.haotangyuan.shortlink.vo.GroupVO
import dev.haotangyuan.shortlink.vo.UserVO
import org.apache.ibatis.reflection.SystemMetaObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.Date

class ModelContractTest {
    @Test
    fun viewsDeduplicateByValue() {
        val first = GroupVO().apply { gid = "a" }
        val second = GroupVO().apply { gid = "a" }
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertEquals(1, hashSetOf(first, second).size)
        second.name = "分组"
        assertNotEquals(first, second)
    }

    @Test
    fun inheritedMetadataOnlyParticipatesInAccessLogEquality() {
        val group = GroupDO(id = 1).apply {
            createTime = Date(0)
            updateTime = Date(1)
            delFlag = 1
        }
        assertEquals(GroupDO(id = 1), group)
        assertEquals(GroupDO(id = 1).hashCode(), group.hashCode())
        assertNotEquals(BaseDO(), GroupDO())
        assertNotEquals(GroupDO(), BaseDO())
        assertNotEquals(LinkAccessLogsDO(), LinkAccessLogsDO().apply { delFlag = 1 })
    }

    @Test
    fun pageFiltersIgnorePaginationButRemainDistinctFromBaseRequests() {
        val request = ObjectMapper().readValue(
            """{"gid":"a","size":101}""", LinkPageReqDTO::class.java,
        )
        assertEquals(100L, request.size)
        assertEquals(1L, request.current)
        assertEquals(LinkPageReqDTO().apply { gid = "a" }, request)
        assertNotEquals(LinkPageReqDTO(), request)
        assertNotEquals(PageReqDTO(), LinkPageReqDTO())
        assertNotEquals(LinkPageReqDTO(), PageReqDTO())
    }

    @Test
    fun userAccessFieldsRemainMappedButExcludedFromValueComparison() {
        MybatisPlusTestSupport.initTableInfo()
        val user = UserDO::class.java.getDeclaredConstructor().newInstance()
        val meta = SystemMetaObject.forObject(user)
        meta.setValue("role", "USER")
        meta.setValue("status", 1)
        assertEquals("USER", user.role)
        assertEquals(1, user.status)
        assertEquals(UserDO(), user)
        assertEquals(UserDO().hashCode(), user.hashCode())
        assertEquals(UserDO().toString(), user.toString())
        val table = TableInfoHelper.getTableInfo(UserDO::class.java)
        assertEquals("t_user", table.tableName)
        assertEquals(2, table.fieldList.count { it.property in setOf("role", "status") })
        MyMetaObjectHandler().insertFill(meta)
        assertNotNull(user.createTime)
        assertNotNull(user.updateTime)
        assertEquals(0, user.delFlag)
    }

    @Test
    fun userCopyOnlyIncludesConstructorProperties() {
        val user = UserDO(username = "alice").apply {
            role = "USER"
            status = 1
            createTime = Date(0)
        }
        val copy = user.copy()
        assertEquals("alice", copy.username)
        assertNull(copy.role)
        assertNull(copy.status)
        assertNull(copy.createTime)
    }

    @Test
    fun userViewMasksPhoneAndSerializesIdAsString() {
        val view = UserVO().apply {
            id = 2075578198782910466L
            phone = "13812345678"
        }
        val mapper = ObjectMapper()
        val json = mapper.readTree(mapper.writeValueAsString(view))
        assertEquals("2075578198782910466", json["id"].textValue())
        assertEquals("138****5678", json["phone"].textValue())
        assertFalse(json.has("password"))
    }
}
