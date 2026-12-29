import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import { DashboardLayout } from "./DashboardLayout";
import { PublicLayout } from "./PublicLayout";

vi.mock("../../store/auth", () => ({
  useAuth: () => ({ hasPermission: () => true }),
}));

afterEach(() => {
  delete document.documentElement.dataset.theme;
  localStorage.removeItem("shortlink.theme");
});

it("shares the selected theme across public and dashboard layouts", () => {
  document.documentElement.dataset.theme = "light";
  const view = render(<MemoryRouter><PublicLayout /></MemoryRouter>);
  fireEvent.click(screen.getByRole("button", { name: "切换到夜间模式" }));
  expect(document.documentElement.dataset.theme).toBe("dark");
  expect(localStorage.getItem("shortlink.theme")).toBe("dark");

  view.rerender(<MemoryRouter><DashboardLayout /></MemoryRouter>);
  fireEvent.click(screen.getByRole("button", { name: "切换到日间模式" }));
  expect(document.documentElement.dataset.theme).toBe("light");
  expect(localStorage.getItem("shortlink.theme")).toBe("light");
});
