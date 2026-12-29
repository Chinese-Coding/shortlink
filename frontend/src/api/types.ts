export type ApiResult<T> = {
  code: string;
  message?: string;
  data?: T;
  requestId?: string;
};

export type UserLoginVO = { token: string };

export type UserVO = {
  id: string;
  username: string;
  realName?: string;
  phone?: string;
  mail?: string;
  /** USER 或 SUPER_ADMIN */
  role?: string;
  /** 当前角色拥有的权限码 */
  permissions?: string[];
  /** AI 运营助手是否可用 */
  aiEnabled?: boolean;
};

export type UserRegisterReq = {
  username: string;
  password: string;
  realName?: string;
  phone?: string;
  mail?: string;
  /** 邮箱验证码，开启注册邮箱验证时必填 */
  code?: string;
};

export type UserUpdateReq = Omit<UserRegisterReq, "password"> & { password?: string };

export type RegisterOptionsVO = {
  mailVerifyRequired: boolean;
};

export type GroupVO = {
  gid: string;
  name: string;
  sortOrder: number;
  linkCount: number;
  totalPv: number;
  todayPv: number;
};

export type GroupSortReq = {
  gid: string;
  sortOrder: number;
};

export type LinkCreateReq = {
  originUrl: string;
  gid: string;
  createdType?: number;
  validDateType?: number;
  validDate?: string;
  describe?: string;
};

export type LinkUpdateReq = {
  originUrl: string;
  fullShortUrl: string;
  originGid: string;
  gid: string;
  validDateType: number;
  validDate?: string;
  describe?: string;
};

export type LinkCreateVO = {
  gid: string;
  originUrl: string;
  fullShortUrl: string;
};

export type LinkPageVO = {
  id: string;
  domain: string;
  shortUri: string;
  fullShortUrl: string;
  originUrl: string;
  gid: string;
  validDateType: number;
  validDate?: string;
  createTime: string;
  describe?: string;
  favicon?: string;
  totalPv: number;
  totalUv: number;
  totalUip: number;
  todayPv: number;
  todayUv: number;
  todayUip: number;
  delTime?: number;
  /** 0 启用，1 回收站，2 管理员下架 */
  enableStatus?: number;
};

/** 短链接状态，与后端 t_link.enable_status 一致 */
export const LINK_STATUS = { ENABLED: 0, RECYCLED: 1, TAKEN_DOWN: 2 } as const;

/** 权限码，与后端 Permission 枚举一致 */
export const PERMISSION = {
  /** 管理自己的短链接、分组、回收站和 API Token，只有普通用户拥有 */
  OWN_LINK_MANAGE: "own-link:manage",
  USER_READ: "user:read",
  USER_DISABLE: "user:disable",
  USER_RESET_PASSWORD: "user:reset-password",
  LINK_READ_ALL: "link:read-all",
  LINK_TAKEDOWN: "link:takedown",
  AUDIT_READ: "audit:read",
} as const;

export type AdminUserVO = {
  id: string;
  username: string;
  realName?: string;
  role?: string;
  /** 0 正常，1 已禁用 */
  status?: number;
  createTime?: string | number;
};

export type AdminLinkVO = {
  gid: string;
  fullShortUrl: string;
  originUrl: string;
  describe?: string;
  enableStatus: number;
  validDate?: string;
  createTime?: string | number;
  /** 所有者已被禁用，链接无法跳转（不改 enableStatus，单独标记） */
  banned?: boolean;
};

export type AdminAuditLogVO = {
  id: string;
  operatorName: string;
  action: string;
  targetType: string;
  target: string;
  detail?: string;
  createTime?: string | number;
};

export type PageResult<T> = {
  records: T[];
  total: number;
  size: number;
  current: number;
  pages: number;
};

export type TokenVO = {
  id: string;
  tokenMasked: string;
  name: string;
  enableStatus: number;
  validDate?: string;
  describe?: string;
  updateTime?: string;
};

export type TokenCreateReq = {
  name: string;
  describe?: string;
  validDate?: string | null;
};

export type LinkStatsDailyVO = {
  date: string;
  pv: number;
  uv: number;
  uip: number;
};

export type RatioStat = {
  cnt: number;
  ratio: number;
  browser?: string;
  os?: string;
  locale?: string;
  uvType?: string;
  device?: string;
  network?: string;
};

export type TopIpStat = {
  cnt: number;
  ip: string;
};

export type LinkStatsVO = {
  pv: number;
  uv: number;
  uip: number;
  daily?: LinkStatsDailyVO[];
  localeCnStats?: RatioStat[];
  hourStats?: number[];
  topIpStats?: TopIpStat[];
  weekdayStats?: number[];
  browserStats?: RatioStat[];
  osStats?: RatioStat[];
  uvTypeStats?: RatioStat[];
  deviceStats?: RatioStat[];
  networkStats?: RatioStat[];
};

export type LinkStatsAccessRecordVO = {
  uvType?: string;
  browser?: string;
  os?: string;
  ip?: string;
  network?: string;
  device?: string;
  locale?: string;
  visitorId?: string;
  createTime?: string | number;
};

export type AiSession = {
  sessionId: string;
  title: string;
  createTime: string;
  updateTime: string;
};

export type AiMessage = {
  role: "user" | "assistant";
  content: string;
  createTime: string;
};

/** 超管：全站热门短链接 */
export type SiteTopLinkVO = {
  fullShortUrl: string;
  pv: number;
  uv: number;
  gid?: string;
  /** 所有者，匿名创建的链接为 public */
  username?: string;
};

/** 超管：全站统计 */
export type SiteStatsVO = {
  pv: number;
  uv: number;
  uip: number;
  activeLinks: number;
  userCount: number;
  daily: LinkStatsDailyVO[];
  hourStats: number[];
  topLinks: SiteTopLinkVO[];
  browserStats: RatioStat[];
  osStats: RatioStat[];
  deviceStats: RatioStat[];
  networkStats: RatioStat[];
  localeCnStats: RatioStat[];
};
