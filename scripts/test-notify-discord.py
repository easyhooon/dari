#!/usr/bin/env python3
"""Offline tests for the daily Discord stats summary."""

import datetime as dt
import importlib.util
import io
import json
import os
import runpy
import sys
import tempfile
import unittest
from unittest import mock
from pathlib import Path


spec = importlib.util.spec_from_file_location("notify_discord", Path(__file__).with_name("notify-discord.py"))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

RELEASES = [
    {"tag_name": "2.1.4", "draft": False, "assets": []},
    {"tag_name": "2.1.3", "draft": False, "assets": [
        {"name": "Dari-2.1.3-arm64.dmg", "download_count": 2},
        {"name": "Dari-2.1.3-arm64.dmg.sha256", "download_count": 2},
        {"name": "Dari-2.1.3-x64.exe", "download_count": 1},
        {"name": "Dari-2.1.3-x64.msi", "download_count": 1},
    ]},
    {"tag_name": "2.1.2", "draft": False, "assets": [{"name": "Dari-2.1.2-arm64.dmg", "download_count": 3}]},
    {"tag_name": "2.2.0", "draft": True, "assets": [{"name": "Dari-2.2.0-arm64.dmg", "download_count": 9}]},
]


class NotifyDiscordTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.scarf = Path(self.tmp.name) / "scarf.csv"
        self.stats = Path(self.tmp.name) / "stats.csv"
        self.now = dt.datetime(2026, 10, 15, 0, 7, tzinfo=dt.timezone.utc)
        self.print = self.enterContext(mock.patch("builtins.print"))

    def test_installer_counts_skip_checksums_and_drafts(self):
        self.assertEqual(module.installer_counts(RELEASES), (7, ("2.1.3", 4)))

    def test_first_run_has_no_baseline(self):
        payload = module.run(self.now, self.scarf, self.stats, (35, 6, ("2.1.3", 3)), None)
        embed, = payload["embeds"]
        self.assertEqual(payload["allowed_mentions"], {"parse": []})
        self.assertEqual(embed["title"], "📊 Dari 일일 통계 — 10월 15일")
        self.assertEqual(embed["description"], "2026-10-15 09:07 KST 관측")
        self.assertEqual(embed["color"], module.EMBED_COLOR)
        self.assertEqual(embed["fields"], [
            {"name": "📦 Maven Central (Scarf)", "value": "• 30일 요청 합계: 오늘 샘플 실패\n• 대상: `io.github.easyhooon:dari`", "inline": False},
            {"name": "⭐ GitHub", "value": "• Stars: **35개** (첫 관측)", "inline": False},
            {"name": "🖥️ 데스크톱 앱 설치 파일", "value": "• 누적 다운로드: **6회** (첫 관측)\n• 최신 버전 `2.1.3`: **3회**", "inline": False},
        ])
        self.assertEqual(json.loads(self.print.call_args.args[0]), payload)

    def test_deltas_against_previous_dates(self):
        self.scarf.write_text("observed_utc,rolling_30d_downloads\n2026-10-13T06:17:00Z,182\n"
                              "2026-10-15T00:07:30Z,190\n", encoding="utf-8")
        self.stats.write_text("observed_utc,stars,installer_downloads\n2026-10-14T00:07:00Z,34,5\n"
                              "2026-10-15T00:01:00Z,99,99\n", encoding="utf-8")
        payload = module.run(self.now, self.scarf, self.stats, (35, 6, ("2.1.3", 3)), None)
        embed, = payload["embeds"]
        self.assertIn("• 30일 요청 합계: **190건** (10/13 관측 대비 +8)", embed["fields"][0]["value"])
        self.assertIn("• Stars: **35개** (전일 대비 +1)", embed["fields"][1]["value"])
        self.assertIn("• 누적 다운로드: **6회** (전일 대비 +1)", embed["fields"][2]["value"])
        self.assertIn("• 최신 버전 `2.1.3`: **3회**", embed["fields"][2]["value"])
        self.assertIn("사용자 수가 아니며", embed["footer"]["text"])
        self.assertIn("변화량은 그날 다운로드 수가 아닙니다.", embed["footer"]["text"])
        self.assertEqual(len(module.read_stats(self.stats)), 2)

    def test_rounded_or_failed_sample_does_not_report_old_same_day_count(self):
        self.scarf.write_text("observed_utc,rolling_30d_downloads\n2026-10-14T00:07:00Z,170\n"
                              "2026-10-15T00:01:00Z,190\n", encoding="utf-8")
        before = self.scarf.read_bytes()
        for status, expected in (("rounded", "정확한 수치 없음 (배지 축약값으로 수집 건너뜀)"),
                                 ("failed", "오늘 샘플 실패")):
            with self.subTest(status=status):
                payload = module.run(self.now, self.scarf, self.stats, (35, 6, None), None, status)
                fields = payload["embeds"][0]["fields"]
                self.assertIn(expected, fields[0]["value"])
                self.assertNotIn("**190건**", fields[0]["value"])
                self.assertIn("• Stars: **35개**", fields[1]["value"])
                self.assertNotIn("최신 버전", fields[2]["value"])
                self.assertEqual(self.scarf.read_bytes(), before)

    def test_rounded_sample_without_history_still_records_repo_stats(self):
        payload = module.run(self.now, self.scarf, self.stats, (35, 6, None), None, "rounded")
        scarf_value = payload["embeds"][0]["fields"][0]["value"]
        self.assertIn("정확한 수치 없음", scarf_value)
        self.assertNotIn("오늘 샘플 실패", scarf_value)
        self.assertEqual(module.read_stats(self.stats), [(self.now, 35, 6)])
        self.assertFalse(self.scarf.exists())


    def test_identifiers_are_inline_code_and_payload_limits_are_checked(self):
        payload = module.run(self.now, self.scarf, self.stats, (35, 6, ("react_native_0.2.0", 3)), None)
        self.assertIn("`react_native_0.2.0`", payload["embeds"][0]["fields"][2]["value"])
        self.assertEqual(module.code_label("a`b\nc"), "`ab c` (표시용 축약)")
        self.assertEqual(module.code_label("a" * 1024), "`" + "a" * 199 + "…` (표시용 축약)")
        module.validate_payload(payload)
        payload["embeds"][0]["fields"][0]["value"] = "x" * 1025
        with self.assertRaisesRegex(ValueError, "limits or mentions"):
            module.validate_payload(payload)
        payload["embeds"][0]["fields"][0]["value"] = "valid"
        payload["allowed_mentions"]["parse"] = ["everyone"]
        with self.assertRaisesRegex(ValueError, "limits or mentions"):
            module.validate_payload(payload)

    def test_webhook_posts_one_embed_without_mentions(self):
        webhook = "https://discord.invalid/api/webhooks/example-token"
        with mock.patch.object(module.urllib.request, "urlopen", return_value=io.BytesIO(
                b'{"id":"123","timestamp":"2026-10-15T00:07:00Z"}')) as urlopen:
            payload = module.run(self.now, self.scarf, self.stats, (35, 6, ("tag_name", 3)), webhook)
        request, = urlopen.call_args.args
        self.assertEqual(request.full_url, webhook + "?wait=true")
        self.assertEqual(request.get_method(), "POST")
        self.assertEqual(json.loads(request.data), payload)
        self.assertEqual(payload["allowed_mentions"], {"parse": []})
        self.assertNotIn("content", payload)
        self.assertEqual(len(payload["embeds"]), 1)
        urlopen.assert_called_once()
        self.assertNotIn(webhook, str(self.print.call_args))

    def test_cli_dry_run_uses_workflow_arguments_without_posting(self):
        script = str(Path(__file__).with_name("notify-discord.py"))
        args = [script, "--dry-run", "--scarf-status", "rounded",
                "--scarf-path", str(self.scarf), "--stats-path", str(self.stats)]
        def open_fixture(request, **_kwargs):
            self.assertEqual(request.get_method(), "GET")
            if request.full_url.endswith("/repos/easyhooon/dari"):
                result = {"stargazers_count": 35}
            elif "/releases?" in request.full_url:
                result = RELEASES
            else:
                self.fail("Unexpected request")
            return io.BytesIO(json.dumps(result).encode())
        with mock.patch.object(sys, "argv", args), mock.patch.dict(os.environ, {"DISCORD_WEBHOOK_URL": "https://discord.invalid"}), \
                mock.patch.object(module.urllib.request, "urlopen", side_effect=open_fixture) as urlopen:
            runpy.run_path(script, run_name="__main__")
        self.assertEqual(urlopen.call_count, 2)
        payload = json.loads(self.print.call_args.args[0])
        self.assertIn("정확한 수치 없음", payload["embeds"][0]["fields"][0]["value"])
        self.assertIn("**7회**", payload["embeds"][0]["fields"][2]["value"])
        self.assertEqual(payload["allowed_mentions"], {"parse": []})


if __name__ == "__main__":
    unittest.main()
