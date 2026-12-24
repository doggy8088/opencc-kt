package io.github.doggy8088.opencc

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 移植自 opencc-rust 的 `tests/taiwan_quality.rs` 與 `src/lib.rs` 內的測試。 */
class TaiwanQualityTest {
    @Test
    fun taiwanQualityAndIdempotence() {
        val cases = File("src/test/resources/taiwan-quality.tsv").readLines().map { it.split('\t') }
        for (locale in listOf("tw2", "twp")) {
            val converter = OpenCC.converter("cn", locale)
            for ((target, input, expected) in cases) {
                if (target != "both" && target != locale) continue
                assertEquals(expected, converter.convert(input), "$locale: $input")
                assertEquals(expected, converter.convert(expected), "idempotence $locale: $expected")
                assertFalse(expected.any { it in "賬羣" }, expected)
            }
        }
    }

    @Test
    fun traditionalOutputPreservesParticlesAndConvertsLexicalLiao() {
        val converter = OpenCC.converter("cn", "tw")
        for ((input, expected) in listOf(
            "发明了一个" to "發明了一個",
            "發明了一个程式语言" to "發明了一個程式語言",
            "声明了、聲明了、说明了、證明了" to "聲明了、聲明了、說明了、證明了",
            "誰发明了望远镜？" to "誰發明了望遠鏡？",
            "說明了如何了解決策" to "說明了如何瞭解決策",
            "簡單明了、清楚明了、一目了然、了望台" to "簡單明瞭、清楚明瞭、一目瞭然、瞭望臺",
        )) {
            val once = converter.convert(input)
            assertEquals(expected, once, input)
            assertEquals(expected, converter.convert(once), input)
        }
    }

    @Test
    fun taiwanQualityEntriesSurviveSourceConversionAndAreIdempotent() {
        for ((locale, dict) in listOf("tw2" to BuiltInDict.TAIWAN_QUALITY_TW2, "twp" to BuiltInDict.TAIWAN_QUALITY_TWP)) {
            val converter = OpenCC.converter("cn", locale)
            dict.forEachLine { line ->
                val (source, target) = line.split('\t')
                assertEquals(target, converter.convert(source), "$locale: $source")
                assertEquals(target, converter.convert(target), "idempotence $locale: $target")
                assertFalse(target.any { it in "賬羣" }, "$locale: $target")
            }
        }
    }

    @Test
    fun leAndLiaoAreStableInUpstreamPhrasesAndAfterMing() {
        fun markers(text: String) = text.filter { it in "了瞭" }
        for (locale in listOf("tw", "tw2", "twp")) {
            val converter = OpenCC.converter("cn", locale)
            BuiltInDict.ST_PHRASES.forEachLine { line ->
                val (source, target) = line.split(' ')
                if (markers(source + target).isNotEmpty()) {
                    val output = converter.convert(source)
                    assertEquals(markers(target), markers(output), "$locale: $source")
                    assertEquals(output, converter.convert(output), "$locale: $source")
                }
                if (source.endsWith('明')) {
                    val expected = converter.convert(source) + "了"
                    assertEquals(expected, converter.convert(source + "了"), "$locale: ${source}了")
                    assertEquals(expected, converter.convert(expected), "$locale: $expected")
                }
            }
        }
    }

    @Test
    fun cnSourcePatchKeepsGanForEveryTargetLocale() {
        fun gan(text: String) = text.count { it == '干' }
        for (locale in listOf("tw", "tw2", "twp", "hk")) {
            val converter = OpenCC.converter("cn", locale)
            for (input in listOf("干擾", "干扰", "政府干預", "政府干预", "被干擾", "輪流干擾")) {
                val output = converter.convert(input)
                assertTrue("干擾" in output || "干預" in output, "$locale: $input -> $output")
            }
            BuiltInDict.TAIWAN_QUALITY_CN.forEachLine { line ->
                val (source, target) = line.split('\t')
                val converted = converter.convert(source)
                assertEquals(converted, converter.convert(converted), "idempotence $locale: $source")
                // tw2 與 twp 之後可能再套用地區用詞，但「干」的判斷必須保留。
                if (locale == "tw2" || locale == "twp") {
                    assertEquals(gan(target), gan(converted), "$locale: $source -> $converted")
                }
            }
        }
    }

    @Test
    fun tw2TaiKeepsEveryProperNounInContext() {
        val properNouns = buildSet { BuiltInDict.TW2_TAI.forEachLine { add(it.split('\t')[1]) } } - "台"
        val cnToTw2 = OpenCC.converter("cn", "tw2")
        val tw2ToCn = OpenCC.converter("tw2", "cn")
        val twToTw2 = OpenCC.converter("tw", "tw2")
        val tw2ToTw2 = OpenCC.converter("tw2", "tw2")

        assertTrue(properNouns.isNotEmpty())
        for (noun in properNouns) {
            val text = "在${noun}前"
            assertEquals(text, cnToTw2.convert(tw2ToCn.convert(text)), "cn→tw2: $noun")
            assertEquals(text, twToTw2.convert(text), "tw→tw2: $noun")
            assertEquals(text, tw2ToTw2.convert(text), "tw2→tw2: $noun")
        }
    }
}
