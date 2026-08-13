package academy.javapro.knowledgekeeper.chat.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 0: prove the app can talk to a local LLM, end to end, offline.
 *
 * In later phases this controller barely changes — what grows is what we
 * attach to the ChatClient (tools, RAG advisors, memory). That's the core
 * Spring AI idea: the ChatClient is the fixed seam; capability is added
 * around it, not into it.
 */
@RestController
@RequestMapping("/api/v1/chat")
class ChatController {

    private final ChatClient chatClient;

    /**
     * Spring AI's Ollama starter auto-configures a ChatClient.Builder
     * pointed at spring.ai.ollama.* — we never construct a model by hand.
     * Swapping Ollama for a cloud provider later = dependency + yml change;
     * this class would not change at all.
     */
    ChatController(ChatClient.Builder builder) {
        this.chatClient = builder
                .defaultSystem("""
                        You are Knowledge Keeper, a private assistant that will soon \
                        answer questions about the user's own documents. For now, you \
                        answer general questions, concisely.""")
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