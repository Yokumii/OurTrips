package cn.yokumi.ourtrips.feature.review

import android.content.res.Configuration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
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
 * 回顾 Tab 外壳：年度回顾随回顾功能迁移，
 * 现阶段展示当前空间的时刻总数。
 */
@Composable
internal fun ReviewTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = indexes?.let {
        stringResource(R.string.review_tab_summary, it.momentsById.size)
    }
    SpaceTabShell(
        space = space,
        icon = Icons.Outlined.AutoAwesome,
        title = stringResource(R.string.tab_review),
        summary = summary,
        onRetry = onRetry,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun ReviewTabScreenLightPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot()
        ReviewTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onRetry = {},
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReviewTabScreenDarkPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot()
        ReviewTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onRetry = {},
        )
    }
}
