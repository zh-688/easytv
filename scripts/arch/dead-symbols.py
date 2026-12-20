#!/usr/bin/env python3
"""dead-symbols.py - one-pass symbol table over the Java tree, reporting unused code.

Why this exists: two earlier attempts to find dead code in this repo shelled out to
`grep -rc <name>` once per candidate, which is O(files^2) and timed out on ~2,700 files.
This reads every file once, builds a {name -> occurrence count} table, then attributes
those occurrences to declarations. Only names whose total occurrence count equals the
number of their own declarations are candidates.

Two output classes, deliberately kept separate:

  SAFE        private members with zero references outside their own declaration.
              Deleting these cannot break another file because nothing can see them.

              THIS IS NOT ENOUGH TO DELETE SAFELY. It only proves "no Java reference". It says
              nothing about source-text assertions that lock a member's *contents* or presence
              in a file. Two deletions broke the build this way:
                - VodApiTest asserts VodSiteCatalog contains a specific call string;
                - TmdbDetailActivityLayoutTest asserts two TmdbPhotoAdapter construction lines
                  that happen to live inside showMovieDialog / showTmdbEpisodeDialog. Neither
                  test names those methods, so no name-based scan can find the lock.
              Before deleting anything from SAFE, grep the whole app/src/test* and
              app/src/androidTest trees for a distinctive line from the member body, and run
              test-gate.sh. Budget a revert: this check is why the scanner reports rather than
              deletes.

  REVIEW      package-private / public members with zero external references.
              NOT safe to delete blindly: reflection, tests, XML/manifest names,
              generated code and framework callbacks all reach members without a
              source reference. Listed for a human to confirm.

Usage:
  python -I scripts/arch/dead-symbols.py                # summary
  python -I scripts/arch/dead-symbols.py --list safe    # full safe list
  python -I scripts/arch/dead-symbols.py --json out.json

Exit: 0 always (reporting tool). It does not gate anything.
"""
import argparse
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _archlib as lib

SRC_ROOTS = [
    "app/src/main/java",
    "app/src/leanback/java",
    "app/src/mobile/java",
    "app/src/full/java",
    "app/src/debug/java",
    "app/src/test/java",
    "app/src/testLeanback/java",
    "app/src/testMobile/java",
    "app/src/androidTest/java",
    "catvod/src/main/java",
    "quickjs/src/main/java",
    "chaquo/src/main/java",
]

# Member declarations we care about. Anchored to 4-space indentation so locals inside
# method bodies are not picked up (project convention: class members at 4 spaces).
DECL = re.compile(
    r"^    (?:(?:public|protected|private)\s+)?"
    r"(?:(?:static|final|synchronized|volatile|transient|abstract|native|strictfp)\s+)*"
    r"(?:<[^>]+>\s*)?"
    r"([\w.$]+(?:<[^;{}()=]*>)?(?:\[\])*)\s+"
    r"([a-zA-Z_$][\w$]*)\s*"
    r"(\(([^;{}]*)\))?\s*(?:throws[^{;]+)?[{;=]",
    re.M,
)

IDENT = re.compile(r"\b([A-Za-z_$][\w$]*)\b")
PACKAGE = re.compile(r"^\s*package\s+([\w.]+)\s*;", re.M)
CLASS_DECL = re.compile(r"\b(?:class|interface|enum|record)\s+([A-Z]\w*)")

# Names that are never worth reporting: Java/Object API, common framework callbacks,
# and anything a generated subclass or the platform may call by name.
SKIP_NAMES = {
    "main", "run", "toString", "hashCode", "equals", "clone", "finalize",
    "onCreate", "onDestroy", "onStart", "onStop", "onResume", "onPause",
    "onBind", "onUnbind", "onStartCommand", "onCreateView", "onViewCreated",
    "onAttach", "onDetach", "onActivityCreated", "onSaveInstanceState",
    "onRestoreInstanceState", "onConfigurationChanged", "onBackPressed",
    "onOptionsItemSelected", "onCreateOptionsMenu", "onDestroyView",
    "onRequestPermissionsResult", "onActivityResult", "onNewIntent",
    "onClick", "onLongClick", "onItemClick", "onBindViewHolder", "onCreateViewHolder",
    "getItemCount", "getItemViewType", "getItemId", "onKeyDown", "onKeyUp",
    "onTouch", "onFocusChange", "onLayout", "onMeasure", "onDraw",
    "describeContents", "writeToParcel", "onReceive", "onServiceConnected",
    "onServiceDisconnected", "doInBackground", "onPostExecute",
}
SKIP_PREFIXES = ("lambda$", "access$", "m\$", "$")


