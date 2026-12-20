#!/usr/bin/env bash
# badging-gate.sh — 发布期硬门禁：用 aapt dump badging 断言 APK 的 uses-feature 声明。
#
# 为什么需要它（主方案 §4.8.4）：
#   `android.software.leanback` / `android.hardware.touchscreen` 等 uses-feature 的
#   `required` 默认值是 **true**。忘了写 `required="false"` 不会在运行期报任何错，
#   也不会让任何单测变红 —— 它只在 Play 商店/设备筛选时静默过滤安装包。
#   也就是说这是本项目唯一一类「本地全绿、用户装不上」的失败模式，
#   必须用可执行断言在发布前拦住。
#
# 用法：
#   bash scripts/arch/badging-gate.sh                       # 检查 debug 双变体
#   bash scripts/arch/badging-gate.sh --variant mobile
#   bash scripts/arch/badging-gate.sh --variant arm64_v8aRelease   # 对 R8 产物
#   bash scripts/arch/badging-gate.sh --apk path/to/x.apk   # 检查指定 APK
#
# Exit: 0 通过, 1 断言失败, 2 用法/环境错误
set -uo pipefail

repo_root="$(git rev-parse --show-toplevel 2>/dev/null)" || { echo "ERROR: not in a Git worktree" >&2; exit 2; }
cd "$repo_root"

VARIANT="both"
APK=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --variant) VARIANT="${2:-}"; shift 2 ;;
    --apk)     APK="${2:-}"; shift 2 ;;
    -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
    *) echo "ERROR: unknown argument: $1" >&2; exit 2 ;;
  esac
done

# aapt: 取 SDK 里最新的 build-tools
SDK="$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null | tr -d '\r')"
[[ -n "$SDK" ]] || { echo "ERROR: local.properties has no sdk.dir" >&2; exit 2; }
AAPT=""
for candidate in $(ls -1d "$SDK"/build-tools/*/aapt 2>/dev/null | sort -V -r); do
  if [[ -x "$candidate" ]]; then AAPT="$candidate"; break; fi
done
if [[ -z "$AAPT" ]]; then
  # Windows 上是 aapt.exe
  for candidate in $(ls -1d "$SDK"/build-tools/*/aapt.exe 2>/dev/null | sort -V -r); do
    if [[ -f "$candidate" ]]; then AAPT="$candidate"; break; fi
  done
fi
[[ -n "$AAPT" ]] || { echo "ERROR: no aapt found under $SDK/build-tools" >&2; exit 2; }

apks=()
# Release 包的 outputFileName 被 app/build.gradle 的 androidComponents 钩子改成
# `<abi>.apk`（debug 仍是 AGP 默认的 app-<abi>-debug.apk），所以两种命名都要认。
# 根 build.gradle 还会把 release 包复制到 Release/apk/<abi>.apk，那里才是发出去的
# 那一份；优先用构建目录、没有再看复制目录。
apk_path() {
  local abi="$1" build="$2"
  if [[ "$build" == "release" ]]; then
    printf '%s\n' "app/build/outputs/apk/$abi/release/$abi.apk"
  else
    printf '%s\n' "app/build/outputs/apk/$abi/debug/app-$abi-debug.apk"
  fi
}

if [[ -n "$APK" ]]; then
  apks=("$APK")
