-- Bookkeeping: which files have we ingested, and what did they contain?
-- The content_hash is how we skip unchanged files on every scan.
CREATE TABLE IF NOT EXISTS ingested_files (
                                              path         TEXT PRIMARY KEY,           -- relative to the vault root
                                              content_hash TEXT NOT NULL,              -- SHA-256 of file bytes
                                              chunk_count  INT  NOT NULL,
                                              ingested_at  TIMESTAMPTZ NOT NULL DEFAULT now()
    );