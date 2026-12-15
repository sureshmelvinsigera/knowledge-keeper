package academy.javapro.knowledgekeeper.curator;

import academy.javapro.knowledgekeeper.ingestion.DocumentIngestedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * Phase 4 curator: turns a pile of files into a navigable knowledge base.
 * Runs asynchronously after each ingest — summary + tags from the local LLM,
 * related documents from vector similarity over the summary. A curator failure
 * is logged and dropped; it must never affect ingestion or chat.
 */
@Service
public class CuratorService {

    private static final Logger log = LoggerFactory.getLogger(CuratorService.class);

    /** What we ask the model to produce. */
    public record CurationResult(String summary, List<String> tags) {}

    private final ChatClient chatClient;
    private final VectorStore vectorStore;
    private final CuratedDocumentRepository repository;

    public CuratorService(ChatClient.Builder builder, VectorStore vectorStore, CuratedDocumentRepository repository) {
        this.chatClient = builder
                .defaultSystem("""
                        You are a librarian for a private knowledge base. Given one document, \
                        return JSON only, with exactly these fields: \
                        "summary" (2-3 plain sentences, state decisions and dates if present) and \
                        "tags" (3-6 short lowercase topic tags). No prose outside the JSON.""")
                .build();
        this.vectorStore = vectorStore;
        this.repository = repository;
    }

    @Async
    @EventListener
    public void onDocumentIngested(DocumentIngestedEvent event) {
        try {
            CurationResult result = chatClient.prompt()
                    .user("Document: " + event.path() + "\n\n" + event.text())
                    .call()
                    .entity(CurationResult.class);
            if (result == null || result.summary() == null || result.summary().isBlank()) {
                log.warn("Curator returned nothing usable for {}", event.path());
                return;
            }
            List<String> tags = result.tags() == null ? List.of() : result.tags().stream()
                    .filter(Objects::nonNull)
                    .map(t -> t.trim().toLowerCase().replace(",", " "))
                    .filter(t -> !t.isBlank())
                    .distinct()
                    .toList();
            repository.upsert(event.path(), event.contentHash(), result.summary().trim(), tags,
                    findRelated(event.path(), result.summary()));
            log.info("Curated {} ({} tags)", event.path(), tags.size());
        } catch (Exception e) {
            log.warn("Curation failed for {}: {}", event.path(), e.getMessage());
        }
    }

    /** Other documents whose current chunks are closest to this document's summary. */
    private List<String> findRelated(String path, String summary) {
        var b = new FilterExpressionBuilder();
        List<Document> hits = vectorStore.similaritySearch(SearchRequest.builder()
                .query(summary)
                .topK(10)
                .similarityThreshold(0.5)
                .filterExpression(b.and(b.eq("status", "current"), b.ne("source", path)).build())
                .build());
        return hits.stream()
                .map(d -> String.valueOf(d.getMetadata().get("source")))
                .distinct()
                .limit(5)
                .toList();
    }
}
