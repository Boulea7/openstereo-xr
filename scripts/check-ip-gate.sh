#!/usr/bin/env bash
# =============================================================================
# check-ip-gate.sh — OpenStereo 干净室 IP / 对标产品名词门禁（WP10）
#
# 扫描发布面文案与代码（app/、store/、README.md、PRIVACY.md、vibelab.yaml、
# tools/ 文本），命中 SPEC §7.5 / §13.3 词表中的对标商业产品名、GPL 红线仓库名
# 或第三方影视 / 游戏 IP 词即失败。docs/ 调研规格目录按 SPEC 约定白名单不扫描
# （对标名只允许出现在规格与门禁词表中）。
#
# 用法：
#   scripts/check-ip-gate.sh [repo-root]
# 退出码：0 = 未命中；1 = 命中或扫描错误。
#
# 本脚本与 scripts/ 下另外两个门禁均为 OpenStereo 原创 MIT 工具；
# tools/test_gate_scripts.py 用临时夹具测试本脚本（夹具在系统临时目录，
# 不把红线词写进仓内测试源码）。
# =============================================================================
set -euo pipefail

ROOT="${1:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
if [[ ! -d "$ROOT" ]]; then
  echo "[ip-gate] FAIL: root not found: $ROOT" >&2
  exit 2
fi
cd "$ROOT"

# 红线词表：前 11 个为任务/SPEC 明确枚举的对标产品与 GPL 红线仓库；
# 其余为高置信第三方影视/游戏 IP 词，防止商店文案与素材说明混入。
# 短词 MOON / NEX 用边界匹配，避免误伤 moonlit / next 等普通词。
LITERAL_PATTERNS=(
  'Depthray'
  '4XVR'
  'Skybox'
  'DeoVR'
  'Thru3D'
  'moonlight-android-xr'
  'immivio'
  'nightfall'
  'Marvel'
  'Disney'
  'Pixar'
  'Star Wars'
  'Avatar'
  'Minecraft'
  'Pokemon'
  'Pokémon'
  'Nintendo'
  'PlayStation'
  'Xbox'
  'Harry Potter'
  'Fortnite'
  'Call of Duty'
  'Netflix'
  'HBO Max'
)
BOUNDARY_PATTERNS=(
  '(^|[^A-Za-z0-9])MOON([^A-Za-z0-9]|$)'
  '(^|[^A-Za-z0-9])NEX([^A-Za-z0-9]|$)'
)

# 扫描的目标（存在才扫；临时夹具根可能只有部分文件）。
# 例外：tools/vibelab_rules.json 是自 vibelab-starter 原样 vendored 的平台规则
# 数据（MIT，已在 THIRD_PARTY_NOTICES.md §9 登记），其中 enums.tags_preset_keys
# 含官方标签显示名（如 Avatar），属于上游工具词表而非 OpenStereo 发布文案；
# 与本脚本自身词表放在 scripts/（不在 TARGETS）同理，不对该数据文件做 IP 文案扫描。
TARGETS=()
for t in app store README.md PRIVACY.md vibelab.yaml tools; do
  [[ -e "$t" ]] && TARGETS+=("$t")
done
if [[ ${#TARGETS[@]} -eq 0 ]]; then
  echo "[ip-gate] FAIL: no scan targets under $ROOT" >&2
  exit 2
fi

# 收集文本文件：跳过二进制素材、构建/虚拟环境/缓存与字体二进制。
mapfile -t FILES < <(
  find "${TARGETS[@]}" -type f \
    \( -name '*.kt' -o -name '*.kts' -o -name '*.java' -o -name '*.xml' \
       -o -name '*.md' -o -name '*.txt' -o -name '*.yaml' -o -name '*.yml' \
       -o -name '*.json' -o -name '*.py' -o -name '*.sh' -o -name '*.mjs' \
       -o -name '*.js' -o -name '*.css' -o -name '*.properties' -o -name '*.toml' \
       -o -name '*.list' \) \
    -not -path '*/build/*' -not -path '*/.gradle/*' -not -path '*/.venv/*' \
    -not -path '*/venv/*' -not -path '*/__pycache__/*' -not -path '*/fonts/*.ttf' \
    -not -path 'tools/vibelab_rules.json' -not -path '*/tools/vibelab_rules.json' \
    -print 2>/dev/null | sort
)

if [[ ${#FILES[@]} -eq 0 ]]; then
  echo "[ip-gate] WARN: no text files to scan under $ROOT"
  exit 0
fi

hits=0
scan_pattern() {
  local pattern="$1" label="$2"
  local out
  out="$(grep -nIE -e "$pattern" "${FILES[@]}" 2>/dev/null || true)"
  if [[ -n "$out" ]]; then
    echo "[ip-gate] FAIL: 命中红线词 $label ($pattern):"
    printf '%s\n' "$out" | sed 's/^/    /'
    hits=$((hits + 1))
  fi
}

for p in "${LITERAL_PATTERNS[@]}"; do
  scan_pattern "$p" "$p"
done
for p in "${BOUNDARY_PATTERNS[@]}"; do
  scan_pattern "$p" "boundary:$p"
done

if [[ "$hits" -gt 0 ]]; then
  echo "[ip-gate] FAIL: $hits 组红线词命中；请改用原创描述，docs/ 规格目录为白名单。" >&2
  exit 1
fi

echo "[ip-gate] PASS: 扫描 ${#FILES[@]} 个文本文件，${#LITERAL_PATTERNS[@]} 个字面词 + ${#BOUNDARY_PATTERNS[@]} 个边界词均未命中。"
