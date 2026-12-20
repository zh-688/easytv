"""Classify how app/src/main references flavour-only classes.

The 4.6-c6 blocker is not "how many call sites" but "what form each reference
takes". A static call can be replaced by reflection; a class literal or a type
declaration cannot. This script prints the split so the plan can be sized
before any file is touched.

Usage: python scripts/arch/ref_forms.py VideoActivity HomeActivity
"""

import glob
import os
import re
import sys


def classify(src, cls):
    forms = set()
    if re.search(r"\b" + cls + r"\.class\b", src):
        forms.add("class_literal")
    if re.search(r"\b" + cls + r"\s+[a-z]\w*\s*[=;)]", src):
        forms.add("type_use")
    if re.search(r"new\s+" + cls + r"\s*\(", src):
        forms.add("construct")
    if re.search(r"\b" + cls + r"\s*\.\s*[A-Za-z_]\w*\s*\(", src):
        forms.add("static_call")
    if re.search(r"^import\s+[\w.]*\." + cls + r"\s*;", src, re.M):
        forms.add("import")
    if re.search(r"instanceof\s+" + cls + r"\b", src):
        forms.add("instanceof")
    return forms


def main(classes, roots=("app/src/main",)):
    found = {}
    for root in roots:
        for path in glob.glob(os.path.join(root, "**", "*.java"), recursive=True):
            src = open(path, encoding="utf-8").read()
            rel = os.path.relpath(path, ".").replace(os.sep, "/")
            for cls in classes:
                for form in classify(src, cls):
                    found.setdefault(form, set()).add((cls, rel))
    for form in sorted(found):
        rows = sorted(found[form])
        print(f"=== {form}: {len(rows)} ===")
        for cls, rel in rows:
            print(f"   {cls:16s} {rel}")


if __name__ == "__main__":
    main(sys.argv[1:] or ["VideoActivity", "HomeActivity"])
