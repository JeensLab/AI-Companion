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
    for match in re.finditer(r"(?m)^\s*import\s+(?:static\s+)?([\w.]+(?:\*)?)\s*;", code):
        fqn = match.group(1)
        if fqn.endswith("*"):
            wildcards.append(fqn[:-2].rstrip("."))
        else:
            imports[fqn.rsplit(".", 1)[-1]] = fqn
    return imports, wildcards


def parameter_type(parameter, imports, wildcards):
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
    # (the review, 396): compare both in the imported form, never by the spelling in the file.
    # A package wildcard import names the same package; with several package wildcards a bare
    # class name is kept bare, and a qualified name whose package is one of those wildcards is
    # reduced to the same bare name (the review, 396). An explicit import still wins.
    def canonical_fqn(match):
        fqn = match.group(0)
        pkg, name = fqn.rsplit(".", 1)
        if len(wildcards) != 1 and pkg in wildcards and name[:1].isupper():
            return name
        return fqn

    def canonical(match):
        name = match.group(1)
        if name in imports:
            fqn = imports[name]
            pkg = fqn.rsplit(".", 1)[0]
            if len(wildcards) != 1 and pkg in wildcards:
                return name
            return fqn
        if wildcards and name[:1].isupper():
            if len(wildcards) == 1:
                return wildcards[0] + "." + name
            return name
        return name

    s = re.sub(r"(?<![\w.])(?:[A-Za-z_$][\w$]*\.)+[A-Za-z_$][\w$]*(?![\w.])", canonical_fqn, s)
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


def method_key(name, params, imports, wildcards):
    return name + "(" + ",".join(parameter_type(p, imports, wildcards) for p in params) + ")"


def test_methods(src):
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
        keys.add(method_key(name, parameters(code, open_paren), imports, wildcards))
    return keys


def git_show(root, rev, path):
    try:
        return subprocess.check_output(
            ["git", "-C", root, "show", f"{rev}:{path}"], stderr=subprocess.DEVNULL
        ).decode("utf-8", "replace")
    except subprocess.CalledProcessError:
        return ""


def methods_at(root, rev):
    try:
        paths = subprocess.check_output(
            ["git", "-C", root, "ls-tree", "-r", "--name-only", rev, "--", "src/main/java"],
            stderr=subprocess.DEVNULL,
        ).decode("utf-8", "replace").splitlines()
    except subprocess.CalledProcessError:
        return set()
    keys = set()
    for path in paths:
        if path.endswith(".java"):
            keys.update(test_methods(git_show(root, rev, path)))
    return keys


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
        before = methods_at(sys.argv[2], sys.argv[3])
        after = methods_at(sys.argv[2], sys.argv[4])
        print(len(after - before))
        return 0
    print("usage: test-budget-java.py class-share ROOT | added ROOT BASE HEAD", file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main())
