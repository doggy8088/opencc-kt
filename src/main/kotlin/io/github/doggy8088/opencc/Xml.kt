package io.github.doggy8088.opencc

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.ext.DefaultHandler2

/** [HtmlConverter] 使用的 XML 節點。解析完成後不再改變，所以轉換前後的樹可以共用節點。 */
internal sealed class XmlNode

/** [name] 與屬性名稱都保留前綴；[attributes] 保留原本的順序。 */
internal class XmlElement(
    val name: String,
    val attributes: Map<String, String>,
    val children: List<XmlNode>,
) : XmlNode()

internal class XmlText(val text: String) : XmlNode()

/** 不會轉換的 CDATA、註解與處理指示，直接保存寫回時的原始碼。 */
internal class XmlMarkup(val source: String) : XmlNode()

/** 元素最多幾層。轉換與寫回都是遞迴，層數太多會耗盡堆疊；256 層在堆疊只有 256 KB 的執行緒上也能執行。 */
private const val MAX_DEPTH = 256

/** 解析 [xml] 並傳回根元素。解析時不讀檔也不連網。 */
internal fun parseXml(xml: String): XmlElement {
    val builder = XmlTreeBuilder()
    try {
        val document = xml.removePrefix("\uFEFF")
        // 只容許一個 BOM。Android 的解析器會自己再略過一個，不會報錯。
        if (document.startsWith('\uFEFF')) throw SAXException("More than one byte order mark")
        val source = Prolog(document).simplify()
        // Android 預設會處理命名空間：xmlns 屬性會消失，沒有宣告的前綴會變成錯誤。
        val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = false }.newSAXParser()
        parser.setProperty("http://xml.org/sax/properties/lexical-handler", builder)
        parser.parse(InputSource(StringReader(source)), builder)
    } catch (error: SAXParseException) {
        throw OpenCCException.Xml("${error.lineNumber}:${error.columnNumber} ${error.message}", error)
    } catch (error: SAXException) {
        throw OpenCCException.Xml(error.message.orEmpty(), error)
    }
    return builder.root
}

private class XmlTreeBuilder : DefaultHandler2() {
    /** 還沒結束的元素的子節點，由外到內；第一層是文件本身。 */
    private val stack = arrayListOf(ArrayList<XmlNode>())
    private val text = StringBuilder()

    val root: XmlElement
        get() = stack[0].filterIsInstance<XmlElement>().single()

    override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
        if (stack.size > MAX_DEPTH) throw SAXException("Elements are nested deeper than $MAX_DEPTH levels")
        val children = ArrayList<XmlNode>()
        add(XmlElement(qName, (0 until attributes.length).associate { attributes.getQName(it) to attributes.getValue(it) }, children))
        stack.add(children)
    }

    override fun endElement(uri: String?, localName: String?, qName: String) {
        flushText()
        stack.removeAt(stack.lastIndex)
    }

    // 解析器會把一段文字拆成好幾次通知，累積到下一個節點才建立 XmlText，詞條才不會被切斷。
    override fun characters(ch: CharArray, start: Int, length: Int) {
        text.append(ch, start, length)
    }

    override fun startCDATA() = flushText()

    override fun endCDATA() {
        val source = "<![CDATA[$text]]>"
        text.setLength(0)
        add(XmlMarkup(source))
    }

    override fun comment(ch: CharArray, start: Int, length: Int) = add(XmlMarkup("<!--${String(ch, start, length)}-->"))

    override fun processingInstruction(target: String, data: String?) =
        add(XmlMarkup(if (data.isNullOrEmpty()) "<?$target?>" else "<?$target $data?>"))

    // Prolog 已經拿掉外部宣告與參數實體，解析器不會呼叫以下兩個方法。留著是為了在那裡漏掉什麼時報錯，而不是遺失內容或讀取外部檔案。
    override fun skippedEntity(name: String): Unit = throw SAXException("Undeclared entity: $name")

    override fun resolveEntity(name: String?, publicId: String?, baseURI: String?, systemId: String?): InputSource =
        throw SAXException("External entity is not allowed: $systemId")

    private fun add(node: XmlNode) {
        flushText()
        stack.last().add(node)
    }

    private fun flushText() {
        if (text.isEmpty()) return
        stack.last().add(XmlText(text.toString()))
        text.setLength(0)
    }
}

/** 寫出 XML 宣告與 [root]。 */
internal fun writeXml(root: XmlElement): String =
    StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>").apply { appendNode(root) }.toString()

private fun StringBuilder.appendNode(node: XmlNode) {
    when (node) {
        is XmlText -> appendEscaped(node.text, inAttribute = false)
        is XmlMarkup -> append(node.source)
        is XmlElement -> {
            append('<').append(node.name)
            for ((name, value) in node.attributes) {
                append(' ').append(name).append("=\"")
                appendEscaped(value, inAttribute = true)
                append('"')
            }
            if (node.children.isEmpty()) {
                append(" />")
            } else {
                append('>')
                node.children.forEach { appendNode(it) }
                append("</").append(node.name).append('>')
            }
        }
    }
}

/** 跳脫規則與 xml-rs 相同，另外加上屬性裡的 Tab 與文字裡的 CR，重新解析後才會是同樣的內容。 */
private fun StringBuilder.appendEscaped(text: String, inAttribute: Boolean) {
    for (char in text) {
        when {
            char == '<' -> append("&lt;")
            char == '>' -> append("&gt;")
            char == '&' -> append("&amp;")
            char == '\r' -> append("&#xD;")
            inAttribute && char == '"' -> append("&quot;")
            inAttribute && char == '\'' -> append("&apos;")
            inAttribute && char == '\n' -> append("&#xA;")
            inAttribute && char == '\t' -> append("&#x9;")
            else -> append(char)
        }
    }
}
