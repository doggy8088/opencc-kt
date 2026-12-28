package io.github.doggy8088.opencc

import java.io.File
import java.io.InputStream
import java.net.URLClassLoader
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DictTest {
    @Test
    fun emptySourceIsIgnoredAndEmptyTargetDeletes() {
        val converter = OpenCC.customConverter(listOf(DictEntry("", "x"), DictEntry("b", "")))
        assertEquals("", converter.convert(""))
        assertEquals("ac", converter.convert("abc"))
    }

    @Test
    fun matchesByCodePoint() {
        // 𬞟（U+2C79F）與 𬞠（U+2C7A0）的 high surrogate 相同，不能只比對一半
        val converter = OpenCC.customConverter("𬞟 蘋|蘋 𬞟")
        assertEquals("蘋𬞠𬞟", converter.convert("𬞟𬞠蘋"))
        assertEquals("蘋", OpenCC.converter("cn", "tw").convert("𬞟"))
        // 成對的 surrogate 是一個字元，不會被單獨的 low surrogate 命中
        assertEquals("𬞟", OpenCC.customConverter(listOf(DictEntry("\uDF9F", "x"))).convert("𬞟"))
    }

    @Test
    fun unpairedSurrogatesPassThrough() {
        val high = '\uD871'
        val low = '\uDF9F'
        assertEquals("${low}軟${high}件$high", OpenCC.converter("cn", "tw").convert("${low}软${high}件$high"))
    }

    @Test
    fun dictGroupsAreValues() {
        val one = DictGroup.fromStrings("a 1|z -")
        val two = one.concat(Dict.Raw("a 2"))
        val four = two.concat(listOf(Dict.Raw("a 3"), Dict.Entries(listOf(DictEntry("a", "x"), DictEntry("a", "4")))))

        val groups = listOf(one, two, four)
        assertEquals(listOf(1, 2, 4), groups.map { it.size })
        assertEquals(listOf("1-", "2-", "4-"), groups.map { OpenCC.converterFactory(listOf(it)).convert("az") })
        assertEquals(DictGroup.fromStrings("a 1|z -"), one)
        assertFalse(one.isEmpty())
        assertTrue(DictGroup(emptyList()).isEmpty())
    }

    @Test
    fun builtInDictionariesMatchResourceFolder() {
        val files = File("src/main/resources/io/github/doggy8088/opencc/dict").list()!!
        assertEquals(files.sorted(), BuiltInDict.entries.map { "$it.txt" }.sorted())
    }

    @Test
    fun convertersReadOnlyTheDictionariesTheyNeed() {
        RecordingClassLoader().use { loader ->
            val openCC = loader.loadClass("io.github.doggy8088.opencc.OpenCC")
            openCC.getMethod("getPreset").invoke(null)
            assertEquals(emptyList(), loader.dictionaries)

            val converter = openCC.getMethod("converter", String::class.java, String::class.java).invoke(null, "cn", "tw")
            assertEquals(
                listOf("ST_CHARACTERS.txt", "ST_PHRASES.txt", "TAIWAN_QUALITY_CN.txt", "TW_VARIANTS.txt", "TAIWAN_QUALITY_TW.txt"),
                loader.dictionaries,
            )
            assertEquals("漢語", converter.javaClass.getMethod("convert", String::class.java).invoke(converter, "汉语"))
        }
    }

    /** R8 可能把類別搬到別的套件，但不會改字串常數。這裡直接替換 class 檔裡的套件名稱來模擬。 */
    @Test
    fun dictionariesLoadAfterTheClassesMoveToAnotherPackage() {
        val loader = object : ClassLoader(javaClass.classLoader) {
            override fun findClass(name: String): Class<*> {
                val original = getResourceAsStream(name.replace('.', '/').replace("moved_", "opencc") + ".class")!!.readBytes()
                val moved = String(original, Charsets.ISO_8859_1)
                    .replace(Regex("io/github/doggy8088/opencc/(?!dict/)"), "io/github/doggy8088/moved_/")
                    .toByteArray(Charsets.ISO_8859_1)
                return defineClass(name, moved, 0, moved.size)
            }
        }
        val converter = loader.loadClass("io.github.doggy8088.moved_.OpenCC")
            .getMethod("converter", String::class.java, String::class.java).invoke(null, "cn", "tw")
        assertEquals("漢語", converter.javaClass.getMethod("convert", String::class.java).invoke(converter, "汉语"))
    }

    @Test
    fun missingDictionaryFailsLoudly() {
        RecordingClassLoader(missing = "TW_VARIANTS.txt").use { loader ->
            val converter = loader.loadClass("io.github.doggy8088.opencc.OpenCC")
                .getMethod("converter", String::class.java, String::class.java)
            val error = assertFailsWith<Exception> { converter.invoke(null, "cn", "tw") }.cause
            assertTrue(error is IllegalStateException && "opencc/dict/TW_VARIANTS.txt" in error.message!!, "$error")
        }
    }

    @Test
    fun converterCanBeSharedBetweenThreads() {
        val converter = OpenCC.converter("cn", "tw2")
        val text = "默认用户界面支持数据库和网络请求。".repeat(200)
        val expected = "預設使用者介面支援資料庫和網路請求。".repeat(200)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val results = pool.invokeAll(List(200) { Callable { converter.convert(text) } })
            assertTrue(results.all { it.get() == expected })
        } finally {
            pool.shutdown()
        }
    }

    /** 重新載入函式庫，並記錄它向 class loader 要了哪些字典。 */
    private class RecordingClassLoader(private val missing: String? = null) : URLClassLoader(
        System.getProperty("java.class.path").split(File.pathSeparator).map { File(it).toURI().toURL() }.toTypedArray(),
        getSystemClassLoader().parent,
    ) {
        val dictionaries = mutableListOf<String>()

        override fun getResourceAsStream(name: String): InputStream? {
            val file = name.removePrefix("io/github/doggy8088/opencc/dict/")
            if (file != name) dictionaries += file
            return if (file == missing) null else super.getResourceAsStream(name)
        }
    }
}
