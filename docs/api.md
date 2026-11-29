# OurTrips HTTP API 接口文档

本文档描述 `OurTrips` Cloudflare Worker 后端（`src/worker/`）对外提供的全部 HTTP API，供 Web 前端与 iOS 原生客户端共同调用。

## 1. 基础约定

- **Base URL**：同源部署时为 `/api`（例如 `https://trips.example.com/api`）。
- **请求与响应格式**：除文件上传（`multipart/form-data`）与二进制媒体/头像读取外，所有接口均使用 `application/json; charset=utf-8`。
- **时间与日期格式**：
  - `occurredAt` / `createdAt` / `updatedAt`：ISO 8601 字符串（支持带时区偏移，如 `2026-04-10T10:20:00+08:00`）。
  - `dateKey` / `startDate` / `endDate`：`YYYY-MM-DD` 日历日字符串（严格截取自记录发生地时区的 `occurredAt.slice(0, 10)`，跨时区回显时不发生日期偏移）。
- **错误响应结构**：所有非 `2xx` 响应统一返回 JSON：

```json
{
  "error": "可读的中文错误提示信息"
}
```

| HTTP 状态码 | 含义 |
| :--- | :--- |
| `400 Bad Request` | 请求体 JSON 格式错误、Zod 校验未通过或关联实体不属于当前空间 |
| `401 Unauthorized` | 未登录、Session 已过期或密码错误 |
| `403 Forbidden` | 当前用户不是目标空间成员，或无管理员/作者权限执行写操作 |
| `404 Not Found` | 空间、旅程、地点、记录、媒体或邀请码不存在 |
| `409 Conflict` | 邮箱已注册或组织空间 `slug` 已被占用 |
| `502 Bad Gateway` | 上游第三方服务（如 QQ 头像源站）不可用 |

## 2. 认证机制（Cookie 与 Bearer 双模式）

后端同时支持 **HttpOnly Cookie**（Web 浏览器默认）与 **Bearer Token**（iOS 原生客户端推荐）两种会话传递方式：

1. **Web Cookie 模式（默认）**：
   - 登录或注册成功后，响应头自动下发 `Set-Cookie: ourtrips_session=<token>; HttpOnly; SameSite=Lax; Path=/; Max-Age=34560000`。
2. **移动端 Bearer Token 模式**：
   - 调用 `/api/auth/login` 或 `/api/auth/register` 时，在请求头携带 `X-Auth-Mode: bearer`（或在 Query 携带 `?client=mobile`）。
   - 响应体额外返回 `"token": "<64位十六进制会话令牌>"`。
   - 原生客户端将 `token` 存入系统安全存储（iOS Keychain），后续所有 API 请求（包括受保护图片下载）在请求头携带：

```http
Authorization: Bearer <token>
```

Session 默认有效期为 **400 天**。

## 3. 认证与会话接口 (`/api/auth`)

### 3.1 获取当前会话与空间列表

- **请求**：`GET /api/auth/me`
- **鉴权**：可选（未登录时仍返回 `200`，其中 `user: null`）
- **响应 `200 OK`**：

```json
{
  "user": {
    "id": "usr_abc123",
    "email": "aming@example.com",
    "name": "阿明",
    "avatarColor": "#3b82f6",
    "createdAt": "2026-04-01T08:00:00.000Z"
  },
  "spaces": [
    {
      "id": "spc_personal1",
      "slug": "personal-aming-1a2b",
      "name": "阿明 的旅行地图",
      "type": "personal",
      "description": "个人私密旅行与日常足迹",
      "role": "owner",
      "memberCount": 1,
      "hasMapboxToken": true,
      "createdAt": "2026-04-01T08:00:00.000Z"
    }
  ],
  "registrationPolicy": "invite_only"
}
```

- `registrationPolicy` 取值：
  - `"open"`：允许公开自由注册；
  - `"invite_only"`：仅允许凭有效空间邀请码注册（若数据库尚无任何用户，首个注册用户无需邀请码自动放行）；
  - `"closed"`：关闭公开注册，仅允许持有效邀请码注册。

### 3.2 注册新账号

- **请求**：`POST /api/auth/register`
- **请求头**：移动端建议携带 `X-Auth-Mode: bearer`
- **请求体**：

```json
{
  "email": "aming@example.com",
  "name": "阿明",
  "password": "password123",
  "inviteCode": "AB12CD34"
}
```

