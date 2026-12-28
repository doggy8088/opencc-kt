package io.github.doggy8088.opencc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 移植自 opencc-rust 的 `tests/opencc_tests.rs`；HTML 的部分在 [HtmlConverterTest]。 */
class OpenCCTest {
    @Test
    fun trieUsesLongestMatch() {
        val trie = Trie()
        trie.addWord("ab", "X")
        trie.addWord("a", "Y")

        assertEquals("XcY", trie.convert("abca"))
    }

    @Test
    fun trieLoadsPipeSeparatedDictionaryAndSkipsMalformedLines() {
        val trie = Trie()
        trie.loadDict("a b|invalid|c d|Web 平台庫\tWeb 平台函式庫")

        assertEquals("b", trie.convert("a"))
        assertEquals("d", trie.convert("c"))
        assertEquals("Web 平台函式庫", trie.convert("Web 平台庫"))
        assertEquals("x", trie.convert("x"))
    }

    @Test
    fun converterFactoryConvertsSequentially() {
        val group1 = DictGroup.fromEntries(listOf(DictEntry("a", "b")))
        val group2 = DictGroup.fromEntries(listOf(DictEntry("b", "c")))

        assertEquals("c", OpenCC.converterFactory(listOf(group1, group2)).convert("a"))
    }

    @Test
    fun builtInConverterConvertsCnToTw2() = assertConverts("cn", "tw2", "汉语" to "漢語")

    @Test
    fun builtInConverterConvertsPreferredTaiwanTermsToTw2() = assertConverts(
        "cn",
        "tw2",
        "视频" to "影片",
        "音频" to "音訊",
        "软件" to "軟體",
        "硬件" to "硬體",
        "程序" to "程式",
        "进程" to "行程",
        "进程间通信" to "行程間通訊",
        "线程" to "執行緒",
        "数据" to "資料",
        "数据库" to "資料庫",
        "电子邮件" to "電子郵件",
        "网络" to "網路",
        "网络服务" to "網路服務",
        "应用程序网关" to "應用程式閘道",
        "镜像文件" to "映像檔",
        "保存更改" to "儲存變更",
        "信息" to "資訊",
        "质量" to "質量",
        "用户" to "使用者",
        "默认" to "預設",
        "创建" to "建立",
        "实现" to "實作",
        "运行" to "執行",
        "发布" to "發布",
        "屏幕" to "螢幕",
        "界面" to "介面",
        "文档" to "文件",
        "操作系统" to "作業系統",
        "剑指" to "針對",
        "痛点" to "痛點",
        "硬伤" to "罩門",
    )

    @Test
    fun builtInConverterHandlesCnToTw2EdgeCases() = assertConverts(
        "cn",
        "tw2",
        "数据结构数据库" to "資料結構資料庫",
        "命令行工具" to "命令列工具",
        "响应式编程响应头" to "響應式程式設計回應標頭",
        "Web 平台库" to "Web 平台函式庫",
        "for 循环和while 循环" to "for 迴圈和while 迴圈",
        "「类」" to "「類別」",
        "类。" to "類別。",
        "“数据库”, “网络请求”" to "“資料庫”, “網路請求”",
        "项目设置：默认值" to "專案設定：預設值",
        "软件发布" to "軟體發布",
        "发布响应式编程教程" to "發布響應式程式設計教學課程",
        "发布数据库迁移脚本" to "發布資料庫遷移指令碼",
        "文件名和文件系统" to "檔名和檔案系統",
        "文件描述符和函数调用" to "檔案描述子和函式呼叫",
        "渲染管线和内存分配" to "算繪管線和記憶體配置",
        "网络栈和网络适配器" to "網路堆疊和網路介面卡",
        "爆发" to "爆發",
        "千钧一发" to "千鈞一髮",
        "一触即发" to "一觸即發",
        "百发百中" to "百發百中",
        "爆发发布" to "爆發發布",
    )

    @Test
    fun builtInConverterKeepsCnToTw2ProjectItemContexts() = assertConverts(
        "cn",
        "tw2",
        "项目" to "項目",
        "清单项目" to "清單項目",
        "每个项目" to "每個項目",
    )

    @Test
    fun builtInConverterConvertsCnToTw2ProjectCompounds() = assertConverts(
        "cn",
        "tw2",
        "项目文件夹" to "專案資料夾",
        "项目的" to "項目的",
        "项目目录" to "專案目錄",
        "项目管理" to "項目管理",
        "项目设置" to "專案設定",
    )

    @Test
    fun builtInConverterHandlesCnToTw2MixedPunctuationAndUnicodeEdges() = assertConverts(
        "cn",
        "tw2",
        "控制台打印日志" to "輸出到 Console記錄",
        "元数据 API" to "中繼資料 API",
        "类（ Class ）加载器" to "類別（ Class ）載入器",
        "（视频）" to "（影片）",
        "数据库🚀网络请求" to "資料庫🚀網路請求",
    )

    @Test
    fun builtInConverterHandlesCnToTw2RegionalOrthographyAndSentenceEdges() = assertConverts(
        "cn",
        "tw2",
        "台湾台球桌" to "台灣撞球桌",
        "折叠粘土" to "折疊黏土",
        "默认用户界面支持数据库和网络请求。" to "預設使用者介面支援資料庫和網路請求。",
        "命令行工具加载配置文件。" to "命令列工具載入設定檔。",
        "创建软件项目目录和项目设置。" to "建立軟體專案目錄和專案設定。",
        "调试器显示调用堆栈和断点。" to "偵錯工具顯示呼叫堆疊和中斷點。",
        "响应式编程教程包含缓存策略。" to "響應式程式設計教學課程包含快取策略。",
    )

