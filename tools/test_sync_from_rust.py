"""sync_from_rust.py 的安全檢查：看不懂的來源一律要報錯，不能默默漏掉字典。

    python3 -m unittest discover -s tools
"""

import tempfile
import unittest
from pathlib import Path

from sync_from_rust import DICT_DIR, SyncError, extract, find_leftovers


class ExtractTest(unittest.TestCase):
    def test_reads_both_literal_forms(self):
        code = (
            '//! 說明\n'
            'pub const A_1: &str = "\\\n萬 万\n里 里\n";\n'
            'const B: &str = r####"\nWeb 平台庫\tWeb "平台"\\函式庫\n"####;\n'
        )
        self.assertEqual(
            {"X_A_1": "萬 万\n里 里\n", "X_B": 'Web 平台庫\tWeb "平台"\\函式庫\n'},
            extract(code, "X_"),
        )

    def test_keeps_order_and_duplicates(self):
        self.assertEqual({"A": "b 2\na 1\nb 3\n"}, extract('const A: &str = "\\\nb 2\na 1\nb 3\n";'))

    def test_entries_may_look_like_declarations(self):
        self.assertEqual({"A": "static 靜態\nconst 常數\n"}, extract('const A: &str = "\\\nstatic 靜態\nconst 常數\n";'))

    def test_only_line_feed_separates_entries(self):
        self.assertEqual({"A": "a \u0085\u2028\n"}, extract('const A: &str = "\\\na \u0085\u2028\n";'))

    def test_rejects_what_it_does_not_understand(self):
        for code in (
            # 跳脫
            'const A: &str = "\\\na\\tb\n";',
            'const A: &str = "\\\na \\u{4e07}\n";',
            'const A: &str = "\\\na \\"\n";',
            # 其他寫法
            'const A: &str = "a b";',
            'const A: &str = include_str!("a.txt");',
            "const A: &'static str = \"\\\na b\n\";",
            'pub(crate) const A: &str = "\\\na b\n";',
            'static A: &str = "\\\na b\n";',
            'mod inner {\n    const A: &str = "\\\na b\n";\n}',
            # 看得懂的旁邊有看不懂的
            'const A: &str = "\\\na b\n";\nconst B: &str = concat!("a b");',
            # 不是一行一筆
            'const A: &str = "\\\na b|c d\n";',
            'const A: &str = "\\\na b\r\nc d\n";',
            # Rust 會吃掉反斜線換行後面的空白
            'const A: &str = "\\\n  a b\n";',
        ):
            with self.subTest(code), self.assertRaises(SyncError):
                extract(code)


class LeftoversTest(unittest.TestCase):
    def test_reports_files_rust_no_longer_has(self):
        with tempfile.TemporaryDirectory() as directory:
            repo = Path(directory)
            (repo / DICT_DIR).mkdir(parents=True)
            for name in ("A.txt", "OLD.txt"):
                (repo / DICT_DIR / name).write_text("a b\n")
            self.assertEqual([DICT_DIR / "OLD.txt"], find_leftovers([DICT_DIR / "A.txt"], repo))


if __name__ == "__main__":
    unittest.main()
