package cn.yokumi.ourtrips.feature.calendar

import android.content.res.Configuration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.root.PreviewSamples
import cn.yokumi.ourtrips.feature.root.SpaceTabShell

/**
 * 日历 Tab 外壳：月历与日期选择随日历功能迁移，
 * 现阶段展示快照覆盖的年份数。
 */
@Composable
internal fun CalendarTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = indexes?.let {
        stringResource(R.string.calendar_tab_summary, it.availableYears.size)
    }
    SpaceTabShell(
        space = space,
        icon = Icons.Outlined.CalendarMonth,
        title = stringResource(R.string.tab_calendar),
        summary = summary,
        onRetry = onRetry,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun CalendarTabScreenLightPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot()
        CalendarTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onRetry = {},
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CalendarTabScreenDarkPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot()
        CalendarTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onRetry = {},
        )
    }
}
