import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Ban, BarChart3, RotateCcw } from "lucide-react";
import { FormEvent, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { superApi } from "../../api/super";
import { LINK_STATUS, PERMISSION, type AdminLinkVO } from "../../api/types";
import { Button, buttonClassName } from "../../components/ui/Button";
import { Card, CardContent } from "../../components/ui/Card";
import { useConfirm } from "../../components/ui/Confirm";
import { EmptyState } from "../../components/ui/EmptyState";
import { Input } from "../../components/ui/Input";
import { Pager } from "../../components/ui/Pager";
import { QueryState } from "../../components/ui/QueryState";
import { Select } from "../../components/ui/Select";
import { useToast } from "../../components/ui/Toast";
import { formatDateTime } from "../../lib/date";
import { toAbsoluteShortUrl } from "../../lib/shortUrl";
import { useAuth } from "../../store/auth";
import { LinkStatusBadge } from "../links/LinkStatusBadge";
import { RequirePermission } from "./RequirePermission";

type TargetType = "username" | "gid";

export function SuperLinksPage() {
  return (
    <RequirePermission permission={PERMISSION.LINK_READ_ALL}>
      <SuperLinksContent />
    </RequirePermission>
  );
}

/** 统计详情页地址；按用户查询时带上用户名，详情页用它显示所有者和返回链接 */
function statsDetailPath(link: AdminLinkVO, target: { type: TargetType; value: string }) {
  const params = new URLSearchParams({ fullShortUrl: link.fullShortUrl });
  if (target.type === "username") params.set("username", target.value);
  return `/dashboard/super/stats/detail?${params.toString()}`;
}

/** 从 URL 读取当前查询对象，username 和 gid 只取一个 */
function readTarget(searchParams: URLSearchParams): { type: TargetType; value: string } {
  const gid = searchParams.get("gid");
  if (gid) return { type: "gid", value: gid };
  return { type: "username", value: searchParams.get("username") ?? "" };
}

function SuperLinksContent() {
  const queryClient = useQueryClient();
  const { notify } = useToast();
  const confirm = useConfirm();
  const { hasPermission } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const target = readTarget(searchParams);
  const page = Number(searchParams.get("page") ?? "1");
  // 输入框的草稿，点“查询”才写进 URL，避免每次按键都请求
  const [draftType, setDraftType] = useState<TargetType>(target.type);
  const [draftValue, setDraftValue] = useState(target.value);

  const linksQuery = useQuery({
    queryKey: ["super-links", target.type, target.value, page],
    enabled: Boolean(target.value),
    queryFn: () =>
      superApi.getLinks(
        target.type === "gid" ? { gid: target.value } : { username: target.value },
        page,
        10,
      ),
  });
  const links = linksQuery.data?.records ?? [];

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ["super-links"] });
  const takedownMutation = useMutation({
    mutationFn: ({ link, reason }: { link: AdminLinkVO; reason: string }) =>
      superApi.takedownLink(link.fullShortUrl, reason || undefined),
    onSuccess: () => {
      notify("短链接已下架", "success");
      void invalidate();
    },
  });
  const restoreMutation = useMutation({
    mutationFn: ({ link, reason }: { link: AdminLinkVO; reason: string }) =>
      superApi.restoreLink(link.fullShortUrl, reason || undefined),
    onSuccess: () => {
      notify("已撤销下架，链接回到所有者的回收站", "success");
      void invalidate();
    },
  });

  function submit(event: FormEvent) {
    event.preventDefault();
    const value = draftValue.trim();
    const next = new URLSearchParams();
    if (value) next.set(draftType, value);
    next.set("page", "1");
    setSearchParams(next);
  }

  function changePage(nextPage: number) {
    const next = new URLSearchParams(searchParams);
    next.set("page", String(nextPage));
    setSearchParams(next);
  }

  async function takedown(link: AdminLinkVO) {
    const reason = await confirm({
      title: "下架短链接",
      message: `下架后「${link.fullShortUrl}」立即停止跳转，所有者无法自行恢复或删除。`,
      confirmText: "下架",
      danger: true,
      reasonPlaceholder: "下架原因（会写入审计日志）",
    });
    if (reason !== null) takedownMutation.mutate({ link, reason });
  }

  async function restore(link: AdminLinkVO) {
    const reason = await confirm({
      title: "撤销下架",
      message: `「${link.fullShortUrl}」会进入所有者的回收站，由所有者决定是否恢复。`,
      confirmText: "撤销下架",
      reasonPlaceholder: "撤销原因（可选）",
    });
    if (reason !== null) restoreMutation.mutate({ link, reason });
  }

  const canTakedown = hasPermission(PERMISSION.LINK_TAKEDOWN);
  const pending = takedownMutation.isPending || restoreMutation.isPending;

  return (
    <div className="grid gap-6">
      <div>
        <h1 className="text-2xl font-semibold text-slate-950">短链接审查</h1>
        <p className="mt-1 text-sm text-slate-500">按用户或分组查看短链接，下架违规链接</p>
      </div>
      <Card>
        <CardContent>
          <form className="grid gap-3 md:grid-cols-[160px_1fr_auto]" onSubmit={submit}>
            <Select value={draftType} onChange={(event) => setDraftType(event.target.value as TargetType)}>
              <option value="username">按用户名</option>
              <option value="gid">按分组标识</option>
            </Select>
            <Input
              value={draftValue}
              onChange={(event) => setDraftValue(event.target.value)}
              placeholder={draftType === "gid" ? "分组标识，例如 public（匿名创建的链接）" : "用户名"}
            />
            <Button type="submit">查询</Button>
          </form>
        </CardContent>
      </Card>
      <Card>
        <CardContent>
          {!target.value ? (
            <EmptyState title="输入用户名或分组标识后查询" />
          ) : links.length ? (
            <>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[900px] text-left text-sm">
                  <thead className="border-b border-slate-200 text-slate-500">
                    <tr>
                      <th className="py-3">短链接</th>
                      <th className="py-3">原始链接</th>
                      <th className="py-3">状态</th>
                      <th className="py-3">创建时间</th>
                      <th className="py-3 text-right">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    {links.map((link) => (
                      <tr key={link.fullShortUrl} className="border-b border-slate-100">
                        <td className="py-3">
                          <div className="max-w-[240px] truncate font-medium text-slate-950">
                            {toAbsoluteShortUrl(link.fullShortUrl)}
                          </div>
                          <div className="mt-1 text-xs text-slate-500">{link.describe || "未填写描述"}</div>
                        </td>
                        <td className="py-3">
                          {/* 审查场景不提供直接打开原始链接的按钮，避免误点恶意地址 */}
                          <div className="max-w-[340px] truncate text-slate-600" title={link.originUrl}>
                            {link.originUrl}
                          </div>
                        </td>
                        <td className="py-3">
                          <LinkStatusBadge status={link.enableStatus} banned={link.banned} />
                        </td>
                        <td className="py-3 text-slate-500">{formatDateTime(link.createTime)}</td>
                        <td className="py-3">
                          <div className="flex justify-end gap-2">
                            <Link
                              to={statsDetailPath(link, target)}
                              className={buttonClassName("ghost", "h-10 w-10 px-0")}
                              aria-label="查看统计"
                              title="查看统计"
                            >
                              <BarChart3 className="h-4 w-4" />
                            </Link>
                            {canTakedown && link.enableStatus === LINK_STATUS.TAKEN_DOWN ? (
                              <Button variant="secondary" disabled={pending} onClick={() => void restore(link)}>
                                <RotateCcw className="h-4 w-4" />
                                撤销下架
                              </Button>
                            ) : null}
                            {canTakedown && link.enableStatus !== LINK_STATUS.TAKEN_DOWN ? (
                              <Button variant="danger" disabled={pending} onClick={() => void takedown(link)}>
                                <Ban className="h-4 w-4" />
                                下架
                              </Button>
                            ) : null}
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pager page={page} pages={linksQuery.data?.pages} total={linksQuery.data?.total} onChange={changePage} />
            </>
          ) : (
            <QueryState
              isLoading={linksQuery.isLoading}
              error={linksQuery.error}
              onRetry={() => void linksQuery.refetch()}
              emptyText="没有找到短链接"
            />
          )}
        </CardContent>
      </Card>
    </div>
  );
}