else  # 4.6-c6 之后 mode 维度已删除，只剩 abi 维度，因此有**两个**包。mobile /
  # leanback / both / single 四个旧名字现在都表示「所有 ABI」，保留它们是为了让
  # 既有的调用脚本与 CI 配置不用改。
  #
  # 为什么必须两个都查：uses-feature 的 required 默认值是 true，漏写
  # required="false" 只会在商店侧静默过滤安装包。若只查 arm64，armeabi_v7a
  # 的清单回归（两个 ABI 的清单由同一份 main 清单生成，但仍可能是 abi 源集
  # 或 manifestPlaceholders 引入差异）就完全没有断言覆盖。
  case "$VARIANT" in
    mobile|leanback|both|single)
      # 同时查 debug 与 release：R8 会把类名改掉，`--variant both` 不该在装上真包
      # 之后仍然只对 debug 放行。缺哪个包就查哪个存在的那一份。
      apks=()
      for abi in arm64_v8a armeabi_v7a; do
        for build in debug release; do
          for candidate in "$(apk_path "$abi" "$build")" "Release/apk/$abi.apk"; do
            [[ -f "$candidate" ]] && apks+=("$candidate") && break
          done
        done
      done
      [[ ${#apks[@]} -gt 0 ]] || apks=(
        "app/build/outputs/apk/arm64_v8a/debug/app-arm64_v8a-debug.apk"
        "app/build/outputs/apk/armeabi_v7a/debug/app-armeabi_v7a-debug.apk"
      ) ;;
    # abi 名（大小写不敏感）或完整的 AGP 变体名（arm64_v8aRelease）。
    # release 包才是真正发出去的包，必须能直接 --variant 指定。
    arm64|arm64_v8a|arm64_v8aDebug|arm64_v8aRelease)
      abi=arm64_v8a
      build=debug
      [[ "$VARIANT" == *Release ]] && build=release
      apks=("$(apk_path "$abi" "$build")") ;;
    armeabi|armeabi_v7a|armeabi_v7aDebug|armeabi_v7aRelease)
      abi=armeabi_v7a
      build=debug
      [[ "$VARIANT" == *Release ]] && build=release
      apks=("$(apk_path "$abi" "$build")") ;;
    *) echo "ERROR: --variant must be mobile|leanback|both|single|arm64[_v8a][Debug|Release]|armeabi[_v7a][Debug|Release]" >&2; exit 2 ;;
  esac
fi

# 这些 feature 必须存在且为 not-required。缺一条就可能在商店侧被过滤。
REQUIRED_FALSE=(
  "android.software.leanback"
  "android.hardware.touchscreen"
  "android.hardware.microphone"
  "android.hardware.camera"
)

problems=0
for apk in "${apks[@]}"; do
  if [[ ! -f "$apk" ]]; then
    echo "ERROR: APK not found: $apk（先构建对应变体）" >&2
    exit 2
  fi
  badging="$("$AAPT" dump badging "$apk" 2>/dev/null)"
  if [[ -z "$badging" ]]; then
    echo "ERROR: aapt produced no output for $apk" >&2
    exit 2
  fi
  echo "==> $(basename "$apk")"
  for feature in "${REQUIRED_FALSE[@]}"; do
    if grep -q "uses-feature-not-required: name='$feature'" <<<"$badging"; then
      echo "    OK    $feature = not-required"
    elif grep -q "uses-feature: name='$feature'" <<<"$badging"; then
      echo "    FAIL  $feature = required  ← 会被设备筛选过滤" >&2
      problems=$((problems + 1))
    elif grep -q "uses-feature-not-required: name='$feature" <<<"$badging"; then
      echo "    OK    $feature = not-required (implied)"
    else
      echo "    FAIL  $feature 未声明  ← 默认 required=true" >&2
      problems=$((problems + 1))
    fi
  done
  # 额外护栏：任何仍为 required 的 hardware.* 都值得看一眼
  stray="$(grep -E "^\s+uses-feature: name='android\.(hardware|software)\." <<<"$badging" || true)"
  if [[ -n "$stray" ]]; then
    echo "    WARN  仍有 required 的 feature：" >&2
    sed 's/^/          /' <<<"$stray" >&2
    problems=$((problems + 1))
  fi
done


# 组件清单断言（2026-11-29 新增，起因见 docs/tasks/T6-4.6-c6-remaining-strongly-connected.md §18）
#
# 背景：一次 Manifest 合并（commit 35a42d9）用 tools:node="remove" 把 16 个组件从
# 最终 APK 里彻底删掉了，而 guard.sh / 双变体 assemble / 本脚本的 uses-feature 断言
# **全部是绿的**。装上这样的包，点播放直接 ActivityNotFoundException。
#
# 所以这里补一层「组件必须在场」的断言：核心 Activity 一个都不能少。
REQUIRED_ACTIVITIES=(
  "com.fongmi.android.tv.ui.activity.HomeActivity"
  "com.fongmi.android.tv.ui.activity.VideoActivity"
  "com.fongmi.android.tv.ui.activity.SearchActivity"
  # 4.6-c6 转发壳的真身。壳只做 setClassName(...)+startActivity+finish，
  # 真身不在清单里就抛 ActivityNotFoundException——壳类在场不代表能用。
  "com.fongmi.android.tv.ui.activity.HomeActivityTv"
  "com.fongmi.android.tv.ui.activity.HomeActivityPhone"
  "com.fongmi.android.tv.ui.activity.VideoActivityTv"
  "com.fongmi.android.tv.ui.activity.VideoActivityPhone"
)

