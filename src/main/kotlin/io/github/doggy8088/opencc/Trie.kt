package io.github.doggy8088.opencc

/**
 * 以 Unicode code point 走訪、取最長匹配的字典樹。
 *
 * 載入詞條的方法會修改內容，載入完成前不要讓其他執行緒使用。
 */
public class Trie {
    private class Node {
        var children: HashMap<Int, Node>? = null
        var value: String? = null
    }

    private val root = Node()

    /** 加入一筆詞條；[source] 已存在時換成新的 [target]。 */
    public fun addWord(source: String, target: String) {
        var node = root
        var index = 0
        while (index < source.length) {
            val codePoint = source.codePointAt(index)
            // 大多數節點沒有或只有少數子節點，所以用到才配置，而且從小容量開始。
            val children = node.children ?: HashMap<Int, Node>(4).also { node.children = it }
            node = children.getOrPut(codePoint) { Node() }
            index += Character.charCount(codePoint)
        }
        node.value = target
    }

    /** 載入字串格式的字典，格式見 [Dict.Raw]。 */
    public fun loadDict(dict: String) {
        dict.splitToSequence('|', '\n').forEach(::addLine)
    }

    /** 載入詞條清單。 */
    public fun loadEntries(entries: List<DictEntry>) {
        for (entry in entries) addWord(entry.source, entry.target)
    }

    /** 依序載入群組內的每本字典。 */
    public fun loadDictGroup(group: DictGroup) {
        for (dict in group.dicts) {
            when (dict) {
                is Dict.Raw -> loadDict(dict.data)
                is Dict.Entries -> loadEntries(dict.entries)
                is BuiltInDict -> dict.forEachLine(::addLine)
            }
        }
    }

    /** 從左到右把每個位置的最長匹配換成目標，其餘文字原樣保留，包括不成對的 surrogate。 */
    public fun convert(input: String): String {
        val output = StringBuilder(input.length)
        var start = 0
        while (start < input.length) {
            var node = root
            var cursor = start
            var match: String? = null
            var matchEnd = start
            while (cursor < input.length) {
                val codePoint = input.codePointAt(cursor)
                node = node.children?.get(codePoint) ?: break
                cursor += Character.charCount(codePoint)
                node.value?.let {
                    match = it
                    matchEnd = cursor
                }
            }
            if (match != null) {
                output.append(match)
                start = matchEnd
            } else {
                val codePoint = input.codePointAt(start)
                output.appendCodePoint(codePoint)
                start += Character.charCount(codePoint)
            }
        }
        return output.toString()
    }

    private fun addLine(rawLine: String) {
        val line = rawLine.trim(*WHITE_SPACE)
        val tab = line.indexOf('\t')
        val separator = if (tab >= 0) tab else line.indexOf(' ')
        if (separator >= 0) addWord(line.substring(0, separator), line.substring(separator + 1))
    }
}

/**
 * Unicode White_Space 屬性的所有字元，也就是 Rust 的 `trim` 與 `split_whitespace` 認定的空白。
 *
 * Kotlin 的 `isWhitespace` 多了 U+001C 到 U+001F、少了 U+0085，不能直接用。
 */
internal val WHITE_SPACE: CharArray =
    ("\t\n\u000B\u000C\r \u0085\u00A0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200A" +
        "\u2028\u2029\u202F\u205F\u3000").toCharArray()
