//! 印出 `src/test/resources/rust-parity.tsv`，供 Kotlin 測試比對 opencc-rust 的實際行為。
//!
//! 由 `tools/sync_from_rust.py` 執行。語料只取自 opencc-kt 內已提交的檔案，兩邊都能重建。

use opencc_rust::{
    DictGroup, HtmlConverter, converter, custom_converter_from_string, locale, presets,
};
use sha2::{Digest, Sha256};
use std::collections::{BTreeSet, HashMap};
use std::fs;
use std::path::Path;

const RUST_MANIFEST: &str = include_str!("../../../../opencc-rust/Cargo.toml");
const DICT_DIR: &str = "src/main/resources/io/github/doggy8088/opencc/dict";

/// 字串格式的字典與輸入。Tab、LF、CR 寫成 `␉`、`␤`、`␍`，才能放進一行一筆的 TSV。
const DICTS: &[(&str, &str)] = &[
    // 有 Tab 就以第一個 Tab 分隔，來源可以包含空格
    ("a b␉c", "a b"),
    ("a␉b␉c", "a"),
    ("a␉ b", "a"),
    // 沒有 Tab 才用第一個空格
    ("a b c", "a"),
    ("a  b", "a"),
    // 只去掉整筆前後的空白，範圍是 Unicode White_Space
    (" ␉\u{85}\u{3000}a b\u{2028}␍␤a2 b2", "a a2"),
    ("\u{1c}a b\u{1c}", "\u{1c}a"),
    // |與 LF 都能分隔，CR 不行；空的與沒有分隔字元的詞條略過
    ("||␤␤a|a b|␤c d", "a c"),
    ("a b␍c d", "a c"),
    // 後面的詞條蓋過前面的
    ("a b|a c", "a"),
];

/// 兩邊都必須拒絕的 from 與 to，錯誤訊息也要相同。
const LOCALE_ERRORS: &[(&str, &str)] = &[
    ("", "cn"),
    ("cn", " \u{85}"),
    ("", "missing"),
    ("missing", ""),
    ("cn", "missing"),
    // 代碼要完全相同，只有 `t` 代表不轉換
    ("cn", " tw"),
    ("T", "tw"),
    ("none", "tw"),
];

