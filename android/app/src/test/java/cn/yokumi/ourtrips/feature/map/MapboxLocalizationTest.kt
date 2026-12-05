package cn.yokumi.ourtrips.feature.map

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Mapbox 底图语言、世界观与 Classic 样式标签表达式本地化测试。 */
class MapboxLocalizationTest {

    @Test
    fun `maps locales to mapbox language codes and CN worldview`() {
        assertEquals("zh-Hans", MapboxLocalization.mapboxLanguageCode(Locale.SIMPLIFIED_CHINESE))
        assertEquals("CN", MapboxLocalization.mapboxWorldview(Locale.SIMPLIFIED_CHINESE))

        assertEquals("zh-Hant", MapboxLocalization.mapboxLanguageCode(Locale.TRADITIONAL_CHINESE))
        assertNull(MapboxLocalization.mapboxWorldview(Locale.TRADITIONAL_CHINESE))

        val hk = Locale.Builder().setLanguage("zh").setRegion("HK").build()
        assertEquals("zh-Hant", MapboxLocalization.mapboxLanguageCode(hk))
        assertNull(MapboxLocalization.mapboxWorldview(hk))

        val enCn = Locale.Builder().setLanguage("en").setRegion("CN").build()
        assertEquals("en", MapboxLocalization.mapboxLanguageCode(enCn))
        assertEquals("CN", MapboxLocalization.mapboxWorldview(enCn))

        assertEquals("ja", MapboxLocalization.mapboxLanguageCode(Locale.JAPAN))
        assertNull(MapboxLocalization.mapboxWorldview(Locale.JAPAN))

        val unsupported = Locale.Builder().setLanguage("sv").setRegion("SE").build()
        assertEquals("en", MapboxLocalization.mapboxLanguageCode(unsupported))
    }

    @Test
    fun `rewrites classic style symbol text-field expressions to active language`() {
        val original = """["coalesce",["get","name_en"],["get","abbr"],["get","name"]]"""
        val rewritten = MapboxLocalization.rewriteClassicTextFieldJson(original, "zh-Hans")
        assertEquals(
            """["coalesce",["get","name_zh-Hans"],["get","name_zh-Hans"],["get","name"]]""",
            rewritten,
        )
    }
}
