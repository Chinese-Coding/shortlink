package dev.haotangyuan.shortlink.service

/**
 * 邮箱验证码：注册和修改邮箱时用来证明邮箱归属
 */
interface MailCodeService {

    /**
     * 是否开启了注册邮箱验证
     */
    fun isEnabled(): Boolean

    /**
     * 向邮箱发送验证码。已被注册的邮箱不发送
     *
     * @param mail     收件邮箱，调用方无需预处理
     * @param clientIp 请求方 IP，用于按 IP 限制每日发送次数
     */
    fun sendMailCode(mail: String?, clientIp: String?)

    /**
     * 校验邮箱验证码，正确时验证码随即作废；错误或过期抛出 ClientException
     *
     * @param mail 已经过 MailAddressUtil.normalize 的邮箱
     */
    fun verifyMailCode(mail: String, code: String?)

    /**
     * 邮箱是否已被未删除的用户使用
     *
     * @param mail 已经过 MailAddressUtil.normalize 的邮箱
     */
    fun isMailRegistered(mail: String): Boolean
}
