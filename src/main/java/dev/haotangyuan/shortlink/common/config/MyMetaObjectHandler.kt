package dev.haotangyuan.shortlink.common.config

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler
import org.apache.ibatis.reflection.MetaObject
import org.springframework.stereotype.Component
import java.util.Date

/**
 * @author haotangyuan
 */
@Component
class MyMetaObjectHandler : MetaObjectHandler {
    override fun insertFill(metaObject: MetaObject) {
        strictInsertFill(metaObject, "createTime", { Date() }, Date::class.java)
        strictInsertFill(metaObject, "updateTime", { Date() }, Date::class.java)
        strictInsertFill(metaObject, "delFlag", { 0 }, Int::class.javaObjectType)
    }

    override fun updateFill(metaObject: MetaObject) {
        // strict 系列只填 null：先查后改的实体要在更新前把 updateTime 置为 null
        strictUpdateFill(metaObject, "updateTime", { Date() }, Date::class.java)
    }
}
