package io.github.doggy8088.opencc

import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 比對 `rust-parity.tsv`：opencc-rust 對同一批輸入的實際輸出，由 `tools/sync_from_rust.py` 產生。 */
class RustParityTest {
    private val expected: Map<String, List<List<String>>> =
        File("src/test/resources/rust-parity.tsv").readLines()
            .filterNot { it.startsWith("#") }
            .map { it.split('\t') }
            .groupBy({ it.first() }, { it.drop(1) })

    @Test
    fun whiteSpaceMatchesRustForEveryCodePoint() {
        val rust = expected.getValue("whitespace").single().single().split(' ').map { it.toInt(16) }
        assertEquals(rust, WHITE_SPACE.map { it.code })
    }

    @Test
    fun rawDictionariesFollowTheSameRulesAsRust() {
        // TSV 一行一筆，所以 Tab、LF、CR 寫成看得見的符號
        fun raw(text: String) = text.replace('␉', '\t').replace('␤', '\n').replace('␍', '\r')
        for ((dict, input, output) in expected.getValue("dict")) {
            assertEquals(raw(output), OpenCC.customConverter(raw(dict)).convert(raw(input)), "$dict: $input")
        }
    }

    @Test
    fun localeErrorsHaveTheSameMessageAsRust() {
        for ((from, to, message) in expected.getValue("locale-error")) {
            assertEquals(message, assertFailsWith<OpenCCException> { OpenCC.converter(from, to) }.message)
        }
    }

    @Test
    fun presetsAcceptTheSameLocalesAsRust() {
        val presets = expected.getValue("preset").associate { (name, from, to) ->
            name to LocalePreset(Locales.fromMap.filterKeys { it in from.split(' ') }, Locales.toMap.filterKeys { it in to.split(' ') })
        }
        assertEquals(presets, mapOf("full" to Presets.Full, "cn2t" to Presets.Cn2t, "t2cn" to Presets.T2cn).mapValues { it.value.locale })
    }

    /** 語料的組成必須與 `tools/rust-parity` 的 `corpus()` 相同。 */
    @Test
    fun everyRouteProducesTheSameTextAsRust() {
        val files = File("src/main/resources/io/github/doggy8088/opencc/dict").listFiles()!!.sortedBy { it.name } +
            File("src/test/resources/taiwan-quality.tsv")
        val corpus = files.map { it.readText() }.flatMap { listOf(it, it.replace(Regex("[\n\t ]"), "")) }

        val routes = expected.getValue("route")
        assertEquals(49, routes.size)
        val differences = routes.parallelStream().filter { (from, to, hash) ->
            val converter = OpenCC.converter(from, to)
            val digest = MessageDigest.getInstance("SHA-256")
            for (text in corpus) digest.update(converter.convert(text).toByteArray())
            digest.digest().joinToString("") { "%02x".format(it) } != hash
        }.toArray()
        assertEquals(emptyList(), differences.toList())
    }

    @Test
    fun htmlOutputIsTheSameAsRust() {
        for ((input, output) in expected.getValue("html")) {
            assertEquals(output, convertHtml(input), input)
        }
    }

    @Test
    fun htmlRejectsTheSameInputAsRust() {
        for ((input) in expected.getValue("html-error")) {
            assertFailsWith<OpenCCException.Xml>(input) { convertHtml(input) }
        }
    }
}
