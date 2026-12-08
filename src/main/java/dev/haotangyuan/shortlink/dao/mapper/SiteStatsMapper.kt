package dev.haotangyuan.shortlink.dao.mapper

import org.apache.ibatis.annotations.Param
import org.apache.ibatis.annotations.Select

/**
 * 全站统计查询，只给超管统计接口使用。
 *
 * 只查统计表和访问日志表，不 JOIN t_link：t_link 按 gid 分 16 张表，
 * 不带 gid 的 JOIN 会被 ShardingSphere 改写成 16 条 SQL。统计表本身不分片，单条 SQL 就能聚合全站。
 * 代价是这里的数据包含已删除、回收站和下架的链接，口径是“全站实际发生过的访问”。
 *
 * startDate、endDate 为 `yyyy-MM-dd HH:mm:ss`。JDBC URL 带 stringtype=unspecified，由 PostgreSQL 按列类型转换，
 * 和 date 列比较时只取日期部分。
 *
 * @author haotangyuan
 */
interface SiteStatsMapper {

    /** 时间范围内的 PV、UV、独立 IP（从访问日志去重计算） */
    @Select("""
            SELECT
                COUNT(*) AS pv,
                COUNT(DISTINCT visitor_id) AS uv,
                COUNT(DISTINCT ip) AS uip,
                COUNT(DISTINCT full_short_url) AS "activeLinks"
            FROM t_link_access_logs
            WHERE del_flag = 0
              AND create_time BETWEEN #{startDate} AND #{endDate}
            """)
    fun totals(@Param("startDate") startDate: String, @Param("endDate") endDate: String): Map<String, Any?>?

    /** 每日 PV/UV/UIP。UV、UIP 是各链接每日值之和，与单链接统计口径一致 */
    @Select("""
            SELECT
                stats_date AS "date",
                SUM(pv) AS pv,
                SUM(uv) AS uv,
                SUM(uip) AS uip
            FROM t_link_access_stats
            WHERE del_flag = 0
              AND stats_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY stats_date
            ORDER BY stats_date
            """)
    fun daily(@Param("startDate") startDate: String, @Param("endDate") endDate: String): List<Map<String, Any?>>

    /** 24 小时分布 */
    @Select("""
            SELECT stats_hour AS "key", SUM(pv) AS cnt
            FROM t_link_access_stats
            WHERE del_flag = 0
              AND stats_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY stats_hour
            """)
    fun hourly(@Param("startDate") startDate: String, @Param("endDate") endDate: String): List<Map<String, Any?>>

    /** 访问量最高的短链接 */
    @Select("""
            SELECT full_short_url AS "fullShortUrl", SUM(pv) AS pv, SUM(uv) AS uv
            FROM t_link_access_stats
            WHERE del_flag = 0
              AND stats_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY full_short_url
            ORDER BY pv DESC
            LIMIT #{limit}
            """)
    fun topLinks(
        @Param("startDate") startDate: String,
        @Param("endDate") endDate: String,
        @Param("limit") limit: Int,
    ): List<Map<String, Any?>>

    /** 浏览器分布 */
    @Select("""
            SELECT browser AS "key", SUM(cnt) AS cnt
            FROM t_link_browser_stats
            WHERE del_flag = 0 AND stats_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY browser
            ORDER BY cnt DESC
            """)
    fun browsers(@Param("startDate") startDate: String, @Param("endDate") endDate: String): List<Map<String, Any?>>

    /** 操作系统分布 */
    @Select("""
            SELECT os AS "key", SUM(cnt) AS cnt
            FROM t_link_os_stats
            WHERE del_flag = 0 AND stats_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY os
            ORDER BY cnt DESC
            """)
    fun oses(@Param("startDate") startDate: String, @Param("endDate") endDate: String): List<Map<String, Any?>>

    /** 设备分布 */
    @Select("""
            SELECT device AS "key", SUM(cnt) AS cnt
            FROM t_link_device_stats
            WHERE del_flag = 0 AND stats_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY device
            ORDER BY cnt DESC
            """)
    fun devices(@Param("startDate") startDate: String, @Param("endDate") endDate: String): List<Map<String, Any?>>

    /** 网络分布 */
    @Select("""
            SELECT network AS "key", SUM(cnt) AS cnt
            FROM t_link_network_stats
            WHERE del_flag = 0 AND stats_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY network
            ORDER BY cnt DESC
            """)
    fun networks(@Param("startDate") startDate: String, @Param("endDate") endDate: String): List<Map<String, Any?>>

    /** 省份分布 */
    @Select("""
            SELECT province AS "key", SUM(cnt) AS cnt
            FROM t_link_locale_stats
            WHERE del_flag = 0 AND stats_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY province
            ORDER BY cnt DESC
            """)
    fun locales(@Param("startDate") startDate: String, @Param("endDate") endDate: String): List<Map<String, Any?>>
}
