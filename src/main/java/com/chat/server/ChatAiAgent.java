package com.chat.server;

import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * AI Assistant wrapper powered by LangChain4j and Google Gemini.
 * Uses gemini-3.8-flash (verified compatible with your AQ. key) with fast-fail
 * timeout and clean error diagnostics.
 */
public class ChatAiAgent {

    /**
     * Declarative LangChain4j AI Service interface.
     * {{users}} and {{history}} placeholders are injected dynamically on every prompt.
     */
    interface Assistant {
        @SystemMessage("""
            You are a helpful, concise AI assistant inside a group chat app.
            Currently online users: {{users}}
            Last 10 group chat messages:
            {{history}}
            """)
        String chat(@UserMessage String userMessage, @V("users") String users, @V("history") String history);
    }

    private final Assistant assistant;
    private final Set<String> onlineUsers;      // Live reference to connected usernames from ChatServer
    private final List<String> recentHistory;   // Live reference to the last 10 group messages from ChatServer

    /**
     * Initializes the Gemini 3.8 Flash model and binds it to the Assistant interface.
     *
     * @param apiKey        Your Google Gemini API key (AQ.Ab8RN6...)
     * @param onlineUsers   Thread-safe set of currently connected usernames
     * @param recentHistory Thread-safe list of recent group chat messages
     */
    public ChatAiAgent(String apiKey, Set<String> onlineUsers, List<String> recentHistory) {
        this.onlineUsers = onlineUsers;
        this.recentHistory = recentHistory;

        var model = GoogleAiGeminiChatModel.builder()
                .apiKey(apiKey)
                .modelName("gemini-3.8-flash")
                .timeout(Duration.ofSeconds(15))
                .maxRetries(1)
                .build();

        this.assistant = AiServices.builder(Assistant.class)
                .chatModel(model)
                .build();
    }

    /**
     * Sends a user's prompt to Gemini along with online users and recent chat context.
     *
     * @param sender The username of the person messaging the AI
     * @param prompt The message text sent to #ai-agent
     * @return The AI's text response or a clear error message
     */
    public String ask(String sender, String prompt) {
        String users = String.join(", ", onlineUsers);
        String history = recentHistory.isEmpty() ? "(none yet)" : String.join("\n", recentHistory);
        String formattedMessage = sender + " says: " + prompt;

        try {
            return assistant.chat(formattedMessage, users, history);
        } catch (Exception e) {
            String msg = (e.getMessage() != null) ? e.getMessage() : "Unknown error";
            System.err.println("[ChatAiAgent] API Error: " + msg);

            if (msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED")) {
                return "Rate limit reached (Free Tier allows 5 requests/min). Please wait ~20 seconds and try again!";
            }
            if (msg.contains("503") || msg.contains("UNAVAILABLE") || msg.contains("timeout")) {
                return "Gemini servers are temporarily busy. Please try again in a few seconds!";
            }
            return "AI Error: " + msg;
        }
    }
}