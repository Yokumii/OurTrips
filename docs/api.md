# OurTrips API 协议

本文是 Web、iOS、Android 共用的后端接口参考，对应实现位于 `src/worker/routes/`，输入校验与 DTO 定义位于 [`src/shared/types.ts`](../src/shared/types.ts)。原生移动端选型与平台注意事项见 [移动端接入指南](./mobile-integration.md)。

## 通用规则

- 生产 origin：`https://trips.yokumi.cn`（以部署配置为准），所有接口路径均以 `/api` 开头，当前无版本前缀。
- 普通请求与响应均为 JSON（`Content-Type: application/json`），图片上传为 `multipart/form-data`，图片读取为二进制流，Web 专用 fragment 为 HTML。
- 空间路径参数使用 `SpaceDTO.slug`，资源修改/删除路径使用资源 `id`，动态参数均需 URL 编码。
- 图片 `url` / `thumbUrl` 为 `/api/...` 相对路径，需基于当前部署 origin 拼接。
- JSON 使用 camelCase；客户端应忽略新增响应字段。当前无分页、增量同步、ETag、幂等键与乐观锁。

错误响应格式为 `{ "error": "..." }`（目前无稳定机器错误码，按 HTTP 状态码分流，`error` 仅用于提示）：

| 状态码 | 含义 |
| --- | --- |
| 200 | 读取、修改或删除成功 |
| 201 | 注册、创建资源或导入示例成功 |
| 400 | 参数校验失败、跨空间引用无效、媒体状态不合法或上传超限 |
| 401 | 未登录、Session 无效或已过期；登录接口也表示邮箱/密码错误 |
| 403 | 无权访问目标空间、无操作权限、禁止无邀请注册或无权操作他人未绑定媒体 |
| 404 | 接口或资源不存在；无效邀请预览也返回 404 |
| 409 | 邮箱已注册 |
| 500 | 未处理的服务端错误 |

## 认证与权限

服务端使用 D1 `sessions` 表存储不透明随机 Token 的 SHA-256 哈希，同时支持两种携带方式（共用同一套 Session 生命周期与撤销机制）：

- **Bearer Token（原生端推荐）**：注册/登录时附加请求头 `X-Auth-Mode: bearer`，响应 JSON 返回 `token` 与 `expiresAt` 且不写 `Set-Cookie`。后续所有 API 与私有图片请求携带 `Authorization: Bearer <token>`。
- **Cookie Session（Web 默认）**：不带 `X-Auth-Mode: bearer` 时，服务端通过 `Set-Cookie` 写入 `ourtrips_session`（`HttpOnly`、`SameSite=Lax`、`Path=/`，HTTPS 下加 `Secure`），JSON 不返回 `token`。

Session 规则：

- 有效期 **30 天**，启用**滑动续期**：携带有效 Session 请求任意 `/api/*` 且剩余有效期不足 **15 天**时，服务端自动将其顺延至当前时间 + 30 天（Cookie 模式同步刷新 `Set-Cookie`）。
- 鉴权优先级：`Authorization: Bearer` 优先于 `Cookie`。
- `POST /api/auth/logout` 仅撤销当前请求携带的 Session，不影响其他设备。
- `GET /api/auth/me` 无有效 Session 时仍返回 `200`，此时 `user: null`、`spaces: []`；受保护接口无有效 Session 返回 `401`，已登录但空间不存在或非成员返回 `403`。

权限级别：`公开`（无需登录）、`登录`（任意已登录用户）、`成员`（目标空间成员）、`管理员`（目标空间 `owner` 或 `admin`）。

| 操作 | 额外权限限制 |
| --- | --- |
| 修改空间、管理邀请、移除成员 | 管理员；不能移除 `owner` |
| 创建地点/旅程/记录/账单、上传照片、读取空间数据、同步路线、导入示例 | 成员 |
| 修改地点、旅程 | 任意成员 |
| 删除地点、旅程 | 创建者或管理员 |
| 修改、删除记录 | 作者或管理员 |
| 删除账单 | 记账人或管理员 |
| 删除未绑定媒体 | 上传者或管理员 |

## 接口清单

### 服务与账号

