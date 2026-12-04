#!/usr/bin/env bash
# =============================================================================
# verify-licenses.sh — OpenStereo 运行时依赖许可门禁（WP10）
#
# 解析 debugRuntimeClasspath 依赖树（优先 app/build/deps/debugRuntimeClasspath.txt，
# 可由 `./gradlew :app:dependencies --configuration debugRuntimeClasspath` 生成；
# 不存在时回退解析 gradle/libs.versions.toml 与 app/build.gradle.kts 的直接依赖），
# 与 tools/license-ledger.tsv 台账逐条匹配：
#   - 每个运行时坐标必须有台账行，且许可族不得是 GPL/AGPL/LGPL/CDDL；
#   - JUnit 的 EPL-1.0 只允许出现在 test 作用域（testImplementation / androidTest）；
#   - PICO Spatial SDK 为专有 EULA，允许运行时但台账显式登记。
#
# 用法：scripts/verify-licenses.sh [repo-root]
# 退出码：0 = 通过；1 = 发现 copyleft / 未台账化运行时坐标；2 = 环境错误。
# =============================================================================
set -euo pipefail

ROOT="${1:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
if [[ ! -d "$ROOT" ]]; then
  echo "[license-gate] FAIL: root not found: $ROOT" >&2
  exit 2
fi

python3 -I - "$ROOT" <<'PY'
import re
import sys
from pathlib import Path

root = Path(sys.argv[1]).resolve()
ledger_path = root / "tools" / "license-ledger.tsv"
if not ledger_path.is_file():
    print(f"[license-gate] FAIL: ledger missing: {ledger_path}")
    sys.exit(2)

COPYLEFT = ("GPL", "AGPL", "LGPL", "CDDL")
# EPL 是弱 copyleft：仅允许测试作用域（JUnit），运行时出现即失败。
WEAK_COPYLEFT = ("EPL",)

# ---- 1. 读台账 -------------------------------------------------------------
ledger = []  # (regex, license, scope, note)
for raw in ledger_path.read_text(encoding="utf-8").splitlines():
    line = raw.strip()
    if not line or line.startswith("#"):
        continue
    parts = [p.strip() for p in raw.split("\t") if p.strip()]
    if len(parts) < 3:
        print(f"[license-gate] FAIL: bad ledger row: {raw!r}")
        sys.exit(2)
    pattern, license_family, scope = parts[0], parts[1], parts[2]
    note = parts[3] if len(parts) > 3 else ""
    try:
        rx = re.compile(pattern)
    except re.error as exc:
        print(f"[license-gate] FAIL: bad ledger regex {pattern!r}: {exc}")
        sys.exit(2)
    ledger.append((rx, license_family, scope.lower(), note))

def ledger_match(coord: str, scope: str):
    """返回 (license, row_scope)；scope=runtime 时只接受 runtime/both 台账行。"""
    for rx, lic, row_scope, _note in ledger:
        if rx.search(coord):
            if scope == "runtime" and row_scope not in ("runtime", "both"):
                continue
            return lic, row_scope
    return None, None

# ---- 2. 收集坐标 -----------------------------------------------------------
runtime_coords: set[str] = set()
test_coords: set[str] = set()
source = ""

report = root / "app" / "build" / "deps" / "debugRuntimeClasspath.txt"
if report.is_file():
    source = str(report.relative_to(root))
    text = report.read_text(encoding="utf-8", errors="replace")
    for m in re.finditer(r"([A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+):[0-9][^:\s()]*", text):
        runtime_coords.add(m.group(1))
