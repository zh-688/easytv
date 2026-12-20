"""Shared measurement primitives for scripts/arch/*.sh.

Why a shared module: the master plan (§2.2.2, §4.8.3, §6.2) burned four rounds of
review on "same fact, three different numbers". Every口径 below is therefore
defined exactly once and consumed by all three scanners.

口径 (metric_counter = "regex-v1"), pinned by tests/verify against commit 91cdb8c:

  java_lines        `wc -l` semantics == count of b"\\n" (NOT splitlines()).
                    They differ by the number of files without a trailing newline.
  methods           line matches r'^\\s{0,8}(public|private|protected)[^;=]*\\('
                    Deliberately OVER-counts (anonymous-class methods, multi-line
                    declarations). Stability of口径 beats absolute accuracy (§R0-1).
  fields            r'^\\s{4}(private|protected|public)\\s+(?:static\\s+)?(?:final\\s+)?'
                    r'(?:volatile\\s+)?...\\s+(name)\\s*(?:=|;)'
                    Must be regex, not grep -c ';$' — grep misses multi-line init (228 vs 230).
  jaccard (L3)      strip each line, drop blanks, drop pure-comment lines
                    (//, *, /*), dedupe to a set, |A∩B| / |A∪B|.
  isLeanback        TWO numbers, never mixed:
                      raw      = grep -rn "isLeanback()"      -> plan §2.2.4 / §4 baseline (232)
                      callsite = raw minus declarations, comment-stripped body only
"""

import os
import re

# Source sets under app/src, in the order the plan reports them.
APP_SRC_SETS = (
    "main", "leanback", "mobile", "test", "testMobile", "testLeanback",
    "androidTest", "full", "debug",
)
# Extra Gradle modules carrying Java (settings.gradle).
EXTRA_MODULES = ("catvod", "quickjs", "chaquo")

# Directories never counted: generated output, VCS metadata, vendored binaries.
SKIP_DIRS = {"build", ".git", ".gradle", "third_party", "node_modules", ".idea"}

TV_PREFIX = "com/fongmi/android/tv/"
TEST_SETS = ("test", "testMobile", "testLeanback", "androidTest")
PROD_SETS = ("main", "leanback", "mobile")

# ADR-0080：生产源集口径。totals.java_files / totals.java_lines 只计量各模块的
# `<module>/src/main/java/`，不含 test / androidTest —— 加测试是好事，不该触发
# 债务门禁（旧的全树口径逼出了两条 2027 年到期的 approved-drift 永久豁免）。
# 用「模块前缀 + src/main/java」而不是只认 app，是因为已抽出 12 个模块
# （core/device/impl/update/gitcloud/tts/cache/catvod/quickjs/chaquo/exception），
# 它们的 src/main 同样是生产代码；只认 app 会让拆模块凭空「减少」行数。
# 变体源集（app/src/debug 267、app/src/full 493、chaquo/src/full 477，共 6 文件
# 1,237 行）不在此口径内，是 ADR-0080 记录的有意收窄：它们确实会打进特定构建，但
# 总量指标守的是「常驻生产代码规模」，变体代码随构建类型增减会让数字失真。
# ponytail: 上限是这 1,237 行变体代码不受总量门禁保护；若将来变体代码超过
# 2,000 行或出现坦克级文件，升级路径是把 `src/(main|debug|full)` 纳入并单独出一个
# `variant_java_lines` 指标，而不是把它们塞回全树口径。
MAIN_JAVA_RX = re.compile(r"^[^/]+/src/main/java/")

