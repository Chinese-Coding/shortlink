import { createBrowserRouter, RouterProvider } from "react-router-dom";
import { DashboardLayout } from "../components/layout/DashboardLayout";
import { OwnerRoute } from "../components/layout/OwnerRoute";
import { ProtectedRoute } from "../components/layout/ProtectedRoute";
import { PublicLayout } from "../components/layout/PublicLayout";

function RouteFallback() {
  return <div className="grid min-h-64 place-items-center text-sm text-slate-500">正在加载页面...</div>;
}

const router = createBrowserRouter(
  [
    {
      element: <PublicLayout />,
      HydrateFallback: RouteFallback,
      children: [
        {
          index: true,
          lazy: async () => ({
            Component: (await import("../features/public/PublicHomePage")).PublicHomePage,
          }),
        },
        {
          path: "login",
          lazy: async () => ({ Component: (await import("../features/auth/LoginPage")).LoginPage }),
        },
        {
          path: "register",
          lazy: async () => ({ Component: (await import("../features/auth/RegisterPage")).RegisterPage }),
        },
      ],
    },
    {
      path: "dashboard",
      element: (
        <ProtectedRoute>
          <DashboardLayout />
        </ProtectedRoute>
      ),
      HydrateFallback: RouteFallback,
      children: [
        {
          // 管理自己短链接的页面，只有普通用户能进；超管会被重定向到用户管理
          element: <OwnerRoute />,
          children: [
            {
              index: true,
              lazy: async () => ({
                Component: (await import("../features/dashboard/DashboardPage")).DashboardPage,
              }),
            },
            {
              path: "groups",
              lazy: async () => ({ Component: (await import("../features/groups/GroupsPage")).GroupsPage }),
            },
            {
              path: "links",
              lazy: async () => ({ Component: (await import("../features/links/LinksPage")).LinksPage }),
            },
            {
              path: "links/create",
              lazy: async () => ({
                Component: (await import("../features/links/LinkCreatePage")).LinkCreatePage,
              }),
            },
            {
              path: "links/edit",
              lazy: async () => ({ Component: (await import("../features/links/LinkEditPage")).LinkEditPage }),
            },
            {
              path: "recycle",
              lazy: async () => ({
                Component: (await import("../features/recycle/RecycleBinPage")).RecycleBinPage,
              }),
            },
            {
              path: "developer/token",
              lazy: async () => ({
                Component: (await import("../features/developer/TokensPage")).TokensPage,
              }),
            },
            {
              path: "analytics",
              lazy: async () => ({
                Component: (await import("../features/analytics/AnalyticsPage")).AnalyticsPage,
              }),
            },
            {
              path: "ai-chat",
              lazy: async () => ({ Component: (await import("../features/ai/AiChatPage")).AiChatPage }),
            },
          ],
        },
        {
          path: "profile",
          lazy: async () => ({ Component: (await import("../features/profile/ProfilePage")).ProfilePage }),
        },
        {
          path: "super/users",
          lazy: async () => ({
            Component: (await import("../features/super/SuperUsersPage")).SuperUsersPage,
          }),
        },
        {
          path: "super/links",
          lazy: async () => ({
            Component: (await import("../features/super/SuperLinksPage")).SuperLinksPage,
          }),
        },
        {
          path: "super/stats",
          lazy: async () => ({
            Component: (await import("../features/super/SiteStatsPage")).SiteStatsPage,
          }),
        },
        {
          path: "super/stats/detail",
          lazy: async () => ({
            Component: (await import("../features/super/SuperStatsDetailPage")).SuperStatsDetailPage,
          }),
        },
        {
          path: "super/audit-logs",
          lazy: async () => ({
            Component: (await import("../features/super/AuditLogsPage")).AuditLogsPage,
          }),
        },
      ],
    },
  ],
  { basename: "/app" },
);

export function AppRouter() {
  return <RouterProvider router={router} />;
}
