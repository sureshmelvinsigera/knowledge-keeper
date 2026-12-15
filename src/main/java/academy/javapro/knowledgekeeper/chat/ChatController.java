package academy.javapro.knowledgekeeper.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG chat with structured citations.
 *
 * Retrieval is done explicitly here (rather than inside an advisor) so the
 * same chunks that were handed to the model can be returned to the caller as
 * {@code sources} — the UI renders them, and the eval harness scores them.
 *
 * Filters (all optional): doc_date range via {@code from}/{@code to}
 * (yyyy-MM-dd), and {@code includeHistory} to also search superseded versions.
 * By default only status=current chunks are searched.
 */
@RestController
@RequestMapping("/api/v1/chat")
class ChatController {

    static final String NOT_FOUND_REPLY =
            "I couldn't find anything about that in your documents.";

    private static final String SYSTEM = """
            You are Knowledge Keeper, a private assistant that answers questions \
            about the user's own documents. Answer ONLY from the provided context. \
            Always name the source file(s) you used. Each context block is labelled \
            with its source, date and version; when documents disagree or one amends \
            another, say which came later. If the context does not contain the answer, \
            say so plainly — never invent decisions, dates, or facts.""";

    private final ChatClient chatClient;
    private final VectorStore vectorStore;

    ChatController(ChatClient.Builder builder, VectorStore vectorStore) {
        this.chatClient = builder.defaultSystem(SYSTEM).build();
        this.vectorStore = vectorStore;
    }

    record ChatRequest(String message, String from, String to, Boolean includeHistory) {}

    record Source(String path, String docDate, int version, String status, String snippet) {}

    record ChatResponse(String reply, List<Source> sources) {}

    @PostMapping
    ChatResponse chat(@RequestBody ChatRequest request) {
        if (request == null || request.message() == null || request.message().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message is required");
        }

        List<Document> hits = vectorStore.similaritySearch(buildSearch(request));
        if (hits.isEmpty()) {
            return new ChatResponse(NOT_FOUND_REPLY, List.of());
        }

        String context = buildContext(hits);
        String reply = chatClient.prompt()
                .user("Context:\n" + context + "\n\nQuestion: " + request.message())
                .call()
                .content();
        return new ChatResponse(reply, toSources(hits));
    }

    private SearchRequest buildSearch(ChatRequest request) {
        var b = new FilterExpressionBuilder();
        FilterExpressionBuilder.Op filter = null;
        if (!Boolean.TRUE.equals(request.includeHistory())) {
            filter = b.eq("status", "current");
        }
        if (notBlank(request.from())) {
            filter = and(b, filter, b.gte("doc_date", parseDate(request.from(), "from")));
        }
        if (notBlank(request.to())) {
            filter = and(b, filter, b.lte("doc_date", parseDate(request.to(), "to")));
        }

        SearchRequest.Builder search = SearchRequest.builder()
                .query(request.message())
                .topK(4)
                .similarityThreshold(0.5);
        if (filter != null) {
            search.filterExpression(filter.build());
        }
        return search.build();
    }

    private static FilterExpressionBuilder.Op and(FilterExpressionBuilder b,
                                                  FilterExpressionBuilder.Op left,
                                                  FilterExpressionBuilder.Op right) {
        return left == null ? right : b.and(left, right);
    }

    private static String parseDate(String value, String field) {
        try {
            return LocalDate.parse(value.trim()).toString();
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be yyyy-MM-dd");
        }
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String buildContext(List<Document> hits) {
        StringBuilder sb = new StringBuilder();
        for (Document d : hits) {
            Map<String, Object> m = d.getMetadata();
            sb.append("[source: ").append(m.get("source"))
                    .append(" | date: ").append(m.get("doc_date"))
                    .append(" | version: ").append(m.get("version"))
                    .append(" | status: ").append(m.get("status"))
                    .append("]\n").append(d.getText()).append("\n\n");
        }
        return sb.toString();
    }

    /** One entry per (source, version), in retrieval order. */
    private static List<Source> toSources(List<Document> hits) {
        Map<String, Source> unique = new LinkedHashMap<>();
        for (Document d : hits) {
            Map<String, Object> m = d.getMetadata();
            String path = String.valueOf(m.get("source"));
            int version = m.get("version") instanceof Number n ? n.intValue() : 1;
            unique.putIfAbsent(path + "#" + version, new Source(
                    path,
                    String.valueOf(m.get("doc_date")),
                    version,
                    String.valueOf(m.getOrDefault("status", "current")),
                    snippet(d.getText())));
        }
        return List.copyOf(unique.values());
    }

    private static String snippet(String text) {
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() > 220 ? flat.substring(0, 220) + "…" : flat;
    }
}
