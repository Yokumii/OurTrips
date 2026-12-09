# OurTrips Android 原生客户端

基于 **Kotlin 2.2 + Jetpack Compose + Material 3 + Hilt + Coroutines / Flow + Ktor 3** 构建的 `OurTrips` 原生 Android 客户端，完整对齐 `DESIGN.md` 暖纸编辑风（Editorial Paper）与悬浮玻璃壳层视觉规范，与 Web 端及 iOS 端共享同一套 Cloudflare Workers + D1 + R2 后端。

## 功能概览

- **四大核心 Tab**：
  - **地图 (`Map`)**：全出血地图舞台，支持 **Mapbox Maps Android v11 (`maps-compose`)**（Standard 3D / 经典平面底图样式、自动/黎明/白昼/黄昏/夜晚光照切换、平面墨卡托 / 3D 地球投影、随缩放自动倾斜、5 项底图要素显隐、分段多交通方式路线与城市迷雾图层）与内置**离线中国地级市矢量足迹模式 (`VectorFootprintMap`)** 自动降级双引擎；配备悬浮玻璃空间切换胶囊与用户头像菜单、点亮省市统计徽章、统一胶囊年份筛选条、GPS 定位、一键回初始视野以及地图设置底部抽屉 (`MapSettingsSheet`)。
  - **旅程 (`Trips`)**：按年份分组的旅程卡片列表（支持关键词实时搜索、年份胶囊筛选、封面缩略图、白边主题色点、累计天数与里程统计及下拉刷新）；点入旅程详情页 (`TripDetailScreen`) 查看行程日期与简介头部、照片拼图、四项核心指标以及按日排布的聊天气泡时间线（时刻记录气泡靠右、独立账单气泡靠左，支持组织空间成员头像标识、美食评价徽标与多币种花费胶囊）。
  - **日历 (`Calendar`)**：支持「月历网格 (`GRID`)」与「时间轴信息流 (`AGENDA`)」双模式切换，圆角照片月历内置中国法定节假日「休/班」角标 (`ChinaCalendar`)、快速年月选择抽屉 (`CalendarMonthPickerSheet`)、单日时刻与账单明细、前后有记录日期快速跳转、「回到今天」快捷按钮及关联旅程详情直达。
  - **回顾 (`Review`)**：支持「人生」全量与单年份切换，包含照片拼贴镂空大字标题 (`ReviewHeroSection`)、多币种统计网格、「每一年」生涯汇总表格、单年 365 天日历马赛克墙（含连续旅程色带，`ReviewYearMosaic`）、多布局高光时刻拼贴 (`ReviewHighlightsSection`)、可交互年度足迹版图（`ReviewFootprintSection`，支持点亮城市高亮与全图/已访视野切换）、路线轨迹旅程卡片 (`ReviewTripCardsSection`)、双线框衬线体年度美食菜单（`ReviewFoodMenuSection`，含招牌/家常/避雷分类）以及组织空间同行贡献榜 (`ReviewContributionsSection`)，并支持点击联动跳转至对应旅程详情或日历指定日期。
