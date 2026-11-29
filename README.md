# OurTrips

**多人私密共享旅行地图与记录平台**，基于 **Cloudflare Workers + D1 (SQLite) + R2 + React 19** 构建，并提供 **iOS 26 原生 SwiftUI 客户端**。

所有空间数据、旅行轨迹、照片与账单均受登录态与空间成员权限保护，未登录用户无法访问任何内容或媒体文件。

## 核心能力

### 1. 多空间体系（个人空间 + 组织共享空间）

- **注册即用**：每位用户注册后自动拥有独立的**个人旅行空间**。
- **组织/家庭/情侣空间**：可随时创建多人组织空间，生成带角色（管理员/成员）、有效期与使用次数限制的**8 位邀请码或邀请链接**（支持 Web 链接、iOS Universal Links 与 `ourtrips://invite/{CODE}` Deep Link），同行伙伴一键加入共同记录。
- **空间级数据隔离**：所有地点、旅程、时刻记录、照片与账单严格按 `space_id` 隔离，左上角下拉即可在个人空间与多个组织空间之间无缝切换。

### 2. 旅行地图、城市迷雾与逐站回放

- **双地图引擎**：
  - 配置 Mapbox Access Token 后启用 **Mapbox GL JS v3**（Web）或 **Mapbox Maps SDK v11**（iOS）全屏矢量 3D 地图（支持平面/地球投影、昼夜光照切换、路线开关与城市迷雾开关）。
  - 未配置 Token 时自动切换至内置的**离线中国省市边界矢量足迹模式**，开箱即用。
- **照片画框锚点与多点聚合**：地图锚点直接展示地点首张照片缩略图、年份圆点与照片计数，缩放时自动平滑聚合。
- **多交通方式路线**：
  - **自驾 (`car`)**：自动调用 Valhalla 开源路由引擎计算真实道路轨迹并持久化缓存至 D1 `routes` 表。
  - **火车/高铁 (`train`)**：调用 OpenRailRouting 计算铁路轨迹。
  - **飞机 (`plane`) / 轮渡 (`ferry`)**：自动生成大圆航线弧线。
- **旅程对话流与回放（Trip Player）**：
  - 旅程抽屉采用时间轴对话气泡布局，展示每日照片、文字、美食评价、费用账单及记录人彩色标识（QQ 邮箱账号自动通过同源隐私代理加载高清头像）。
  - 支持**沉浸式逐站回放**：镜头沿真实路线平滑推进，逐站展示当站照片与同行记录；iOS 端额外支持拍立得沉浸放映模式与原生 MP4 回放视频导出。

### 3. 照片 EXIF 自动解析与隐私脱敏上传

- **自动提取拍摄地与时间**：选图后在客户端直接解析 EXIF GPS 坐标与原始拍摄时间，自动回填新地点经纬度与记录日期。
- **自动匹配行政区划**：后端内置中国地级市边界 GeoJSON，新增坐标自动识别所属省/市/区县。
- **隐私脱敏与双规格存储**：客户端通过 Canvas 重新编码为最高 `2048px` 高清图与 `480px` 方形缩略图（自动剥离原始 EXIF GPS 敏感元数据），并上传至私有 R2 存储桶，仅空间成员可通过鉴权接口查看。

### 4. 日历视图与年度/人生回顾

- **日历视图 (`Calendar`)**：按月浏览每日封面照片与记录数，支持桌面月历网格与移动端时间轴列表，点击任意日期打开当日详情抽屉。
- **年度与人生回顾 (`Review`)**：
  - 巨幅照片镂空年份标题与核心统计卡片（时刻、照片、有记录天数、点亮城市、自驾/总里程、按币种分组的累计花销）。
  - **365 天日历马赛克墙**、**年度高光时刻**、**年度足迹版图**、**双栏路线轨迹封面卡**、**衬线体年度美食菜单**（招牌/家常/避雷）以及组织空间的**同行贡献榜**。
  - 支持一键导出高清回顾长图。

## 项目结构

