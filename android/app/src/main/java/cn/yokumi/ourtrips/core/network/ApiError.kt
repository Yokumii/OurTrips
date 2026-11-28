package cn.yokumi.ourtrips.core.network

import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage

/**
 * 后端 API 调用失败，与 iOS 的 APIError 对应。
 * [statusCode] 供逻辑判断，[userMessage] 是直接可以展示给用户的文案。
 */
sealed class ApiError(val statusCode: Int?, val userMessage: AppMessage) : Exception() {
    class InvalidServerAddress : ApiError(null, AppMessage.Resource(R.string.error_invalid_server_address))

    class Network(detail: String) : ApiError(null, AppMessage.Resource(R.string.error_network, detail))

    class InvalidServerResponse :
        ApiError(null, AppMessage.Resource(R.string.error_invalid_server_response))

    class Http(statusCode: Int, serverMessage: String?) :
        ApiError(statusCode, serverMessage?.let(AppMessage::Plain) ?: fallbackMessage(statusCode))

    class Decoding(detail: String) :
        ApiError(null, AppMessage.Resource(R.string.error_decoding, detail))

    val isUnauthorized: Boolean
        get() = statusCode == 401

    val isForbidden: Boolean
        get() = statusCode == 403
}

// 后端没有给出可读的错误信息时，按状态码给出兜底文案。
private fun fallbackMessage(statusCode: Int): AppMessage = when (statusCode) {
    401 -> AppMessage.Resource(R.string.error_unauthorized)
    403 -> AppMessage.Resource(R.string.error_forbidden)
    404 -> AppMessage.Resource(R.string.error_not_found)
    409 -> AppMessage.Resource(R.string.error_conflict)
    else -> AppMessage.Resource(R.string.error_http, statusCode)
}