/// HTML 案例都用字典 `hello HELLO`，語言標籤由 `zh` 改成 `zh-Hant`。
/// 輸入刻意避開 DEVELOPMENT.md 列出的刻意差異：標籤之間沒有純空白、屬性沒有前綴、註解兩側有空白。
const HTML: &[&str] = &[
    // lang：比對、改寫、空值繼承（空白不算空值）、巢狀切換、大小寫有別
    r#"<p lang="zh">hello</p>"#,
    r#"<p>hello</p>"#,
    r#"<p lang="ZH">hello</p>"#,
    r#"<div lang="zh"><p lang="">hello</p><p lang=" ">hello</p></div>"#,
    r#"<div lang="zh"><p lang="en">hello<b lang="zh">hello</b></p>hello</div>"#,
    r#"<div lang="en">hello<p lang="zh">hello</p></div>"#,
    // script、style：lang 先改寫才略過；不在轉換範圍內時仍會往下走
    r#"<div lang="zh"><script>hello</script><STYLE>hello</STYLE>hello</div>"#,
    r#"<div lang="en"><script lang="zh">hello<b>hello</b></script></div>"#,
    r#"<div lang="en"><script><b lang="zh">hello</b></script></div>"#,
    // meta、img、input
    r#"<div lang="zh"><META name="Description" content="hello" title="hello"/><meta name="keywords" content="hello"/><meta name="author" content="hello"/><meta content="hello"/><meta name="description"/></div>"#,
    // 大小寫只比對 ASCII：U+017F 不是 s，U+212A 不是 k
    "<div lang=\"zh\"><meta name=\"de\u{17f}cription\" content=\"hello\"/><meta name=\"\u{212a}eywords\" content=\"hello\"/><meta name=\"KEYWORDS\" content=\"hello\"/></div>",
    r#"<meta name="description" content="hello"/>"#,
    r#"<meta lang="zh" name="description" content="hello"/>"#,
    r#"<div lang="zh"><img alt="hello" title="hello"/><IMG alt="hello">hello</IMG><img/></div>"#,
    r#"<div lang="zh"><input type="BUTTON" value="hello"/><input type="submit" value="hello"/><input value="hello"/><input type="button"/></div>"#,
    // ignore-opencc：整個子樹連同 lang 都不動，以 Unicode White_Space 分隔
    r#"<div lang="zh">hello<p class="a ignore-opencc b">hello<b lang="zh">hello</b></p>hello</div>"#,
    r#"<div lang="zh" class="ignore-opencc"><p>hello</p></div>"#,
    "<div lang=\"zh\"><p class=\"a\u{3000}ignore-opencc\">hello</p><p class=\"ignore-opencc\u{85}b\">hello</p></div>",
    r#"<div lang="zh"><p class="ignore-opencc2">hello</p><p class="IGNORE-OPENCC">hello</p><p class="">hello</p></div>"#,
    // CDATA、註解與處理指示不轉換，也會切斷比對
    r#"<p lang="zh">hello<![CDATA[hello <x>]]>hello<!-- hello -->hello<?php hello ?>hello</p>"#,
    r#"<p lang="zh">hel<![CDATA[lo]]>|hel<!-- x -->lo|hel<?x y?>lo</p>"#,
    // 字元參照與實體不會切斷比對
    r#"<p lang="zh" title="a &amp; &lt; &gt; &quot; &#39; b">hel&#108;o &amp; &lt;b&gt; "c" 'd' &#xA0; &#x1F600;</p>"#,
    r#"<p lang="zh" title="a&#10;b&#13;c > d">a > b</p>"#,
    r#"<!DOCTYPE r [<!ENTITY e "ell">]><r lang="zh" title="h&e;o">h&e;o</r>"#,
    r#"<!DOCTYPE r [<!ENTITY e "hel<b>hello</b>lo">]><r lang="zh">&e;</r>"#,
    r#"<!DOCTYPE p [<!ENTITY nbsp "&#160;">]><p lang="zh" title="a&nbsp;b">hello&nbsp;hello</p>"#,
    r#"<!DOCTYPE p [<!ENTITY e "a😀b"><!ENTITY shop '𠮷野家'>]><p lang="zh" title="&e;">hello&e;&shop;</p>"#,
    // 註解與處理指示裡的 DOCTYPE 不算，DOCTYPE 的其他內容也沒有作用
    r#"<!--><!DOCTYPE x>--><?x <!DOCTYPE x> ?><!DOCTYPE p PUBLIC "x"><p lang="zh">hello</p>"#,
    r#"<!DOCTYPE p [<!-- ]> <!ENTITY e "x"> it's --><!ENTITY e "hello"><!ENTITY e "x">]><p lang="zh">&e;</p>"#,
    r#"<!DOCTYPE p [<!ELEMENT p ANY><!ATTLIST p lang NMTOKEN "zh" title CDATA "x"><!NOTATION n PUBLIC "x">]><p lang=" zh ">hello</p>"#,
    r#"<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"><html lang="zh">hello</html>"#,
    // 只寫回根元素
    r#"<?xml version="1.0" encoding="utf-8"?><!DOCTYPE html><!-- c --><html lang="zh"><p>hello</p></html><!-- after -->"#,
    r#"<?xml version="1.0" standalone="no"?><!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd"><html lang="zh">hello</html>"#,
    "\u{feff}<p lang=\"zh\">hello</p>",
    r#"  <p lang="zh">hello</p>"#,
    // 命名空間、空元素與屬性順序
    r#"<html xmlns="http://www.w3.org/1999/xhtml" lang="zh"><p>hello</p></html>"#,
    r#"<x:html xmlns:x="urn:x" lang="zh"><x:script>hello</x:script><x:img alt="hello"/>hello</x:html>"#,
    r#"<p lang="zh"><br/><span></span></p>"#,
    r#"<p z="1" lang="zh" a="2" m="3">hello</p>"#,
];

/// 兩邊都必須回報 XML 錯誤的輸入。
const HTML_ERRORS: &[&str] = &[
    "hello",
    "<a/>b",
    "<p><br></p>",
    r#"<p lang="zh" lang="zh">hello</p>"#,
    "\u{feff}\u{feff}<p/>",
    // 沒有宣告的實體：在文字或屬性裡，有或沒有外部 DTD
    "<p>a&nbsp;b</p>",
    r#"<p title="a&nbsp;b">hello</p>"#,
    r#"<!DOCTYPE html SYSTEM "about:legacy-compat"><p>a&nbsp;b</p>"#,
    r#"<!DOCTYPE html SYSTEM "about:legacy-compat"><p title="a&nbsp;b">hello</p>"#,
    r#"<!DOCTYPE p [<!ENTITY e "&e;">]><p>&e;</p>"#,
    // 寫錯的 XML 宣告
    r#" <?xml version="1.0"?><p/>"#,
    r#"<?xml version="1.0""#,
    "<?xml bad?><p/>",
    r#"<?xml version="1.0" standalone="maybe"?><p/>"#,
    r#"<?xml version="1.0" standalone="no" standalone="no"?><p/>"#,
    r#"<?xml version="1.0" standalone="no" encoding="UTF-8"?><p/>"#,
    r#"<?xml version="2.0"?><p/>"#,
    // JDK 的解析器接受任何編碼名稱，不會把這裡的 ?> 當成宣告的結尾
    r#"<?xml version="1.0" encoding="?><!--"?><!DOCTYPE p [<!ENTITY a "x"><!ENTITY e "&a;">]><p>&e;</p>"#,
];

