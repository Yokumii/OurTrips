package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.media.ShareImageHelper
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class MapScreenshotMetadataTest {

    private val zhLabels = MapScreenshotLabels(
        titleForSpace = { "$it · 旅行足迹" },
        placesCount = { "$it 个地点" },
        momentsCount = { "$it 条记录" },
        tripsCount = { "$it 段旅程" },
        drivingKm = { "$it 公里自驾" },
        fogStats = { p, c -> "已点亮 $p 省 · $c 城" },
        vectorAttribution = "旅行足迹地图",
    )

    @Test
    fun fromSnapshotFiltersPlacesMomentsTripsAndDrivingKmBySelectedYear() {
        val snapshot = sampleSnapshot()
        val fog = FogOfWarResult(
            weights = mapOf("c1" to 2, "c2" to 1),
            provincesCount = 2,
            citiesCount = 2,
            topCities = emptyList(),
        )

        val allYearsMeta = MapScreenshotMetadata.fromSnapshot(
            snapshot = snapshot,
            selectedYear = null,
            availableYears = listOf(2024, 2025, 2026),
            showFog = true,
            fogResult = fog,
            isMapbox = true,
            isDark = false,
        )
        assertEquals(3, allYearsMeta.placesCount)
        assertEquals(2, allYearsMeta.momentsCount)
        assertEquals(2, allYearsMeta.tripsCount)
        assertEquals(1520, allYearsMeta.drivingKm)
        assertEquals(
            "2024–2026 · 3 个地点 · 2 条记录 · 2 段旅程 · 1,520 公里自驾 · 已点亮 2 省 · 2 城",
            allYearsMeta.formatStats(zhLabels, Locale.CHINA),
        )

        val year2025Meta = MapScreenshotMetadata.fromSnapshot(
            snapshot = snapshot,
            selectedYear = 2025,
            availableYears = listOf(2024, 2025, 2026),
            showFog = false,
            fogResult = fog,
            isMapbox = false,
            isDark = true,
        )
        assertEquals(2, year2025Meta.placesCount)
        assertEquals(1, year2025Meta.momentsCount)
        assertEquals(1, year2025Meta.tripsCount)
        assertEquals(320, year2025Meta.drivingKm)
        assertEquals(
            "2025 · 2 个地点 · 1 条记录 · 1 段旅程 · 320 公里自驾",
            year2025Meta.formatStats(zhLabels, Locale.CHINA),
        )
    }

    @Test
    fun legendYearsSortsAscendingAndKeepsLatestEight() {
        val meta = MapScreenshotMetadata(
            spaceName = "Demo",
            selectedYear = null,
            availableYears = listOf(2026, 2018, 2025, 2019, 2024, 2020, 2023, 2021, 2022, 2017),
            placesCount = 0,
            momentsCount = 0,
            tripsCount = 0,
            drivingKm = 0,
            showFog = false,
            fogProvincesCount = 0,
            fogCitiesCount = 0,
            isMapbox = false,
            isDark = false,
        )
        assertEquals(listOf(2019, 2020, 2021, 2022, 2023, 2024, 2025, 2026), meta.legendYears())
    }

    @Test
    fun sanitizeFileNameRemovesUnsafeCharactersAndProvidesFallback() {
        assertEquals("map_org-demo_2025", ShareImageHelper.sanitizeFileName("map/org-demo:2025"))
        assertEquals("export", ShareImageHelper.sanitizeFileName("   ///   "))
    }

    private fun sampleSnapshot(): SpaceSnapshotDTO {
        val space = SpaceDTO(
            id = "spc_1",
            slug = "demo",
            name = "我们的旅程",
            type = SpaceType.PERSONAL,
            description = "",
            role = SpaceRole.OWNER,
            memberCount = 1,
            hasMapboxToken = false,
            createdAt = "2024-01-01T00:00:00Z",
        )
        val places = listOf(
            place("p1", "杭州"),
            place("p2", "苏州"),
            place("p3", "成都"),
        )
        val moments = listOf(
            MomentDTO(
                id = "m1",
                spaceId = "spc_1",
                tripId = "t1",
                placeId = "p1",
                authorId = "u1",
                authorName = "阿明",
                authorAvatarColor = "#3b82f6",
                kind = MomentKind.MOMENT,
                occurredAt = "2025-05-01T10:00:00+08:00",
                dateKey = "2025-05-01",
                text = "西湖",
                media = emptyList(),
                createdAt = "2025-05-01T10:00:00Z",
                updatedAt = "2025-05-01T10:00:00Z",
            ),
            MomentDTO(
                id = "m2",
                spaceId = "spc_1",
                tripId = "t2",
                placeId = "p3",
                authorId = "u1",
                authorName = "阿明",
                authorAvatarColor = "#3b82f6",
                kind = MomentKind.MOMENT,
                occurredAt = "2024-10-02T10:00:00+08:00",
                dateKey = "2024-10-02",
                text = "锦里",
                media = emptyList(),
                createdAt = "2024-10-02T10:00:00Z",
                updatedAt = "2024-10-02T10:00:00Z",
            ),
        )
        val trips = listOf(
            TripDTO(
                id = "t1",
                spaceId = "spc_1",
                slug = "jiangnan",
                title = "江南两日",
                startDate = "2025-05-01",
                endDate = "2025-05-02",
                description = "",
                straightLegs = emptyList(),
                waypoints = emptyList(),
                createdBy = "u1",
                dayCount = 2,
                placeIds = listOf("p1", "p2"),
                momentIds = listOf("m1"),
                photoCount = 0,
                drivingKm = 320.2,
                totalKm = 320.2,
                segments = emptyList(),
            ),
            TripDTO(
                id = "t2",
                spaceId = "spc_1",
                slug = "sichuan",
                title = "川西环线",
                startDate = "2024-10-01",
                endDate = "2024-10-05",
                description = "",
                straightLegs = emptyList(),
                waypoints = emptyList(),
                createdBy = "u1",
                dayCount = 5,
                placeIds = listOf("p3"),
                momentIds = listOf("m2"),
                photoCount = 0,
                drivingKm = 1199.8,
                totalKm = 1200.0,
                segments = emptyList(),
            ),
        )
        return SpaceSnapshotDTO(
            space = space,
            members = emptyList(),
            places = places,
            trips = trips,
            moments = moments,
            bills = emptyList(),
            effectiveMapboxToken = "",
        )
    }

    private fun place(id: String, name: String) = PlaceDTO(
        id = id,
        spaceId = "spc_1",
        name = name,
        latitude = 30.0,
        longitude = 120.0,
        kind = "city",
        province = "浙江",
        city = name,
        district = "",
        note = "",
        createdBy = "u1",
        updatedAt = "2025-01-01T00:00:00Z",
    )
}
