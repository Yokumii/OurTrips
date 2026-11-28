package cn.yokumi.ourtrips.core.common

import javax.inject.Qualifier

// 应用级协程作用域：与进程同生命周期，用于后台任务。

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope
