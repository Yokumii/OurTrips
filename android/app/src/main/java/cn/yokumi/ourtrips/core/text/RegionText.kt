package cn.yokumi.ourtrips.core.text

/** 行政区划与地名相关的文本规范化工具。 */
object RegionText {

    private val CITY_SUFFIXES = listOf("特别行政区", "自治州", "地区", "市", "盟")

    /** 去除行政区划后缀："石家庄市" → "石家庄"（后缀顺序与 iOS 一致）。 */
    fun stripCitySuffix(name: String): String {
        val trimmed = name.trim()
        for (suffix in CITY_SUFFIXES) {
            if (trimmed.endsWith(suffix)) return trimmed.removeSuffix(suffix)
        }
        return trimmed
    }
}
