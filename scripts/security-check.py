#!/usr/bin/env python3
"""Public-repository security scanner for secrets, PII, local paths, and binary metadata."""

from __future__ import annotations

import argparse
import json
import re
import struct
import subprocess
import sys
import zlib
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Iterable

IGNORE_MARKER = "security-check:" + " ignore"

FORBIDDEN_BASENAMES = {
    "keystore.properties",
    "local.properties",
    "credentials.json",
    "google-services.json",
    "id_rsa",
    "id_dsa",
    "id_ecdsa",
    "id_ed25519",
}

ALLOWED_ENV_NAMES = {
    ".env.example",
    ".env.sample",
    ".env.template",
}

FORBIDDEN_EXTENSIONS = {
    ".jks",
    ".keystore",
    ".p12",
    ".pfx",
    ".pem",
    ".key",
    ".apk",
    ".aab",
    ".mobileprovision",
}

BINARY_EXTENSIONS = {
    ".png",
    ".jpg",
    ".jpeg",
    ".webp",
    ".gif",
    ".ico",
    ".wav",
    ".ogg",
    ".mp3",
    ".jar",
    ".bin",
    ".so",
    ".dex",
    ".class",
    ".zip",
    ".gz",
    ".apk",
    ".aab",
}

CODE_EXTENSIONS = {".kt", ".kts", ".java", ".py", ".js", ".ts", ".sh"}
CONFIG_DOC_EXTENSIONS = {
    ".properties",
    ".yml",
    ".yaml",
    ".json",
    ".toml",
    ".md",
    ".txt",
    ".xml",
    ".cfg",
    ".conf",
    ".ini",
    ".env",
}

SAFE_EMAIL_DOMAINS = {
    "example.com",
    "example.org",
    "example.net",
    "users.noreply.github.com",
    "noreply.github.com",
}

PERSONAL_PATH_PATTERNS = [
    re.compile(r"(?<![A-Za-z0-9_])/(?:home|Users)/[A-Za-z0-9._-]+(?:/[^\s`\'\"<>)\]]*)?"),
    re.compile(r"[A-Za-z]:\\Users\\[A-Za-z0-9._-]+(?:\\[^\s`\'\"<>)\]]*)?"),
]

EMAIL_RE = re.compile(r"[A-Za-z0-9._%+-]+@([A-Za-z0-9.-]+\.[A-Za-z]{2,})")

SECRET_TOKEN_PATTERNS = [
    re.compile(r"-----BEGIN\s+(?:RSA\s+|DSA\s+|EC\s+|OPENSSH\s+|PGP\s+|ENCRYPTED\s+)?PRIVATE\s+KEY-----"),
    re.compile(r"\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{20,}\b"),
    re.compile(r"\bgithub_pat_[A-Za-z0-9_]{20,}\b"),
    re.compile(r"\bAIza[0-9A-Za-z_-]{30,}\b"),
    re.compile(r"\b(?:AKIA|ASIA)[0-9A-Z]{16}\b"),
    re.compile(r"\bsk-(?:proj-|ant-|live_|test_)?[A-Za-z0-9_-]{20,}\b"),
    re.compile(r"\bxox[baprs]-[A-Za-z0-9-]{10,}\b"),
    re.compile(r"\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\b"),
]

SENSITIVE_KEY_NAMES = (
    r"(?:storePassword|keyPassword|MGSS_KEYSTORE_PASSWORD|MGSS_KEY_PASSWORD|"
    r"api_secret|client_secret|access_token)"
)
CODE_ASSIGN_RE = re.compile(
    rf"\b{SENSITIVE_KEY_NAMES}\b\s*[=:]\s*[\"']([^\"']{{6,}})[\"']",
    re.IGNORECASE,
)
CONFIG_ASSIGN_RE = re.compile(
    rf"(?:^|[\s{{,])[\"']?{SENSITIVE_KEY_NAMES}[\"']?\s*[=:]\s*[\"']?([^\s,\"'#}}]+)[\"']?",
    re.IGNORECASE,
)

PLACEHOLDER_PREFIXES = (
    "your-",
    "your_",
    "changeme",
    "change-me",
    "placeholder",
    "example",
    "dummy",
    "fake",
    "xxx",
    "***",
)
PLACEHOLDER_EXACT = {"test-password", "test_password", "password", "secret", "redacted"}

