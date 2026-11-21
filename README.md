# OurTrips

多人私密共享旅行地图与记录平台，支持个人空间与多组织协同编辑，涵盖 3D 交互地图、旅程回放与录屏、美食花销记录、日历视图与年度/人生回顾，可一键部署至 Cloudflare Workers（Static Assets + D1 + R2）。

## 核心功能

- **多空间私密协作**
  - 全站登录校验，支持个人空间与多个组织空间（家庭、情侣、同行好友等）自由切换。
  - 组织管理员可生成邀请链接（`/invite/<CODE>`）邀请成员加入。
  - 所有媒体文件存储于私有 R2 存储桶，经 Worker 校验空间成员身份后流式返回。
- **旅行地图与旅程剧场**
  - **Mapbox GL JS 3D/2D 地图**：支持标准/淡雅/单色/经典风格、地球仪/平面投影、自动/按时间/昼夜光影切换、3D 建筑/道路/POI/交通/地标图层开关、本地 CJK 字体 Worker、照片相框与分类图标聚合、地点搜索、快捷键面板与地图截图。
  - **城市级迷雾（Fog of War）**：内置 `public/map/cities.json`（370 个中国地级市简化 WGS-84 边界与 1,453 个海外世界网格，可通过 `node scripts/generate-city-boundaries.mjs` 重新生成），根据已点亮地点实时渲染 24 级渐变迷雾。
  - **滚动同步聊天流与演示剧场**：旅程详情采用气泡式时间线展示多人图文、美食评分（好吃/还行/踩雷、值/不值）与账单汇总，支持滚动同步路线进度、全屏演示剧场与视频录制。
  - **免 Token 矢量预览模式**：未配置 Mapbox Token 时自动进入交互式矢量足迹预览模式，支持缩放拖拽、地点抽屉、迷雾预览、点选坐标与旅程动画回放。
  - **自动路线规划**：支持 FOSSGIS Valhalla（自驾）与 OpenRailRouting（铁路）自动路径规划并缓存至 D1，长途航线与轮渡以大圆虚线绘制。
- **照片上传与隐私保护**
  - 支持多图拖拽上传，自动解析 EXIF 拍摄时间与 GPS 坐标以辅助定位，同时压缩生成缩略图并剥离上传图片中的 GPS 敏感元数据。
- **日历与年度/人生回顾**
  - **日历**：桌面端圆角照片网格（含第 6 行折叠展开、中国法定节假日/调休角标与侧边日抽屉）；移动端自动切换为月份时间流（Agenda）。
  - **年度 / 人生回顾**：照片拼贴镂空大年份标题、365 天每日方格墙、中国地级市 SVG 足迹地图与常去城市排行双向联动高亮、路线轮廓旅程卡、招牌/家常/避雷美食菜单、组织成员贡献统计与一键导出分享长图。

## 项目结构与接口

Web 与后端保留在同一仓库、同一个 Cloudflare Worker 部署中，按目录划分职责：

- `src/client/`：React Web 页面、交互和浏览器端处理。
- `src/worker/`：Hono API、登录鉴权、业务逻辑与 D1/R2 访问。
- `src/shared/`：Web 与 Worker 共用的数据类型、输入校验和公共计算。
- `src/vendor/`：Web 地图、播放器等实现。

后续 iOS、Android 原生客户端通过同一组 API 接入，共用现有账号、空间与数据。

- [API 协议](./docs/api.md)：现有接口、请求与响应字段、权限、日期及媒体处理规则。
- [原生移动端接入约定](./docs/mobile-integration.md)：代码边界、Bearer Token 认证、Mapbox SDK 与图片处理方案，以及 V1 范围。

## 本地开发

```sh
pnpm install
pnpm dev
```

`@cloudflare/vite-plugin` 会在本地自动模拟 Cloudflare Workers、D1 与 R2，启动后访问 `http://localhost:5173` 注册账号即可使用（支持导入示例旅程快速体验）。

如需启用 Mapbox 3D 地图，可在网页端「空间设置」中填写 Mapbox Public Token，或复制 `.dev.vars.example` 为 `.dev.vars` 并配置 `MAPBOX_TOKEN=pk....`。

## 部署到 Cloudflare Workers

1. 创建 D1 数据库与 R2 存储桶：

```sh
npx wrangler d1 create ourtrips-db
npx wrangler r2 bucket create ourtrips-media
```

2. 将返回的 `database_id` 填入 [wrangler.jsonc](./wrangler.jsonc) 的 `d1_databases[0].database_id`。

3. 执行数据库迁移并部署：

```sh
pnpm db:migrate:remote
pnpm deploy
```

4. 可选环境变量（Cloudflare Dashboard 或 `wrangler secret put`）：
   - `MAPBOX_TOKEN`：全站默认 Mapbox Public Token（也可按空间单独配置）
   - `ALLOW_REGISTRATION`：默认 `true`；设为 `invite_only` 时仅允许通过组织邀请链接注册

## 检查与测试

```sh
pnpm typecheck
pnpm test
pnpm build
```
