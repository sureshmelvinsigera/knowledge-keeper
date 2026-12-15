"""Pure scoring functions for the Knowledge Keeper eval harness (no I/O, no dependencies)."""
from __future__ import annotations

from dataclasses import dataclass, field


@dataclass
class CaseResult:
    id: str
    precision: float
    recall: float
    citation_ok: bool
    temporal_ok: bool
    absence_ok: bool
    retrieved: list[str] = field(default_factory=list)
    error: str | None = None

    @property
    def passed(self) -> bool:
        return (self.error is None and self.recall == 1.0 and self.citation_ok
                and self.temporal_ok and self.absence_ok)


def _basename(path: str) -> str:
    return path.rsplit("/", 1)[-1]


def score_case(case: dict, reply: str, sources: list[dict]) -> CaseResult:
    """Score one /api/v1/chat response against a golden-set entry.

    precision/recall : retrieved source paths vs expected_sources
    citation_ok      : the reply names at least one retrieved file, and every file it
                       names is one that was actually retrieved (no invented citations)
    temporal_ok      : no forbidden_sources were retrieved (date scoping worked)
    absence_ok       : for expect_no_answer cases, nothing was retrieved
    """
    expected = set(case.get("expected_sources", []))
    forbidden = set(case.get("forbidden_sources", []))
    retrieved = list(dict.fromkeys(s["path"] for s in sources))
    got = set(retrieved)

    hit = len(expected & got)
    recall = hit / len(expected) if expected else 1.0
    precision = hit / len(got) if got else (1.0 if not expected else 0.0)

    if case.get("expect_no_answer"):
        citation_ok = True
        absence_ok = len(got) == 0
    else:
        lowered = reply.lower()
        named = {p for p in got if _basename(p).lower() in lowered}
        citation_ok = bool(named) and named <= got
        # a reply may also name files that were NOT retrieved — check the whole vault listing
        for p in case.get("_vault_paths", []):
            if p not in got and _basename(p).lower() in lowered:
                citation_ok = False
        absence_ok = True

    return CaseResult(
        id=case["id"], precision=precision, recall=recall, citation_ok=citation_ok,
        temporal_ok=not (forbidden & got), absence_ok=absence_ok, retrieved=retrieved,
    )


def summarize(results: list[CaseResult]) -> dict:
    ok = [r for r in results if r.error is None]
    n = len(results) or 1
    return {
        "cases": len(results),
        "passed": sum(r.passed for r in results),
        "errors": sum(r.error is not None for r in results),
        "precision": round(sum(r.precision for r in ok) / (len(ok) or 1), 3),
        "recall": round(sum(r.recall for r in ok) / (len(ok) or 1), 3),
        "citation_accuracy": round(sum(r.citation_ok for r in ok) / (len(ok) or 1), 3),
        "temporal_correctness": round(sum(r.temporal_ok for r in ok) / (len(ok) or 1), 3),
        "pass_rate": round(sum(r.passed for r in results) / n, 3),
    }
