package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapDetailModelTest {

    @Test
    fun buildPlaceDetailFiltersAndSortsDescendingByOccurredAt() {
        val target = samplePlace("p1", "西湖")
        val moments = listOf(
            sampleMoment(id = "m1", placeId = "p1", occurredAt = "2026-04-01T08:00:00Z"),
            sampleMoment(id = "m2", placeId = "p2", occurredAt = "2026-04-02T09:00:00Z"),
            sampleMoment(id = "m3", placeId = "p1", occurredAt = "2026-04-03T18:30:00Z"),
        )

        val detail = MapDetailModel.buildPlaceDetail(target, moments)

        assertEquals("p1", detail.place.id)
        assertEquals(listOf("m3", "m1"), detail.moments.map { it.id })
    }

    @Test
    fun buildTripDetailResolvesStopsLimitsCollageAndAggregatesSpending() {
        val p1 = samplePlace("p1", "杭州")
        val p2 = samplePlace("p2", "苏州")
        val m1 = sampleMoment(
            id = "m1",
            placeId = "p1",
            tripId = "t1",
            occurredAt = "2026-05-01T10:00:00Z",
            cost = CostInfo(kind = CostKind.FOOD, amount = 120.0, currency = "CNY"),
            media = (1..4).map { sampleMedia("img-$it") },
        )
        val m2 = sampleMoment(
            id = "m2",
            placeId = "p2",
            tripId = "t1",
            occurredAt = "2026-05-02T14:00:00Z",
            media = (5..8).map { sampleMedia("img-$it") },
        )
        val bills = listOf(
            sampleBill(id = "b1", tripId = "t1", amount = 300.0, currency = "CNY", kind = BillKind.EXPENSE),
            sampleBill(id = "b2", tripId = "t1", amount = 50.0, currency = "CNY", kind = BillKind.REFUND),
            sampleBill(id = "b3", tripId = "other", amount = 999.0, currency = "CNY", kind = BillKind.EXPENSE),
        )
        val trip = TripDTO(
            id = "t1",
            spaceId = "s1",
            slug = "jiangnan",
            title = "江南行",
            startDate = "2026-05-01",
            endDate = "2026-05-03",
            description = "春日游记",
            color = null,
            placeIds = listOf("p1", "missing", "p2"),
            momentIds = listOf("m2", "m1"),
            straightLegs = emptyList(),
            waypoints = emptyList(),
            createdBy = "u1",
            segments = emptyList(),
            totalKm = 180.0,
            drivingKm = 120.0,
            dayCount = 3,
            photoCount = 8,
        )

        val detail = MapDetailModel.buildTripDetail(
            trip = trip,
            placesById = mapOf(p1.id to p1, p2.id to p2),
            momentsById = mapOf(m1.id to m1, m2.id to m2),
            allBills = bills,
        )

        assertEquals(listOf("p1", "p2"), detail.stops.map { it.id })
        assertEquals(listOf("m1", "m2"), detail.moments.map { it.id })
        assertEquals(6, detail.collage.size)
        assertEquals(listOf("img-1", "img-2", "img-3", "img-4", "img-5", "img-6"), detail.collage.map { it.id })
        assertEquals(1, detail.spending.size)
        assertEquals("CNY", detail.spending.first().currency)
        assertEquals(370.0, detail.spending.first().total, 0.001)
    }

    @Test
    fun formatCoordinateMatchesHemisphereSuffixes() {
        assertEquals("30.2741°N, 120.1551°E", GeoMath.formatCoordinate(30.2741, 120.1551))
        assertEquals("33.8688°S, 151.2093°E", GeoMath.formatCoordinate(-33.8688, 151.2093))
        assertEquals("37.7749°N, 122.4194°W", GeoMath.formatCoordinate(37.7749, -122.4194))
        assertTrue(GeoMath.formatCoordinate(0.0, 0.0) == "0.0000°N, 0.0000°E")
    }

    private fun samplePlace(id: String, name: String) = PlaceDTO(
        id = id,
        spaceId = "s1",
        name = name,
        latitude = 30.25,
        longitude = 120.15,
        kind = "spot",
        province = "浙江省",
        city = "杭州市",
        district = "",
        note = "",
        createdBy = "u1",
        updatedAt = "2026-05-01T00:00:00Z",
    )

    private fun sampleMedia(id: String) = MediaDTO(
        id = id,
        url = "/api/spaces/demo/media/$id",
        thumbUrl = "/api/spaces/demo/media/$id?variant=thumb",
        mimeType = "image/jpeg",
        sortOrder = 0,
    )

    private fun sampleMoment(
        id: String,
        placeId: String? = null,
        tripId: String? = null,
        occurredAt: String,
        cost: CostInfo? = null,
        media: List<MediaDTO> = emptyList(),
    ) = MomentDTO(
        id = id,
        spaceId = "s1",
        tripId = tripId,
        placeId = placeId,
        authorId = "u1",
        authorName = "阿明",
        authorAvatarColor = "#2563EB",
        kind = MomentKind.MOMENT,
        occurredAt = occurredAt,
        dateKey = occurredAt.take(10),
        text = "记录 $id",
        cost = cost,
        media = media,
        createdAt = occurredAt,
        updatedAt = occurredAt,
    )

    private fun sampleBill(id: String, tripId: String?, amount: Double, currency: String, kind: BillKind) = BillDTO(
        id = id,
        spaceId = "s1",
        tripId = tripId,
        authorId = "u1",
        authorName = "阿明",
        authorAvatarColor = "#2563EB",
        occurredAt = "2026-05-01T12:00:00Z",
        dateKey = "2026-05-01",
        kind = kind,
        amount = amount,
        currency = currency,
        category = "餐饮",
        note = "",
    )
}