- **会话安全、多空间与协作体验**：
  - **认证门户与硬件级加密会话 (`AuthScreen` / `TinkSessionStore`)**：暖纸大气光晕登录卡片（支持后端首账号初始化状态提示）；登录态 Bearer Token 经 **Google Tink (`AES256_GCM`) + Android Keystore** 主密钥加密后存入 Jetpack DataStore；空间数据按 `(origin, userId, spaceSlug)` 提供原子写入的本地 JSON 快照缓存 (`SnapshotCache`)，切换空间时先秒开缓存再静默拉取最新快照。
  - **鉴权媒体与隐私头像加载 (`AuthenticatedMediaLoader` / `AvatarMediaLoader`)**：内置内存 LRU + 磁盘双层缓存，自动携带 Bearer Token 安全加载私有 R2 空间原图/缩略图与同源隐私代理 QQ 头像（含 `AndroidSVG` 矢量解码与彩色首字母头像兜底）。
  - **空间切换与邀请 Deep Link (`SpaceSwitcherMenu` / `InviteArrivalSheet`)**：支持个人空间与多个组织共享空间无缝切换（切换时递增会话代序自动重置各 Tab 局部状态与返回栈）；内置 `DeepLinkParser` 解析 Android App Links（`https://<host>/invite/<CODE>`、`https://<host>/s/<slug>/<view?>`）与自定义 Scheme（`ourtrips://invite/<CODE>`、`ourtrips://s/<slug>/<tab?>`），弹出受邀空间预览、角色说明与一键加入/进入已有空间确认抽屉。
  - **中英双语与深浅色自适应**：完整提供中文 (`values/strings.xml`) 与英文 (`values-en/strings.xml`) 双语词条，全面适配暖纸浅色 (`Paper`) 与炭墨深色 (`Charcoal`) 主题，地图悬浮控件随底图深浅自动切换对比度方案。

## 目录结构

```text
android/
├── build.gradle.kts                      # 根工程构建配置与 Spotless (ktlint 1.8.0) 格式化规则
├── settings.gradle.kts                   # 仓库源配置（Maven Central / Google / Mapbox Maven）
├── gradle.properties                     # Gradle JVM 参数、AndroidX 与 R8 构建配置
├── .editorconfig                         # Kotlin / Gradle 脚本缩进与代码风格基准
├── gradle/
│   └── libs.versions.toml                # Gradle Version Catalog 依赖与插件版本集中管理
└── app/
    ├── build.gradle.kts                  # 应用模块配置、构建期后端 Origin 校验与依赖声明
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml       # 权限声明、SingleTask 入口与 App Links / Scheme 过滤器
        │   ├── assets/
        │   │   └── cities.json           # 与 Web 端同步的中国省市行政边界 GeoJSON
        │   ├── keepRules/
        │   │   └── rules.keep            # Release 优化保留规则
        │   ├── res/                      # 应用图标、主题与中英双语字符串 (values / values-en / values-night)
        │   └── java/cn/yokumi/ourtrips/
        │       ├── OurTripsApplication.kt # Hilt Application 入口
        │       ├── MainActivity.kt        # Edge-to-Edge 单 Activity 宿主与 Intent 深链分发
        │       ├── core/
        │       │   ├── common/           # AppMessage 全局消息模型、协程作用域与 Dispatcher 限定符
        │       │   ├── config/           # ServerConfig 构建期后端地址规范化与安全校验
        │       │   ├── data/
        │       │   │   ├── cache/        # SnapshotCache 空间快照原子文件缓存
        │       │   │   ├── preferences/  # DataStore 地图偏好 (MapSettingsStore) 与最近空间持久化
        │       │   │   └── repository/   # AuthRepository 与 SpaceRepository 数据仓库
        │       │   ├── deeplink/         # AppDeepLink 模型与 DeepLinkParser 邀请码/路由解析器
        │       │   ├── designsystem/     # 暖纸/炭墨颜色 Token、排版、年度色板与编辑风公共组件
        │       │   ├── di/               # Hilt 依赖注入模块 (App / Network / Security / Preferences 等)
        │       │   ├── geo/              # GeoMath、CityRegionParser、CityRegionsStore 与城市迷雾算法
        │       │   ├── media/            # 鉴权图片加载器、QQ 头像加载器、双层缓存与图片载荷工具
        │       │   ├── model/            # 与 src/shared/types.ts 对齐的 kotlinx.serialization DTO
        │       │   ├── network/          # KtorApiClient、统一错误映射 (ApiError) 与 JSON 序列化配置
        │       │   ├── security/         # TinkSessionStore (Android Keystore + AES256-GCM 令牌存储)
        │       │   ├── spending/         # SpendingMath 多币种账单与时刻花销聚合计算
        │       │   ├── state/            # SessionManager、ActiveSpaceStore 与 SnapshotIndexes 内存索引
        │       │   ├── text/             # 日期、多币种金额与省市区划本地化格式化工具
        │       │   └── ui/               # 照片网格 (MediaGrid)、花费胶囊 (CostChips) 与账单分类 UI
        │       └── feature/
        │           ├── auth/             # 登录门户界面与 AuthViewModel
        │           ├── root/             # 根阶段路由、4-Tab 悬浮玻璃主外壳 (MainShell) 与全局模态宿主
        │           ├── map/              # 地图 Tab、Mapbox v11 桥接、离线矢量足迹图、定位与地图设置抽屉
        │           ├── trips/            # 旅程列表筛选、旅程详情页与按日聊天气泡时间轴
        │           ├── calendar/         # 月历网格/时间流双视图、法定节假日计算与年月选择抽屉
        │           ├── review/           # 年度/人生回顾各视觉板块、足迹投影与 ReviewViewModel
        │           ├── editor/           # 受邀加入空间预览与确认抽屉 (InviteArrivalSheet)
        │           └── playback/         # 逐站回放编排引擎、状态控制器、标准故事卡与沉浸放映覆盖层
        ├── debug/
        │   └── AndroidManifest.xml       # Debug 构建开启明文 HTTP (支持本机开发服联调)
        ├── test/                         # 35 个本地 JVM 单元测试套件 (Mock 网络、状态机、地理与业务模型)
        └── androidTest/                  # 15 个 Compose UI 与设备插桩测试套件
```

