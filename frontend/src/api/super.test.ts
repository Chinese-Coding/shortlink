import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { superApi } from "./super";

function ok(data: unknown) {
  return new Response(JSON.stringify({ code: "0", data }), { status: 200 });
}

describe("superApi", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn());
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("queries links by exactly one of username or gid", async () => {
    vi.mocked(fetch).mockImplementation(async () => ok({ records: [], total: 0, size: 10, current: 1, pages: 0 }));

    await superApi.getLinks({ username: "alice" }, 2, 10);
    await superApi.getLinks({ gid: "public" });

    expect(vi.mocked(fetch).mock.calls[0][0]).toBe(
      "/api/short-link/admin/v1/super/links?username=alice&current=2&size=10",
    );
    expect(vi.mocked(fetch).mock.calls[1][0]).toBe(
      "/api/short-link/admin/v1/super/links?gid=public&current=1&size=10",
    );
  });

  it("encodes the username in user action paths", async () => {
    vi.mocked(fetch).mockImplementation(async () => ok(null));

    await superApi.disableUser("a/b");

    const [url, init] = vi.mocked(fetch).mock.calls[0];
    expect(url).toBe("/api/short-link/admin/v1/super/users/a%2Fb/disable");
    expect(init?.method).toBe("POST");
  });
});
