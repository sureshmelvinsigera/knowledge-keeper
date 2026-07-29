# Knowledge Keeper 🧠

> A personal knowledge agent built with **Java + Spring AI** — a master orchestrator and specialized sub-agents that turn your private documents (Proton Drive, local folders) into a searchable, time-aware second brain.

*Working title — rename freely.*

## Why this exists

Cloud AI assistants are great, but pointing one at your **private** knowledge base means shipping your notes, meeting minutes, and documents to someone else's servers. This project keeps everything local: your files stay in end-to-end-encrypted storage (Proton Drive) or on disk, embeddings live in your own Postgres, and the LLM can run entirely on your machine via Ollama.

It also answers a question generic RAG demos can't:

> *"How has our thinking on the payment service changed between last year's meetings and the ones from two weeks ago?"*

Time-aware retrieval is a first-class feature, not an afterthought.

## Architecture

```mermaid
flowchart TD
    U[You · chat UI] --> O[Master orchestrator<br/>routes via tool calling]
    O --> I[Ingestion agent<br/>sync · parse · chunk]
    O --> Q[Knowledge Q&A agent<br/>RAG over your notes]
    O --> C[Curator agent<br/>tags · links · summaries]
    PD[(Proton Drive<br/>CLI or sync folder)] --> I
    I --> VS[(Vector store<br/>pgvector + embeddings)]
    Q --> VS
    C --> VS
```

| Component | Responsibility |
|---|---|
| **Master orchestrator** | Single `ChatClient` whose registered `@Tool`s *are* the sub-agents. The LLM decides which specialist to invoke. Conversation memory via `MessageChatMemoryAdvisor`. |
| **Ingestion agent** | Watches the source folder, parses documents (Apache Tika), chunks, extracts real document dates, embeds, and upserts into pgvector with rich metadata. |
| **Knowledge Q&A agent** | RAG with metadata filtering — semantic search scoped by date ranges, doc types, and version status. Answers with citations to source files. |
| **Curator agent** | Async background worker: summaries, tags, cross-links between documents. Turns a pile of files into a knowledge graph over time. |
| **Storage backend** | Pluggable: local sync folder (default), Proton Drive CLI, or rclone. Proton is *a* backend, not a hard dependency. |

## Key features

- 🕐 **Time-aware retrieval** — every chunk carries `docDate` (extracted from content, not just file mtime). "Minutes from around this time last year" becomes a filtered vector search.
- 🔀 **Then-vs-now comparison** — a `compareOverTime(topic, periodA, periodB)` tool runs two filtered retrievals and synthesizes what changed.
- 📚 **Version history** — updated documents don't overwrite the past. Old chunks are marked `supersededAt`, so the system answers both "what's the current status?" and "what did this doc say in January?" (Bonus: Proton Drive itself keeps no version history — this store becomes it.)
- 🔒 **Private by default** — local LLM via Ollama, local embeddings, local vector store. Cloud models are an opt-in "smart mode."
- 🔌 **Pluggable storage** — `StorageBackend` interface with sync-folder, Proton CLI, and rclone implementations.

## Tech stack

- Java 21, Spring Boot 3.x, **Spring AI 1.x**
- Postgres + **pgvector** (vector store + metadata + version history)
- **Apache Tika** (PDF, docx, markdown, HTML parsing)
- **Ollama** for local chat + embedding models <!-- TODO: confirm model choice, e.g. qwen3 + nomic-embed-text -->
- Docker Compose for one-command infrastructure
- Build: <!-- TODO: Maven or Gradle -->

## Getting started

> ⚠️ Under construction — the goal is that a stranger can run this in under 10 minutes.

```bash
git clone <this repo>
docker compose up -d        # Postgres + pgvector, Ollama
# TODO: build & run instructions
```

No Proton account needed to try it: the repo ships with `sample-vault/` — fake meeting minutes and notes spanning 18 months — so the time-travel features are demoable out of the box.

**Never ingest real private data into a committed database or fixture.** See [Privacy notes](#privacy-notes).

## Roadmap

Built in phases; each phase is a working milestone.

- [ ] **Phase 0 — Foundations**: Spring Boot skeleton, docker-compose (pgvector + Ollama), first `ChatClient` call
- [ ] **Phase 1 — ETL pipeline**: folder watcher → Tika → chunking → embeddings → pgvector, with change detection via content hashes
- [ ] **Phase 2 — RAG Q&A**: `QuestionAnswerAdvisor` wired to the vector store, cited answers
- [ ] **Phase 3 — Agents**: search as `@Tool`s with date filters, `listRecentDocuments`, master orchestrator with memory
- [ ] **Phase 4 — Advanced**: versioned chunks, `compareOverTime`, curator agent, Proton Drive CLI backend
- [ ] **Stretch**: web UI, knowledge-graph visualization, scheduled digest emails

## Design decisions

Recorded in [`DECISIONS.md`](DECISIONS.md) — why sync-folder before CLI, why pgvector over a dedicated vector DB, why versioning over replace-on-update, and more.

## Privacy notes

- The `sample-vault/` is synthetic. Real vaults are git-ignored.
- Database dumps, embedding caches, and test fixtures must never contain personal content.
- Default configuration makes zero network calls to AI providers (Ollama only).

## License

MIT <!-- TODO: confirm -->
