package io.github.doggy8088.opencc

import java.io.File
import javax.xml.parsers.SAXParser
import javax.xml.parsers.SAXParserFactory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Timeout

private val converter = OpenCC.customConverter("hello HELLO")

/** HTML 測試都用字典 `hello HELLO`，語言標籤由 `zh` 改成 `zh-Hant`。 */
internal fun convertHtml(xml: String): String =
    HtmlConverter(converter, xml, "zh", "zh-Hant").apply { convert() }.toXmlString()

/** 與 opencc-rust 相同的行為由 [RustParityTest] 比對，這裡測試其餘部分，包括 DEVELOPMENT.md 列出的刻意差異。 */
class HtmlConverterTest {
    /** 移植自 opencc-rust 的 `tests/opencc_tests.rs`。 */
    @Test
    fun htmlConverterConvertsXmlCompatibleHtmlAndRestores() {
        val xml = """<html lang="zh"><head><meta name="description" content="hello"/>""" +
            """<meta name="keywords" content="keywords"/></head><body><p>hello</p><img alt="hello"/>""" +
            """<input type="button" value="hello"/><input type="text" value="hello"/>""" +
            """<div class="ignore-opencc">hello</div><span lang="en">hello</span>""" +
            """<script>hello</script><style>hello</style></body></html>"""
        val html = HtmlConverter(OpenCC.customConverter("hello HELLO|keywords KEYWORDS"), xml, "zh", "zh-Hant")
        val original = html.toXmlString()

        html.convert()
        assertBody(
            """<html lang="zh-Hant"><head><meta name="description" content="HELLO" />""" +
                """<meta name="keywords" content="KEYWORDS" /></head><body><p>HELLO</p><img alt="HELLO" />""" +
                """<input type="button" value="HELLO" /><input type="text" value="hello" />""" +
                """<div class="ignore-opencc">hello</div><span lang="en">hello</span>""" +
                """<script>hello</script><style>hello</style></body></html>""",
            html.toXmlString(),
        )

        // 語言標籤已經改寫，再轉換一次不會有變化
        val converted = html.toXmlString()
        html.convert()
        assertEquals(converted, html.toXmlString())

        html.restore()
        assertEquals(original, html.toXmlString())
        assertBody(xml.replace("/>", " />"), original)

        html.convert()
        assertEquals(converted, html.toXmlString())
    }

    @Test
    fun convertsTheCurrentContentAgain() {
        val html = HtmlConverter(OpenCC.customConverter("a b|b c"), "<p lang=\"zh\">a</p>", "zh", "zh")
        html.convert()
        assertBody("<p lang=\"zh\">b</p>", html.toXmlString())
        html.convert()
        assertBody("<p lang=\"zh\">c</p>", html.toXmlString())
    }

    @Test
    fun keepsWhitespaceOnlyText() {
        assertConverts(
            "<p lang=\"zh\"><b>hello</b> <i>hello</i>\n  <u> hello </u> </p>",
            "<p lang=\"zh-Hant\"><b>HELLO</b> <i>HELLO</i>\n  <u> HELLO </u> </p>",
        )
        // 宣告 p 的內容只能是元素時，JDK 會把裡面的空白當成可以忽略
        assertConverts(
            "<!DOCTYPE p [<!ELEMENT p (b)*><!ELEMENT b (#PCDATA)>]><p lang=\"zh\"> <b>hello</b> </p>",
            "<p lang=\"zh-Hant\"> <b>HELLO</b> </p>",
        )
    }

    @Test
    fun keepsAttributePrefixesAndOrder() {
        assertConverts(
            """<a b="1" xlink:title="hello" lang="zh" xmlns:xlink="urn:x" x:class="ignore-opencc" a="2">hello</a>""",
            """<a b="1" xlink:title="hello" lang="zh-Hant" xmlns:xlink="urn:x" x:class="ignore-opencc" a="2">HELLO</a>""",
        )
        assertConverts("""<a xmlns="u"><b xmlns="u">hello</b></a>""", """<a xmlns="u"><b xmlns="u">hello</b></a>""")
        // 除了 xml:lang，只看沒有前綴的屬性
        assertConverts("""<p x:lang="zh">hello</p>""", """<p x:lang="zh">hello</p>""")
        assertConverts("""<img lang="zh" x:alt="hello"/>""", """<img lang="zh-Hant" x:alt="hello" />""")
    }

