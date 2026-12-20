#!/usr/bin/env bash
# test-gate.sh — 单元测试门禁：把"失败 20 条能不能接受"从人眼判断变成机器判定。
#
# 契约（主方案 §6.9 / baseline README「21 条既有失败」）：
#   passed >= passed_floor  AND  当前失败集合 ⊆ known_failures
# 只满足前者不够：新增失败会被既有失败掩盖。
#
#   bash scripts/arch/test-gate.sh                 # 默认真的跑 Gradle 再判定（慢但可信）
#   bash scripts/arch/test-gate.sh --no-run        # 只读已有 XML，但会校验结果是否陈旧
#
# 4.6-c6 之后只有一个变体：testArm64_v8aDebugUnitTest。mode 维度删除后
# testMobile*/testLeanback* 任务不再存在，--variant/--record-leanback 一并移除。
#
# 为什么默认 --run：门禁曾经只读 app/build/test-results 里的 XML，于是
#   ① 单独跑过一个测试类后，它把那一个类当成整个套件（打印过 "passed 5 < floor 6202"）；
#   ② 源码改了但没重跑时，它仍然报绿。
# 现在默认自己跑；--no-run 只读结果时会先比 mtime，源码比 XML 新就判红（rc=3）。
#
# Exit: 0 通过, 1 回归, 2 用法/环境, 3 缺少/陈旧测试结果或解析失败。
set -uo pipefail

repo_root="$(git rev-parse --show-toplevel 2>/dev/null)" || { echo "ERROR: not in a Git worktree" >&2; exit 2; }
cd "$repo_root"

BASELINE_DIR="docs/refactoring/baseline"
RUN=1
while [[ $# -gt 0 ]]; do
  case "$1" in
    --run) RUN=1; shift ;;
    --no-run|--read-only) RUN=0; shift ;;
    --baseline) BASELINE_DIR="${2:-}"; shift 2 ;;
    -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
    *) echo "ERROR: unknown argument: $1" >&2; exit 2 ;;
  esac
done

if [[ $RUN -eq 1 ]]; then
  echo "==> 运行单测：:app:testArm64_v8aDebugUnitTest（可能数分钟）"
  # 单测有既有失败时 Gradle 会非零退出，这里不看退出码，判定交给下面的脚本。
  bash gradlew :app:testArm64_v8aDebugUnitTest || true
fi

PY=""
for candidate in python python3 py; do
  if command -v "$candidate" >/dev/null 2>&1 && "$candidate" -c 'import sys' >/dev/null 2>&1; then
    PY="$candidate"; break
  fi
done
[[ -n "$PY" ]] || { echo "ERROR: no working Python (tried python, python3, py)" >&2; exit 2; }

# 同 guard.sh：不导出的话 Python 里的 subprocess(["bash", ...]) 会命中 WSL 的 bash。
export BASH

"$PY" - "$BASELINE_DIR" <<'PYEOF'
import glob
import json
import os
import sys
import time
import xml.etree.ElementTree as ET

baseline_dir = sys.argv[1]

with open(os.path.join(baseline_dir, "debt-baseline.json"), encoding="utf-8") as handle:
    debt = json.load(handle)
tests = debt["tests"]
known = {(row["class"], row["test"]) for row in tests["known_failures"]}
# ADR-0023：单变体基线。c6 之后 tests.baseline 本身就是 testArm64_v8aDebugUnitTest 的实测值，
# passed_floor 等于实测通过数，不再有 baseline_leanback 之类的旁支。
single = tests["baseline"]
floor = int(single["passed_floor"])

VARIANT = "arm64_v8a"
RESULTS_DIR = "testArm64_v8aDebugUnitTest"


