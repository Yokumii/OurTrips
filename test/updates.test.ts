import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { WorkerEnv } from "../src/worker/env.ts";
import { createApp } from "../src/worker/index.ts";

const release = {
  tag_name: "v1.10.0",
  body: "改进旅行记录体验",
  html_url: "https://github.com/Yokumii/OurTrips/releases/tag/v1.10.0",
  published_at: "2026-11-29T00:00:00Z",
  draft: false,
  prerelease: false,
  assets: [{ name: "OurTrips-unsigned.ipa", state: "uploaded" }],
};

describe("Public iOS update source", () => {
  const app = createApp();
  const fetchMock = vi.fn<typeof fetch>();
  const match = vi.fn();
  const put = vi.fn();
  let pending: Promise<unknown>[];

  function request(path = "/api/updates/ios", env: Partial<WorkerEnv> = {}) {
    return app.request(
      `https://trips.example.com${path}`,
      undefined,
      env as WorkerEnv,
      {
        waitUntil: (promise: Promise<unknown>) => pending.push(promise),
        passThroughOnException() {},
      } as unknown as ExecutionContext,
    );
  }

  beforeEach(() => {
    pending = [];
    fetchMock.mockReset();
    match.mockReset().mockResolvedValue(undefined);
    put.mockReset().mockResolvedValue(undefined);
    vi.stubGlobal("fetch", fetchMock);
    vi.stubGlobal("caches", { default: { match, put } });
    vi.spyOn(console, "error").mockImplementation(() => {});
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("serves release metadata without auth or D1 and caches only validated metadata", async () => {
    fetchMock.mockResolvedValue(
      Response.json({ ...release, irrelevant: true }),
    );
    const response = await request("/api/updates/ios?ignored=1");
    await Promise.all(pending);

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual(release);
    expect(response.headers.get("Cache-Control")).toBe("public, max-age=300");
    expect(response.headers.has("Set-Cookie")).toBe(false);
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.github.com/repos/Yokumii/OurTrips/releases/latest",
      expect.objectContaining({
        headers: {
          Accept: "application/vnd.github+json",
          "User-Agent": "OurTrips-Update-Check",
          "X-GitHub-Api-Version": "2022-11-28",
        },
        signal: expect.any(AbortSignal),
      }),
    );
    expect(put).toHaveBeenCalledOnce();
    const [cacheKey, cached] = put.mock.calls[0]!;
    expect(cacheKey.url).toBe("https://trips.example.com/api/updates/ios");
    expect(await cached.json()).toEqual(release);
  });

  it("attaches optional GITHUB_TOKEN when configured", async () => {
    fetchMock.mockResolvedValue(Response.json(release));
    const response = await request("/api/updates/ios", {
      GITHUB_TOKEN: "  ghp_example_token  ",
    });
    await Promise.all(pending);

    expect(response.status).toBe(200);
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.github.com/repos/Yokumii/OurTrips/releases/latest",
      expect.objectContaining({
        headers: {
          Accept: "application/vnd.github+json",
          "User-Agent": "OurTrips-Update-Check",
          "X-GitHub-Api-Version": "2022-11-28",
          Authorization: "Bearer ghp_example_token",
        },
      }),
    );
  });

  it("uses the edge cache without requesting GitHub", async () => {
    match.mockResolvedValue(Response.json(release));
    const response = await request();
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual(release);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("reports missing releases instead of claiming the client is current", async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 404 }));
    const response = await request();
    expect(response.status).toBe(404);
    expect(await response.json()).toEqual({ error: "尚无可用的正式版本" });
    expect(put).not.toHaveBeenCalled();
  });

  it.each([
    { draft: true },
    { prerelease: true },
    { tag_name: "v1.10.0-beta.1" },
    { tag_name: "v01.10.0" },
    { html_url: "https://example.com/download" },
    { published_at: "invalid" },
    { assets: [] },
    { assets: [{ name: "OurTrips-unsigned.ipa", state: "new" }] },
  ])("rejects invalid or unavailable iOS releases: %j", async (overrides) => {
    fetchMock.mockResolvedValue(Response.json({ ...release, ...overrides }));
    const response = await request();
    expect(response.status).toBe(502);
    expect(put).not.toHaveBeenCalled();
  });

  it("reports upstream rate limiting as a failure eligible for client fallback", async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 403 }));
    const response = await request();
    expect(response.status).toBe(502);
    expect(put).not.toHaveBeenCalled();
  });

  it("reports network errors and malformed responses without caching them", async () => {
    fetchMock.mockRejectedValueOnce(new Error("timeout"));
    expect((await request()).status).toBe(502);
    fetchMock.mockResolvedValueOnce(new Response("not JSON"));
    expect((await request()).status).toBe(502);
    expect(put).not.toHaveBeenCalled();
  });
});
