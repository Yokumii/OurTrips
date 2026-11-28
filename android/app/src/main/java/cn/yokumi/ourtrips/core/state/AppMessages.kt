package cn.yokumi.ourtrips.core.state

import cn.yokumi.ourtrips.core.common.AppMessage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** 应用级的一次性提示，对应 iOS 的 showToast。界面层收集 [messages] 来展示。 */
@Singleton
class AppMessages @Inject constructor() {
    private val _messages = MutableSharedFlow<AppMessage>(extraBufferCapacity = 16)

    val messages: SharedFlow<AppMessage> = _messages.asSharedFlow()

    fun emit(message: AppMessage) {
        _messages.tryEmit(message)
    }
}
