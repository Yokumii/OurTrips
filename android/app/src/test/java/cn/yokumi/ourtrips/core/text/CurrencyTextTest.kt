package cn.yokumi.ourtrips.core.text

import org.junit.Assert.assertEquals
import org.junit.Test

/** 币种别名归一化与金额格式化。 */
class CurrencyTextTest {

    @Test
    fun `currency normalization maps aliases to cny`() {
        assertEquals("CNY", CurrencyText.normalizeCurrency("RMB"))
        assertEquals("CNY", CurrencyText.normalizeCurrency("¥"))
        assertEquals("CNY", CurrencyText.normalizeCurrency("  "))
        assertEquals("USD", CurrencyText.normalizeCurrency("usd"))
    }

    @Test
    fun `currency formatting keeps integers compact`() {
        assertEquals("¥1,234", CurrencyText.formatCurrency(1234.0))
        assertEquals("¥1,234.5", CurrencyText.formatCurrency(1234.5))
        assertEquals("$99", CurrencyText.formatCurrency(99.0, "USD"))
        assertEquals("£12", CurrencyText.formatCurrency(12.0, "GBP"))
        // 未收录的币种回退为「ISO 代码 + 空格」。
        assertEquals("CHF 12", CurrencyText.formatCurrency(12.0, "CHF"))
    }
}
