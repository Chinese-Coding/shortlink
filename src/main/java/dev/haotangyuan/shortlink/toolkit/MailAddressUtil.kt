package dev.haotangyuan.shortlink.toolkit

import cn.hutool.core.lang.Validator

/**
 * 邮箱地址工具
 */
object MailAddressUtil {

    /** 与 t_user.mail 的列长度一致 */
    private const val MAX_LENGTH = 512

    /**
     * 统一邮箱格式：去掉首尾空白并转小写。
     * 存库、查重和拼 Redis key 都用这个结果，避免大小写不同被当成两个邮箱
     */
    @JvmStatic
    fun normalize(mail: String?): String? = mail?.trim()?.lowercase()?.ifEmpty { null }

    /**
     * 是否为合法邮箱，传入值应先经过 [normalize]
     */
    @JvmStatic
    fun isValid(mail: String?): Boolean =
        mail != null && mail.length <= MAX_LENGTH && Validator.isEmail(mail)
}
