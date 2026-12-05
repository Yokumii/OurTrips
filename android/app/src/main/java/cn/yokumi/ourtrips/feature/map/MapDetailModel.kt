package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.spending.SpendingMath
import cn.yokumi.ourtrips.core.spending.SpendingTotal

/** 地图选中地点后的聚合详情数据。 */
internal data class PlaceDetailData(val place: PlaceDTO, val moments: List<MomentDTO>)

/** 地图选中旅程路线后的聚合摘要数据。 */
internal data class MapTripDetailData(
    val trip: TripDTO,
    val stops: List<PlaceDTO>,
    val moments: List<MomentDTO>,
    val collage: List<MediaDTO>,
    val spending: List<SpendingTotal>,
)

/** 地图详情抽屉的纯计算模型（无 Compose 依赖，便于本地 JVM 单测）。 */
internal object MapDetailModel {
    private const val MAX_COLLAGE_PHOTOS = 6

    /** 筛选属于该地点的全部时刻并按发生时间倒序排列（对齐 iOS `PlaceDetailView.placeMoments`）。 */
    fun buildPlaceDetail(place: PlaceDTO, allMoments: List<MomentDTO>): PlaceDetailData {
        val moments = allMoments
            .filter { it.placeId == place.id }
            .sortedByDescending { it.occurredAt }
        return PlaceDetailData(place = place, moments = moments)
    }

    /** 汇总旅程站点、时刻、拼图照片与多币种花销。 */
    fun buildTripDetail(
        trip: TripDTO,
        placesById: Map<String, PlaceDTO>,
        momentsById: Map<String, MomentDTO>,
        allBills: List<BillDTO>,
    ): MapTripDetailData {
        val stops = trip.placeIds.mapNotNull { placesById[it] }
        val moments = trip.momentIds
            .mapNotNull { momentsById[it] }
            .sortedBy { it.occurredAt }
        val tripBills = allBills.filter { it.tripId == trip.id }
        val collage = buildList {
            for (moment in moments) {
                for (media in moment.media) {
                    add(media)
                    if (size >= MAX_COLLAGE_PHOTOS) return@buildList
                }
            }
        }
        val spending = SpendingMath.aggregateSpending(moments = moments, bills = tripBills)
        return MapTripDetailData(
            trip = trip,
            stops = stops,
            moments = moments,
            collage = collage,
            spending = spending,
        )
    }
}