| 方法 | 路径 | 权限 | 成功响应 |
| --- | --- | --- | --- |
| GET | `/api/health` | 公开 | 200 `{ ok: true, service: "ourtrips" }` |
| GET | `/api/auth/me` | 公开 | 200 `AuthMeResponse` |
| POST | `/api/auth/register` | 公开 | 201 `{ user, spaces, defaultSpaceSlug, token?, expiresAt? }` |
| POST | `/api/auth/login` | 公开 | 200 `{ user, spaces, token?, expiresAt? }` |
| POST | `/api/auth/logout` | 公开 | 200 `{ ok: true }` |
| GET | `/api/auth/invites/{code}` | 公开 | 200 `InvitePreview` |
| POST | `/api/auth/invites/{code}/accept` | 登录 | 200 `{ spaceSlug, spaces }` |

- `AuthMeResponse`：`user: UserDTO | null`、`spaces: SpaceDTO[]`（个人空间置顶，其余按 `createdAt` 升序）、`allowRegistration: boolean`（无用户或未配置 `invite_only` 时为 `true`）、`hasUsers: boolean`、`hasGlobalMapboxToken: boolean`。
- `InvitePreview`：`code`、`role: "admin" | "member"`、`spaceName`、`spaceSlug`、`spaceDescription`。查询自动 `trim` 并转大写，校验过期与使用次数上限。
- 注册请求：`email`（有效邮箱，存库转小写）、`name`（1–32 字符）、`password`（6–128 字符）、`inviteCode?`。注册必建个人空间；带有效邀请码时同时加入该组织，`defaultSpaceSlug` 指向该组织，否则指向个人空间。`allowRegistration: false` 仅限制无邀请注册，不阻止持有效邀请码注册。
- 登录请求：`email`、`password`（非空）。`token` 与 `expiresAt` 仅在请求头含 `X-Auth-Mode: bearer` 时返回。

### 空间与成员

| 方法 | 路径 | 权限 | 成功响应 |
| --- | --- | --- | --- |
| GET | `/api/spaces` | 登录 | 200 `{ spaces: SpaceDTO[] }` |
| POST | `/api/spaces` | 登录 | 201 `{ space: SpaceDTO, spaces: SpaceDTO[] }` |
| GET | `/api/spaces/{slug}/snapshot` | 成员 | 200 `SpaceSnapshotDTO` |
| PATCH | `/api/spaces/{slug}` | 管理员 | 200 `{ spaces: SpaceDTO[] }` |
| GET | `/api/spaces/{slug}/invites` | 管理员 | 200 `{ invites: SpaceInviteRecord[] }` |
| POST | `/api/spaces/{slug}/invites` | 管理员 | 201 `{ invite: SpaceInviteRecord }` |
| DELETE | `/api/spaces/{slug}/invites/{inviteId}` | 管理员 | 200 `{ ok: true }` |
| DELETE | `/api/spaces/{slug}/members/{userId}` | 管理员 | 200 `{ ok: true }` |
| POST | `/api/spaces/{slug}/seed-demo` | 成员 | 201 `{ ok: true, trips, places, moments }` |

- 创建空间：`name`（1–40 字符）、`description?`（≤200 字符，默认 `""`）。创建类型为 `organization`，当前用户为 `owner`。
- 修改空间：`name?`、`description?`、`mapboxToken?: string | null`（≤256 字符；`""` 或 `null` 均清除空间覆盖值）。
- 创建邀请（仅组织空间）：`role?: "admin" | "member"`（默认 `member`）、`maxUses?: 1..100 | null`、`expiresInDays?: 1..365 | null`。`SpaceInviteRecord` 在 `SpaceInviteDTO` 基础上附带数据库字段 `spaceId`、`createdBy`。
- `SpaceSnapshotDTO` 包含空间全量数据（不含未绑定记录的媒体）：
  - `space: SpaceDTO`、`effectiveMapboxToken: string`（优先级：空间 Token → 全站 Token → `""`）
  - `members`（按 `joinedAt` 升序）、`places`（按 `name` 升序）、`trips`（按 `startDate` 降序）、`moments` / `bills`（按 `occurredAt` 字符串升序，记录内图片按 `sortOrder` → `createdAt` 升序）
  - `space.mapboxToken` 仅对 `owner`/`admin` 返回，普通成员缺省；地图渲染统一读 `effectiveMapboxToken`。

### 地点与旅程

