package cn.yokumi.ourtrips.core.text

import org.junit.Assert.assertEquals
import org.junit.Test

/** 行政区划名裁剪工具测试。 */
class RegionTextTest {

    @Test
    fun `stripCitySuffix removes administrative suffixes in expected order`() {
        assertEquals("石家庄", RegionText.stripCitySuffix("石家庄市"))
        assertEquals("香港", RegionText.stripCitySuffix("香港特别行政区"))
        assertEquals("大理白族", RegionText.stripCitySuffix("大理白族自治州"))
        assertEquals("阿勒泰", RegionText.stripCitySuffix("阿勒泰地区"))
        assertEquals("锡林郭勒", RegionText.stripCitySuffix("锡林郭勒盟"))
        assertEquals("杭州", RegionText.stripCitySuffix("  杭州市  "))
        assertEquals("Tokyo", RegionText.stripCitySuffix("Tokyo"))
    }
}
