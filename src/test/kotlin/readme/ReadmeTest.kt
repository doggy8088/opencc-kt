// 不放在函式庫的套件裡，才能確認 README 寫的 import 就足夠。
package readme

import io.github.doggy8088.opencc.Dict
import io.github.doggy8088.opencc.DictEntry
import io.github.doggy8088.opencc.DictGroup
import io.github.doggy8088.opencc.HtmlConverter
import io.github.doggy8088.opencc.Locales
import io.github.doggy8088.opencc.OpenCC
import io.github.doggy8088.opencc.Presets
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

private val printed = mutableListOf<String>()

/** 蓋過標準函式庫的 `println`，把範例的輸出記下來。 */
private fun println(message: String) {
    printed += message
}

fun main() {
    val converter = OpenCC.converter("cn", "tw2")
    println(converter.convert("汉语")) // 漢語
}

private fun presets() {
    val cnToTw = Presets.Cn2t.converter("cn", "tw2")
    val twToCn = Presets.T2cn.converter("tw", "cn")
    println(cnToTw.convert("软件")) // 軟體
    println(twToCn.convert("漢語")) // 汉语
}

private fun customDictionary() {
    val converter = OpenCC.customConverter("香蕉 banana|蘋果 apple|梨 pear")
    println(converter.convert("香蕉 蘋果 梨")) // banana apple pear
}

private fun customEntries() {
    val converter = OpenCC.customConverter(
        listOf(
            DictEntry("“", "「"),
            DictEntry("”", "」"),
        ),
    )
    println(converter.convert("“悟空道”")) // 「悟空道」
}

private fun dictGroups() {
    val first = DictGroup.fromEntries(listOf(DictEntry("a", "b")))
    val second = DictGroup.fromEntries(listOf(DictEntry("b", "c")))
    val converter = OpenCC.converterFactory(listOf(first, second))
    println(converter.convert("a")) // c
}

private fun extendBuiltIn() {
    val custom = Dict.Raw("安卓 Android")
    val converter = OpenCC.converterFactory(listOf(Locales.From.cn.concat(custom), Locales.To.tw))
    println(converter.convert("安卓手机")) // Android手機
}

private fun html() {
    val converter = OpenCC.converter("hk", "cn")
    val xml = "<html lang='zh-HK'><body><p lang='zh-HK'>漢語</p></body></html>"
    val html = HtmlConverter(converter, xml, "zh-HK", "zh-CN")
    html.convert()
    println(html.toXmlString()) // <?xml version="1.0" encoding="UTF-8"?><html lang="zh-CN"><body><p lang="zh-CN">汉语</p></body></html>
    html.restore()
}

/** README 的 Kotlin 片段除了安裝設定，都必須與上面的函式相同，並印出註解所寫的內容。 */
class ReadmeTest {
    private val readme = File("README.md").readText()
    private val snippets = Regex("```kotlin\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
        .findAll(readme)
        .map { it.groupValues[1] }
        .toList()
    private val examples = snippets.drop(1)

    @Test
    fun examplesPrintWhatTheirCommentsSay() {
        main()
        presets()
        customDictionary()
        customEntries()
        dictGroups()
        extendBuiltIn()
        html()

        val documented = examples.flatMap { it.lines() }.filter { "println(" in it }.map { it.substringAfter(" // ") }
        assertEquals(documented, printed)
    }

    @Test
    fun examplesAreCompiledInThisFile() {
        val source = unindent(File("src/test/kotlin/readme/ReadmeTest.kt").readText())
        for (example in examples) {
            val (imports, code) = unindent(example).lines().partition { it.startsWith("import ") }
            for (import in imports) assertContains(source, "$import\n")
            assertContains(source, code.joinToString("\n"))
        }
    }

    /** 安裝設定不能在這裡執行，所以比對整段內容。 */
    @Test
    fun installationIsCurrent() {
        val expected = """
            repositories {
                mavenCentral()
                maven("https://doggy8088.github.io/opencc-kt/maven") {
                    content { includeModule("io.github.doggy8088", "opencc-kt") }
                }
            }

            dependencies {
                implementation("io.github.doggy8088:opencc-kt:${System.getProperty("opencc.version")}")
            }
        """
        assertEquals(expected.trimIndent(), snippets.first().trimEnd())
    }

    @Test
    fun rustVersionIsCurrent() {
        // 第一行是「# opencc-rust <版本>；…」
        val rust = File("src/test/resources/rust-parity.tsv").useLines { it.first() }.removePrefix("# ").substringBefore('；')
        assertContains(readme, "$rust 相同")
    }

    private fun unindent(code: String) = code.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
}