路径前缀均为 `/api/spaces/{slug}`。

| 方法 | 路径后缀 | 权限 | 成功响应 |
| --- | --- | --- | --- |
| POST | `/places` | 成员 | 201 `{ place: PlaceDTO }` |
| PATCH | `/places/{placeId}` | 成员 | 200 `{ ok: true }` |
| DELETE | `/places/{placeId}` | 创建者或管理员 | 200 `{ ok: true }` |
| POST | `/trips` | 成员 | 201 `{ id: string, slug: string }` |
| PATCH | `/trips/{tripId}` | 成员 | 200 `{ ok: true }` |
| DELETE | `/trips/{tripId}` | 创建者或管理员 | 200 `{ ok: true }` |
| POST | `/routes/sync` | 成员 | 200 `{ fetched: number, failed: number }` |

地点字段：

| 字段 | 创建必填 | 约束 | 创建缺省值 |
| --- | --- | --- | --- |
| `name` | 是 | trim 后 1–80 字符 | — |
| `latitude` / `longitude` | 是 | `-90..90` / `-180..180` | — |
| `kind` | 否 | string（内置：`spot`/`restaurant`/`cafe`/`hotel`/`station`/`airport`/`park`/`museum`/`shop`/`city`，允许自定义） | `"spot"` |
| `province` / `city` / `district` | 否 | 各 ≤40 字符 | `""` |
| `note` | 否 | ≤300 字符 | `""` |
| `station` | 否 | `{ name, latitude, longitude } \| null` | `null` |

创建地点时若 `province` 与 `city` 均为空，服务端会尝试根据坐标补全行政区划（先匹配内置常见城市，再回退外部逆地理接口）；PATCH 不自动补全。

旅程字段：

| 字段 | 创建必填 | 约束 | 创建缺省值 |
| --- | --- | --- | --- |
| `title` | 是 | trim 后 1–80 字符 | — |
| `startDate` / `endDate` | 是 | `YYYY-MM-DD`，且 `endDate >= startDate` | — |
| `description` | 否 | ≤500 字符 | `""` |
| `color` | 否 | ≤20 字符或 `null` | `null` |
| `straightLegs` | 否 | `{ from, to, mode: "plane" \| "ferry" \| "train" }[]` | `[]` |
| `waypoints` | 否 | 地点 ID 数组（仅旅程暂无带地点记录时参与路线生成） | `[]` |

- `straightLegs` 与 `waypoints` 引用的地点 ID 必须属于当前空间，否则返回 `400`。
- `PATCH /places/{placeId}` 与 `PATCH /trips/{tripId}` 严格只更新请求体中出现的字段，省略字段保持原值；允许置空的字段（`station`、`color`）传 `null` 清除。修改标题不改 `slug`。
- `POST /routes/sync` 单次最多拉取 16 条缺失路线；地点/旅程/记录写操作也会通过 `waitUntil` 后台异步触发路线规划，之后刷新快照即可拿到更新后的 `segments`。

### 记录与账单

路径前缀均为 `/api/spaces/{slug}`。

| 方法 | 路径后缀 | 权限 | 成功响应 |
| --- | --- | --- | --- |
| POST | `/moments` | 成员 | 201 `{ id: string }` |
| PATCH | `/moments/{momentId}` | 作者或管理员 | 200 `{ ok: true }` |
| DELETE | `/moments/{momentId}` | 作者或管理员 | 200 `{ ok: true }` |
| POST | `/bills` | 成员 | 201 `{ id: string }` |
| DELETE | `/bills/{billId}` | 记账人或管理员 | 200 `{ ok: true }` |

记录字段：

| 字段 | 创建必填 | 约束 | 创建缺省值 |
| --- | --- | --- | --- |
| `tripId` / `placeId` | 否 | 属于当前空间的 ID 或 `null` | `null` |
| `kind` | 否 | `"moment"` \| `"checkin"` | `"moment"` |
| `occurredAt` | 是 | 带时区偏移的 ISO 8601 字符串（校验长度 ≥10） | — |
| `text` | 否 | ≤4000 字符 | `""` |
| `cost` | 否 | `CostInfo \| null` | `null` |
| `mediaIds` | 否 | 已上传媒体 ID 数组，顺序即展示顺序 | `[]` |

