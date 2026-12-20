#!/usr/bin/env python3
"""Java source rules shared by the test-budget checks.

The same parser answers both questions: whether a Java file declares a @GameTest
and which @GameTest methods a revision has. Comments, strings, text blocks and
character literals are removed before either question, so a documented example
inside a text block is not a test and a `char quote = '"'` does not swallow the
rest of a file. A method is keyed by its name and parameter types; parameter
names, formatting and the file or class it lives in do not make it new.
"""
import os
import re
import subprocess
from collections import Counter
import sys


def strip_java(src):
    """Replace comments, strings, text blocks and char literals with spaces."""
    out = []
    i = 0
    n = len(src)
    while i < n:
        if src.startswith("//", i):
            j = src.find("\n", i)
            if j < 0:
                break
            out.append("\n")
            i = j + 1
        elif src.startswith("/*", i):
            j = src.find("*/", i + 2)
            j = n - 2 if j < 0 else j
            out.append("".join("\n" if c == "\n" else " " for c in src[i:j + 2]))
            i = j + 2
        elif src.startswith('"""', i):
            j = i + 3
            while j < n:
                if src[j] == "\\":
                    j = min(n, j + 2)
                elif src.startswith('"""', j):
                    j = min(n, j + 3)
                    break
                else:
                    j += 1
            out.append("".join("\n" if c == "\n" else " " for c in src[i:j]))
            i = j
        elif src[i] == '"':
            j = i + 1
            while j < n:
                if src[j] == "\\":
                    j += 2
                elif src[j] == '"':
                    j += 1
                    break
                else:
                    j += 1
            out.append(" " * (j - i))
            i = j
        elif src[i] == "'":
            j = i + 1
            while j < n:
                if src[j] == "\\":
                    j += 2
                elif src[j] == "'":
                    j += 1
                    break
                else:
                    j += 1
            out.append(" " * (j - i))
            i = j
        else:
            out.append(src[i])
            i += 1
    return "".join(out)


def has_gametest(src):
    code = strip_java(src)
    return re.search(r"@\s*(?:net\s*\.\s*minecraft\s*\.\s*gametest\s*\.\s*framework\s*\.\s*)?GameTest(?![A-Za-z])", code) is not None


def annotation_end(code, start):
    j = start + 1
    n = len(code)
    while j < n and code[j].isspace():
        j += 1
    while j < n:
        if code[j].isalnum() or code[j] in "_$":
            j += 1
        elif code[j] == ".":
            j += 1
        elif code[j].isspace():
            k = j
            while k < n and code[k].isspace():
                k += 1
            if k < n and (code[k] == "." or (j > start and code[j - 1] == ".")):
                j = k
            else:
                break
        else:
            break
    k = j
    while k < n and code[k].isspace():
        k += 1
    if k >= n or code[k] != "(":
        return j
    depth = 0
    while k < n:
        if code[k] == "(":
            depth += 1
        elif code[k] == ")":
            depth -= 1
            if depth == 0:
                return k + 1
        k += 1
    return n


def source_imports(code):
    imports = {}
    wildcards = []
    # Imports may share a line, have comments between the dots and the name, or be spaced around dots:
    # read every declaration and normalize its whitespace before naming the type (the review, 396).
    for match in re.finditer(r"\bimport\s+(?:static\s+)?([^;]+);", code):
        decl = re.sub(r"\s+", "", match.group(1))
        if decl.endswith("*"):
            wildcards.append(decl[:-2].rstrip("."))
        else:
            imports[decl.rsplit(".", 1)[-1]] = decl
    return imports, wildcards


def parameter_type(parameter, imports, wildcards, known_types):
    s = parameter.strip()
    s = re.sub(r"@[\w.$]+(?:\([^)]*\))?", " ", s)
    s = re.sub(r"\bfinal\b", " ", s)
    m = re.search(r"([A-Za-z_$][\w$]*)\s*$", s)
    if m:
        s = s[:m.start()]
    s = re.sub(r"\s+", " ", s).strip()
    s = re.sub(r"\s*\.\.\.\s*", "...", s)
    s = re.sub(r"\s*([<>,\[\]()])\s*", r"\1", s)
    s = re.sub(r"\s*\.\s*", ".", s)

    # A simple type and its fully qualified form are the same type when an import names it
    # (the review, 396): compare both in the fully qualified form, never by the spelling in
    # the file. Explicit imports win; a package wildcard import is resolved through a class
    # name known on either side of the change, so replacing a package import with explicit
    # imports keeps the same key (the review, 396).
    def canonical(match):
        name = match.group(1)
        if name in imports:
            return imports[name]
        if wildcards and name[:1].isupper():
            candidates = [pkg + "." + name for pkg in wildcards if pkg + "." + name in known_types]
            if len(candidates) == 1:
                return candidates[0]
            if len(wildcards) == 1:
                return wildcards[0] + "." + name
        return name

    s = re.sub(r"(?<![\w.])([A-Za-z_$][\w$]*)(?![\w.])", canonical, s)
    return s


