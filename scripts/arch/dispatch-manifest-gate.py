#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""dispatch-manifest-gate — 派生式清单检查（ADR-0079）。

## 为什么需要它

`badging-gate.sh` 的 `REQUIRED_ACTIVITIES` 是**手写类名清单**。2026-12 的 P0 回归
就是它的失败模式：`HomeActivity`/`VideoActivity` 两个转发壳用
`setClassName(...)` 跳到 `*Tv`/`*Phone` 真身，而六个真身从未注册进任何清单。
壳类在场、`assemble` 全绿、全量单测全绿——直到装到设备上点开图标才崩。

手写清单修得了一次，修不了下一次：新增一组壳/真身对时没人会记得同步那个数组。
本脚本从**源码里的字符串派发目标**反推「必须存在于合并清单的组件」，
让清单和代码的对应关系由机器维持。

## 判定规则

1. 扫 `app/src/main/java/**/*.java`，找派发形态里的**字符串字面量**：
   `setClassName(...)`、`Class.forName(...)`、`new ComponentName(pkg, ...)`、
   `setComponent(...)`。也接受「先赋给 `static final String` 常量、再在派发点使用」
   的间接形态。
2. 只保留**本包**（`com.fongmi.android.tv`）的 FQN——第三方组件
   （`com.miui.*` / `com.huawei.*` 等）不可能出现在我们的清单里，检查它们只会制造噪声。
3. 判定该 FQN 是否 `Activity` / `Service` / `BroadcastReceiver` / `ContentProvider`
   子类：在源码里沿 `extends` 链上溯（链走不通时也认 `android.app.*` /
   `androidx.*` 等已知基类前缀）。
4. 是组件子类的，必须在**合并清单**里找到同名声明。缺失即失败。
5. **解析不出类型的不算失败**（那是「派发到一个不存在的类」，编译期/运行期
   另有机制报错，本门禁不越界）。它们被列在 `unresolved` 分区里供人看一眼。

## 用法

    bash scripts/arch/dispatch-manifest-gate.sh
    bash scripts/arch/dispatch-manifest-gate.sh --variant arm64_v8aDebug
    bash scripts/arch/dispatch-manifest-gate.sh --self-test

