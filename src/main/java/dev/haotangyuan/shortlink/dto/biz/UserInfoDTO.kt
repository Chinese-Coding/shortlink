package dev.haotangyuan.shortlink.dto.biz

import com.alibaba.fastjson2.annotation.JSONField

/**
 * 用户信息实体
 *
 * @author haotangyuan
 */
data class UserInfoDTO(
    /**
     * 用户 ID
     */
    @field:JSONField(name = "id")
    var userId: String? = null,

    /**
     * 用户名
     */
    var username: String? = null,

    /**
     * 真实姓名
     */
    var realName: String? = null,
)
