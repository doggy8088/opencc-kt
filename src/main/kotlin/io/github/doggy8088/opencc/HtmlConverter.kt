package io.github.doggy8088.opencc

/**
 * 轉換可以被 XML 解析器解析的 HTML/XML。
 *
 * 只轉換 `lang`（沒有 `lang` 時看 `xml:lang`）等於 [fromLangTag] 的範圍，並把該屬性改成 [toLangTag]。範圍內會轉換：
 * - 文字節點
 * - `meta` 的 `content`，`name` 是 `description` 或 `keywords` 時
 * - `img` 的 `alt`
 * - `input` 的 `value`，`type` 是 `button` 時
 *
 * `script`、`style`、CDATA、註解與處理指示不轉換。class 含有 `ignore-opencc` 的元素整個略過，包括它的 `lang` 與子元素。
 *
 * 不是執行緒安全的類別。
 *
 * @throws OpenCCException.Xml [xml] 不是格式正確的 XML。以下也算錯誤：沒有在 DOCTYPE 內宣告的實體（例如 `&nbsp;`）、
 *   外部實體、參數實體、值引用了其他實體的實體，以及超過 256 層的元素。
 */
public class HtmlConverter(
    private val converter: Converter,
    xml: String,
    private val fromLangTag: String,
    private val toLangTag: String,
) {
    private val original = parseXml(xml)
    private var root = original

    /** 轉換目前的內容。 */
    public fun convert() {
        root = convert(root, inheritedMatch = false)
    }

    /** 還原成 [convert] 之前的原始內容。 */
    public fun restore() {
        root = original
    }

    /** 傳回目前內容的 XML 宣告與根元素。DOCTYPE 以及根元素以外的註解不會保留。 */
    public fun toXmlString(): String = writeXml(root)

    // 檢查的順序與 opencc-rust 的 convert_element 相同。
    private fun convert(element: XmlElement, inheritedMatch: Boolean): XmlElement {
        val attributes = LinkedHashMap(element.attributes)
        if (attributes["class"]?.split(*WHITE_SPACE)?.contains("ignore-opencc") == true) return element

        val lang = attributes["lang"] ?: attributes["xml:lang"]
        val matched = when {
            lang == fromLangTag -> true
            lang.isNullOrEmpty() -> inheritedMatch
            else -> false
        }
        if (matched) {
            for (name in listOf("lang", "xml:lang")) {
                if (attributes[name] == fromLangTag) attributes[name] = toLangTag
            }

            fun convertAttribute(name: String) = attributes[name]?.let { attributes[name] = converter.convert(it) }

            when (element.name.substringAfter(':').asciiLowercase()) {
                "script", "style" -> return XmlElement(element.name, attributes, element.children)
                "meta" -> when (attributes["name"]?.asciiLowercase()) {
                    "description", "keywords" -> convertAttribute("content")
                }
                "img" -> convertAttribute("alt")
                "input" -> if (attributes["type"]?.asciiLowercase() == "button") convertAttribute("value")
            }
        }

        val children = element.children.map { child ->
            when (child) {
                is XmlElement -> convert(child, matched)
                is XmlText -> if (matched) XmlText(converter.convert(child.text)) else child
                is XmlMarkup -> child
            }
        }
        return XmlElement(element.name, attributes, children)
    }
}

/** 只轉換 ASCII 字母。`lowercase()` 會把 U+212A 當成 `k`，`equals(ignoreCase = true)` 還會把 U+017F 當成 `s`。 */
private fun String.asciiLowercase(): String =
    map { if (it in 'A'..'Z') it.lowercaseChar() else it }.joinToString("")
