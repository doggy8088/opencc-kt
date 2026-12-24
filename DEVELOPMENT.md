# 開發說明

## 架構

原始碼在 `src/main/kotlin/io/github/doggy8088/opencc/`：

1. `OpenCC.kt`：進入點 `OpenCC`、`Converter` 與錯誤型別。`Converter` 為每個字典群組建立一棵 `Trie`，再依序套用。
2. `Locales.kt`：每個地區用哪些字典，以及三個 preset。這裡只有字典的清單，建立它不會讀取任何檔案。
3. `Dict.kt`：字典與字典群組。`BuiltInDict` 列出內建字典，建立轉換器時才逐行讀進 `Trie`，不保留原文。
4. `Trie.kt`：以 Unicode code point 走訪，取最長匹配。
5. `HtmlConverter.kt`：決定哪些節點與屬性要轉換。`Xml.kt` 負責解析與寫回，`Prolog.kt` 在解析前簡化 XML 宣告與 DOCTYPE。

幾個不明顯的決定：

- **字典放在資源檔**：JVM 的 class 檔放不下 1 MB 的字串常數。路徑在程式裡寫死，因為 R8 可能把類別搬到別的套件，由類別或套件名稱推導的路徑會失效。
- **Trie 用一般的節點物件**：為了讓程式碼簡單。最大的 `Locales.From.cn` 在 JDK 21 上佔 12.7 MB，每秒約轉換 1 億字；攤平成開放定址雜湊表是 6.1 MB 與 1.6 億字，但要自己維護雜湊表。
- **用 SAX 而不是 DOM 解析**：JDK 的 DOM 會依名稱重新排序屬性。
- **解析前先簡化 XML 宣告與 DOCTYPE**：各平台的解析器處理 DTD 的方式不同，有的會默默遺失內容，有的會展開實體直到記憶體耗盡。所以只把 DOCTYPE 的名稱與簡單的內部實體交給解析器，其餘換成空格。`Prolog.kt` 不認得的內容一律要變成錯誤，不能讓解析器接受。
- **空白與大小寫**：Rust 的 `trim` 依 Unicode White_Space 判斷空白，`eq_ignore_ascii_case` 只比對 ASCII。Kotlin 的 `isWhitespace` 與 `equals(ignoreCase = true)` 範圍不同，所以改用 `WHITE_SPACE` 與 `asciiLowercase`。

## 與 opencc-rust 的對照

命名沿用 opencc-swift。

| opencc-rust | opencc-kt |
| --- | --- |
| `converter` | `OpenCC.converter(from, to)` |
| `converter_with_options` | `OpenCC.converter(options)` |
| `converter_builder` | `OpenCC.converterBuilder` |
| `converter_factory` | `OpenCC.converterFactory` |
| `custom_converter_from_string` | `OpenCC.customConverter(dict)` |
| `custom_converter_from_entries` | `OpenCC.customConverter(entries)` |
| `add_dict_group` | `OpenCC.dictGroup` |
| `Converter::new`、`convert` | `Converter(dictGroups)`、`convert` |
| `ConverterOptions`、`DictEntry` | 同名的 data class |
| `Dict::from_static`、`from_string` | `Dict.Raw` |
| `Dict::from_entries` | `Dict.Entries` |
| `DictGroup::new` | `DictGroup(dicts)` |
| `DictGroup::from_strings`、`from_entry_sets` | `DictGroup.fromStrings`、`fromEntries` |
| `DictGroup::concat`、`concat_group` | `concat(dict)`、`concat(dicts)` |
| `DictGroup::len`、`is_empty` | `size`、`isEmpty` |
| `Trie::new` | `Trie()` |
| `Trie::add_word`、`load_entries`、`load_dict_group`、`convert` | `addWord`、`loadEntries`、`loadDictGroup`、`convert` |
| `Trie::load_dict_str` | `loadDict` |
| `Dict::load_into`、`DictGroup::load_into` | `Trie.loadDictGroup` |
| `dict_data::*`、`taiwan_quality::*`、`TW_PHRASES_CUSTOM_EXTRA*` | `BuiltInDict` 與資源檔 |
| `LocalePreset`、`locale::preset` | `LocalePreset`、`OpenCC.preset` |
| `locale::from::*`、`locale::to::*` | `Locales.From`、`Locales.To` |
| `locale::from_map`、`locale::to_map` | `Locales.fromMap`、`Locales.toMap` |
| `presets::full`、`cn2t`、`t2cn` | `Presets.Full`、`Cn2t`、`T2cn` |
| `HtmlConverter::from_xml_str` | `HtmlConverter(converter, xml, fromLangTag, toLangTag)` |
| `HtmlConverter::convert`、`restore`、`to_xml_string` | `convert`、`restore`、`toXmlString` |
| `convert_element`、`has_ignore_class` | `HtmlConverter` 的私有方法 `convert` |
| `OpenCCError` | `OpenCCException` |