- `PATCH /moments/{momentId}` 只更新传入字段，省略字段保持原值（`tripId`、`placeId`、`cost` 传 `null` 清除）。
- **`mediaIds` 绑定与删除规则**：
  - 传入的 `mediaIds` 必须全部属于当前空间：创建时仅允许绑定未绑定记录的媒体（且需为本人上传或由管理员操作）；编辑时允许保留本记录已有媒体或新增未绑定媒体，禁止抢绑其他记录的媒体。
  - 编辑时**不传 `mediaIds` 保留现有图片**；传入数组则视为完整保留列表，原记录中未列出的图片会从数据库和 R2 永久删除（传 `[]` 删除全部图片）。删除记录也会同步删除其图片。
- `CostInfo`：`kind: "food" | "general"`（默认 `general`）、`items: string[]`（默认 `[]`）、`verdict?: "good" | "ok" | "bad"`、`amount?: number`（非负）、`currency: string`（1–8 字符，默认 `"CNY"`）、`people?: number`（正整数）。

账单字段（当前无 PATCH 接口）：

| 字段 | 必填 | 约束 | 缺省值 |
| --- | --- | --- | --- |
| `tripId` / `momentId` | 否 | 属于当前空间的 ID 或 `null` | `null` |
| `occurredAt` | 是 | ISO 8601 字符串（长度 ≥10） | — |
| `kind` | 否 | `"expense"` \| `"refund"` | `"expense"` |
| `amount` | 是 | 大于 0 的数值（货币主单位；退款也传正数） | — |
| `currency` | 否 | 1–8 字符 | `"CNY"` |
| `category` | 否 | 1–32 字符（内置：餐饮、交通、住宿、门票、购物、体验、其他；允许自定义） | `"其他"` |
| `note` | 否 | ≤200 字符 | `""` |

**总花费汇总口径（三端统一）**：按币种分别汇总，总花费 = 独立账单净额（`expense` 加、`refund` 减）+ 记录附带 `moment.cost.amount`。

### 媒体上传、读取与清理

| 方法 | 路径 | 权限 | 成功响应 |
| --- | --- | --- | --- |
| POST | `/api/spaces/{slug}/media` | 成员 | 201 `{ media: MediaDTO }` |
| GET | `/api/spaces/{slug}/media/{mediaId}` | 成员 | 200 图片二进制 |
| DELETE | `/api/spaces/{slug}/media/{mediaId}` | 上传者或管理员 | 200 `{ ok: true }` |

- 上传使用 `multipart/form-data`：
  - `file`（必填）：主图，≤ `15 MB`，允许 MIME：`image/jpeg`、`image/png`、`image/webp`、`image/gif`、`image/avif`、`image/svg+xml`（不支持 HEIC/HEIF 和视频）。
  - `thumb`（可选）：缩略图，≤ `2 MB`，允许同等 MIME；缺失、格式不支持或超限时自动回退使用主图。
  - `width` / `height`（可选文本字段）：处理后的主图像素宽高。
- 服务端原样保存上传字节，不做压缩、EXIF 清理或缩略图生成。上传成功后 `momentId` 为 `null`，需再通过创建/编辑记录的 `mediaIds` 绑定。
- `GET .../media/{mediaId}` 附带 `?variant=thumb` 返回缩略图，返回头含真实 `Content-Type` 与 `Cache-Control: private, max-age=31536000, immutable`。**注意**：`seed-demo` 导入的示例图为 `image/svg+xml`。
- `DELETE .../media/{mediaId}` 仅允许删除**尚未绑定任何记录**（`momentId === null`）的媒体，用于取消发布时清理刚上传的孤儿文件；已绑定媒体需通过 `PATCH /moments/{momentId}` 移除。

## 响应数据模型

