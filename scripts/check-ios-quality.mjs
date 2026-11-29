#!/usr/bin/env node

import { spawnSync } from "node:child_process";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join, resolve } from "node:path";

const root = resolve(import.meta.dirname, "..");
const iosDir = resolve(root, "ios");
const args = new Set(process.argv.slice(2));
const shouldWriteFormat = args.has("--write");
const requestedFiles = process.argv.slice(2).filter((arg) => arg !== "--write");
for (const file of requestedFiles) {
  if (!file.endsWith(".swift") || !existsSync(resolve(file))) {
    throw new Error(`Expected an existing Swift file, received: ${file}`);
  }
}

const errors = [];

function walkSwiftFiles(dir) {
  const results = [];
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const fullPath = join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...walkSwiftFiles(fullPath));
    } else if (entry.isFile() && entry.name.endsWith(".swift")) {
      results.push(fullPath);
    }
  }
  return results.sort();
}

// 1. Verify Xcode project uses PBXFileSystemSynchronizedRootGroup for OurTrips & OurTripsUITests
const pbxprojPath = resolve(iosDir, "OurTrips.xcodeproj/project.pbxproj");
const pbxprojText = readFileSync(pbxprojPath, "utf8");
const swiftFiles =
  requestedFiles.length > 0
    ? requestedFiles.map((file) => resolve(file))
    : [
        ...walkSwiftFiles(resolve(iosDir, "OurTrips")),
        ...walkSwiftFiles(resolve(iosDir, "OurTripsUITests")),
      ];

if (!pbxprojText.includes("isa = PBXFileSystemSynchronizedRootGroup;")) {
  errors.push(
    "Xcode project: missing PBXFileSystemSynchronizedRootGroup in project.pbxproj",
  );
}
for (const groupPath of ["path = OurTrips;", "path = OurTripsUITests;"]) {
  if (!pbxprojText.includes(groupPath)) {
    errors.push(
      `Xcode project: missing synchronized root group "${groupPath}" in project.pbxproj`,
    );
  }
}

// 2. Verify OTTheme light-mode tokens & year palette match Web tokens.css and shared geo.ts
const themePath = resolve(iosDir, "OurTrips/Core/Theme/Theme.swift");
const themeText = readFileSync(themePath, "utf8");
const cssText = readFileSync(
  resolve(root, "src/client/styles/tokens.css"),
  "utf8",
);
const geoText = readFileSync(resolve(root, "src/shared/geo.ts"), "utf8");

function parseCssRootHexTokens(css) {
  const match = css.match(/:root\s*\{([^}]+)\}/);
  const map = new Map();
  if (!match) return map;
  for (const m of match[1].matchAll(
    /(--color-[\w-]+)\s*:\s*(#[0-9a-fA-F]{6})\s*;/g,
  )) {
    map.set(m[1], m[2].toLowerCase());
  }
  return map;
}

function parseSwiftAdaptiveLightHex(swift, propName) {
  const re = new RegExp(
    `static\\s+let\\s+${propName}\\s*=\\s*Color\\.adaptive\\(\\s*light:\\s*0x([0-9a-fA-F]{6})`,
  );
  const m = swift.match(re);
  return m ? `#${m[1].toLowerCase()}` : null;
}

const cssHex = parseCssRootHexTokens(cssText);
const tokenPairs = [
  ["background", "--color-bg"],
  ["surface", "--color-surface"],
  ["inlineFill", "--color-inline"],
  ["bubbleFill", "--color-hover"],
  ["border", "--color-border"],
  ["ink", "--color-tx"],
  ["inkSecondary", "--color-tx-2"],
  ["inkTertiary", "--color-tx-3"],
  ["good", "--color-good"],
  ["warn", "--color-warn"],
  ["danger", "--color-danger"],
];

for (const [swiftProp, cssToken] of tokenPairs) {
  const swiftVal = parseSwiftAdaptiveLightHex(themeText, swiftProp);
  const cssVal = cssHex.get(cssToken);
  if (!swiftVal) {
    errors.push(`OTTheme.${swiftProp} light hex not found in Theme.swift`);
  } else if (cssVal && swiftVal !== cssVal) {
    errors.push(
      `Token mismatch: OTTheme.${swiftProp} light is ${swiftVal}, but tokens.css ${cssToken} is ${cssVal}`,
    );
  }
}