Exit: 0 通过, 1 有缺失, 2 用法/环境错误
"""

import io
import os
import re
import sys

ROOT = os.getcwd()
MAIN_JAVA = os.path.join(ROOT, 'app', 'src', 'main', 'java')
PKG = 'com.fongmi.android.tv'
TRANSIENT_PREFIX = PKG + '.ui.activity.'

COMPONENT_BASES = {'Activity', 'Service', 'BroadcastReceiver', 'ContentProvider'}

# 已知的框架基类。链走到这里就认定是组件。
# 用**简单名**记录：源码里写的是 `extends AppCompatActivity` 这种简单名，
# 不是完整路径，所以两张表都要有。
KNOWN_COMPONENT_SIMPLE = {
    'Activity', 'Service', 'BroadcastReceiver', 'ContentProvider', 'Application',
    'AppCompatActivity', 'FragmentActivity', 'ComponentActivity',
    'MediaSessionService', 'MediaLibraryService',
}
KNOWN_COMPONENT_PATHS = (
    'android.app.Activity', 'android.app.Service',
    'android.content.BroadcastReceiver', 'android.content.ContentProvider',
    'androidx.appcompat.app.AppCompatActivity',
    'androidx.fragment.app.FragmentActivity',
    'androidx.activity.ComponentActivity',
    'androidx.media3.session.MediaSessionService',
    'androidx.media3.session.MediaLibraryService',
)


def walk_java(root):
    for dirpath, _, names in os.walk(root):
        for n in names:
            if n.endswith('.java'):
                yield os.path.join(dirpath, n)


def read(p):
    with io.open(p, encoding='utf-8', errors='replace') as f:
        return f.read()


class SourceIndex(object):
    """simple_name -> (fqn, extends_raw) ; plus fqn -> extends_raw"""

    def __init__(self):
        self.by_simple = {}
        self.by_fqn = {}
        for p in walk_java(MAIN_JAVA):
            text = read(p)
            rel = p.replace('\\', '/')
            m = re.search(r'^package\s+([\w.]+)\s*;', text, re.M)
            pkg = m.group(1) if m else ''
            # 逐个类型声明：取 "class X ... { " 之前的整段 header
            for mm in re.finditer(
                    r'\b(?:class|interface|enum|record)\s+([A-Za-z_]\w*)', text):
                simple = mm.group(1)
                fqn = (pkg + '.' + simple) if pkg else simple
                # header = 从声明词到第一个 '{'
                brace = text.find('{', mm.start())
                header = text[mm.start():brace if brace != -1 else mm.start() + 600]
                em = re.search(r'\bextends\s+([A-Za-z_][\w.]*)', header)
                ext = em.group(1) if em else None
                self.by_simple.setdefault(simple, (fqn, ext, rel))
                self.by_fqn.setdefault(fqn, (ext, rel))

    def is_component(self, fqn):
        """Returns (True|False|None, reason). None = 解析不出，不算失败。"""
        if fqn in KNOWN_COMPONENT_PATHS:
            return True, 'known framework base'
        if fqn not in self.by_fqn and not any(
                fqn.startswith(p) for p in ('android.', 'androidx.', 'com.google.')):
            return None, 'not a source type'
        seen = set()
        cur_fqn = fqn
        depth = 0
        while cur_fqn and cur_fqn not in seen and depth < 40:
            seen.add(cur_fqn)
            depth += 1
            simple = cur_fqn.rsplit('.', 1)[-1]
            # 简单名命中组件基类表即成立——源码里写的是简单名
            if simple in KNOWN_COMPONENT_SIMPLE:
                return True, 'extends ' + simple
            if cur_fqn in KNOWN_COMPONENT_PATHS:
                return True, 'known framework base ' + cur_fqn
            got = self.by_fqn.get(cur_fqn)
            if got is None:
                s = self.by_simple.get(simple)
                if s is None:
                    return None, 'chain broken at ' + cur_fqn
                got = (s[1], s[2])
            ext, _rel = got
            if not ext:
                return False, 'no extends'
            if ext in self.by_fqn:
                cur_fqn = ext
            else:
                e_simple = ext.rsplit('.', 1)[-1]
                if e_simple in KNOWN_COMPONENT_SIMPLE:
                    return True, 'extends ' + e_simple
                s = self.by_simple.get(e_simple)
                if s is None:
                    # 走到一个源码里没有、也不在已知基类表的类型：链断了
                    return None, 'chain broken at ' + ext
                cur_fqn = s[0]
        return False, 'chain exhausted'


SITE_PATTERNS = [
    (re.compile(r'setClassName\s*\([^;]*?"([\w.$]+)"'), 'setClassName'),
    (re.compile(r'Class\.forName\s*\(\s*"([\w.$]+)"'), 'Class.forName'),
    (re.compile(r'new\s+ComponentName\s*\(\s*[^,)]+,\s*"([\w.$]+)"'), 'ComponentName'),
    (re.compile(r'new\s+ComponentName\s*\(\s*"[\w.]+"\s*,\s*"([\w.$]+)"'), 'ComponentName'),
]

CONST_RX = re.compile(
    r'(?:static\s+final|final\s+static)\s+String\s+([A-Za-z_]\w*)\s*=\s*"([\w.$]+)"')


def collect_targets():
    out = []
    for p in walk_java(MAIN_JAVA):
        text = read(p)
        rel = p.replace('\\', '/').replace(ROOT.replace('\\', '/') + '/', '')

        def line_of(pos):
            return text.count('\n', 0, pos) + 1

        consts = {}
        for m in CONST_RX.finditer(text):
            consts[m.group(1)] = m.group(2)

        for rx, mech in SITE_PATTERNS:
            for m in rx.finditer(text):
                out.append((m.group(1), '%s:%d' % (rel, line_of(m.start())), mech))

        for name, fqn in consts.items():
            for mech_rx, mech in [
                (r'setClassName\s*\([^;]*\b' + name + r'\b', 'setClassName(const)'),
                (r'Class\.forName\s*\(\s*' + name + r'\b', 'Class.forName(const)'),
                (r'new\s+ComponentName\s*\([^;]*\b' + name + r'\b', 'ComponentName(const)'),
                (r'setComponent\s*\([^;]*\b' + name + r'\b', 'setComponent(const)'),
            ]:
                mm = re.search(mech_rx, text)
                if mm:
                    out.append((fqn, '%s:%d' % (rel, line_of(mm.start())), mech))

        # ---- 转发壳形态：常量先存进局部变量，再把变量传给派发点 ----
        #   String impl = DeviceModePolicy.current().isTv() ? TV_IMPL : PHONE_IMPL;
        #   startActivity(new Intent(getIntent()).setClassName(this, impl));
        # 这正是 2026-12 P0 的形态，必须覆盖。
        for m in re.finditer(r'\b(?:String|var)\s+([A-Za-z_]\w*)\s*=\s*([^;]{0,300});', text):
            var, rhs = m.group(1), m.group(2)
            used_consts = [c for c in consts if re.search(r'\b' + c + r'\b', rhs)]
            if not used_consts:
                continue
            # 该变量是否出现在派发调用里？
            dispatch_uses = [
                r'setClassName\s*\([^;]*\b' + var + r'\b',
                r'Class\.forName\s*\(\s*' + var + r'\b',
                r'new\s+ComponentName\s*\([^;]*\b' + var + r'\b',
                r'setComponent\s*\([^;]*\b' + var + r'\b',
            ]
            hit = None
            for drx in dispatch_uses:
                mm = re.search(drx, text)
                if mm:
                    hit = mm
                    break
            if hit is None:
                continue
            for c in used_consts:
                out.append((consts[c],
                            '%s:%d' % (rel, line_of(m.start())),
                            'dispatch-var(%s <- %s)' % (var, c)))

    return out


MANIFEST_CANDIDATES = [
    'app/build/intermediates/merged_manifests/%s/process%sManifest/AndroidManifest.xml',
    'app/build/intermediates/merged_manifest/%s/process%sMainManifest/AndroidManifest.xml',
]


def _capitalise(variant):
    """arm64_v8aDebug -> Arm64_v8aDebug (AGP 只大写首字母，下划线后的字母不动)."""
    if not variant:
        return variant
    return variant[0].upper() + variant[1:]


def find_manifest(variant):
    """Exact-match first, then a glob fallback keyed on the variant dir name.

    变体目录名一定是精确的 `<variant>`；里面的 process 任务名由 AGP 生成，
    历史上大小写规则改过（`processArm64_v8aDebugMainManifest` vs
    `processArmeabi_v7adebugMainManifest`），所以先试精确形态，再退回
    在变体目录下搜索任意 `AndroidManifest.xml`。
    """
    import glob
    cap = _capitalise(variant)
    for pat in MANIFEST_CANDIDATES:
        p = os.path.join(ROOT, (pat % (variant, cap)).replace('/', os.sep))
        if os.path.isfile(p):
            return p
    # glob fallback：只看变体目录，取第一个命中的合并清单
    for base in ('merged_manifests', 'merged_manifest'):
        pattern = os.path.join(ROOT, 'app', 'build', 'intermediates', base,
                               variant, '**', 'AndroidManifest.xml')
        hits = sorted(glob.glob(pattern, recursive=True))
        if hits:
            return hits[0]
    return None


def declared_components(manifest_path):
    return set(re.findall(r'android:name\s*=\s*"([\w.$]+)"', read(manifest_path)))


def analyse(index, verbose=True):
    """Returns (required, unresolved, skipped)."""
    required, unresolved, skipped = [], [], []
    seen = set()
    for fqn, loc, mech in collect_targets():
        if not fqn.startswith(PKG + '.'):
            skipped.append((fqn, loc, 'third-party'))
            continue
        if (fqn, loc) in seen:
            continue
        seen.add((fqn, loc))
        is_comp, reason = index.is_component(fqn)
        if is_comp is None:
            unresolved.append((fqn, loc, reason))
        elif is_comp:
            required.append((fqn, loc, mech))
        else:
            skipped.append((fqn, loc, reason))
    return required, unresolved, skipped


def run_self_test(index, variant):
    manifest = find_manifest(variant)
    if not manifest:
        print('SELF-TEST FAIL: no merged manifest for %s' % variant, file=sys.stderr)
        print('  build it: bash gradlew :app:process%sMainManifest'
              % variant.capitalize(), file=sys.stderr)
        return 1

    required, unresolved, _ = analyse(index, verbose=False)
    declared = declared_components(manifest)

    print('self-test 1/3: baseline must be GREEN')
    missing = [(f, l, m) for f, l, m in required if f not in declared]
    if missing:
        print('  FAIL baseline already red:', file=sys.stderr)
        for f, l, m in missing:
            print('    %s  %s  %s' % (f, l, m), file=sys.stderr)
        return 1
    print('  OK (%d required components all declared)' % len(required))

    print('self-test 2/3: dropping HomeActivityTv must turn RED')
    victim = PKG + '.ui.activity.HomeActivityTv'
    derived = {f for f, _, _ in required}
    if victim not in derived:
        print('  FAIL victim not in derived set', file=sys.stderr)
        print('  derived: %s' % sorted(derived), file=sys.stderr)
        return 1
    reduced = declared - {victim}
    if not any(f not in reduced for f, _, _ in required):
        print('  FAIL removing %s produced no miss' % victim, file=sys.stderr)
        return 1
    print('  OK (removing %s produces a miss)' % victim.rsplit('.', 1)[-1])

    print('self-test 3/3: a nonexistent probe FQN must be reported as unresolved')
    probe = PKG + '.ui.activity.__DispatchGateProbeNope'
    ok, reason = index.is_component(probe)
    if ok is None:
        # 同时验证「探针若进了 required 就会红」
        if probe not in declared:
            print('  OK (probe unresolved AND not declared -> would fail if required)')
        else:
            print('  FAIL probe unexpectedly declared', file=sys.stderr)
            return 1
    else:
        print('  FAIL probe resolved as %s (%s)' % (ok, reason), file=sys.stderr)
        return 1

    print('SELF-TEST OK: 3/3')
    return 0


def main(argv):
    variant = 'arm64_v8aDebug'
    self_test = False
    i = 1
    while i < len(argv):
        a = argv[i]
        if a == '--variant':
            variant = argv[i + 1]
            i += 2
        elif a == '--self-test':
            self_test = True
            i += 1
        elif a in ('-h', '--help'):
            print(__doc__)
            return 0
        else:
            print('ERROR: unknown argument: %s' % a, file=sys.stderr)
            return 2
    if not os.path.isdir(MAIN_JAVA):
        print('ERROR: %s not found (run from repo root)' % MAIN_JAVA, file=sys.stderr)
        return 2

    index = SourceIndex()
    if self_test:
        return run_self_test(index, variant)

    manifest = find_manifest(variant)
    if not manifest:
        print('ERROR: merged manifest for variant %s not found.' % variant, file=sys.stderr)
        print('       build it: bash gradlew :app:process%sMainManifest'
              % variant.capitalize(), file=sys.stderr)
        return 2

    required, unresolved, skipped = analyse(index)
    declared = declared_components(manifest)

    print('merged manifest: %s' % manifest.replace(ROOT + os.sep, '').replace('\\', '/'))
    print('required components (derived): %d' % len(required))
    print()

    problems = 0
    for fqn, loc, mech in required:
        if fqn in declared:
            print('  OK    %-56s %-52s %s' % (fqn, loc, mech))
        else:
            print('  FAIL  %-56s %-52s %s' % (fqn, loc, mech), file=sys.stderr)
            problems += 1

    if unresolved:
        print('')
        print('  -- 派发到源码里不存在的类型（不算失败，仅提示）%d 条：' % len(unresolved))
        for fqn, loc, reason in unresolved:
            print('  note  %-56s %-52s %s' % (fqn, loc, reason))

    if problems:
        print('')
        print('DISPATCH MANIFEST GATE FAILED: %d component(s) dispatched but not declared'
              % problems, file=sys.stderr)
        print('  这些类被代码用字符串跳转，但合并清单里没有声明——'
              '运行期会抛 ActivityNotFoundException / ServiceNotFoundException。', file=sys.stderr)
        return 1

    print('')
    print('DISPATCH MANIFEST GATE OK: all %d dispatched components are declared' % len(required))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