| 模型 | 字段 |
| --- | --- |
| `UserDTO` | `id`, `email`, `name`, `avatarColor`, `createdAt`: `string` |
| `SpaceDTO` | `id`, `slug`, `name`, `description`, `createdAt`: `string`; `type: "personal" \| "organization"`; `role: "owner" \| "admin" \| "member"`; `memberCount: number`; `hasMapboxToken: boolean`; `mapboxToken?: string \| null` |
| `SpaceMemberDTO` | `userId`, `name`, `email`, `avatarColor`, `joinedAt`: `string`; `role: "owner" \| "admin" \| "member"` |
| `SpaceInviteDTO` | `id`, `code`, `createdAt`: `string`; `role: "admin" \| "member"`; `maxUses: number \| null`; `usedCount: number`; `expiresAt: string \| null` |
| `PlaceDTO` | `id`, `spaceId`, `name`, `kind`, `province`, `city`, `district`, `note`, `createdBy`, `updatedAt`: `string`; `latitude`, `longitude`: `number`; `station: StationPoint \| null` |
| `MediaDTO` | `id`, `url`, `thumbUrl`, `mimeType`: `string`; `momentId: string \| null`; `width`, `height`: `number \| null`; `sortOrder: number` |
| `MomentDTO` | `id`, `spaceId`, `authorId`, `authorName`, `authorAvatarColor`, `occurredAt`, `dateKey`, `text`, `createdAt`, `updatedAt`: `string`; `tripId`, `placeId`: `string \| null`; `kind: "moment" \| "checkin"`; `cost: CostInfo \| null`; `media: MediaDTO[]` |
| `BillDTO` | `id`, `spaceId`, `authorId`, `authorName`, `authorAvatarColor`, `occurredAt`, `dateKey`, `currency`, `category`, `note`: `string`; `tripId`, `momentId`: `string \| null`; `kind: "expense" \| "refund"`; `amount: number` |
| `TripDTO` | `id`, `spaceId`, `slug`, `title`, `startDate`, `endDate`, `description`, `createdBy`: `string`; `color: string \| null`; `straightLegs: StraightLeg[]`; `waypoints`, `placeIds`, `momentIds`: `string[]`; `dayCount`, `photoCount`, `drivingKm`, `totalKm`: `number`; `segments: RouteSegment[]` |
| `RouteSegment` | `fromPlaceId`, `toPlaceId`: `string`; `mode: "car" \| "train" \| "plane" \| "ferry"`; `straight: boolean`; `coordinates: [number, number][]`; `distanceKm`, `durationSec`: `number` |

### 日期、坐标与关联语义

- **日期**：`startDate` / `endDate` / `dateKey` 为 `YYYY-MM-DD` 日历日期，不做时区换算。`occurredAt` 按带偏移的 ISO 8601 发送（如 `2026-11-21T14:30:00+08:00`），服务端原样存储并取前 10 位作 `dateKey`。`createdAt` / `updatedAt` / `joinedAt` / `expiresAt` 为 UTC ISO 字符串（带 `Z`）。
- **坐标**：全链路 **WGS-84**。对象字段区分 `latitude`/`longitude`；`RouteSegment.coordinates` 为 GeoJSON 顺序 `[longitude, latitude]`。距离单位 `km`，时长单位秒。未显式指定 `straightLegs` 且直线距离 > 1100 km 的路段自动按 `plane` 处理。`straight: true` 可能是飞机/轮渡大圆弧，也可能是尚未拉取真实路线的自驾/铁路回退折线。
- **旅程归属**：以服务端 `TripDTO.momentIds` 为准——显式填了 `tripId` 的记录只归属该旅程，`tripId` 为 `null` 的记录按 `dateKey` 落入日期区间归属（日期重叠时可能同时属于多个旅程）。
- **级联删除**：删旅程置空关联记录与账单的 `tripId`；删地点置空关联记录的 `placeId`；删记录同步删媒体并置空关联账单的 `momentId`。

## Web 专用接口

以下接口供现有 Web 端使用，原生端直接用快照 DTO 渲染，不依赖它们：

- `GET /api/spaces/{slug}/fragments/place/{placeId}`（HTML）
- `GET /api/spaces/{slug}/fragments/trip/{tripId}`（HTML）
- `GET /api/spaces/{slug}/fragments/moments/{year}`（HTML）
- `GET /api/spaces/{slug}/trips/{tripId}/data.json`（Web 旅程播放器专用结构，非 `TripDTO`）

## 兼容性约定

- 仅做向后兼容演进：可新增可选请求字段或响应字段，不直接重命名/删除既有字段或改变字段语义；破坏性变更需新增路径或显式版本前缀。
- 客户端需忽略未知 JSON 字段；对未来可能新增的枚举值保留安全兜底分支，不因解码失败崩溃。
