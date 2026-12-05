package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.designsystem.YearPaletteHex
import cn.yokumi.ourtrips.core.designsystem.colorForYear
import cn.yokumi.ourtrips.core.designsystem.hexForYear
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.ui.tripColorHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 投影与年份着色。 */
class MapProjectionTest {

    private val bounds = MapBounds(west = 73.5, east = 135.0, south = 18.0, north = 53.5)

    private fun place(id: String, lat: Double, lng: Double) = PlaceDTO(
        id = id,
        spaceId = "spc",
        name = id,
        latitude = lat,
        longitude = lng,
        kind = "city",
        province = "",
        city = "",
        district = "",
        note = "",
        createdBy = "usr",
        updatedAt = "2026-01-01T00:00:00.000Z",
    )

    @Test
    fun `base bounds widen to include places with padding`() {
        // 默认中国范围内（含 pad）不扩展，与 iOS 一致。
        val inRange = MapProjection.baseBounds(listOf(place("a", 40.0, 110.0)))
        assertEquals(53.5, inRange.north, 1e-9)
        assertEquals(135.0, inRange.east, 1e-9)
        // 范围外的地点（境外）会扩展包围盒。
        val expanded = MapProjection.baseBounds(listOf(place("b", 60.0, 145.0)))
        assertTrue(expanded.north > 53.5)
        assertTrue(expanded.east > 135.0)
    }

    @Test
    fun `projection places eastern points to the right and southern points lower`() {
        val beijing = MapProjection.baseProject(bounds, 400f, 600f, 116.4, 39.9)
        val shanghai = MapProjection.baseProject(bounds, 400f, 600f, 121.5, 31.2)
        assertTrue(shanghai.x > beijing.x)
        assertTrue(shanghai.y > beijing.y)
    }

    @Test
    fun `unproject inverts project within tolerance`() {
        val width = 400f
        val height = 600f
        val transform = MapTransform(scale = 3f, offsetX = -60f, offsetY = 80f)
        val coordinate = LatLng(latitude = 34.26, longitude = 108.94)
        val screen = MapProjection.project(bounds, width, height, transform, coordinate.longitude, coordinate.latitude)
        val restored = MapProjection.unproject(bounds, width, height, transform, screen.x, screen.y)
        // Float 投影往返的精度约为 1e-4 度（数十米级），足够交互使用。
        assertEquals(coordinate.latitude, restored.latitude, 1e-4)
        assertEquals(coordinate.longitude, restored.longitude, 1e-4)
    }

    @Test
    fun `scale clamping follows ios limits`() {
        assertEquals(0.75f, MapProjection.clampScale(0.1f))
        assertEquals(16f, MapProjection.clampScale(50f))
        assertEquals(3f, MapProjection.clampScale(3f))
    }

    @Test
    fun `fit bounds centers on the point midpoint`() {
        val points = listOf(LatLng(39.9, 116.4), LatLng(31.2, 121.5))
        val transform = MapProjection.fitBounds(bounds, 400f, 800f, points, currentScale = 1f)
        // 内容避开顶部与底部悬浮控件区域，且底部让位更大，因此整体向上平移。
        assertTrue(transform.offsetY < 0)
        assertTrue(transform.scale > 1f)
    }

