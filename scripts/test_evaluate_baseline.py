import json
import tempfile
import unittest
from pathlib import Path

from scripts.evaluate_baseline import (
    MetricResult,
    compute_scores,
    evaluate_gate_violations,
    evaluate_metric_status,
    find_node_center_by_keywords,
    find_spectator_button_center,
    parse_am_start_total_time_ms,
    parse_gfxinfo_output,
    parse_jacoco_xml,
    parse_lint_xml,
    parse_meminfo_output,
    scan_security_metrics,
)


class TestEvaluateBaseline(unittest.TestCase):
    def test_evaluate_metric_status_types(self):
        m_high = {"type": "higher_is_better", "pass_min": 80.0, "warn_min": 60.0}
        self.assertEqual(evaluate_metric_status(m_high, 80.0), "PASS")
        self.assertEqual(evaluate_metric_status(m_high, 65.0), "WARN")
        self.assertEqual(evaluate_metric_status(m_high, 59.9), "FAIL")
        self.assertEqual(evaluate_metric_status(m_high, None), "SKIPPED")

        m_low = {"type": "lower_is_better", "pass_max": 10.0, "warn_max": 25.0}
        self.assertEqual(evaluate_metric_status(m_low, 10.0), "PASS")
        self.assertEqual(evaluate_metric_status(m_low, 15.0), "WARN")
        self.assertEqual(evaluate_metric_status(m_low, 30.0), "FAIL")

        m_range = {
            "type": "range",
            "pass_min": 25.0,
            "pass_max": 80.0,
            "warn_min": 10.0,
            "warn_max": 95.0,
        }
        self.assertEqual(evaluate_metric_status(m_range, 50.0), "PASS")
        self.assertEqual(evaluate_metric_status(m_range, 15.0), "WARN")
        self.assertEqual(evaluate_metric_status(m_range, 90.0), "WARN")
        self.assertEqual(evaluate_metric_status(m_range, 0.0), "FAIL")
        self.assertEqual(evaluate_metric_status(m_range, 100.0), "FAIL")

    def test_compute_scores_weighted_with_skipped(self):
        baseline = {
            "scoring": {
                "status_scores": {"PASS": 100, "WARN": 70, "FAIL": 30},
                "grades": [
                    {"grade": "S", "min_score": 95},
                    {"grade": "A", "min_score": 85},
                    {"grade": "B", "min_score": 75},
                    {"grade": "C", "min_score": 60},
                    {"grade": "D", "min_score": 0},
                ],
            },
            "dimensions": {
                "functionality": {"label": "功能", "weight": 0.5},
                "quality": {"label": "质量", "weight": 0.5},
            },
        }
        results = [
            MetricResult("a", "functionality", "A", "%", 100.0, "PASS", 100.0, ""),
            MetricResult("b", "functionality", "B", "%", 50.0, "WARN", 70.0, ""),
            MetricResult("c", "quality", "C", "个", 0.0, "PASS", 100.0, ""),
            MetricResult("d", "quality", "D", "ms", None, "SKIPPED", None, ""),
        ]
        summary = compute_scores(baseline, results)
        self.assertEqual(summary["dimensions"]["functionality"]["score"], 85.0)
        self.assertEqual(summary["dimensions"]["quality"]["score"], 100.0)
        self.assertEqual(summary["overall_score"], 92.5)
        self.assertEqual(summary["overall_grade"], "A")

    def test_parse_gfxinfo_with_framestats(self):
        sample = """
Total frames rendered: 120
Janky frames: 6 (5.00%)
50th percentile: 6ms
90th percentile: 11ms
95th percentile: 14ms
99th percentile: 22ms
---PROFILEDATA---
Flags,IntendedVsync,Vsync,OldestInputEvent,NewestInputEvent,HandleInputStart,AnimationStart,PerformTraversalsStart,DrawStart,SyncQueued,SyncStart,IssueDrawCommandsStart,SwapBuffers,FrameCompleted,DequeueBufferDuration,QueueBufferDuration,GpuCompleted,
0,1000000000,1000000000,0,0,0,1001000000,1002000000,1003000000,1004000000,1004500000,1005000000,1006000000,1007500000,0,0,0,
0,2000000000,2000000000,0,0,0,2001000000,2002000000,2003000000,2004000000,2004500000,2005000000,2006000000,2012000000,0,0,0,
0,3000000000,3000000000,0,0,0,3001000000,3002000000,3003000000,3004000000,3004500000,3005000000,3006000000,3750000000,0,0,0,
---PROFILEDATA---
"""
        parsed = parse_gfxinfo_output(sample)
        self.assertEqual(parsed["total_frames"], 120)
        self.assertEqual(parsed["janky_pct"], 5.0)
        self.assertEqual(parsed["framestats_samples"], 3)
        self.assertEqual(parsed["frozen_frames"], 1)
        self.assertEqual(parsed["p95_ms"], 14.0)

        # 无官方汇总行时回退使用 PROFILEDATA 估算
        no_summary_sample = "\n".join(
            line for line in sample.splitlines() if "percentile:" not in line
        )
        fallback = parse_gfxinfo_output(no_summary_sample)
        self.assertEqual(fallback["frozen_frames"], 1)
        self.assertEqual(fallback["p95_ms"], 750.0)

    def test_parse_meminfo_and_am_start(self):
        mem_sample = """
 App Summary
                       Pss(KB)                        Rss(KB)
                        ------                         ------
           Java Heap:    24576                          32000
         Native Heap:    16384                          18000
                Code:    10240                          12000
               Stack:      512                            512
            Graphics:    51200                          51200
       Private Other:     2048
              System:     4096
             Unknown:     1024

           TOTAL PSS:   110080            TOTAL RSS:   130000
"""
        mem = parse_meminfo_output(mem_sample)
        self.assertEqual(mem["total_pss_mb"], 107.5)
        self.assertEqual(mem["java_heap_mb"], 24.0)
        self.assertEqual(mem["native_heap_mb"], 16.0)
        self.assertEqual(mem["graphics_mb"], 50.0)

        am_out = "Starting: Intent { cmp=com.mgss.haunteddorm.debug/.MainActivity }\nStatus: ok\nTotalTime: 842\nComplete\n"
        self.assertEqual(parse_am_start_total_time_ms(am_out), 842)

    def test_parse_lint_and_jacoco_xml(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp_dir = Path(tmp)
            lint_xml = tmp_dir / "lint.xml"
            lint_xml.write_text(
                '<issues format="6">'
                '<issue id="MissingTranslation" severity="Warning" category="Correctness:Messages" summary="Missing"/>'
                '<issue id="NewApi" severity="Error" category="Correctness" summary="API"/>'
                '<issue id="TrustAllX509TrustManager" severity="Warning" category="Security" summary="Insecure TLS"/>'
                '</issues>',
                encoding="utf-8",
            )
            lint = parse_lint_xml(lint_xml)
            self.assertEqual(lint["errors"], 1)
            self.assertEqual(lint["warnings"], 2)
            self.assertEqual(lint["security_issues"], 1)

            jacoco_xml = tmp_dir / "jacoco.xml"
            jacoco_xml.write_text(
                '<report name="debug">'
                '<package name="com/mgss/haunteddorm/game/engine">'
                '<counter type="LINE" missed="20" covered="80"/>'
                '<counter type="BRANCH" missed="10" covered="10"/>'
                '</package>'
                '<package name="com/mgss/haunteddorm/ui">'
                '<counter type="LINE" missed="100" covered="0"/>'
                '</package>'
                '</report>',
                encoding="utf-8",
            )
            cov = parse_jacoco_xml(jacoco_xml)
            self.assertEqual(cov["line_coverage_pct"], 80.0)
            self.assertEqual(cov["branch_coverage_pct"], 50.0)

    def test_find_spectator_button_center(self):
        layout = json.dumps(
            [
                {
                    "type": "APPLICATION",
                    "content": [
                        {"text": "开始躺平", "center": "[540, 2040]"},
                        {
                            "bounds": "[901,1272][1048,1467]",
                            "center": "[974,1369]",
                            "children": [
                                {"content-desc": "AI 观战", "center": "[974,1345]"},
                                {"text": "1x", "center": "[750,212]"},
                            ],
                        },
                    ],
                }
            ]
        )
        self.assertEqual(find_spectator_button_center(layout), (974, 1345))
        self.assertEqual(find_node_center_by_keywords(layout, ("1x", "2x")), (750, 212))

    def test_scan_security_metrics_vulnerable_and_hardened(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "app/src/main/res/xml").mkdir(parents=True)
            (root / "app/src/main/kotlin/com/mgss/haunteddorm/update").mkdir(parents=True)

            # 1. Vulnerable virtual repo
            (root / "app/build.gradle.kts").write_text(
                """
                val x = rootProject.file("keystore.properties")
                android {
                  defaultConfig { minSdk = 26 }
                  buildTypes {
                    release {
                      isMinifyEnabled = false
                      signingConfig = signingConfigs.getByName("release")
                    }
                  }
                }
                """,
                encoding="utf-8",
            )
            (root / "app/src/main/AndroidManifest.xml").write_text(
                """<?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                  <uses-permission android:name="android.permission.INTERNET" />
                  <application android:allowBackup="true">
                    <provider android:name="androidx.core.content.FileProvider" android:exported="false" />
                    <activity android:name=".MainActivity" android:exported="true">
                      <intent-filter>
                        <action android:name="android.intent.action.MAIN" />
                        <category android:name="android.intent.category.LAUNCHER" />
                      </intent-filter>
                    </activity>
                  </application>
                </manifest>
                """,
                encoding="utf-8",
            )
            (root / "app/src/main/res/xml/file_paths.xml").write_text(
                '<paths><cache-path name="apk_updates" path="updates/" /></paths>',
                encoding="utf-8",
            )
            (root / "app/src/main/kotlin/com/mgss/haunteddorm/update/AppUpdater.kt").write_text(
                """
                package com.mgss.haunteddorm.update
                object AppUpdater {
                  private const val MAX_REDIRECTS = 5
                  val badUrl = "http://insecure.example.com/app.apk"
                  fun download() {
                    val safe = "1.0".replace(Regex("[^A-Za-z0-9]"), "_")
                    val can = pm.canRequestPackageInstalls()
                  }
                }
                """,
                encoding="utf-8",
            )
            vuln = scan_security_metrics(root)
            self.assertEqual(vuln["secret_leak_count"], 0)
            self.assertEqual(vuln["insecure_network_and_tls_issues"], 2)  # http:// + missing https enforcement
            self.assertEqual(vuln["apk_update_integrity_checks_pct"], 50.0)
            self.assertEqual(vuln["manifest_security_hardening_issues"], 2)  # allowBackup + minSdk<28 cleartext
            self.assertEqual(vuln["release_hardening_score_pct"], 50.0)
            self.assertEqual(vuln["unsafe_api_usage_count"], 0)

            # 2. Hardened virtual repo
            (root / "app/build.gradle.kts").write_text(
                """
                val x = rootProject.file("keystore.properties")
                android {
                  defaultConfig { minSdk = 26 }
                  buildTypes {
                    release {
                      isMinifyEnabled = true
                      signingConfig = signingConfigs.getByName("release")
                    }
                  }
                }
                """,
                encoding="utf-8",
            )
            (root / "app/src/main/AndroidManifest.xml").write_text(
                """<?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                  <uses-permission android:name="android.permission.INTERNET" />
                  <application
                      android:allowBackup="true"
                      android:dataExtractionRules="@xml/data_extraction_rules"
                      android:usesCleartextTraffic="false">
                    <provider android:name="androidx.core.content.FileProvider" android:exported="false" />
                    <activity android:name=".MainActivity" android:exported="true">
                      <intent-filter>
                        <action android:name="android.intent.action.MAIN" />
                        <category android:name="android.intent.category.LAUNCHER" />
                      </intent-filter>
                    </activity>
                  </application>
                </manifest>
                """,
                encoding="utf-8",
            )
            (root / "app/src/main/kotlin/com/mgss/haunteddorm/update/AppUpdater.kt").write_text(
                """
                package com.mgss.haunteddorm.update
                import java.security.MessageDigest
                object AppUpdater {
                  private const val MAX_REDIRECTS = 5
                  fun download(url: String) {
                    require(url.startsWith("https://"))
                    val md = MessageDigest.getInstance("SHA-256")
                    val safe = "1.0".replace(Regex("[^A-Za-z0-9]"), "_")
                    val can = pm.canRequestPackageInstalls()
                  }
                }
                """,
                encoding="utf-8",
            )
            hardened = scan_security_metrics(root)
            self.assertEqual(hardened["secret_leak_count"], 0)
            self.assertEqual(hardened["insecure_network_and_tls_issues"], 0)
            self.assertEqual(hardened["apk_update_integrity_checks_pct"], 100.0)
            self.assertEqual(hardened["manifest_security_hardening_issues"], 0)
            self.assertEqual(hardened["release_hardening_score_pct"], 100.0)
            self.assertEqual(hardened["unsafe_api_usage_count"], 0)

    def test_evaluate_gate_violations(self):
        def mk(mid: str, status: str, val=None) -> MetricResult:
            return MetricResult(
                metric_id=mid,
                dimension="functionality",
                name=mid,
                unit="",
                value=val,
                status=status,
                score=100.0 if status == "PASS" else 70.0 if status == "WARN" else 30.0 if status == "FAIL" else None,
                threshold_summary="t",
                detail="",
            )

        rows = [
            mk("unit_test_pass_rate", "PASS", 100.0),
            mk("debug_apk_size_mb", "WARN", 34.1),
            mk("classic_win_rate_pct", "FAIL", 100.0),
            mk("gfx_frame_p95_ms", "SKIPPED"),
            mk("engine_step_avg_ms", "SKIPPED"),
        ]
        blocking, waived = evaluate_gate_violations(
            rows,
            with_emulator=False,
            allow_fail={"classic_win_rate_pct"},
        )
        self.assertEqual(len(waived), 1)
        self.assertIn("classic_win_rate_pct", waived[0])
        self.assertEqual(len(blocking), 1)
        self.assertIn("engine_step_avg_ms", blocking[0])

        blocking_emu, _ = evaluate_gate_violations(
            [mk("gfx_frame_p95_ms", "SKIPPED")],
            with_emulator=True,
        )
        self.assertEqual(len(blocking_emu), 1)
        self.assertIn("gfx_frame_p95_ms", blocking_emu[0])


if __name__ == "__main__":
    unittest.main()