- **行为说明**：
  - 自动为新用户创建一个默认 `personal` 空间；
  - 若携带了有效的 `inviteCode`，注册完成后自动加入对应组织空间，并将 `activeSpaceSlug` 指向该组织空间。
- **响应 `201 Created`**：

```json
{
  "user": {
    "id": "usr_abc123",
    "email": "aming@example.com",
    "name": "阿明",
    "avatarColor": "#3b82f6",
    "createdAt": "2026-04-01T08:00:00.000Z"
  },
  "spaces": [],
  "activeSpaceSlug": "personal-aming-1a2b",
  "token": "f0e1d2..."
}
```

### 3.3 账号登录

- **请求**：`POST /api/auth/login`
- **请求头**：移动端建议携带 `X-Auth-Mode: bearer`
- **请求体**：

```json
{
  "email": "aming@example.com",
  "password": "password123"
}
```

- **响应 `200 OK`**：同注册响应（含 `user`、`spaces`、`activeSpaceSlug` 以及 Bearer 模式下的 `token`）。

### 3.4 退出登录

- **请求**：`POST /api/auth/logout`
- **鉴权**：可选（自动吊销当前 Cookie 或 Bearer Token 对应的服务端 Session 记录）
- **响应 `200 OK`**：`{ "ok": true }`

## 4. 空间与协作管理接口 (`/api/spaces`)

以下接口均需登录态（`requireAuth`）。

### 4.1 获取用户所属空间列表

- **请求**：`GET /api/spaces`
- **响应 `200 OK`**：`{ "spaces": [ ...SpaceDTO ] }`

### 4.2 创建组织共享空间

- **请求**：`POST /api/spaces`
- **请求体**：

```json
{
  "name": "一家人的旅途",
  "slug": "family-trips",
  "description": "全家出游足迹与相册",
  "mapboxToken": "pk.eyJ1..."
}
```

- `slug`、`description`、`mapboxToken` 均为可选；未传 `slug` 时服务端自动根据名称生成唯一标识。
- **响应 `201 Created`**：`{ "space": SpaceDTO, "spaces": [ ...SpaceDTO ] }`

### 4.3 预览邀请码信息

- **请求**：`GET /api/spaces/invite-info/:code`
- **鉴权**：**无需登录**（供受邀用户在注册/登录前预览邀请归属空间）
- **响应 `200 OK`**：

```json
{
  "code": "AB12CD34",
  "role": "member",
  "spaceName": "一家人的旅途",
  "spaceSlug": "family-trips",
  "spaceDescription": "全家出游足迹与相册"
}
```

### 4.4 使用邀请码加入空间

- **请求**：`POST /api/spaces/join`
- **请求体**：`{ "code": "AB12CD34" }`
- **响应 `200 OK`**：

```json
{
  "joined": true,
  "alreadyMember": false,
  "spaceSlug": "family-trips",
  "spaces": []
}
```

### 4.5 获取空间完整数据快照（核心读取接口）

- **请求**：`GET /api/spaces/:slug/snapshot`
- **权限**：当前空间成员（`owner` / `admin` / `member`）
- **响应 `200 OK` (`SpaceSnapshotDTO`)**：一次性返回该空间的元数据、成员列表、全部地点、含路线轨迹段的旅程列表、带媒体与花费的时刻记录、独立账单、可用邀请码（仅管理员可见）以及生效的 Mapbox Token：

```json
{
  "space": {
    "id": "spc_1",
    "slug": "family-trips",
    "name": "一家人的旅途",
    "type": "organization",
    "description": "全家出游足迹与相册",
    "role": "owner",
    "memberCount": 2,
    "hasMapboxToken": true,
    "createdAt": "2026-04-01T08:00:00.000Z"
  },
  "members": [
    {
      "userId": "usr_1",
      "name": "阿明",
      "email": "aming@example.com",
      "avatarColor": "#3b82f6",
      "role": "owner",
      "joinedAt": "2026-04-01T08:00:00.000Z"
    }
  ],
  "places": [],
  "trips": [],
  "moments": [],
  "bills": [],
  "invites": [],
  "effectiveMapboxToken": "pk.eyJ1..."
}
```

### 4.6 更新空间信息与 Mapbox Token

