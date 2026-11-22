# OurTrips iOS 原生客户端

基于 **SwiftUI + iOS 26 原生 Liquid Glass** 构建的 OurTrips iOS 原生工程，共用现有 Cloudflare Workers API 与 D1/R2 数据。

## 环境要求

- **Xcode 26+**（当前仓库验证于 Xcode 27.2 / iOS 27.2 SDK）
- **最低系统版本**：iOS 26.0

## 快速运行

1. 使用 Xcode 打开 [`OurTrips.xcodeproj`](./OurTrips.xcodeproj)。
2. 复制 [`Config/Backend.local.xcconfig.example`](./Config/Backend.local.xcconfig.example) 为 `Config/Backend.local.xcconfig`，设置 `OURTRIPS_API_ORIGIN`。本地配置已加入 Git 忽略规则。
3. 选择任意 iPhone 模拟器或真机，`Cmd + R` 运行。

后端地址仅在构建阶段注入，登录页与设置中不再显示或提供修改入口，升级后也不再读取旧的本地服务器地址。未配置地址会直接导致构建失败，没有默认服务器回退。Release 必须使用 HTTPS；Debug 可使用 `http://localhost:5173`，真机调试时改为设备可访问的开发机地址。

本地 `.xcconfig` 中的 URL 必须使用 `https:/$()/example.com` 写法，避免 `//` 被识别为注释。命令行与 CI 则传入普通 URL：

```sh
export OURTRIPS_API_ORIGIN='https://trips.yokumi.cn'
xcodebuild archive \
  -project ios/OurTrips.xcodeproj \
  -scheme OurTrips \
  -configuration Release \
  -destination 'generic/platform=iOS' \
  OURTRIPS_API_ORIGIN="$OURTRIPS_API_ORIGIN"
```

构建参数会写入 App 的 `Info.plist`，属于公开客户端配置，不能用于存放密钥。地址仍可从安装包或网络请求获知；访问控制依赖服务端认证与授权。

## 本地 UI 测试与资源占用

本地 Debug 的 Swift 编译默认限制为 2 个并发任务，共享 Scheme 中的 UI 测试串行执行，自动屏幕采集使用截图而非持续录屏。使用以下入口还能限制 Xcode 构建并发，并将编译与模拟器启动分开：

```sh
# 增量构建后串行执行 UI 测试
bash ios/scripts/test-ios.sh

# 只执行相关用例
bash ios/scripts/test-ios.sh \
  -only-testing:OurTripsUITests/OurTripsUITests/testAuthLoginFlow

# 代码未变化时，复用上次测试构建，直接运行用例
bash ios/scripts/test-ios.sh --skip-build \
  -only-testing:OurTripsUITests/OurTripsUITests/testAuthLoginFlow

# 更低的编译峰值；代价是构建更慢
IOS_BUILD_JOBS=1 bash ios/scripts/test-ios.sh

# 连续调试时保留模拟器，下一次调用优先复用它，减少反复冷启动
bash ios/scripts/test-ios.sh --keep-simulator \
  -only-testing:OurTripsUITests/OurTripsUITests/testAuthLoginFlow
bash ios/scripts/test-ios.sh --skip-build --keep-simulator \
  -only-testing:OurTripsUITests/OurTripsUITests/testAccountSettingsHideServerConfigurationAndAllowLogout
```

脚本固定复用 `ios/DerivedData/UITests` 增量缓存，一次只允许一个脚本实例运行，测试结果保存在 `ios/build/*.xcresult`。默认优先复用已启动的 iPhone 模拟器，否则选择最近使用过的设备；也可用 `IOS_TEST_DEVICE_ID` 指定 UDID。脚本会等待设备完全启动后再执行测试。

