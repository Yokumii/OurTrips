package cn.yokumi.ourtrips.feature.map

import android.content.res.Configuration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Map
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
 * 地图 Tab 外壳：完整地图渲染随地图功能迁移，
 * 现阶段展示当前空间的真实概况（地点数与旅程数）。
 */
@Composable
internal fun MapTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = indexes?.let {
        stringResource(R.string.map_tab_summary, it.placesById.size, it.tripsById.size)
    }
    SpaceTabShell(
        space = space,
        icon = Icons.Outlined.Map,
        title = stringResource(R.string.tab_map),
        summary = summary,
        onRetry = onRetry,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun MapTabScreenLightPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot()
        MapTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onRetry = {},
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MapTabScreenDarkPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot()
        MapTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onRetry = {},
        )
    }
}
