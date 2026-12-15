package academy.javapro.knowledgekeeper.ingestion;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Plain SQL via JdbcClient — no JPA. For a small bookkeeping table,
 * an ORM would be ceremony; seeing the SQL is clearer.
 */
@Repository
public class IngestedFileRepository {

    public record IngestedFile(String path, String contentHash, int chunkCount, int version,
                               OffsetDateTime ingestedAt) {}

    private final JdbcClient jdbc;

    public IngestedFileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The hash we stored last time we saw this file — empty if never seen. */
    public Optional<String> findHash(String path) {
        return jdbc.sql("SELECT content_hash FROM ingested_files WHERE path = :path")
                .param("path", path)
                .query(String.class)
                .optional();
    }

    /** Current version number of this file — empty if never ingested. */
    public Optional<Integer> findVersion(String path) {
        return jdbc.sql("SELECT version FROM ingested_files WHERE path = :path")
                .param("path", path)
                .query(Integer.class)
                .optional();
    }

    /** Insert or update in one statement — Postgres upsert. */
    public void upsert(String path, String contentHash, int chunkCount, int version) {
        jdbc.sql("""
                INSERT INTO ingested_files (path, content_hash, chunk_count, version, ingested_at)
                VALUES (:path, :hash, :chunks, :version, now())
                ON CONFLICT (path) DO UPDATE
                    SET content_hash = :hash, chunk_count = :chunks, version = :version, ingested_at = now()
                """)
                .param("path", path)
                .param("hash", contentHash)
                .param("chunks", chunkCount)
                .param("version", version)
                .update();
    }

    public List<IngestedFile> findAll() {
        return jdbc.sql("SELECT path, content_hash, chunk_count, version, ingested_at FROM ingested_files ORDER BY path")
                .query((rs, i) -> new IngestedFile(
                        rs.getString("path"),
                        rs.getString("content_hash"),
                        rs.getInt("chunk_count"),
                        rs.getInt("version"),
                        rs.getObject("ingested_at", OffsetDateTime.class)))
                .list();
    }
}