PRIVATE_IPV4_RE = re.compile(
    r"(?<![0-9.])((?:192\.168|10\.\d{1,3}|172\.(?:1[6-9]|2\d|3[01]))\.\d{1,3}\.\d{1,3})(?![0-9.])"
)
CN_MOBILE_RE = re.compile(r"(?<![0-9a-fA-F_.-])(1[3-9]\d{9})(?![0-9a-fA-F_.-])")

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"


@dataclass(frozen=True)
class Finding:
    rule: str
    path: str
    line: int
    match: str
    message: str


def mask_secret(value: str) -> str:
    """Redact the middle of secret matches so logs never print raw credentials."""
    if len(value) <= 8:
        return "***"
    return f"{value[:4]}...{value[-4:]}"


def _is_placeholder_value(raw: str) -> bool:
    val = raw.strip().strip("\"'")
    if not val or len(val) < 6:
        return True
    if val.startswith(("${", "$")) or (val.startswith("<") and val.endswith(">")):
        return True
    lower = val.lower()
    if lower in PLACEHOLDER_EXACT:
        return True
    if any(lower.startswith(prefix) for prefix in PLACEHOLDER_PREFIXES):
        return True
    if set(val) <= {"*", "x", "X", "."}:
        return True
    return False


def _is_valid_ipv4(ip_str: str) -> bool:
    parts = ip_str.split(".")
    if len(parts) != 4:
        return False
    return all(part.isdigit() and 0 <= int(part) <= 255 for part in parts)


def _normalize_rel_path(rel_path: str) -> str:
    norm = rel_path.replace("\\", "/")
    while norm.startswith("./"):
        norm = norm[2:]
    return norm


def check_forbidden_file(rel_path: str) -> list[Finding]:
    norm = _normalize_rel_path(rel_path)
    p = Path(norm)
    name_lower = p.name.lower()
    suffix_lower = p.suffix.lower()

    if norm.startswith(".memory/private/"):
        return [
            Finding(
                rule="forbidden-file",
                path=norm,
                line=0,
                match=norm,
                message="Private memory directory must not be tracked in a public repository",
            )
        ]

    if name_lower in FORBIDDEN_BASENAMES:
        return [
            Finding(
                rule="forbidden-file",
                path=norm,
                line=0,
                match=p.name,
                message=f"Forbidden sensitive file '{p.name}' must not be committed",
            )
        ]

    if (name_lower == ".env" or name_lower.startswith(".env.")) and name_lower not in ALLOWED_ENV_NAMES:
        return [
            Finding(
                rule="forbidden-file",
                path=norm,
                line=0,
                match=p.name,
                message=f"Environment file '{p.name}' must not be committed",
            )
        ]

    if suffix_lower in FORBIDDEN_EXTENSIONS:
        return [
            Finding(
                rule="forbidden-file",
                path=norm,
                line=0,
                match=p.name,
                message=f"Sensitive binary/key extension '{suffix_lower}' must not be committed",
            )
        ]

    if ("service-account" in name_lower or "service_account" in name_lower) and suffix_lower == ".json":
        return [
            Finding(
                rule="forbidden-file",
                path=norm,
                line=0,
                match=p.name,
                message="Service account credential JSON must not be committed",
            )
        ]

    return []


def _scan_common_pii_and_secrets(text: str, rel_path: str, line_no: int) -> list[Finding]:
    findings: list[Finding] = []
    for pat in PERSONAL_PATH_PATTERNS:
        for m in pat.finditer(text):
            findings.append(
                Finding(
                    rule="personal-path",
                    path=rel_path,
                    line=line_no,
                    match=m.group(0),
                    message="Personal local filesystem path detected; use a generic placeholder instead",
                )
            )

    for m in EMAIL_RE.finditer(text):
        domain = m.group(1).lower()
        if domain not in SAFE_EMAIL_DOMAINS:
            findings.append(
                Finding(
                    rule="personal-email",
                    path=rel_path,
                    line=line_no,
                    match=m.group(0),
                    message="Personal or non-allowlisted email address detected",
                )
            )

    for pat in SECRET_TOKEN_PATTERNS:
        for m in pat.finditer(text):
            findings.append(
                Finding(
                    rule="secret-credential",
                    path=rel_path,
                    line=line_no,
                    match=mask_secret(m.group(0)),
                    message="Potential private key, API token, or secret credential detected",
                )
            )
    return findings


