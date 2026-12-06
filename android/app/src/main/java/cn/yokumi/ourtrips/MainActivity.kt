package cn.yokumi.ourtrips

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.animation.DecelerateInterpolator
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

private const val SYSTEM_SPLASH_EXIT_DURATION_MS = 220L

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var sessionManager: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        // API 24-30 切回正式窗口主题，避免冷启动图标留在底层窗口背景上。
        setTheme(R.style.Theme_OurTrips)
        super.onCreate(savedInstanceState)
        configureSystemSplashExit()
        enableEdgeToEdge()
        setContent {
            OurTripsTheme {
                OurTripsApp()
            }
        }
        handleDeepLinkIntent(intent)
    }

    private fun configureSystemSplashExit() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        splashScreen.setOnExitAnimationListener { splashView ->
            var removed = false
            fun removeOnce() {
                if (!removed) {
                    removed = true
                    splashView.remove()
                }
            }
            splashView.animate()
                .alpha(0f)
                .setDuration(SYSTEM_SPLASH_EXIT_DURATION_MS)
                .setInterpolator(DecelerateInterpolator())
                .setListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) = removeOnce()

                        override fun onAnimationCancel(animation: Animator) = removeOnce()
                    },
                )
                .start()
        }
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
