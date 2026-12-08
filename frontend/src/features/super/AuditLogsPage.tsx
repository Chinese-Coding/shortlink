import { useQuery } from "@tanstack/react-query";
import { useSearchParams } from "react-router-dom";
import { superApi } from "../../api/super";
import { PERMISSION } from "../../api/types";
import { Card, CardContent } from "../../components/ui/Card";
import { Pager } from "../../components/ui/Pager";
import { QueryState } from "../../components/ui/QueryState";
import { formatDateTime } from "../../lib/date";
import { RequirePermission } from "./RequirePermission";

/** 与后端 SuperAdminServiceImpl 的 ACTION_* 常量对应，未知动作原样展示 */
const ACTION_LABELS: Record<string, string> = {
  USER_DISABLE: "禁用用户",
  USER_ENABLE: "启用用户",
  USER_RESET_PASSWORD: "重置密码",
  LINK_TAKEDOWN: "下架短链接",
  LINK_TAKEDOWN_RESTORE: "撤销下架",
};

export function AuditLogsPage() {
  return (
    <RequirePermission permission={PERMISSION.AUDIT_READ}>
      <AuditLogsContent />
    </RequirePermission>
  );
}

function AuditLogsContent() {
  const [searchParams, setSearchParams] = useSearchParams();
  const page = Number(searchParams.get("page") ?? "1");
  const logsQuery = useQuery({
    queryKey: ["super-audit-logs", page],
    queryFn: () => superApi.getAuditLogs(page, 20),
  });
  const logs = logsQuery.data?.records ?? [];

  return (
    <div className="grid gap-6">
      <div>
        <h1 className="text-2xl font-semibold text-slate-950">审计日志</h1>
        <p className="mt-1 text-sm text-slate-500">超级管理员的全部操作记录</p>
      </div>
      <Card>
        <CardContent>
          {logs.length ? (
            <>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[760px] text-left text-sm">
                  <thead className="border-b border-slate-200 text-slate-500">
                    <tr>
                      <th className="py-3">时间</th>
                      <th className="py-3">操作人</th>
                      <th className="py-3">动作</th>
                      <th className="py-3">对象</th>
                      <th className="py-3">说明</th>
                    </tr>
                  </thead>
                  <tbody>
                    {logs.map((log) => (
                      <tr key={log.id} className="border-b border-slate-100 align-top">
                        <td className="whitespace-nowrap py-3 text-slate-500">{formatDateTime(log.createTime)}</td>
                        <td className="py-3 font-medium text-slate-950">{log.operatorName}</td>
                        <td className="py-3 text-slate-700">{ACTION_LABELS[log.action] ?? log.action}</td>
                        <td className="py-3">
                          <div className="max-w-[260px] break-all text-slate-600">{log.target}</div>
                        </td>
                        <td className="py-3">
                          <div className="max-w-[320px] break-words text-slate-500">{log.detail || "-"}</div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pager
                page={page}
                pages={logsQuery.data?.pages}
                total={logsQuery.data?.total}
                onChange={(next) => setSearchParams({ page: String(next) })}
              />
            </>
          ) : (
            <QueryState
              isLoading={logsQuery.isLoading}
              error={logsQuery.error}
              onRetry={() => void logsQuery.refetch()}
              emptyText="暂无审计记录"
            />
          )}
        </CardContent>
      </Card>
    </div>
  );
}
