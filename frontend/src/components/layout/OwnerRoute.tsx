import { Navigate, Outlet, useLocation } from "react-router-dom";
import { PERMISSION } from "../../api/types";
import { useAuth } from "../../store/auth";
import { EmptyState } from "../ui/EmptyState";

/**
 * 只有能管理自己短链接的用户（普通用户）才能进入的页面。
 * 超管没有这个权限，直接跳到用户管理；后端也会拒绝超管的写操作。
 */
export function OwnerRoute() {
  const { user, hasPermission } = useAuth();
  const { pathname } = useLocation();
  if (!user) return <EmptyState title="正在加载..." />;
  if (hasPermission(PERMISSION.OWN_LINK_MANAGE)) return <Outlet />;
  // 超管：个人统计页跳到全站统计，其他页面跳到用户管理
  if (hasPermission(PERMISSION.USER_READ)) {
    const target = pathname.startsWith("/dashboard/analytics") ? "/dashboard/super/stats" : "/dashboard/super/users";
    return <Navigate to={target} replace />;
  }
  return <EmptyState title="没有访问该页面的权限" />;
}