METHOD_RX = re.compile(r"^\s{0,8}(public|private|protected)[^;=]*\(")
FIELD_RX = re.compile(
    r"^\s{4}(private|protected|public)\s+(?:static\s+)?(?:final\s+)?"
    r"(?:volatile\s+)?[A-Za-z0-9_<>\[\],\. ?]+?\s+([A-Za-z0-9_]+)\s*(?:=|;)"
)
IMPORT_RX = re.compile(r"^import\s+(?:static\s+)?com\.fongmi\.android\.tv\.(\w+)")
# C11 判定口径。ADR-0038 修正：旧口径把 `Files.readString(` 单独当成源码文本锁，
# 而它只是「这个测试读了个文件」——实测 206 个类里 6 个读的是输出文件/JSON/markdown，
# 另有 67 个真正读 `.java` 源码的类没被算进去。
#
# 新口径要求**两件事同时成立**，这才是「把源码文本当作契约」的语义：
#   1. READ_CALL —— 存在一次读文件内容的调用
#   2. JAVA_SRC  —— 读的目标是 Java 源码（.java 字面量 / src/main 目录 /
#                   Path.of("com","fongmi",…) / 名字就说明读源码的 helper）
# 只用 1 会把 281 个「读了任意文件」的测试算进来；只用 2 会把断言常量名里含
# `.java` 的测试算进来。两者取交集实测 267 类 / 1,905 用例 / 54,782 行。
SOURCE_TEXT_READ_CALL_RX = re.compile(
    r"Files\.read\w*\(|Files\.newBufferedReader\(|Files\.lines\("
    r"|new\s+String\s*\(\s*Files"
    r"|\bstatic\s+String\s+read\("
    r"|readJava\(|readSourceFile\("
)
SOURCE_TEXT_JAVA_SRC_RX = re.compile(
    r"\.java\""                                  # ".../Foo.java"
    r"|\"src\"\s*,\s*\"main\"\s*,\s*\"java\""    # Path.of("src","main","java",...)
    r"|src[/\\]+main[/\\]+java\b"                # "src/main/java/..."
    r"|java[/\\]{1,2}[A-Za-z0-9_]+[/\\]"         # 拼接式 java 路径片段
    r"|\"com\"\s*,\s*\"fongmi\""                 # Path.of("com", "fongmi", ...)
    r"|MainJavaPath|readMainJava|readJava\(|readSourceFile\("
    r"|SourcePaths\.|sourcePath\("               # 本仓库测试里读源码的两个 helper
)
# ADR-0075：`src[/\\]+main\b` 分支把「读 src/main/**res** 下的 XML」也算成 Java 源码锁。
# 实测 15 个撞色/布局/文案测试（ThemeContractTest、TvFixedLightSurfaceContrastTest、
# HomeMenuDialogContrastTest 等）读的全是 res/ 下的资源，却被计进 source_text_locks。
# 语义上「把源码文本当契约」不成立——它们断言的是资源 XML，改口径后从集合移除。
# 收紧为要求路径里出现 `main/java`（或显式 .java / java 路径片段 / 读源码 helper）。
# 保留旧名字供未迁移的调用方使用；语义已改为「读调用 ∧ JAVA 目标」的合取判定。
SOURCE_TEXT_RX = SOURCE_TEXT_READ_CALL_RX
ISLEANBACK_RX = re.compile(r"isLeanback\(\)")
ISLEANBACK_DECL_RX = re.compile(r"\bboolean\s+isLeanback\s*\(\s*\)\s*\{")
SETTING_REF_RX = re.compile(r"^import com\.fongmi\.android\.tv\.setting\.Setting;|\bSetting\.[a-zA-Z]", re.M)
SETTING_MEMBER_RX = re.compile(r"\bSetting\.[a-zA-Z_]+")
SETTING_USE_RX = re.compile(r"\bSetting\.[a-zA-Z_]+\s*\(")
APP_GET_RX = re.compile(r"\bApp\.get\(\)")
PLAYER_MANAGER_RX = re.compile(r"\bPlayerManager\b")
HISTORY_RX = re.compile(r"\bHistory\b")
EVENTBUS_RX = re.compile(r"EventBus")
MPV_NS_PREFIX = "app/src/main/java/androidx/media3/mpvplayer"


def rel(root, path):
    """Repo-relative path with forward slashes (JSON-stable on Windows)."""
    return os.path.relpath(path, root).replace(os.sep, "/")


def walk_files(root, suffixes=(".java",)):
    for base, dirs, files in os.walk(root):
        dirs[:] = sorted(d for d in dirs if d not in SKIP_DIRS)
        for name in sorted(files):
            if name.endswith(suffixes):
                yield os.path.join(base, name)


def count_lines(path):
    """wc -l semantics: number of newline bytes, not number of logical lines."""
    with open(path, "rb") as handle:
        return handle.read().count(b"\n")


def read_text(path):
    with open(path, encoding="utf-8", errors="ignore") as handle:
        return handle.read()


def source_set(root, path):
    """Map a path to its Gradle source set / module bucket."""
    parts = rel(root, path).split("/")
    if len(parts) >= 3 and parts[0] == "app" and parts[1] == "src":
        return parts[2]
    if parts and parts[0] in EXTRA_MODULES:
        return parts[0]
    return "(other)"


