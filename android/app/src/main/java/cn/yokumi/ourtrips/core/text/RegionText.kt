package cn.yokumi.ourtrips.core.text

/** 行政区划与地名相关的文本规范化工具。 */
object RegionText {

    private val CITY_SUFFIXES = listOf("特别行政区", "自治州", "地区", "市", "盟")
    private val PARENTHETICAL_SUFFIX = Regex("[（(][^（）()]*[）)]")
    private val MULTI_SPACE = Regex("\\s+")

    /** 去除行政区划后缀："石家庄市" → "石家庄"（后缀顺序与 iOS 一致）。 */
    fun stripCitySuffix(name: String): String {
        val trimmed = name.trim()
        for (suffix in CITY_SUFFIXES) {
            if (trimmed.endsWith(suffix)) return trimmed.removeSuffix(suffix)
        }
        return trimmed
    }

    /** 去除括号分店/补充说明后缀以适配地图紧凑胶囊标签（对齐 Web `getShortPlaceName` 与 iOS `GeoMath.shortPlaceName`）。 */
    fun shortPlaceName(name: String): String {
        val stripped = name
            .replace(PARENTHETICAL_SUFFIX, " ")
            .replace(MULTI_SPACE, " ")
            .trim()
        return stripped.ifEmpty { name }
    }
}
