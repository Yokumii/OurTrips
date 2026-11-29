import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { cloudflare } from "@cloudflare/vite-plugin";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

const rootDir = fileURLToPath(new URL(".", import.meta.url));
const localWranglerPath = path.resolve(rootDir, "wrangler.local.jsonc");
const cfD1DatabaseId = process.env.CF_D1_DATABASE_ID?.trim();
const cfCustomDomain = process.env.CF_CUSTOM_DOMAIN?.trim();

export default defineConfig({
  plugins: [
    react(),
    cloudflare({
      ...(fs.existsSync(localWranglerPath)
        ? { configPath: "./wrangler.local.jsonc" }
        : {}),
      config(workerConfig) {
        if (cfD1DatabaseId && workerConfig.d1_databases?.length) {
          workerConfig.d1_databases = workerConfig.d1_databases.map((db) => ({
            ...db,
            database_id: cfD1DatabaseId,
          }));
        }
        if (cfCustomDomain) {
          workerConfig.routes = [
            { pattern: cfCustomDomain, custom_domain: true },
          ];
        }
      },
    }),
  ],
  resolve: {
    alias: {
      "@": path.resolve(rootDir, "src"),
      "@shared": path.resolve(rootDir, "src/shared"),
      "@client": path.resolve(rootDir, "src/client"),
      "@worker": path.resolve(rootDir, "src/worker"),
    },
  },
  server: {
    port: 5173,
  },
});
