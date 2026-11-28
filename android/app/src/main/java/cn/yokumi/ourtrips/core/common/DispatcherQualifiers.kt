package cn.yokumi.ourtrips.core.common

import javax.inject.Qualifier

// 注入协程调度器时使用的限定符，测试里可以换成 TestDispatcher。

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class DefaultDispatcher

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class MainDispatcher