fn main() {
    println!(
        "# opencc-rust {}；由 tools/sync_from_rust.py 產生，請勿手動修改",
        rust_version()
    );

    let white_space: Vec<String> = ('\0'..=char::MAX)
        .filter(|ch| ch.is_whitespace())
        .map(|ch| format!("{:04X}", ch as u32))
        .collect();
    println!("whitespace\t{}", white_space.join(" "));

    for (dict, input) in DICTS {
        let output = custom_converter_from_string(raw(dict)).convert(&raw(input));
        println!("dict\t{dict}\t{input}\t{}", visible(&output));
    }

    for (from, to) in LOCALE_ERRORS {
        let Err(error) = converter(from, to) else {
            panic!("opencc-rust 接受 {from:?} 與 {to:?}");
        };
        println!("locale-error\t{from}\t{to}\t{error}");
    }

    for (name, preset) in [
        ("full", presets::full::locale()),
        ("cn2t", presets::cn2t::locale()),
        ("t2cn", presets::t2cn::locale()),
    ] {
        let from = codes(preset.from(), &locale::from_map());
        let to = codes(preset.to(), &locale::to_map());
        println!("preset\t{name}\t{from}\t{to}");
    }

    // 地區取自 opencc-rust：它新增地區時這份資料會跟著變，Kotlin 測試就會失敗
    let mut locales = BTreeSet::from(["t"]);
    locales.extend(locale::from_map().into_keys());
    locales.extend(locale::to_map().into_keys());
    let corpus = corpus();
    for &from in &locales {
        for &to in &locales {
            let converter = converter(from, to).unwrap();
            let mut hash = Sha256::new();
            for text in &corpus {
                hash.update(converter.convert(text));
            }
            println!("route\t{from}\t{to}\t{:x}", hash.finalize());
        }
    }

    for input in HTML {
        println!("html\t{input}\t{}", convert_html(input).unwrap());
    }
    for input in HTML_ERRORS {
        let error = convert_html(input).expect_err(input);
        assert!(error.starts_with("XML error: "), "{error}");
        println!("html-error\t{input}");
    }
}

fn raw(text: &str) -> String {
    text.replace('␉', "\t")
        .replace('␤', "\n")
        .replace('␍', "\r")
}

fn visible(text: &str) -> String {
    text.replace('\t', "␉")
        .replace('\n', "␤")
        .replace('\r', "␍")
}

/// preset 支援的地區代碼。每個地區的字典都必須和 `all` 相同，所以比對代碼就夠了。
fn codes(
    preset: &HashMap<&'static str, DictGroup>,
    all: &HashMap<&'static str, DictGroup>,
) -> String {
    for (code, group) in preset {
        assert!(
            all.get(code) == Some(group),
            "preset 的 {code} 使用不同的字典"
        );
    }
    let codes: BTreeSet<_> = preset.keys().copied().collect();
    codes.into_iter().collect::<Vec<_>>().join(" ")
}

fn rust_version() -> &'static str {
    RUST_MANIFEST
        .lines()
        .find_map(|line| line.strip_prefix("version = \"")?.strip_suffix('"'))
        .expect("找不到 opencc-rust 的版本")
}

/// 每個字典資源檔（依檔名排序）與 taiwan-quality.tsv，各用兩次：原文一次，去掉換行、Tab 與空格一次。
/// 去掉分隔字元會讓相鄰的詞條黏在一起，用來測試跨詞界的最長匹配。
fn corpus() -> Vec<String> {
    let repo = Path::new(env!("CARGO_MANIFEST_DIR")).join("../..");
    let mut files: Vec<_> = fs::read_dir(repo.join(DICT_DIR))
        .unwrap()
        .map(|entry| entry.unwrap().path())
        .collect();
    files.sort();
    files.push(repo.join("src/test/resources/taiwan-quality.tsv"));

    files
        .iter()
        .flat_map(|file| {
            let text = fs::read_to_string(file).unwrap();
            let glued = text.replace(['\n', '\t', ' '], "");
            [text, glued]
        })
        .collect()
}

fn convert_html(input: &str) -> Result<String, String> {
    let converter = custom_converter_from_string("hello HELLO");
    let mut html = HtmlConverter::from_xml_str(converter, input, "zh", "zh-Hant")
        .map_err(|error| error.to_string())?;
    html.convert();
    html.to_xml_string().map_err(|error| error.to_string())
}