默认情况下，脚本启动的模拟器在测试完成或失败后自动关闭，原本已启动的模拟器保持运行。`--keep-simulator` 适合连续调试：设备会继续占用内存，但后续测试可避免重启系统服务。调试结束后，使用输出中的 `xcrun simctl shutdown <UDID>` 关闭保留的设备。脚本选项应放在 `xcodebuild` 测试过滤参数之前；多个相关用例可在同一次调用中传入多个 `-only-testing:`，共用一次启动。

截图模式保留测试现场截图，测试报告不再提供自动录制的完整视频。排查动画、手势等时序问题时，可在 Xcode Scheme 的 Test Options 中临时切回录屏。脚本不会关闭 Siri、Spotlight 等系统服务，也不会改动全局模拟器设置。

`--skip-build` 仅适用于源码、依赖及构建配置均未变化的情况，首次运行必须先构建。不要同时运行 Release 归档和本地 UI 测试，也不要为每次测试新建 DerivedData 目录或清空缓存。直接使用 Xcode 时，可用 `OURTRIPS_SWIFT_JOBS` Build Setting 调整 Debug 的 Swift 并发数。

## Mapbox Maps SDK v11（3D 地图）

工程已通过 Swift Package Manager 接入 **Mapbox Maps SDK v11**，依赖版本记录在 `OurTrips.xcodeproj/project.xcworkspace/xcshareddata/swiftpm/Package.resolved` 中。首次构建前配置下载凭据：

1. 在本机 `~/.netrc` 配置 Mapbox Secret Downloads Token（`sk.xxx`，**切勿提交到仓库**）：

   ```text
   machine api.mapbox.com
   login mapbox
   password sk.你的_MAPBOX_SECRET_DOWNLOADS_TOKEN
   ```

   并设置权限 `chmod 600 ~/.netrc`。

2. 在 Web 端或 iOS 端「空间与设置」中填入空间 Mapbox Public Token（`pk.xxx`），或依赖服务端全局 `MAPBOX_TOKEN`。运行时未配置 Public Token 时，使用随包内置 `cities.json` 的 **WGS-84 矢量足迹预览模式**。

## GitHub Actions 构建与发布未签名 IPA

仓库提供 [Build unsigned iOS IPA](../.github/workflows/ios-unsigned-ipa.yml) workflow，使用 `macos-26` 运行器自带的 Xcode、`Release` 配置和真机目标构建，关闭代码签名后将归档中的 App 打包为 `Payload/OurTrips.app` 结构的 `OurTrips-unsigned.ipa`。

### 首次配置

在 GitHub 仓库 **Settings → Secrets and variables → Actions → New repository secret** 中添加：

- `MAPBOX_DOWNLOADS_TOKEN`：具有 **Downloads:Read** 权限的 Mapbox Secret Token（`sk.xxx`），用于下载 SDK 二进制依赖。缺少此 Secret 时构建会明确失败。
- `OURTRIPS_API_ORIGIN`：后端 HTTPS origin，例如 `https://trips.yokumi.cn`，不含路径、账号密码、查询参数或片段。缺少此 Secret 时构建会明确失败，并通过 Xcode 构建参数注入 App。

无需 Apple 开发者证书、描述文件或 App Store Connect 凭据。发布使用 GitHub 自动提供的 `GITHUB_TOKEN`，仅发布 job 申请 `contents: write` 权限。

### 手动构建

将 workflow 提交到默认分支后，在 **Actions → Build unsigned iOS IPA → Run workflow** 中选择分支并运行。成功后下载该次运行的 **OurTrips-unsigned-ipa** artifact，解压即可获得 IPA；artifact 保留 30 天。手动运行只上传 artifact。

### 发布到 GitHub Release

推送以 `v` 开头的标签会自动构建，并创建对应 GitHub Release、上传 IPA：

```sh
git tag v1.0.0
git push origin v1.0.0
```

标签必须指向包含 workflow 的提交。已有 Release 时会上传或替换同名 IPA；开启 Release 不可变策略后，已发布资产不能替换，需要使用新标签发布。标签只作为 Release 标识，应用内版本仍由 `Info.plist` 定义，发布前按需更新。

