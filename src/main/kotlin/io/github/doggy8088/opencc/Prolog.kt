package io.github.doggy8088.opencc

import org.xml.sax.SAXException

/**
 * 在解析前簡化 [xml] 的 XML 宣告與 DOCTYPE，因為各平台的解析器處理 DTD 的方式不同，有些還不安全：
 *
 * - 有外部 DTD 或參數實體時，沒有宣告的實體不算錯誤，`a&nbsp;b` 會默默變成 `ab`。
 * - 實體可以展開成極長的文字，舊版 Android 沒有上限。
 * - JDK 會弄丟實體值裡 U+10000 以上的字元。
 */
internal class Prolog(private val xml: String) {
    private val output = StringBuilder(xml)

    /** 實體名稱對應到值的長度，不含引號。沒有留下的實體是 0，引用它會被解析器當成沒有宣告。 */
    private val entities = HashMap<String, Int>()

    /**
     * 只留下 DOCTYPE 的名稱，以及值沒有引用其他實體的內部實體。其餘換成空格，錯誤的位置才不會改變。
     * 例外是實體值裡有 U+10000 以上的字元時：換成字元參照會變長，同一行後面的欄會往後移。
     */
    fun simplify(): String {
        // DOCTYPE 之前只能有空白、註解與處理指示。
        var start = xml.indexOf('<', blankDeclaration())
        while (true) start = xml.indexOf('<', miscEnd(start) ?: break)
        val name = NAME.matchAt(xml, maxOf(start, 0)) ?: return output.toString()

        val nameEnd = name.range.last + 1
        var end = skipTo("[>", nameEnd)
        blank(nameEnd, end)
        if (xml.getOrNull(end) == '[') end = simplifySubset(end + 1)
        checkExpansion()

        return buildString(xml.length) {
            append(output, 0, start)
            output.substring(start, end).codePoints().forEach {
                if (Character.isSupplementaryCodePoint(it)) append("&#").append(it).append(';') else append(it.toChar())
            }
            append(xml, end, xml.length)
        }
    }

    /**
     * 拿掉 XML 宣告，傳回它的結尾。輸入已經是字串，用不到編碼；版本則一律當成 1.0。
     * 留著的話，JDK 會因為 1.1 版的空白較多，或是編碼名稱裡有 `?>`，找到這裡沒看到的 DOCTYPE。
     */
    private fun blankDeclaration(): Int {
        if (!DECLARATION_START.matchesAt(xml, 0)) return 0
        val end = DECLARATION.matchAt(xml, 0)?.value?.length ?: throw SAXException("Malformed XML declaration")
        blank(0, end)
        return end
    }

    /** 處理 `[` 之後的宣告，傳回 `]` 的位置。 */
    private fun simplifySubset(from: Int): Int {
        var index = from
        while (index < xml.length && xml[index] != ']') {
            if (xml[index] in " \t\r\n") {
                index++
                continue
            }
            val isDeclaration = DECLARATIONS.any { xml.startsWith(it, index) }
            val end = if (isDeclaration) minOf(skipTo(">", index) + 1, xml.length) else miscEnd(index)
            // 參數實體的引用（`%名稱;`）也在這裡擋下。看不懂的內容不能交給解析器。
            if (end == null) throw SAXException("Unsupported content in DOCTYPE: ${xml.substring(index).take(20)}")
            if (!keepsEntity(xml.substring(index, end))) blank(index, end)
            index = end
        }
        return index
    }

    private fun keepsEntity(declaration: String): Boolean {
        val (name, value) = ENTITY.matchAt(declaration, 0)?.destructured ?: return false
        // 同名的實體以第一個宣告為準，不論它有沒有留下。
        if (name in entities) return false
        val isSimple = value.isNotEmpty() && !REFERENCE.containsMatchIn(value)
        entities[name] = if (isSimple) value.length - 2 else 0
        return isSimple
    }

    /** 註解與 CDATA 裡的 `&名稱;` 也算進去，所以只會高估。 */
    private fun checkExpansion() {
        // 不用 Regex.findAll：在 Android 16 上，每找到一筆的時間都和整份文字的長度成正比。
        val length = xml.splitToSequence('&').sumOf { (entities[it.substringBefore(';', "")] ?: 0).toLong() }
        if (length > xml.length + MAX_EXPANSION) throw SAXException("Entities expand to $length characters")
    }

    private fun blank(from: Int, to: Int) {
        for (index in from until to) if (xml[index] !in "\r\n") output.setCharAt(index, ' ')
    }

    /** [index] 是註解或處理指示的開頭時，傳回它的結尾。 */
    private fun miscEnd(index: Int): Int? = when {
        xml.startsWith("<!--", index) -> endOf("-->", index + 4)
        xml.startsWith("<?", index) -> endOf("?>", index + 2)
        else -> null
    }

    /** 從 [from] 開始，傳回第一個不在引號裡的 [stops]。 */
    private fun skipTo(stops: String, from: Int): Int {
        var index = from
        while (index < xml.length && xml[index] !in stops) {
            index = if (xml[index] in "\"'") endOf(xml[index].toString(), index + 1) else index + 1
        }
        return index
    }

    private fun endOf(close: String, from: Int): Int =
        xml.indexOf(close, from).let { if (it < 0) xml.length else it + close.length }

    private companion object {
        /** 實體展開後的總長度最多比輸入多這麼多字。JDK 27 的解析器也以這個數字為上限。 */
        const val MAX_EXPANSION = 100_000

        val DECLARATIONS = listOf("<!ENTITY", "<!ELEMENT", "<!ATTLIST", "<!NOTATION")

        // Android 的 \s 與 \d 包含 ASCII 以外的字元，所以下面都直接列出。
        const val S = """[ \t\r\n]"""

        val DECLARATION_START = Regex("""<\?xml$S""")

        val DECLARATION = Regex(
            """<\?xml$S+version$S*=$S*("1\.[01]"|'1\.[01]')""" +
                """($S+encoding$S*=$S*("[^"]*"|'[^']*'))?""" +
                """($S+standalone$S*=$S*("(yes|no)"|'(yes|no)'))?$S*\?>""",
        )

        val NAME = Regex("""<!DOCTYPE$S+[^ \t\r\n\[>"']+""")

        /** 名稱與值。外部實體沒有值，參數實體不符合。 */
        val ENTITY = Regex("""<!ENTITY$S+([^ \t\r\n%"'>]+)$S+(?:("[^"]*"|'[^']*')$S*>)?""")

        /** 引用 XML 內建五個以外的實體。`&#38;` 會先變成 `&`，所以也能用來引用。 */
        val REFERENCE = Regex("""&(?!(?:amp|lt|gt|quot|apos|#[0-9]+|#x[0-9A-Fa-f]+);)|&#(?:0*38|x0*26);""")
    }
}
