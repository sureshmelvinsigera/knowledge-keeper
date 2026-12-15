# Design Decisions

Recorded as they're made. Each entry: the decision, the alternatives considered, and why this one won.

---

## Modular monolith over microservices

**Decision:** Single Spring Boot application. Agents (ingestion, Q&A, curator) are modules — packages with a clear boundary — not separate deployable services.

**Why:** The problem doesn't need independent scaling, independent deploys, or polyglot runtimes yet. Microservices buy operational complexity (service discovery, network calls between agents, distributed tracing) that this project would pay for immediately and benefit from never. A single Spring Boot app is right-sized for a first deployment and honest about it — the roadmap can split things out later if a real scaling need shows up, not before.

---

## Boot 4.1 + Spring AI 2.0 for a greenfield start

**Decision:** Build on the latest major versions rather than the safer, more battle-tested previous line.

**Why:** Greenfield project, no legacy constraint pulling it backward, and Spring AI's API surface (ChatClient, advisors, VectorStore abstraction) is exactly the part that benefits most from the newest iteration. The risk of starting on a soon-to-be-superseded API outweighs the risk of a few rough edges in a newer release.

---

## Local models are the default; cloud is opt-in

**Decision:** Ollama (qwen3 for chat, nomic-embed-text for embeddings) is the default configuration. A cloud "smart mode" profile exists but is off unless explicitly enabled.

**Why:** This is the whole premise of the project. The target user (hospitals, banks, law firms, government — and the actual "customer," a confidentiality-constrained Proton Drive user) cannot ship private documents to a third-party API by default. Zero-egress has to be the default behavior, not a configuration option someone has to remember to set — the same reason a CISO would insist on it in a real engagement.

---

## Models run native in dev, containerized on GPU servers

**Decision:** `docker-compose.yaml` runs Ollama in a container only under the `bundled` profile. Day-to-day dev runs Ollama natively on the host.

**Why:** GPU passthrough into Docker is unreliable cross-platform (notably absent on macOS), so native Ollama gets hardware acceleration a containerized instance wouldn't get in dev. On a real GPU server the tradeoff flips — containerizing Ollama there is the standard, reproducible way to run it, and passthrough works properly on Linux hosts.

---

## Document dates come from content, not mtime

**Decision:** `doc_date` is extracted from the document — currently a `yyyy-MM-dd` pattern in the filename, with file mtime as a fallback. LLM extraction directly from document content is a planned upgrade.

**Why:** File modified-time lies constantly — copy a file, sync it through a cloud client, restore it from backup, and mtime reflects that operation, not when the content was actually written or decided. Time-aware retrieval (the project's core differentiator over vanilla RAG) is worthless if the timestamps it filters on are wrong. The filename pattern is an honest interim signal; mtime is a last resort, not a source of truth.

---

## Recency queries bypass vector search

**Decision:** Features like "what changed recently" or "list recent documents" are implemented as filtered SQL queries against metadata, not as similarity search.

**Why:** Recency is a SQL problem, not a similarity problem. Asking a vector store "what's semantically similar to *recent*" is a category error — there's no embedding that means "new." Sorting by `doc_date` in Postgres is exact, cheap, and correct; using vector similarity to approximate it would be slower and less accurate for a case SQL already solves perfectly.

---

## Evals live in Python, not Java

**Decision:** The evaluation harness (`evals/`) is Python, separate from the Java application.

**Why:** Evaluation is a data-analysis problem — scoring precision/recall, comparing golden answers, producing reports — and Python's ecosystem for that (pandas, plotting, quick scripting) is a better fit than reimplementing it in Java for consistency's sake. The harness talks to the running system over HTTP, so the language boundary doesn't cost anything architecturally; it only has to speak the same API the app already exposes.

---

## Change detection via content hashing, not filesystem events

**Decision:** `VaultScanner` polls the vault on a schedule (default 30s) and compares SHA-256 hashes, rather than subscribing to filesystem change events (`WatchService`).

**Why:** Cloud-sync clients — Proton Drive included — write temp files, rename, and touch files in bursts as part of normal sync behavior. Event-based watching turns that into noise and inconsistent behavior across platforms. A periodic scan with content hashing is boring but self-healing: a missed scan just gets caught by the next one, and a hash comparison means unchanged files never get needlessly re-embedded regardless of how many times the filesystem touched them.

---

## Replace-on-update ingestion (for now)

**Decision:** Re-ingesting a changed file deletes its old chunks and inserts new ones. No version history is kept yet.

**Why:** Version history (keeping superseded chunks so "what did this say in January?" is answerable) is real complexity — schema changes, retrieval logic that needs to distinguish current from superseded, UI implications. Phase 1's job was proving the ETL pipeline end-to-end; bolting on versioning before that pipeline was solid would have meant debugging two hard things at once. Versioning is deliberately deferred to Phase 4, once ingestion itself is trusted.

---

## Keep superseded chunks instead of overwriting (Phase 4)

**Decision:** Every chunk has `version` and `status` (`current` | `superseded`). Re-ingesting a changed file writes the new version first, then marks older chunks superseded. Retrieval filters on `status = current` unless `includeHistory` is set.

**Why:** "What's current?" and "what did this say in January?" are both real questions, and overwriting makes the second unanswerable. Writing the new version before retiring the old one means a failed embedding run never leaves a file with no live chunks. Chunks ingested before Phase 4 are backfilled as version 1 / current at startup.

---

## Retrieval in the controller, not in an advisor

**Decision:** `ChatController` runs the vector search itself and returns the retrieved chunks as structured `sources`, instead of delegating to `QuestionAnswerAdvisor`.

**Why:** Citations should be an API contract, not something the model is asked to format. Returning the exact chunks handed to the model lets the UI render clickable citations and lets the eval harness score retrieval without parsing prose. It also lets the endpoint answer "not in your documents" deterministically (no hits → no model call).

---

## Curator is async and best-effort

**Decision:** Summaries, tags and related-document links are produced by an `@Async` event listener after ingestion, and failures are logged and dropped.

**Why:** Curation is an enhancement to navigation, not part of correctness. A slow or malformed model response must never block ingestion or break chat.