## 快速开始

### 1. 环境要求

- **Android Studio**：建议使用最新稳定版（工程基于 **AGP 9.5+**，`compileSdk 37`，`targetSdk 37`，最低支持 `minSdk 24` / Android 7.0）。
- **JDK**：源码字节码目标为 **Java 11**，Gradle 已集成 `foojay-resolver-convention` 自动解析所需 JDK Toolchain。

### 2. 配置 `android/local.properties`

为保证安全性，Android 客户端在构建期固化后端 Origin（拒绝任何通过外部链接动态篡改后端地址的行为），且 `android/local.properties` 已被 `.gitignore` 忽略。首次构建前请在 `android/local.properties` 中配置以下属性：

```properties
# Android SDK 路径（使用 Android Studio 打开 android 目录时会自动写入）
sdk.dir=/path/to/Android/Sdk

# [必填] 正式环境后端 Origin（Release 构建使用，必须为纯 https:// 域名，不带路径或查询串）
# 同时会自动提取其 host 注入 AndroidManifest 的 App Links 域名占位符 ${appLinkHost}
ourtrips.apiOrigin=https://trips.example.com

# [可选] Debug 构建后端覆盖地址（不填则默认沿用 ourtrips.apiOrigin；联调结束后记得注释或移除）
# 方式 A（推荐，免防火墙放行）：宿主机以 `pnpm exec vite --host 127.0.0.1` 显式绑定 IPv4 启动，
#         执行 `adb reverse tcp:5173 tcp:5173` 建立隧道后填 http://127.0.0.1:5173
# 方式 B（模拟器直连宿主机回环）：填 http://10.0.2.2:5173
ourtrips.apiOrigin.debug=http://127.0.0.1:5173

# [拉取依赖所需] Mapbox Maven 仓库下载密钥（具备 DOWNLOADS:READ 权限的 sk.eyJ1... 密钥）
# 也可不写在此文件，改用环境变量 MAPBOX_DOWNLOADS_TOKEN 或全局 ~/.gradle/gradle.properties 配置
MAPBOX_DOWNLOADS_TOKEN=sk.eyJ1Ijoi...

# [可选] Release 签名配置（也可放在 android/keystore.properties，或通过 -P / OURTRIPS_SIGNING_* 环境变量提供）
# 四项全部省略时将输出未签名 Release 包（不会回退 debug 签名）；仅配置部分项时构建会直接报错
ourtrips.signing.storeFile=keystore/release.jks
ourtrips.signing.storePassword=<your-store-password>
ourtrips.signing.keyAlias=ourtrips
ourtrips.signing.keyPassword=<your-key-password>
```