const swiftYearBlock = themeText.match(
  /static\s+let\s+yearPaletteHex:\s*\[String\]\s*=\s*\[([\s\S]*?)\]/,
);
const tsYearBlock = geoText.match(
  /export\s+const\s+YEAR_COLORS\s*=\s*\[([\s\S]*?)\]/,
);
if (swiftYearBlock && tsYearBlock) {
  const swiftYears = [...swiftYearBlock[1].matchAll(/#[0-9a-fA-F]{6}/g)].map(
    (m) => m[0].toLowerCase(),
  );
  const tsYears = [...tsYearBlock[1].matchAll(/#[0-9a-fA-F]{6}/g)].map((m) =>
    m[0].toLowerCase(),
  );
  if (JSON.stringify(swiftYears) !== JSON.stringify(tsYears)) {
    errors.push(
      `Year palette mismatch: OTTheme.yearPaletteHex (${swiftYears.join(", ")}) != YEAR_COLORS (${tsYears.join(", ")})`,
    );
  }
}

// 3. Verify bundled cities.json parity with public/map/cities.json and Localizable.xcstrings validity
const webCities = readFileSync(resolve(root, "public/map/cities.json"));
const iosCities = readFileSync(
  resolve(iosDir, "OurTrips/Resources/cities.json"),
);
if (!webCities.equals(iosCities)) {
  errors.push(
    "GeoJSON drift: ios/OurTrips/Resources/cities.json differs from public/map/cities.json",
  );
}

const xcstringsPath = resolve(
  iosDir,
  "OurTrips/Resources/Localizable.xcstrings",
);
try {
  const catalog = JSON.parse(readFileSync(xcstringsPath, "utf8"));
  if (!catalog.sourceLanguage || typeof catalog.strings !== "object") {
    errors.push(
      "Localizable.xcstrings is missing required sourceLanguage or strings object",
    );
  }
} catch (err) {
  errors.push(`Localizable.xcstrings is not valid JSON: ${err.message}`);
}

// 4. Verify xcconfig files, version parity, and plist/pbxproj syntax
const backendXcconfigPath = resolve(iosDir, "Config/Backend.xcconfig");
const backendExamplePath = resolve(
  iosDir,
  "Config/Backend.local.xcconfig.example",
);
const versionXcconfigPath = resolve(iosDir, "Config/Version.xcconfig");
if (!existsSync(backendXcconfigPath)) {
  errors.push("Missing required iOS config file: ios/Config/Backend.xcconfig");
} else {
  const backendXcconfig = readFileSync(backendXcconfigPath, "utf8");
  if (!backendXcconfig.includes("Version.xcconfig")) {
    errors.push("ios/Config/Backend.xcconfig must include Version.xcconfig");
  }
  if (!backendXcconfig.includes("Backend.local.xcconfig")) {
    errors.push(
      "ios/Config/Backend.xcconfig must include Backend.local.xcconfig",
    );
  }
}

if (!existsSync(versionXcconfigPath)) {
  errors.push("Missing required iOS config file: ios/Config/Version.xcconfig");
} else {
  const pkgVersion = JSON.parse(
    readFileSync(resolve(root, "package.json"), "utf8"),
  ).version;
  const manifestPath = resolve(root, ".release-please-manifest.json");
  const versionXcconfig = readFileSync(versionXcconfigPath, "utf8");
  const marketingMatch = versionXcconfig.match(
    /^\s*MARKETING_VERSION\s*=\s*([^\s/]+)/m,
  );
  if (!marketingMatch) {
    errors.push("ios/Config/Version.xcconfig must define MARKETING_VERSION");
  } else if (marketingMatch[1] !== pkgVersion) {
    errors.push(
      `Version mismatch: ios/Config/Version.xcconfig MARKETING_VERSION (${marketingMatch[1]}) != package.json version (${pkgVersion})`,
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

if (/^\s*MARKETING_VERSION\s*=/m.test(pbxprojText)) {
  errors.push(
    "Xcode project: remove hardcoded MARKETING_VERSION from project.pbxproj; manage version via ios/Config/Version.xcconfig",
  );
}

if (!existsSync(backendExamplePath)) {
  errors.push(
    "Missing required iOS config template: ios/Config/Backend.local.xcconfig.example",
  );
} else if (
  !readFileSync(backendExamplePath, "utf8").includes("OURTRIPS_API_ORIGIN")
) {
  errors.push(
    "ios/Config/Backend.local.xcconfig.example must define OURTRIPS_API_ORIGIN",
  );
}

if (process.platform === "darwin") {
  for (const plistRel of [
    "OurTrips/Info.plist",
    "OurTrips/OurTrips.entitlements",
    "OurTrips.xcodeproj/project.pbxproj",
  ]) {
    const res = spawnSync("plutil", ["-lint", resolve(iosDir, plistRel)], {
      encoding: "utf8",
    });
    if (res.status !== 0) {
      errors.push(
        `plutil validation failed for ios/${plistRel}: ${res.stderr || res.stdout}`,
      );
    }
  }

  const hasSwiftFormat =
    spawnSync("xcrun", ["--find", "swift-format"], { encoding: "utf8" })
      .status === 0;
  if (hasSwiftFormat) {
    const configPath = resolve(iosDir, ".swift-format");
    if (shouldWriteFormat) {
      const fmtRes = spawnSync(
        "xcrun",
        [
          "swift-format",
          "format",
          "--in-place",
          "--configuration",
          configPath,
          ...swiftFiles,
        ],
        { stdio: "inherit" },
      );
      if (fmtRes.status !== 0) {
        process.exit(fmtRes.status ?? 1);
      }
    }

    const lintRes = spawnSync(
      "xcrun",
      [
        "swift-format",
        "lint",
        "--strict",
        "--configuration",
        configPath,
        ...swiftFiles,
      ],
      { encoding: "utf8" },
    );
    if (lintRes.status !== 0) {
      errors.push(
        `Swift format/lint issues found (run "pnpm format:ios" to fix):\n${lintRes.stderr || lintRes.stdout}`,
      );
    }
  }
}

if (errors.length > 0) {
  console.error("iOS quality gate failed:\n");
  for (const e of errors) {
    console.error(`  - ${e}`);
  }
  process.exit(1);
} else {
  console.log(
    `iOS quality gate passed (${swiftFiles.length} Swift files, OTTheme tokens, cities.json, Localizable.xcstrings, Info.plist, project.pbxproj).`,
  );
}
