#!/usr/bin/env python3
"""Run the golden set against a running Knowledge Keeper and score it.

    python evals/run_evals.py                         # score, print table
    python evals/run_evals.py --record                # also append to evals/results/history.jsonl
    python evals/run_evals.py --min-pass-rate 0.85    # exit 1 below the threshold (CI gate)

Standard library only. Talks to POST /api/v1/chat and GET /api/v1/ingestion/files.
"""
from __future__ import annotations

import argparse
import json
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from scoring import CaseResult, score_case, summarize  # noqa: E402

HERE = Path(__file__).parent


def post_json(url: str, payload: dict, timeout: int) -> dict:
    req = urllib.request.Request(url, data=json.dumps(payload).encode(),
                                 headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.load(resp)


def get_json(url: str, timeout: int):
    with urllib.request.urlopen(url, timeout=timeout) as resp:
        return json.load(resp)


def git_sha() -> str:
    try:
        return subprocess.check_output(["git", "rev-parse", "--short", "HEAD"],
                                       cwd=HERE, text=True, stderr=subprocess.DEVNULL).strip()
    except Exception:
        return "unknown"


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--base-url", default="http://localhost:8080")
    ap.add_argument("--golden", default=str(HERE / "golden.json"))
    ap.add_argument("--timeout", type=int, default=180, help="seconds per question (first call loads the model)")
    ap.add_argument("--record", action="store_true", help="append the summary to evals/results/history.jsonl")
    ap.add_argument("--min-pass-rate", type=float, default=None)
    args = ap.parse_args()

    golden = json.loads(Path(args.golden).read_text())["questions"]
    try:
        vault = [f["path"] for f in get_json(f"{args.base_url}/api/v1/ingestion/files", 30)]
    except Exception as e:
        print(f"Cannot reach {args.base_url}: {e}", file=sys.stderr)
        return 2

    results: list[CaseResult] = []
    for case in golden:
        payload = {"message": case["question"], "from": case.get("from"), "to": case.get("to"),
                   "includeHistory": case.get("include_history", False)}
        try:
            data = post_json(f"{args.base_url}/api/v1/chat", payload, args.timeout)
            r = score_case({**case, "_vault_paths": vault}, data.get("reply", ""), data.get("sources", []))
        except (urllib.error.URLError, TimeoutError, ValueError) as e:
            r = CaseResult(case["id"], 0.0, 0.0, False, False, False, error=str(e))
        results.append(r)
        mark = "PASS" if r.passed else ("ERR " if r.error else "FAIL")
        print(f"{mark}  {r.id:<26} P={r.precision:.2f} R={r.recall:.2f} "
              f"cite={'y' if r.citation_ok else 'n'} time={'y' if r.temporal_ok else 'n'} "
              f"absent={'y' if r.absence_ok else 'n'}" + (f"  {r.error}" if r.error else ""))

    summary = summarize(results)
    print("\n" + json.dumps(summary, indent=2))

    if args.record:
        out = HERE / "results" / "history.jsonl"
        out.parent.mkdir(exist_ok=True)
        with out.open("a") as f:
            f.write(json.dumps({"ts": int(time.time()), "commit": git_sha(), **summary}) + "\n")
        print(f"recorded -> {out}")

    if args.min_pass_rate is not None and summary["pass_rate"] < args.min_pass_rate:
        print(f"pass_rate {summary['pass_rate']} < {args.min_pass_rate}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
