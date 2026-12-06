#!/usr/bin/env node

import { spawnSync } from "node:child_process";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join, resolve } from "node:path";

const root = resolve(import.meta.dirname, "..");
const androidDir = resolve(root, "android");
const mainSrcDir = resolve(androidDir, "app/src/main/java/cn/yokumi/ourtrips");
const args = new Set(process.argv.slice(2));
const shouldWriteFormat = args.has("--write");
const skipSpotless = args.has("--skip-spotless");

const errors = [];

function walkKotlinFiles(dir) {
  if (!existsSync(dir)) return [];
  const results = [];
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const fullPath = join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...walkKotlinFiles(fullPath));
    } else if (entry.isFile() && entry.name.endsWith(".kt")) {
      results.push(fullPath);
    }
  }
  return results.sort();
}

function parseCssBlockHexTokens(css, selectorRegex) {
  const match = css.match(selectorRegex);
  const map = new Map();
  if (!match) return map;
  for (const m of match[1].matchAll(
    /(--color-[\w-]+)\s*:\s*(#[0-9a-fA-F]{6})\s*;/g,
  )) {
    map.set(m[1], m[2].toLowerCase());
  }
  return map;
}

function parseComposeColorHex(ktText, valName) {
  const re = new RegExp(
    `val\\s+${valName}\\s*=\\s*Color\\(0xFF([0-9a-fA-F]{6})\\)`,
  );
  const m = ktText.match(re);
  return m ? `#${m[1].toLowerCase()}` : null;
}

function parseStringXmlKeys(xmlText) {
  const keys = [];
  for (const m of xmlText.matchAll(/<string\s+name="([^"]+)"/g)) {
    keys.push(m[1]);
  }
  return keys;
}

// 1. Verify Android designsystem Color.kt & YearPalette.kt parity with Web tokens.css & shared geo.ts
const colorKtPath = resolve(mainSrcDir, "core/designsystem/Color.kt");
const yearPaletteKtPath = resolve(
  mainSrcDir,
  "core/designsystem/YearPalette.kt",
);
const colorKtText = readFileSync(colorKtPath, "utf8");
const yearPaletteKtText = readFileSync(yearPaletteKtPath, "utf8");
const cssText = readFileSync(
  resolve(root, "src/client/styles/tokens.css"),
  "utf8",
);
const geoText = readFileSync(resolve(root, "src/shared/geo.ts"), "utf8");

const lightCssHex = parseCssBlockHexTokens(cssText, /:root\s*\{([^}]+)\}/);
const darkCssHex = parseCssBlockHexTokens(
  cssText,
  /:root\[data-scheme="dark"\]\s*\{([^}]+)\}/,
);

const lightTokenPairs = [
  ["PaperBackground", "--color-bg"],
  ["PaperSurface", "--color-surface"],
  ["PaperBorder", "--color-border"],
  ["PaperInlineFill", "--color-inline"],
  ["Ink", "--color-tx"],
  ["InkSecondary", "--color-tx-2"],
  ["InkTertiary", "--color-tx-3"],
  ["Good", "--color-good"],
  ["Warn", "--color-warn"],
  ["Danger", "--color-danger"],
];

for (const [ktVal, cssToken] of lightTokenPairs) {
  const androidHex = parseComposeColorHex(colorKtText, ktVal);
  const cssHex = lightCssHex.get(cssToken);
  if (!androidHex) {
    errors.push(`Android Color.kt missing token: ${ktVal}`);
  } else if (cssHex && androidHex !== cssHex) {
    errors.push(
      `Token mismatch: Android ${ktVal} is ${androidHex}, but tokens.css ${cssToken} is ${cssHex}`,
    );
  }
}

const darkTokenPairs = [
  ["CharcoalBackground", "--color-bg"],
  ["CharcoalSurface", "--color-surface"],
  ["CharcoalBorder", "--color-border"],
  ["CharcoalInlineFill", "--color-inline"],
  ["CharcoalInk", "--color-tx"],
  ["CharcoalInkSecondary", "--color-tx-2"],
  ["CharcoalInkTertiary", "--color-tx-3"],
];

for (const [ktVal, cssToken] of darkTokenPairs) {
  const androidHex = parseComposeColorHex(colorKtText, ktVal);
  const cssHex = darkCssHex.get(cssToken);
  if (!androidHex) {
    errors.push(`Android Color.kt missing dark token: ${ktVal}`);
  } else if (cssHex && androidHex !== cssHex) {
    errors.push(
      `Dark token mismatch: Android ${ktVal} is ${androidHex}, but tokens.css dark ${cssToken} is ${cssHex}`,
    );
  }
}

