import { buildQuery, request } from "./client";
import type {
  AdminAuditLogVO,
  AdminLinkVO,
  AdminUserVO,
  LinkStatsAccessRecordVO,
  LinkStatsVO,
  PageResult,
  SiteStatsVO,
} from "./types";

const base = "/api/short-link/admin/v1/super";

/** 超管接口，只接受登录会话，后端按权限码拦截 */
export const superApi = {
  getUsers: (current = 1, size = 10, keyword?: string) =>
    request<PageResult<AdminUserVO>>(`${base}/users${buildQuery({ current, size, keyword })}`),
  disableUser: (username: string) =>
    request<void>(`${base}/users/${encodeURIComponent(username)}/disable`, { method: "POST" }),
  enableUser: (username: string) =>
    request<void>(`${base}/users/${encodeURIComponent(username)}/enable`, { method: "POST" }),
  resetPassword: (username: string, newPassword: string) =>
    request<void>(`${base}/users/${encodeURIComponent(username)}/reset-password`, {
      method: "POST",
      body: JSON.stringify({ newPassword }),
    }),

  /** username 和 gid 必须且只能填一个 */
  getLinks: (target: { username: string } | { gid: string }, current = 1, size = 10) =>
    request<PageResult<AdminLinkVO>>(`${base}/links${buildQuery({ ...target, current, size })}`),
  takedownLink: (fullShortUrl: string, reason?: string) =>
    request<void>(`${base}/links/takedown`, {
      method: "POST",
      body: JSON.stringify({ fullShortUrl, reason }),
    }),
  restoreLink: (fullShortUrl: string, reason?: string) =>
    request<void>(`${base}/links/restore`, {
      method: "POST",
      body: JSON.stringify({ fullShortUrl, reason }),
    }),

  getSiteStats: (startDate: string, endDate: string) =>
    request<SiteStatsVO>(`${base}/stats/site${buildQuery({ startDate, endDate })}`),
  /** 任意分组的统计，不要求是自己的分组 */
  getGroupStats: (gid: string, startDate: string, endDate: string) =>
    request<LinkStatsVO>(`${base}/stats/group${buildQuery({ gid, startDate, endDate })}`),
  getGroupAccessRecords: (gid: string, startDate: string, endDate: string, current: number, size: number) =>
    request<PageResult<LinkStatsAccessRecordVO>>(
      `${base}/stats/group/access-record${buildQuery({ gid, startDate, endDate, current, size })}`,
    ),
  /** 任意短链接的统计，gid 由后端反查 */
  getLinkStats: (fullShortUrl: string, startDate: string, endDate: string) =>
    request<LinkStatsVO>(`${base}/stats/link${buildQuery({ fullShortUrl, startDate, endDate })}`),
  getLinkAccessRecords: (fullShortUrl: string, startDate: string, endDate: string, current: number, size: number) =>
    request<PageResult<LinkStatsAccessRecordVO>>(
      `${base}/stats/link/access-record${buildQuery({ fullShortUrl, startDate, endDate, current, size })}`,
    ),

  getAuditLogs: (current = 1, size = 20) =>
    request<PageResult<AdminAuditLogVO>>(`${base}/audit-logs${buildQuery({ current, size })}`),
};
