package cn.yokumi.ourtrips.feature.playback.export

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Media3 单帧时间戳迭代器与 30fps 微秒换算单元测试。 */
@OptIn(UnstableApi::class)
class TripPlaybackTimestampTest {

    @Test
    fun `frameTimestampUs produces monotonic 30fps microsecond timestamps`() {
        assertEquals(0L, SingleFrameTimestampIterator.frameTimestampUs(0))
        assertEquals(33_333L, SingleFrameTimestampIterator.frameTimestampUs(1))
        assertEquals(1_000_000L, SingleFrameTimestampIterator.frameTimestampUs(30))
        assertEquals(10_000_000L, SingleFrameTimestampIterator.frameTimestampUs(300))
    }

    @Test
    fun `SingleFrameTimestampIterator yields once and copyOf resets state`() {
        val iterator = SingleFrameTimestampIterator(66_666L)
        assertTrue(iterator.hasNext())
        assertEquals(66_666L, iterator.lastTimestampUs)
        assertEquals(66_666L, iterator.next())
        assertFalse(iterator.hasNext())

        val copied = iterator.copyOf()
        assertTrue(copied.hasNext())
        assertEquals(66_666L, copied.next())
        assertFalse(copied.hasNext())
    }
}
