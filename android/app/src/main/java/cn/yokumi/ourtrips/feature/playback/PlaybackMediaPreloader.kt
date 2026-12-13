package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.media.MediaPreloader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 逐站回放下一站媒体预热器：
 * 在切页时提前预加载下一张站点页的图片原图与缩略图，并在单次回放周期内对已请求路径去重。
 */
internal class PlaybackMediaPreloader(
    private val scope: CoroutineScope,
    private val mediaPreloader: MediaPreloader,
    private val preloadDispatcher: CoroutineDispatcher,
) {
    private val preloadedPaths = HashSet<String>()

    fun clear() {
        preloadedPaths.clear()
    }

    fun preloadNextStop(plan: PlaybackPlan, currentSlideIndex: Int) {
        val upcoming = plan.slides
            .drop(currentSlideIndex + 1)
            .firstOrNull { it is PlaybackSlide.Stop } as? PlaybackSlide.Stop
            ?: return
        val nextStop = plan.stops.getOrNull(upcoming.stopIndex) ?: return
        for (item in nextStop.images) {
            val candidates = listOf(item.url, item.thumbUrl).filter { it.isNotBlank() }
            for (path in candidates) {
                if (preloadedPaths.add(path)) {
                    scope.launch(preloadDispatcher) {
                        runCatching { mediaPreloader.preload(path = path, mimeTypeHint = item.mimeType) }
                    }
                }
            }
        }
    }
}
