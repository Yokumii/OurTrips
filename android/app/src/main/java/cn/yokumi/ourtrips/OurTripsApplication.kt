package cn.yokumi.ourtrips

import android.app.Application
import cn.yokumi.ourtrips.core.common.ApplicationScope
import cn.yokumi.ourtrips.core.state.SessionManager
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 应用入口，Hilt 的依赖图以它为根生成。 */
@HiltAndroidApp
class OurTripsApplication : Application() {

    @Inject
    lateinit var sessionManager: SessionManager

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // 应用启动时确认登录状态并加载上次打开的空间。
        applicationScope.launch {
            sessionManager.boot()
        }
    }
}
