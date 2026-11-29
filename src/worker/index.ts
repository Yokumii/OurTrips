import { drizzle } from "drizzle-orm/d1";
import { Hono } from "hono";
import * as schema from "./db/schema.ts";
import type { AppEnv } from "./env.ts";
import { attachUser } from "./middleware/auth.ts";
import { authRoutes } from "./routes/auth.ts";
import { avatarRoutes } from "./routes/avatar.ts";
import { contentRoutes } from "./routes/content.ts";
import { fragmentRoutes } from "./routes/fragments.ts";
import { spaceRoutes } from "./routes/spaces.ts";
import { updateRoutes } from "./routes/updates.ts";
import { ensureSchema } from "./services/bootstrap.ts";

export function createApp() {
  const app = new Hono<AppEnv>();

  app.route("/api/updates", updateRoutes);

  app.use("/api/*", async (c, next) => {
    await ensureSchema(c.env.DB);
    c.set("db", drizzle(c.env.DB, { schema }));
    return next();
  });

  app.use("/api/*", attachUser);

  app.get("/api/health", (c) => c.json({ ok: true, service: "ourtrips" }));

  app.get("/.well-known/apple-app-site-association", (c) => {
    const explicitAppId = c.env.APPLE_APP_ID?.trim();
    const teamId = c.env.APPLE_TEAM_ID?.trim();
    const appID =
      explicitAppId || (teamId ? `${teamId}.cn.yokumi.ourtrips` : "");
    if (!appID) {
      return c.json(
        { error: "Universal Links 未配置 APPLE_APP_ID / APPLE_TEAM_ID" },
        404,
      );
    }
    return c.json(
      {
        applinks: {
          apps: [],
          details: [
            {
              appIDs: [appID],
              components: [
                {
                  "/": "/invite/*",
                  comment: "OurTrips organization invite links",
                },
                { "/": "/s/*", comment: "OurTrips space deep links" },
              ],
            },
          ],
        },
      },
      200,
      { "Cache-Control": "public, max-age=3600" },
    );
  });

  app.route("/api/auth", authRoutes);
  app.route("/api/avatar", avatarRoutes);
  app.route("/api/spaces", spaceRoutes);
  app.route("/api/spaces", contentRoutes);
  app.route("/api/spaces", fragmentRoutes);

  app.notFound((c) => {
    if (c.req.path.startsWith("/api/")) {
      return c.json({ error: "接口不存在" }, 404);
    }
    return c.text("Not Found", 404);
  });

  app.onError((err, c) => {
    console.error("Worker error:", err);
    return c.json({ error: err.message || "服务器内部错误" }, 500);
  });

  return app;
}

const app = createApp();

export default app;