const ktYearBlock = yearPaletteKtText.match(
  /val\s+YearPaletteHex:\s*List<String>\s*=\s*listOf\(([\s\S]*?)\)/,
);
const tsYearBlock = geoText.match(
  /export\s+const\s+YEAR_COLORS\s*=\s*\[([\s\S]*?)\]/,
);
if (!ktYearBlock || !tsYearBlock) {
  errors.push(
    "Unable to locate YearPaletteHex or YEAR_COLORS for parity check",
  );
} else {
  const ktYears = [...ktYearBlock[1].matchAll(/#[0-9a-fA-F]{6}/g)].map((m) =>
    m[0].toLowerCase(),
  );
  const tsYears = [...tsYearBlock[1].matchAll(/#[0-9a-fA-F]{6}/g)].map((m) =>
    m[0].toLowerCase(),
  );
  if (JSON.stringify(ktYears) !== JSON.stringify(tsYears)) {
    errors.push(
      `Year palette mismatch: YearPaletteHex (${ktYears.join(", ")}) != YEAR_COLORS (${tsYears.join(", ")})`,
    );
  }
}

// 2. Verify bundled cities.json parity with public/map/cities.json
const webCities = readFileSync(resolve(root, "public/map/cities.json"));
const androidCities = readFileSync(
  resolve(androidDir, "app/src/main/assets/cities.json"),
);
if (!webCities.equals(androidCities)) {
  errors.push(
    "GeoJSON drift: android/app/src/main/assets/cities.json differs from public/map/cities.json",
  );
}

// 3. Enforce core architecture boundaries
const coreFiles = walkKotlinFiles(resolve(mainSrcDir, "core"));
for (const file of coreFiles) {
  const content = readFileSync(file, "utf8");
  if (/^import\s+cn\.yokumi\.ourtrips\.feature\./m.test(content)) {
    errors.push(
      `Layer violation: ${file.slice(root.length + 1)} imports from feature/`,
    );
  }
}

const designSystemFiles = walkKotlinFiles(
  resolve(mainSrcDir, "core/designsystem"),
);
for (const file of designSystemFiles) {
  const content = readFileSync(file, "utf8");
  if (/^import\s+cn\.yokumi\.ourtrips\.core\.model\./m.test(content)) {
    errors.push(
      `Layer violation: ${file.slice(root.length + 1)} imports from core/model/`,
    );
  }
}

// 4. Verify bilingual strings.xml key parity
const zhStringsPath = resolve(
  androidDir,
  "app/src/main/res/values/strings.xml",
);
const enStringsPath = resolve(
  androidDir,
  "app/src/main/res/values-en/strings.xml",
);
const zhKeys = new Set(parseStringXmlKeys(readFileSync(zhStringsPath, "utf8")));
const enKeys = new Set(parseStringXmlKeys(readFileSync(enStringsPath, "utf8")));
for (const key of zhKeys) {
  if (!enKeys.has(key)) {
    errors.push(
      `strings.xml parity: key "${key}" missing in values-en/strings.xml`,
    );
  }
}
for (const key of enKeys) {
  if (!zhKeys.has(key)) {
    errors.push(
      `strings.xml parity: extra key "${key}" in values-en/strings.xml`,
    );
  }
}

// 5. Verify android/version.properties parity with package.json and .release-please-manifest.json
const versionPropertiesPath = resolve(androidDir, "version.properties");
if (!existsSync(versionPropertiesPath)) {
  errors.push(
    "Missing required Android version file: android/version.properties",
  );
} else {
  const pkgVersion = JSON.parse(
    readFileSync(resolve(root, "package.json"), "utf8"),
  ).version;
  const manifestPath = resolve(root, ".release-please-manifest.json");
  const versionProps = readFileSync(versionPropertiesPath, "utf8");
  const versionMatch = versionProps.match(/^\s*VERSION_NAME\s*=\s*([^\s#]+)/m);
  if (!versionMatch) {
    errors.push("android/version.properties must define VERSION_NAME");
  } else if (versionMatch[1] !== pkgVersion) {
    errors.push(
      `Version mismatch: android/version.properties VERSION_NAME (${versionMatch[1]}) != package.json version (${pkgVersion})`,
    );
  }
  if (existsSync(manifestPath)) {
    const manifestVersion = JSON.parse(readFileSync(manifestPath, "utf8"))["."];
    if (manifestVersion !== pkgVersion) {
      errors.push(
        `Version mismatch: .release-please-manifest.json (${manifestVersion}) != package.json version (${pkgVersion})`,
      );
    }
  }
}

// 6. Run Gradle Spotless (ktlint) when Java + Android SDK environment is present
const hasJava =
  spawnSync("java", ["-version"], { encoding: "utf8" }).status === 0;
const localPropsPath = resolve(androidDir, "local.properties");
const hasAndroidSdk = Boolean(
  process.env.ANDROID_HOME ||
    process.env.ANDROID_SDK_ROOT ||
    existsSync(localPropsPath),
);
let spotlessRan = false;

if (!skipSpotless && hasJava && hasAndroidSdk) {
  spotlessRan = true;
  const gradleCmd = process.platform === "win32" ? "gradlew.bat" : "./gradlew";
  const task = shouldWriteFormat ? ":spotlessApply" : ":spotlessCheck";
  const gradleArgs = [task, "--no-daemon", "--console=plain"];
  const localPropsText = existsSync(localPropsPath)
    ? readFileSync(localPropsPath, "utf8")
    : "";
  if (!localPropsText.includes("ourtrips.apiOrigin=")) {
    gradleArgs.push("-Pourtrips.apiOrigin=https://ci.invalid");
  }

  const res = spawnSync(gradleCmd, gradleArgs, {
    cwd: androidDir,
    shell: process.platform === "win32",
    stdio: shouldWriteFormat ? "inherit" : "pipe",
    encoding: "utf8",
  });

  if (res.error || res.status !== 0) {
    if (shouldWriteFormat) {
      if (res.error) {
        console.error(res.error.message);
      }
      process.exit(res.status ?? 1);
    }
    const detail =
      res.error?.message ||
      res.stderr ||
      res.stdout ||
      `exit code ${res.status}`;
    errors.push(
      `Kotlin format/lint issues found (run "pnpm format:android" to fix):\n${detail}`,
    );
  }
}

if (errors.length > 0) {
  console.error("Android quality gate failed:\n");
  for (const e of errors) {
    console.error(`  - ${e}`);
  }
  process.exit(1);
} else {
  const allKtCount = walkKotlinFiles(resolve(androidDir, "app/src")).length;
  console.log(
    `Android quality gate passed (${allKtCount} Kotlin files, Color/YearPalette tokens, cities.json, layer boundaries, strings.xml, version.properties${spotlessRan ? ", spotless/ktlint" : ", spotless skipped"}).`,
  );
}
