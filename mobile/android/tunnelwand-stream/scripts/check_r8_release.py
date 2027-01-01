#!/usr/bin/env python3
"""Check that the minified release build kept what R8 cannot see.

Debug builds, unit tests and the Maestro flows never run R8, so a missing or
broken rule in app/proguard-rules.pro only shows up as a release crash. Run
this after a release build, from mobile/android/tunnelwand-stream:

    ./gradlew :app:minifyReleaseWithR8
    python3 scripts/check_r8_release.py

It reads app/build/outputs/mapping/release/{mapping,seeds,usage}.txt and the
Kotlin sources of every module the app depends on, and fails when:

  * a @Serializable class is missing from the output or not kept by a rule;
  * a @Serializable object lost INSTANCE or serializer(), or a @Serializable
    class lost Companion or Companion.serializer() (Navigation and Retrofit
    look these up by reflection);
  * a Retrofit service interface is missing or not kept by a rule.

See docs/reference/android.md, "Release build (R8)".
"""
import argparse
import os
import re
import sys

PROJECT_DEP = re.compile(r'^\s*(?:implementation|api)\(project\("(:[\w:-]+)"\)\)', re.M)
SERIALIZABLE = re.compile(r'@(?:kotlinx\.serialization\.)?Serializable\b')
ANNOTATION = re.compile(r'^@[\w.]+(?:\((?:[^()]|\([^()]*\))*\))?\s*')
MODIFIERS = {
    "private", "internal", "public", "protected", "data", "sealed", "abstract",
    "open", "enum", "value", "inner", "inline", "fun", "companion", "expect",
    "actual", "final", "annotation",
}
DECL = re.compile(r'^((?:[a-z]+\s+)*)(class|object|interface)\b\s*([A-Za-z_]\w*)?')
RETROFIT_HTTP = re.compile(
    r'^\s*@(?:retrofit2\.http\.)?(?:GET|POST|PUT|DELETE|PATCH|HEAD|OPTIONS|HTTP)\b')


def module_dirs(project_dir, root_module):
    """Return the directories of root_module and every project it depends on."""
    seen = set()
    todo = [root_module]
    while todo:
        module = todo.pop()
        if module in seen:
            continue
        seen.add(module)
        script = os.path.join(project_dir, module.strip(":").replace(":", os.sep), "build.gradle.kts")
        with open(script, encoding="utf-8") as f:
            todo.extend(PROJECT_DEP.findall(f.read()))
    return sorted(os.path.join(project_dir, m.strip(":").replace(":", os.sep)) for m in seen)


def parse_declarations(text):
    """Yield (name, kind, serializable, start, end) for each class-like declaration.

    Nesting is taken from indentation, which is how the code base is formatted.
    """
    pkg = re.search(r'^package\s+([\w.]+)', text, re.M)
    prefix = pkg.group(1) + "." if pkg else ""
    lines = text.splitlines()
    decls = []
    stack = []  # (indent, simple name)
    pending = False
    for i, raw in enumerate(lines):
        line = raw.strip()
        if not line or line.startswith("//") or line.startswith("*") or line.startswith("/*"):
            continue
        indent = len(raw) - len(raw.lstrip())
        rest = line
        annotated = False
        while rest.startswith("@") and not rest.startswith("@file:"):
            m = ANNOTATION.match(rest)
            if not m:
                break
            annotated = True
            if SERIALIZABLE.match(m.group(0)):
                pending = True
            rest = rest[m.end():]
        if annotated and not rest:
            continue
        m = DECL.match(rest)
        if m and set(m.group(1).split()) <= MODIFIERS:
            modifiers = set(m.group(1).split())
            name = m.group(3) or ("Companion" if "companion" in modifiers else None)
            if name:
                while stack and stack[-1][0] >= indent:
                    stack.pop()
                outer = "".join(n + "$" for _, n in stack)
                kind = m.group(2)
                decls.append([prefix + outer + name, kind, pending, i, len(lines), indent])
                stack.append((indent, name))
        pending = False
    # A declaration ends where the next one at the same or a lower indent starts.
    for a, decl in enumerate(decls):
        for later in decls[a + 1:]:
            if later[5] <= decl[5]:
                decl[4] = later[3]
                break
    for name, kind, ser, start, end, _ in decls:
        yield name, kind, ser, lines[start:end]


