package cn.yokumi.ourtrips.core.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 地图设置模型测试：覆盖光照解析、深浅画布判定、随缩放俯仰角插值与存储值容错。 */
class MapSettingsTest {

    @Test
    fun `light option resolves system theme and hourly schedule`() {
        assertEquals(ResolvedMapLight.DAY, MapLightOption.AUTO.resolve(systemDark = false, hourOfDay = 23))
        assertEquals(ResolvedMapLight.NIGHT, MapLightOption.AUTO.resolve(systemDark = true, hourOfDay = 12))

        assertEquals(ResolvedMapLight.NIGHT, MapLightOption.TIME.resolve(systemDark = false, hourOfDay = 4))
        assertEquals(ResolvedMapLight.DAWN, MapLightOption.TIME.resolve(systemDark = false, hourOfDay = 5))
        assertEquals(ResolvedMapLight.DAWN, MapLightOption.TIME.resolve(systemDark = false, hourOfDay = 6))
        assertEquals(ResolvedMapLight.DAY, MapLightOption.TIME.resolve(systemDark = true, hourOfDay = 7))
        assertEquals(ResolvedMapLight.DAY, MapLightOption.TIME.resolve(systemDark = true, hourOfDay = 17))
        assertEquals(ResolvedMapLight.DUSK, MapLightOption.TIME.resolve(systemDark = false, hourOfDay = 18))
        assertEquals(ResolvedMapLight.DUSK, MapLightOption.TIME.resolve(systemDark = false, hourOfDay = 19))
        assertEquals(ResolvedMapLight.NIGHT, MapLightOption.TIME.resolve(systemDark = false, hourOfDay = 20))
    }

    @Test
    fun `isMapDark respects classic fallback and explicit lighting presets`() {
        val classic = MapSettings(style = MapStyleOption.CLASSIC, light = MapLightOption.NIGHT)
        assertFalse(classic.isMapDark(systemDark = false))
        assertTrue(classic.isMapDark(systemDark = true))

        val dusk = MapSettings(style = MapStyleOption.STANDARD, light = MapLightOption.DUSK)
        assertTrue(dusk.isMapDark(systemDark = false))

        val day = MapSettings(style = MapStyleOption.FADED, light = MapLightOption.DAY)
        assertFalse(day.isMapDark(systemDark = true))
    }

    @Test
    fun `targetPitch interpolates exact web and ios stops`() {
        val standard = MapSettings(style = MapStyleOption.STANDARD, autoTilt = true)
        assertEquals(0.0, standard.targetPitch(1.5), 1e-9)
        assertEquals(0.0, standard.targetPitch(3.0), 1e-9)
        assertEquals(10.0, standard.targetPitch(4.5), 1e-9)
        assertEquals(20.0, standard.targetPitch(6.0), 1e-9)
        assertEquals(30.0, standard.targetPitch(7.5), 1e-9)
        assertEquals(40.0, standard.targetPitch(9.0), 1e-9)
        assertEquals(45.0, standard.targetPitch(11.0), 1e-9)
        assertEquals(50.0, standard.targetPitch(13.0), 1e-9)
        assertEquals(50.0, standard.targetPitch(17.0), 1e-9)

        assertEquals(0.0, standard.copy(autoTilt = false).targetPitch(12.0), 1e-9)
        assertEquals(0.0, standard.copy(style = MapStyleOption.CLASSIC).targetPitch(12.0), 1e-9)
    }

    @Test
    fun `storage value decoders fall back gracefully on unknown values`() {
        assertEquals(MapStyleOption.MONOCHROME, MapStyleOption.fromStorageValue("monochrome"))
        assertEquals(MapStyleOption.STANDARD, MapStyleOption.fromStorageValue("unknown"))
        assertEquals(MapLightOption.DUSK, MapLightOption.fromStorageValue("dusk"))
        assertEquals(MapLightOption.AUTO, MapLightOption.fromStorageValue(null))
        assertEquals(MapProjectionOption.MERCATOR, MapProjectionOption.fromStorageValue("mercator"))
        assertEquals(MapProjectionOption.GLOBE, MapProjectionOption.fromStorageValue("bogus"))
    }
}
