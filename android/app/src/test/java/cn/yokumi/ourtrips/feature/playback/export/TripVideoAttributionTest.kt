package cn.yokumi.ourtrips.feature.playback.export

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 导出视频地图归属水印判定单元测试。 */
class TripVideoAttributionTest {

    @Test
    fun `shouldShowMapboxAttribution returns true only for Mapbox basemap tiers`() {
        assertTrue(TripVideoFrameCompositor.shouldShowMapboxAttribution(BasemapTier.MAPBOX_3D_SNAPSHOT))
        assertTrue(TripVideoFrameCompositor.shouldShowMapboxAttribution(BasemapTier.MAPBOX_RASTER_TILES))
        assertFalse(TripVideoFrameCompositor.shouldShowMapboxAttribution(BasemapTier.VECTOR_FOOTPRINT))
    }
}