    /** Android 的解析器預設會處理命名空間，JDK 的不會。 */
    @Test
    fun namespacesAreNotProcessedWhateverTheParserDefaultIs() {
        withSystemProperty("javax.xml.parsers.SAXParserFactory", NamespaceAwareByDefaultFactory::class.java.name) {
            assertConverts(
                """<html xmlns="http://www.w3.org/1999/xhtml" lang="zh"><x:p>hello</x:p></html>""",
                """<html xmlns="http://www.w3.org/1999/xhtml" lang="zh-Hant"><x:p>HELLO</x:p></html>""",
            )
        }
    }

    @Test
    fun langDecidesAndXmlLangIsTheFallback() {
        assertConverts("""<p xml:lang="zh">hello</p>""", """<p xml:lang="zh-Hant">HELLO</p>""")
        assertConverts("""<p lang="zh" xml:lang="zh">hello</p>""", """<p lang="zh-Hant" xml:lang="zh-Hant">HELLO</p>""")
        assertConverts("""<p lang="zh" xml:lang="en">hello</p>""", """<p lang="zh-Hant" xml:lang="en">HELLO</p>""")
        // 內容沒有轉換，標籤也不能改
        assertConverts("""<p lang="en" xml:lang="zh">hello</p>""", """<p lang="en" xml:lang="zh">hello</p>""")
        assertConverts(
            """<div xml:lang="zh"><p xml:lang="en">hello</p><p xml:lang="">hello</p></div>""",
            """<div xml:lang="zh-Hant"><p xml:lang="en">hello</p><p xml:lang="">HELLO</p></div>""",
        )
    }

    @Test
    fun keepsMarkupThatIsNotConverted() {
        assertConverts("<p lang=\"zh\"><!--hello--><?x?><?php  hello ?></p>", "<p lang=\"zh-Hant\"><!--hello--><?x?><?php hello ?></p>")
    }

    @Test
    fun outputParsesBackToTheSameContent() {
        val xml = "<p t=\"&#9;&#10;&#13;&lt;&gt;&amp;&quot;&#39;\">&#9;&#10;&#13;&lt;&gt;&amp;\"'</p>"
        val once = HtmlConverter(converter, xml, "zh", "zh-Hant").toXmlString()
        assertBody("<p t=\"&#x9;&#xA;&#xD;&lt;&gt;&amp;&quot;&apos;\">\t\n&#xD;&lt;&gt;&amp;\"'</p>", once)
        assertEquals(once, HtmlConverter(converter, once, "zh", "zh-Hant").toXmlString())
    }

    @Test
    fun normalizesLineBreaksAsXmlRequires() {
        assertConverts("<p lang=\"zh\" t=\"a\r\nb\tc\">hello\r\nhello\rhello</p>", "<p lang=\"zh-Hant\" t=\"a b c\">HELLO\nHELLO\nHELLO</p>")
        // 屬性值引用的實體也一樣，而且實體裡的參照要展開
        assertConverts("<!DOCTYPE p [<!ENTITY e \"a&lt;b\nc\">]><p t=\"&e;\">&e;</p>", "<p t=\"a&lt;b c\">a&lt;b\nc</p>")
        // XML 1.1 還會把 U+0085 變成 LF，這裡一律當成 1.0
        assertConverts("<?xml version=\"1.1\"?><p lang=\"zh\">hello\u0085hello</p>", "<p lang=\"zh-Hant\">HELLO\u0085HELLO</p>")
    }

    /** 解析器會把長文字拆成好幾段，詞條不能因此被切斷。 */
    @Test
    fun convertsLongTextAcrossParserBuffers() {
        assertConverts("<p lang=\"zh\">${"hello".repeat(50_000)}</p>", "<p lang=\"zh-Hant\">${"HELLO".repeat(50_000)}</p>")
    }

    @Test
    fun acceptsEveryValidXmlDeclaration() {
        for (declaration in listOf(
            """<?xml version="1.0"?>""",
            // 輸入已經是字串，encoding 寫什麼都不影響
            """<?xml version='1.0' encoding='big5' standalone='yes'?>""",
            """<?xml version="1.0" standalone = "no" ?>""",
            "<?xml\n  version=\"1.0\"\n  encoding=\"UTF-8\"\n?>\n",
        )) {
            assertConverts("$declaration<p lang=\"zh\">hello</p>", "<p lang=\"zh-Hant\">HELLO</p>")
        }
    }