未签名 IPA 最低支持 **iOS 26.0**；安装到普通 iOS 设备前，需要使用自己的证书和描述文件重新签名。

## 工程结构

- `App/`：`OurTripsApp.swift` 应用入口与全局 Toast / 启动状态。
- `Core/Models/`：`DTOs.swift`（与 `src/shared/types.ts` 严格对齐，含 `PatchField<T>` 三态 PATCH 编码与向后兼容枚举兜底）。
- `Core/Networking/`：`APIClient.swift`（Bearer Token 鉴权、multipart 上传与全量接口封装）。
- `Core/Storage/`：`KeychainStore.swift`、`ServerConfig.swift`、`SnapshotCache.swift`（按 `(origin, userId, spaceSlug)` 隔离缓存）。
- `Core/Media/`：`AuthenticatedImageLoader.swift`（含私有图片鉴权缓存与演示 SVG 兼容渲染）、`PhotoPreprocessor.swift`（EXIF 拍摄时间/GPS 提取 + ≤2048px 清洁 JPEG 转码 + 480×480 缩略图 + GPS 隐私剥离）。
- `Core/Geo/`：`GeoMath.swift`、`ChinaCalendar.swift`（2023–2026 法定节假日与调休）、`CityRegionsStore.swift`（内置 `cities.json` 与城市迷雾计算）。
- `Core/State/`：`AppState.swift` 全局状态与跨 Tab 联动导航。
- `Features/`：
  - `Auth/`：登录、注册与邀请码预览。
  - `Root/`：iOS 26 原生 Liquid Glass 4 Tab 主壳与空间切换胶囊。
  - `Map/`：Mapbox v11 视图、WGS-84 矢量足迹地图、照片相框 Pin、多档位可拖拽玻璃详情 Sheet，以及旅程回放（标准卡片 / 沉浸放映）与本地 H.264 MP4 视频导出（支持 9:16 竖屏安全区 / 16:9 横屏、视频章节目录与一键存相册/分享）。
  - `Trips/`：按年份分组的旅程列表、气泡时间流详情（图文记录 + 账单）与地点详情。
  - `Calendar/`：照片圆角月历网格（含休/班角标）+ 月份时间流。
  - `Review/`：年度/人生回顾（照片镂空大标题、365 天方格墙、城市足迹版图、旅程轨迹轮廓、招牌/家常/避雷美食菜单、组织贡献榜与原生 `ImageRenderer` 长图导出）。
  - `Editors/`：记一笔（多图 EXIF 上传与取消孤儿清理、地图点选坐标）、创建/编辑旅程、记账单、空间设置与邀请管理（含原生态分享链接）、受邀加入确认 Sheet、全屏缩放相册。

## 邀请链接（URL Scheme 与 Universal Links）

- **自定义 URL Scheme**：内置 `ourtrips://`，支持 `ourtrips://invite/<CODE>` 直接唤起 App 进入受邀加入流程，同时支持在邀请码输入框直接粘贴当前后端的完整邀请链接自动提取邀请码。历史链接中的 `origin` 参数必须与构建配置一致，外部链接不能切换后端；其他后端的邀请和空间链接不予处理。
- **Universal Links**：工程已配置 `OurTrips.entitlements`（`applinks:trips.yokumi.cn`）与 `onOpenURL` / `onContinueUserActivity` 监听，并由 Worker 在 `/.well-known/apple-app-site-association` 暴露 AASA（需在 Cloudflare Worker 环境变量配置 `APPLE_TEAM_ID` 或 `APPLE_APP_ID`）。若使用个人免费 Apple ID 真机调试，可在 Xcode 的 Signing & Capabilities 中临时移除 Associated Domains，仍可通过 `ourtrips://invite/<CODE>` 正常使用。
