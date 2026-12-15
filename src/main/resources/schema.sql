-- Bookkeeping: which files have we ingested, and what did they contain?
-- The content_hash is how we skip unchanged files on every scan.
CREATE TABLE IF NOT EXISTS ingested_files (
    path         TEXT PRIMARY KEY,           -- relative to the vault root
    content_hash TEXT NOT NULL,              -- SHA-256 of file bytes
    chunk_count  INT  NOT NULL,
    ingested_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Phase 4: current version number of each file (1 = first ingest).
ALTER TABLE ingested_files ADD COLUMN IF NOT EXISTS version INT NOT NULL DEFAULT 1;

-- Phase 4: curator output (summary, tags, related documents) per file.
CREATE TABLE IF NOT EXISTS curated_documents (
    path         TEXT PRIMARY KEY,
    content_hash TEXT NOT NULL,              -- which version of the file this describes
    summary      TEXT NOT NULL,
    tags         TEXT NOT NULL DEFAULT '',   -- comma-separated
    related      TEXT NOT NULL DEFAULT '',   -- comma-separated vault paths
    curated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