### 3. 构建与运行

1. 使用 **Android Studio** 打开仓库下的 `android` 子目录作为工程根目录，等待 Gradle Sync 完成。
2. 选择目标 Android 模拟器或真机，点击 **Run (`Shift + F10` / `Ctrl + R`)** 即可编译安装 `debug` 包。
3. 也可在终端进入 `android/` 目录通过 Gradle Wrapper 构建安装：

```bash
# macOS / Linux
cd android && ./gradlew :app:installDebug

# Windows PowerShell
Set-Location android; .\gradlew.bat :app:installDebug
```

### 4. Release 打包与签名

Release 构建默认开启 **AGP 9 完整 R8 代码优化与资源缩减**（自定义保留规则位于 `app/src/main/keepRules/rules.keep`）、强制禁用明文 HTTP（`usesCleartextTraffic="false"`），并在备份规则中排除了 Android Keystore 绑定的 Tink Keyset 与 DataStore 加密令牌。

签名与版本配置按 `Gradle 属性 (-P)` > `环境变量` > `android/keystore.properties` > `android/local.properties` 优先级解析：

| 配置项 | 环境变量 | 说明 |
| --- | --- | --- |
| `ourtrips.apiOrigin` | `OURTRIPS_API_ORIGIN` | 正式后端 HTTPS Origin（必填） |
| `ourtrips.signing.storeFile` | `OURTRIPS_SIGNING_STORE_FILE` | Keystore 路径（相对路径基于 `android/` 解析） |
| `ourtrips.signing.storePassword` | `OURTRIPS_SIGNING_STORE_PASSWORD` | Keystore 密码 |
| `ourtrips.signing.keyAlias` | `OURTRIPS_SIGNING_KEY_ALIAS` | 密钥别名 |
| `ourtrips.signing.keyPassword` | `OURTRIPS_SIGNING_KEY_PASSWORD` | 密钥密码 |
| `ourtrips.versionCode` | `OURTRIPS_VERSION_CODE` | 可选，正整数版本号覆盖（默认 `1`） |
| `ourtrips.versionName` | `OURTRIPS_VERSION_NAME` | 可选，展示版本名覆盖（默认 `1.0`） |

> 密钥文件（`*.jks`、`*.keystore`、`android/keystore/`、`android/keystore.properties`、`android/local.properties`）均已加入 `.gitignore`，请务必离线妥善备份发布用 Keystore 与密码，避免后续无法覆盖安装升级。

```bash
# 构建 Release APK（输出至 android/app/build/outputs/apk/release/）
cd android && ./gradlew :app:assembleRelease

# 构建 Google Play App Bundle (AAB)（输出至 android/app/build/outputs/bundle/release/）
cd android && ./gradlew :app:bundleRelease

# 构建时临时覆盖版本号与版本名
cd android && ./gradlew :app:assembleRelease \
  -Pourtrips.versionCode=2 \
  -Pourtrips.versionName=1.1.0

# Windows PowerShell
Set-Location android; .\gradlew.bat :app:assembleRelease
```

## 双地图引擎与降级机制

Android 工程在构建期集成了 **Mapbox Maps SDK for Android v11**（`com.mapbox.maps:android-ndk27` 与 `maps-compose-ndk27`），客户端源码与构建产物中无需硬编码任何公开渲染令牌（`pk.*`）：

