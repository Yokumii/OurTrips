package cn.yokumi.ourtrips.core.deeplink

import java.util.UUID

/** 一条邀请深链；每次接收都生成新的 [id]，便于界面区分"再次打开同一条邀请"。 */
data class PendingInviteLink(
    val id: String = UUID.randomUUID().toString(),
    val code: String,
)

/** 空间深链里的目标页签；跨页签跳转落地前仅用于解析对齐 iOS 的 MainTab。 */
enum class SpaceTab {
    MAP,
    TRIPS,
    CALENDAR,
    REVIEW,
}

/** 支持的深链形态，与 Web 路由一致（`/invite/<CODE>`、`/s/<slug>/<view>`）。 */
sealed interface AppDeepLink {
    data class Invite(val invite: PendingInviteLink) : AppDeepLink
    data class Space(val slug: String, val tab: SpaceTab?) : AppDeepLink
}
