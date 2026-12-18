import { describe, expect, it } from "vitest";
import { normalizeMail } from "./useMailCode";

describe("normalizeMail", () => {
  it("与后端一致：去空白并转小写", () => {
    expect(normalizeMail("  Alice@Example.COM ")).toBe("alice@example.com");
  });

  it("空值视为空字符串", () => {
    expect(normalizeMail(undefined)).toBe("");
    expect(normalizeMail(null)).toBe("");
  });
});
