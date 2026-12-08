import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { LinkStatusBadge } from "./LinkStatusBadge";

describe("LinkStatusBadge", () => {
  it("shows enabled for a normal link", () => {
    render(<LinkStatusBadge status={0} />);
    expect(screen.getByText("启用")).toBeInTheDocument();
  });

  it("does not show enabled when the owner is disabled", () => {
    render(<LinkStatusBadge status={0} banned />);
    expect(screen.queryByText("启用")).not.toBeInTheDocument();
    expect(screen.getByText("所有者已禁用")).toBeInTheDocument();
  });

  it("shows both takedown and owner disabled", () => {
    render(<LinkStatusBadge status={2} banned />);
    expect(screen.getByText("管理员下架")).toBeInTheDocument();
    expect(screen.getByText("所有者已禁用")).toBeInTheDocument();
  });
});