    @Test
    fun `camera transforms stay density invariant when viewport padding scales with density`() {
        val density = 3f
        val basePadding = MapViewportPadding()
        val scaledPadding = MapViewportPadding(
            canvasPx = basePadding.canvasPx * density,
            topControlsPx = basePadding.topControlsPx * density,
            bottomControlsPx = basePadding.bottomControlsPx * density,
            sidePx = basePadding.sidePx * density,
            centerVerticalShiftPx = basePadding.centerVerticalShiftPx * density,
            minFitSpanPx = basePadding.minFitSpanPx * density,
            minFitWidthPx = basePadding.minFitWidthPx * density,
            minFitHeightPx = basePadding.minFitHeightPx * density,
        )
        val points = listOf(LatLng(39.9, 116.4), LatLng(31.2, 121.5))

        val fit1x = MapProjection.fitBounds(
            bounds,
            400f,
            800f,
            points,
            currentScale = 1f,
            viewportPadding = basePadding,
        )
        val fit3x = MapProjection.fitBounds(
            bounds,
            400f * density,
            800f * density,
            points,
            currentScale = 1f,
            viewportPadding = scaledPadding,
        )

        assertEquals(fit1x.scale, fit3x.scale, 1e-4f)
        assertEquals(fit1x.offsetX * density, fit3x.offsetX, 1e-3f)
        assertEquals(fit1x.offsetY * density, fit3x.offsetY, 1e-3f)

        val center1x = MapProjection.centerOn(
            bounds,
            400f,
            800f,
            points.first(),
            targetScale = 3.2f,
            viewportPadding = basePadding,
        )
        val center3x = MapProjection.centerOn(
            bounds,
            400f * density,
            800f * density,
            points.first(),
            targetScale = 3.2f,
            viewportPadding = scaledPadding,
        )

        assertEquals(center1x.scale, center3x.scale, 1e-4f)
        assertEquals(center1x.offsetX * density, center3x.offsetX, 1e-3f)
        assertEquals(center1x.offsetY * density, center3x.offsetY, 1e-3f)
    }

    // ---- 年份着色 ----

    private fun trip(id: String, startYear: Int, placeIds: List<String>, color: String? = null) = TripDTO(
        id = id,
        spaceId = "spc",
        slug = id,
        title = id,
        startDate = "$startYear-01-01",
        endDate = "$startYear-12-31",
        description = "",
        color = color,
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "usr",
        dayCount = 1,
        placeIds = placeIds,
        momentIds = emptyList(),
        photoCount = 0,
        drivingKm = 0.0,
        totalKm = 0.0,
        segments = emptyList(),
    )

    private fun moment(id: String, placeId: String?, dateKey: String) = MomentDTO(
        id = id,
        spaceId = "spc",
        tripId = null,
        placeId = placeId,
        authorId = "usr",
        authorName = "n",
        authorAvatarColor = "#3b82f6",
        kind = MomentKind.MOMENT,
        occurredAt = "$dateKey T10:00:00.000Z".replace(" ", ""),
        dateKey = dateKey,
        text = "",
        cost = null,
        media = emptyList(),
        createdAt = "2026-01-01T00:00:00.000Z",
        updatedAt = "2026-01-01T00:00:00.000Z",
    )

    @Test
    fun `year colors cycle through the palette in sorted order`() {
        val years = listOf(2026, 2024, 2025)
        assertEquals(YearPaletteHex[0], hexForYear(2024, years))
        assertEquals(YearPaletteHex[1], hexForYear(2025, years))
        assertEquals(YearPaletteHex[2], hexForYear(2026, years))
        assertEquals(colorForYear(2024, years), colorForYear(2024, years))
    }

    @Test
    fun `trip color prefers explicit color over the year palette`() {
        val trip = trip("t", 2024, emptyList(), color = "#ff8800")
        assertEquals("#ff8800", tripColorHex(trip, listOf(2024)))
        assertEquals("#3b82f6", tripColorHex(trip("t2", 2024, emptyList()), listOf(2024)))
    }

    @Test
    fun `place year color prefers selected year then latest moment then trip year`() {
        val years = listOf(2024, 2025)
        val moments = listOf(moment("m1", "p1", "2024-05-01"), moment("m2", "p1", "2025-07-01"))
        val trips = listOf(trip("t1", 2024, listOf("p2")))

        // 选中年份命中时刻 → 选中年的颜色。
        assertEquals(colorForYear(2025, years), placeYearColor("p1", moments, trips, years, 2025))
        // 无选中 → 最近时刻的年份。
        assertEquals(colorForYear(2025, years), placeYearColor("p1", moments, trips, years))
        // 只有旅程覆盖 → 旅程出发年份。
        assertEquals(colorForYear(2024, years), placeYearColor("p2", moments, trips, years))
        // 全无 → 最新可用年份。
        assertEquals(colorForYear(2025, years), placeYearColor("p3", moments, trips, years))
    }
}
