import { Hono } from "hono";
import { z } from "zod";
import type { AppEnv } from "../env.ts";

const repository = "Yokumii/OurTrips";
const latestReleaseURL = `https://api.github.com/repos/${repository}/releases/latest`;
const cacheSeconds = 300;
const releaseSchema = z
  .object({
    tag_name: z.string().regex(/^v?(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$/),
    body: z.string().nullable(),
    html_url: z.string().url(),
    published_at: z.iso.datetime(),
    draft: z.literal(false),
    prerelease: z.literal(false),
    assets: z.array(z.object({ name: z.string(), state: z.string() })),
  })
  .refine(
    (release) =>
      release.html_url ===
        `https://github.com/${repository}/releases/tag/${release.tag_name}` &&
      release.assets.some(
        (asset) =>
          asset.name === "OurTrips-unsigned.ipa" && asset.state === "uploaded",
      ),
    {
      message:
        "Release must include a published iOS package and its GitHub page",
    },
  );

export const updateRoutes = new Hono<AppEnv>();

updateRoutes.get("/ios", async (c) => {
  c.header("Cache-Control", "no-store");
  // Public release metadata is independent of sessions and database availability.
  const cache = caches.default;
  const cacheURL = new URL(c.req.url);
  cacheURL.search = "";
  const cacheKey = new Request(cacheURL.toString());
  try {
    const cached = await cache.match(cacheKey);
    if (cached) return cached;

    const headers: Record<string, string> = {
      Accept: "application/vnd.github+json",
      "User-Agent": "OurTrips-Update-Check",
      "X-GitHub-Api-Version": "2022-11-28",
    };
    const githubToken = c.env.GITHUB_TOKEN?.trim();
    if (githubToken) {
      headers.Authorization = `Bearer ${githubToken}`;
    }

    const upstream = await fetch(latestReleaseURL, {
      headers,
      signal: AbortSignal.timeout(5000),
    });
    if (upstream.status === 404) {
      return c.json({ error: "尚无可用的正式版本" }, 404);
    }
    if (!upstream.ok) {
      throw new Error(`GitHub returned HTTP ${upstream.status}`);
    }
    const release = releaseSchema.parse(await upstream.json());
    const response = c.json(release, 200, {
      "Cache-Control": `public, max-age=${cacheSeconds}`,
    });
    c.executionCtx.waitUntil(
      cache.put(cacheKey, response.clone()).catch((error: unknown) => {
        console.error("Update cache write failed:", error);
      }),
    );
    return response;
  } catch (error) {
    console.error("Update source failed:", error);
    return c.json({ error: "暂时无法获取版本信息，请稍后重试" }, 502);
  }
});
