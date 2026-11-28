package cn.yokumi.ourtrips.feature.root

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme

/** 根组合函数；各屏幕和导航图随着 iOS 功能的迁移逐步挂到这里。 */
@Composable
fun OurTripsApp(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OurTripsAppLightPreview() {
    OurTripsTheme {
        OurTripsApp()
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OurTripsAppDarkPreview() {
    OurTripsTheme {
        OurTripsApp()
    }
}