def parameters(code, open_paren):
    depth = 0
    angle = 0
    current = []
    result = []
    i = open_paren + 1
    while i < len(code):
        c = code[i]
        if c == "(":
            depth += 1
        elif c == ")":
            if depth == 0:
                if "".join(current).strip():
                    result.append("".join(current))
                return result
            depth -= 1
        elif c == "<":
            angle += 1
        elif c == ">":
            angle = max(0, angle - 1)
        elif c == "," and depth == 0 and angle == 0:
            result.append("".join(current))
            current = []
            i += 1
            continue
        current.append(c)
        i += 1
    return result


def method_key(name, params, imports, wildcards, known_types):
    return name + "(" + ",".join(parameter_type(p, imports, wildcards, known_types) for p in params) + ")"


def test_methods(src, known_types=frozenset()):
    code = strip_java(src)
    imports, wildcards = source_imports(code)
    keys = set()
    for match in re.finditer(r"@\s*(?:net\s*\.\s*minecraft\s*\.\s*gametest\s*\.\s*framework\s*\.\s*)?GameTest(?![A-Za-z])", code):
        end = annotation_end(code, match.start())
        rest = code[end:]
        method = re.search(r"\bvoid\s+([A-Za-z_$][\w$]*)\s*\(", rest)
        if not method:
            continue
        name = method.group(1)
        open_paren = end + method.end() - 1
        keys.add(method_key(name, parameters(code, open_paren), imports, wildcards, known_types))
    return keys


def git_show(root, rev, path):
    try:
        return subprocess.check_output(
            ["git", "-C", root, "show", f"{rev}:{path}"], stderr=subprocess.DEVNULL
        ).decode("utf-8", "replace")
    except subprocess.CalledProcessError:
        return ""


def sources_at(root, rev):
    try:
        raw = subprocess.check_output(
            ["git", "-C", root, "ls-tree", "-r", "-z", "--name-only", rev, "--", "src/main/java"],
            stderr=subprocess.DEVNULL,
        )
    except subprocess.CalledProcessError:
        return {}
    paths = [part.decode("utf-8", "replace") for part in raw.split(b"\0") if part]
    return {path: git_show(root, rev, path) for path in paths if path.endswith(".java")}


def known_types_from(sources):
    types = set()
    if isinstance(sources, dict):
        sources = list(sources.values())
    for source in sources:
        code = strip_java(source)
        imports, _ = source_imports(code)
        types.update(imports.values())
        for match in re.finditer(r"(?<![\w.])(?:[A-Za-z_$][\w$]*\s*\.\s*)+[A-Za-z_$][\w$]*(?![\w.])", code):
            types.add(re.sub(r"\s*\.\s*", ".", match.group(0)))
    return types


def methods_from(sources, known_types):
    keys = Counter()
    for source in sources.values():
        keys.update(test_methods(source, known_types))
    return keys


def methods_at(root, rev):
    sources = sources_at(root, rev)
    return methods_from(sources, known_types_from(sources))


def class_share(root):
    directory = os.path.join(root, "src", "main", "java")
    tests = 0
    for base, _, files in os.walk(directory):
        for name in files:
            if not name.endswith(".java") or name in ("package-info.java", "module-info.java"):
                continue
            with open(os.path.join(base, name), encoding="utf-8", errors="replace") as handle:
                if has_gametest(handle.read()):
                    tests += 1
    return tests


def main():
    if len(sys.argv) < 2:
        print("usage: test-budget-java.py class-share ROOT | added ROOT BASE HEAD", file=sys.stderr)
        return 2
    command = sys.argv[1]
    if command == "class-share" and len(sys.argv) == 3:
        print(class_share(sys.argv[2]))
        return 0
    if command == "added" and len(sys.argv) == 5:
        before_sources = sources_at(sys.argv[2], sys.argv[3])
        after_sources = sources_at(sys.argv[2], sys.argv[4])
        known = known_types_from(list(before_sources.values()) + list(after_sources.values()))
        before = methods_from(before_sources, known)
        after = methods_from(after_sources, known)
        print(sum(max(0, after[key] - before.get(key, 0)) for key in after))
        return 0
    print("usage: test-budget-java.py class-share ROOT | added ROOT BASE HEAD", file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main())
