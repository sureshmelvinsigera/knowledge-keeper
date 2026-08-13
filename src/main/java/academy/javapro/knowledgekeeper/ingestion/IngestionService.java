package academy.javapro.knowledgekeeper.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The heart of Phase 1: file -> text -> chunks -> metadata -> embeddings -> pgvector.
 *
 * Re-ingesting a changed file is replace-on-update for now: delete the old
 * chunks for that source, insert the new ones. Version history (keeping
 * superseded chunks) is Phase 4 — one thing at a time.
 */
@Service
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    /** yyyy-MM-dd anywhere in the filename, e.g. 2026-03-14-architecture-review.md */
    private static final Pattern FILENAME_DATE = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})");

    private final VectorStore vectorStore;
    private final IngestedFileRepository repository;

    /**
     * Spring AI 2.0: constructors are deprecated, the builder is the API.
     * We set chunkSize explicitly rather than inheriting the default —
     * chunk size is a retrieval-quality decision, and decisions get written down.
     * (800 tokens ≈ half a page: big enough to carry context, small enough
     * that a match means the chunk is actually about the query.)
     */
    private final TokenTextSplitter splitter = TokenTextSplitter.builder()
            .withChunkSize(800)
            .build();

    public IngestionService(VectorStore vectorStore, IngestedFileRepository repository) {
        this.vectorStore = vectorStore;
        this.repository = repository;
    }

    /**
     * @param file         absolute path to the file on disk
     * @param relativePath path relative to the vault root — our stable ID ("source")
     * @param contentHash  SHA-256 of the file, computed by the scanner
     */
    public void ingest(Path file, String relativePath, String contentHash) {
        // 1. Parse: Tika turns whatever format this is into plain text Documents
        List<Document> parsed = new TikaDocumentReader(new FileSystemResource(file)).read();

        // 2. Chunk: split into passages sized for retrieval (default ~800 tokens).
        //    Too big -> vague matches; too small -> answers lose surrounding context.
        List<Document> chunks = splitter.apply(parsed);

        // 3. Tag: metadata is what makes chunks *findable by filter* later —
        //    doc_date powers all the time-aware features of Phases 3 and 4.
        Map<String, Object> metadata = Map.of(
                "source", relativePath,
                "doc_date", extractDocDate(file).toString(),
                "doc_type", docType(relativePath),
                "content_hash", contentHash
        );
        chunks.forEach(chunk -> chunk.getMetadata().putAll(metadata));

        // 4. Replace: remove any previous chunks of this file, then embed + store.
        //    vectorStore.add() calls the embedding model under the hood — this is
        //    the only step that talks to Ollama, and it happens locally.
        var filter = new FilterExpressionBuilder();
        vectorStore.delete(filter.eq("source", relativePath).build());
        vectorStore.add(chunks);

        // 5. Bookkeep: remember the hash so the next scan skips this version.
        repository.upsert(relativePath, contentHash, chunks.size());
        log.info("Ingested {} -> {} chunks (doc_date={})", relativePath, chunks.size(), metadata.get("doc_date"));
    }

    /**
     * Where does a document's date come from? Filename first (2026-03-14-notes.md),
     * file modified-time as fallback. LLM extraction from *content* — the honest
     * source — is a planned upgrade this phase; mtime lies whenever files are copied.
     */
    private LocalDate extractDocDate(Path file) {
        Matcher m = FILENAME_DATE.matcher(file.getFileName().toString());
        if (m.find()) {
            return LocalDate.parse(m.group(1));
        }
        try {
            return LocalDate.ofInstant(Files.getLastModifiedTime(file).toInstant(), ZoneId.systemDefault());
        } catch (IOException e) {
            return LocalDate.now();
        }
    }

    /** Cheap heuristic for now: top-level folder is the type (meetings/, designs/, ...). */
    private String docType(String relativePath) {
        int slash = relativePath.indexOf('/');
        return slash > 0 ? relativePath.substring(0, slash) : "note";
    }
}