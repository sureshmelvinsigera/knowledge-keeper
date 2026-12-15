package academy.javapro.knowledgekeeper.curator;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

@Repository
public class CuratedDocumentRepository {

    public record CuratedDocument(String path, String summary, List<String> tags,
                                  List<String> related, OffsetDateTime curatedAt) {}

    private final JdbcClient jdbc;

    public CuratedDocumentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void upsert(String path, String contentHash, String summary, List<String> tags, List<String> related) {
        jdbc.sql("""
                INSERT INTO curated_documents (path, content_hash, summary, tags, related, curated_at)
                VALUES (:path, :hash, :summary, :tags, :related, now())
                ON CONFLICT (path) DO UPDATE
                    SET content_hash = :hash, summary = :summary, tags = :tags,
                        related = :related, curated_at = now()
                """)
                .param("path", path)
                .param("hash", contentHash)
                .param("summary", summary)
                .param("tags", String.join(",", tags))
                .param("related", String.join(",", related))
                .update();
    }

    public List<CuratedDocument> findAll() {
        return jdbc.sql("SELECT path, summary, tags, related, curated_at FROM curated_documents ORDER BY path")
                .query((rs, i) -> new CuratedDocument(
                        rs.getString("path"),
                        rs.getString("summary"),
                        split(rs.getString("tags")),
                        split(rs.getString("related")),
                        rs.getObject("curated_at", OffsetDateTime.class)))
                .list();
    }

    private static List<String> split(String csv) {
        return csv == null || csv.isBlank() ? List.of() : Arrays.asList(csv.split(","));
    }
}
