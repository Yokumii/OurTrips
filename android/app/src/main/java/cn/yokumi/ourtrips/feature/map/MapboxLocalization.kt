package cn.yokumi.ourtrips.feature.map

import com.mapbox.bindgen.Value
import com.mapbox.common.MapboxCommonSettings
import com.mapbox.common.SettingsServiceFactory
import com.mapbox.common.SettingsServiceStorageType
import com.mapbox.maps.Style
import com.mapbox.maps.StylePropertyValueKind
import java.util.Locale

/**
 * Mapbox 底图语言与世界观配置，对齐 iOS `AppLocale` + `MapboxTravelMapView.configureLocalizationIfNeeded`：
 * - Standard 3D 样式读取 `MapboxCommonSettings`（`language` + `worldview`）；
 * - Classic 2D 样式（`light-v11` / `dark-v11`）在样式加载后重写 symbol 图层的 `text-field` 表达式以优先显示中文。
 */
internal object MapboxLocalization {
    private val SUPPORTED_LANGUAGE_PREFIXES = setOf(
        "en",
        "ja",
        "ko",
        "fr",
        "de",
        "es",
        "it",
        "pt",
        "ru",
        "ar",
        "vi",
    )

    private val CLASSIC_NAME_REGEX = Regex(
        """\["get",\s*"name_(?:en|ar|de|es|fr|it|ja|ko|pt|ru|vi|zh|zh-Hans|zh-Hant)"]""",
        RegexOption.IGNORE_CASE,
    )
    private val CLASSIC_ABBR_REGEX = Regex(
        """\["get",\s*"abbr"]""",
        RegexOption.IGNORE_CASE,
    )

    @Volatile
    private var configuredSignature: String? = null

    /** 从系统 / 应用 Locale 推导 Mapbox BCP-47 语言码。 */
    fun mapboxLanguageCode(locale: Locale = Locale.getDefault()): String {
        val language = locale.language.lowercase(Locale.ROOT)
        if (language == "zh") {
            val script = locale.script.lowercase(Locale.ROOT)
            val country = locale.country.uppercase(Locale.ROOT)
            return if (script == "hant" || country in setOf("TW", "HK", "MO")) {
                "zh-Hant"
            } else {
                "zh-Hans"
            }
        }
        return if (language in SUPPORTED_LANGUAGE_PREFIXES) language else "en"
    }

    /** 简体中文或中国大陆地区使用 `CN` 世界观，其余保持默认。 */
    fun mapboxWorldview(locale: Locale = Locale.getDefault()): String? {
        val lang = mapboxLanguageCode(locale)
        return if (lang == "zh-Hans" || locale.country.equals("CN", ignoreCase = true)) {
            "CN"
        } else {
            null
        }
    }

    /** 通过 MapboxCommon `SettingsService` 全局写入语言与世界观（随语言变化自动重设）。 */
    fun configureIfNeeded(locale: Locale = Locale.getDefault()) {
        val language = mapboxLanguageCode(locale)
        val worldview = mapboxWorldview(locale)
        val signature = "$language|${worldview.orEmpty()}"
        if (configuredSignature == signature) return

        runCatching {
            val storages = listOf(
                SettingsServiceStorageType.PERSISTENT,
                SettingsServiceStorageType.NON_PERSISTENT,
            )
            for (storage in storages) {
                val settings = SettingsServiceFactory.getInstance(storage)
                settings.set(MapboxCommonSettings.LANGUAGE, Value.valueOf(language))
                if (worldview != null) {
                    settings.set(MapboxCommonSettings.WORLDVIEW, Value.valueOf(worldview))
                }
            }
            configuredSignature = signature
        }
    }

    /**
     * 经典 2D 样式（`light-v11` / `dark-v11`）在样式中硬编码了 `name_en`，
     * 加载完成后将所有 symbol 图层的 `text-field` 表达式重写为当前语言字段（如 `name_zh-Hans`）。
     */
    fun localizeClassicStyleLabels(style: Style, locale: Locale = Locale.getDefault()) {
        val language = mapboxLanguageCode(locale)
        if (language == "en") return
        for (layerInfo in style.styleLayers) {
            if (layerInfo.type != "symbol") continue
            val property = style.getStyleLayerProperty(layerInfo.id, "text-field")
            if (property.kind != StylePropertyValueKind.EXPRESSION) continue
            val originalJson = property.value.toJson()
            val updatedJson = rewriteClassicTextFieldJson(originalJson, language)
            if (updatedJson != originalJson) {
                Value.fromJson(updatedJson).value?.let { updatedValue ->
                    style.setStyleLayerProperty(layerInfo.id, "text-field", updatedValue)
                }
            }
        }
    }

    internal fun rewriteClassicTextFieldJson(json: String, languageCode: String): String {
        val replacement = """["get","name_$languageCode"]"""
        val afterName = CLASSIC_NAME_REGEX.replace(json, Regex.escapeReplacement(replacement))
        return CLASSIC_ABBR_REGEX.replace(afterName, Regex.escapeReplacement(replacement))
    }
}
