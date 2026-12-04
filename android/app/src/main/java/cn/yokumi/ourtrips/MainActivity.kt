package cn.yokumi.ourtrips

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.deeplink.DeepLinkParser
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.state.SessionManager
import cn.yokumi.ourtrips.feature.root.OurTripsApp
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var sessionManager: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OurTripsTheme {
                OurTripsApp()
            }
        }
        handleDeepLinkIntent(intent)
    }

    // 冷启动路径里 intent 在 onCreate 与 onResume 之间可能被更新，再进行一次处理。
    override fun onResume() {
        super.onResume()
        handleDeepLinkIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    // 解析失败的链接静默忽略；boot 期间的链接由 SessionManager 暂存到会话恢复完成。
    private fun handleDeepLinkIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val link = DeepLinkParser.parse(rawUrl = data.toString(), origin = ServerConfig.currentOrigin) ?: return
        sessionManager.handleDeepLink(link)
    }
}
