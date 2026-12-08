import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { RotateCcw, Trash2 } from "lucide-react";
import { useState } from "react";
import { adminApi } from "../../api/admin";
import { LINK_STATUS, type LinkPageVO } from "../../api/types";
import { Button } from "../../components/ui/Button";
import { Card, CardContent } from "../../components/ui/Card";
import { useConfirm } from "../../components/ui/Confirm";
import { Pager } from "../../components/ui/Pager";
import { QueryState } from "../../components/ui/QueryState";
import { useToast } from "../../components/ui/Toast";
import { formatTimestamp } from "../../lib/date";
import { LinkStatusBadge } from "../links/LinkStatusBadge";

export function RecycleBinPage() {
  const queryClient = useQueryClient();
  const { notify } = useToast();
  const confirm = useConfirm();
  const [page, setPage] = useState(1);
  const groupsQuery = useQuery({ queryKey: ["groups"], queryFn: adminApi.getGroups });
  const gidList = groupsQuery.data?.map((group) => group.gid) ?? [];
  const recycleQuery = useQuery({
    queryKey: ["recycle-bin", gidList.join(","), page],
    enabled: gidList.length > 0,
    queryFn: () => adminApi.getRecycleBinLinks(gidList, page, 10),
  });

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ["recycle-bin"] });
  const restoreMutation = useMutation({
    mutationFn: (link: LinkPageVO) => adminApi.restoreLink(link.gid, link.fullShortUrl),
    onSuccess: () => {
      notify("短链接已恢复", "success");
      void invalidate();
    },
  });
  const removeMutation = useMutation({
    mutationFn: (link: LinkPageVO) => adminApi.removeLink(link.gid, link.fullShortUrl),
    onSuccess: () => {
      notify("短链接已移除", "success");
      void invalidate();
    },
  });

  const records = recycleQuery.data?.records ?? [];

  async function remove(link: LinkPageVO) {
    const ok = await confirm({
      title: "永久移除",
      message: `移除后「${link.fullShortUrl}」无法恢复，确定继续？`,
      confirmText: "移除",
      danger: true,
    });
    if (ok !== null) removeMutation.mutate(link);
  }

  return (
    <div className="grid gap-6">
      <div>
        <h1 className="text-2xl font-semibold text-slate-950">回收站</h1>
        <p className="mt-1 text-sm text-slate-500">
          恢复或永久移除已回收的短链接。被管理员下架的链接也显示在这里，但不能自行恢复或移除。
        </p>
      </div>
      <Card>
        <CardContent>
          {records.length ? (
            <>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[760px] text-left text-sm">
                  <thead className="border-b border-slate-200 text-slate-500">
                    <tr>
                      <th className="py-3">短链接</th>
                      <th className="py-3">原始链接</th>
                      <th className="py-3">状态</th>
                      <th className="py-3">删除时间</th>
                      <th className="py-3 text-right">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    {records.map((link) => (
                      <tr key={link.id} className="border-b border-slate-100">
                        <td className="py-3 font-medium text-slate-950">{link.fullShortUrl}</td>
                        <td className="py-3 text-slate-500">{link.originUrl}</td>
                        <td className="py-3">
                          <LinkStatusBadge status={link.enableStatus} />
                        </td>
                        <td className="py-3 text-slate-500">{formatTimestamp(link.delTime)}</td>
                        <td className="py-3">
                          {link.enableStatus === LINK_STATUS.TAKEN_DOWN ? (
                            <div className="text-right text-xs text-slate-500">已被管理员下架，如有疑问请联系管理员</div>
                          ) : (
                            <div className="flex justify-end gap-2">
                              <Button
                                variant="secondary"
                                disabled={restoreMutation.isPending}
                                onClick={() => restoreMutation.mutate(link)}
                              >
                                <RotateCcw className="h-4 w-4" />
                                恢复
                              </Button>
                              <Button
                                variant="danger"
                                disabled={removeMutation.isPending}
                                onClick={() => void remove(link)}
                              >
                                <Trash2 className="h-4 w-4" />
                                移除
                              </Button>
                            </div>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pager
                page={page}
                pages={recycleQuery.data?.pages}
                total={recycleQuery.data?.total}
                onChange={setPage}
              />
            </>
          ) : (
            <QueryState
              isLoading={groupsQuery.isLoading || recycleQuery.isLoading}
              error={groupsQuery.error ?? recycleQuery.error}
              onRetry={() => void (groupsQuery.error ? groupsQuery.refetch() : recycleQuery.refetch())}
              emptyText="回收站为空"
            />
          )}
        </CardContent>
      </Card>
    </div>
  );
}
