#!/usr/bin/env python3
"""
《猛鬼宿舍》(game-mgss) 功能 / 质量 / 性能基线评估与自动打标工具。

用法示例:
  python3 scripts/evaluate_baseline.py --no-emulator
  python3 scripts/evaluate_baseline.py --with-emulator --avd medium_phone
"""

from __future__ import annotations

import argparse
import dataclasses
import datetime as dt
import json
import math
import os
import re
import statistics
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path
from typing import Any

PACKAGE_DEBUG = "com.mgss.haunteddorm.debug"
ACTIVITY_DEBUG = "com.mgss.haunteddorm.debug/com.mgss.haunteddorm.MainActivity"

PURE_LAYER_PATHS = [
    "app/src/main/kotlin/com/mgss/haunteddorm/game/model",
    "app/src/main/kotlin/com/mgss/haunteddorm/game/strategy",
    "app/src/main/kotlin/com/mgss/haunteddorm/game/engine/GameEngine.kt",
    "app/src/main/kotlin/com/mgss/haunteddorm/game/engine/GridPathfinder.kt",
    "app/src/main/kotlin/com/mgss/haunteddorm/game/engine/UpgradeAdvisor.kt",
    "app/src/main/kotlin/com/mgss/haunteddorm/game/config/GameBalanceConfig.kt",
    "app/src/main/kotlin/com/mgss/haunteddorm/game/config/DormMapTemplates.kt",
]


@dataclasses.dataclass
class MetricResult:
    metric_id: str
    dimension: str
    name: str
    unit: str
    value: float | None
    status: str  # PASS | WARN | FAIL | SKIPPED
    score: float | None
    threshold_summary: str
    detail: str = ""


def format_threshold_summary(metric: dict[str, Any]) -> str:
    mtype = metric["type"]
    unit = metric.get("unit", "")
    if mtype == "higher_is_better":
        return f"PASS >= {metric['pass_min']}{unit}, WARN >= {metric['warn_min']}{unit}"
    if mtype == "lower_is_better":
        return f"PASS <= {metric['pass_max']}{unit}, WARN <= {metric['warn_max']}{unit}"
    if mtype == "range":
        return (
            f"PASS [{metric['pass_min']}, {metric['pass_max']}]{unit}, "
            f"WARN [{metric['warn_min']}, {metric['warn_max']}]{unit}"
        )
    return ""


def evaluate_metric_status(metric: dict[str, Any], value: float | None) -> str:
    if value is None:
        return "SKIPPED"
    mtype = metric["type"]
    if mtype == "higher_is_better":
        if value >= float(metric["pass_min"]):
            return "PASS"
        if value >= float(metric["warn_min"]):
            return "WARN"
        return "FAIL"
    if mtype == "lower_is_better":
        if value <= float(metric["pass_max"]):
            return "PASS"
        if value <= float(metric["warn_max"]):
            return "WARN"
        return "FAIL"
    if mtype == "range":
        if float(metric["pass_min"]) <= value <= float(metric["pass_max"]):
            return "PASS"
        if float(metric["warn_min"]) <= value <= float(metric["warn_max"]):
            return "WARN"
        return "FAIL"
    raise ValueError(f"Unsupported metric type: {mtype}")


def compute_scores(
    baseline: dict[str, Any], results: list[MetricResult]
) -> dict[str, Any]:
    status_scores = baseline["scoring"]["status_scores"]
    dimensions_cfg = baseline["dimensions"]

    dim_summary: dict[str, dict[str, Any]] = {}
    weighted_sum = 0.0
    active_weight_sum = 0.0

    for dim_key, dim_cfg in dimensions_cfg.items():
        dim_results = [r for r in results if r.dimension == dim_key]
        scored = [r for r in dim_results if r.status != "SKIPPED"]
        pass_cnt = sum(1 for r in dim_results if r.status == "PASS")
        warn_cnt = sum(1 for r in dim_results if r.status == "WARN")
        fail_cnt = sum(1 for r in dim_results if r.status == "FAIL")
        skip_cnt = sum(1 for r in dim_results if r.status == "SKIPPED")

        if scored:
            avg_score = sum(float(status_scores[r.status]) for r in scored) / len(scored)
            w = float(dim_cfg["weight"])
            weighted_sum += avg_score * w
            active_weight_sum += w
        else:
            avg_score = None

        dim_summary[dim_key] = {
            "label": dim_cfg["label"],
            "weight": float(dim_cfg["weight"]),
            "score": round(avg_score, 2) if avg_score is not None else None,
            "counts": {
                "PASS": pass_cnt,
                "WARN": warn_cnt,
                "FAIL": fail_cnt,
                "SKIPPED": skip_cnt,
            },
        }

    overall_score = (
        round(weighted_sum / active_weight_sum, 2) if active_weight_sum > 0 else 0.0
    )
    grades_sorted = sorted(
        baseline["scoring"]["grades"], key=lambda g: float(g["min_score"]), reverse=True
    )
    overall_grade = "D"
    for g in grades_sorted:
        if overall_score >= float(g["min_score"]):
            overall_grade = str(g["grade"])
            break

    return {
        "overall_score": overall_score,
        "overall_grade": overall_grade,
        "dimensions": dim_summary,
    }


def parse_junit_dir(test_results_dir: Path) -> dict[str, Any]:
    xml_files = sorted(test_results_dir.glob("TEST-*.xml"))
    if not xml_files:
        return {"total": 0, "passed": 0, "failures": 0, "errors": 0, "skipped": 0, "pass_rate": None}

    total = 0
    failures = 0
    errors = 0
    skipped = 0
    for xml_path in xml_files:
        root = ET.parse(xml_path).getroot()
        total += int(root.attrib.get("tests", 0))
        failures += int(root.attrib.get("failures", 0))
        errors += int(root.attrib.get("errors", 0))
        skipped += int(root.attrib.get("skipped", 0))

    executed = total - skipped
    passed = max(0, executed - failures - errors)
    pass_rate = round(passed * 100.0 / executed, 2) if executed > 0 else None
    return {
        "total": total,
        "executed": executed,
        "passed": passed,
        "failures": failures,
        "errors": errors,
        "skipped": skipped,
        "pass_rate": pass_rate,
    }


KNOWN_SECURITY_LINT_IDS = {
    "AllowBackup",
    "TrustAllX509TrustManager",
    "BadHostnameVerifier",
    "SetJavaScriptEnabled",
    "ExportedActivity",
    "ExportedService",
    "ExportedReceiver",
    "ExportedContentProvider",
    "WorldReadableFiles",
    "WorldWriteableFiles",
    "HardcodedDebugMode",
    "PackageManagerGetSignatures",
    "UsingHttp",
}