def scan_text(rel_path: str, content: str) -> list[Finding]:
    norm = _normalize_rel_path(rel_path)
    suffix = Path(norm).suffix.lower()
    is_code = suffix in CODE_EXTENSIONS
    is_config_or_doc = suffix in CONFIG_DOC_EXTENSIONS or Path(norm).name.startswith(".env")

    findings: list[Finding] = []
    for line_no, line in enumerate(content.splitlines(), 1):
        if IGNORE_MARKER in line:
            continue

        findings.extend(_scan_common_pii_and_secrets(line, norm, line_no))

        if is_code:
            for m in CODE_ASSIGN_RE.finditer(line):
                val = m.group(1)
                if not _is_placeholder_value(val):
                    findings.append(
                        Finding(
                            rule="secret-credential",
                            path=norm,
                            line=line_no,
                            match=mask_secret(val),
                            message="Hardcoded password/secret literal detected in code",
                        )
                    )
        elif is_config_or_doc:
            for m in CONFIG_ASSIGN_RE.finditer(line):
                val = m.group(1)
                if not _is_placeholder_value(val):
                    findings.append(
                        Finding(
                            rule="secret-credential",
                            path=norm,
                            line=line_no,
                            match=mask_secret(val),
                            message="Hardcoded password/secret value detected in config/documentation",
                        )
                    )

        for m in PRIVATE_IPV4_RE.finditer(line):
            ip_val = m.group(1)
            if _is_valid_ipv4(ip_val):
                findings.append(
                    Finding(
                        rule="private-ip-or-phone",
                        path=norm,
                        line=line_no,
                        match=ip_val,
                        message="Private internal IPv4 address detected",
                    )
                )

        for m in CN_MOBILE_RE.finditer(line):
            findings.append(
                Finding(
                    rule="private-ip-or-phone",
                    path=norm,
                    line=line_no,
                    match=m.group(1),
                    message="Potential phone number detected",
                )
            )

    return findings


def scan_png_metadata(rel_path: str, data: bytes) -> list[Finding]:
    norm = _normalize_rel_path(rel_path)
    if not data.startswith(PNG_SIGNATURE):
        return []

    findings: list[Finding] = []
    pos = len(PNG_SIGNATURE)
    while pos + 12 <= len(data):
        length, ctype = struct.unpack(">I4s", data[pos : pos + 8])
        chunk_end = pos + 8 + length
        if chunk_end + 4 > len(data):
            break
        cdata = data[pos + 8 : chunk_end]

        if ctype == b"eXIf":
            findings.append(
                Finding(
                    rule="binary-metadata",
                    path=norm,
                    line=0,
                    match="PNG eXIf",
                    message="PNG image contains EXIF metadata chunk; strip metadata before publishing",
                )
            )
        elif ctype in (b"tEXt", b"iTXt", b"zTXt"):
            decoded = ""
            if ctype == b"zTXt":
                nul_idx = cdata.find(b"\x00")
                if nul_idx != -1 and nul_idx + 2 <= len(cdata):
                    keyword = cdata[:nul_idx].decode("latin-1", errors="replace")
                    comp_payload = cdata[nul_idx + 2 :]
                    try:
                        text_part = zlib.decompress(comp_payload).decode("utf-8", errors="replace")
                    except zlib.error:
                        text_part = ""
                    decoded = f"{keyword}: {text_part}"
                else:
                    decoded = cdata.decode("latin-1", errors="replace")
            else:
                decoded = cdata.replace(b"\x00", b" ").decode("utf-8", errors="replace")

            findings.extend(_scan_common_pii_and_secrets(decoded, norm, 0))

        pos = chunk_end + 4
        if ctype == b"IEND":
            break
    return findings