- **请求**：`PATCH /api/spaces/:slug`
- **权限**：空间 `owner` 或 `admin`
- **请求体**：

```json
{
  "name": "一家人的旅途",
  "description": "更新后的空间简介",
  "mapboxToken": "pk.eyJ1..."
}
```

- `mapboxToken` 传 `null` 或 `""` 可清除空间自定义 Token，回退至服务端环境变量 `MAPBOX_TOKEN`。
- **响应 `200 OK`**：`{ "ok": true }`

### 4.7 创建与撤销空间邀请码

- **创建邀请码**：`POST /api/spaces/:slug/invites`（需 `owner` / `admin`）
  - 请求体：`{ "role": "member", "expiresInDays": 30, "maxUses": 10 }`
  - 响应 `201 Created`：`{ "invite": SpaceInviteDTO }`
- **撤销邀请码**：`DELETE /api/spaces/:slug/invites/:inviteId`（需 `owner` / `admin`）
  - 响应 `200 OK`：`{ "ok": true }`

### 4.8 移除空间成员

- **请求**：`DELETE /api/spaces/:slug/members/:userId`
- **权限**：空间 `owner` 或 `admin`（不可移除 `owner`）
- **响应 `200 OK`**：`{ "ok": true }`

### 4.9 一键导入演示旅程数据

- **请求**：`POST /api/spaces/:slug/seed-demo`
- **权限**：空间任意成员
- **说明**：向当前空间导入示例地点、跨城旅程、内置 SVG 风景照与美食/花费记录，并在后台异步触发道路/铁路轨迹计算。
- **响应 `201 Created`**：`{ "ok": true, "seeded": true, "trips": 2, "places": 6, "moments": 6 }`

## 5. 旅行内容管理接口 (`/api/spaces/:slug/...`)

以下接口均要求当前用户为 `:slug` 空间成员。编辑与删除操作遵循：**记录创建者本人**或**空间管理员 (`owner` / `admin`)** 可操作。

### 5.1 地点 (`Places`)

- **新增地点**：`POST /api/spaces/:slug/places`
  - 服务端会自动根据经纬度匹配中国省/市/区县（若请求未显式指定 `province` / `city` / `district`）。
  - 请求体：

    ```json
    {
      "name": "西湖断桥",
      "alias": "断桥残雪",
      "latitude": 30.2592,
      "longitude": 120.1514,
      "kind": "spot",
      "province": "浙江省",
      "city": "杭州市",
      "district": "西湖区",
      "note": "清晨漫步",
      "station": {
        "name": "杭州东站",
        "latitude": 30.2908,
        "longitude": 120.2131
      }
    }
    ```

  - `kind` 可选值：`spot` | `restaurant` | `cafe` | `hotel` | `station` | `airport` | `park` | `museum` | `shop` | `city`。
  - 响应 `201 Created`：`{ "place": PlaceDTO }`

- **修改地点**：`PATCH /api/spaces/:slug/places/:placeId`
  - 请求体：`PlaceInput` 的任意子集字段（`station` 可传 `null` 清除）。
  - 响应 `200 OK`：`{ "ok": true }`

- **删除地点**：`DELETE /api/spaces/:slug/places/:placeId`
  - 自动将该地点下关联记录的 `placeId` 置空，并同步清理旅程中的 `waypoints` 与 `straightLegs`。
  - 响应 `200 OK`：`{ "ok": true }`

### 5.2 旅程 (`Trips`) 与路线规划

- **创建旅程**：`POST /api/spaces/:slug/trips`
  - 请求体：

    ```json
    {
      "title": "江南春游",
      "startDate": "2026-04-10",
      "endDate": "2026-04-12",
      "description": "三天两晚杭州苏州行",
      "color": "#3b82f6",
      "waypoints": ["plc_1", "plc_2"],
      "straightLegs": [
        { "from": "plc_1", "to": "plc_2", "mode": "train" }
      ],
      "routeStops": [
        { "placeId": "plc_1", "nextMode": "train" },
        {
          "newPlace": {
            "name": "平江路",
            "latitude": 31.3189,
            "longitude": 120.6319,
            "kind": "spot"
          },
          "nextMode": "car"
        }
      ]
    }
    ```

  - 说明：支持直接传入有序站点数组 `routeStops`（可混合已有 `placeId` 与内联新建地点 `newPlace`，并指定下一段交通方式 `car` / `train` / `plane` / `ferry`），服务端会自动创建新地点并组装 `waypoints` 与 `straightLegs`。
  - 响应 `201 Created`：`{ "id": "trp_...", "slug": "2026-04-..." }`

