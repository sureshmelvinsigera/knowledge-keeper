# Evals

Quality is measured, not asserted. `golden.json` holds questions against `sample-vault/` with the
source documents each must retrieve, date scopes, sources that must *not* appear, and an absence case.

```bash
python evals/run_evals.py                      # needs the app running on :8080
python evals/run_evals.py --record             # append scores + commit SHA to evals/results/history.jsonl
python evals/run_evals.py --min-pass-rate 0.85 # CI-style gate
python -m pytest evals/tests                   # unit tests for the scoring logic (no app needed)
```

| Metric | Meaning |
|---|---|
| precision / recall | retrieved source paths vs `expected_sources` |
| citation accuracy | reply names at least one retrieved file and never names a vault file that wasn't retrieved |
| temporal correctness | no `forbidden_sources` retrieved when a `from`/`to` scope is applied |
| absence | for `expect_no_answer` cases, nothing is retrieved |

The unit tests run in CI (`.github/workflows/evals-unit.yml`). The full run needs Ollama + Postgres,
so it runs locally; `--record` builds the per-commit score history.
