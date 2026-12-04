#!/usr/bin/env python3
"""WP10 门禁脚本的临时夹具测试：check-ip-gate / zero-leak-audit / verify-licenses。

运行：``python3 -I tools/test_gate_scripts.py``（仅标准库 + unittest）。

红线词 / 泄漏样本在本文件中一律用字符串拼接构造，避免门禁扫描 tools/ 时
把测试夹具自身的字面量误判为仓库泄漏；真正的坏内容只写入 TemporaryDirectory。
"""

from __future__ import annotations

import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[1]
SCRIPTS_DIR = REPO_ROOT / "scripts"

# 拆分构造，保证本源码文件不出现完整红线词 / 泄漏特征（含标识符与密钥标记）。
SPLIT_BRAND = "Depth" + "ray"
SPLIT_SHORT_A = "MO" + "ON"
SPLIT_SHORT_B = "N" + "EX"
HOME_LEAK = "/Users/" + "tester-home/Android"
LAN_LEAK = "192.168." + "1.2.3"
TAILSCALE_LEAK = "100." + "101.102.103"
BAD_EMAIL = "alice" + "@" + "private-mail.example"  # 非 example.com/org 白名单域
KEY_MARKER = "-----BEGIN " + "OPENSSH " + "PRIVATE KEY-----"


def run_gate(script: str, root: Path) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["bash", str(SCRIPTS_DIR / script), str(root)],
        capture_output=True,
        text=True,
        timeout=60,
        env={**os.environ, "PYTHONIOENCODING": "utf-8"},
    )


class CheckIpGateScriptTest(unittest.TestCase):
    def test_detects_banned_product_name(self) -> None:
        with tempfile.TemporaryDirectory(prefix="ip-gate-bad-") as tmp:
            root = Path(tmp)
            (root / "README.md").write_text(
                f"# Demo\n\nThis app clones {SPLIT_BRAND} features.\n", encoding="utf-8"
            )
            result = run_gate("check-ip-gate.sh", root)
            self.assertNotEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("ip-gate", result.stdout + result.stderr)
            self.assertIn(SPLIT_BRAND, result.stdout)

    def test_boundary_short_tokens(self) -> None:
        with tempfile.TemporaryDirectory(prefix="ip-gate-boundary-") as tmp:
            root = Path(tmp)
            readme = root / "README.md"
            # 含短词前缀的普通单词（N-E-X-T）不是整词，不应命中边界规则。
            readme.write_text("NEXT generation player\n", encoding="utf-8")
            ok = run_gate("check-ip-gate.sh", root)
            self.assertEqual(ok.returncode, 0, ok.stdout + ok.stderr)

            readme.write_text(f"{SPLIT_SHORT_B} player\n", encoding="utf-8")
            bad_nex = run_gate("check-ip-gate.sh", root)
            self.assertNotEqual(bad_nex.returncode, 0, bad_nex.stdout + bad_nex.stderr)

            readme.write_text(f"{SPLIT_SHORT_A} theater\n", encoding="utf-8")
            bad_moon = run_gate("check-ip-gate.sh", root)
            self.assertNotEqual(bad_moon.returncode, 0, bad_moon.stdout + bad_moon.stderr)

    def test_clean_fixture_passes(self) -> None:
        with tempfile.TemporaryDirectory(prefix="ip-gate-clean-") as tmp:
            root = Path(tmp)
            (root / "README.md").write_text(
                "# OpenStereo\n\n本地 2D 一键变立体，全程离线。\n", encoding="utf-8"
            )
            (root / "vibelab.yaml").write_text("app:\n  name: OpenStereo\n", encoding="utf-8")
            result = run_gate("check-ip-gate.sh", root)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("PASS", result.stdout)

    def test_real_repo_passes(self) -> None:
        result = run_gate("check-ip-gate.sh", REPO_ROOT)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


