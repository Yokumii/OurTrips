# OurTrips iOS 26 原生客户端

基于 **Swift 6 + SwiftUI + Observation (`@Observable`) + iOS 26 Liquid Glass** 构建的 `OurTrips` 原生 iOS 客户端，与 Web 端共享同一套 Cloudflare Workers + D1 + R2 后端。

## 功能概览

- **四大核心 Tab**：
  - **地图 (`Map`)**：全屏地图舞台，支持 **Mapbox Maps iOS v11**（3D 地球/平面投影、Standard 昼夜光照、3D 地形、路线与城市迷雾图层）与内置**离线中国地级市矢量足迹模式 (`VectorFootprintMapView`)** 双引擎切换；配备 iOS 26 Liquid Glass 顶部空间切换栏、年份筛选胶囊条、GPS 定位、地图截图分享卡生成以及多档位 (`detent`) 地点/旅程详情抽屉。
  - **旅程 (`Trips`)**：按年份筛选旅程卡片（封面拼贴、路线轨迹缩略图、里程与天数统计），点入旅程详情查看时间轴对话流、分币种账单明细，或启动**沉浸式逐站回放 (`TripPlaybackOverlayView`)**（支持拍立得沉浸放映模式与原生 `AVAssetWriter` MP4 视频及章节导出）。
  - **日历 (`Calendar`)**：支持「月历网格」与「时间轴信息流 (`Feed`)」双模式切换，包含含独立账单年份的月份快速选择器与单日详情抽屉。
  - **回顾 (`Review`)**：支持「人生」全量与单年份切换，包含照片拼贴镂空大字标题、多币种统计网格、365 天日历马赛克墙（含连续旅程色带）、高光时刻拼贴卡、年度足迹版图、双栏白线轨迹旅程卡、双线框衬线体年度美食菜单、组织空间同行贡献榜，以及原生 `ImageRenderer` 全长图导出。
- **创作与空间协作**：
  - **记一笔 (`MomentEditorSheet`)**：多图选择、客户端 EXIF GPS/拍摄时间自动提取、隐私脱敏重编码（`2048px` 主图 + `480px` 缩略图）、地图十字准星选点与草稿自动恢复、美食评价与多币种花费记录。
  - **旅程编辑器 (`TripEditorSheet`)** 与 **账单编辑器 (`BillEditorSheet`)**：支持站点顺序编排、分段交通方式（自驾/火车/飞机/轮渡）与多币种账单管理。
  - **空间设置与邀请 Deep Link (`SpaceSettingsSheet` / `InviteArrivalSheet`)**：支持创建组织空间、生成/复制邀请链接、解析 `ourtrips://invite/{CODE}` 及 Universal Links 邀请弹窗。

## 目录结构

```text
ios/
├── Config/
│   ├── Backend.xcconfig                  # 默认构建期后端地址与 Associated Domains 配置
│   ├── Backend.local.xcconfig.example    # 本地开发后端地址覆盖模板（Backend.local.xcconfig 已忽略）
│   └── Version.xcconfig                  # 应用版本号（由 release-please 与 package.json 同步）
├── OurTrips.xcodeproj/
├── OurTrips/
│   ├── App/                              # App 入口与 AppState 全局状态容器
│   ├── Core/
│   │   ├── Models/                       # 与 src/shared/types.ts 对齐的 Codable DTO 与错误类型
│   │   ├── Networking/                   # APIClient、鉴权图片加载器、QQ 头像加载器、离线 UI 测试 Mock
│   │   ├── Storage/                      # KeychainStore (Bearer Token) 与 PreferencesStore
│   │   ├── Theme/                        # OTTheme 暖纸编辑风颜色 Token 与 Liquid Glass 按钮样式
│   │   └── Utilities/                    # GeoMath、CityRegionsStore (迷雾计算)、EXIF 脱敏上传流水线
│   ├── Features/
│   │   ├── Auth/                         # 登录/注册与邀请码预览门户 (AuthGateView)
│   │   ├── Root/                         # 4-Tab 根容器、空间切换菜单、全局照片灯箱、受邀确认弹窗
│   │   ├── Map/                          # 地图 Tab、Mapbox v11 桥接、离线矢量地图、逐站回放与 MP4 导出
│   │   ├── Trips/                        # 旅程列表、旅程详情对话流、地点详情页
│   │   ├── Calendar/                     # 月历网格、时间轴 Feed 与单日详情页
│   │   ├── Review/                       # 年度/人生回顾页与高清长图导出渲染器
│   │   └── Editors/                      # 记一笔、旅程、地点、账单编辑器与空间管理面板
│   └── Resources/                        # Localizable.xcstrings (中英双语) 与内置 cities.json
├── OurTripsUITests/
│   └── OurTripsUITests.swift             # 18 个端到端确定性 XCUITest 用例
└── scripts/
    ├── test-ios.sh                       # 低资源占用的串行模拟器 UI 测试脚本
    └── package-unsigned-ipa.sh           # 无签名 Release IPA 打包脚本
```

