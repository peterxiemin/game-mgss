#!/usr/bin/env python3
"""Compute monotonic Android versionName / versionCode from SemVer tags & Conventional Commits."""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

BREAKING_HEADER_RE = re.compile(r"^[a-zA-Z]+(\([^)]+\))?!:")
FEAT_HEADER_RE = re.compile(r"^feat(\([^)]+\))?:")
SEMVER_RE = re.compile(r"^[vV]?(\d+)\.(\d+)(?:\.(\d+))?")


def parse_semver(tag: str) -> tuple[int, int, int]:
    cleaned = tag.strip()
    m = SEMVER_RE.match(cleaned)
    if not m:
        raise ValueError(f"Invalid SemVer tag: {tag!r}")
    major = int(m.group(1))
    minor = int(m.group(2))
    patch = int(m.group(3)) if m.group(3) is not None else 0
    return major, minor, patch


def compute_version_code(major: int, minor: int, patch: int) -> int:
    return major * 10000 + minor * 100 + patch


def detect_bump(commits: list[str]) -> str:
    bump = "patch"
    for entry in commits:
        text = entry.strip()
        if not text:
            continue
        first_line = text.splitlines()[0].strip()
        if "BREAKING CHANGE" in text or "BREAKING-CHANGE" in text or BREAKING_HEADER_RE.match(first_line):
            return "major"
        if FEAT_HEADER_RE.match(first_line):
            bump = "minor"
    return bump


def bump_semver(major: int, minor: int, patch: int, bump: str) -> tuple[int, int, int]:
    if bump == "major":
        return major + 1, 0, 0
    if bump == "minor":
        return major, minor + 1, 0
    if bump == "patch":
        return major, minor, patch + 1
    raise ValueError(f"Unsupported bump type: {bump!r}")


def find_latest_semver_tag() -> str:
    proc = subprocess.run(
        ["git", "tag", "--list", "v*"],
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        return "v0.0.0"
    candidates: list[tuple[tuple[int, int, int], str]] = []
    for raw in proc.stdout.splitlines():
        tag = raw.strip()
        if not tag:
            continue
        try:
            ver = parse_semver(tag)
            candidates.append((ver, tag))
        except ValueError:
            continue
    if not candidates:
        return "v0.0.0"
    candidates.sort(key=lambda item: item[0])
    return candidates[-1][1]


def read_commits_in_range(commits_range: str) -> list[str]:
    sep = "===MGSS_COMMIT_END==="
    proc = subprocess.run(
        ["git", "log", f"--format=%s%n%b{sep}", commits_range],
        capture_output=True,
        text=True,
        check=True,
    )
    return [block.strip() for block in proc.stdout.split(sep) if block.strip()]


def write_version_props(path: Path, version_name: str, version_code: int) -> None:
    content = (
        "# Baseline version for local builds. CI release builds override via -PversionName / -PversionCode\n"
        "# computed automatically from Git tags + Conventional Commits (see scripts/compute-next-version.py).\n"
        f"VERSION_NAME={version_name}\n"
        f"VERSION_CODE={version_code}\n"
    )
    path.write_text(content, encoding="utf-8")


def append_github_output(path: Path, data: dict[str, str | int]) -> None:
    with path.open("a", encoding="utf-8") as f:
        for k, v in data.items():
            f.write(f"{k}={v}\n")


def main() -> int:
    parser = argparse.ArgumentParser(description="Compute next SemVer and Android versionCode.")
    parser.add_argument("--current-tag", help="Current release tag (e.g. v1.0.0). Defaults to latest v* git tag.")
    parser.add_argument("--bump", choices=["auto", "patch", "minor", "major"], default="auto")
    parser.add_argument("--commits-range", help="Git commit range (e.g. v1.0.0..HEAD) used when --bump auto.")
    parser.add_argument("--tag-mode", help="Do not increment; compute outputs directly from an existing tag.")
    parser.add_argument("--write-props", type=Path, help="Optional path to version.properties to update.")
    parser.add_argument("--github-output", type=Path, help="Optional $GITHUB_OUTPUT file to append outputs.")
    args = parser.parse_args()

    if args.tag_mode:
        major, minor, patch = parse_semver(args.tag_mode)
        bump_used = "tag"
        current_tag = args.tag_mode.strip()
    else:
        current_tag = args.current_tag.strip() if args.current_tag else find_latest_semver_tag()
        cur_major, cur_minor, cur_patch = parse_semver(current_tag)
        if args.bump == "auto":
            commits = read_commits_in_range(args.commits_range) if args.commits_range else []
            bump_used = detect_bump(commits)
        else:
            bump_used = args.bump
        major, minor, patch = bump_semver(cur_major, cur_minor, cur_patch, bump_used)

    version_name = f"{major}.{minor}.{patch}"
    version_code = compute_version_code(major, minor, patch)
    tag = f"v{version_name}"

    result: dict[str, str | int] = {
        "previous_tag": current_tag,
        "bump": bump_used,
        "tag": tag,
        "version_name": version_name,
        "version_code": version_code,
    }

    if args.write_props:
        write_version_props(args.write_props, version_name, version_code)
    if args.github_output:
        append_github_output(args.github_output, result)

    print(json.dumps(result, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
