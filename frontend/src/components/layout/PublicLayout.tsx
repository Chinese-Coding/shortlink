import { ThemeToggle } from "../ui/ThemeToggle";
import { Link, Outlet } from "react-router-dom";

export function PublicLayout() {
  return (
    <main className="min-h-screen bg-canvas">
      <header className="border-b border-divider bg-surface">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-4">
          <Link to="/" className="text-lg font-semibold text-heading">
            ShortLink
          </Link>
          <nav className="flex items-center gap-2 text-sm">
            <ThemeToggle />
            <Link className="rounded-md px-3 py-2 text-secondary hover:bg-subtle" to="/login">
              登录
            </Link>
            <Link className="rounded-md bg-blue-600 px-3 py-2 text-white" to="/register">
              注册
            </Link>
          </nav>
        </div>
      </header>
      <Outlet />
      <footer className="border-t border-divider bg-surface px-4 py-6 text-center text-sm text-muted">
        ShortLink 短链接管理平台
      </footer>
    </main>
  );
}
