package academy.javapro.knowledgekeeper.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 2: the RAG wire.
 *
 * The request/response contract is unchanged. What changed is the advisor
 * chain on the ChatClient: before each call, QuestionAnswerAdvisor embeds
 * the question (same nomic model as ingestion), retrieves the nearest
 * chunks from pgvector, and injects them into the prompt as context.
 * The model answers from YOUR documents — Retrieval-Augmented Generation.
 */
@RestController
@RequestMapping("/api/v1/chat")
class ChatController {

    private final ChatClient chatClient;

    ChatController(ChatClient.Builder builder, VectorStore vectorStore) {
        this.chatClient = builder
                .defaultSystem("""
                        You are Knowledge Keeper, a private assistant that answers questions \
                        about the user's own documents. Answer ONLY from the provided context. \
                        Always name the source file(s) you used (the 'source' metadata of the \
                        context). If the context does not contain the answer, say so plainly — \
                        never invent decisions, dates, or facts.""")
                .defaultAdvisors(
                        QuestionAnswerAdvisor.builder(vectorStore)
                                .searchRequest(SearchRequest.builder()
                                        .topK(4)                  // hand the model the 4 best chunks
                                        .similarityThreshold(0.5) // drop weak matches entirely
                                        .build())
                                .build(),
                        new SimpleLoggerAdvisor())   // DEBUG-logs the augmented prompt: see the machinery
                .build();
    }

    record ChatRequest(String message) {}

    record ChatResponse(String reply) {}

    @PostMapping
    ChatResponse chat(@RequestBody ChatRequest request) {
        String reply = chatClient.prompt()
                .user(request.message())
                .call()
                .content();
        return new ChatResponse(reply);
    }
}