def parse_lint_xml(lint_xml: Path) -> dict[str, Any]:
    if not lint_xml.is_file():
        return {"errors": None, "warnings": None, "security_issues": None, "top_issues": [], "security_issue_list": []}
    root = ET.parse(lint_xml).getroot()
    errors = 0
    warnings = 0
    security_issues = 0
    issues_by_id: dict[str, dict[str, Any]] = {}
    security_issue_list: list[dict[str, Any]] = []
    for issue in root.findall("issue"):
        sev = issue.attrib.get("severity", "")
        cat = issue.attrib.get("category", "")
        issue_id = issue.attrib.get("id", "unknown")
        if sev in ("Error", "Fatal"):
            errors += 1
        elif sev == "Warning":
            warnings += 1
        if cat == "Security" or issue_id in KNOWN_SECURITY_LINT_IDS:
            security_issues += 1
            security_issue_list.append(
                {"id": issue_id, "severity": sev, "category": cat, "summary": issue.attrib.get("summary", "")}
            )
        entry = issues_by_id.setdefault(
            issue_id,
            {"id": issue_id, "severity": sev, "count": 0, "summary": issue.attrib.get("summary", "")},
        )
        entry["count"] += 1

    top_issues = sorted(issues_by_id.values(), key=lambda x: x["count"], reverse=True)[:10]
    return {
        "errors": errors,
        "warnings": warnings,
        "security_issues": security_issues,
        "top_issues": top_issues,
        "security_issue_list": security_issue_list,
    }


def parse_jacoco_xml(jacoco_xml: Path, package_prefix: str = "com/mgss/haunteddorm/game") -> dict[str, Any]:
    if not jacoco_xml.is_file():
        return {"line_coverage_pct": None, "branch_coverage_pct": None, "packages": {}}
    root = ET.parse(jacoco_xml).getroot()
    line_covered = 0
    line_missed = 0
    branch_covered = 0
    branch_missed = 0
    pkg_breakdown: dict[str, dict[str, Any]] = {}

    for pkg in root.findall("package"):
        name = pkg.attrib.get("name", "")
        if not name.startswith(package_prefix):
            continue
        p_lc = p_lm = p_bc = p_bm = 0
        for counter in pkg.findall("counter"):
            ctype = counter.attrib.get("type")
            missed = int(counter.attrib.get("missed", 0))
            covered = int(counter.attrib.get("covered", 0))
            if ctype == "LINE":
                p_lm += missed
                p_lc += covered
            elif ctype == "BRANCH":
                p_bm += missed
                p_bc += covered
        line_covered += p_lc
        line_missed += p_lm
        branch_covered += p_bc
        branch_missed += p_bm
        p_total = p_lc + p_lm
        pkg_breakdown[name] = {
            "line_covered": p_lc,
            "line_total": p_total,
            "line_coverage_pct": round(p_lc * 100.0 / p_total, 2) if p_total > 0 else 0.0,
        }

    total_lines = line_covered + line_missed
    total_branches = branch_covered + branch_missed
    return {
        "line_coverage_pct": round(line_covered * 100.0 / total_lines, 2) if total_lines > 0 else None,
        "branch_coverage_pct": round(branch_covered * 100.0 / total_branches, 2) if total_branches > 0 else None,
        "line_covered": line_covered,
        "line_total": total_lines,
        "packages": pkg_breakdown,
    }


def scan_architecture_and_size(repo_root: Path) -> dict[str, Any]:
    coupling_hits: list[str] = []
    import_re = re.compile(r"^\s*import\s+(android|androidx)\.", re.MULTILINE)

    for rel in PURE_LAYER_PATHS:
        target = repo_root / rel
        files = [target] if target.is_file() else sorted(target.rglob("*.kt"))
        for f in files:
            content = f.read_text(encoding="utf-8", errors="replace")
            for m in import_re.finditer(content):
                coupling_hits.append(f"{f.relative_to(repo_root)}: {m.group(0).strip()}")

    kt_root = repo_root / "app/src/main/kotlin"
    file_sizes: list[dict[str, Any]] = []
    for f in sorted(kt_root.rglob("*.kt")):
        line_count = len(f.read_text(encoding="utf-8", errors="replace").splitlines())
        file_sizes.append({"file": str(f.relative_to(repo_root)), "lines": line_count})

    file_sizes.sort(key=lambda x: x["lines"], reverse=True)
    max_lines = file_sizes[0]["lines"] if file_sizes else 0
    return {
        "coupling_count": len(coupling_hits),
        "coupling_hits": coupling_hits,
        "max_kotlin_file_lines": max_lines,
        "largest_files": file_sizes[:5],
    }


ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
ALLOWED_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.REQUEST_INSTALL_PACKAGES",
}


def _list_repo_files(repo_root: Path) -> list[Path]:
    proc = subprocess.run(
        ["git", "ls-files"],
        cwd=str(repo_root),
        text=True,
        capture_output=True,
        check=False,
    )
    if proc.returncode == 0 and proc.stdout.strip():
        return [repo_root / p for p in proc.stdout.splitlines() if p.strip() and (repo_root / p).is_file()]
    files: list[Path] = []
    for p in repo_root.rglob("*"):
        if not p.is_file():
            continue
        rel_parts = p.relative_to(repo_root).parts
        if any(part in (".git", "build", ".gradle") for part in rel_parts):
            continue
        files.append(p)
    return sorted(files)