class ZeroLeakAuditScriptTest(unittest.TestCase):
    def test_detects_home_path_and_lan_ip(self) -> None:
        with tempfile.TemporaryDirectory(prefix="leak-bad-") as tmp:
            root = Path(tmp)
            (root / "config.txt").write_text(f"sdk.dir={HOME_LEAK}\n", encoding="utf-8")
            r1 = run_gate("zero-leak-audit.sh", root)
            self.assertNotEqual(r1.returncode, 0, r1.stdout + r1.stderr)
            self.assertIn("home-absolute-path", r1.stdout)

            (root / "net.txt").write_text(f"host={LAN_LEAK}\n", encoding="utf-8")
            r2 = run_gate("zero-leak-audit.sh", root)
            self.assertNotEqual(r2.returncode, 0, r2.stdout + r2.stderr)
            self.assertIn("lan-or-tailscale-ip", r2.stdout)

            (root / "tail.txt").write_text(f"tailscale={TAILSCALE_LEAK}\n", encoding="utf-8")
            r3 = run_gate("zero-leak-audit.sh", root)
            self.assertNotEqual(r3.returncode, 0, r3.stdout + r3.stderr)

    def test_detects_real_email_but_whitelists_noreply_and_placeholders(self) -> None:
        with tempfile.TemporaryDirectory(prefix="leak-mail-bad-") as tmp:
            root = Path(tmp)
            (root / "contact.txt").write_text(f"mail={BAD_EMAIL}\n", encoding="utf-8")
            bad = run_gate("zero-leak-audit.sh", root)
            self.assertNotEqual(bad.returncode, 0, bad.stdout + bad.stderr)
            self.assertIn("email-address", bad.stdout)

        # 白名单样本必须在干净根里验证（同一根里的坏邮箱会被一并扫出）。
        with tempfile.TemporaryDirectory(prefix="leak-mail-ok-") as tmp:
            root = Path(tmp)
            (root / "ok.txt").write_text(
                "noreply=145515129+Boulea7@users.noreply.github.com\n"
                "owner={{联系邮箱}} url={{隐私政策网址}}\n"
                "home=$HOME/Developer/Personal/openstereo-xr\n",
                encoding="utf-8",
            )
            ok = run_gate("zero-leak-audit.sh", root)
            self.assertEqual(ok.returncode, 0, ok.stdout + ok.stderr)

    def test_detects_private_key_and_secret_assignment(self) -> None:
        with tempfile.TemporaryDirectory(prefix="leak-secret-") as tmp:
            root = Path(tmp)
            (root / "key.pem.txt").write_text(
                KEY_MARKER + "\n" + "A" * 64 + "\n",
                encoding="utf-8",
            )
            r1 = run_gate("zero-leak-audit.sh", root)
            self.assertNotEqual(r1.returncode, 0, r1.stdout + r1.stderr)
            self.assertIn("private-key-block", r1.stdout)

            (root / "env.txt").write_text(
                "api_key=" + '"' + ("b" * 32) + '"' + "\n", encoding="utf-8"
            )
            r2 = run_gate("zero-leak-audit.sh", root)
            self.assertNotEqual(r2.returncode, 0, r2.stdout + r2.stderr)
            self.assertIn("secret-assignment", r2.stdout)

    def test_real_repo_passes(self) -> None:
        result = run_gate("zero-leak-audit.sh", REPO_ROOT)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


class VerifyLicensesScriptTest(unittest.TestCase):
    def _fixture_root(self, tmp: str, ledger_row: str, gradle_dep: str) -> Path:
        root = Path(tmp)
        tools = root / "tools"
        tools.mkdir(parents=True)
        (tools / "license-ledger.tsv").write_text(
            "# fixture ledger\n" + ledger_row + "\n", encoding="utf-8"
        )
        app = root / "app"
        app.mkdir(parents=True)
        (app / "build.gradle.kts").write_text(
            "dependencies {\n" + gradle_dep + "\n}\n", encoding="utf-8"
        )
        return root

    def test_clean_permissive_runtime_passes(self) -> None:
        with tempfile.TemporaryDirectory(prefix="lic-ok-") as tmp:
            root = self._fixture_root(
                tmp,
                "^com\\.example\\.ok\tApache-2.0\truntime\tfixture",
                'implementation("com.example.ok:lib:1.0.0")',
            )
            result = run_gate("verify-licenses.sh", root)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("PASS", result.stdout)

    def test_copyleft_runtime_fails(self) -> None:
        with tempfile.TemporaryDirectory(prefix="lic-gpl-") as tmp:
            root = self._fixture_root(
                tmp,
                "^com\\.example\\.gpl\tGPL-3.0\truntime\tfixture",
                'implementation("com.example.gpl:lib:1.0.0")',
            )
            result = run_gate("verify-licenses.sh", root)
            self.assertNotEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("GPL", result.stderr + result.stdout)

    def test_unledgered_runtime_fails(self) -> None:
        with tempfile.TemporaryDirectory(prefix="lic-unknown-") as tmp:
            root = self._fixture_root(
                tmp,
                "^com\\.example\\.ok\tApache-2.0\truntime\tfixture",
                'implementation("com.example.mystery:lib:1.0.0")',
            )
            result = run_gate("verify-licenses.sh", root)
            self.assertNotEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("missing from tools/license-ledger", result.stderr + result.stdout)

    def test_real_repo_passes(self) -> None:
        result = run_gate("verify-licenses.sh", REPO_ROOT)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("PASS", result.stdout)


if __name__ == "__main__":
    unittest.main(verbosity=2)