    @Test
    fun builtInConverterDocumentsCnToTw2ReleasePublishCurrentBehavior() = assertConverts(
        "cn",
        "tw2",
        "发布公告" to "發布公告",
        "发布新版本" to "發布新版本",
    )

    @Test
    fun builtInConverterUsesPingTaiNotPingTaiInTw2() {
        assertConverts(
            "cn",
            "tw2",
            // bare 平台 (simplified) → 平台 (tw2), never 平臺
            "平台" to "平台",
            // common platform compounds
            "跨平台" to "跨平台",
            "软件平台" to "軟體平台",
            "作业平台" to "作業平台",
            // library compounds still expand 庫→函式庫
            "Web 平台库" to "Web 平台函式庫",
            "全平台库列表" to "全平台函式庫列表",
            "原生平台库" to "原生平台函式庫",
        )
        // tw2 → cn reverse: 平台 maps back to 平台
        assertConverts(
            "tw2",
            "cn",
            "跨平台" to "跨平台",
            "軟體平台" to "软件平台",
        )
    }

    @Test
    fun builtInConverterUsesTaiExceptOfficialNamesInTw2() = assertConverts(
        "cn",
        "tw2",
        // 日常用語用「台」
        "台北" to "台北",
        "台湾" to "台灣",
        "台中" to "台中",
        "台阶" to "台階",
        "电视台" to "電視台",
        "舞台" to "舞台",
        "后台" to "後台",
        "台积电" to "台積電",
        // 「颱」「檯」不受影響
        "台风" to "颱風",
        "柜台" to "櫃檯",
        "吧台" to "吧檯",
        "台灯" to "檯燈",
        // 正式名稱保留「臺」
        "国立台湾大学" to "國立臺灣大學",
        "台北市政府" to "臺北市政府",
        "新台币" to "新臺幣",
        "台湾银行" to "臺灣銀行",
        "台湾台北地方法院" to "臺灣臺北地方法院",
        "我在台北市政府上班" to "我在臺北市政府上班",
    )

    @Test
    fun builtInConverterNormalizesTaiInTw2OfficialNames() {
        assertConverts("tw", "tw2", "臺北" to "台北")
        assertConverts("tw", "tw2", "國立臺灣大學" to "國立臺灣大學")
        // 寫成「台」的正式名稱統一成「臺」
        assertConverts("tw2", "tw2", "台北市政府" to "臺北市政府")
        assertConverts("tw2", "tw2", "新台幣" to "新臺幣")
        assertConverts("tw2", "tw2", "台灣臺北地方法院" to "臺灣臺北地方法院")
        assertConverts("tw2", "cn", "國立臺灣大學" to "国立台湾大学")
        assertConverts("tw2", "cn", "台北" to "台北")
    }

    @Test
    fun builtInConverterConvertsTwToCn() = assertConverts("tw", "cn", "漢語" to "汉语")

    @Test
    fun builtInConverterConvertsTw2TechnicalPhrasesToCn() = assertConverts(
        "tw2",
        "cn",
        "檔名和檔案系統" to "文件名和文件系统",
        "檔案描述子和函式呼叫" to "文件描述符和函数调用",
        "算繪管線和記憶體配置" to "渲染管线和内存分配",
        "網路堆疊和網路介面卡" to "网络栈和网络适配器",
        "LLM 模型" to "LLM 模型",
        "單體應用" to "单体应用",
    )

    @Test
    fun builtInConverterHandlesTw2ToCnProjectTerms() = assertConverts(
        "tw2",
        "cn",
        "專案" to "专案",
        "專案資料夾" to "项目文件夹",
        "專案的" to "项目的",
        "專案目錄" to "项目目录",
        "專案管理" to "项目管理",
        "專案設定" to "项目设置",
    )

    @Test
    fun customConvertersConvertEntriesAndRawDictionary() {
        val raw = OpenCC.customConverter("香蕉 banana|蘋果 apple|梨 pear")
        val entries = OpenCC.customConverter(listOf(DictEntry("banana", "香蕉"), DictEntry("apple", "蘋果")))

        assertEquals("banana apple pear", raw.convert("香蕉 蘋果 梨"))
        assertEquals("香蕉 蘋果", entries.convert("banana apple"))
    }

    @Test
    fun converterReportsMissingAndUnknownLocales() {
        val missing = assertFailsWith<OpenCCException.MissingLocale> { OpenCC.converter("", "cn") }
        assertEquals("from", missing.kind)
        assertEquals("Please provide the `from` option", missing.message)

        val unknown = assertFailsWith<OpenCCException.UnknownLocale> { OpenCC.converter("missing", "cn") }
        assertEquals("from" to "missing", unknown.kind to unknown.locale)
        assertEquals("Unknown locale `missing` for `from` option", unknown.message)

        assertEquals("from", assertFailsWith<OpenCCException.MissingLocale> { OpenCC.converter(ConverterOptions()) }.kind)
    }

    @Test
    fun presetsRestrictSupportedDirections() {
        Presets.Cn2t.converter("cn", "tw2")
        assertFailsWith<OpenCCException.UnknownLocale> { Presets.Cn2t.converter("tw", "cn") }
        Presets.T2cn.converter("tw2", "cn")
        assertFailsWith<OpenCCException.UnknownLocale> { Presets.T2cn.converter("cn", "tw") }
    }

    private fun assertConverts(from: String, to: String, vararg cases: Pair<String, String>) {
        val converter = OpenCC.converter(from, to)
        for ((source, expected) in cases) assertEquals(expected, converter.convert(source), "$from→$to: $source")
    }
}