```text
OurTrips/
├── migrations/
│   └── 0001_init.sql             # Cloudflare D1 数据库初始化 Schema
├── public/
│   └── map/cities.json           # 中国地级市与省份行政边界 GeoJSON（迷雾与逆地理编码）
├── scripts/                      # 质量门禁、Token 一致性与数据生成脚本
├── src/
│   ├── shared/                   # 前后端共享 Zod Schema、DTO 类型、地理计算与头像工具
│   ├── vendor/                   # 内置 trip-map 地图/回放引擎与 snap-drawer 手势抽屉
│   ├── worker/                   # Cloudflare Workers (Hono + Drizzle ORM) 后端
│   │   ├── db/                   # D1 表结构定义与首请求自动建表引导
│   │   ├── middleware/           # Cookie / Bearer 双模式鉴权与空间成员权限校验
│   │   ├── routes/               # auth / spaces / content / fragments / avatar 路由
│   │   └── services/             # 密码哈希、路线规划缓存、行政区划匹配、演示数据
│   └── client/                   # React 19 + TypeScript Web 前端
│       ├── components/           # AuthGate / TopBar / TripMapHost / MapStage / CalendarView / ReviewView 等
│       ├── lib/                  # API 客户端、EXIF 解析与图片压缩、头像状态与年度地图生成
│       └── styles/               # 设计 Token (tokens.css) 与模块化样式表
├── ios/                          # iOS 26 原生 SwiftUI + Liquid Glass 客户端工程
├── docs/
│   ├── api.md                    # 后端 HTTP API 接口参考文档
│   └── mobile-integration.md     # 原生移动端接入架构与多端数据约定
├── test/                         # Vitest 全链路 API 与前端契约测试
├── AGENTS.md                     # AI Agent 协作与工程规范
├── DESIGN.md                     # 视觉设计系统与 Token 规范
└── wrangler.jsonc                # Cloudflare Workers / D1 / R2 部署配置
```

## 本地开发与质量检查

### 环境要求

- Node.js >= 22.13（内置 `node:sqlite` 供测试套件使用）
- `pnpm` >= 10

### 启动本地开发

```bash
# 1. 安装依赖
pnpm install

# 2. 启动本地开发服务器（Vite + Cloudflare Workers 本地 D1 / R2 模拟）
pnpm dev
```

Worker 会在首次请求时自动在本地模拟 D1 中初始化所有数据表（`src/worker/services/bootstrap.ts`），无需手动执行迁移即可直接打开浏览器注册账号或点击**「导入演示旅程」**体验完整功能。

### 常用工程命令

```bash
# 运行完整 CI 质量门禁（Lint + Typecheck + Token 一致性 + 测试 + 依赖检查 + 构建）
pnpm check:ci

# 代码与文档格式检查 / 自动修复
pnpm lint
pnpm format

# TypeScript 类型检查与 Vitest 测试
pnpm typecheck
pnpm test

# 检查 tokens.css 与 DESIGN.md 颜色变量一致性
pnpm check:tokens

# 检查锁文件同步、Knip 死代码分析与安全漏洞
pnpm check:deps
```

### 可选环境变量（`.dev.vars`）

在项目根目录创建 `.dev.vars` 可配置本地 Worker 环境变量：

```ini
# 站点级默认 Mapbox Token（也可在 Web/iOS「空间设置」中按空间单独配置）
MAPBOX_TOKEN=pk.eyJ1Ijoi...

# 注册策略：
# - "invite_only"（默认）：首个用户可直接注册为管理员，后续新用户需凭有效空间邀请码注册
# - "true"：允许任何人自由注册
# - "false"：关闭公开注册，仅允许已有空间邀请码的受邀用户注册
ALLOW_REGISTRATION=invite_only

# iOS Universal Links 关联域名配置（可选）
APPLE_TEAM_ID=ABCDE12345
APPLE_APP_ID=ABCDE12345.cn.yokumi.ourtrips
```

## 部署到 Cloudflare

1. **创建生产 D1 数据库与 R2 存储桶**：

   ```bash
   npx wrangler d1 create ourtrips-db
   npx wrangler r2 bucket create ourtrips-media
   ```

2. **注入生产配置**（任选一种方式，无需将真实 ID / 域名提交到仓库）：
   - **构建环境变量**（推荐用于 Cloudflare Workers Builds / CI）：配置 `CF_D1_DATABASE_ID`（必填）与 `CF_CUSTOM_DOMAIN`（可选自定义域名），`pnpm build` 会自动写入构建产物 `dist/ourtrips/wrangler.json`。
   - **本地覆盖文件**：复制 `wrangler.jsonc` 为 `wrangler.local.jsonc`（已加入 `.gitignore`）并填入真实 `database_id` 与 `routes`。

3. **（可选）执行远端 D1 迁移与配置生产密钥**：

   ```bash
   pnpm db:migrate:remote
   npx wrangler secret put MAPBOX_TOKEN
   ```

4. **一键构建并部署**：

   ```bash
   pnpm deploy
   ```

## 文档索引

- [API 接口参考文档](docs/api.md)
- [移动端接入与多端协作规范](docs/mobile-integration.md)
- [iOS 26 原生客户端指南](ios/README.md)
- [设计系统规范](DESIGN.md)
- [仓库开发与 AI 协作指南](AGENTS.md)
