import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { KeyRound, Link as LinkIcon, Lock, Unlock } from "lucide-react";
import { FormEvent, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { superApi } from "../../api/super";
import { PERMISSION, type AdminUserVO } from "../../api/types";
import { Badge } from "../../components/ui/Badge";
import { Button, buttonClassName } from "../../components/ui/Button";
import { Card, CardContent } from "../../components/ui/Card";
import { useConfirm } from "../../components/ui/Confirm";
import { Dialog } from "../../components/ui/Dialog";
import { Field } from "../../components/ui/Field";
import { Input } from "../../components/ui/Input";
import { Pager } from "../../components/ui/Pager";
import { QueryState } from "../../components/ui/QueryState";
import { useToast } from "../../components/ui/Toast";
import { useDebouncedValue } from "../../hooks/useDebouncedValue";
import { formatDateTime } from "../../lib/date";
import { useAuth } from "../../store/auth";
import { RequirePermission } from "./RequirePermission";

const USER_DISABLED = 1;

export function SuperUsersPage() {
  return (
    <RequirePermission permission={PERMISSION.USER_READ}>
      <SuperUsersContent />
    </RequirePermission>
  );
}

function SuperUsersContent() {
  const queryClient = useQueryClient();
  const { notify } = useToast();
  const confirm = useConfirm();
  const { hasPermission } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const page = Number(searchParams.get("page") ?? "1");
  const [keyword, setKeyword] = useState(searchParams.get("q") ?? "");
  const debouncedKeyword = useDebouncedValue(keyword.trim());
  const [resetTarget, setResetTarget] = useState<AdminUserVO | null>(null);

  const usersQuery = useQuery({
    queryKey: ["super-users", page, debouncedKeyword],
    queryFn: () => superApi.getUsers(page, 10, debouncedKeyword || undefined),
  });
  const users = usersQuery.data?.records ?? [];

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ["super-users"] });
  const statusMutation = useMutation({
    mutationFn: ({ user, disable }: { user: AdminUserVO; disable: boolean }) =>
      disable ? superApi.disableUser(user.username) : superApi.enableUser(user.username),
    onSuccess: (_data, { disable }) => {
      notify(disable ? "用户已禁用" : "用户已启用", "success");
      void invalidate();
    },
  });

  function changeKeyword(value: string) {
    setKeyword(value);
    const next = new URLSearchParams(searchParams);
    if (value.trim()) next.set("q", value.trim());
    else next.delete("q");
    next.set("page", "1");
    setSearchParams(next, { replace: true });
  }

  function changePage(nextPage: number) {
    const next = new URLSearchParams(searchParams);
    next.set("page", String(nextPage));
    setSearchParams(next);
  }

  async function toggleStatus(user: AdminUserVO) {
    const disable = user.status !== USER_DISABLED;
    const ok = await confirm({
      title: disable ? "禁用用户" : "启用用户",
      message: disable
        ? `禁用后「${user.username}」的会话和 API Token 立即失效，其全部短链接停止跳转。`
        : `启用后「${user.username}」可以重新登录，其短链接恢复跳转。`,
      confirmText: disable ? "禁用" : "启用",
      danger: disable,
    });
    if (ok !== null) statusMutation.mutate({ user, disable });
  }

  const canDisable = hasPermission(PERMISSION.USER_DISABLE);
  const canReset = hasPermission(PERMISSION.USER_RESET_PASSWORD);
  const canReadLinks = hasPermission(PERMISSION.LINK_READ_ALL);

  return (
    <div className="grid gap-6">
      <div>
        <h1 className="text-2xl font-semibold text-slate-950">用户管理</h1>
        <p className="mt-1 text-sm text-slate-500">查看用户、禁用账号、重置密码，所有操作都会写入审计日志</p>
      </div>
      <Card>
        <CardContent>
          <Input
            value={keyword}
            onChange={(event) => changeKeyword(event.target.value)}
            placeholder="按用户名搜索"
            className="md:max-w-sm"
          />
        </CardContent>
      </Card>
      <Card>
        <CardContent>
          {users.length ? (
            <>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[760px] text-left text-sm">
                  <thead className="border-b border-slate-200 text-slate-500">
                    <tr>
                      <th className="py-3">用户名</th>
                      <th className="py-3">姓名</th>
                      <th className="py-3">角色</th>
                      <th className="py-3">状态</th>
                      <th className="py-3">注册时间</th>
                      <th className="py-3 text-right">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    {users.map((user) => {
                      const isSuperAdmin = user.role === "SUPER_ADMIN";
                      const disabled = user.status === USER_DISABLED;
                      return (
                        <tr key={user.id} className="border-b border-slate-100">
                          <td className="py-3 font-medium text-slate-950">{user.username}</td>
                          <td className="py-3 text-slate-600">{user.realName || "-"}</td>
                          <td className="py-3">
                            {isSuperAdmin ? <Badge tone="blue">超级管理员</Badge> : <Badge>普通用户</Badge>}
                          </td>
                          <td className="py-3">
                            {disabled ? <Badge tone="red">已禁用</Badge> : <Badge tone="green">正常</Badge>}
                          </td>
                          <td className="py-3 text-slate-500">{formatDateTime(user.createTime)}</td>
                          <td className="py-3">
                            <div className="flex justify-end gap-2">
                              {canReadLinks ? (
                                <Link
                                  to={`/dashboard/super/links?username=${encodeURIComponent(user.username)}`}
                                  className={buttonClassName("ghost", "h-10 w-10 px-0")}
                                  aria-label="查看短链接"
                                  title="查看短链接"
                                >
                                  <LinkIcon className="h-4 w-4" />
                                </Link>
                              ) : null}
                              {/* 后端拒绝操作超管账号，这里直接不展示按钮 */}
                              {canReset && !isSuperAdmin ? (
                                <Button
                                  variant="ghost"
                                  className="h-10 w-10 px-0"
                                  aria-label="重置密码"
                                  title="重置密码"
                                  onClick={() => setResetTarget(user)}
                                >
                                  <KeyRound className="h-4 w-4" />
                                </Button>
                              ) : null}
                              {canDisable && !isSuperAdmin ? (
                                <Button
                                  variant="ghost"
                                  className="h-10 w-10 px-0"
                                  aria-label={disabled ? "启用用户" : "禁用用户"}
                                  title={disabled ? "启用用户" : "禁用用户"}
                                  disabled={statusMutation.isPending}
                                  onClick={() => void toggleStatus(user)}
                                >
                                  {disabled ? (
                                    <Unlock className="h-4 w-4 text-emerald-600" />
                                  ) : (
                                    <Lock className="h-4 w-4 text-red-600" />
                                  )}
                                </Button>
                              ) : null}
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
                pages={usersQuery.data?.pages}
                total={usersQuery.data?.total}
                onChange={changePage}
              />
            </>
          ) : (
            <QueryState
              isLoading={usersQuery.isLoading}
              error={usersQuery.error}
              onRetry={() => void usersQuery.refetch()}
              emptyText="没有匹配的用户"
            />
          )}
        </CardContent>
      </Card>
      <ResetPasswordDialog user={resetTarget} onClose={() => setResetTarget(null)} />
    </div>
  );
}

function ResetPasswordDialog({ user, onClose }: { user: AdminUserVO | null; onClose: () => void }) {
  const { notify } = useToast();
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const resetMutation = useMutation({
    meta: { silentError: true },
    mutationFn: () => superApi.resetPassword(user?.username ?? "", password),
    onSuccess: () => {
      notify("密码已重置，该用户需要重新登录", "success");
      close();
    },
    onError: (err) => setError(err instanceof Error ? err.message : "重置失败"),
  });

  function close() {
    setPassword("");
    setError("");
    onClose();
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    // 与后端 resetPassword 的长度校验保持一致
    if (password.length < 8 || password.length > 72) {
      setError("密码长度应为 8-72 个字符");
      return;
    }
    setError("");
    resetMutation.mutate();
  }

  return (
    <Dialog open={Boolean(user)} title={`重置「${user?.username ?? ""}」的密码`} onClose={close}>
      <form className="grid gap-4" onSubmit={submit}>
        <Field label="新密码" error={error}>
          <Input
            type="password"
            autoComplete="new-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
        </Field>
        <p className="text-xs text-slate-500">重置后该用户的所有会话会失效。</p>
        <div className="flex justify-end gap-2">
          <Button variant="secondary" onClick={close}>
            取消
          </Button>
          <Button type="submit" disabled={resetMutation.isPending}>
            重置密码
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