- **Mapbox 3D / 矢量模式 (`MapboxTravelMap`)**：进入空间后，客户端自动读取空间快照下发的 `effectiveMapboxToken`（由后端环境变量 `MAPBOX_TOKEN` 或空间级自定义 Token 提供），动态初始化 Mapbox 渲染引擎，支持 Standard 3D 建筑地标、五档昼夜光照、3D 地球投影、路线与迷雾图层及遥测隐私开关。
- **离线矢量足迹降级模式 (`VectorFootprintMap`)**：当空间未配置公开 Mapbox Token 时，地图 Tab 自动无缝切换至内置 `assets/cities.json` 驱动的纯 Compose Canvas 矢量足迹地图，支持手势缩放平移、点亮省市着色、行程轨迹绘制与地点锚点交互，零外部瓦片依赖即可开箱运行全部功能。

## 架构设计与跨端一致性约束

- **严格单向分层与平级隔离**：
  - `feature/*` 负责各业务模块界面与 `ViewModel`，单向依赖 `core/*`，平级 `feature/*` 子包之间严禁横向互相引用（跨模块复用的取色、头像、照片网格等统一沉淀至 `core/ui` 或 `core/media`）；
  - `core/*` 严禁反向 `import cn.yokumi.ourtrips.feature.*`；
  - `core/designsystem/*` 作为纯视觉原子组件叶子层，严禁直接依赖 `core/model/*` 业务 DTO。
- **状态与纯 UI 解耦**：`OurTripsRoot`、`MainShell`、`MapTabScreen`、`ReviewTabScreen` 等核心界面均拆分为「Hilt `ViewModel` 状态绑定层」与「纯参数无副作用 `@Composable` 渲染层」，使 Compose Preview 与插桩 UI 测试无需启动真实网络或完整依赖图即可确定性运行。
- **多端数据与视觉对齐**：
  - 浅色 (`Paper*`) 与深色 (`Charcoal*`) 颜色常量（`core/designsystem/Color.kt`）与 Web 端 `src/client/styles/tokens.css` 逐项对齐；
  - 年份轨迹调色板（`core/designsystem/YearPalette.kt`）与 `src/shared/geo.ts` 中的 `YEAR_COLORS` 严格一致；
  - 内置行政区划边界（`app/src/main/assets/cities.json`）与 `public/map/cities.json` 保持字节级同步。

## 代码审阅准则与常见避坑指南

以下规范沉淀自历史代码审阅与真机/模拟器排障实践，新增功能或重构审阅时请逐条对照：

### 1. 代码组织与刻意保留的架构契约（切勿误改）

- **按领域分包、拆分单文件职责，不照搬 iOS 历史包袱**：
  - iOS 端的既有历史妥协（如大杂烩工具类）不要求在 Android 复刻；包结构必须按领域清晰划分（`core/<domain>`、`feature/<domain>`），避免单文件空壳包，也严禁在单文件内混塞不相关的顶层对象或堆砌成近千行的 God File。
  - 纯计算模型、`UiState`、几何投影数学与 `@Composable` 界面必须分文件组织，所有纯逻辑独立配备本地 JVM 单元测试；通用几何判定（如 `CityBoundary.contains` 射线法、`TripDTO.coversYear`）必须在 `core/` 收敛唯一实现，禁止跨模块复制粘贴。
- **保留「纯 UI + 参数包 + 根部内容槽」模式**：
  - Compose 插桩测试宿主并非 Hilt Activity，无法在测试中构造默认 `hiltViewModel()`。**切勿**为了“简化代码”把 `viewModel: XxxViewModel = hiltViewModel()` 塞回各 Screen 的默认参数。
  - 重计算型 `ViewModel`（如 `ReviewViewModel`）必须通过内容槽下沉至对应 Tab 路由（如 `ReviewHomeRoute`）内部按需创建与收集，切勿挂在 `MainShell` 外层导致停留在地图首页时也触发后台急切重算与外层重组。
