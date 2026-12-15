package academy.javapro.knowledgekeeper.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.ApplicationEventPublisher;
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
import java.util.stream.Collectors;

/**
 * file -> text -> chunks -> metadata -> embeddings -> pgvector.
 *
 * Phase 4: re-ingesting a changed file no longer deletes the old chunks.
 * New chunks are stored as version N+1 (status=current) and the previous
 * version's chunks are marked superseded — history is kept, not overwritten.
 */
@Service
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    /** yyyy-MM-dd anywhere in the filename, e.g. 2026-03-14-architecture-review.md */
    private static final Pattern FILENAME_DATE = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})");

    private static final int CURATOR_TEXT_LIMIT = 6000;

    private final VectorStore vectorStore;
    private final IngestedFileRepository repository;
    private final ChunkVersionRepository chunkVersions;
    private final ApplicationEventPublisher events;

    /** 800 tokens ≈ half a page: big enough to carry context, small enough to stay on-topic. */
    private final TokenTextSplitter splitter = TokenTextSplitter.builder()
            .withChunkSize(800)
            .build();

    public IngestionService(VectorStore vectorStore,
                            IngestedFileRepository repository,
                            ChunkVersionRepository chunkVersions,
                            ApplicationEventPublisher events) {
        this.vectorStore = vectorStore;
        this.repository = repository;
        this.chunkVersions = chunkVersions;
        this.events = events;
    }

    public void ingest(Path file, String relativePath, String contentHash) {
        // 1. Parse
        List<Document> parsed = new TikaDocumentReader(new FileSystemResource(file)).read();

        // 2. Chunk
        List<Document> chunks = splitter.apply(parsed);

        // 3. Version + tag
        int version = repository.findVersion(relativePath).map(v -> v + 1).orElse(1);
        Map<String, Object> metadata = Map.of(
                "source", relativePath,
                "doc_date", extractDocDate(file).toString(),
                "doc_type", docType(relativePath),
                "content_hash", contentHash,
                "version", version,
                "status", "current"
        );
        chunks.forEach(chunk -> chunk.getMetadata().putAll(metadata));

        // 4. Store the new version FIRST, then retire the old one. If embedding fails
        //    midway, the previous version is still current and the next scan retries.
        vectorStore.add(chunks);
        int superseded = chunkVersions.supersedeOlderThan(relativePath, version);

        // 5. Bookkeep
        repository.upsert(relativePath, contentHash, chunks.size(), version);
        log.info("Ingested {} v{} -> {} chunks, {} older chunks superseded (doc_date={})",
                relativePath, version, chunks.size(), superseded, metadata.get("doc_date"));

        // 6. Hand off to the curator (async, never blocks or fails ingestion)
        String text = parsed.stream().map(Document::getText).collect(Collectors.joining("\n"));
        if (text.length() > CURATOR_TEXT_LIMIT) {
            text = text.substring(0, CURATOR_TEXT_LIMIT);
        }
        events.publishEvent(new DocumentIngestedEvent(relativePath, contentHash, text));
    }

    /**
     * Filename first (2026-03-14-notes.md), file mtime as fallback.
     * LLM extraction from content remains a planned upgrade.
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

    /** Cheap heuristic: top-level folder is the type (meetings/, designs/, ...). */
    private String docType(String relativePath) {
        int slash = relativePath.indexOf('/');
        return slash > 0 ? relativePath.substring(0, slash) : "note";
    }
}
