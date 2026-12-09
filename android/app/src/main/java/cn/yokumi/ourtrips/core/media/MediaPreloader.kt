package cn.yokumi.ourtrips.core.media

/** 后台静默预热媒体文件到本地缓存的可注入接口（便于 JVM 单测替换）。 */
fun interface MediaPreloader {
    suspend fun preload(path: String, mimeTypeHint: String?)
}

/** 基于 [AuthenticatedMediaLoader] 的媒体预热器：下载并落盘至当前命名空间缓存，不阻塞主线程解码。 */
class AuthenticatedMediaPreloader(private val loader: AuthenticatedMediaLoader) : MediaPreloader {
    override suspend fun preload(path: String, mimeTypeHint: String?) {
        if (path.isBlank()) return
        loader.loadCachedFile(path = path, mimeTypeHint = mimeTypeHint)
    }
}
