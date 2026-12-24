package io.github.doggy8088.opencc

/** 建立 [Converter] 的進入點。 */
public object OpenCC {
    /** 所有內建地區的雙向 preset。 */
    @JvmStatic
    public val preset: LocalePreset
        get() = LocalePreset(Locales.fromMap, Locales.toMap)

    /**
     * 建立從 [from] 轉換到 [to] 的轉換器，兩者都是 [Locales] 的地區代碼，或代表不轉換該階段的 `t`。
     *
     * 建立時才會讀取這條路線需要的內建字典。讀取與建立 Trie 需要時間，請重複使用同一個轉換器。
     *
     * @throws OpenCCException 沒有提供地區代碼，或地區代碼不存在。
     */
    @JvmStatic
    public fun converter(from: String, to: String): Converter = converter(ConverterOptions(from, to))

    /** 同 [converter]，以 [options] 指定地區代碼。 */
    @JvmStatic
    public fun converter(options: ConverterOptions): Converter = converterBuilder(preset)(options)

    /** 傳回只接受 [localePreset] 所列地區的轉換器工廠。 */
    @JvmStatic
    public fun converterBuilder(localePreset: LocalePreset): (ConverterOptions) -> Converter = { options ->
        val from = dictGroup("from", options.from, localePreset.from)
        val to = dictGroup("to", options.to, localePreset.to)
        converterFactory(listOfNotNull(from, to))
    }

    /** 建立依序套用每個字典群組的轉換器。 */
    @JvmStatic
    public fun converterFactory(dictGroups: List<DictGroup>): Converter = Converter(dictGroups)

    /** 以字串格式的自訂字典建立轉換器，格式見 [Dict.Raw]。 */
    @JvmStatic
    public fun customConverter(dict: String): Converter = converterFactory(listOf(DictGroup(listOf(Dict.Raw(dict)))))

    /** 以詞條清單建立轉換器。 */
    @JvmStatic
    public fun customConverter(entries: List<DictEntry>): Converter =
        converterFactory(listOf(DictGroup(listOf(Dict.Entries(entries)))))

    private fun dictGroup(kind: String, locale: String, groups: Map<String, DictGroup>): DictGroup? = when {
        locale.trim(*WHITE_SPACE).isEmpty() -> throw OpenCCException.MissingLocale(kind)
        locale == "t" -> null
        else -> groups[locale] ?: throw OpenCCException.UnknownLocale(kind, locale)
    }
}

/** 轉換的來源與目標地區代碼。 */
public data class ConverterOptions(public val from: String = "", public val to: String = "")

/**
 * 依序套用每個字典群組的轉換器。
 *
 * 建立後不會再改變，可以在多個執行緒之間共用。
 */
public class Converter(dictGroups: List<DictGroup>) {
    private val tries = dictGroups.map { group -> Trie().apply { loadDictGroup(group) } }

    /** 傳回 [input] 轉換後的文字；字典沒有的部分原樣保留。 */
    public fun convert(input: String): String = tries.fold(input) { text, trie -> trie.convert(text) }
}

/** opencc-kt 的錯誤。訊息與 opencc-rust 相同。 */
public sealed class OpenCCException(message: String, cause: Throwable? = null) : RuntimeException(message, cause) {
    /** 沒有提供地區代碼；[kind] 是 `from` 或 `to`。 */
    public class MissingLocale(public val kind: String) : OpenCCException("Please provide the `$kind` option")

    /** 地區代碼 [locale] 不存在；[kind] 是 `from` 或 `to`。 */
    public class UnknownLocale(public val kind: String, public val locale: String) :
        OpenCCException("Unknown locale `$locale` for `$kind` option")

    /** [HtmlConverter] 的輸入不是格式正確的 XML。錯誤細節來自平台的解析器，文字與語言不固定。 */
    public class Xml(message: String, cause: Throwable? = null) : OpenCCException("XML error: $message", cause)
}
