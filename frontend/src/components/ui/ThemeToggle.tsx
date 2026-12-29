import { Moon, Sun } from "lucide-react";
import { useState } from "react";
import { Button } from "./Button";

export function ThemeToggle() {
  const [dark, setDark] = useState(() => document.documentElement.dataset.theme === "dark");
  const label = dark ? "切换到日间模式" : "切换到夜间模式";
  const Icon = dark ? Sun : Moon;

  function toggle() {
    const theme = dark ? "light" : "dark";
    document.documentElement.dataset.theme = theme;
    setDark(!dark);
    try {
      localStorage.setItem("shortlink.theme", theme);
    } catch {
      // 浏览器禁用本地存储时，本次访问仍可切换主题。
    }
  }

  return (
    <Button variant="ghost" className="h-9 min-w-9 px-0" onClick={toggle} aria-label={label} title={label}>
      <Icon className="h-5 w-5" aria-hidden="true" />
    </Button>
  );
}
