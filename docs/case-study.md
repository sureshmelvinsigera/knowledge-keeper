# Private RAG in a Zero-Egress Environment
### An engagement report

> **Status: draft.** Sections marked ⏳ need measurements from a full local run (Ollama + Postgres).
> Nothing below states a result that has not been measured; where a number belongs, there is a placeholder.

## 1. The ask

Every organization wants an assistant over its private documents. Hospitals, banks, law firms and
government teams can almost never send those documents to a cloud API. The question is not
"can we build RAG?" — it is **"how do we get LLM value when the data cannot leave the boundary?"**

The customer in this engagement is a single, real, confidentiality-constrained user (a Proton Drive
user). The constraints are the ones an enterprise would impose, just at smaller scale:

| Constraint | Consequence |
|---|---|
| No document content leaves the machine | Local inference, local embeddings, local vector store |
| Answers must be checkable | Every answer cites the source documents it used |
| Knowledge changes over time | Decisions get amended; old versions must not silently win |
| "Trust me" is not acceptable | Retrieval quality is measured by a harness, not asserted |

## 2. What was built

A single Spring Boot application (Java 21, Spring Boot 4.1, Spring AI 2.0) — a modular monolith,
deliberately not microservices (see `DECISIONS.md`).

```
vault folder ──scan/hash──▶ Tika parse ─▶ chunk ─▶ embed (Ollama) ─▶ pgvector
                                                         │
          chat UI ─▶ /api/v1/chat ─▶ filtered similarity search ─▶ local LLM ─▶ cited answer
                                                         │
                         curator (async): summary · tags · related documents
```

- **Ingestion.** A scheduled scanner content-hashes every file; only changed files are re-embedded.
  Polling instead of filesystem events, because sync clients write temp files and rename in bursts.
- **Time-aware chunks.** Each chunk carries `doc_date`, `doc_type`, `version` and `status`. Retrieval
  can be scoped to a date range ("what did we decide in 2025?").
- **Version history.** An updated document does not overwrite the past: the new chunks become the
  next version and the old ones are marked `superseded`. Default retrieval searches only `current`;
  "include history" searches everything. The new version is written *before* the old is retired, so a
  failure mid-embedding leaves the previous version live.
- **Cited answers.** The chat endpoint returns the exact chunks it gave the model as structured
  `sources` (path, date, version, status, snippet). The UI renders them as clickable citations.
- **Curator.** After each ingest an async job asks the local model for a summary and tags and finds
  related documents by vector similarity. Failures are logged and dropped — curation can never break
  ingestion or chat.
- **Zero egress by default.** The only network address the AI stack uses is the Ollama base URL
  (localhost). A cloud profile is opt-in and off.

## 3. Why vanilla RAG fails here

Take the sample vault. In March 2026 the team decided signing keys rotate quarterly. In August the
decision was amended: rollover is triggered from CI after a missed rotation. A question about JWT
rotation has two correct-looking sources that disagree in detail. A system that retrieves by
similarity alone has no notion of which is newer, and one that overwrites on update cannot answer
"what did it say in March?" at all. Dates from file modification time are worse — they change
whenever a file is copied or synced — so dates come from the filename/content.

## 4. Measuring it

`evals/golden.json` holds questions with expected source documents, date scopes, sources that must
not appear, and an absence case (a question the vault cannot answer). `evals/run_evals.py` scores:

- retrieval precision and recall
- citation accuracy (the reply names retrieved files, and never invents one)
- temporal correctness (date-scoped questions retrieve nothing out of range)
- absence handling (nothing retrieved → an honest "not in your documents")

The scoring logic has unit tests that run in CI; the full run needs the local stack, and
`--record` appends scores and the commit SHA to `evals/results/history.jsonl` so regressions show up
per commit.

⏳ **Results.** *First full run: precision __ · recall __ · citation accuracy __ · temporal __ ·
pass rate __ (commit __, model qwen3, embeddings nomic-embed-text).*

## 5. What went wrong / honest limitations

- ⏳ Record failures from the first eval run here, and what was changed in response.
- `doc_date` still comes from the filename (mtime fallback); LLM extraction from content is planned.
- The date filter and version filter are implemented in the chat endpoint, not yet exposed as
  agent tools (`compareOverTime`, `listRecentDocuments` — Phase 3).
- The sample vault is tiny and synthetic; the eval numbers say the pipeline works, not that it scales.
- Local models are slower and weaker than frontier APIs. That is the price of the boundary, and it
  is the decision the customer made.

## 6. Proving "zero egress"

⏳ Locally: capture the network tab / `lsof -i` during a chat session and show only localhost
traffic. Deployed (Phase 8): a private VPC with no internet gateway on the application subnets, so
egress is impossible by construction rather than by configuration.

## 7. Takeaways for the next engagement

1. Start from the boundary, not the model: the constraint decides the architecture.
2. Time is a first-class dimension of enterprise knowledge; plan for amendments on day one.
3. Citations are an API contract (structured sources), not a formatting request to the model.
4. Write the eval before you tune anything, so "better" means something.