沒有移植的部分：

- `OpenCCError::NullDictionaryGroup`：Kotlin 的型別不接受 null，不會發生。
- `HtmlConverter::root`：公開它就要連帶公開 XML 節點的型別。

## 刻意差異

文字轉換沒有差異，不同的只有 `HtmlConverter`。

opencc-rust 使用的 `xmltree` 會遺失以下內容，這裡都保留：

- 只有空白的文字。
- 屬性的前綴，例如 `xlink:title` 與 `xml:lang`，以及屬性的順序。`xmlns` 屬性也留在原處，內層元素重複宣告時不會刪除。
- 屬性裡的 Tab 與文字裡的 CR。這裡寫成字元參照，重新解析後內容不變。

`xmltree` 去掉前綴後，`x:lang`、`x:class`、`x:alt` 等同 `lang`、`class`、`alt`，而且後寫的會蓋過先寫的。這裡只看沒有前綴的屬性，唯一的例外是 `xml:lang`：沒有 `lang` 時由它決定元素的語言。元素需要轉換時，等於來源標籤的 `lang` 與 `xml:lang` 都會改寫。

以下輸入 opencc-rust 會接受，這裡回報 `OpenCCException.Xml`：

- 根元素後面還有其他元素。
- 引用參數實體、外部實體，或值裡引用了其他實體的實體。XML 內建的五個除外。
- 實體展開後的總長度比輸入多出 100,000 字以上，或元素超過 256 層。
- 不符合 XML 規格的內容：屬性值裡的 `</`、`<!--` 或來自實體的 `<`、同一個元素重複的 `xmlns`、沒有名稱的處理指示、標籤不成對的實體，以及格式錯誤的 DOCTYPE。
- 含有 XML 1.0 第四版不允許的字元的名稱，例如表情符號與擴充區的漢字。
- XML 1.1 才能使用的控制字元參照，例如 `&#1;`。這裡一律當成 XML 1.0。

以下輸入只有這裡接受：

- 沒有宣告的命名空間前綴。這裡不檢查命名空間。
- opencc-rust 不支援的 `encoding`，例如 big5。輸入已經是字串，所以忽略 XML 宣告的 `encoding`。
- DOCTYPE 裡沒有作用的內容，例如寫錯的 `<!ENTITY a>`，或含有 `<` 的處理指示。解析前就會拿掉。

兩邊都接受、但輸出不同的輸入：

- 文字裡的 CRLF 與 CR 變成 LF，屬性值裡直接寫的換行與 Tab 變成空格。這是 XML 規格的要求。
- 屬性引用的實體裡如果有 `&lt;` 這樣的參照，這裡會展開，opencc-rust 會寫出 `&amp;lt;`。
- 處理指示的名稱與內容之間只留一個空格。註解則原樣保留，`xmltree` 會在兩側補上空格。

DOCTYPE 裡的外部 DTD 不會讀取，`ELEMENT`、`ATTLIST` 與 `NOTATION` 宣告沒有作用，這兩點與 opencc-rust 相同。

JVM 與 Android 的解析器不同，目前只知道錯誤的位置與說明會不一樣。例如 `<p>&nbsp;</p>`，JVM 回報 1:10，Android 回報 1:3。

## 與 opencc-rust 同步

opencc-rust 是字典與行為的唯一來源，不要直接修改下列檔案：

- `src/main/resources/io/github/doggy8088/opencc/dict/`：每個字典常數一個檔案，檔名就是常數名稱。
- `src/test/resources/taiwan-quality.tsv`：各語言版本共用的驗收語料。
- `src/test/resources/rust-parity.tsv`：opencc-rust 的實際輸出，由 `tools/rust-parity` 印出。內容包括每條 from/to 路線的 SHA-256、三個 preset 支援的地區、地區代碼的錯誤訊息、字串字典的案例、所有空白字元，以及 HTML 案例。第一行記錄對應的 opencc-rust 版本。

