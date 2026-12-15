package academy.javapro.knowledgekeeper.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Phase 4: the superseded-chunk model.
 *
 * Updated documents do not overwrite the past. Every chunk carries
 * metadata {version, status}. When a file changes, its new chunks are
 * stored as status=current and the older chunks are flipped to
 * status=superseded — they stay in the store, so "what did this say in
 * January?" is still answerable, while normal retrieval filters on
 * status == 'current'.
 *
 * Spring AI's pgvector table stores metadata as a json column, so the
 * updates here go through jsonb casts.
 */
@Repository
public class ChunkVersionRepository {

    private static final Logger log = LoggerFactory.getLogger(ChunkVersionRepository.class);

    private final JdbcClient jdbc;

    public ChunkVersionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Mark every chunk of {@code source} older than {@code currentVersion} as superseded. */
    public int supersedeOlderThan(String source, int currentVersion) {
        return jdbc.sql("""
                UPDATE vector_store
                   SET metadata = (metadata::jsonb || jsonb_build_object(
                           'status', 'superseded',
                           'superseded_at', now()::text))::json
                 WHERE metadata::jsonb ->> 'source' = :source
                   AND COALESCE((metadata::jsonb ->> 'version')::int, 0) < :version
                   AND COALESCE(metadata::jsonb ->> 'status', 'current') <> 'superseded'
                """)
                .param("source", source)
                .param("version", currentVersion)
                .update();
    }

    /**
     * Chunks ingested before Phase 4 have no status/version. Treat them as
     * version 1, current, so the status filter in retrieval doesn't hide them.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void backfillLegacyChunks() {
        try {
            int n = jdbc.sql("""
                    UPDATE vector_store
                       SET metadata = (metadata::jsonb || '{"status":"current","version":1}'::jsonb)::json
                     WHERE metadata::jsonb ->> 'status' IS NULL
                    """).update();
            if (n > 0) {
                log.info("Backfilled version/status on {} legacy chunks", n);
            }
        } catch (Exception e) {
            log.warn("Legacy chunk backfill skipped: {}", e.getMessage());
        }
    }
}
