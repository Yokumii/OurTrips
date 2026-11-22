# OurTrips 原生移动端接入指南（iOS / Android）

OurTrips 采用单仓库、单 Cloudflare Worker 部署与同一套 D1/R2 数据。本文约定 `ios/` 与 `android/` 原生工程的技术选型、平台坑点与 V1 实施边界；所有接口路径、字段定义与状态码以 [API 协议](./api.md) 为单一事实源，本文不重复罗列。

## 仓库目录约定

- `src/worker/`、`src/shared/`、`src/client/`、`src/vendor/`：现有后端与 Web 实现。
- `ios/`、`android/`：新增原生工程目录（独立构建，各自维护与 [`src/shared/types.ts`](../src/shared/types.ts) 对齐的 Codable / Kotlinx Serialization 模型）。
- 接口域名使用现有 Worker 部署 origin（生产 `https://trips.yokumi.cn`），调试环境通过 Build Config / Scheme 注入本地或测试地址，不在业务代码里写死。
- iOS 使用构建参数 `OURTRIPS_API_ORIGIN`（本机 `.xcconfig` 或 CI 环境变量传给 `xcodebuild`），不提供运行时查看或修改地址的入口，深链接也不能切换后端。具体配置见 [iOS README](../ios/README.md#快速运行)。该参数会进入安装包，不是秘密或认证凭据。

## V1 核心技术选型

| 维度 | V1 方案 | 说明 |
| --- | --- | --- |
| 认证 | **Bearer Token**（复用后端 `sessions` 表） | 登录/注册带 `X-Auth-Mode: bearer`，存入 Keychain / EncryptedSharedPreferences，API 与图片请求统一注入 `Authorization: Bearer` |
| 数据读取 | 全量空间快照 `GET /spaces/{slug}/snapshot` | 写操作成功后刷新快照；按空间持久化一份本地快照供冷启动首屏展示 |
| 详情与表单 UI | 纯原生实现 | 直接消费快照 DTO，不嵌入 Web fragment / WebView |
| 地图引擎 | **Mapbox Maps SDK**（iOS / Android） | 与 Web 视觉一致，原生支持 WGS-84；未配置 Token 时降级为轻量预览/列表 |
| 图片处理 | 客户端预处理 + Worker 鉴权代理 | 主图 ≤ 2048 px JPEG（剥离 EXIF GPS），缩略图 480 × 480 px JPEG |
| 写入策略 | 在线提交 | 无离线写入队列，发布表单在失败时保留已上传 `mediaIds` 以便重试 |

## 认证与多空间状态

1. **Token 获取与存储**
   - 登录（`POST /api/auth/login`）与注册（`POST /api/auth/register`）必须带上请求头 `X-Auth-Mode: bearer`，持久化返回的 `token`。
   - 服务端启用 30 天滑动续期（剩余不足 15 天时自动顺延），客户端无需实现 Refresh Token 逻辑。
   - iOS 存 Keychain，Android 存 EncryptedSharedPreferences / Keystore。
2. **统一鉴权拦截（API + 私有图片）**
   - 所有私有图片地址都是相对路径（`/api/spaces/{slug}/media/{id}`），必须基于当前 origin 拼接并附带 `Authorization: Bearer <token>`。
   - **iOS**：在 `URLSession` 和图片加载库（如 Kingfisher `ImageDownloadRequestModifier` / Nuke `DataLoader`）共享同一份 Token 注入器。
   - **Android**：Retrofit 与 Coil/Glide 共享同一个带 `AuthInterceptor` 的 `OkHttpClient`。
3. **启动与空间切换**
   - 启动若有本地 Token，请求 `GET /api/auth/me` 校验有效性并拉取最新 `spaces` 列表；`user == null` 或任意受保护接口返回 `401` 时清理本地 Token 与私有缓存并回到登录页。
   - 收到 `403` 表示当前空间无权限或被移出，仅切换至其他可用空间或提示无权限，不要全局登出。
   - 空间选择顺序：注册后优先用 `defaultSpaceSlug`；登录后优先恢复上次选中且仍有效的空间，否则取列表首项。
4. **缓存隔离与退出登录**
   - 本地快照缓存和磁盘图片缓存按 `(origin, userId, spaceSlug)` 命名空间隔离（媒体响应带 1 年 `immutable` 缓存头），切换账号、退出登录或失去空间访问权时清除对应缓存。
   - 退出登录时以 **best-effort** 调用 `POST /api/auth/logout`（带当前 Bearer Token），无论网络是否成功均清理本地 Token 与缓存并回到登录页，不因弱网阻断用户退出。

## 地图、坐标系与地理资产

1. **Mapbox Maps SDK 构建与运行期两类 Token**
   - **构建期下载 Token（`sk.xxx`）**：Mapbox Maps SDK v11（SPM / Gradle Maven）拉取二进制依赖需要账号级 Secret Downloads Token，仅配置在本机 `~/.netrc` 或 CI 环境变量中，**不得提交到仓库**。
   - **运行期地图 Token（`pk.xxx`）**：从空间快照的 `effectiveMapboxToken` 读取，不写死在客户端里；切换空间时若 Token 变化需同步更新 SDK 配置。
2. **无 Token 降级**
   - 当 `effectiveMapboxToken` 为空字符串时，不初始化 Mapbox 在线瓦片，降级展示空间足迹概览/地点与旅程列表，并在设置页引导管理员配置空间 Mapbox Token。
3. **坐标系与路线绘制**
   - 后端与 Mapbox 均使用 **WGS-84**，不要做 GCJ-02 偏移转换（若后续引入高德/Apple MapKit 等中国大陆底图，再在渲染层单独转换，绝不将 GCJ-02 坐标写回后端）。
   - `RouteSegment.coordinates` 是 `[longitude, latitude]`（GeoJSON 顺序），映射到原生 `CLLocationCoordinate2D(latitude:longitude:)` / `Point.fromLngLat(lng, lat)` 时注意顺序。
   - `straight: true` 且 `mode` 为 `plane`/`ferry` 时按虚线大圆弧绘制；`car`/`train` 且 `straight: true` 表示真实路线尚未拉取完成，先画临时虚线，待后台同步或手动调用 `POST /routes/sync` 刷新快照后自动替换为真实路径。
4. **城市迷雾与足迹数据**
   - Web 端的城市级迷雾与年度足迹图依赖 [`public/map/cities.json`](../public/map/cities.json)（370 个中国地级市简化边界 + 1,453 个海外世界网格）。
   - V1 若实现城市迷雾，可随 App 内置该 JSON 或按需从 `${origin}/map/cities.json` 拉取并本地缓存；也可将迷雾与年度回顾作为 V1.1 阶段能力，先跑通地图点位、路线与记录闭环。

## 照片预处理与发布闭环

### 1. 选图与预处理（客户端完成）

1. 读取原图元数据中的拍摄时间（`DateTimeOriginal`）与 GPS 经纬度，用于预填记录时间与地点推荐/新建坐标。
2. 校正 EXIF 方向，将 HEIC/HEIF/RAW 等格式统一转码为 **JPEG**，重新编码时剥离原始 EXIF GPS 隐私信息。
3. 缩放尺寸约定（保持三端清晰度与流量平衡）：
   - **主图（`file`）**：最长边 ≤ `2048 px`，JPEG 质量约 `0.85`。
   - **缩略图（`thumb`）**：`480 × 480 px` 居中裁切 JPEG（兼顾手机 `@3x` 九宫格、日历与地图相框清晰度，单张约 25–45 KB）。
   - 上传时一并提交处理后的 `width`、`height` 表单字段。

### 2. 上传、取消清理与提交记录

1. 按张调用 `POST /api/spaces/{slug}/media`，记录成功返回的 `media.id`；单张失败允许仅重试失败项。
2. 用户在发布前移除刚上传的照片或取消整次发布时，调用 `DELETE /api/spaces/{slug}/media/{mediaId}` 清理未绑定文件（best-effort）。
3. 如需新建地点先调 `POST /places`，再调 `POST /moments` 提交 `occurredAt`、`placeId`、`tripId`、`text`、`cost` 与按展示顺序排列的 `mediaIds`。
4. 提交失败时保留已上传 `mediaIds` 避免重复上传；成功后刷新空间快照。

### 3. 示例图片（SVG）兼容提醒

`POST /api/spaces/{slug}/seed-demo` 导入的示例旅程照片为 **`image/svg+xml`**，而 iOS `UIImage` 与 Android `BitmapFactory` 默认均不支持直接解码 SVG：

- **Android**：Coil 添加 `coil-svg` 解码器即可原生支持。
- **iOS**：接入 SVG 解码器（如 `SDWebImageSVGCoder` / `SVGKit`），或针对 `mimeType == "image/svg+xml"` 使用轻量 `WKWebView` / 占位卡片渲染，避免演示数据图裂。

## 客户端实现要点

- **日期与时区**：保留服务端返回的 `dateKey`（分组/日历/旅程归属均用它）与原始 `occurredAt` 字符串；展示记录时间时按 `occurredAt` 自带偏移格式化，不要先转成设备本地时区再截取日期，否则跨时区旅行记录会串天。
- **PATCH 三态编码**：Swift / Kotlin 请求模型需区分“未修改（不编码该 key）”与“显式清空（编码为 `null`）”。例如 Swift 可用自定义 `PatchField<T>`（`.unchanged` / `.null` / `.value(T)`），Kotlin 可用对应 sealed class + 自定义 Serializer。尤其是编辑记录正文而不改图片时，**不要编码 `mediaIds` 字段**；仅在用户增删/排序照片时才提交完整的 `mediaIds` 保留列表。
- **旅程关联**：旅程下展示的记录与顺序直接读取服务端 `TripDTO.momentIds`（并从快照 `moments` 映射），不要自己在客户端按 `moment.tripId == trip.id` 过滤，否则会漏掉未显式指定 `tripId` 但落在日期区间内的记录。
- **总花费汇总**：与 Web 端保持同一口径——按币种分别汇总，总花费 = 独立账单净额（`expense` 累加、`refund` 扣减）+ 记录附带 `moment.cost.amount`。
- **地点创建延迟**：创建地点时若 `province` 与 `city` 均为空，后端在命中内置 38 城之外会同步请求外部逆地理接口，可能增加 1–2 秒耗时，移动端若已通过系统逆地理拿到省市可直接传入以加速保存。

## V1 落地顺序与后续演进

**推荐实施顺序**：先在一个平台（iOS 或 Android）完整跑通核心闭环，再按同样分层落地另一平台：

> 登录 / 注册 → 空间切换与快照加载 → Mapbox 地图（点位 + 路线 + 无 Token 降级） → 旅程与地点详情 → 选图预处理上传 → 发布 / 编辑记录与账单

**V1 明确不做，按需在后续版本补充**：

| 能力 | 何时补 |
| --- | --- |
| 列表分页、增量同步与 ETag | 单空间快照体积明显影响首屏耗时时 |
| 离线草稿箱与冲突同步 | 明确有弱网/无网强记录需求时再设计同步协议与版本号 |
| 写入幂等键 | 配合离线重试队列一起引入 |
| 稳定业务错误码 `code` | 需要针对具体错误类型做客户端精细交互分流时 |
| 账单编辑（`PATCH /bills/{id}`） | 产品需要修改已有账单时 |
| Universal Links / App Links 唤起邀请页 | iOS 端已支持 `ourtrips://invite/<CODE>` 与 Universal Links（需在 Worker 配置 `APPLE_TEAM_ID` 或 `APPLE_APP_ID` 启用 AASA）；Android 按需补充 `assetlinks.json` |
| 旅程剧场播放与视频导出 | iOS 端已原生实现旅程回放、沉浸放映与 `AVAssetWriter` H.264 MP4 视频导出（含 9:16 安全区 / 16:9 横屏与视频章节目录）；Android 按平台图形能力补充 |
