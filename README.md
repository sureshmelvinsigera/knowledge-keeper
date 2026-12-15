# Knowledge Keeper 🧠

> Private RAG in a zero-egress environment: a Java + Spring AI agent system that turns confidential documents into a searchable, **time-aware**, citation-backed assistant — with zero data leaving the machine by default.

**The deployment problem this demonstrates:** every organization wants AI over its private documents; almost none can ship those documents to a cloud API. Hospitals, banks, law firms, and government teams all ask the same question — *"how do we get LLM value when our data can't leave the boundary?"* Knowledge Keeper is a working answer, built and documented like a customer engagement: local inference, local embeddings, local vector store, cited answers, and an evaluation harness that proves retrieval quality instead of asserting it.

The "customer" here is a real confidentiality-constrained user (a Proton Drive user — me), but the architecture is the one an enterprise deployment would use.

## What it does

- **Ask questions, get cited answers** — "what did we decide about JWT rotation?" → the decision, when it was made, when it was amended, with 📎 links to the source documents.
- **Time-aware retrieval** — every chunk carries a `docDate` extracted from the *content* (not file mtime, which lies). "Minutes from around this time last year" becomes a date-filtered vector search. Vanilla RAG fails exactly here; this doesn't.
- **Then-vs-now comparison** — `compareOverTime(topic, periodA, periodB)` runs two filtered retrievals and synthesizes what changed: *"how has our thinking on the payment service shifted over 12 months?"*
- **Version history** — updated documents don't overwrite the past. Superseded chunks are kept and marked, so both "what's current?" and "what did this say in January?" answer correctly.
- **Zero-egress by default** — Ollama for chat + embeddings, pgvector for storage. The default configuration makes no network calls to any AI provider. Cloud "smart mode" is an explicit opt-in profile — the same conversation an FDE has with every CISO.

## Architecture

A deliberately **single Spring Boot application** (modular monolith — agents as modules, not microservices): right-sized for the problem, honest about what a first deployment should be.

```mermaid
flowchart TD
    U["You · chat UI"] --> O["Master orchestrator<br/>routes via tool calling"]
    O --> I["Ingestion agent<br/>sync · parse · chunk · date-extract"]
    O --> Q["Knowledge Q&A agent<br/>filtered RAG + citations"]
    O --> C["Curator agent<br/>tags · links · summaries"]
    PD[("Proton Drive<br/>sync folder or CLI")] --> I
    I --> VS[("pgvector<br/>chunks + metadata + versions")]
    Q --> VS
    C --> VS
    E["Eval harness · Python<br/>golden questions → retrieval scores"] -.-> Q
```

| Component | Responsibility |
|---|---|
| **Master orchestrator** | Single `ChatClient` whose registered `@Tool`s *are* the sub-agents; the LLM routes intent. Conversation memory via `MessageChatMemoryAdvisor`. |
| **Ingestion agent** | Watches the source folder; Tika parses (PDF/docx/md/HTML); LLM extracts the true document date; chunks, embeds, upserts with metadata (`docDate`, `docType`, `version`, hash). Change detection via content hashes. |
| **Knowledge Q&A agent** | RAG with metadata filter expressions — date ranges, doc types, version status. Every answer cites sources. Includes `compareOverTime` and `listRecentDocuments` (recency is a SQL problem, not a similarity problem). |
| **Curator agent** | Async: summaries, tags, cross-links between documents. Turns a pile of files into a navigable knowledge base over time. |
| **Storage backend** | Pluggable `StorageBackend`: local sync folder (default), Proton Drive CLI, rclone. The source system is an adapter, not a dependency. |
| **Eval harness** | **Python.** Golden question set with expected source documents; scores retrieval precision/recall and citation accuracy against the running system. Quality is measured, not vibes. |

## Tech stack

- **Java 21, Spring Boot 4.1, Spring AI 2.0** (Maven)
- **Postgres + pgvector** — chunks, metadata, version history in one store
- **Apache Tika** — document parsing
- **Ollama** — `qwen3` for chat/routing, `nomic-embed-text` for embeddings (both local); cloud smart-mode profile optional
- **Python 3.12** — evaluation harness (`evals/`)
- **Docker Compose** — one-command infrastructure

## Getting started