def top_package(root, path):
    """Top-level package bucket inside com.fongmi.android.tv, else the namespace."""
    rel_path = rel(root, path)
    if rel_path.startswith(MPV_NS_PREFIX + "/"):
        return "androidx/media3/mpvplayer"
    idx = rel_path.find("/" + TV_PREFIX)
    if idx < 0:
        if rel_path.startswith(TV_PREFIX):
            rest = rel_path[len(TV_PREFIX):]
        else:
            return "(root)"
    else:
        rest = rel_path[idx + len(TV_PREFIX) + 1:]
    return rest.split("/")[0] if "/" in rest else "(root)"


def strip_comments(text):
    """Return text with // and /* */ comments removed, preserving line count.

    String and char literals are tracked, so a sequence like the one inside
    setType("*/*") is not mistaken for a block-comment opener. The previous version
    ignored literals, and that single bug swallowed every following line of the file -
    hiding real call sites from every tool built on this helper.
    """
    out = []
    i, n = 0, len(text)
    in_block = False
    while i < n:
        c = text[i]
        if in_block:
            if c == "*" and i + 1 < n and text[i + 1] == "/":
                in_block = False
                i += 2
                continue
            if c == "\n":
                out.append("\n")
            i += 1
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j < 0 else j
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "*":
            in_block = True
            i += 2
            continue
        if c == '"' or c == "'":
            quote = c
            out.append(c)
            i += 1
            while i < n:
                if text[i] == "\\" and i + 1 < n:
                    out.append(text[i:i + 2])
                    i += 2
                    continue
                out.append(text[i])
                if text[i] == quote:
                    i += 1
                    break
                i += 1
            continue
        out.append(c)
        i += 1
    return "".join(out)

def code_only(text):
    return strip_comments(text)


def jaccard_set(text):
    """L3 口径: strip, drop blanks, drop pure-comment lines, dedupe."""
    lines = set()
    for raw in text.splitlines():
        line = raw.strip()
        if not line:
            continue
        if line.startswith("//") or line.startswith("*") or line.startswith("/*"):
            continue
        lines.add(line)
    return lines


def jaccard(left, right):
    union = left | right
    return (len(left & right) / len(union)) if union else 1.0


def jaccard_bucket(value):
    if value >= 1.0 - 1e-12:
        return "1.000"
    if value >= 0.95:
        return "0.95-1.0"
    if value >= 0.90:
        return "0.90-0.95"
    if value >= 0.85:
        return "0.85-0.90"
    if value >= 0.70:
        return "0.70-0.85"
    if value >= 0.50:
        return "0.50-0.70"
    return "<0.50"


def is_test_set(name):
    return name in TEST_SETS


def is_prod_set(name):
    return name in PROD_SETS


def java_file_metrics(root):
    """Per-file structural metrics for every Java file in the tree."""
    rows = []
    for path in walk_files(root, (".java",)):
        text = read_text(path)
        lines = text.splitlines()
        rows.append({
            "path": rel(root, path),
            "set": source_set(root, path),
            "package": top_package(root, path),
            "lines": count_lines(path),
            "methods": sum(1 for line in lines if METHOD_RX.match(line)),
            "fields": sum(1 for line in lines if FIELD_RX.match(line)),
        })
    return rows


def flavor_dup_map(root):
    """Same-path Java files present in BOTH leanback and mobile source sets."""
    leanback = "app/src/leanback/java"
    mobile = "app/src/mobile/java"
    left, right = set(), set()
    for base, target in ((leanback, left), (mobile, right)):
        full = os.path.join(root, base)
        if not os.path.isdir(full):
            continue
        for path in walk_files(full, (".java",)):
            target.add(os.path.relpath(path, full).replace(os.sep, "/"))
    return leanback, mobile, sorted(left & right)


def main_overrides(root):
    """Flavor files that shadow a same-path file in main (must stay 0, plan §2.2.1)."""
    main = "app/src/main/java"
    main_set = set()
    full_main = os.path.join(root, main)
    if os.path.isdir(full_main):
        for path in walk_files(full_main, (".java",)):
            main_set.add(os.path.relpath(path, full_main).replace(os.sep, "/"))
    result = {}
    for flavor in ("leanback", "mobile"):
        base = os.path.join(root, "app/src", flavor, "java")
        hits = set()
        if os.path.isdir(base):
            for path in walk_files(base, (".java",)):
                name = os.path.relpath(path, base).replace(os.sep, "/")
                if name in main_set:
                    hits.add(name)
        result[flavor] = sorted(hits)
    return result