    @Test
    fun rejectsInputWithoutExactlyOneRoot() {
        assertFailsWith<OpenCCException.Xml> { convertHtml("") }
        // opencc-rust 會忽略第二個根元素
        assertFailsWith<OpenCCException.Xml> { convertHtml("<a/><b/>") }
    }

    /** Android 的解析器會接受，所以必須由函式庫自己檢查。 */
    @Test
    fun rejectsASecondByteOrderMarkBeforeParsing() {
        val error = assertFailsWith<OpenCCException.Xml> { convertHtml("\uFEFF\uFEFF<p/>") }
        assertEquals("XML error: More than one byte order mark", error.message)
    }

    /** opencc-rust 接受這些輸入。 */
    @Test
    fun rejectsWhatTheXmlSpecificationOrTheParsersDoNotAllow() {
        for (xml in listOf(
            """<p title="a</b>">hello</p>""",
            """<!DOCTYPE p [<!ENTITY e "a<b/>">]><p title="&e;">hello</p>""",
            """<p xmlns="u" xmlns="u">hello</p>""",
            """<p data-😀="1">hello</p>""",
            """<㐀>hello</㐀>""",
            """<p><? x ?></p>""",
            """<!DOCTYPE><p>hello</p>""",
            """<!DOCTYPE p [x]><p>hello</p>""",
            """<!DOCTYPE p [<!ENTITY e "<b>">]><p>&e;hello</b></p>""",
            // 值引用其他實體的實體沒有留給解析器，引用它就是錯誤
            """<!DOCTYPE p [<!ENTITY a "x"><!ENTITY e "&a;">]><p>&e;</p>""",
            """<!DOCTYPE p [<!ENTITY a "x"><!ENTITY e "&#38;a;">]><p title="&e;">hello</p>""",
            // 第一個宣告才有效，即使它沒有留給解析器
            """<!DOCTYPE p [<!ENTITY e SYSTEM "x"><!ENTITY e "hello">]><p>&e;</p>""",
            // 參數實體
            """<!DOCTYPE p [<!ENTITY % e "<!ENTITY a 'hello'>"> %e;]><p>hello</p>""",
            // 一律當成 XML 1.0：控制字元不能寫成參照，U+0085 也不是空白
            """<?xml version="1.1"?><p>&#1;</p>""",
            "<?xml version=\"1.1\"?><!DOCTYPE\u0085p [<!ENTITY a \"x\"><!ENTITY e \"&a;\">]><p>&e;</p>",
        )) {
            assertFailsWith<OpenCCException.Xml>(xml) { convertHtml(xml) }
        }
    }

    @Test
    fun errorTellsThePositionInTheInput() {
        // JDK 回報的是分號之後的位置，行與欄從 1 起算。開頭的 BOM 不算，與 opencc-rust 相同
        for ((xml, position) in listOf(
            "<p>&nbsp;</p>" to "1:10",
            "\uFEFF<p>&nbsp;</p>" to "1:10",
            "<?xml version=\"1.0\"\n  standalone=\"no\"\n?><p>&nbsp;</p>" to "3:12",
            "<!DOCTYPE p PUBLIC \"x\" [\n<!ELEMENT p ANY><!-- x\n -->]><p>&nbsp;</p>" to "3:16",
        )) {
            assertContains(assertFailsWith<OpenCCException.Xml>(xml) { convertHtml(xml) }.message!!, "XML error: $position ")
        }
    }

    @Test
    fun entityExpansionIsLimited() {
        fun document(references: Int) =
            "<!DOCTYPE p [<!ENTITY e \"${"x".repeat(1000)}\">]><p>${"&e;".repeat(references)}</p>"
        assertConverts(document(90), "<p>${"x".repeat(90_000)}</p>")
        assertFailsWith<OpenCCException.Xml> { convertHtml(document(110)) }

        // 展開後沒有變長就不受限制。JDK 21 的解析器預設接受 64,000 次引用，JDK 27 只接受 2,500 次
        withSystemProperty("jdk.xml.entityExpansionLimit", "0") {
            assertConverts(
                "<!DOCTYPE p [<!ENTITY nbsp \"&#160;\">]><p>${"&nbsp;".repeat(60_000)}</p>",
                "<p>${"\u00A0".repeat(60_000)}</p>",
            )
        }
    }

