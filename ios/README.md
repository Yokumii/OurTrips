# OurTrips iOS 原生客户端

基于 **SwiftUI + iOS 26 原生 Liquid Glass** 构建的 OurTrips iOS 原生工程，共用现有 Cloudflare Workers API 与 D1/R2 数据。

## 环境要求

- **Xcode 26+**（当前仓库验证于 Xcode 27.2 / iOS 27.2 SDK）
- **最低系统版本**：iOS 26.0

## 快速运行

1. 使用 Xcode 打开 [`OurTrips.xcodeproj`](./OurTrips.xcodeproj)。
2. 选择任意 iPhone 模拟器或真机，直接 `Cmd + R` 运行。
3. 默认连接生产域名 `https://trips.yokumi.cn`；如需连接本地开发的 Worker，可在登录页底部或「空间与设置」中一键切换为 `http://localhost:5173`（或自定义地址）。

## 启用 Mapbox Maps SDK v11（3D 地图）

工程默认内置 **WGS-84 矢量足迹预览模式**（使用随包内置的 `cities.json` 370 个中国地级市边界），无需配置任何 Token 即可直接编译运行。

如需启用完整的 **Mapbox Maps SDK v11 3D 地图**（已预置完整的 `MapboxTravelMapView.swift` 实现，通过 `#if canImport(MapboxMaps)` 自动激活）：

1. 在本机 `~/.netrc` 配置 Mapbox Secret Downloads Token（`sk.xxx`，**切勿提交到仓库**）：

   ```text
   machine api.mapbox.com
   login mapbox
   password sk.你的_MAPBOX_SECRET_DOWNLOADS_TOKEN
   ```

   并设置权限 `chmod 600 ~/.netrc`。

2. 在 Xcode 中打开 `OurTrips.xcodeproj` → 选择项目 `OurTrips` → `Package Dependencies` → 点击 `+`：
   - 仓库地址：`https://github.com/mapbox/mapbox-maps-ios.git`
   - 版本规则：`Up to Next Major Version`（`11.10.0` 及以上）
   - 勾选产品：`MapboxMaps`，添加到 `OurTrips` Target。

3. 在 Web 端或 iOS 端「空间与设置」中填入空间 Mapbox Public Token（`pk.xxx`），或依赖服务端全局 `MAPBOX_TOKEN`。重新运行后地图页将自动切换为 Mapbox 3D 地图引擎。

## 工程结构

- `App/`：`OurTripsApp.swift` 应用入口与全局 Toast / 启动状态。
- `Core/Models/`：`DTOs.swift`（与 `src/shared/types.ts` 严格对齐，含 `PatchField<T>` 三态 PATCH 编码与向后兼容枚举兜底）。
- `Core/Networking/`：`APIClient.swift`（Bearer Token 鉴权、multipart 上传与全量接口封装）。
- `Core/Storage/`：`KeychainStore.swift`、`ServerConfig.swift`、`SnapshotCache.swift`（按 `(origin, userId, spaceSlug)` 隔离缓存）。
- `Core/Media/`：`AuthenticatedImageLoader.swift`（含私有图片鉴权缓存与演示 SVG 兼容渲染）、`PhotoPreprocessor.swift`（EXIF 拍摄时间/GPS 提取 + ≤2048px 清洁 JPEG 转码 + 480×480 缩略图 + GPS 隐私剥离）。
- `Core/Geo/`：`GeoMath.swift`、`ChinaCalendar.swift`（2023–2026 法定节假日与调休）、`CityRegionsStore.swift`（内置 `cities.json` 与城市迷雾计算）。
- `Core/State/`：`AppState.swift` 全局状态与跨 Tab 联动导航。
- `Features/`：
  - `Auth/`：登录、注册、邀请码预览与服务器切换。
  - `Root/`：iOS 26 原生 Liquid Glass 4 Tab 主壳与空间切换胶囊。
  - `Map/`：Mapbox v11 视图、WGS-84 矢量足迹地图、照片相框 Pin 与多档位可拖拽玻璃详情 Sheet。
  - `Trips/`：按年份分组的旅程列表、气泡时间流详情（图文记录 + 账单）与地点详情。
  - `Calendar/`：照片圆角月历网格（含休/班角标）+ 月份时间流。
  - `Review/`：年度/人生回顾（照片镂空大标题、365 天方格墙、城市足迹版图、旅程轨迹轮廓、招牌/家常/避雷美食菜单、组织贡献榜与原生 `ImageRenderer` 长图导出）。
  - `Editors/`：记一笔（多图 EXIF 上传与取消孤儿清理、地图点选坐标）、创建/编辑旅程、记账单、空间设置与邀请管理、全屏缩放相册。