把 opencc-rust clone 到同一層資料夾，再執行：

```bash
python3 tools/sync_from_rust.py          # 更新過期的檔案
python3 tools/sync_from_rust.py --check  # 只檢查，不寫入
```

需要 Python 3.9 以上與 cargo。opencc-rust 放在別處時用 `--source` 指定。

更新之後執行 `./gradlew build`。下列情況測試會失敗，要手動處理：

- opencc-rust 新增或移除字典：修改 `BuiltInDict` 與 `Locales`。
- opencc-rust 改變規則、錯誤訊息、preset，或地區使用的字典與順序：修改對應的 Kotlin 程式碼。
- opencc-rust 的版本改變：修改 README 提到的版本。

工具看不懂新的 Rust 寫法時會直接報錯，不會略過。

## 發布

套件發布在 `gh-pages` 分支的 `maven/` 資料夾，由 GitHub Pages 提供下載。

1. 修改 `gradle.properties` 的 `version`、README 安裝範例的版號與 `CHANGELOG.md`。
2. 推送到 `main`。

`ci.yml` 的 `release` job 在測試通過後讀取版號。`v<版本>` tag 不存在時，它會：

1. 把套件發布到 `gh-pages` 的 `maven/` 並推送。已經存在的版本不會覆寫。
2. 建立 tag 與 GitHub Release，內容列出上一個 tag 之後的 commit。tag 指向建置套件的 commit，由 `gh-pages` 那次 commit 訊息的 `Source-Commit` 得知。

每次推送到 `main`，最後都會確認目前版本的 POM 可以下載。發布途中失敗時，重新執行 job 或推送新的 commit，都會從沒完成的地方繼續。

只有一種情況要由專案擁有者處理：套件已經推送到 `gh-pages`、tag 還沒建立，之後又改過 `.github/workflows/`。GitHub 不允許 `GITHUB_TOKEN` 為這樣的舊 commit 建立 tag，會回報 404 或 403。這時用自己的帳號執行，`<commit>` 是 `Source-Commit` 的值：

```bash
gh auth refresh --scopes workflow
gh release create v<版本> --target <commit> --generate-notes
```

已經發布的版本不能更換內容，要修正請發布新版本。

GitHub 的文件說明，`GITHUB_TOKEN` 推送的 commit 不會觸發 Pages 建置，所以 job 會另外要求一次。如果 Pages 已經啟用卻還是下載不到 POM，由專案擁有者手動要求建置：

```bash
gh api --method POST repos/doggy8088/opencc-kt/pages/builds
```

### 第一次發布

GitHub Pages 要由專案擁有者啟用，workflow 的 `GITHUB_TOKEN` 沒有權限。`release` job 建立 `gh-pages` 分支之後，執行一次：

```bash
gh api --method POST repos/doggy8088/opencc-kt/pages -f 'source[branch]=gh-pages' -f 'source[path]=/'
```

也可以在 Settings → Pages 選擇 `gh-pages` 分支的根目錄。`release` job 如果已經因為等不到 POM 而失敗，啟用之後重新執行即可。

### 在本機檢查發布內容

```bash
./gradlew publish -PmavenRepoDir=/tmp/opencc-kt-maven
```

沒有指定 `mavenRepoDir` 時，會寫到 `build/maven-repo`。

## 本機與 CI 驗證分工

- 啟用本機 pre-commit hook（每個 clone 設定一次）：`git config core.hooksPath .githooks`
- 分工原則：本機負責快速檢查，CI 負責完整測試與「乾淨環境」驗證。
- 本機 hook：`git diff --cached --check`；旁邊有 opencc-rust 時加跑 `sync_from_rust.py --check`，單獨 clone 自動略過。
- CI：`ci.yml` 以 JDK 21 跑 `./gradlew build` 與同步工具的測試。`dict-sync.yml` 每週與 opencc-rust 的 `main` 比對，不一致時開 issue。`version-bump-check.yml` 提醒 PR 改了函式庫卻沒有改版號。

本機請用 JDK 21 建置，與 CI 相同。自動測試不包含 Android 與 R8。Android 的 XML 解析器與 JDK 不同，修改 `Xml.kt` 或 `Prolog.kt` 之後要另外在 Android 上驗證。
