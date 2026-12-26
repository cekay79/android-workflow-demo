#!/usr/bin/env python3
"""Publish a signed APK and ota-manifest.json to the single-commit orphan `ota` branch on GitHub.

Why a single-commit orphan `ota` branch?
- Works over standard git HTTPS (`github.com`), bypassing `uploads.github.com` proxy token limitations on remote VMs.
- Keeps `main` 100% binary-free and `ota` strictly 1 commit deep (zero git history bloat).
- Gives smartphones a permanent 1-tap download link AND instant 0-cache-delay OTA metadata.
"""

import datetime
import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
BUILD_GRADLE = REPO_ROOT / "app" / "build.gradle.kts"
DEFAULT_APK = REPO_ROOT / "app" / "build" / "outputs" / "apk" / "release" / "app-release.apk"
APK_TARGET_NAME = "agy-workflow-demo.apk"


def run(cmd: list[str], input_text: str | None = None) -> str:
    return subprocess.check_output(
        cmd,
        cwd=REPO_ROOT,
        input=input_text,
        text=True,
    ).strip()


def extract_build_info() -> tuple[int, str, str]:
    text = BUILD_GRADLE.read_text(encoding="utf-8")
    vc_match = re.search(r"versionCode\s*=\s*(\d+)", text)
    vn_match = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    repo_match = re.search(r'GITHUB_REPO",\s*"\\"([^"]+)\\""', text)
    if not (vc_match and vn_match and repo_match):
        raise RuntimeError("Could not parse versionCode/versionName/GITHUB_REPO from app/build.gradle.kts")
    return int(vc_match.group(1)), vn_match.group(1), repo_match.group(1)


def main():
    notes = sys.argv[1] if len(sys.argv) > 1 else "Signed Antigravity OTA Build"
    apk_path = Path(sys.argv[2]) if len(sys.argv) > 2 else DEFAULT_APK
    if not apk_path.exists():
        raise FileNotFoundError(f"APK not found at {apk_path}. Run ./gradlew assembleRelease first.")

    version_code, version_name, github_repo = extract_build_info()
    apk_size = apk_path.stat().st_size
    now_iso = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    title = f"Build #{version_code} (v{version_name})"

    # 1. Store APK blob in git object database without checking out branch
    apk_blob = run(["git", "hash-object", "-w", str(apk_path)])

    # 2. First create manifest pointing to branch raw URL (always instant via GitHub /raw/ota/)
    manifest = {
        "versionCode": version_code,
        "versionName": version_name,
        "title": title,
        "notes": notes,
        "apkFileName": APK_TARGET_NAME,
        "apkSizeBytes": apk_size,
        "apkDownloadUrl": f"https://github.com/{github_repo}/raw/ota/{APK_TARGET_NAME}",
        "publishedAt": now_iso,
    }
    with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False, encoding="utf-8") as tmp:
        json.dump(manifest, tmp, indent=2, ensure_ascii=False)
        tmp_path = tmp.name

    try:
        manifest_blob = run(["git", "hash-object", "-w", tmp_path])
    finally:
        os.unlink(tmp_path)

    tree_input = (
        f"100644 blob {apk_blob}\t{APK_TARGET_NAME}\n"
        f"100644 blob {manifest_blob}\tota-manifest.json\n"
    )
    tree_sha = run(["git", "mktree"], input_text=tree_input)
    commit_sha = run(["git", "commit-tree", tree_sha, "-m", f"OTA {title}: {notes}"])
    subprocess.check_call(
        ["git", "push", "-f", "origin", f"{commit_sha}:refs/heads/ota"],
        cwd=REPO_ROOT,
    )
    print(f"Published {title} ({apk_size // 1024} KB) to branch 'ota' ({commit_sha[:8]})")
    print(f"Direct 1-Tap Download: https://github.com/{github_repo}/raw/ota/{APK_TARGET_NAME}")


if __name__ == "__main__":
    main()
