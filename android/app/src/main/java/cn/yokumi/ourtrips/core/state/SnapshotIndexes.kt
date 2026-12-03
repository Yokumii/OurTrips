package cn.yokumi.ourtrips.core.state

import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO

/** 由一份快照预先算好的查找表，快照不变时可以重复使用。 */
class SnapshotIndexes(snapshot: SpaceSnapshotDTO) {
    val placesById: Map<String, PlaceDTO> = snapshot.places.associateBy { it.id }
    val momentsById: Map<String, MomentDTO> = snapshot.moments.associateBy { it.id }
    val tripsById: Map<String, TripDTO> = snapshot.trips.associateBy { it.id }
    val membersById: Map<String, SpaceMemberDTO> = snapshot.members.associateBy { it.userId }

    /** 有记录或旅程的年份，按从新到旧排列。 */
    val availableYears: List<Int> = buildSet {
        snapshot.moments.forEach { moment -> moment.dateKey.take(4).toIntOrNull()?.let(::add) }
        snapshot.trips.forEach { trip -> trip.startDate.take(4).toIntOrNull()?.let(::add) }
    }.sortedDescending()
}
