package cn.yokumi.ourtrips

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** 应用入口，Hilt 的依赖图以它为根生成。 */
@HiltAndroidApp
class OurTripsApplication : Application()
