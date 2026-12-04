#!/usr/bin/env bash
# =============================================================================
# zero-leak-audit.sh — OpenStereo 提交前个人 / 网络 / 密钥泄漏审计（WP10）
#
# 扫描仓内文本（git 跟踪 + 未跟踪但未被 .gitignore 忽略的文件；非 git 夹具根
# 回退为 find），命中以下任一即失败：
#   1. 本机绝对路径 /Users/<真实用户名>（占位 /Users/<name> 不命中）；
#   2. 局域网 / Tailscale 地址（192.168.*、10.*、172.16-31.*、100.64/10 CGNAT）；
#   3. 私钥块与常见 key/token/password 赋值；
#   4. 真实邮箱（白名单：GitHub noreply、example.* 文档示例、{{占位符}} 行）。
#
# 用法：scripts/zero-leak-audit.sh [repo-root]
# 退出码：0 = 干净；1 = 发现泄漏；2 = 用法/环境错误。
# =============================================================================
set -euo pipefail

ROOT="${1:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
if [[ ! -d "$ROOT" ]]; then
  echo "[leak-audit] FAIL: root not found: $ROOT" >&2
  exit 2
fi
cd "$ROOT"

TEXT_EXTS='\.(kt|kts|java|xml|md|txt|yaml|yml|json|py|sh|mjs|js|css|properties|toml|list|gradle|cfg|conf)$'

# 候选文件：git 仓内取 tracked + 未跟踪未忽略；否则 find 文本文件。
list_files() {
  if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    git ls-files --cached --others --exclude-standard -z \
      | while IFS= read -r -d '' f; do
          [[ -f "$f" ]] && printf '%s\n' "$f"
        done
  else
    find . -type f \
      -not -path '*/.git/*' -not -path '*/build/*' -not -path '*/.gradle/*' \
      -not -path '*/.venv/*' -not -path '*/venv/*' -not -path '*/__pycache__/*' \
      -print
  fi
}

mapfile -t FILES < <(list_files | grep -E "$TEXT_EXTS|(^|/)LICENSE$" | sort -u)
if [[ ${#FILES[@]} -eq 0 ]]; then
  echo "[leak-audit] WARN: no text files to audit under $ROOT"
  exit 0
fi

# 每条规则：名称 + 正则（ERE）。邮箱规则在命中后再走白名单。
RULE_NAMES=(
  'home-absolute-path'
  'lan-or-tailscale-ip'
  'private-key-block'
  'secret-assignment'
  'email-address'
)
RULE_PATTERNS=(
  '/Users/[A-Za-z0-9._-]+'
  '\b(192\.168\.[0-9]{1,3}\.[0-9]{1,3}|10\.[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}|172\.(1[6-9]|2[0-9]|3[01])\.[0-9]{1,3}\.[0-9]{1,3}|100\.(6[4-9]|[7-9][0-9]|1[0-1][0-9]|12[0-7])\.[0-9]{1,3}\.[0-9]{1,3})\b'
  '-----BEGIN (RSA |OPENSSH |EC |DSA |PGP )?PRIVATE KEY-----'
  "(api[_-]?key|secret|token|password|passwd)[[:space:]]*[:=][[:space:]]*[\"']?[A-Za-z0-9_./+-]{12,}[\"']?"
  '[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}'
)

is_email_whitelisted() {
  local line="$1"
  case "$line" in
    *users.noreply.github.com*|*@example.com*|*@example.org*|*"{{"*|*noreply*)
      return 0 ;;
    *) return 1 ;;
  esac
}

total_hits=0
for idx in "${!RULE_NAMES[@]}"; do
  name="${RULE_NAMES[$idx]}"
  pattern="${RULE_PATTERNS[$idx]}"
  while IFS= read -r hit; do
    [[ -z "$hit" ]] && continue
    file="${hit%%:*}"
    rest="${hit#*:}"
    lineno="${rest%%:*}"
    line="${rest#*:}"
    if [[ "$name" == 'email-address' ]] && is_email_whitelisted "$line"; then
      continue
    fi
    echo "[leak-audit] FAIL [$name] $file:$lineno"
    printf '    %s\n' "$line" | cut -c1-240
    total_hits=$((total_hits + 1))
  done < <(grep -nIE -e "$pattern" "${FILES[@]}" 2>/dev/null || true)
done

if [[ "$total_hits" -gt 0 ]]; then
  echo "[leak-audit] FAIL: 发现 $total_hits 处疑似泄漏；请移除真实路径/IP/密钥/邮箱或改用占位符。" >&2
  exit 1
fi

echo "[leak-audit] PASS: 审计 ${#FILES[@]} 个文本文件，未发现本机路径 / 内网 IP / 密钥 / 真实邮箱。"