- **保留代序校验与全局媒体入口**：
  - `ActiveSpaceStore` 的 `switchGeneration` / `refreshGeneration` 双代序机制用于丢弃慢速旧空间迟到响应、防止空间数据串名；`MainRoute(revision)` 递增重建主界面用于切换空间后彻底清空各 Tab 局部状态；`MediaLoadersEntryPoint` 绕过导航条目直接获取应用级媒体缓存单例。以上均为刻意设计，切勿当作冗余代码删除。

### 2. 协程生命周期、响应式状态流与性能避坑

- **跨路由转场的状态流转必须托管至 `@ApplicationScope`**：
  - 登录成功（`AuthRoute` 弹出切入 `MainRoute`）、接受邀请或切换空间（`MainRoute(oldRevision)` 重建）会立即销毁旧页面的 `ViewModel` 并取消其 `viewModelScope`。
  - 若在调用方 `viewModelScope` 中直接串行挂起拉取新空间快照，在途请求会在页面退场动画结束时被 `JobCancellationException` 取消，导致界面永久卡在「正在加载空间」。因此 `SessionManager` 与 `ActiveSpaceStore` 的核心激活/切换/登出操作统一通过 `@ApplicationScope`（配合 `CoroutineStart.UNDISPATCHED` 保证同步测试帧序）启动并 `join()`。
- **严禁在 Flow 转换算子内反向写入上游 `MutableStateFlow`**：
  - 切勿在 `combine(...).mapLatest { ... }` 等转换块内执行 `_selectedYear.value = null` 等副作用回写，这既违反单向数据流纯函数原则，又必定触发二次全量 CPU 重算；修正后的派生值应直接随下游 `UiState` 输出。
- **严禁为异步 `StateFlow` 编写主线程同步重算兜底**：
  - 当后台计算的 `StateFlow` 初始值为 `null` 时，切勿在 Screen 中写 `bindings.state ?: remember(...) { HeavyModel.compute(...) }`——生产环境首帧必然为 `null`，该写法会把原本卸载到后台线程的密集计算直接拉回主线程同步执行。Preview 与测试应显式传入构造好的 `UiState`，生产态 `null` 展示轻量加载态。
- **确保 `remember` 缓存键稳定命中**：
  - 快照查找表统一复用 `SnapshotIndexes(snapshot)`；切勿把每次重组新分配的 `filter` / `sortedBy` 临时 `List` 作为 `remember(tempList)` 的 key（每次重组实例均不相等会导致缓存形同虚设），应以稳定的 `snapshot`、`indexes` 或业务 ID 为 key。

### 3. Compose 绘制、布局与屏幕密度（`dp` / `px`）避坑

- **严禁混用 iOS `pt` 与 Android 裸 `px`**：
  - Compose `Canvas` 的 `Stroke(width)`、视口让位边距与手势命中容差单位均为像素（`px`）。移植 iOS 数值时必须经 `LocalDensity` 从 `dp` 换算为 `px`，否则在高密度屏幕上线条会退化为发丝线、路线点击热区会缩小至无法点中。
- **`Canvas` 几何缓存与大规模网格扁平化**：
  - 地图、足迹版图、轨迹剪影与虚线引导线必须使用 `Modifier.drawWithCache`（或按画布尺寸与数据 `remember`）缓存投影对象、多边形 `Path`、`PathEffect` 与 `TextLayoutResult`（文字测量缓存 key 需包含 `density.fontScale`），严禁在 `onDraw` 每帧分配路径或重复做三角函数大圆弧采样。
  - `pointerInput` 手势块避免以高频变化的选中态（如当前高亮城市 ID）作为重启 key，应改用 `rememberUpdatedState` 读取最新值。
  - 对 365 天日历马赛克墙等高密度矩阵，统一使用单张或按月 `Canvas` 绘制配合坐标反算命中（并保证合理触控吸附半径），避免在单个 `LazyColumn` 条目内展开近千个嵌套 `Box` 节点；列表循环内绘制占比条优先用 `Spacer.drawBehind`，避免滥用触发子组合（Subcomposition）的 `BoxWithConstraints`。
