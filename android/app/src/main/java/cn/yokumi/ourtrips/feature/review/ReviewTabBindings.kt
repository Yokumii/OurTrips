package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.CityBoundary

/**
 * 回顾 Tab 的纯参数绑定：状态与动作由 Hilt 接线方（回顾 Tab 内容槽）组装，
 * [ReviewTabScreen] 与 `MainShell` 保持纯 UI，测试和预览可用替身。
 */
data class ReviewTabBindings(
    val reviewState: ReviewUiState? = null,
    val cities: List<CityBoundary> = emptyList(),
    val onSetYear: (Int?) -> Unit = {},
    val onShowMessage: (String) -> Unit = {},
)