for apk in "${apks[@]}"; do
  xmltree="$("$AAPT" dump xmltree "$apk" AndroidManifest.xml 2>/dev/null)"
  echo "    -- 组件清单"
  for activity in "${REQUIRED_ACTIVITIES[@]}"; do
    if grep -q "android:name([^)]*)=\"$activity\"" <<<"$xmltree"; then
      echo "    OK    ${activity##*.} 在场"
    else
      echo "    FAIL  ${activity##*.} 缺失 ← 组件从 APK 里消失了" >&2
      problems=$((problems + 1))
    fi
  done
done

if [[ $problems -gt 0 ]]; then
  echo "" >&2
  echo "BADGING GATE FAILED: $problems 项" >&2
  exit 1
fi
echo ""
echo "BADGING GATE OK: 所有目标 feature 均为 not-required，无残留 required"

# ---------------------------------------------------------------------------
# 派生式清单检查（ADR-0079）
#
# 上面那个 REQUIRED_ACTIVITIES 是**手写**清单。2026-12 的 P0 就是它漏了六个
# 转发壳真身：壳用 setClassName 跳过去，真身从没注册进清单，而四个门禁全绿。
# 手写清单能修这一次，修不了下一次——新增一组壳/真身对时没人会记得同步数组。
#
# dispatch-manifest-gate 从源码里的字符串派发目标反推「必须存在于清单的组件」，
# 两套检查都过才算通过：手写的管已知关键组件，派生的管「下次新加的那对」。
# ---------------------------------------------------------------------------
if [[ -z "$APK" ]]; then
  echo ""
  echo "  -- 派生式清单检查（dispatch-manifest-gate）"
  # 从 APK 路径推变体名：.../outputs/apk/<abi>/<build>/app-<abi>-<build>.apk
  # -> <abi><Debug|Release>。旧版硬编码 Debug，于是 --variant arm64_v8aRelease
  # 会拿 release APK 去比对 debug 的合并清单——那个检查永远是绿的，等于没测。
  for apk in "${apks[@]}"; do
    abi="$(basename "$(dirname "$(dirname "$apk")")")"
    build="$(basename "$(dirname "$apk")")"
    [[ -n "$abi" ]] || continue
    [[ "$build" == "release" ]] || build="debug"
    variant="${abi}$(tr '[:lower:]' '[:upper:]' <<<"${build:0:1}")${build:1}"
    if ! bash scripts/arch/dispatch-manifest-gate.sh --variant "$variant"; then
      echo "" >&2
      echo "BADGING GATE FAILED: 派生式清单检查未通过（$variant）" >&2
      exit 1
    fi
  done
else
  echo ""
  echo "  -- 派生式清单检查已跳过（--apk 模式没有可用的合并清单产物）"
fi

# ---------------------------------------------------------------------------
# 资源 parity 检查（ADR-0083）
#
# 单包化之后 res/layout* 同时被电视和手机消费。布局若引用只存在于
# values-television / layout-television 这类 qualifier 目录的资源，手机（默认配置）
# 就解析不到 —— ADR-0082 的真机崩溃就是这么来的：
#     InflateException: activity_video_phone line #410
#       Caused by: UnsupportedOperationException: You must supply a layout_width attribute
# lint 的 MissingDefaultResource 只认同名 layout/values 文件，查不到这类缺口。
#
# 这一项与 ABI 无关（读的是源码资源树，不是 APK），所以**只跑一次**，
# 不放进上面的 per-APK 循环里重复执行。
# ---------------------------------------------------------------------------
echo ""
echo "  -- 资源 parity 检查（resource-parity-gate）"
if ! bash scripts/arch/resource-parity-gate.sh; then
  echo "" >&2
  echo "BADGING GATE FAILED: 资源 parity 检查未通过" >&2
  exit 1
fi

echo ""
echo "BADGING GATE OK: 手写清单 + 派生式清单 + 资源 parity 三重通过"
