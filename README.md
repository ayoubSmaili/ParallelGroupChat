# Parallel Group Chat

A multi-threaded client–server desktop messaging application built in **Java 21** using raw **TCP Sockets**, **JavaFX 21** (FXML + CSS), and **LangChain4j** with **Google Gemini**.

## Features
- **Public Group Chat (`#group-chat`)**: Real-time multi-client messaging with live online user tracking.
- **1-to-1 Direct Messages**: Private conversations with unread message badges and conversation filters.
- **Context-Aware AI Assistant (`#ai-agent`)**: Powered by LangChain4j and Google Gemini (`gemini-3.8-flash`), aware of currently online users and the last 10 group messages.
- **Multimedia Sharing**:
  - Inline image previews with a full-screen lightbox viewer and "Save Image" option.
  - Document transfers with file size display and native "Save As..." downloads.
  - 16 kHz mono WAV voice message recording and playback.
- **Desktop Emoji Bar**: Always-visible horizontal emoji strip with Most-Recently-Used (MRU) ordering.

## Project Structure
```text
src/main/
├── java/com/chat/
│   ├── common/
│   │   └── ChatPacket.java       # Serializable TCP protocol DTO
│   ├── server/
│   │   ├── ChatServer.java       # Multi-threaded TCP server (port 5000)
│   │   └── ChatAiAgent.java      # LangChain4j + Gemini integration
│   └── client/
│       ├── ChatClientApp.java    # JavaFX entry point
│       └── ChatController.java   # UI controller & client socket listener
└── resources/com/chat/client/
    ├── chat_view.fxml            # JavaFX Scene Builder layout
    └── style.css                 # Application stylesheet
Prerequisites
Java 21 (JDK 21)

Maven 3.8+

Google Gemini API Key

How to Run
1. Set Your Gemini API Key
Set the GEMINI_API_KEY environment variable in your terminal (or in IntelliJ Run Configurations) before starting the server:

Windows (PowerShell):

PowerShell
$env:GEMINI_API_KEY="your_api_key_here"
Linux / macOS:

Bash
export GEMINI_API_KEY="your_api_key_here"

2. Start the TCP Server
Bash
mvn compile exec:java -Dexec.mainClass="com.chat.server.ChatServer"

3. Launch One or More JavaFX Clients
Open a new terminal window for each client you want to run:

Bash
mvn javafx:run