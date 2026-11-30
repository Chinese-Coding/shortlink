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
        strictInsertFill(metaObject, "updateTime", { Date() }, Date::class.java)
    }
}
