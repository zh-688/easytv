#!/usr/bin/env bash
# release-badging-check.sh — 对**已构建的 APK 产物**做发版三件套核对（不是对源码）。
#
# 为什么单独一个脚本：badging-gate.sh 断言 uses-feature 与组件在场，但它读的是
# 源码侧信息能覆盖的部分；本脚本核对的是「打出来的这个包」本身是否还是 WebHTV：
#   1. applicationId 必须等于 com.zh.easytv（紫映包名，单包化后无 flavor 后缀）
#   2. leanback / touchscreen / microphone 三项 not-required（否则商店侧静默过滤）
#   3. 6 个转发壳真身必须在场（Home/Live/Video x Tv/Phone）
#
# R8 会改类名，所以这三项必须在 **release 产物** 上验，不是只验 debug。
#
# 用法：
#   bash scripts/arch/release-badging-check.sh                     # Release/apk/arm64_v8a.apk
#   bash scripts/arch/release-badging-check.sh --apk path/to/x.apk
#
# Exit: 0 通过, 1 断言失败, 2 用法/环境错误
set -uo pipefail

repo_root="$(git rev-parse --show-toplevel 2>/dev/null)" || { echo "ERROR: not in a Git worktree" >&2; exit 2; }
cd "$repo_root"

# 默认取 arm64 的 lite 包。发版产物自 TN13-1 起改名为
# easytv-<versionName>-b<versionCode>-arm64[-full].apk（见根 build.gradle），
# 所以这里按模式挑最新的一个，不再写死旧文件名 arm64_v8a.apk。
default_apk() {
  local latest
  latest="$(ls -t Release/apk/easytv-*-arm64.apk Release/apk/arm64_v8a.apk 2>/dev/null | head -1)"
  printf '%s\n' "${latest:-Release/apk/arm64_v8a.apk}"
}

APK="$(default_apk)"
EXPECTED_ID="com.zh.easytv"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --apk) APK="${2:-}"; shift 2 ;;
    --expected-id) EXPECTED_ID="${2:-}"; shift 2 ;;
    -h|--help) sed -n '2,18p' "$0"; exit 0 ;;
    *) echo "ERROR: unknown argument: $1" >&2; exit 2 ;;
  esac
done

[[ -f "$APK" ]] || { echo "ERROR: APK not found: $APK" >&2; exit 2; }

# aapt2 优先（users 要求 37.0.0）；退回 aapt，最后退回最新 build-tools 里的任一。
SDK="$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null | tr -d '\r')"
[[ -n "$SDK" ]] || { echo "ERROR: local.properties has no sdk.dir" >&2; exit 2; }
AAPT=""
for candidate in "$SDK/build-tools/37.0.0/aapt2.exe" "$SDK/build-tools/37.0.0/aapt2"; do
  [[ -f "$candidate" ]] && { AAPT="$candidate"; break; }
done
if [[ -z "$AAPT" ]]; then
  for candidate in $(ls -1d "$SDK"/build-tools/*/aapt2.exe "$SDK"/build-tools/*/aapt2 2>/dev/null | sort -V -r); do
    [[ -f "$candidate" ]] && { AAPT="$candidate"; break; }
  done
fi
[[ -n "$AAPT" ]] || { echo "ERROR: no aapt2 under $SDK/build-tools" >&2; exit 2; }

echo "APK : $APK ($(stat -c '%s' "$APK") bytes)"
echo "AAPT: $AAPT"
echo ""

badging="$("$AAPT" dump badging "$APK" 2>/dev/null)"
[[ -n "$badging" ]] || { echo "ERROR: aapt2 produced no output" >&2; exit 2; }

problems=0
fail() { echo "    FAIL  $*" >&2; problems=$((problems + 1)); }
ok()   { echo "    OK    $*"; }

# ---------------------------------------------------------------- 1. package
echo "==> 1. applicationId"
pkg_line="$(grep -m1 "^package:" <<<"$badging" || true)"
echo "    $pkg_line"
actual_id="$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<<"$pkg_line")"
if [[ "$actual_id" == "$EXPECTED_ID" ]]; then
  ok "applicationId = $EXPECTED_ID"
else
  fail "applicationId = '$actual_id'，期望 '$EXPECTED_ID'"
fi

# ------------------------------------------------------- 2. uses-feature 三项
echo ""
echo "==> 2. uses-feature（必须全部 not-required）"
for feature in android.software.leanback android.hardware.touchscreen android.hardware.microphone; do
  if grep -q "uses-feature-not-required: name='$feature'" <<<"$badging"; then
    ok "$feature = not-required"
  elif grep -q "uses-feature: name='$feature'" <<<"$badging"; then
    fail "$feature = required ← 商店侧会过滤掉该设备"
  else
    fail "$feature 未声明 ← required 默认 true"
  fi
done
stray="$(grep -E "^uses-feature: name='android\.(hardware|software)\." <<<"$badging" || true)"
if [[ -n "$stray" ]]; then
  fail "仍有 required 的 hardware/software feature："
  sed 's/^/          /' <<<"$stray" >&2
fi

# -------------------------------------------------- 3. 六个转发壳真身在场
echo ""
echo "==> 3. 转发壳真身（6 个）"
xmltree="$("$AAPT" dump xmltree "$APK" --file AndroidManifest.xml 2>/dev/null)"
[[ -n "$xmltree" ]] || xmltree="$("$AAPT" dump xmltree "$APK" AndroidManifest.xml 2>/dev/null)"
[[ -n "$xmltree" ]] || { echo "ERROR: cannot read AndroidManifest.xml from APK" >&2; exit 2; }

for name in HomeActivityTv HomeActivityPhone LiveActivityTv LiveActivityPhone VideoActivityTv VideoActivityPhone; do
  fqn="com.fongmi.android.tv.ui.activity.$name"
  if grep -q "android:name([^)]*)=\"$fqn\"" <<<"$xmltree"; then
    ok "$name 在场"
  else
    fail "$name 缺失 ← 壳 setClassName 跳过去会 ActivityNotFoundException"
  fi
done

echo ""
if [[ $problems -gt 0 ]]; then
  echo "RELEASE BADGING CHECK FAILED: $problems 项" >&2
  exit 1
fi
echo "RELEASE BADGING CHECK OK: applicationId / uses-feature / 6 个真身 全部符合"