def scan_sources(dirs):
    serializables = []  # (fqn, kind)
    services = []  # fqn
    for module in dirs:
        for sub in ("src/main/java", "src/main/kotlin"):
            root = os.path.join(module, sub)
            for dirpath, _, files in os.walk(root):
                for fn in sorted(files):
                    if not fn.endswith(".kt"):
                        continue
                    with open(os.path.join(dirpath, fn), encoding="utf-8") as f:
                        text = f.read()
                    for name, kind, ser, body in parse_declarations(text):
                        if ser:
                            serializables.append((name, kind))
                        if kind == "interface" and "retrofit2" in text and any(
                                RETROFIT_HTTP.match(ln) for ln in body):
                            services.append(name)
    return sorted(set(serializables)), sorted(set(services))


def read_outputs(mapping_dir):
    in_output = set()
    with open(os.path.join(mapping_dir, "mapping.txt"), encoding="utf-8") as f:
        for line in f:
            if line[:1] not in (" ", "#") and line.rstrip().endswith(":"):
                in_output.add(line.split(" -> ", 1)[0])
    removed = set()
    with open(os.path.join(mapping_dir, "usage.txt"), encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if line and not line.startswith(" ") and not line.endswith(":"):
                removed.add(line)
    seeds = set()
    with open(os.path.join(mapping_dir, "seeds.txt"), encoding="utf-8") as f:
        for line in f:
            seeds.add(line.rstrip("\n"))
    return in_output, removed, seeds


def class_status(fqn, in_output, removed, seeds):
    if fqn in removed:
        return "removed by R8"
    if fqn not in in_output:
        return "not in the R8 output"
    if fqn not in seeds:
        return "not kept by a keep rule"
    return None


def has_seed(seeds, prefix):
    return any(s.startswith(prefix) for s in seeds)


def check_serializable(fqn, kind, in_output, removed, seeds):
    status = class_status(fqn, in_output, removed, seeds)
    if status and fqn not in in_output:
        return [status]
    problems = [status] if status else []
    if kind == "object":
        if fqn + ": " + fqn + " INSTANCE" not in seeds:
            problems.append("INSTANCE not kept")
        if fqn + ": kotlinx.serialization.KSerializer serializer()" not in seeds:
            problems.append("serializer() not kept")
    else:
        companion = re.compile(re.escape(fqn) + r': ' + re.escape(fqn) + r'\$(\w+) (\w+)$')
        names = [m.group(1) for m in map(companion.match, seeds) if m and m.group(1) == m.group(2)]
        if not names:
            problems.append("Companion field not kept")
        elif not any(has_seed(seeds, "%s$%s: kotlinx.serialization.KSerializer serializer(" % (fqn, n))
                     for n in names):
            problems.append("Companion.serializer() not kept")
    return problems


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--project-dir", default=os.path.dirname(here))
    parser.add_argument("--module", default=":app")
    parser.add_argument("--mapping-dir",
                        help="default: <module>/build/outputs/mapping/release")
    args = parser.parse_args()
    module_path = os.path.join(args.project_dir, args.module.strip(":").replace(":", os.sep))
    mapping_dir = args.mapping_dir or os.path.join(module_path, "build/outputs/mapping/release")
    for name in ("mapping.txt", "seeds.txt", "usage.txt"):
        if not os.path.isfile(os.path.join(mapping_dir, name)):
            sys.exit("missing %s in %s; run ./gradlew %s:minifyReleaseWithR8 first"
                     % (name, mapping_dir, args.module))

    serializables, services = scan_sources(module_dirs(args.project_dir, args.module))
    in_output, removed, seeds = read_outputs(mapping_dir)

    failures = []
    for fqn, kind in serializables:
        for problem in check_serializable(fqn, kind, in_output, removed, seeds):
            failures.append("@Serializable %s %s: %s" % (kind, fqn, problem))
    for fqn in services:
        problem = class_status(fqn, in_output, removed, seeds)
        if problem:
            failures.append("Retrofit service %s: %s" % (fqn, problem))

    print("Checked %d @Serializable classes and %d Retrofit services in %s"
          % (len(serializables), len(services), mapping_dir))
    if not serializables or not services:
        failures.append("found no @Serializable classes or Retrofit services; is the source scan broken?")
    if failures:
        print("\n".join("FAIL " + f for f in failures))
        print("%d problem(s). See app/proguard-rules.pro and docs/reference/android.md, "
              "\"Release build (R8)\"." % len(failures))
        return 1
    print("OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