else:
    # 回退：解析版本目录 + build.gradle.kts 的直接依赖与作用域。
    source = "gradle/libs.versions.toml + app/build.gradle.kts (declared)"
    catalog = root / "gradle" / "libs.versions.toml"
    alias_coord: dict[str, str] = {}
    versions: dict[str, str] = {}
    if catalog.is_file():
        cat = catalog.read_text(encoding="utf-8")
        in_versions = False
        for line in cat.splitlines():
            s = line.strip()
            if s.startswith("[versions]"):
                in_versions = True
                continue
            if s.startswith("["):
                in_versions = False
            mv = re.match(r'([A-Za-z0-9_-]+)\s*=\s*"([^"]+)"', s)
            if in_versions and mv:
                versions[mv.group(1)] = mv.group(2)
        for m in re.finditer(
            r'([A-Za-z0-9_-]+)\s*=\s*\{\s*group\s*=\s*"([^"]+)"\s*,\s*name\s*=\s*"([^"]+)"\s*,\s*version\s*=\s*(?:"([^"]+)"|ref\s*=\s*"([^"]+)")',
            cat,
        ):
            alias, group, name, literal, ref = m.groups()
            version = literal or versions.get(ref or "", "")
            alias_coord[alias.replace("-", ".")] = f"{group}:{name}"
            alias_coord[alias] = f"{group}:{name}"
    gradle = root / "app" / "build.gradle.kts"
    if gradle.is_file():
        gtext = gradle.read_text(encoding="utf-8")
        dep_re = re.compile(
            r"(?P<cfg>[A-Za-z]+(?:Implementation|Api|CompileOnly|RuntimeOnly))\s*\(\s*"
            r'(?:libs\.(?P<alias>[A-Za-z0-9_.]+)|"(?P<coord>[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+:[^"]+)")'
        )
        for m in dep_re.finditer(gtext):
            cfg = m.group("cfg")
            coord = m.group("coord")
            if not coord:
                key = m.group("alias") or ""
                coord = alias_coord.get(key) or alias_coord.get(key.replace(".", "-"))
            if not coord:
                continue
            coord_ga = ":".join(coord.split(":")[:2])
            if cfg.startswith(("test", "androidTest")):
                test_coords.add(coord_ga)
            elif cfg in ("implementation", "api", "runtimeOnly"):
                runtime_coords.add(coord_ga)

# 直接字面量坐标（build.gradle.kts 中 "group:artifact:version" 形式，如 LiteRT）。
gradle = root / "app" / "build.gradle.kts"
if gradle.is_file() and report.is_file() is False:
    gtext = gradle.read_text(encoding="utf-8")
    for m in re.finditer(r'"([A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+):[0-9][^"]*"', gtext):
        runtime_coords.add(m.group(1))

# ---- 3. 断言 ---------------------------------------------------------------
failures: list[str] = []
copyleft_runtime: list[str] = []
unledgered: list[str] = []

for coord in sorted(runtime_coords):
    lic, _row_scope = ledger_match(coord, "runtime")
    if lic is None:
        unledgered.append(coord)
        continue
    if any(fam in lic.upper() for fam in COPYLEFT):
        copyleft_runtime.append(f"{coord} -> {lic}")
    if any(fam in lic.upper() for fam in WEAK_COPYLEFT):
        copyleft_runtime.append(f"{coord} -> {lic} (EPL in runtime)")

# 测试作用域中的 EPL（JUnit）必须登记为 test；若台账把 JUnit 标成 runtime 也报错。
for coord in sorted(test_coords):
    lic, row_scope = ledger_match(coord, "test")
    if lic is None:
        failures.append(f"test coordinate without ledger row: {coord}")
    elif any(fam in lic.upper() for fam in COPYLEFT):
        failures.append(f"copyleft test dependency: {coord} -> {lic}")

# 结构断言：JUnit 只允许出现在测试配置（回退解析路径才有 test_coords）。
if test_coords and not any(c.startswith("junit:junit") for c in test_coords):
    failures.append("JUnit 4 must remain a test-only dependency (testImplementation(libs.junit)).")

if unledgered:
    failures.append("runtime coordinates missing from tools/license-ledger.tsv:\n    "
                    + "\n    ".join(unledgered))
if copyleft_runtime:
    failures.append("copyleft/EPL runtime dependencies forbidden:\n    "
                    + "\n    ".join(copyleft_runtime))

print(f"[license-gate] source={source}")
print(f"[license-gate] runtime coordinates={len(runtime_coords)} test coordinates={len(test_coords)} ledger rows={len(ledger)}")
if failures:
    for f in failures:
        print(f"[license-gate] FAIL: {f}", file=sys.stderr)
    print("[license-gate] FAIL: 许可门禁未通过。", file=sys.stderr)
    sys.exit(1)

print("[license-gate] PASS: 运行时依赖无 GPL/AGPL/LGPL/CDDL/EPL；JUnit EPL 仅测试；PICO SDK 专有 EULA 已登记。")
PY