- **`Row` 多重 `weight` 截断与圆角水波纹溢出**：
  - 同一 `Row` 中切勿同时对左侧自适应文本使用 `weight(1f, fill = false)`、对中间点状引导线使用 `weight(1f)`（Compose 会死板均分 50% / 50% 宽度，导致长文本提前截断、短文本右侧无法贴齐），此类「标题 + 弹性引导线 + 尾部标签」布局应使用轻量自定义 `Layout` 按顺序测量分配剩余宽度。
  - 圆角卡片点击交互优先使用 `Surface(onClick = ..., shape = ...)`（或在 `.clickable` 之前先 `.clip(shape)`），避免点击水波纹溢出圆角边界；避免在赋值表达式（如 `val rest = if (...) { HeaderCard(); list.drop(1) }`）内夹带发射 `@Composable` 节点。

### 4. 多语言、主题 Token 与导航接线规范

- **导航嵌套图与具名事件**：每个 Tab 内部推入的子页面（如 `TripDetailScreen`）必须注册在对应 Tab 的嵌套 `navigation<TabRoute>` 图下，确保外层悬浮顶/底栏显隐、底栏选中态（`hierarchy.any { it.hasRoute(...) }`）与多返回栈保存/恢复行为确定；跨 Tab 联动请求使用具名数据类（如 `CalendarFocusRequest`）而非裸 `Pair`。
- **颜色、排版与穷尽枚举**：禁止在业务层硬编码 `Color(0xFF...)` 字面量或脱离主题直接构造 `TextStyle(...)`，统一接入 `core/designsystem` Token 与 `MaterialTheme.typography.*.copy(...)`；业务枚举（如 `CostKind`、`CostVerdict`）文案与样式映射使用嵌套 `when` 保证编译器穷尽检查，不用宽泛 `else` 掩盖新增分支。
- **国际化与城市去重口径**：纯模型层禁止硬编码中文顿号（如 `joinToString("、")`），应保留结构化列表交由 UI 层按 `LocalLocale.current.platformLocale` 选择分隔符，调用 `DateText` 时同样显式透传当前 `Locale`；涉及城市统计与去重时统一使用 `RegionText.stripCitySuffix` 去除行政区划后缀，避免 `"杭州市"` 与 `"杭州"` 重复计数。

### 5. SDK 边界、IDE 配置与工具链踩坑记录

- **`minSdk 24` 与测试依赖边界**：工程最低支持 API 24 且未启用 Core Library Desugaring，请勿在源码中使用 `java.time.*`（日期计算统一走 `DateText` 基于 GMT `Calendar` 的无夏令时漂移实现）；本地 JVM 单测环境中 `android.util.LruCache` 为未实现 Stub，内存 LRU 缓存请统一使用 `androidx.collection.LruCache`。
- **Kotlin 2.2、Navigation 2.10 与 Compose 1.13 测试 API**：
  - Kotlin 2.2 在构造函数参数上标记 Hilt 限定符（如 `@IoDispatcher`、`@DefaultDispatcher`、`@ApplicationScope`）必须显式加上 `@param:` 目标前缀；
  - Navigation 2.10 的 `hasRoute` 与 `hierarchy` 位于 `androidx.navigation.NavDestination.Companion` 上；
  - Compose 1.13 UI 测试统一使用 `androidx.compose.ui.test.junit4.v2.createComposeRule`。
