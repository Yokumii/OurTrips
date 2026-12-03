package cn.yokumi.ourtrips.core.state

import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 快照查找表：实体按 id 建索引，可用年份去重并降序排列。 */
class SnapshotIndexesTest {

    @Test
    fun `builds lookups and descending unique years from moments and trips`() {
        val snapshot = Fixtures.snapshot("a").copy(
            places = listOf(place("p1"), place("p2")),
            moments = listOf(moment("m1", "2025-05-01"), moment("m2", "2026-01-01")),
            trips = listOf(trip("t1", "2024-10-01", "2024-10-05"), trip("t2", "2026-05-01", "2026-05-03")),
        )

        val indexes = SnapshotIndexes(snapshot)

        assertEquals(setOf("p1", "p2"), indexes.placesById.keys)
        assertEquals(setOf("m1", "m2"), indexes.momentsById.keys)
        assertEquals(setOf("t1", "t2"), indexes.tripsById.keys)
        assertEquals(listOf(2026, 2025, 2024), indexes.availableYears)
    }

    @Test
    fun `empty snapshot yields empty lookups`() {
        val indexes = SnapshotIndexes(Fixtures.snapshot("empty"))

        assertTrue(indexes.placesById.isEmpty())
        assertTrue(indexes.momentsById.isEmpty())
        assertTrue(indexes.tripsById.isEmpty())
        assertTrue(indexes.membersById.isEmpty())
        assertTrue(indexes.availableYears.isEmpty())
    }

    private fun place(id: String) = PlaceDTO(
        id = id,
        spaceId = "s",
        name = id,
        latitude = 30.0,
        longitude = 120.0,
        kind = "spot",
        province = "",
        city = "",
        district = "",
        note = "",
        station = null,
        createdBy = "u",
        updatedAt = "2026-01-01",
    )

    private fun moment(id: String, dateKey: String) = MomentDTO(
        id = id,
        spaceId = "s",
        authorId = "u",
        authorName = "U",
        authorAvatarColor = "#000000",
        kind = MomentKind.MOMENT,
        occurredAt = "${dateKey}T10:00:00+08:00",
        dateKey = dateKey,
        text = "",
        media = emptyList(),
        createdAt = "2026-01-01",
        updatedAt = "2026-01-01",
    )

    private fun trip(id: String, startDate: String, endDate: String) = TripDTO(
        id = id,
        spaceId = "s",
        slug = id,
        title = id,
        startDate = startDate,
        endDate = endDate,
        description = "",
        color = "#3b82f6",
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "u",
        dayCount = 1,
        placeIds = emptyList(),
        momentIds = emptyList(),
        photoCount = 0,
        drivingKm = 0.0,
        totalKm = 0.0,
        segments = emptyList(),
    )
}
