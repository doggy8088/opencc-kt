package io.github.doggy8088.opencc

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 移植自 opencc-rust 的 `tests/taiwan_quality.rs` 與 `src/lib.rs` 內的測試。 */
class TaiwanQualityTest {
    @Test
    fun taiwanQualityAndIdempotenceOnEveryRoute() {
        val cases = File("src/test/resources/taiwan-quality.tsv").readLines().map { it.split('\t') }.groupBy { it[0] }
        assertEquals(setOf("t", "tw", "hk", "tw2", "twp", "tw2g"), cases.keys)
        for ((route, rows) in cases) {
            val converter = OpenCC.converter("cn", route)
            for ((_, input, expected) in rows) {
                assertEquals(expected, converter.convert(input), "$route: $input")
                assertEquals(expected, converter.convert(expected), "idempotence $route: $expected")
                if (route in setOf("tw2", "twp", "tw2g")) assertFalse(expected.any { it in "賬羣" }, expected)
            }
        }
    }

    @Test
    fun otherSourcesLeaveNoSimplifiedCharacters() {
        for ((from, to, input, expected) in listOf(
            listOf("tw2", "t", "開發者的開發環境與競品", "開發者的開發環境與競品"),
            listOf("tw2", "hk", "開發者的開發環境與競品", "開發者的開發環境與競品"),
            listOf("twp", "t", "類別範本", "類模板"),
            listOf("twp", "cn", "發布林姓男子照片，部分布林區塊，流螢光影", "发布林姓男子照片，部分布尔区块，流萤光影"),
            listOf("twp", "cn", "發布林口區公告，開發布林運算", "发布林口区公告，开发布尔运算"),
            listOf("hk", "cn", "螢光筆", "荧光笔"),
            listOf("tw", "cn", "螢光筆與螢幕，空氣污染，發布", "荧光笔与荧幕，空气污染，发布"),
            listOf("twp", "cn", "宣布林口區動工，螢光筆", "宣布林口区动工，荧光笔"),
            listOf("tw2", "cn", "雇主與濕氣，攀岩，虱目魚", "雇主与湿气，攀岩，虱目鱼"),
            listOf("tw", "cn", "點擊按鈕扣款，旋鈕扣緊，衣服鈕扣掉了", "点击按钮扣款，旋钮扣紧，衣服纽扣掉了"),
            listOf("twp", "cn", "人才回流，匯集，橋梁，拐杖，念書，合家", "人才回流，汇集，桥梁，拐杖，念书，合家"),
            listOf("tw", "cn", "寡占市場，市占率第一", "寡占市场，市占率第一"),
            listOf("tw", "cn", "頭髮還沒乾，一夜干，樹幹裂開", "头发还没干，一夜干，树干裂开"),
            listOf("twp", "cn", "國際游資湧入，乾海帶，不干我的事", "国际游资涌入，干海带，不干我的事"),
            listOf("twp", "cn", "餘震驚醒，每天都要塗，張震嶽", "余震惊醒，每天都要涂，张震岳"),
            listOf("tw", "cn", "占用、占有、獨占、周邊、周遭、周轉、家具、鏽蝕", "占用、占有、独占、周边、周遭、周转、家具、锈蚀"),
            listOf("twp", "cn", "一起出遊，剩餘兩天，占用周轉金", "一起出游，剩余两天，占用周转金"),
            listOf("jp", "t", "侠と蝉、反乱を放棄、遥かな猪", "俠と蟬、叛亂を拋棄、遙かな豬"),
        )) {
            assertEquals(expected, OpenCC.converter(from, to).convert(input), "$from→$to: $input")
        }
    }

    @Test
    fun taiwanQualityEntriesSurviveSourceConversionAndAreIdempotent() {
        for ((locale, dict) in listOf("tw2" to BuiltInDict.TAIWAN_QUALITY_TW2, "twp" to BuiltInDict.TAIWAN_QUALITY_TWP, "tw2g" to BuiltInDict.TAIWAN_QUALITY_TW2G)) {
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
        for (locale in listOf("tw", "tw2", "twp", "tw2g")) {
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
        for (locale in listOf("tw", "tw2", "twp", "tw2g", "hk")) {
            val converter = OpenCC.converter("cn", locale)
            for (input in listOf("干擾", "干扰", "政府干預", "政府干预", "被干擾", "輪流干擾")) {
                val output = converter.convert(input)
                assertTrue("干擾" in output || "干預" in output, "$locale: $input -> $output")
            }
            BuiltInDict.TAIWAN_QUALITY_CN.forEachLine { line ->
                val (source, target) = line.split('\t')
                val converted = converter.convert(source)
                assertEquals(converted, converter.convert(converted), "idempotence $locale: $source")
                // tw2、twp、tw2g 之後可能再套用地區用詞，但「干」的判斷必須保留。
                if (locale in setOf("tw2", "twp", "tw2g")) {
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