def scan_security_metrics(repo_root: Path) -> dict[str, Any]:
    findings: list[dict[str, str]] = []
    repo_files = _list_repo_files(repo_root)

    # 1. secret_leak_count: 受跟踪密钥文件 + 高熵密钥特征 + 构建/代码硬编码签名密码
    secret_leak_count = 0
    forbidden_names = {"keystore.properties", "local.properties"}
    forbidden_suffixes = (".jks", ".keystore", ".p12")
    secret_patterns = [
        ("private_key", re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----")),
        ("github_token", re.compile(r"\b(ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})\b")),
        ("aws_key", re.compile(r"\bAKIA[0-9A-Z]{16}\b")),
    ]
    hardcoded_pw_re = re.compile(r"""(?:storePassword|keyPassword)\s*=\s*["']([^"']{4,})["']""")
    text_skip_suffixes = {".png", ".webp", ".jpg", ".jpeg", ".wav", ".mp3", ".ogg", ".jar", ".apk", ".jks", ".keystore", ".p12"}

    for f in repo_files:
        rel = str(f.relative_to(repo_root))
        if f.name in forbidden_names or f.suffix.lower() in forbidden_suffixes:
            secret_leak_count += 1
            findings.append({"category": "secret_leak", "severity": "HIGH", "detail": f"受跟踪敏感文件: {rel}"})
            continue
        if f.suffix.lower() in text_skip_suffixes:
            continue
        if rel.startswith("docs/evaluation/") or rel in ("scripts/evaluate_baseline.py",) or rel.startswith("scripts/test_"):
            continue
        content = f.read_text(encoding="utf-8", errors="replace")
        for label, pat in secret_patterns:
            if pat.search(content):
                secret_leak_count += 1
                findings.append({"category": "secret_leak", "severity": "HIGH", "detail": f"命中 {label} 模式: {rel}"})
        if rel.endswith((".kt", ".kts", ".gradle")):
            for m in hardcoded_pw_re.finditer(content):
                val = m.group(1)
                if not val.startswith("your-") and "$" not in val:
                    secret_leak_count += 1
                    findings.append({"category": "secret_leak", "severity": "HIGH", "detail": f"疑似硬编码签名密码: {rel}"})

    # 2. insecure_network_and_tls_issues + 3. apk_update_integrity_checks_pct
    insecure_net_count = 0
    kt_root = repo_root / "app/src/main/kotlin"
    kt_files = sorted(kt_root.rglob("*.kt")) if kt_root.is_dir() else []

    manifest_path = repo_root / "app/src/main/AndroidManifest.xml"
    manifest_text = manifest_path.read_text(encoding="utf-8", errors="replace") if manifest_path.is_file() else ""
    if re.search(r'android:usesCleartextTraffic\s*=\s*"true"', manifest_text):
        insecure_net_count += 1
        findings.append({"category": "network_tls", "severity": "HIGH", "detail": "AndroidManifest 显式开启 usesCleartextTraffic=true"})

    for kf in kt_files:
        krel = str(kf.relative_to(repo_root))
        ktext = kf.read_text(encoding="utf-8", errors="replace")
        for idx, line in enumerate(ktext.splitlines(), start=1):
            stripped = line.strip()
            if stripped.startswith(("//", "/*", "*")):
                continue
            if "http://" in stripped:
                insecure_net_count += 1
                findings.append({"category": "network_tls", "severity": "MEDIUM", "detail": f"明文 HTTP 字面量: {krel}:{idx}"})
        if re.search(r"TrustAll|checkServerTrusted\s*\([^)]*\)\s*\{\s*\}|HostnameVerifier\s*\{[^}]*->\s*true\s*\}", ktext, re.DOTALL):
            insecure_net_count += 1
            findings.append({"category": "network_tls", "severity": "HIGH", "detail": f"存在绕过 TLS 证书或主机名校验逻辑: {krel}"})

    updater_file = repo_root / "app/src/main/kotlin/com/mgss/haunteddorm/update/AppUpdater.kt"
    updater_text = updater_file.read_text(encoding="utf-8", errors="replace") if updater_file.is_file() else ""
    file_paths_xml = repo_root / "app/src/main/res/xml/file_paths.xml"
    file_paths_text = file_paths_xml.read_text(encoding="utf-8", errors="replace") if file_paths_xml.is_file() else ""

    has_https_enforcement = bool(
        re.search(r'(protocol\s*!=\s*"https"|equals\("https",\s*ignoreCase\s*=\s*true\)|startsWith\("https://")', updater_text)
    )
    if updater_text and not has_https_enforcement:
        insecure_net_count += 1
        findings.append(
            {
                "category": "network_tls",
                "severity": "MEDIUM",
                "detail": "AppUpdater.downloadApk / openWithRedirects 未显式校验下载与重定向 URL 必须为 https://",
            }
        )

    has_sha256_verify = bool(re.search(r"(MessageDigest|SHA-256|sha256)", updater_text))
    if updater_text and not has_sha256_verify:
        findings.append(
            {
                "category": "update_integrity",
                "severity": "MEDIUM",
                "detail": "AppUpdater.downloadApk 缺少下载 APK 的 SHA-256 哈希校验（Release 已有 SHA256SUMS.txt 但客户端未验签/校验）",
            }
        )

    has_path_and_provider_guard = bool(
        "Regex(" in updater_text
        and "cache-path" in file_paths_text
        and re.search(r'FileProvider[^>]*android:exported="false"|android:exported="false"[^>]*FileProvider', manifest_text, re.DOTALL)
    )
    has_install_perm_and_redirect_cap = bool(
        "canRequestPackageInstalls()" in updater_text and "MAX_REDIRECTS" in updater_text
    )

    update_controls = [
        has_https_enforcement,
        has_sha256_verify,
        has_path_and_provider_guard,
        has_install_perm_and_redirect_cap,
    ]
    apk_update_integrity_checks_pct = round(sum(1 for ok in update_controls if ok) * 100.0 / len(update_controls), 2)

    # 4. manifest_security_hardening_issues
    manifest_issues = 0
    gradle_path = repo_root / "app/build.gradle.kts"
    gradle_text = gradle_path.read_text(encoding="utf-8", errors="replace") if gradle_path.is_file() else ""
    m_min_sdk = re.search(r"minSdk\s*=\s*(\d+)", gradle_text)
    min_sdk = int(m_min_sdk.group(1)) if m_min_sdk else 26

    if manifest_text:
        try:
            mroot = ET.fromstring(manifest_text)
            app_el = mroot.find("application")
            if app_el is not None:
                allow_backup = app_el.attrib.get(f"{ANDROID_NS}allowBackup")
                has_backup_rules = (
                    f"{ANDROID_NS}fullBackupContent" in app_el.attrib
                    or f"{ANDROID_NS}dataExtractionRules" in app_el.attrib
                )
                if allow_backup == "true" and not has_backup_rules:
                    manifest_issues += 1
                    findings.append(
                        {
                            "category": "manifest_hardening",
                            "severity": "MEDIUM",
                            "detail": "AndroidManifest 开启 allowBackup=\"true\" 但未绑定 fullBackupContent / dataExtractionRules",
                        }
                    )

                cleartext_attr = app_el.attrib.get(f"{ANDROID_NS}usesCleartextTraffic")
                has_net_sec_cfg = f"{ANDROID_NS}networkSecurityConfig" in app_el.attrib
                if min_sdk < 28 and cleartext_attr != "false" and not has_net_sec_cfg:
                    manifest_issues += 1
                    findings.append(
                        {
                            "category": "manifest_hardening",
                            "severity": "MEDIUM",
                            "detail": f"minSdk={min_sdk} (<28) 且未显式声明 usesCleartextTraffic=\"false\" 或 networkSecurityConfig",
                        }
                    )

                for comp_tag in ("activity", "service", "receiver", "provider"):
                    for comp in app_el.findall(comp_tag):
                        exported = comp.attrib.get(f"{ANDROID_NS}exported")
                        if exported != "true":
                            continue
                        is_launcher = False
                        if comp_tag == "activity":
                            for intent_f in comp.findall("intent-filter"):
                                actions = {a.attrib.get(f"{ANDROID_NS}name") for a in intent_f.findall("action")}
                                cats = {c.attrib.get(f"{ANDROID_NS}name") for c in intent_f.findall("category")}
                                if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in cats:
                                    is_launcher = True
                                    break
                        if not is_launcher:
                            cname = comp.attrib.get(f"{ANDROID_NS}name", comp_tag)
                            manifest_issues += 1
                            findings.append(
                                {
                                    "category": "manifest_hardening",
                                    "severity": "HIGH",
                                    "detail": f"非启动器组件 {comp_tag}({cname}) 暴露 exported=\"true\"",
                                }
                            )

            for perm in mroot.findall("uses-permission"):
                pname = perm.attrib.get(f"{ANDROID_NS}name", "")
                if pname and pname not in ALLOWED_PERMISSIONS:
                    manifest_issues += 1
                    findings.append(
                        {
                            "category": "manifest_hardening",
                            "severity": "MEDIUM",
                            "detail": f"超出最小权限白名单的权限声明: {pname}",
                        }
                    )
        except ET.ParseError:
            manifest_issues += 1
            findings.append({"category": "manifest_hardening", "severity": "HIGH", "detail": "AndroidManifest.xml 解析失败"})

    # 5. release_hardening_score_pct (isMinifyEnabled=true in release + externalized release signing)
    release_minify = bool(re.search(r"release\s*\{[^}]*isMinifyEnabled\s*=\s*true", gradle_text, re.DOTALL))
    if gradle_text and not release_minify:
        findings.append(
            {
                "category": "release_hardening",
                "severity": "MEDIUM",
                "detail": "app/build.gradle.kts release 构建未开启混淆与裁剪 (isMinifyEnabled = false)",
            }
        )
    release_external_signing = bool(
        ("keystore.properties" in gradle_text or "MGSS_KEYSTORE_" in gradle_text)
        and 'signingConfigs.getByName("release")' in gradle_text
    )
    release_controls = [release_minify, release_external_signing]
    release_hardening_score_pct = round(sum(1 for ok in release_controls if ok) * 100.0 / len(release_controls), 2)

    # 6. unsafe_api_usage_count
    unsafe_patterns = [
        ("MODE_WORLD_READABLE", re.compile(r"\bMODE_WORLD_READABLE\b")),
        ("MODE_WORLD_WRITEABLE", re.compile(r"\bMODE_WORLD_WRITEABLE\b")),
        ("Runtime.exec", re.compile(r"Runtime\.getRuntime\(\)\.exec\b")),
        ("ProcessBuilder", re.compile(r"\bProcessBuilder\b")),
        ("setJavaScriptEnabled", re.compile(r"setJavaScriptEnabled\s*\(\s*true\s*\)")),
        ("addJavascriptInterface", re.compile(r"\baddJavascriptInterface\b")),
        ("weak_hash_md5_sha1", re.compile(r'MessageDigest\.getInstance\s*\(\s*"(MD5|SHA-1|SHA1)"\s*\)')),
        ("weak_cipher_ecb", re.compile(r'"AES/ECB/')),
        ("Intent.parseUri", re.compile(r"Intent\.parseUri\b")),
    ]
    unsafe_api_count = 0
    for kf in kt_files:
        krel = str(kf.relative_to(repo_root))
        ktext = kf.read_text(encoding="utf-8", errors="replace")
        for idx, line in enumerate(ktext.splitlines(), start=1):
            stripped = line.strip()
            if stripped.startswith(("//", "/*", "*")):
                continue
            for uname, upat in unsafe_patterns:
                if upat.search(stripped):
                    unsafe_api_count += 1
                    findings.append({"category": "unsafe_api", "severity": "HIGH", "detail": f"高危 API ({uname}): {krel}:{idx}"})

    return {
        "secret_leak_count": secret_leak_count,
        "insecure_network_and_tls_issues": insecure_net_count,
        "apk_update_integrity_checks_pct": apk_update_integrity_checks_pct,
        "apk_update_controls": {
            "https_enforcement": has_https_enforcement,
            "sha256_integrity": has_sha256_verify,
            "path_and_fileprovider_guard": has_path_and_provider_guard,
            "install_perm_and_redirect_cap": has_install_perm_and_redirect_cap,
        },
        "manifest_security_hardening_issues": manifest_issues,
        "release_hardening_score_pct": release_hardening_score_pct,
        "release_controls": {
            "minify_enabled": release_minify,
            "external_signing": release_external_signing,
        },
        "unsafe_api_usage_count": unsafe_api_count,
        "findings": findings,
    }


def analyze_apk(apk_path: Path) -> dict[str, Any]:
    if not apk_path.is_file():
        return {"size_mb": None, "breakdown_mb": {}}
    total_bytes = apk_path.stat().st_size
    buckets = {
        "dex": 0,
        "drawable_nodpi": 0,
        "raw_audio": 0,
        "native_libs": 0,
        "other": 0,
    }
    with zipfile.ZipFile(apk_path, "r") as zf:
        for info in zf.infolist():
            sz = info.compress_size
            name = info.filename
            if name.endswith(".dex"):
                buckets["dex"] += sz
            elif name.startswith("res/drawable-nodpi"):
                buckets["drawable_nodpi"] += sz
            elif name.startswith("res/raw"):
                buckets["raw_audio"] += sz
            elif name.startswith("lib/"):
                buckets["native_libs"] += sz
            else:
                buckets["other"] += sz

    return {
        "size_mb": round(total_bytes / (1024 * 1024), 2),
        "size_bytes": total_bytes,
        "breakdown_mb": {k: round(v / (1024 * 1024), 2) for k, v in buckets.items()},
    }


def parse_gfxinfo_output(output: str) -> dict[str, Any]:
    total_frames = None
    janky_pct = None
    p50_ms = None
    p90_ms = None
    p95_ms = None
    p99_ms = None

    m_total = re.search(r"Total frames rendered:\s*(\d+)", output)
    if m_total:
        total_frames = int(m_total.group(1))
    m_janky = re.search(r"Janky frames:\s*\d+\s*\(([\d.]+)%\)", output)
    if m_janky:
        janky_pct = float(m_janky.group(1))

    for pct, label in [(50, "p50"), (90, "p90"), (95, "p95"), (99, "p99")]:
        m = re.search(rf"{pct}th percentile:\s*(\d+)ms", output)
        if m:
            val = float(m.group(1))
            if label == "p50":
                p50_ms = val
            elif label == "p90":
                p90_ms = val
            elif label == "p95":
                p95_ms = val
            elif label == "p99":
                p99_ms = val

    # 从 PROFILEDATA 精确统计帧耗时（Flags==0 且 FrameCompleted > IntendedVsync）及冻结帧 (>700ms)
    frame_durations_ms: list[float] = []
    frozen_frames = 0
    in_profile = False
    header_cols: list[str] = []
    idx_intended = 1
    idx_completed = 13

    for raw_line in output.splitlines():
        line = raw_line.strip()
        if line == "---PROFILEDATA---":
            in_profile = not in_profile
            header_cols = []
            continue
        if not in_profile or not line:
            continue
        if line.startswith("Flags,"):
            header_cols = [c.strip() for c in line.split(",")]
            if "IntendedVsync" in header_cols:
                idx_intended = header_cols.index("IntendedVsync")
            if "FrameCompleted" in header_cols:
                idx_completed = header_cols.index("FrameCompleted")
            continue
        parts = [p for p in line.split(",") if p != ""]
        if len(parts) <= max(idx_intended, idx_completed):
            continue
        try:
            flags = int(parts[0])
            intended = int(parts[idx_intended])
            completed = int(parts[idx_completed])
        except ValueError:
            continue
        if flags != 0 or completed <= intended or intended <= 0:
            continue
        dur_ms = (completed - intended) / 1_000_000.0
        frame_durations_ms.append(dur_ms)
        if dur_ms > 700.0:
            frozen_frames += 1

    if frame_durations_ms:
        sorted_dur = sorted(frame_durations_ms)
        n = len(sorted_dur)
        # 优先使用 Android 官方 dumpsys gfxinfo 汇总行（真实帧渲染耗时，不含 SurfaceFlinger 三缓冲排队等待），
        # 仅当官方汇总行缺失时才回退使用 PROFILEDATA 计算。
        if p50_ms is None:
            p50_ms = round(sorted_dur[min(n - 1, max(0, math.ceil(0.50 * n) - 1))], 2)
        if p90_ms is None:
            p90_ms = round(sorted_dur[min(n - 1, max(0, math.ceil(0.90 * n) - 1))], 2)
        if p95_ms is None:
            p95_ms = round(sorted_dur[min(n - 1, max(0, math.ceil(0.95 * n) - 1))], 2)
        if p99_ms is None:
            p99_ms = round(sorted_dur[min(n - 1, max(0, math.ceil(0.99 * n) - 1))], 2)

    return {
        "total_frames": total_frames,
        "framestats_samples": len(frame_durations_ms),
        "janky_pct": janky_pct,
        "p50_ms": p50_ms,
        "p90_ms": p90_ms,
        "p95_ms": p95_ms,
        "p99_ms": p99_ms,
        "frozen_frames": frozen_frames if total_frames is not None else None,
    }


def parse_meminfo_output(output: str) -> dict[str, Any]:
    def extract_kb(pattern: str) -> float | None:
        m = re.search(pattern, output, re.MULTILINE)
        if not m:
            return None
        return round(int(m.group(1)) / 1024.0, 2)

    total_pss_mb = extract_kb(r"TOTAL PSS:\s*(\d+)")
    if total_pss_mb is None:
        total_pss_mb = extract_kb(r"^\s*TOTAL\s+(\d+)\s+\d+")

    java_heap_mb = extract_kb(r"^\s*Java Heap:\s*(\d+)")
    native_heap_mb = extract_kb(r"^\s*Native Heap:\s*(\d+)")
    graphics_mb = extract_kb(r"^\s*Graphics:\s*(\d+)")
    code_mb = extract_kb(r"^\s*Code:\s*(\d+)")

    return {
        "total_pss_mb": total_pss_mb,
        "java_heap_mb": java_heap_mb,
        "native_heap_mb": native_heap_mb,
        "graphics_mb": graphics_mb,
        "code_mb": code_mb,
    }


def parse_am_start_total_time_ms(output: str) -> int | None:
    m = re.search(r"TotalTime:\s*(\d+)", output)
    return int(m.group(1)) if m else None


def _iter_layout_nodes(data: Any):
    if isinstance(data, list):
        for item in data:
            yield from _iter_layout_nodes(item)
    elif isinstance(data, dict):
        yield data
        for key in ("content", "children"):
            if key in data:
                yield from _iter_layout_nodes(data[key])


def _extract_node_center(node: dict[str, Any]) -> tuple[int, int] | None:
    center = node.get("center")
    if isinstance(center, str):
        m = re.match(r"\[(\d+),\s*(\d+)\]", center.strip())
        if m:
            return int(m.group(1)), int(m.group(2))
    bounds = node.get("bounds")
    if isinstance(bounds, str):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds.strip())
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def find_node_center_by_keywords(layout_json_text: str, keywords: tuple[str, ...]) -> tuple[int, int] | None:
    try:
        parsed = json.loads(layout_json_text)
    except json.JSONDecodeError:
        return None
    for target_kw in keywords:
        for node in _iter_layout_nodes(parsed):
            text = str(node.get("text", "") or "")
            desc = str(node.get("content-desc", "") or node.get("contentDesc", "") or "")
            if target_kw in text or target_kw in desc:
                xy = _extract_node_center(node)
                if xy:
                    return xy
    return None


