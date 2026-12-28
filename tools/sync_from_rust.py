#!/usr/bin/env python3
"""從 opencc-rust 同步字典、驗收語料與 parity 資料。只用標準函式庫，另外需要 cargo。

    python3 tools/sync_from_rust.py             更新過期的檔案
    python3 tools/sync_from_rust.py --check     不寫入，列出過期的檔案並以 1 結束

兩種模式都先在暫存資料夾做出完整的預期結果，再與 repository 比對。
結束代碼：0 一致或已更新、1 有過期的檔案、2 來源格式有變或環境有問題，需要人處理。
"""

import argparse
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
DICT_DIR = Path("src/main/resources/io/github/doggy8088/opencc/dict")
QUALITY_TSV = Path("src/test/resources/taiwan-quality.tsv")
PARITY_TSV = Path("src/test/resources/rust-parity.tsv")
PARITY_TOOL = Path("tools/rust-parity")
PARITY_LOCK = PARITY_TOOL / "Cargo.lock"

# 這個檔案的常數只叫 CN、TW2、TW2G、TWP，資源檔名要加上前綴。其他檔案直接用常數名稱。
PREFIXES = {"taiwan_quality.rs": "TAIWAN_QUALITY_"}

# 任何常數宣告，用來找出 CONSTANT 看不懂的寫法。
DECLARATION = re.compile(r"^[ \t]*(?:pub(?:\([^)]*\))?[ \t]+)?(?:const|static)[ \t]+(\w+)", re.M)
# 看得懂的寫法只有兩種："\<換行>…"（內容不含跳脫）與原始字串 r#"…"#。
CONSTANT = re.compile(
    r'^(?:pub )?const (?P<name>\w+): &str = '
    r'(?:"\\\n(?P<plain>[^"\\]*)"|r(?P<hashes>#+)"(?P<raw>.*?)"(?P=hashes));$',
    re.M | re.S,
)


class SyncError(Exception):
    """來源格式有變或環境有問題。"""


def extract(rust_code: str, prefix: str = "") -> dict[str, str]:
    """抽出一個 Rust 原始檔的字典常數，傳回「資源名稱 → 內容」，內容一行一筆。"""
    constants = {}
    for match in CONSTANT.finditer(rust_code):
        name = prefix + match["name"]
        text = match["raw"] if match["plain"] is None else match["plain"]
        # Rust 會吃掉行尾反斜線後面的空白，所以第一筆不能以空白開頭。
        if match["plain"] is not None and text[:1].isspace():
            raise SyncError(f"{name} 的第一筆以空白開頭")
        # 資源檔一行一筆，Kotlin 逐行讀取時不再處理這兩個分隔字元。
        if "|" in text or "\r" in text:
            raise SyncError(f"{name} 含有 | 或 CR，不是一行一筆")
        constants[name] = "".join(f"{line}\n" for line in text.split("\n") if line)

    # 拿掉看得懂的常數之後，不應該還有任何宣告。
    if unknown := DECLARATION.findall(CONSTANT.sub("", rust_code)):
        raise SyncError(f"看不懂這些常數的寫法：{', '.join(unknown)}")
    return constants


def read_dictionaries(source: Path) -> dict[str, str]:
    dictionaries = {}
    for path in sorted((source / "src").rglob("*.rs")):
        try:
            found = extract(path.read_bytes().decode("utf-8"), PREFIXES.get(path.name, ""))
        except SyncError as error:
            raise SyncError(f"{path}：{error}") from None
        if duplicated := dictionaries.keys() & found.keys():
            raise SyncError(f"{path}：名稱重複：{', '.join(sorted(duplicated))}")
        dictionaries |= found
    return dictionaries


