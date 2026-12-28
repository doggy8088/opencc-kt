package io.github.doggy8088.opencc

import io.github.doggy8088.opencc.BuiltInDict.*

/** 可用的地區：[from] 是來源地區轉成 OpenCC 標準繁體的字典，[to] 是標準繁體轉成目標地區的字典。 */
public data class LocalePreset(
    public val from: Map<String, DictGroup>,
    public val to: Map<String, DictGroup>,
)

/**
 * 內建地區的字典群組。
 *
 * | 代碼 | 說明 |
 * | --- | --- |
 * | `cn` | 中國大陸簡體 |
 * | `hk` | 香港繁體異體字 |
 * | `tw` | 台灣繁體異體字 |
 * | `tw2` | 台灣繁體常用詞 |
 * | `tw2g` | 台灣繁體，一般文件用（法律、醫藥、新聞） |
 * | `twp` | 台灣繁體含 IT、姓名與其他詞彙 |
 * | `jp` | 日本新字體／異體字 |
 *
 * 群組只記錄要用哪些字典，不會讀取檔案。
 */
public object Locales {
    /** 從各地區轉成 OpenCC 標準繁體。 */
    public object From {
        public val cn: DictGroup = DictGroup(listOf(ST_CHARACTERS, ST_PHRASES, TAIWAN_QUALITY_CN))
        public val hk: DictGroup = DictGroup(listOf(HK_VARIANTS_REV, HK_VARIANTS_REV_PHRASES))
        public val tw: DictGroup = DictGroup(listOf(TW_VARIANTS_REV, TW_VARIANTS_REV_PHRASES))
        public val tw2: DictGroup =
            DictGroup(listOf(TW_VARIANTS_REV, TW_PHRASES_CUSTOM_EXTRA_REV, TW_PHRASES_CUSTOM_REV, TW2_TAI_REV))
        /** 用詞與 [tw2] 相同，都寫「軟體、程式碼」。 */
        public val tw2g: DictGroup = tw2
        public val twp: DictGroup = DictGroup(listOf(TW_VARIANTS_REV, TW_VARIANTS_REV_PHRASES, TW_PHRASES_REV, TAIWAN_QUALITY_TWP_REV))
        public val jp: DictGroup = DictGroup(listOf(JP_VARIANTS_REV, JP_SHINJITAI_CHARACTERS, JP_SHINJITAI_PHRASES))
    }

    /** 從 OpenCC 標準繁體轉成各地區。 */
    public object To {
        public val cn: DictGroup = DictGroup(listOf(TS_CHARACTERS, TS_PHRASES, TAIWAN_QUALITY_TO_CN))
        public val hk: DictGroup = DictGroup(listOf(HK_VARIANTS))
        public val tw: DictGroup = DictGroup(listOf(TW_VARIANTS, TAIWAN_QUALITY_TW))
        public val tw2: DictGroup =
            DictGroup(listOf(TW_VARIANTS, TW_PHRASES_CUSTOM_EXTRA, TW_PHRASES_CUSTOM, TW2_TAI, TAIWAN_QUALITY_TW2))
        /** 給一般文件用的 [tw2]，後面的字典蓋過前面的詞條。 */
        public val tw2g: DictGroup = tw2.concat(TAIWAN_QUALITY_TW2G)
        public val twp: DictGroup =
            DictGroup(listOf(TW_VARIANTS, TW_PHRASES_IT, TW_PHRASES_NAME, TW_PHRASES_OTHER, TAIWAN_QUALITY_TWP))
        public val jp: DictGroup = DictGroup(listOf(JP_VARIANTS))
    }

    /** 來源地區代碼對應的字典群組。 */
    public val fromMap: Map<String, DictGroup> = mapOf(
        "cn" to From.cn,
        "hk" to From.hk,
        "tw" to From.tw,
        "tw2" to From.tw2,
        "tw2g" to From.tw2g,
        "twp" to From.twp,
        "jp" to From.jp,
    )

    /** 目標地區代碼對應的字典群組。 */
    public val toMap: Map<String, DictGroup> = mapOf(
        "cn" to To.cn,
        "hk" to To.hk,
        "tw" to To.tw,
        "tw2" to To.tw2,
        "tw2g" to To.tw2g,
        "twp" to To.twp,
        "jp" to To.jp,
    )
}

/** 只支援特定方向的 preset；用錯方向時丟出 [OpenCCException.UnknownLocale]。 */
public object Presets {
    /** 所有地區雙向。 */
    public object Full : Preset(OpenCC.preset)

    /** 簡體轉繁體與日文。 */
    public object Cn2t : Preset(LocalePreset(mapOf("cn" to Locales.From.cn), Locales.toMap - "cn"))

    /** 繁體與日文轉簡體。 */
    public object T2cn : Preset(LocalePreset(Locales.fromMap - "cn", mapOf("cn" to Locales.To.cn)))
}

/** [Presets] 的共同行為。 */
public sealed class Preset(
    /** 這個 preset 支援的地區。 */
    public val locale: LocalePreset,
) {
    /** 同 [OpenCC.converter]，但只接受 [locale] 所列的地區。 */
    public fun converter(from: String, to: String): Converter = converter(ConverterOptions(from, to))

    /** 同 [OpenCC.converter]，但只接受 [locale] 所列的地區。 */
    public fun converter(options: ConverterOptions): Converter = OpenCC.converterBuilder(locale)(options)
}
