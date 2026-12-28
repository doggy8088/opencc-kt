# opencc-kt

`opencc-kt` 是 [opencc-rust](https://github.com/doggy8088/opencc-rust) 的純 Kotlin/JVM 移植，可用於 JVM 與 Android。核心行為保留原實作的內建字典、locale preset、Trie 最長匹配與多階段轉換流程。字典與文字轉換結果和 opencc-rust 0.1.22 相同，由自動測試比對。

## 範例

除了安裝設定，本文件的 Kotlin 程式碼都收在 [`ReadmeTest.kt`](src/test/kotlin/readme/ReadmeTest.kt)，每次建置都會編譯、執行，並比對註解中的輸出。

## 功能

- 內建 `cn`、`hk`、`tw`、`tw2`、`tw2g`、`twp`、`jp` locale。
- 支援 `Full`、`Cn2t`、`T2cn` preset。
- 支援自訂字典與多個字典群組串接。
- Unicode code point 層級的 Trie 最長匹配。
- XML-compatible HTML 轉換與還原。
- 除了 Kotlin 標準函式庫，沒有其他執行期相依套件。
- MIT 授權，與原 C# OpenCC 專案相同。

## 支援平台

- JVM 8 以上。
- Android 7.0（API level 24）以上。使用 R8 時不需要另外寫 keep 規則。
- `HtmlConverter` 使用平台內建的 SAX 解析器，已在 JDK 8、21、27 與 Android 7.0、16 的模擬器上驗證。

## 新手上路

### 開發環境需求

- Kotlin 2.2 以上，或任何 Java 8 以上的專案
- Gradle，或其他可以使用 Maven repository 的建置工具

### 加入專案

套件放在本專案的 GitHub Pages，不在 Maven Central，所以要多加一個 repository：

```kotlin
repositories {
    mavenCentral()
    maven("https://doggy8088.github.io/opencc-kt/maven") {
        content { includeModule("io.github.doggy8088", "opencc-kt") }
    }
}

dependencies {
    implementation("io.github.doggy8088:opencc-kt:0.1.22")
}
```

Android 專案通常把 `repositories` 寫在 `settings.gradle.kts` 的 `dependencyResolutionManagement` 內。

### 第一個程式

```kotlin
import io.github.doggy8088.opencc.OpenCC

fun main() {
    val converter = OpenCC.converter("cn", "tw2")
    println(converter.convert("汉语")) // 漢語
}
```

建立轉換器時會讀取這條路線需要的字典，需要一點時間。請建立一次後重複使用，在 Android 上請在背景執行緒建立。建立好的轉換器不會再改變，可以在多個執行緒之間共用。

## Locale 與 preset

預設 `OpenCC.converter(from, to)` 使用 full preset：

| from/to | 說明 |
| --- | --- |
| `cn` | 中國大陸簡體 |
| `hk` | 香港繁體異體字 |
| `tw` | 台灣繁體，採用台灣常見的寫法（污染、潮濕、發布） |
| `tw2` | 台灣繁體常用詞，以軟體與技術文件為準 |
| `tw2g` | 台灣繁體常用詞，給法律、醫藥、新聞等一般文件使用 |
| `twp` | 台灣繁體含 IT、姓名與其他詞彙 |
| `jp` | 日本新字體/異體字 |
| `t` | passthrough，不載入該階段字典 |

`tw2` 與 `tw2g` 的差別在「程序、對象、支持、設置、實現、性能、類型」這類詞。它們在軟體文件是「程式、物件、支援、設定、實作、效能、型別」，在法律、醫藥與新聞的意思不同，臺灣也照原樣寫。`tw2` 以軟體文件為準；`tw2g` 預設保留，只轉換「应用程序、系统设置、数据库对象」這類明確的軟體用語：

| 輸入 | `tw2` | `tw2g` |
| --- | --- | --- |
| 依法设置专责机构，保护对象 | 依法設定專責機構，保護物件 | 依法設置專責機構，保護對象 |
| 应用程序的系统设置 | 應用程式的系統設定 | 應用程式的系統設定 |
| 软件、信息、网络 | 軟體、資訊、網路 | 軟體、資訊、網路 |

`tw2` 的「台／臺」規則：日常用語用「台」（台北、舞台、電視台），「颱」「檯」不變（颱風、櫃檯），正式名稱保留「臺」（國立臺灣大學、臺北市政府、新臺幣）。輸入寫成「台」的正式名稱也會統一成「臺」。tw2 轉回其他地區時不會把「台」改回「臺」，所以 `tw → tw2 → tw` 不保證能還原原文。

沒有提供 locale 或 locale 不存在時，會丟出 `OpenCCException` 的子類別 `MissingLocale` 或 `UnknownLocale`。

方向限定 preset：

```kotlin
import io.github.doggy8088.opencc.Presets

val cnToTw = Presets.Cn2t.converter("cn", "tw2")
val twToCn = Presets.T2cn.converter("tw", "cn")
println(cnToTw.convert("软件")) // 軟體
println(twToCn.convert("漢語")) // 汉语
```

## 自訂字典

字串格式與 C# 實作相同：每筆 `來源 目標`，筆與筆之間以 `|` 分隔。

```kotlin
val converter = OpenCC.customConverter("香蕉 banana|蘋果 apple|梨 pear")
println(converter.convert("香蕉 蘋果 梨")) // banana apple pear
```

來源包含空格時，改用 Tab 分隔來源與目標。也可以使用 `DictEntry`：

```kotlin
import io.github.doggy8088.opencc.DictEntry

val converter = OpenCC.customConverter(
    listOf(
        DictEntry("“", "「"),
        DictEntry("”", "」"),
    ),
)
println(converter.convert("“悟空道”")) // 「悟空道」
```

## 進階組合

`converterFactory` 會依序套用每個 `DictGroup`，等同先處理 `from` 群組，再處理 `to` 群組。

```kotlin
import io.github.doggy8088.opencc.DictGroup

val first = DictGroup.fromEntries(listOf(DictEntry("a", "b")))
val second = DictGroup.fromEntries(listOf(DictEntry("b", "c")))
val converter = OpenCC.converterFactory(listOf(first, second))
println(converter.convert("a")) // c
```

`concat` 可以在內建字典後面加上自己的詞條，來源相同時以後面的為準：

```kotlin
import io.github.doggy8088.opencc.Dict
import io.github.doggy8088.opencc.Locales

val custom = Dict.Raw("安卓 Android")
val converter = OpenCC.converterFactory(listOf(Locales.From.cn.concat(custom), Locales.To.tw))
println(converter.convert("安卓手机")) // Android手機
```

## XML-compatible HTML 轉換

與 C# 版本一樣，這裡處理的是可被 XML parser 解析的 HTML/XML。會轉換 lang 範圍內的文字節點、`meta[name=description|keywords]` 的 `content`、`img alt`、`input[type=button] value`，略過 `script`、`style` 與 `ignore-opencc` class。

```kotlin
import io.github.doggy8088.opencc.HtmlConverter

val converter = OpenCC.converter("hk", "cn")
val xml = "<html lang='zh-HK'><body><p lang='zh-HK'>漢語</p></body></html>"
val html = HtmlConverter(converter, xml, "zh-HK", "zh-CN")
html.convert()
println(html.toXmlString()) // <?xml version="1.0" encoding="UTF-8"?><html lang="zh-CN"><body><p lang="zh-CN">汉语</p></body></html>
html.restore()
```

XML 只認得 `&amp;`、`&lt;`、`&gt;`、`&quot;`、`&apos;` 五個具名實體。`&nbsp;` 這類 HTML 實體要先換成 `&#160;` 這樣的字元參照，或在 DOCTYPE 內宣告，否則會丟出 `OpenCCException.Xml`。宣告的值不能再引用這五個以外的實體，也不支援外部實體與參數實體。

為了安全，`HtmlConverter` 不會讀取任何外部檔案，元素最多 256 層，實體展開的長度也有上限。JDK 24 起，JDK 內建的解析器預設的上限更低，例如元素 100 層、每個元素 200 個屬性、引用實體 2,500 次。錯誤訊息會寫出上限的名稱，需要時以同名的系統屬性調整，例如 `-Djdk.xml.maxElementDepth=256`。

## 開發

```bash
./gradlew build
python3 tools/sync_from_rust.py --check
```

更多移植細節請見 `DEVELOPMENT.md`。

## License

MIT

轉換字典源自 [OpenCC](https://github.com/BYVoid/OpenCC)（Apache-2.0）並經過修改，授權見 [LICENSE-OPENCC.txt](https://github.com/doggy8088/opencc-kt/blob/main/LICENSE-OPENCC.txt)。

罕用字對照表取自 Unicode 的 Unihan 資料，授權見 [LICENSE-UNICODE.txt](https://github.com/doggy8088/opencc-kt/blob/main/LICENSE-UNICODE.txt)。

## 台灣詞彙品質改善

`tw2` / `tw2g` / `twp` 的共用詞彙規則、語境限制、測試結果與效能對照，請見 [台灣詞彙品質說明](https://github.com/doggy8088/opencc-rust/blob/main/quality/README.md)。