def find_spectator_button_center(layout_json_text: str) -> tuple[int, int] | None:
    return find_node_center_by_keywords(layout_json_text, ("AI 观战", "观战", "倍速"))


def run_cmd(
    cmd: list[str],
    cwd: Path,
    env: dict[str, str],
    check: bool = True,
    timeout: int = 300,
) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        cmd,
        cwd=str(cwd),
        env=env,
        text=True,
        capture_output=True,
        check=check,
        timeout=timeout,
    )


def ensure_android_env() -> dict[str, str]:
    env = os.environ.copy()
    if not env.get("ANDROID_HOME"):
        default_sdk = Path.home() / "Android/Sdk"
        if default_sdk.is_dir():
            env["ANDROID_HOME"] = str(default_sdk)
    return env


def run_script_tests(repo_root: Path, env: dict[str, str]) -> dict[str, Any]:
    if env.get("MGSS_EVAL_RUNNING_TESTS") == "1":
        return {"total": 0, "passed": 0, "pass_rate": None, "skipped_recursive": True}
    test_env = env.copy()
    test_env["MGSS_EVAL_RUNNING_TESTS"] = "1"
    proc = run_cmd(
        [sys.executable, "-m", "unittest", "discover", "-s", "scripts", "-p", "test_*.py", "-v"],
        cwd=repo_root,
        env=test_env,
        check=False,
    )
    combined = proc.stdout + "\n" + proc.stderr
    m_ran = re.search(r"Ran\s+(\d+)\s+tests?\s+in", combined)
    total = int(m_ran.group(1)) if m_ran else 0
    if proc.returncode == 0 and total > 0:
        return {"total": total, "passed": total, "pass_rate": 100.0, "returncode": 0}
    m_fail = re.search(r"failures=(\d+)", combined)
    m_err = re.search(r"errors=(\d+)", combined)
    failed = (int(m_fail.group(1)) if m_fail else 0) + (int(m_err.group(1)) if m_err else 0)
    passed = max(0, total - failed)
    pass_rate = round(passed * 100.0 / total, 2) if total > 0 else 0.0
    return {"total": total, "passed": passed, "pass_rate": pass_rate, "returncode": proc.returncode}