def collect(results_name):
    results = os.path.join("app", "build", "test-results", results_name)
    if not os.path.isdir(results):
        return None
    total = failed = skipped = errors = 0
    failures = set()
    for path in glob.glob(os.path.join(results, "TEST-*.xml")):
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError as exc:
            print("ERROR: cannot parse %s: %s" % (path, exc), file=sys.stderr)
            sys.exit(3)
        for case in root.iter("testcase"):
            total += 1
            status = "passed"
            if case.find("skipped") is not None:
                status = "skipped"
            elif case.find("failure") is not None:
                status = "failed"
            elif case.find("error") is not None:
                status = "error"
            if status == "skipped":
                skipped += 1
            elif status == "failed":
                failed += 1
                failures.add((case.get("classname", "").split(".")[-1], case.get("name", "")))
            elif status == "error":
                errors += 1
                failures.add((case.get("classname", "").split(".")[-1], case.get("name", "")))
    passed = total - failed - errors - skipped
    return {"total": total, "failed": failed, "errors": errors, "skipped": skipped,
            "passed": passed, "failures": failures, "dir": results}


# 源码树里最新的 .java mtime：任何比测试 XML 新的源码都说明结果不可信。
def newest_source_mtime():
    newest = 0
    for base in ("app/src", "catvod/src", "quickjs/src", "chaquo/src"):
        for dirpath, _dirnames, filenames in os.walk(base):
            for name in filenames:
                if not name.endswith(".java"):
                    continue
                try:
                    newest = max(newest, os.path.getmtime(os.path.join(dirpath, name)))
                except OSError:
                    pass
    return newest


def newest_result_mtime(results_dir):
    stamps = []
    for path in glob.glob(os.path.join(results_dir, "TEST-*.xml")):
        try:
            stamps.append(os.path.getmtime(path))
        except OSError:
            pass
    return max(stamps) if stamps else 0


# 单类 --tests 运行会留下很小的结果集。用结果里的类数做一次粗校验：
# 整个 mobile 套件涉及数百个类，只有个位数说明是过滤运行过的残留。
MIN_CLASSES = 50


def count_result_classes(results_dir):
    classes = set()
    for path in glob.glob(os.path.join(results_dir, "TEST-*.xml")):
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError:
            continue
        for case in root.iter("testcase"):
            classes.add(case.get("classname", ""))
    return len(classes)


problems = []
source_mtime = newest_source_mtime()
got = collect(RESULTS_DIR)
if got is None:
    problems.append("没有测试结果（先跑 bash scripts/arch/test-gate.sh）")
else:
    # ---- 结果可信性校验（这是本门禁曾经连续误报绿的原因）----
    result_mtime = newest_result_mtime(got["dir"])
    if result_mtime and source_mtime > result_mtime:
        problems.append("测试结果比源码旧（源码 %s > 结果 %s）——结果不可信，请重跑"
                        % (time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(source_mtime)),
                           time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(result_mtime))))
    classes = count_result_classes(got["dir"])
    if classes < MIN_CLASSES:
        problems.append("结果只覆盖 %d 个测试类（< %d），疑似被 --tests 过滤过的残留"
                        % (classes, MIN_CLASSES))

    new = sorted(got["failures"] - known)
    print("[%s] tests=%d failed=%d errors=%d skipped=%d passed=%d classes=%d"
          % (VARIANT, got["total"], got["failed"], got["errors"], got["skipped"],
             got["passed"], classes))
    if got["passed"] < floor:
        problems.append("passed %d < floor %d" % (got["passed"], floor))
    if new:
        problems.append("%d failure(s) outside known_failures" % len(new))
        for cls, test in new[:8]:
            print("    NEW FAILURE %s::%s" % (cls, test), file=sys.stderr)

if problems:
    print("\nTEST GATE FAILED:", file=sys.stderr)
    for line in problems:
        print("  " + line, file=sys.stderr)
    sys.exit(1)

print("\nTEST GATE OK: passed >= floor and no failure outside the recorded baseline.")
PYEOF
rc=$?
if [[ $rc -eq 1 ]]; then exit 1; fi
if [[ $rc -ne 0 ]]; then echo "ERROR: test gate evaluation failed (rc=$rc)" >&2; exit 3; fi
