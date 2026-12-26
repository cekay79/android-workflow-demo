#!/usr/bin/env python3
"""Read latest mobile debug & crash logs from isolated Firestore database android-workflow-demo-db."""

import json
import subprocess
import urllib.request

PROJECT_ID = "cekay-322611"
DATABASE_ID = "android-workflow-demo-db"


def get_access_token() -> str:
    return subprocess.check_output(
        ["gcloud", "auth", "print-access-token", "--quiet"],
        text=True,
    ).strip()


def fetch_latest_logs(limit: int = 15):
    token = get_access_token()
    url = (
        f"https://firestore.googleapis.com/v1/projects/{PROJECT_ID}"
        f"/databases/{DATABASE_ID}/documents:runQuery"
    )
    query = {
        "structuredQuery": {
            "from": [{"collectionId": "debug_logs", "allDescendants": True}],
            "limit": limit,
        }
    }
    req = urllib.request.Request(
        url,
        data=json.dumps(query).encode("utf-8"),
        headers={
            "Authorization": f"Bearer {token}",
            "X-Goog-User-Project": PROJECT_ID,
            "Content-Type": "application/json",
        },
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=10) as resp:
        rows = json.loads(resp.read().decode("utf-8"))

    docs = [r["document"] for r in rows if "document" in r]
    docs.sort(
        key=lambda d: d.get("fields", {}).get("createdAt", {}).get("timestampValue", ""),
        reverse=True,
    )
    if not docs:
        print(f"No logs in {DATABASE_ID} yet.")
        return

    for doc in docs:
        f = doc.get("fields", {})
        ts = f.get("createdAt", {}).get("timestampValue", "-")
        lvl = f.get("level", {}).get("stringValue", "INFO")
        tag = f.get("tag", {}).get("stringValue", "App")
        msg = f.get("message", {}).get("stringValue", "")
        dev = f.get("deviceModel", {}).get("stringValue", "")
        ver = f.get("appVersion", {}).get("stringValue", "")
        vc = f.get("versionCode", {}).get("integerValue", "")
        trace = f.get("stackTrace", {}).get("stringValue", "")
        print(f"[{ts}] {lvl}/{tag} ({dev}, v{ver} #{vc}): {msg}")
        if trace:
            print("  Stacktrace:", "\n  ".join(trace.splitlines()[:8]))


if __name__ == "__main__":
    fetch_latest_logs()