- **Spotless `ktlint` 与 `.editorconfig` 分离原因**：Android Studio 内置 EditorConfig 检查器在未安装第三方插件时不识别 `ktlint_*` 自定义属性并会报黄色警告。因此 `android/.editorconfig` 仅保留标准属性与 JetBrains `ij_kotlin_*` 属性，三条 `ktlint_*` 规则统一通过 `android/build.gradle.kts` 的 `editorConfigOverride` 注入，请勿将 `ktlint_*` 移回 `.editorconfig`；源码严禁通配符导入（`import foo.*`）与行内全限定名。
- **本机联调 `adb reverse` 与 IPv6 陷阱**：Vite 默认可能绑定 IPv6 回环 `::1`，而 `adb reverse tcp:5173 tcp:5173` 仅转发 IPv4 流量；联调本机开发服务器时务必以 `pnpm exec vite --host 127.0.0.1` 启动，并在联调完毕后及时注释或移除 `android/local.properties` 中的 `ourtrips.apiOrigin.debug`，以免日常构建持续指向本机端口。

## 工程化与质量门禁

Android 工程已接入仓库统一的质量门禁体系（`scripts/check-android-quality.mjs` + Spotless `ktlint`），会在 `pnpm check:ci` 与 Git Pre-commit 钩子（当改动涉及 `android/`、`tokens.css`、`geo.ts` 或 `cities.json` 时）自动触发：

```bash
# 1. 运行 Android 质量门禁：
#    - 校验 Color.kt / YearPalette.kt 与 Web tokens.css / geo.ts 颜色 Token 一致性
#    - 校验 assets/cities.json 与 public/map/cities.json 字节级同步
#    - 校验 core -> feature 与 designsystem -> model 架构分层边界
#    - 校验 values/strings.xml 与 values-en/strings.xml 中英双语 Key 对齐
#    - 若本机存在 Java 与 Android SDK 环境，自动运行 Gradle :spotlessCheck (ktlint)
pnpm check:android

# 2. 使用 Spotless (ktlint) 自动格式化全部 Kotlin 源码与 .gradle.kts 脚本
pnpm format:android
```

## 运行自动化测试与深链调试

### 1. 本地 JVM 单元测试 (`src/test`)

无需启动模拟器或连接真机，直接在宿主机 JVM 上运行 35 个单元测试套件（覆盖 DTO JSON 契约、Ktor `MockEngine` 网络层、会话与空间切换状态机、深链解析、城市迷雾与投影算法、中国法定节假日月历、多币种花销聚合与回顾页视图模型）：

```bash
# AGP 9 下任务名须写完整名称（不可简写为 test），低内存环境可附加：
# --no-daemon -Pkotlin.compiler.execution.strategy=in-process --console=plain

# macOS / Linux
cd android && ./gradlew :app:testDebugUnitTest

# Windows PowerShell
Set-Location android; .\gradlew.bat :app:testDebugUnitTest

# 仅运行单个指定单元测试类
cd android && ./gradlew :app:testDebugUnitTest --tests "cn.yokumi.ourtrips.core.deeplink.DeepLinkParserTest"
```

### 2. 设备与模拟器插桩测试 (`src/androidTest`)

启动 Android 模拟器或连接真机后，可运行 15 个插桩与 Compose UI 测试套件（覆盖 Android Keystore + Tink 会话加密持久化、DataStore 偏好存储、鉴权图片缓存加载器、登录页、4-Tab 根导航外壳、地图与日历/回顾交互及受邀确认抽屉）：

```bash
# 运行全部插桩与 Compose UI 测试
cd android && ./gradlew :app:connectedDebugAndroidTest

# 仅运行单个指定插桩测试类
cd android && ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=cn.yokumi.ourtrips.feature.root.MainShellTest
```

### 3. 使用 `adb` 联调邀请与空间 Deep Link

应用已注册 `ourtrips://` 自定义 Scheme 与 HTTPS App Links，开发期间可通过 `adb` 直接触发深链跳转测试：

```bash
# 触发空间邀请确认抽屉
adb shell am start -W -a android.intent.action.VIEW -d "ourtrips://invite/ABCD1234" cn.yokumi.ourtrips

# 切换至指定空间并打开目标 Tab（支持 map / trips / calendar / review）
adb shell am start -W -a android.intent.action.VIEW -d "ourtrips://s/demo-space/review" cn.yokumi.ourtrips
```
