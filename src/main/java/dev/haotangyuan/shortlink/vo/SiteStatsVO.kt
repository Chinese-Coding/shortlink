package dev.haotangyuan.shortlink.vo

/**
 * 超管：全站统计返回对象
 *
 * @author haotangyuan
 */
open class SiteStatsVO(
    /** 时间范围内的访问量 */
    open var pv: Int = 0,
    /** 时间范围内的独立访客数（按 visitorId 去重） */
    open var uv: Int = 0,
    /** 时间范围内的独立 IP 数 */
    open var uip: Int = 0,
    /** 时间范围内有访问的短链接数 */
    open var activeLinks: Int = 0,
    /** 用户总数（不含已注销） */
    open var userCount: Long = 0,
    /** 每日访问，没有访问的日期补 0 */
    open var daily: List<LinkStatsAccessDailyVO> = emptyList(),
    /** 0-23 点访问量 */
    open var hourStats: List<Int> = emptyList(),
    /** 访问量最高的短链接 */
    open var topLinks: List<SiteTopLinkVO> = emptyList(),
    open var browserStats: List<LinkStatsBrowserVO> = emptyList(),
    open var osStats: List<LinkStatsOsVO> = emptyList(),
    open var deviceStats: List<LinkStatsDeviceVO> = emptyList(),
    open var networkStats: List<LinkStatsNetworkVO> = emptyList(),
    open var localeCnStats: List<LinkStatsLocaleCNVO> = emptyList(),
)

/**
 * 全站热门短链接
 *
 * @author haotangyuan
 */
open class SiteTopLinkVO(
    open var fullShortUrl: String? = null,
    open var pv: Int = 0,
    open var uv: Int = 0,
    /** 所属分组，短链接已被彻底删除时为空 */
    open var gid: String? = null,
    /** 所有者用户名，匿名创建的链接为 public，查不到时为空 */
    open var username: String? = null,
)