Prereqs: Java 21, Docker, [Ollama](https://ollama.com) with models pulled:

```bash
ollama pull qwen3
ollama pull nomic-embed-text
```

Run:

```bash
git clone git@github.com:sureshmelvinsigera/knowledge-keeper.git
cd knowledge-keeper
cp .env.example .env            # set your own POSTGRES_PASSWORD
docker compose up -d            # Postgres + pgvector
./mvnw spring-boot:run
```

Open **http://localhost:8080** for the chat UI, or ask it something it *couldn't* know without your documents:

```bash
curl -s localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "What did we decide about JWT rotation?"}'
```

It answers from the vault — the quarterly-rotation decision, the August amendment — and returns a structured `sources` list (path, date, version, status). Optional request fields: `from`/`to` (yyyy-MM-dd) to scope by document date, and `includeHistory` to also search superseded versions. First call takes ~10–30s while Ollama loads the model; fast afterwards. No Ollama installed? `docker compose --profile bundled up -d` runs it in a container instead (slower on macOS — no GPU passthrough).

The repo ships with **`sample-vault/`** — synthetic design docs and meeting notes spanning Aug 2025 → Aug 2026 — so cited Q&A and (soon) compare-over-time are demoable without any private data. Point `keeper.ingestion.vault-path` at your own folder to make it yours; the scanner picks up new and changed files within 30 seconds.

**Never ingest real private data into a committed database or fixture.** Real vaults are git-ignored; see [Privacy notes](#privacy-notes).

## Evaluation

`evals/` (Python) holds a golden set: questions → expected source documents → expected date scopes. The harness queries the running system and reports retrieval precision/recall, citation accuracy, and temporal correctness; `--record` appends scores per commit and `--min-pass-rate` gates CI-style. See [`evals/README.md`](evals/README.md).

```bash
python evals/run_evals.py --record
python -m pytest evals/tests
```

## Demo

**In progress** — the before/after pair is already real: the same question ("what did we decide about JWT rotation?") answered generically *before* the RAG wire and answered from the vault, with citations, *after* — transcripts live in [`demo/`](demo/). The 2–3 minute video lands with Phase 5: the problem in one sentence, live cited Q&A, a compare-over-time question, and the proof of the claim — locally, the network tab showing zero egress; deployed (Phase 8), the VPC route table showing there is no route out.

## Roadmap

Each phase ships something working. Demo and evals are **core phases, not stretch** — this project is done when it demos, not when it compiles.

- [x] **Phase 0 — Foundations**: Spring Boot 4.1 + Spring AI 2.0 skeleton, compose (pgvector), first `ChatClient` call against local Ollama
- [x] **Phase 1 — ETL**: scheduled vault scanner → Tika → chunking → embeddings → pgvector, hash-based change detection (`doc_date` from filename for now; LLM date extraction from content is a planned upgrade)
- [x] **Phase 2 — RAG Q&A**: `QuestionAnswerAdvisor` over pgvector — answers grounded in the vault, sources cited, honest "not in my documents" under absence (metadata date filters arrive with the Phase 3 tools)
- [ ] **Phase 3 — Agents**: tools with date filters, `compareOverTime`, `listRecentDocuments`, orchestrator with memory
- [~] **Phase 4 — Versioning & curator**: superseded-chunk model, async summaries/tags/links — *code written; not yet compiled or run against Postgres/Ollama*
- [~] **Phase 5 — UI & demo**: web chat UI with structured, clickable citations (`/`), date range + history toggle — *UI verified against a stub backend; demo video/GIFs not recorded, shot list in [`docs/DEMO.md`](docs/DEMO.md)*
- [~] **Phase 6 — Evals (Python)**: golden set, harness, scoring unit tests + CI, per-commit history (`evals/`) — *scoring tests pass; no full run against the live system yet*
- [~] **Phase 7 — Write-up**: engagement-report draft in [`docs/case-study.md`](docs/case-study.md) — *measured results still to be filled in after the first eval run*
- [ ] **Phase 8 — Customer-VPC deployment**: Terraform a private AWS VPC (no internet gateway on app subnets — egress impossible by construction); full stack on one EC2 instance, models staged before lockdown; SSM Session Manager access only; secrets in Parameter Store via instance IAM role; spin-up/tear-down, ~$12/mo only while running
- [ ] **Stretch**: Proton Drive CLI backend, knowledge-graph view, weekly digest, smart-mode profile

## Design decisions

Recorded in [`DECISIONS.md`](DECISIONS.md) as they're made: why a modular monolith over microservices · why Boot 4.1 + Spring AI 2.0 for a greenfield start · why local models are the default and cloud is opt-in · why models run native in dev but containerized on GPU servers · why document dates come from content, not mtime · why recency queries bypass vector search · why evals live in Python.

## Privacy notes

- `sample-vault/` is synthetic; real vaults are git-ignored (`vault/` from day one).
- DB dumps, embedding caches, and test fixtures must never contain personal content.
- Default configuration makes **zero** network calls to AI providers. The cloud profile exists, is off, and says so.

## License

MIT