- **修改旅程**：`PATCH /api/spaces/:slug/trips/:tripId`
  - 请求体：同创建旅程的任意字段子集（同样支持 `routeStops`）。
  - 响应 `200 OK`：`{ "ok": true }`

- **删除旅程**：`DELETE /api/spaces/:slug/trips/:tripId`
  - 删除旅程本身，关联记录与账单的 `tripId` 自动置为 `null`（不会误删照片或时刻记录）。
  - 响应 `200 OK`：`{ "ok": true }`

- **手动触发路线轨迹同步**：`POST /api/spaces/:slug/routes/sync`
  - 主动为当前空间内尚未缓存道路/铁路几何轨迹的路段请求 Valhalla / OpenRailRouting 并写入 D1 `routes` 表。
  - 响应 `200 OK`：`{ "fetched": 3, "failed": 0 }`

### 5.3 时刻记录 (`Moments`)

- **创建记录**：`POST /api/spaces/:slug/moments`
  - 请求体：

    ```json
    {
      "tripId": "trp_1",
      "placeId": "plc_1",
      "kind": "moment",
      "occurredAt": "2026-04-10T12:30:00+08:00",
      "text": "西湖边的桂花藕粉与龙井虾仁",
      "mediaIds": ["med_1", "med_2"],
      "cost": {
        "kind": "food",
        "items": ["桂花藕粉", "龙井虾仁"],
        "verdict": "good",
        "amount": 268,
        "currency": "CNY",
        "people": 2
      },
      "newPlace": {
        "name": "楼外楼",
        "latitude": 30.2531,
        "longitude": 120.1419,
        "kind": "restaurant"
      }
    }
    ```

  - 说明：
    - 若未传 `placeId` 但传入了 `newPlace`，服务端自动先创建地点再绑定到该记录。
    - `mediaIds` 为预先通过 `POST /api/spaces/:slug/media` 上传获得的媒体 ID 列表。
    - `cost.verdict` 取值：`"good"`（招牌/好吃）、`"ok"`（家常/还行）、`"bad"`（避雷），会直接汇入年度回顾的美食菜单。
  - 响应 `201 Created`：`{ "id": "mom_..." }`

- **修改记录**：`PATCH /api/spaces/:slug/moments/:momentId`
  - 请求体：支持更新 `tripId`、`placeId`、`newPlace`、`kind`、`occurredAt`、`text`、`cost`（传 `null` 清除花费）以及 `mediaIds`（支持重排或移除已绑定图片；被移除的图片会同步从 R2 与 D1 清理）。
  - 响应 `200 OK`：`{ "ok": true }`

- **删除记录**：`DELETE /api/spaces/:slug/moments/:momentId`
  - 自动清理该记录关联的 R2 媒体文件与数据库记录。
  - 响应 `200 OK`：`{ "ok": true }`

### 5.4 独立账单 (`Bills`)

- **创建账单**：`POST /api/spaces/:slug/bills`
  - 请求体：

    ```json
    {
      "tripId": "trp_1",
      "momentId": null,
      "occurredAt": "2026-04-10T09:00:00+08:00",
      "kind": "expense",
      "amount": 350,
      "currency": "CNY",
      "category": "交通",
      "note": "高铁二等座"
    }
    ```

  - `kind` 可选值：`"expense"`（普通花销）| `"charge"`（电车补能/加油）。
  - 响应 `201 Created`：`{ "id": "bil_..." }`

- **删除账单**：`DELETE /api/spaces/:slug/bills/:billId`
  - 响应 `200 OK`：`{ "ok": true }`

### 5.5 私有媒体上传与鉴权读取 (`Media`)

