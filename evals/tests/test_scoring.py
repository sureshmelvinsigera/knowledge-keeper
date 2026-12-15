import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from scoring import score_case, summarize  # noqa: E402

A = "meetings/2026-03-14-architecture-review.md"
B = "meetings/2026-08-10-standup-notes.md"
C = "designs/2025-08-20-payment-service-design.md"


def src(*paths):
    return [{"path": p} for p in paths]


def test_perfect_retrieval_and_citation():
    case = {"id": "x", "expected_sources": [A, B]}
    r = score_case(case, f"See 2026-03-14-architecture-review.md and 2026-08-10-standup-notes.md", src(A, B))
    assert (r.precision, r.recall) == (1.0, 1.0) and r.citation_ok and r.passed


def test_partial_recall_and_extra_chunk_lowers_precision():
    case = {"id": "x", "expected_sources": [A, B]}
    r = score_case(case, "2026-03-14-architecture-review.md", src(A, C))
    assert r.recall == 0.5 and r.precision == 0.5 and not r.passed


def test_duplicate_chunks_of_same_source_count_once():
    case = {"id": "x", "expected_sources": [A]}
    r = score_case(case, "architecture-review.md", src(A, A, A))
    assert r.precision == 1.0 and r.recall == 1.0


def test_forbidden_source_fails_temporal():
    case = {"id": "x", "expected_sources": [C], "forbidden_sources": [B]}
    r = score_case(case, "2025-08-20-payment-service-design.md", src(C, B))
    assert r.recall == 1.0 and not r.temporal_ok and not r.passed


def test_invented_citation_fails_citation_accuracy():
    case = {"id": "x", "expected_sources": [A], "_vault_paths": [A, B, C]}
    r = score_case(case, "From 2026-03-14-architecture-review.md and 2026-08-10-standup-notes.md", src(A))
    assert not r.citation_ok


def test_reply_naming_no_source_fails_citation():
    case = {"id": "x", "expected_sources": [A]}
    assert not score_case(case, "Keys rotate quarterly.", src(A)).citation_ok


def test_absence_passes_only_when_nothing_retrieved():
    case = {"id": "g", "expected_sources": [], "expect_no_answer": True}
    assert score_case(case, "not in your documents", []).passed
    assert not score_case(case, "GraphQL decided", src(A)).passed


def test_summarize_excludes_errors_from_averages_but_counts_them():
    from scoring import CaseResult
    ok = CaseResult("a", 1.0, 1.0, True, True, True)
    bad = CaseResult("b", 0, 0, False, False, False, error="timeout")
    s = summarize([ok, bad])
    assert s["cases"] == 2 and s["errors"] == 1 and s["passed"] == 1 and s["recall"] == 1.0 and s["pass_rate"] == 0.5


def test_golden_file_is_well_formed():
    g = json.loads((Path(__file__).resolve().parents[1] / "golden.json").read_text())["questions"]
    ids = [c["id"] for c in g]
    assert len(ids) == len(set(ids))
    for c in g:
        assert c["question"] and ("expected_sources" in c)
        for p in c.get("from", ""), c.get("to", ""):
            assert p == "" or len(p) == 10