    @Test
    fun elementDepthIsLimited() {
        fun document(depth: Int) = "<b>".repeat(depth) + "</b>".repeat(depth)
        // JDK 27 的解析器預設只接受 100 層
        withSystemProperty("jdk.xml.maxElementDepth", "0") {
            assertConverts(document(256), document(256).replace("<b></b>", "<b />"))
            for (depth in listOf(257, 100_000)) assertFailsWith<OpenCCException.Xml> { convertHtml(document(depth)) }
        }
    }

    /** 每一段的長度如果造成平方時間，至少需要數十秒。 */
    @Test
    @Timeout(10)
    fun parsingTimeIsLinear() {
        val spaces = " ".repeat(200_000)
        val declarations = (1..20_000).joinToString("") { "<!ENTITY e$it 'x'><!--x-->" }
        assertConverts(
            "<?xml version=\"1.0\"$spaces?><!DOCTYPE$spaces p$spaces[$spaces<!ENTITY$spaces e$spaces'x'$spaces>$declarations]$spaces>" +
                "<p lang=\"zh\">hello</p>",
            "<p lang=\"zh-Hant\">HELLO</p>",
        )
    }

    /** opencc-rust 會拒絕這份文件。 */
    @Test
    fun ignoresContentWithoutEffectInTheDoctype() {
        assertConverts("""<!DOCTYPE p [<!ENTITY a><?x <y> ?>]><p lang="zh">hello</p>""", """<p lang="zh-Hant">HELLO</p>""")
    }

    @Test
    fun externalDtdIsNeverRead() {
        val dtd = temporaryFile("""<!ENTITY e "hello">""").toURI()
        assertConverts("""<!DOCTYPE p SYSTEM "$dtd"><p lang="zh">hello</p>""", """<p lang="zh-Hant">HELLO</p>""")
        // 無法連線的位址也能解析，表示沒有嘗試連網
        assertConverts("""<!DOCTYPE p SYSTEM "http://127.0.0.1:1/x.dtd"><p lang="zh">hello</p>""", """<p lang="zh-Hant">HELLO</p>""")
        // 實體宣告在外部 DTD 裡，等於沒有宣告
        assertFailsWith<OpenCCException.Xml> { convertHtml("""<!DOCTYPE p SYSTEM "$dtd"><p>&e;</p>""") }
        assertFailsWith<OpenCCException.Xml> { convertHtml("""<!DOCTYPE p SYSTEM "$dtd"><p title="&e;">hello</p>""") }
    }

    @Test
    fun externalEntitiesAreRejected() {
        val file = temporaryFile("hello").toURI()
        for (xml in listOf(
            """<!DOCTYPE p [<!ENTITY e SYSTEM "$file">]><p>&e;</p>""",
            """<!DOCTYPE p SYSTEM "$file" [<!ENTITY e SYSTEM "$file">]><p>&e;</p>""",
            """<!DOCTYPE p [<!ENTITY % e SYSTEM "$file"> %e;]><p>hello</p>""",
        )) {
            assertFailsWith<OpenCCException.Xml>(xml) { convertHtml(xml) }
        }
    }

    private fun withSystemProperty(name: String, value: String, action: () -> Unit) {
        System.setProperty(name, value)
        try {
            action()
        } finally {
            System.clearProperty(name)
        }
    }

    private fun assertConverts(xml: String, expected: String) = assertBody(expected, convertHtml(xml))

    private fun assertBody(expected: String, actual: String) =
        assertEquals("""<?xml version="1.0" encoding="UTF-8"?>$expected""", actual)

    private fun temporaryFile(content: String): File =
        File.createTempFile("opencc-kt", null).apply {
            deleteOnExit()
            writeText(content)
        }
}

/** 沒有設定 `isNamespaceAware` 時就會處理命名空間的 factory。由 [SAXParserFactory.newInstance] 建立。 */
class NamespaceAwareByDefaultFactory : SAXParserFactory() {
    private val jdk = newInstance("com.sun.org.apache.xerces.internal.jaxp.SAXParserFactoryImpl", null)

    init {
        isNamespaceAware = true
    }

    override fun newSAXParser(): SAXParser = jdk.also { it.isNamespaceAware = isNamespaceAware }.newSAXParser()

    override fun setFeature(name: String, value: Boolean) = jdk.setFeature(name, value)

    override fun getFeature(name: String): Boolean = jdk.getFeature(name)
}
