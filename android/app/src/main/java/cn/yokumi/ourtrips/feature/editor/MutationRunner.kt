package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.network.ApiError
import kotlinx.coroutines.CancellationException

/**
 * 统一的写操作异常分发：
 * - `401` 交由 [onUnauthorized]（如关闭当前模态，全局会话层已处理登出）；
 * - [CancellationException] 原样重抛，遵守结构化并发；
 * - 其余 [ApiError] 与未知异常转换为 [AppMessage] 交由 [onFailure]。
 */
internal suspend inline fun runGuardedMutation(
    crossinline onUnauthorized: () -> Unit = {},
    crossinline onFailure: suspend (AppMessage) -> Unit,
    crossinline block: suspend () -> Unit,
) {
    try {
        block()
    } catch (error: ApiError) {
        if (error.isUnauthorized) {
            onUnauthorized()
        } else {
            onFailure(error.userMessage)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        onFailure(AppMessage.Plain(error.message.orEmpty()))
    }
}

/** 轻量防重入锁集合，供各领域控制器拦截快速连点发出的重复删除/撤销请求。 */
internal class InFlightKeyGuard {
    private val activeKeys = mutableSetOf<String>()

    fun tryAcquire(key: String): Boolean = activeKeys.add(key)

    fun release(key: String) {
        activeKeys.remove(key)
    }
}