def collect_files(root):
    out = []
    for base in SRC_ROOTS:
        d = os.path.join(root, base)
        if os.path.isdir(d):
            out.extend(lib.walk_files(d))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--list", choices=["safe", "review", "all"], default=None)
    ap.add_argument("--json", default=None)
    ap.add_argument("--root", default=None)
    args = ap.parse_args()

    root = args.root or lib.find_root() if hasattr(lib, "find_root") else (args.root or ".")
    if args.root is None:
        root = "."
    files = collect_files(root)
    if not files:
        print("ERROR: no java files found under the known source roots", file=sys.stderr)
        return 2

    # ---- pass 1: read once, count identifiers, keep declarations ----
    counts = {}
    decls = []          # (path, source_set, line, name, is_private, kind, is_static)
    class_names = set()

    for path in files:
        text = lib.read_text(path)
        code = lib.code_only(text)
        for m in IDENT.finditer(code):
            name = m.group(1)
            counts[name] = counts.get(name, 0) + 1

        sset = lib.source_set(root, path)
        pkg_m = PACKAGE.search(code)
        pkg = pkg_m.group(1) if pkg_m else ""
        class_names.update(CLASS_DECL.findall(code))


        for m in DECL.finditer(code):
            ret, name, paren = m.group(1), m.group(2), m.group(3)
            if name in SKIP_NAMES or name.startswith(SKIP_PREFIXES):
                continue
            if ret in ("return", "new", "else", "case", "throw", "package", "import"):
                continue
            line = code.count("\n", 0, m.start()) + 1
            raw = text.splitlines()[line - 1] if line - 1 < len(text.splitlines()) else ""
            is_private = "private " in raw
            is_static = "static " in raw
            kind = "method" if paren is not None else "field"
            decls.append((path, sset, line, name, is_private, kind, is_static, pkg))

    # ---- pass 2: a name is unused when occurrences == declarations ----
    decl_count = {}
    for d in decls:
        decl_count[d[3]] = decl_count.get(d[3], 0) + 1

    safe, review = [], []
    for path, sset, line, name, is_private, kind, is_static, pkg in decls:
        # Test classes legitimately have @Test methods nothing references; skip them.
        if sset in ("test", "testLeanback", "testMobile", "androidTest"):
            continue
        # A type name used as a field type is still a use; skip anything that is also a class.
        if name in class_names:
            continue
        if counts.get(name, 0) > decl_count.get(name, 0):
            continue          # referenced somewhere
        rel = os.path.relpath(path, root).replace(os.sep, "/")
        row = {
            "path": rel, "source_set": sset, "line": line, "name": name,
            "kind": kind, "static": is_static, "package": pkg,
            "declarations": decl_count.get(name, 0),
        }
        (safe if is_private else review).append(row)

    safe.sort(key=lambda r: (r["path"], r["line"]))
    review.sort(key=lambda r: (r["path"], r["line"]))

    def summarise(rows, label):
        by_file = {}
        for r in rows:
            by_file.setdefault(r["path"], []).append(r)
        print(f"\n{label}: {len(rows)} symbol(s) in {len(by_file)} file(s)")
        return by_file

    print(f"scanned {len(files)} java file(s); {len(decls)} member declaration(s); "
          f"{len(counts)} distinct identifiers")
    safe_by = summarise(safe, "SAFE (private, zero references anywhere)")
    review_by = summarise(review, "REVIEW (non-private, zero references - confirm before deleting)")

    def show(by_file, title):
        if not by_file:
            return
        print(f"\n--- {title} ---")
        for path in sorted(by_file):
            items = by_file[path]
            print(f"  {path}  ({len(items)})")
            for r in items[:40]:
                print(f"      L{r['line']:<6} {r['kind']:<6} {r['name']}")

    want = args.list or "safe"
    if want in ("safe", "all"):
        show(safe_by, "SAFE")
    if want in ("review", "all"):
        show(review_by, "REVIEW")

    if args.json:
        with open(args.json, "w", encoding="utf-8") as h:
            json.dump({"safe": safe, "review": review}, h, ensure_ascii=False, indent=2)
            h.write("\n")
        print(f"\nwrote {args.json}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