def scan_ogg_metadata(rel_path: str, data: bytes) -> list[Finding]:
    norm = _normalize_rel_path(rel_path)
    idx = data.find(b"\x03vorbis")
    if idx == -1:
        return []

    findings: list[Finding] = []
    p = idx + 7
    if p + 4 > len(data):
        return []
    vlen = struct.unpack("<I", data[p : p + 4])[0]
    p += 4
    if p + vlen + 4 > len(data):
        return []
    vendor = data[p : p + vlen].decode("utf-8", errors="replace")
    p += vlen
    findings.extend(_scan_common_pii_and_secrets(vendor, norm, 0))

    cnt = struct.unpack("<I", data[p : p + 4])[0]
    p += 4
    for _ in range(min(cnt, 64)):
        if p + 4 > len(data):
            break
        clen = struct.unpack("<I", data[p : p + 4])[0]
        p += 4
        if p + clen > len(data):
            break
        comment = data[p : p + clen].decode("utf-8", errors="replace")
        p += clen
        findings.extend(_scan_common_pii_and_secrets(comment, norm, 0))
    return findings


def scan_file(repo_root: Path, rel_path: str) -> list[Finding]:
    norm = _normalize_rel_path(rel_path)
    findings = check_forbidden_file(norm)
    file_path = repo_root / norm
    if not file_path.is_file():
        return findings

    suffix = file_path.suffix.lower()
    raw = file_path.read_bytes()

    if suffix == ".png":
        findings.extend(scan_png_metadata(norm, raw))
        return findings
    if suffix == ".ogg":
        findings.extend(scan_ogg_metadata(norm, raw))
        return findings

    if suffix in BINARY_EXTENSIONS or b"\x00" in raw[:4096]:
        return findings

    text = raw.decode("utf-8", errors="replace")
    findings.extend(scan_text(norm, text))
    return findings


def _git_file_list(repo_root: Path, staged_only: bool) -> list[str]:
    cmd = (
        ["git", "diff", "--cached", "--name-only", "--diff-filter=ACMR", "-z"]
        if staged_only
        else ["git", "ls-files", "-z"]
    )
    proc = subprocess.run(
        cmd,
        cwd=repo_root,
        capture_output=True,
        check=True,
    )
    items = [chunk.decode("utf-8", errors="surrogateescape") for chunk in proc.stdout.split(b"\x00") if chunk]
    return sorted(items)


def scan_repository(
    repo_root: Path,
    *,
    staged_only: bool = False,
    explicit_paths: Iterable[str] | None = None,
) -> list[Finding]:
    if explicit_paths is not None:
        targets = []
        for raw_p in explicit_paths:
            p = Path(raw_p)
            if p.is_absolute():
                try:
                    rel = p.resolve().relative_to(repo_root.resolve()).as_posix()
                except ValueError:
                    rel = p.as_posix()
            else:
                rel = p.as_posix()
            targets.append(rel)
    else:
        targets = _git_file_list(repo_root, staged_only=staged_only)

    findings: list[Finding] = []
    for rel_path in targets:
        findings.extend(scan_file(repo_root, rel_path))
    return findings


def format_findings(findings: list[Finding]) -> str:
    if not findings:
        return "Security check passed: 0 issues found."
    lines = [f"Security check FAILED: {len(findings)} issue(s) found:"]
    for item in findings:
        loc = f"{item.path}:{item.line}" if item.line > 0 else item.path
        lines.append(f"  [{item.rule}] {loc} ({item.match}): {item.message}")
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Scan repository files for secrets, PII, and local paths.")
    parser.add_argument(
        "--repo-root",
        type=Path,
        default=Path(__file__).resolve().parent.parent,
        help="Repository root directory (defaults to parent of scripts/).",
    )
    mode_group = parser.add_mutually_exclusive_group()
    mode_group.add_argument(
        "--staged",
        action="store_true",
        help="Scan only git-staged files (git diff --cached).",
    )
    mode_group.add_argument(
        "--paths",
        nargs="+",
        help="Explicit file paths (relative to repo root or absolute) to scan.",
    )
    parser.add_argument(
        "--json",
        action="store_true",
        help="Output findings as JSON.",
    )
    args = parser.parse_args(argv)

    findings = scan_repository(
        args.repo_root,
        staged_only=args.staged,
        explicit_paths=args.paths,
    )
    if args.json:
        print(json.dumps([asdict(f) for f in findings], ensure_ascii=False, indent=2))
    else:
        print(format_findings(findings))
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main())
