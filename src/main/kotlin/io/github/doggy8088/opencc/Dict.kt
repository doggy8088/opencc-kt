package io.github.doggy8088.opencc

/** 一筆詞條：把 [source] 換成 [target]。 */
public data class DictEntry(public val source: String, public val target: String)

/** 一本字典。 */
public sealed interface Dict {
    /**
     * 字串格式的字典：`來源 目標|來源2 目標2`。
     *
     * 詞條以 `|` 或換行分隔，前後空白會去掉。來源與目標以第一個 Tab 分隔，沒有 Tab 時用第一個空格；
     * 兩者都沒有的詞條會略過。來源相同時，後面的詞條蓋過前面的。
     */
    public data class Raw(public val data: String) : Dict

    /** 詞條清單。 */
    public data class Entries(public val entries: List<DictEntry>) : Dict
}

/** 一起載入同一個 [Trie] 的字典。來源相同時，後面的字典蓋過前面的。 */
public data class DictGroup(internal val dicts: List<Dict>) {
    /** 字典的數量。 */
    public val size: Int
        get() = dicts.size

    /** 沒有任何字典時為 `true`。 */
    public fun isEmpty(): Boolean = dicts.isEmpty()

    /** 傳回在最後加上 [dict] 的新群組。 */
    public fun concat(dict: Dict): DictGroup = DictGroup(dicts + dict)

    /** 傳回在最後加上 [dicts] 的新群組。 */
    public fun concat(dicts: List<Dict>): DictGroup = DictGroup(this.dicts + dicts)

    public companion object {
        /** 以字串格式的字典建立群組，格式見 [Dict.Raw]。 */
        @JvmStatic
        public fun fromStrings(vararg dicts: String): DictGroup = DictGroup(dicts.map { Dict.Raw(it) })

        /** 以詞條清單建立群組，每個清單是一本字典。 */
        @JvmStatic
        public fun fromEntries(vararg dicts: List<DictEntry>): DictGroup = DictGroup(dicts.map { Dict.Entries(it) })
    }
}

/**
 * 內建字典。常數名稱就是 opencc-rust 的常數名稱，也是資源檔名。
 *
 * 內容由 `tools/sync_from_rust.py` 產生，一行一筆。JVM 的 class 檔放不下 1 MB 的字串常數，所以放在資源檔。
 */
internal enum class BuiltInDict : Dict {
    HK_VARIANTS,
    HK_VARIANTS_REV,
    HK_VARIANTS_REV_PHRASES,
    JP_SHINJITAI_CHARACTERS,
    JP_SHINJITAI_PHRASES,
    JP_VARIANTS,
    JP_VARIANTS_REV,
    ST_CHARACTERS,
    ST_PHRASES,
    TAIWAN_QUALITY_CN,
    TAIWAN_QUALITY_TO_CN,
    TAIWAN_QUALITY_TW,
    TAIWAN_QUALITY_TW2,
    TAIWAN_QUALITY_TW2G,
    TAIWAN_QUALITY_TWP,
    TAIWAN_QUALITY_TWP_REV,
    TS_CHARACTERS,
    TS_PHRASES,
    TW2_TAI,
    TW2_TAI_REV,
    TW_PHRASES_CUSTOM,
    TW_PHRASES_CUSTOM_EXTRA,
    TW_PHRASES_CUSTOM_EXTRA_REV,
    TW_PHRASES_CUSTOM_REV,
    TW_PHRASES_IT,
    TW_PHRASES_NAME,
    TW_PHRASES_OTHER,
    TW_PHRASES_REV,
    TW_VARIANTS,
    TW_VARIANTS_REV,
    TW_VARIANTS_REV_PHRASES,
    ;

    fun forEachLine(action: (String) -> Unit) {
        // R8 可能把類別搬到別的套件，所以路徑寫死，不從類別或套件名稱推導。
        val path = "io/github/doggy8088/opencc/dict/$name.txt"
        val resource = BuiltInDict::class.java.classLoader.getResourceAsStream(path)
            ?: throw IllegalStateException("Built-in dictionary is missing from the classpath: $path")
        resource.bufferedReader().forEachLine(action)
    }
}