def list_online_adb_devices(env: dict[str, str]) -> list[str]:
    proc = subprocess.run(["adb", "devices"], env=env, text=True, capture_output=True, check=False)
    serials = []
    for line in proc.stdout.splitlines()[1:]:
        parts = line.strip().split()
        if len(parts) >= 2 and parts[1] == "device":
            serials.append(parts[0])
    return serials


def collect_emulator_metrics(
    repo_root: Path,
    apk_path: Path,
    env: dict[str, str],
    preferred_device: str | None,
    avd_name: str,
) -> dict[str, Any]:
    started_avd_here = False
    device = preferred_device
    if not device:
        online = list_online_adb_devices(env)
        if online:
            device = online[0]
        else:
            print(f"[eval] Starting Android emulator '{avd_name}' (headless) ...", flush=True)
            proc = subprocess.run(
                ["android", "emulator", "start", "--headless", avd_name],
                env=env,
                text=True,
                capture_output=True,
                timeout=300,
                check=False,
            )
            if proc.returncode != 0:
                return {
                    "available": False,
                    "reason": f"Failed to start emulator {avd_name}: {proc.stderr.strip() or proc.stdout.strip()}",
                }
            started_avd_here = True
            for _ in range(30):
                online = list_online_adb_devices(env)
                if online:
                    device = online[0]
                    break
                time.sleep(2)

    if not device:
        return {"available": False, "reason": "No online adb device after emulator start"}

    def adb(args: list[str], check: bool = True, timeout: int = 60) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            ["adb", "-s", device, *args],
            env=env,
            text=True,
            capture_output=True,
            check=check,
            timeout=timeout,
        )

    try:
        print(f"[eval] Using Android device {device}; installing APK ...", flush=True)
        adb(["wait-for-device"], timeout=60)
        adb(["install", "-r", str(apk_path)], timeout=120)
        adb(["logcat", "-c"], check=False)

        # 1. 冷启动 TTID（连续 3 次取中位数）
        ttids: list[int] = []
        for _ in range(3):
            adb(["shell", "am", "force-stop", PACKAGE_DEBUG], check=False)
            time.sleep(0.8)
            start_res = adb(["shell", "am", "start", "-W", "-S", ACTIVITY_DEBUG], timeout=30)
            ttid = parse_am_start_total_time_ms(start_res.stdout)
            if ttid is not None:
                ttids.append(ttid)
        cold_start_median = float(statistics.median(ttids)) if ttids else None

        time.sleep(2.5)

        # 2. 进入 AI 观战模式（先尝试 layout 定位「AI 观战」，失败时通过屏幕分辨率右侧按钮兜底）
        entered_game = False
        layout_proc = subprocess.run(
            ["android", "layout", "--no-idle", "--device", device],
            env=env,
            text=True,
            capture_output=True,
            timeout=30,
            check=False,
        )
        btn_xy = find_spectator_button_center(layout_proc.stdout) if layout_proc.returncode == 0 else None
        if btn_xy:
            adb(["shell", "input", "tap", str(btn_xy[0]), str(btn_xy[1])])
            time.sleep(2.5)
            entered_game = True
        else:
            # 读取屏幕尺寸，右侧悬浮按钮栏第 3 个图标约在 (width * 0.90, height * 0.56)
            wm = adb(["shell", "wm", "size"], check=False).stdout
            m_sz = re.search(r"(\d+)x(\d+)", wm)
            if m_sz:
                w, h = int(m_sz.group(1)), int(m_sz.group(2))
                adb(["shell", "input", "tap", str(int(w * 0.90)), str(int(h * 0.56))])
                time.sleep(2.5)
                entered_game = True

        # 验证是否已进入游戏画面（查找小地图/倍速/追踪猛鬼等游戏内控件文本）
        verify_layout = subprocess.run(
            ["android", "layout", "--no-idle", "--device", device],
            env=env,
            text=True,
            capture_output=True,
            timeout=30,
            check=False,
        )
        in_battle_screen = any(
            kw in verify_layout.stdout for kw in ("追踪猛鬼", "待入场", "倒计时", "1x", "2x", "3x", "返回大厅", "天亮")
        )

        # 3. 切倍速并采集 12s 真实游戏战斗态 gfxinfo + meminfo
        if verify_layout.returncode == 0:
            speed_xy = find_node_center_by_keywords(verify_layout.stdout, ("1x", "2x"))
            if speed_xy:
                adb(["shell", "input", "tap", str(speed_xy[0]), str(speed_xy[1])], check=False)
                time.sleep(0.3)
                adb(["shell", "input", "tap", str(speed_xy[0]), str(speed_xy[1])], check=False)

        adb(["shell", "dumpsys", "gfxinfo", PACKAGE_DEBUG, "reset"], check=False)
        wm = adb(["shell", "wm", "size"], check=False).stdout
        m_sz = re.search(r"(\d+)x(\d+)", wm)
        w, h = (int(m_sz.group(1)), int(m_sz.group(2))) if m_sz else (1080, 2400)
        for dx in (-220, 220, -140):
            time.sleep(3.5)
            adb(
                ["shell", "input", "swipe", str(w // 2), str(h // 2), str(w // 2 + dx), str(h // 2 - 120), "400"],
                check=False,
            )
        time.sleep(2.5)

        gfx_raw = adb(["shell", "dumpsys", "gfxinfo", PACKAGE_DEBUG, "framestats"], timeout=30).stdout
        mem_raw = adb(["shell", "dumpsys", "meminfo", PACKAGE_DEBUG], timeout=30).stdout
        logcat_raw = adb(["shell", "logcat", "-d", "-s", "AndroidRuntime:E"], check=False, timeout=20).stdout

        gfx = parse_gfxinfo_output(gfx_raw)
        mem = parse_meminfo_output(mem_raw)
        fatal_count = logcat_raw.count("FATAL EXCEPTION")

        return {
            "available": True,
            "device": device,
            "avd_name": avd_name if started_avd_here else "existing-online-device",
            "entered_game_flow": entered_game,
            "verified_in_battle_screen": in_battle_screen,
            "cold_start_samples_ms": ttids,
            "cold_start_ttid_ms": cold_start_median,
            "gfx": gfx,
            "mem": mem,
            "runtime_fatal_exceptions": fatal_count,
        }
    finally:
        if started_avd_here:
            print(f"[eval] Stopping emulator '{avd_name}' ...", flush=True)
            subprocess.run(["android", "emulator", "stop", avd_name], env=env, check=False, timeout=60)


def build_markdown_report(report: dict[str, Any]) -> str:
    scores = report["scores"]
    meta = report["meta"]
    results = report["results"]
    details = report["details"]

    lines: list[str] = []
    lines.append(f"# 《猛鬼宿舍》功能 · 质量 · 性能 · 安全基线打标报告")
    lines.append("")
    lines.append(f"- **基线版本**：`{meta['baseline_id']}`")
    lines.append(f"- **评估时间**：`{meta['timestamp']}`")
    lines.append(f"- **Git 分支 / 提交**：`{meta['git_branch']}` @ `{meta['git_commit']}`")
    lines.append(f"- **综合评分**：**{scores['overall_score']} / 100**（等级 **`{scores['overall_grade']}`**）")
    lines.append("")
    lines.append("## 1. 四维度总览")
    lines.append("")
    lines.append("| 评估维度 | 权重 | 得分 | PASS | WARN | FAIL | SKIPPED |")
    lines.append("| --- | ---: | ---: | ---: | ---: | ---: | ---: |")
    for dim_key, d in scores["dimensions"].items():
        c = d["counts"]
        s_txt = f"{d['score']}" if d["score"] is not None else "N/A"
        lines.append(
            f"| {d['label']} | {int(d['weight'] * 100)}% | **{s_txt}** | {c['PASS']} | {c['WARN']} | {c['FAIL']} | {c['SKIPPED']} |"
        )
    lines.append("")

    badge = {"PASS": "✅ PASS", "WARN": "⚠️ WARN", "FAIL": "❌ FAIL", "SKIPPED": "⏭️ SKIPPED"}
    lines.append("## 2. 四维度指标明细")
    lines.append("")
    for dim_idx, (dim_key, d) in enumerate(scores["dimensions"].items(), start=1):
        lines.append(f"### 2.{dim_idx} {d['label']} 指标明细")
        lines.append("")
        lines.append("| 指标 ID | 指标名称 | 实测值 | 基线阈值 | 判定 |")
        lines.append("| --- | --- | ---: | --- | --- |")
        for r in results:
            if r["dimension"] != dim_key:
                continue
            val_txt = f"`{r['value']}{r['unit']}`" if r["value"] is not None else "`N/A`"
            lines.append(
                f"| `{r['metric_id']}` | {r['name']} | {val_txt} | {r['threshold_summary']} | **{badge[r['status']]}** |"
            )
        lines.append("")

    # 策略平衡性明细
    combos = details.get("balance", {}).get("combos", [])
    if combos:
        lines.append("## 3. 多策略无头对抗平衡性矩阵")
        lines.append("")
        lines.append("| 舍友策略 | 猛鬼策略 | 规则政策 | 人类胜率 | 平均时长 | 猛鬼最高级 | 最高金币 |")
        lines.append("| --- | --- | --- | ---: | ---: | ---: | ---: |")
        for c in combos:
            lines.append(
                f"| `{c['survivor_strategy']}` | `{c['ghost_strategy']}` | `{c['rules_policy']}` | "
                f"{c['win_rate_pct']}% | {c['avg_duration_sec']}s | Lv.{c['avg_ghost_max_level']} | {int(c['avg_max_gold_earned'])} |"
            )
        lines.append("")

    # APK 拆分与大文件
    apk = details.get("apk", {})
    arch = details.get("architecture", {})
    lines.append("## 4. 包体构成与架构质量透视")
    lines.append("")
    if apk.get("size_mb") is not None:
        bd = apk["breakdown_mb"]
        lines.append(
            f"- **Debug APK 总大小**：`{apk['size_mb']} MB`（DEX `{bd.get('dex', 0)} MB` · `drawable-nodpi` `{bd.get('drawable_nodpi', 0)} MB` · `raw` 音效 `{bd.get('raw_audio', 0)} MB` · 其他 `{bd.get('other', 0)} MB`）"
        )
    if arch.get("largest_files"):
        top_str = "，".join(f"`{Path(x['file']).name}` ({x['lines']} 行)" for x in arch["largest_files"][:3])
        lines.append(f"- **最大 Kotlin 文件 Top 3**：{top_str}")
    cov = details.get("coverage", {})
    if cov.get("line_coverage_pct") is not None:
        lines.append(
            f"- **核心层 `game/` 覆盖率**：行覆盖 `{cov['line_coverage_pct']}%`（{cov.get('line_covered')}/{cov.get('line_total')}），分支覆盖 `{cov.get('branch_coverage_pct')}%`"
        )
    emu = details.get("emulator", {})
    if emu.get("available"):
        gfx = emu.get("gfx", {})
        mem = emu.get("mem", {})
        lines.append(
            f"- **模拟器实测环境**：`{emu.get('device')}`（{emu.get('avd_name')}），冷启动样本 `{emu.get('cold_start_samples_ms')}` ms，渲染总帧 `{gfx.get('total_frames')}`（P50 `{gfx.get('p50_ms')}ms` / P95 `{gfx.get('p95_ms')}ms` / P99 `{gfx.get('p99_ms')}ms`），内存 Java `{mem.get('java_heap_mb')}MB` / Native `{mem.get('native_heap_mb')}MB` / Graphics `{mem.get('graphics_mb')}MB`"
        )
    elif emu:
        lines.append(f"- **模拟器运行态采集**：未执行/不可用（`{emu.get('reason', 'disabled')}`）")
    lines.append("")

    # 安全审计透视
    sec = details.get("security", {})
    lines.append("## 5. 安全审计透视 (Security Findings)")
    lines.append("")
    sec_findings = sec.get("findings", [])
    if not sec_findings:
        lines.append("- 未检出安全配置风险或代码安全隐患。")
    else:
        for item in sec_findings:
            lines.append(f"- **[{item['severity']}] `{item['category']}`**：{item['detail']}")
    lines.append("")

    # 待改进项汇总
    attention = [r for r in results if r["status"] in ("FAIL", "WARN")]
    lines.append("## 6. 需关注与优先优化项（FAIL / WARN）")
    lines.append("")
    if not attention:
        lines.append("- 所有已采集指标均达到 `PASS` 基线。")
    else:
        for r in attention:
            lines.append(
                f"- **[{r['status']}] `{r['metric_id']}` ({r['name']})**：实测 `{r['value']}{r['unit']}`，基线要求 `{r['threshold_summary']}`。"
            )
    lines.append("")
    return "\n".join(lines)


EMULATOR_ONLY_METRICS = frozenset(
    {
        "runtime_fatal_exceptions",
        "cold_start_ttid_ms",
        "gfx_frame_p95_ms",
        "gfx_janky_pct",
        "gfx_frozen_frames",
        "mem_total_pss_mb",
        "mem_graphics_mb",
    }
)


def evaluate_gate_violations(
    results: list[MetricResult],
    *,
    with_emulator: bool,
    allow_fail: set[str] | None = None,
) -> tuple[list[str], list[str]]:
    """Return (blocking_violations, allowed_failures) for CI gating."""
    allowed = allow_fail or set()
    blocking: list[str] = []
    waived: list[str] = []
    for r in results:
        if r.status == "FAIL":
            if r.metric_id in allowed:
                waived.append(f"{r.metric_id}={r.value}{r.unit} ({r.threshold_summary})")
            else:
                blocking.append(f"FAIL {r.metric_id}={r.value}{r.unit} ({r.threshold_summary})")
        elif r.status == "SKIPPED":
            if with_emulator or r.metric_id not in EMULATOR_ONLY_METRICS:
                blocking.append(f"SKIPPED {r.metric_id} (required metric missing)")
    return blocking, waived


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Evaluate game-mgss baseline metrics and tag results.")
    parser.add_argument("--baseline", default="docs/evaluation/baseline.json")
    parser.add_argument("--out-json", default="docs/evaluation/baseline-report.json")
    parser.add_argument("--out-md", default="docs/evaluation/baseline-report.md")
    parser.add_argument("--with-emulator", dest="with_emulator", action="store_true", default=True)
    parser.add_argument("--no-emulator", dest="with_emulator", action="store_false")
    parser.add_argument("--device", default=None)
    parser.add_argument("--avd", default="medium_phone")
    parser.add_argument("--skip-build", action="store_true", default=False)
    parser.add_argument("--gate", action="store_true", default=False, help="Exit non-zero on FAIL or missing required metrics")
    parser.add_argument(
        "--allow-fail",
        action="append",
        default=[],
        help="Metric ID(s) allowed to remain FAIL during gate check (comma-separated or repeated)",
    )
    args = parser.parse_args(argv)
    allow_fail = {
        mid.strip()
        for raw in args.allow_fail
        for mid in raw.split(",")
        if mid.strip()
    }

    repo_root = Path(__file__).resolve().parent.parent
    baseline_path = repo_root / args.baseline
    baseline = json.loads(baseline_path.read_text(encoding="utf-8"))
    env = ensure_android_env()

    if not args.skip_build:
        print("[eval] Running Python script unit tests ...", flush=True)
    script_tests = run_script_tests(repo_root, env)

    if not args.skip_build:
        print("[eval] Running Gradle unit tests, lintDebug, coverage, and assembleDebug ...", flush=True)
        run_cmd(
            [
                "./gradlew",
                "testDebugUnitTest",
                "createDebugUnitTestCoverageReport",
                "lintDebug",
                "assembleDebug",
                "--no-daemon",
            ],
            cwd=repo_root,
            env=env,
            timeout=600,
        )

    junit_summary = parse_junit_dir(repo_root / "app/build/test-results/testDebugUnitTest")
    perf_file = repo_root / "app/build/reports/evaluation/perf_metrics.json"
    balance_file = repo_root / "app/build/reports/evaluation/balance_metrics.json"
    if not args.skip_build and (not perf_file.is_file() or not balance_file.is_file()):
        print("[eval] Evaluation JSON missing after cached test task; re-running EvaluationBaselineTest ...", flush=True)
        run_cmd(
            [
                "./gradlew",
                ":app:testDebugUnitTest",
                "--tests",
                "com.mgss.haunteddorm.EvaluationBaselineTest",
                "--rerun",
                "--no-daemon",
            ],
            cwd=repo_root,
            env=env,
            timeout=300,
        )
    perf_data = json.loads(perf_file.read_text(encoding="utf-8")) if perf_file.is_file() else {}
    balance_data = json.loads(balance_file.read_text(encoding="utf-8")) if balance_file.is_file() else {}

    lint_data = parse_lint_xml(repo_root / "app/build/reports/lint-results-debug.xml")
    cov_data = parse_jacoco_xml(repo_root / "app/build/reports/coverage/test/debug/report.xml")
    arch_data = scan_architecture_and_size(repo_root)
    security_data = scan_security_metrics(repo_root)
    apk_path = repo_root / "app/build/outputs/apk/debug/app-debug.apk"
    apk_data = analyze_apk(apk_path)

    if args.with_emulator:
        emu_data = collect_emulator_metrics(repo_root, apk_path, env, args.device, args.avd)
    else:
        emu_data = {"available": False, "reason": "--no-emulator specified"}

    gfx = emu_data.get("gfx", {}) if emu_data.get("available") else {}
    mem = emu_data.get("mem", {}) if emu_data.get("available") else {}

    observed: dict[str, float | None] = {
        "unit_test_pass_rate": junit_summary.get("pass_rate"),
        "script_test_pass_rate": script_tests.get("pass_rate"),
        "headless_sim_zero_error_rate": balance_data.get("headless_sim_zero_error_rate"),
        "classic_win_rate_pct": balance_data.get("classic_win_rate_pct"),
        "avg_match_duration_sec": balance_data.get("avg_match_duration_sec"),
        "strategy_differentiation_spread": balance_data.get("strategy_differentiation_spread"),
        "lint_error_count": float(lint_data["errors"]) if lint_data["errors"] is not None else None,
        "lint_warning_count": float(lint_data["warnings"]) if lint_data["warnings"] is not None else None,
        "core_engine_line_coverage_pct": cov_data.get("line_coverage_pct"),
        "pure_layer_android_coupling": float(arch_data["coupling_count"]),
        "max_kotlin_file_lines": float(arch_data["max_kotlin_file_lines"]),
        "runtime_fatal_exceptions": float(emu_data["runtime_fatal_exceptions"])
        if emu_data.get("available")
        else None,
        "engine_step_avg_ms": perf_data.get("engine_step_avg_ms"),
        "engine_step_p99_ms": perf_data.get("engine_step_p99_ms"),
        "pathfinder_avg_ms": perf_data.get("pathfinder_avg_ms"),
        "pathfinder_p99_ms": perf_data.get("pathfinder_p99_ms"),
        "debug_apk_size_mb": apk_data.get("size_mb"),
        "cold_start_ttid_ms": emu_data.get("cold_start_ttid_ms") if emu_data.get("available") else None,
        "gfx_frame_p95_ms": gfx.get("p95_ms"),
        "gfx_janky_pct": gfx.get("janky_pct"),
        "gfx_frozen_frames": float(gfx["frozen_frames"]) if gfx.get("frozen_frames") is not None else None,
        "mem_total_pss_mb": mem.get("total_pss_mb"),
        "mem_graphics_mb": mem.get("graphics_mb"),
        "secret_leak_count": float(security_data["secret_leak_count"]),
        "insecure_network_and_tls_issues": float(security_data["insecure_network_and_tls_issues"]),
        "apk_update_integrity_checks_pct": security_data["apk_update_integrity_checks_pct"],
        "manifest_security_hardening_issues": float(security_data["manifest_security_hardening_issues"]),
        "release_hardening_score_pct": security_data["release_hardening_score_pct"],
        "lint_security_issues": float(lint_data["security_issues"]) if lint_data.get("security_issues") is not None else None,
        "unsafe_api_usage_count": float(security_data["unsafe_api_usage_count"]),
    }

    status_scores = baseline["scoring"]["status_scores"]
    results: list[MetricResult] = []
    for m in baseline["metrics"]:
        mid = m["id"]
        val = observed.get(mid)
        status = evaluate_metric_status(m, val)
        score = float(status_scores[status]) if status != "SKIPPED" else None
        results.append(
            MetricResult(
                metric_id=mid,
                dimension=m["dimension"],
                name=m["name"],
                unit=m.get("unit", ""),
                value=round(val, 4) if isinstance(val, float) else val,
                status=status,
                score=score,
                threshold_summary=format_threshold_summary(m),
                detail=m.get("description", ""),
            )
        )

    scores = compute_scores(baseline, results)
    git_branch = run_cmd(["git", "rev-parse", "--abbrev-ref", "HEAD"], repo_root, env, check=False).stdout.strip()
    git_commit = run_cmd(["git", "rev-parse", "--short", "HEAD"], repo_root, env, check=False).stdout.strip()

    report = {
        "meta": {
            "baseline_id": baseline["baseline_id"],
            "timestamp": dt.datetime.now().astimezone().isoformat(timespec="seconds"),
            "git_branch": git_branch,
            "git_commit": git_commit,
        },
        "scores": scores,
        "results": [dataclasses.asdict(r) for r in results],
        "details": {
            "script_tests": script_tests,
            "junit": junit_summary,
            "perf": perf_data,
            "balance": balance_data,
            "lint": lint_data,
            "coverage": cov_data,
            "architecture": arch_data,
            "security": security_data,
            "apk": apk_data,
            "emulator": emu_data,
        },
    }

    out_json_path = repo_root / args.out_json
    out_md_path = repo_root / args.out_md
    out_json_path.parent.mkdir(parents=True, exist_ok=True)
    out_md_path.parent.mkdir(parents=True, exist_ok=True)
    out_json_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    out_md_path.write_text(build_markdown_report(report), encoding="utf-8")

    print(
        f"[eval] Done. Overall score={scores['overall_score']} ({scores['overall_grade']}). "
        f"Reports written to {args.out_md} & {args.out_json}",
        flush=True,
    )
    if args.gate:
        blocking, waived = evaluate_gate_violations(
            results,
            with_emulator=args.with_emulator,
            allow_fail=allow_fail,
        )
        for item in waived:
            print(f"[eval-gate] ALLOWED FAIL (tracked exception): {item}", flush=True)
        if blocking:
            print("[eval-gate] FAILED due to blocking metric violation(s):", flush=True)
            for item in blocking:
                print(f"  - {item}", flush=True)
            return 1
        print(
            f"[eval-gate] PASSED ({len(waived)} tracked allow-fail exception(s)).",
            flush=True,
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
