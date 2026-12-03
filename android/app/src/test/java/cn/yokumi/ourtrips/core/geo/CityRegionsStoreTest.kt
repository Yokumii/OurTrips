package cn.yokumi.ourtrips.core.geo

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** 城市边界缓存仓库：验证注入调度器、并发首调仅解析一次与异常回退。 */
class CityRegionsStoreTest {

    private val sampleJson = """
        {"type":"FeatureCollection","features":[
            {"type":"Feature",
             "properties":{"id":"130100","name":"石家庄市","cx":114.49,"cy":38.096},
             "geometry":{"type":"Polygon","coordinates":[[
                 [113.8,38.4],[114.9,38.4],[114.9,37.7],[113.8,37.7],[113.8,38.4]
             ]]}}
        ]}
    """.trimIndent()

    @Test
    fun `concurrent first calls load only once on the injected dispatcher`() = runTest {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val loads = AtomicInteger(0)
        val store = CityRegionsStore.forTesting(io = ioDispatcher) {
            loads.incrementAndGet()
            sampleJson
        }

        val results = (1..5).map { async { store.cities() } }.awaitAll()

        assertEquals(1, loads.get())
        assertTrue(results.all { it.size == 1 && it.single().id == "130100" })
    }

    @Test
    fun `subsequent calls reuse cached boundaries without reloading`() = runTest {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val loads = AtomicInteger(0)
        val store = CityRegionsStore.forTesting(io = ioDispatcher) {
            loads.incrementAndGet()
            sampleJson
        }

        val first = store.cities()
        val second = store.cities()

        assertEquals(1, loads.get())
        assertEquals(first, second)
    }

    @Test
    fun `loader failure yields an empty list instead of throwing`() = runTest {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val store = CityRegionsStore.forTesting(io = ioDispatcher) {
            throw IOException("missing asset")
        }

        assertTrue(store.cities().isEmpty())
    }
}
