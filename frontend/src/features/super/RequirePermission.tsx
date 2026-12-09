import { EmptyState } from "../../components/ui/EmptyState";
import { useAuth } from "../../store/auth";

/** 前端只负责隐藏入口，接口权限由后端 PermissionInterceptor 校验 */
export function RequirePermission({ permission, children }: { permission: string; children: React.ReactNode }) {
  const { user, hasPermission } = useAuth();
  if (!user) return <EmptyState title="正在加载..." />;
  if (!hasPermission(permission)) return <EmptyState title="没有访问该页面的权限" />;
  return children;
}