## 快速开始

1. 使用 **Xcode 26+** 打开 `ios/OurTrips.xcodeproj`。
2. 配置后端地址（可选）：
   - 默认构建配置位于 `ios/Config/Backend.xcconfig`。
   - 如需连接本地 `pnpm dev` 或自定义后端，复制 `ios/Config/Backend.local.xcconfig.example` 为 `ios/Config/Backend.local.xcconfig` 并设置 `OURTRIPS_API_ORIGIN`。
3. 选择目标模拟器（如 **iPhone 17 Pro**）或真机，按 `Cmd + R` 构建运行。

## 应用更新与发布

- **检查更新**：启动后按 24 小时间隔异步检查更新，也可在「空间与设置 → 组织与账号 → 应用更新」手动检查或关闭自动检查。优先请求 `/api/updates/ios`，失败时回退至 GitHub Releases API；仅提示附带 `OurTrips-unsigned.ipa` 的正式版，下载后需自行重签安装。
- **自动发版**：由 `.github/workflows/release-please.yml` 管理 Release PR 与版本号（同步 `package.json` 和 `ios/Config/Version.xcconfig`）。合并 Release PR 或手动推送 `vMAJOR.MINOR.PATCH` 标签后，`.github/workflows/ios-unsigned-ipa.yml` 会自动构建并发布未签名 IPA。

## 工程化与质量门禁

iOS 工程已接入仓库统一的质量门禁体系（`scripts/check-ios-quality.mjs` + `ios/.swift-format`），会在 `pnpm check:ci` 与 Git Pre-commit 阶段自动执行：

```bash
# 1. 运行 iOS 静态质量门禁（Swift 格式检查 + OTTheme/Web Token 对齐 + cities.json 同步 + Localizable.xcstrings + Info.plist/pbxproj 校验）
pnpm check:ios

# 2. 使用 Xcode 内置 swift-format 自动格式化全部 Swift 源码
pnpm format:ios

# 3. 运行离线确定性 XCUITest 自动化测试套件
pnpm test:ios
```

## 可选：接入 Mapbox Maps iOS SDK v11

工程默认内置零第三方依赖的 `VectorFootprintMapView` 矢量足迹地图，无需额外配置即可直接编译运行全部功能。

若希望在 iOS 端启用与 Web 端一致的 **Mapbox 3D 地球 / Standard 昼夜光照 / 3D 地形与 3D 航拍回放**：

1. 在 Xcode 菜单选择 **File -> Add Package Dependencies...**
2. 输入包地址：`https://github.com/mapbox/mapbox-maps-ios.git`（版本选择 `11.0.0` 及以上），将 `MapboxMaps` 添加到 `OurTrips` Target。
3. `MapboxTravelMapView.swift` 通过 `#if canImport(MapboxMaps)` 条件编译，接入后无需修改任何业务代码，当空间配置了 Mapbox Token 时会自动切换至 Mapbox 3D 渲染引擎。

## 运行自动化 UI 测试

项目提供低内存占用的串行模拟器测试脚本 `ios/scripts/test-ios.sh`（自动禁用并行模拟器克隆、索引与冗余诊断进程，通过 `-UITesting` 启动参数注入离线确定性 Mock 数据）：

```bash
# 运行全部 18 个 XCUITest 用例
bash ios/scripts/test-ios.sh

# 仅运行单个指定测试用例
bash ios/scripts/test-ios.sh testTripPlaybackIntroDayStopSummaryAndStageMode
```
