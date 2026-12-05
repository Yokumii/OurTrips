package cn.yokumi.ourtrips.feature.root

import cn.yokumi.ourtrips.core.state.SessionState
import kotlinx.serialization.Serializable

/** 启动闪屏；会话恢复期间展示。 */
@Serializable
data object LaunchRoute

/** 登录页；未登录或会话失效时展示。 */
@Serializable
data object AuthRoute

/**
 * 登录后的主界面。参数是空间状态的会话代序：
 * 切换空间时代序递增，导航到新的 [MainRoute] 会让主界面整体重建，
 * 各 Tab 的局部状态随之清空，并回到默认的地图 Tab（对应 iOS 切空间后 selectedTab = .map）。
 */
@Serializable
data class MainRoute(val revision: Int)

/** 四个 Tab 的嵌套导航图路由（用于底栏选中态判定与独立返回栈保存/恢复）。 */
@Serializable
data object MapTabRoute

@Serializable
data object TripsTabRoute

@Serializable
data object CalendarTabRoute

@Serializable
data object ReviewTabRoute

/** 四个 Tab 嵌套图的起始首页目的地。 */
@Serializable
data object MapHomeRoute

@Serializable
data object TripsHomeRoute

@Serializable
data object CalendarHomeRoute

@Serializable
data object ReviewHomeRoute

/** 旅程详情页，归属 [TripsTabRoute] 嵌套图，由旅程列表推入。 */
@Serializable
data class TripDetailRoute(val tripId: String)

/** 从地图 Tab 推入的旅程详情页，归属 [MapTabRoute] 嵌套图，返回时回到地图状态。 */
@Serializable
data class MapTripDetailRoute(val tripId: String)

/** 从日历 Tab 推入的旅程详情页，归属 [CalendarTabRoute] 嵌套图，返回时回到原日历状态。 */
@Serializable
data class CalendarTripDetailRoute(val tripId: String)

/** 从回顾 Tab 推入的旅程详情页，归属 [ReviewTabRoute] 嵌套图，返回时回到原回顾状态。 */
@Serializable
data class ReviewTripDetailRoute(val tripId: String)

/** 根导航的三个阶段，由会话状态推导。 */
sealed interface RootPhase {
    data object Launch : RootPhase
    data object Auth : RootPhase
    data class Main(val revision: Int) : RootPhase
}

/**
 * 由会话状态推导当前应处的阶段。
 * 启动失败时进入登录页：错误横幅显示在登录卡片里，与 iOS AuthGateView 的 errorBanner 一致。
 */
fun rootPhaseFor(state: SessionState, revision: Int): RootPhase = when {
    state.isBooting -> RootPhase.Launch
    state.isAuthenticated -> RootPhase.Main(revision)
    else -> RootPhase.Auth
}
