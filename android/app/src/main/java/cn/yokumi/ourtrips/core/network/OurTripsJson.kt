package cn.yokumi.ourtrips.core.network

import kotlinx.serialization.json.Json

/** 网络层与磁盘缓存共用的 JSON 配置。 */
object OurTripsJson {
    val default: Json = Json {
        // 后端新增字段不应导致旧客户端解析失败。
        ignoreUnknownKeys = true
        // 非空字段收到 null 时回退到默认值。
        coerceInputValues = true
        // 序列化时省略值为 null 的字段。
        explicitNulls = false
        // 请求体里取默认值的字段也要明确发给后端。
        encodeDefaults = true
    }
}
