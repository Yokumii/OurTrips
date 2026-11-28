package cn.yokumi.ourtrips.feature.trips

import android.content.res.Configuration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Route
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
 * 旅程 Tab 外壳：旅程列表与详情随旅程功能迁移，
 * 现阶段展示当前空间的旅程总数。
 */
@Composable
internal fun TripsTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = indexes?.let {
        stringResource(R.string.trips_tab_summary, it.tripsById.size)
    }
    SpaceTabShell(
        space = space,
        icon = Icons.Outlined.Route,
        title = stringResource(R.string.tab_trips),
        summary = summary,
        onRetry = onRetry,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun TripsTabScreenLightPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot()
        TripsTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onRetry = {},
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TripsTabScreenDarkPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot()
        TripsTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onRetry = {},
        )
    }
}
