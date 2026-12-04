package com.chat.server;

import com.chat.common.ChatPacket;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Multi-threaded TCP Chat Server listening on port 5000.
 * Manages connected clients, broadcasts group messages/user lists,
 * routes 1-to-1 private messages, and delegates AI queries to ChatAiAgent.
 */
public class ChatServer {

    private static final int PORT = 5000;

    // Reads the API key from the environment so it is never hardcoded in GitHub
    private static final String GEMINI_API_KEY = System.getenv("GEMINI_API_KEY");

    // Thread-safe map of active username -> ClientHandler
    private static final Map<String, ClientHandler> clients = new ConcurrentHashMap<>();

    // Thread-safe rolling list of the last 10 public group messages for AI context
    private static final List<String> recentGroupHistory = new CopyOnWriteArrayList<>();

    private static ChatAiAgent aiAgent;

    public static void main(String[] args) {
        if (GEMINI_API_KEY == null || GEMINI_API_KEY.isBlank()) {
            System.err.println("[WARNING] GEMINI_API_KEY environment variable is not set. #ai-agent will return a setup notice.");
        } else {
            aiAgent = new ChatAiAgent(GEMINI_API_KEY, clients.keySet(), recentGroupHistory);
        }

        System.out.println("ChatServer listening on TCP port " + PORT + "...");

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket clientSocket = serverSocket.accept();
                new Thread(new ClientHandler(clientSocket)).start();
            }
        } catch (IOException e) {
            System.err.println("Server error: " + e.getMessage());
        }
    }

    /**
     * Broadcasts a packet to all connected clients.
     */
    private static void broadcast(ChatPacket packet) {
        for (ClientHandler handler : clients.values()) {
            handler.send(packet);
        }
    }

    /**
     * Sends the updated list of online usernames to every connected client.
     */
    private static void broadcastUserList() {
        List<String> online = new ArrayList<>(clients.keySet());
        broadcast(ChatPacket.userList(online));
    }

    /**
     * Appends a group message to the rolling 10-message context window.
     */
    private static void recordGroupHistory(String entry) {
        recentGroupHistory.add(entry);
        while (recentGroupHistory.size() > 10) {
            recentGroupHistory.remove(0);
        }
    }

    /**
     * Dedicated worker runnable handling a single client's TCP socket stream.
     */
    private static class ClientHandler implements Runnable {
        private final Socket socket;
        private ObjectOutputStream out;
        private ObjectInputStream in;
        private String username;

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try {
                // Always construct and flush ObjectOutputStream before ObjectInputStream to prevent header deadlock
                out = new ObjectOutputStream(socket.getOutputStream());
                out.flush();
                in = new ObjectInputStream(socket.getInputStream());

                while (true) {
                    ChatPacket packet = (ChatPacket) in.readObject();

                    if (packet.type == ChatPacket.Type.LOGIN) {
                        this.username = packet.sender;
                        clients.put(username, this);
                        System.out.println("[JOIN] " + username + " connected.");
                        broadcastUserList();
                        broadcast(new ChatPacket(ChatPacket.Type.TEXT, "SYSTEM", "GROUP", username + " joined the chat.", null));
                    } else if ("GROUP".equals(packet.recipient)) {
                        if (packet.type == ChatPacket.Type.TEXT) {
                            recordGroupHistory(packet.sender + ": " + packet.content);
                        }
                        broadcast(packet);
                    } else if ("AI".equals(packet.recipient)) {
                        // Echo the user's message back to their AI tab immediately
                        send(packet);

                        // Process Gemini response asynchronously so socket reads are never blocked
                        String userPrompt = packet.content;
                        String senderName = packet.sender;
                        new Thread(() -> {
                            String reply;
                            if (aiAgent == null) {
                                reply = "AI Assistant is disabled: set the GEMINI_API_KEY environment variable on the server.";
                            } else {
                                reply = aiAgent.ask(senderName, userPrompt);
                            }
                            send(new ChatPacket(ChatPacket.Type.TEXT, "AI Agent", "AI", reply, null));
                        }).start();
                    } else {
                        // Private 1-to-1 Direct Message routing
                        ClientHandler target = clients.get(packet.recipient);
                        send(packet); // Echo to sender
                        if (target != null && target != this) {
                            target.send(packet);
                        }
                    }
                }
            } catch (Exception e) {
                System.out.println("[LEAVE] " + (username != null ? username : "Unknown client") + " disconnected.");
            } finally {
                if (username != null) {
                    clients.remove(username);
                    broadcastUserList();
                    broadcast(new ChatPacket(ChatPacket.Type.TEXT, "SYSTEM", "GROUP", username + " left the chat.", null));
                }
                try {
                    socket.close();
                } catch (IOException ignored) {
                }
            }
        }

        /**
         * Thread-safe packet write so concurrent threads never corrupt the serialization stream.
         */
        public synchronized void send(ChatPacket packet) {
            try {
                if (out != null) {
                    out.writeObject(packet);
                    out.flush();
                }
            } catch (IOException e) {
                System.err.println("Failed to send packet to " + username + ": " + e.getMessage());
            }
        }
    }
}