- **上传图片**：`POST /api/spaces/:slug/media`
  - `Content-Type`：`multipart/form-data`
  - 表单字段：
    - `file`（必填）：主图文件（支持 `image/jpeg`、`image/png`、`image/webp`、`image/gif`、`image/avif`、`image/svg+xml`，上限 15 MB）
    - `thumb`（可选）：客户端预生成的方形缩略图文件
    - `width`（可选）：图片像素宽度（默认 `1600`）
    - `height`（可选）：图片像素高度（默认 `1200`）
    - `takenAt`（可选）：EXIF 拍摄时间 ISO 字符串
    - `latitude` / `longitude`（可选）：EXIF 拍摄坐标（仅用于创建时刻时的地点匹配，R2 中的图片文件本身已在客户端剥离 EXIF）
  - 响应 `201 Created` (`MediaDTO`)：

    ```json
    {
      "id": "med_abc123",
      "momentId": null,
      "url": "/api/spaces/family-trips/media/med_abc123/file",
      "thumbUrl": "/api/spaces/family-trips/media/med_abc123/thumb",
      "width": 2048,
      "height": 1536,
      "mimeType": "image/webp"
    }
    ```

- **读取受保护图片**：`GET /api/spaces/:slug/media/:mediaId/:variant`
  - `:variant` 取值：`file`（原图/高清图）或 `thumb`（缩略图）。
  - **鉴权要求**：必须携带有效 Cookie 或 `Authorization: Bearer <token>`，且当前用户必须是 `:slug` 空间成员。
  - 响应头包含 `Cache-Control: private, max-age=31536000, immutable` 与 `X-Content-Type-Options: nosniff`。

- **删除未绑定的草稿图片**：`DELETE /api/spaces/:slug/media/:mediaId`
  - 仅用于用户在编辑器中上传后尚未保存记录即移除图片的场景。

## 6. 头像代理与平台集成接口

### 6.1 QQ 邮箱头像同源隐私代理

- **请求**：`GET /api/avatar/qq/:qq`
- **鉴权**：必须登录（`requireAuth`）
- **参数要求**：`:qq` 必须为 5–11 位纯数字且首位不为 `0`（可使用 `src/shared/avatar.ts` 中的 `extractQQNumber(email)` 或 `getQQAvatarProxyPath(email)` 生成）。
- **说明**：由 Worker 服务端代拉取 `q1.qlogo.cn` 高清头像并通过 Cloudflare Cache API 缓存 7 天（`Cache-Control: private, max-age=604800`），避免客户端直接向第三方泄露访客 IP，并确保 HTML Canvas / iOS `ImageRenderer` 导出长图与截图时不触发跨域污染。

### 6.2 iOS Universal Links 关联域名配置

- **请求**：`GET /.well-known/apple-app-site-association`
- **鉴权**：公开访问
- **说明**：返回 Apple `applinks` 配置（匹配 `/invite/*` 路径）。当 Worker 配置了 `APPLE_APP_ID` 或 `APPLE_TEAM_ID` 环境变量时自动注入对应的 App ID。

### 6.3 Web 地图抽屉 HTML 片段接口 (`/api/spaces/:slug/fragments/...`)

供 Web 端 `TripMapHost`（内置 `trip-map` 引擎）按需加载侧边抽屉 HTML 片段：

- `GET /api/spaces/:slug/fragments/trips/:tripSlug`
- `GET /api/spaces/:slug/fragments/places/:placeId`
- `GET /api/spaces/:slug/fragments/moments`

（原生移动端无需调用 `fragments` 接口，直接基于 `/api/spaces/:slug/snapshot` 返回的强类型 JSON 渲染原生视图。）

### 6.4 iOS 正式版更新信息

- **请求**：`GET /api/updates/ios`
- **鉴权**：公开访问（不依赖会话或 D1）
- **说明**：代理 `Yokumii/OurTrips` 最新正式 GitHub Release（要求 `vMAJOR.MINOR.PATCH` 非草稿/预发布且包含已上传的 `OurTrips-unsigned.ipa`），有效结果通过 Cache API 缓存 300 秒。可选配置 Worker Secret `GITHUB_TOKEN` 以提升 GitHub API 限额。
- **状态码**：`200` 返回精简后的 Release JSON；无可用正式版返回 `404`；上游异常、超时或数据校验不通过返回 `502`（均不缓存）。

```json
{
  "tag_name": "v1.2.3",
  "body": "本次更新说明",
  "html_url": "https://github.com/Yokumii/OurTrips/releases/tag/v1.2.3",
  "published_at": "2026-11-29T00:00:00Z",
  "draft": false,
  "prerelease": false,
  "assets": [{ "name": "OurTrips-unsigned.ipa", "state": "uploaded" }]
}
```