def run_parity_tool(stage: Path) -> bytes:
    try:
        return subprocess.run(
            ["cargo", "run", "--release", "--quiet"],
            cwd=stage / PARITY_TOOL,
            stdout=subprocess.PIPE,
            check=True,
        ).stdout
    except FileNotFoundError:
        raise SyncError("找不到 cargo，請先安裝 Rust") from None
    except subprocess.CalledProcessError as error:
        raise SyncError(f"tools/rust-parity 執行失敗（結束代碼 {error.returncode}）") from None


def build_expected(source: Path, workspace: Path) -> list[Path]:
    """在 workspace/opencc-kt 做出所有同步檔案，傳回它們的相對路徑。

    parity 工具以相對路徑引用 ../../../opencc-rust，所以把 --source 的內容也複製到 workspace。
    這樣不論 --source 指向哪裡，字典和 parity 都來自同一份原始碼，cargo 也不會動到 repository。
    """
    stage = workspace / "opencc-kt"
    expected = []
    for name, text in read_dictionaries(source).items():
        path = DICT_DIR / f"{name}.txt"
        (stage / path).parent.mkdir(parents=True, exist_ok=True)
        (stage / path).write_bytes(text.encode("utf-8"))
        expected.append(path)

    (stage / QUALITY_TSV).parent.mkdir(parents=True)
    shutil.copyfile(source / "tests/taiwan-quality.tsv", stage / QUALITY_TSV)

    shutil.copytree(source / "src", workspace / "opencc-rust/src")
    shutil.copyfile(source / "Cargo.toml", workspace / "opencc-rust/Cargo.toml")
    shutil.copytree(REPO / PARITY_TOOL, stage / PARITY_TOOL, ignore=shutil.ignore_patterns("target"))
    (stage / PARITY_TSV).write_bytes(run_parity_tool(stage))

    return expected + [QUALITY_TSV, PARITY_TSV, PARITY_LOCK]


def find_leftovers(expected: list[Path], repo: Path = REPO) -> list[Path]:
    """字典資料夾裡 Rust 已經沒有的檔案。"""
    present = {path.relative_to(repo) for path in (repo / DICT_DIR).iterdir()}
    return sorted(present - set(expected))


def is_stale(path: Path, stage: Path) -> bool:
    current = REPO / path
    return not current.is_file() or current.read_bytes() != (stage / path).read_bytes()


def sync(source: Path, check: bool) -> int:
    if not (source / "Cargo.toml").is_file():
        raise SyncError(f"找不到 opencc-rust：{source}")

    with tempfile.TemporaryDirectory(prefix="opencc-kt-sync-") as directory:
        workspace = Path(directory)
        stage = workspace / "opencc-kt"
        expected = build_expected(source, workspace)
        stale = [path for path in expected if is_stale(path, stage)]
        leftovers = find_leftovers(expected)

        if check:
            for path in stale:
                print(f"過期：{path}")
            for path in leftovers:
                print(f"多餘（opencc-rust 已經沒有）：{path}")
            if stale or leftovers:
                print("請執行 python3 tools/sync_from_rust.py 更新，再跑 ./gradlew build")
                return 1
            print(f"{len(expected)} 個檔案與 opencc-rust 一致")
            return 0

        if leftovers:
            raise SyncError(
                "opencc-rust 已經沒有這些字典，請連同 BuiltInDict 的常數一起移除："
                + ", ".join(str(path) for path in leftovers)
            )
        for path in stale:
            shutil.copyfile(stage / path, REPO / path)
            print(f"更新：{path}")
        print(f"{len(expected)} 個檔案，更新 {len(stale)} 個")
        return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="從 opencc-rust 同步字典、驗收語料與 parity 資料")
    parser.add_argument("--source", type=Path, default=REPO.parent / "opencc-rust", help="opencc-rust 的位置，預設是並排的 ../opencc-rust")
    parser.add_argument("--check", action="store_true", help="只檢查，不寫入")
    arguments = parser.parse_args()
    try:
        return sync(arguments.source.resolve(), arguments.check)
    except SyncError as error:
        print(f"錯誤：{error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
