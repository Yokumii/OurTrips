package cn.yokumi.ourtrips.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * 按后端的原始字符串值编解码枚举，遇到未知值时回退到 [fallback]。
 * 与 iOS 端各枚举 init(from:) 的行为一致：后端新增取值时旧客户端不会解码失败。
 */
abstract class LenientEnumSerializer<E : Enum<E>>(
    private val rawValues: Map<String, E>,
    private val fallback: E,
    private val serialName: String,
) : KSerializer<E> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(serialName, PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): E = rawValues[decoder.decodeString()] ?: fallback

    override fun serialize(encoder: Encoder, value: E) {
        val rawValue = rawValues.entries.firstOrNull { it.value == value }?.key
            ?: throw IllegalArgumentException("Unknown $serialName value: $value")
        encoder.encodeString(rawValue)
    }
}

@Serializable(with = SpaceTypeSerializer::class)
enum class SpaceType {
    PERSONAL,
    ORGANIZATION,
    UNKNOWN,
}

object SpaceTypeSerializer : LenientEnumSerializer<SpaceType>(
    rawValues = mapOf(
        "personal" to SpaceType.PERSONAL,
        "organization" to SpaceType.ORGANIZATION,
        "unknown" to SpaceType.UNKNOWN,
    ),
    fallback = SpaceType.UNKNOWN,
    serialName = "SpaceType",
)

@Serializable(with = SpaceRoleSerializer::class)
enum class SpaceRole {
    OWNER,
    ADMIN,
    MEMBER,
    UNKNOWN,
}

object SpaceRoleSerializer : LenientEnumSerializer<SpaceRole>(
    rawValues = mapOf(
        "owner" to SpaceRole.OWNER,
        "admin" to SpaceRole.ADMIN,
        "member" to SpaceRole.MEMBER,
        "unknown" to SpaceRole.UNKNOWN,
    ),
    fallback = SpaceRole.UNKNOWN,
    serialName = "SpaceRole",
)

@Serializable(with = MomentKindSerializer::class)
enum class MomentKind {
    MOMENT,
    CHECKIN,
}

object MomentKindSerializer : LenientEnumSerializer<MomentKind>(
    rawValues = mapOf(
        "moment" to MomentKind.MOMENT,
        "checkin" to MomentKind.CHECKIN,
    ),
    fallback = MomentKind.MOMENT,
    serialName = "MomentKind",
)

@Serializable(with = CostKindSerializer::class)
enum class CostKind {
    FOOD,
    GENERAL,
}

object CostKindSerializer : LenientEnumSerializer<CostKind>(
    rawValues = mapOf(
        "food" to CostKind.FOOD,
        "general" to CostKind.GENERAL,
    ),
    fallback = CostKind.GENERAL,
    serialName = "CostKind",
)

@Serializable(with = CostVerdictSerializer::class)
enum class CostVerdict {
    GOOD,
    OK,
    BAD,
}

object CostVerdictSerializer : LenientEnumSerializer<CostVerdict>(
    rawValues = mapOf(
        "good" to CostVerdict.GOOD,
        "ok" to CostVerdict.OK,
        "bad" to CostVerdict.BAD,
    ),
    fallback = CostVerdict.OK,
    serialName = "CostVerdict",
)

@Serializable(with = BillKindSerializer::class)
enum class BillKind {
    EXPENSE,
    REFUND,
}

object BillKindSerializer : LenientEnumSerializer<BillKind>(
    rawValues = mapOf(
        "expense" to BillKind.EXPENSE,
        "refund" to BillKind.REFUND,
    ),
    fallback = BillKind.EXPENSE,
    serialName = "BillKind",
)

@Serializable(with = RouteModeSerializer::class)
enum class RouteMode {
    CAR,
    TRAIN,
    PLANE,
    FERRY,
}

object RouteModeSerializer : LenientEnumSerializer<RouteMode>(
    rawValues = mapOf(
        "car" to RouteMode.CAR,
        "train" to RouteMode.TRAIN,
        "plane" to RouteMode.PLANE,
        "ferry" to RouteMode.FERRY,
    ),
    fallback = RouteMode.CAR,
    serialName = "RouteMode",
)
