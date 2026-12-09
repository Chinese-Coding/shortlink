import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { BarChart3, ExternalLink, Pencil, Plus, Recycle } from "lucide-react";
import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { adminApi } from "../../api/admin";
import type { LinkPageVO } from "../../api/types";
import { Button, buttonClassName } from "../../components/ui/Button";
import { Card, CardContent } from "../../components/ui/Card";
import { useConfirm } from "../../components/ui/Confirm";
import { CopyButton } from "../../components/ui/CopyButton";
import { Input } from "../../components/ui/Input";
import { Pager } from "../../components/ui/Pager";
import { QueryState } from "../../components/ui/QueryState";
import { Select } from "../../components/ui/Select";
import { useToast } from "../../components/ui/Toast";
import { useDebouncedValue } from "../../hooks/useDebouncedValue";
import { toAbsoluteShortUrl } from "../../lib/shortUrl";

export function LinksPage() {
  const queryClient = useQueryClient();
  const { notify } = useToast();
  const confirm = useConfirm();
  const [searchParams, setSearchParams] = useSearchParams();
  const selectedGid = searchParams.get("gid") ?? "";
  const page = Number(searchParams.get("page") ?? "1");
  const keyword = searchParams.get("q") ?? "";
  // 输入框用本地状态，停止输入 300ms 后才写进 URL 并触发查询
  const [keywordInput, setKeywordInput] = useState(keyword);
  const debouncedKeyword = useDebouncedValue(keywordInput.trim());

  const groupsQuery = useQuery({ queryKey: ["groups"], queryFn: adminApi.getGroups });
  const groups = groupsQuery.data ?? [];
  const gid = selectedGid || groups[0]?.gid || "";
  const linksQuery = useQuery({
    queryKey: ["links", gid, page, keyword],
    enabled: Boolean(gid),
    queryFn: () => adminApi.getLinks(gid, page, 10, undefined, keyword),
  });
  const linkPage = linksQuery.data;
  const links = linkPage?.records ?? [];

  const recycleMutation = useMutation({
    mutationFn: (link: LinkPageVO) => adminApi.moveToRecycleBin(link.gid, link.fullShortUrl),
    onSuccess: () => {
      notify("已移入回收站", "success");
      void queryClient.invalidateQueries({ queryKey: ["links"] });
    },
  });

  useEffect(() => {
    if (debouncedKeyword !== keyword) updateParam("q", debouncedKeyword);
    // 只在防抖后的值变化时同步，updateParam 每次渲染都会重建，不放进依赖
  }, [debouncedKeyword]);

  async function moveToRecycleBin(link: LinkPageVO) {
    const ok = await confirm({
      title: "移入回收站",
      message: `移入回收站后「${link.fullShortUrl}」会停止跳转，之后可以在回收站恢复。`,
      confirmText: "移入回收站",
      danger: true,
    });
    if (ok !== null) recycleMutation.mutate(link);
  }

  function updateParam(key: string, value: string) {
    const next = new URLSearchParams(searchParams);
    if (value) next.set(key, value);
    else next.delete(key);
    if (key !== "page") next.set("page", "1");
    // 搜索词变化不额外产生浏览历史
    setSearchParams(next, { replace: key === "q" });
  }

  return (
    <div className="grid gap-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold text-slate-950">链接管理</h1>
          <p className="mt-1 text-sm text-slate-500">按分组筛选、编辑和回收短链接</p>
        </div>
        <Link className={buttonClassName()} to="/dashboard/links/create">
          <Plus className="h-4 w-4" />
          创建链接
        </Link>
      </div>
      <Card>
        <CardContent>
          <div className="grid gap-3 md:grid-cols-[240px_1fr]">
            <Select value={gid} onChange={(event) => updateParam("gid", event.target.value)}>
              {groups.map((group) => (
                <option key={group.gid} value={group.gid}>
                  {group.name}
                </option>
              ))}
            </Select>
            <Input
              value={keywordInput}
              onChange={(event) => setKeywordInput(event.target.value)}
              placeholder="搜索短链接、原始链接或描述"
            />
          </div>
        </CardContent>
      </Card>
      <Card>
        <CardContent>
          {links.length ? (
            <>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[980px] text-left text-sm">
                  <thead className="border-b border-slate-200 text-slate-500">
                    <tr>
                      <th className="py-3">短链接</th>
                      <th className="py-3">原始链接</th>
                      <th className="py-3">访问</th>
                      <th className="py-3">有效期</th>
                      <th className="py-3 text-right">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    {links.map((link) => {
                      const absoluteShortUrl = toAbsoluteShortUrl(link.fullShortUrl);
                      return (
                      <tr key={link.id} className="border-b border-slate-100">
                        <td className="py-3">
                          <div className="max-w-[240px] truncate font-medium text-slate-950">
                            {absoluteShortUrl}
                          </div>
                          <div className="mt-1 text-xs text-slate-500">{link.describe || "未填写描述"}</div>
                        </td>
                        <td className="py-3">
                          <div className="max-w-[320px] truncate text-slate-600">{link.originUrl}</div>
                        </td>
                        <td className="py-3 text-slate-600">
                          PV {link.totalPv ?? 0} / UV {link.totalUv ?? 0}
                        </td>
                        <td className="py-3 text-slate-500">{link.validDate || "按服务端规则"}</td>
                        <td className="py-3">
                          <div className="flex justify-end gap-2">
                            <CopyButton text={absoluteShortUrl} label="复制" />
                            <a
                              href={absoluteShortUrl}
                              target="_blank"
                              rel="noreferrer"
                              className={buttonClassName("ghost", "h-10 w-10 px-0")}
                              aria-label="打开短链接"
                            >
                              <ExternalLink className="h-4 w-4" />
                            </a>
                            <Link
                              to={`/dashboard/links/edit?gid=${encodeURIComponent(link.gid)}&fullShortUrl=${encodeURIComponent(link.fullShortUrl)}`}
                              className={buttonClassName("ghost", "h-10 w-10 px-0")}
                              aria-label="编辑短链接"
                            >
                              <Pencil className="h-4 w-4" />
                            </Link>
                            <Link
                              to={`/dashboard/analytics?gid=${encodeURIComponent(link.gid)}&fullShortUrl=${encodeURIComponent(link.fullShortUrl)}`}
                              className={buttonClassName("ghost", "h-10 w-10 px-0")}
                              aria-label="查看访问分析"
                            >
                              <BarChart3 className="h-4 w-4" />
                            </Link>
                            <Button
                              variant="ghost"
                              className="h-10 w-10 px-0"
                              aria-label="移入回收站"
                              disabled={recycleMutation.isPending}
                              onClick={() => void moveToRecycleBin(link)}
                            >
                              <Recycle className="h-4 w-4 text-red-600" />
                            </Button>
                          </div>
                        </td>
                      </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
              <Pager
                page={page}
                pages={linkPage?.pages}
                total={linkPage?.total}
                onChange={(next) => updateParam("page", String(next))}
              />
            </>
          ) : (
            <QueryState
              isLoading={groupsQuery.isLoading || linksQuery.isLoading}
              error={groupsQuery.error ?? linksQuery.error}
              onRetry={() => void (groupsQuery.error ? groupsQuery.refetch() : linksQuery.refetch())}
              emptyText={keyword ? "没有匹配的链接" : "暂无链接"}
            />
          )}
        </CardContent>
      </Card>
    </div>
  );
}
