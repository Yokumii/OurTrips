package cn.yokumi.ourtrips.core.geo

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 在真实 Android AssetManager 环境下验证内置 assets/cities.json 的解析、进程内缓存与坐标命中。 */
@RunWith(AndroidJUnit4::class)
class CityRegionsStoreInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun loadsBundledCitiesAssetCachesResultAndMatchesMajorCities() = runBlocking {
        val store = CityRegionsStore(context = context, io = Dispatchers.IO)

        val first = store.cities()
        val second = store.cities()

        assertTrue("Expected >300 prefecture cities from assets/cities.json", first.size > 300)
        assertSame(first, second)

        val hangzhou = first.firstOrNull { it.contains(lat = 30.2741, lng = 120.1551) }
        val beijing = first.firstOrNull { it.contains(lat = 39.9042, lng = 116.4074) }

        assertNotNull("Expected Hangzhou coordinates to hit a bundled city boundary", hangzhou)
        assertNotNull("Expected Beijing coordinates to hit a bundled city boundary", beijing)
        assertTrue(hangzhou!!.name.contains("杭州"))
        assertTrue(beijing!!.name.contains("北京"))
    }
}
