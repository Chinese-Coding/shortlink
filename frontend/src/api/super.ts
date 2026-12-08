import { buildQuery, request } from "./client";
import type { AdminAuditLogVO, AdminLinkVO, AdminUserVO, PageResult } from "./types";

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

  getAuditLogs: (current = 1, size = 20) =>
    request<PageResult<AdminAuditLogVO>>(`${base}/audit-logs${buildQuery({ current, size })}`),
};
