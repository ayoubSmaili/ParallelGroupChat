package com.chat.client;

import com.chat.common.ChatPacket;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import javax.sound.sampled.*;
import java.io.*;
import java.net.Socket;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Controller for the Sage-Green & White Desktop Split-Screen Chat Interface.
 * Features:
 *  - "LATEST MESSAGES" shows ONLY users you have actually messaged or received private messages from
 *  - Top avatar strip shows all currently online users (clicking an avatar starts a private chat)
 *  - Responsive WhatsApp-style image lightbox that adapts to any windowed or maximized size
 *  - Accurate voice message duration (m:ss) separate from send clock time
 */
public class ChatController {

    // --- FXML INJECTED UI ELEMENTS ---
    @FXML private BorderPane rootPane;            // Root container
    @FXML private HBox onlineAvatarsRow;          // Top-left horizontal strip of online user avatars
    @FXML private Label onlineCountLabel;         // Badge showing total online users count
    @FXML private VBox channelsBox;               // Holds pinned Group Chat and AI Assistant cards
    @FXML private VBox dmButtonsBox;              // Holds ONLY private 1-to-1 conversations you've interacted with
    @FXML private ToggleButton filterAllBtn;      // Filter pill: All DMs
    @FXML private ToggleButton filterPrivateBtn;  // Filter pill: Private DMs
    @FXML private ToggleButton filterUnreadBtn;   // Filter pill: Unread DMs only
    @FXML private StackPane headerAvatarContainer;// Avatar shown in the right chat header
    @FXML private Label headerLabel;              // Active chat title in the right header
    @FXML private Label headerStatusLabel;        // Active chat subtitle ("Online", "Typing...", etc.)
    @FXML private ScrollPane chatScroll;          // Sage-green scrollable message container
    @FXML private ScrollPane emojiScrollPane;     // Horizontal scroll container for floating desktop emoji strip
    @FXML private HBox emojiStripRow;             // Single-row HBox holding colored emoji buttons
    @FXML private TextField messageInput;         // Rounded pill text input
    @FXML private Button audioBtn;                // Toggles microphone voice recording

    // --- SESSION & NETWORK STATE ---
    private Stage primaryStage;
    private ObjectOutputStream out;
    private String username;
    private String currentChannel = "GROUP";

    // --- PER-CONVERSATION STATE MAPS ---
    private final Map<String, VBox> channelLogs = new HashMap<>();
    private final Map<String, HBox> conversationCards = new HashMap<>();
    private final Map<String, Label> previewLabels = new HashMap<>();
    private final Map<String, Label> timeLabels = new HashMap<>();
    private final Map<String, Label> badgeLabels = new HashMap<>();
    private final Map<String, Integer> unreadCounts = new HashMap<>();
    private final List<String> currentOnlineUsers = new ArrayList<>();

    // --- EMOJI LIST (Ordered so recently used emojis move to index 0) ---
    private final List<String> emojiList = new ArrayList<>(List.of(
            "😀","😃","😄","😁","😆","😅","🤣","😂","🙂","🙃","😉","😊","😇","🥰","😍","🤩",
            "😘","😗","😚","😙","🥲","😋","😛","😜","🤪","😝","🤑","🤗","🤭","🤫","🤔","🤐",
            "🤨","😐","😑","😶","😏","😒","🙄","😬","🤥","😌","😔","😪","🤤","😴","😷","🤒",
            "🤕","🤢","🤮","🤧","🥵","🥶","🥴","😵","🤯","🤠","🥳","🥸","😎","🤓","🧐","😕",
            "😟","🙁","😮","😯","😲","😳","🥺","😦","😧","😨","😰","😥","😢","😭","😱","😖",
            "😣","😞","😓","😩","😫","🥱","😤","😡","😠","🤬","😈","👿","💀","💩","🤡","👻",
            "👋","🤚","🖐️","✋","🖖","👌","🤌","🤏","✌️","🤞","🤟","🤘","🤙","👈","👉","👆",
            "👇","☝️","👍","👎","✊","👊","🤛","🤜","👏","🙌","👐","🤲","🤝","🙏","💪","🧠",
            "❤️","🧡","💛","💚","💙","💜","🖤","🤍","🤎","💔","❣️","💕","💞","💓","💗","💖",
            "💘","💝","💯","💥","💫","💦","🔥","✨","⭐","🌟","⚡","🌈","☀️","❄️","🎉","🎊",
            "🎈","🎁","🏆","🥇","⚽","🏀","🎮","🎵","🎶","🎤","🎧","📱","💻","📷","💡","📚",
            "📝","📎","📌","🔒","🔑","🚀","🛸","🌍","🍕","🍔","🍟","☕","🍩","🍎","🍉","🍓"
    ));

    private TargetDataLine micLine;
    private ByteArrayOutputStream audioOut;
    private boolean recording = false;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * Initializes the session, sets up filter pills, creates the pinned Group & AI cards,
     * builds the floating desktop emoji bar, and connects to the TCP server.
     */
    public void initSession(Stage stage, String username, String host, int port) {
        this.primaryStage = stage;
        this.username = username;

        ToggleGroup filterGroup = new ToggleGroup();
        filterAllBtn.setToggleGroup(filterGroup);
        filterPrivateBtn.setToggleGroup(filterGroup);
        filterUnreadBtn.setToggleGroup(filterGroup);
        filterGroup.selectedToggleProperty().addListener((obs, oldT, newT) -> applyDmFilter());

        channelsBox.getChildren().addAll(
                createConversationCard("Group Chat", "GROUP", "#5E8061", "👥", "Public room for everyone"),
                createConversationCard("AI Assistant", "AI", "#4B736E", "🤖", "Ask Gemini anything...")
        );

        initDesktopEmojiBar();

        switchChannel("GROUP", "Group Chat", "Public room • Online");
        connectToServer(host, port);
    }

    /**
     * Toggles visibility of the floating emoji strip.
     */
    public void setDesktopEmojiBarVisible(boolean visible) {
        emojiScrollPane.setVisible(visible);
        emojiScrollPane.setManaged(visible);
    }

    // =========================================================================
    // 1. COMPOSER ACTIONS (Text, Photo Picker, Document Picker, Audio)
    // =========================================================================

    @FXML
    private void handleSendText() {
        String text = messageInput.getText();
        if (text != null && !text.isBlank()) {
            // If sending a private message to a user, ensure they appear in LATEST MESSAGES
            if (!"GROUP".equals(currentChannel) && !"AI".equals(currentChannel)) {
                ensurePrivateConversationCard(currentChannel, true);
            }

            sendPacket(new ChatPacket(ChatPacket.Type.TEXT, username, currentChannel, text, null));
            messageInput.clear();

            if ("AI".equals(currentChannel)) {
                headerStatusLabel.setText("Gemini Assistant • Typing...");
            }
        }
    }

    @FXML
    private void handleSendPhoto() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select a Photo to Send");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Image Files (*.png, *.jpg, *.jpeg, *.gif, *.bmp, *.webp)",
                        "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp", "*.webp")
        );
        File file = chooser.showOpenDialog(primaryStage);
        if (file != null) {
            try {
                if (!"GROUP".equals(currentChannel) && !"AI".equals(currentChannel)) {
                    ensurePrivateConversationCard(currentChannel, true);
                }
                byte[] fileBytes = Files.readAllBytes(file.toPath());
                sendPacket(new ChatPacket(ChatPacket.Type.FILE, username, currentChannel, file.getName(), fileBytes));
            } catch (IOException ex) {
                showError("Failed to read photo: " + ex.getMessage());
            }
        }
    }

    @FXML
    private void handleSendDocument() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select a Document to Send");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Documents (*.pdf, *.doc, *.docx, *.xls, *.xlsx, *.ppt, *.pptx, *.txt, *.csv, *.zip)",
                        "*.pdf", "*.doc", "*.docx", "*.xls", "*.xlsx", "*.ppt", "*.pptx", "*.txt", "*.csv", "*.zip", "*.rar")
        );
        File file = chooser.showOpenDialog(primaryStage);
        if (file != null) {
            try {
                if (!"GROUP".equals(currentChannel) && !"AI".equals(currentChannel)) {
                    ensurePrivateConversationCard(currentChannel, true);
                }
                byte[] fileBytes = Files.readAllBytes(file.toPath());
                sendPacket(new ChatPacket(ChatPacket.Type.FILE, username, currentChannel, file.getName(), fileBytes));
            } catch (IOException ex) {
                showError("Failed to read document: " + ex.getMessage());
            }
        }
    }

    @FXML
    private void handleToggleAudio() {
        if (!recording) {
            try {
                AudioFormat format = new AudioFormat(16000, 16, 1, true, false);
                micLine = AudioSystem.getTargetDataLine(format);
                micLine.open(format);
                micLine.start();

                audioOut = new ByteArrayOutputStream();
                recording = true;
                audioBtn.setStyle("-fx-background-color: #E05252; -fx-text-fill: white;");

                new Thread(() -> {
                    byte[] buf = new byte[1024];
                    while (recording) {
                        int read = micLine.read(buf, 0, buf.length);
                        if (read > 0) audioOut.write(buf, 0, read);
                    }
                }).start();
            } catch (Exception ex) {
                showError("Microphone error: " + ex.getMessage());
            }
        } else {
            recording = false;
            micLine.stop();
            micLine.close();
            audioBtn.setStyle("");
            byte[] pcmBytes = audioOut.toByteArray();
            if (pcmBytes.length > 0) {
                if (!"GROUP".equals(currentChannel) && !"AI".equals(currentChannel)) {
                    ensurePrivateConversationCard(currentChannel, true);
                }
                sendPacket(new ChatPacket(ChatPacket.Type.AUDIO, username, currentChannel, "voice.wav", wrapWav(pcmBytes, 16000)));
            }
        }
    }

    // =========================================================================
    // 2. FLOATING DESKTOP EMOJI BAR (Always Visible + Most-Recently-Used)
    // =========================================================================

    private void initDesktopEmojiBar() {
        setDesktopEmojiBarVisible(true);

        emojiScrollPane.setOnScroll(event -> {
            if (event.getDeltaY() != 0) {
                double delta = event.getDeltaY() * 2.5;
                double width = emojiScrollPane.getContent().getBoundsInLocal().getWidth();
                if (width > 0) {
                    emojiScrollPane.setHvalue(Math.max(0, Math.min(1, emojiScrollPane.getHvalue() - delta / width)));
                }
            }
        });

        renderEmojiStrip();
    }

    private void renderEmojiStrip() {
        emojiStripRow.getChildren().clear();

        for (String emoji : emojiList) {
            Button btn = new Button(emoji);
            btn.getStyleClass().add("emoji-strip-btn");
            btn.setOnAction(e -> {
                int pos = messageInput.getCaretPosition();
                messageInput.insertText(pos, emoji);
                messageInput.requestFocus();

                emojiList.remove(emoji);
                emojiList.add(0, emoji);

                renderEmojiStrip();
                Platform.runLater(() -> emojiScrollPane.setHvalue(0.0));
            });
            emojiStripRow.getChildren().add(btn);
        }
    }

    // =========================================================================
    // 3. LEFT SIDEBAR: ONLINE AVATARS & PRIVATE-ONLY LATEST MESSAGES
    // =========================================================================

    /**
     * Populates ONLY the top horizontal avatar bar with currently online users.
     * Does NOT add users to "LATEST MESSAGES" until you actually chat with them privately.
     */
    private void updateOnlineUsersUI(List<String> users) {
        currentOnlineUsers.clear();
        currentOnlineUsers.addAll(users);
        onlineCountLabel.setText(users.size() + " Online");

        onlineAvatarsRow.getChildren().clear();

        for (String user : users) {
            boolean isSelf = user.equals(username);
            String initial = user.substring(0, 1).toUpperCase();
            String avatarColor = isSelf ? "#4E6E51" : "#5F8563";

            StackPane avatar = createCircularAvatar(initial, avatarColor, 42, true);
            Label nameLbl = new Label(isSelf ? "You" : user);
            nameLbl.setStyle("-fx-text-fill: #FFFFFF; -fx-font-size: 11px; -fx-font-weight: bold;");
            nameLbl.setMaxWidth(54);

            VBox item = new VBox(4, avatar, nameLbl);
            item.setAlignment(Pos.CENTER);

            if (!isSelf) {
                item.setStyle("-fx-cursor: hand;");
                item.setOnMouseClicked(e -> openPrivateChat(user));
            }
            onlineAvatarsRow.getChildren().add(item);
        }
        applyDmFilter();
    }

    /**
     * Ensures a private conversation card exists in "LATEST MESSAGES" for the given user,
     * optionally moving it to the top of the list when a new message occurs.
     */
    private void ensurePrivateConversationCard(String targetUser, boolean moveToTop) {
        if ("GROUP".equals(targetUser) || "AI".equals(targetUser) || targetUser.equals(username)) {
            return;
        }
        HBox card = conversationCards.get(targetUser);
        if (card == null) {
            String initial = targetUser.substring(0, 1).toUpperCase();
            card = createConversationCard(targetUser, targetUser, "#6E8E71", initial, "Private conversation");
            dmButtonsBox.getChildren().add(0, card);
        } else if (moveToTop) {
            dmButtonsBox.getChildren().remove(card);
            dmButtonsBox.getChildren().add(0, card);
        }
    }

    private HBox createConversationCard(String displayName, String channelKey, String colorHex, String avatarText, String defaultPreview) {
        if (conversationCards.containsKey(channelKey)) {
            return conversationCards.get(channelKey);
        }

        StackPane avatar = createCircularAvatar(avatarText, colorHex, 42, false);

        Label titleLbl = new Label(displayName);
        titleLbl.setStyle("-fx-text-fill: #1F2620; -fx-font-weight: bold; -fx-font-size: 13px;");

        Label timeLbl = new Label("");
        timeLbl.setStyle("-fx-text-fill: #8A948C; -fx-font-size: 10px;");

        HBox topRow = new HBox(6, titleLbl, new Region(), timeLbl);
        HBox.setHgrow(topRow.getChildren().get(1), Priority.ALWAYS);

        Label previewLbl = new Label(defaultPreview);
        previewLbl.setStyle("-fx-text-fill: #6E7A70; -fx-font-family: 'Segoe UI Emoji', 'Apple Color Emoji', 'Segoe UI', sans-serif; -fx-font-size: 11px;");
        previewLbl.setMaxWidth(165);

        Label badgeLbl = new Label("0");
        badgeLbl.setVisible(false);
        badgeLbl.setManaged(false);
        badgeLbl.setStyle("-fx-background-color: #7D987F; -fx-text-fill: #FFFFFF; -fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 1 7; -fx-background-radius: 10;");

        HBox bottomRow = new HBox(6, previewLbl, new Region(), badgeLbl);
        HBox.setHgrow(bottomRow.getChildren().get(1), Priority.ALWAYS);

        VBox textCol = new VBox(3, topRow, bottomRow);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        HBox card = new HBox(10, avatar, textCol);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(9, 10, 9, 10));
        card.getStyleClass().add("conv-card");

        card.setOnMouseClicked(e -> {
            String status = "GROUP".equals(channelKey) ? "Public room • Online"
                    : "AI".equals(channelKey) ? "Gemini Assistant • Always Ready"
                    : "Private chat • Online";
            switchChannel(channelKey, displayName, status);
        });

        conversationCards.put(channelKey, card);
        previewLabels.put(channelKey, previewLbl);
        timeLabels.put(channelKey, timeLbl);
        badgeLabels.put(channelKey, badgeLbl);
        unreadCounts.put(channelKey, 0);

        return card;
    }

    private void applyDmFilter() {
        boolean unreadOnly = filterUnreadBtn.isSelected();
        for (var entry : conversationCards.entrySet()) {
            String key = entry.getKey();
            if ("GROUP".equals(key) || "AI".equals(key)) continue;

            HBox card = entry.getValue();
            int unread = unreadCounts.getOrDefault(key, 0);
            boolean show = !unreadOnly || unread > 0;
            card.setVisible(show);
            card.setManaged(show);
        }
    }

    private void refreshCardSelection(String channelKey) {
        HBox card = conversationCards.get(channelKey);
        Label badge = badgeLabels.get(channelKey);
        if (card == null) return;

        int unread = unreadCounts.getOrDefault(channelKey, 0);
        boolean isActive = channelKey.equals(currentChannel);

        card.getStyleClass().removeAll("conv-card", "conv-card-active");
        card.getStyleClass().add(isActive ? "conv-card-active" : "conv-card");

        if (!isActive && unread > 0) {
            badge.setText(String.valueOf(unread));
            badge.setVisible(true);
            badge.setManaged(true);
        } else {
            badge.setVisible(false);
            badge.setManaged(false);
        }
    }

    private void switchChannel(String channelKey, String title, String statusText) {
        String previousChannel = currentChannel;
        currentChannel = channelKey;
        unreadCounts.put(channelKey, 0);

        refreshCardSelection(previousChannel);
        refreshCardSelection(channelKey);
        applyDmFilter();

        headerLabel.setText(title);
        headerStatusLabel.setText(statusText);

        String avatarIcon = "GROUP".equals(channelKey) ? "👥"
                : "AI".equals(channelKey) ? "🤖"
                : title.substring(0, 1).toUpperCase();
        String avatarBg = "GROUP".equals(channelKey) ? "#5E8061"
                : "AI".equals(channelKey) ? "#4B736E"
                : "#6E8E71";
        headerAvatarContainer.getChildren().setAll(createCircularAvatar(avatarIcon, avatarBg, 38, true));

        chatScroll.setContent(getOrCreateLog(channelKey));
        Platform.runLater(() -> chatScroll.setVvalue(1.0));
    }

    /**
     * Opens a private chat when clicking a user's avatar in the top online bar
     * and adds them to "LATEST MESSAGES".
     */
    private void openPrivateChat(String targetUser) {
        ensurePrivateConversationCard(targetUser, false);
        switchChannel(targetUser, targetUser, "Private chat • Online");
    }

    private VBox getOrCreateLog(String channelKey) {
        return channelLogs.computeIfAbsent(channelKey, k -> {
            VBox box = new VBox(10);
            box.setPadding(new Insets(18));
            box.setStyle("-fx-background-color: #849E86;");
            box.heightProperty().addListener((obs, oldVal, newVal) -> {
                if (channelKey.equals(currentChannel)) {
                    chatScroll.setVvalue(1.0);
                }
            });
            return box;
        });
    }

    // =========================================================================
    // 4. NETWORKING & BUBBLE RENDERING (Left = Incoming, Right = Outgoing)
    // =========================================================================

    private void connectToServer(String host, int port) {
        try {
            Socket socket = new Socket(host, port);
            out = new ObjectOutputStream(socket.getOutputStream());
            ObjectInputStream in = new ObjectInputStream(socket.getInputStream());

            sendPacket(new ChatPacket(ChatPacket.Type.LOGIN, username, "GROUP", "", null));

            Thread listener = new Thread(() -> {
                try {
                    while (true) {
                        ChatPacket p = (ChatPacket) in.readObject();
                        Platform.runLater(() -> handleIncoming(p));
                    }
                } catch (Exception e) {
                    Platform.runLater(() -> getOrCreateLog("GROUP").getChildren().add(styledSystemBanner("Disconnected from server.")));
                }
            });
            listener.setDaemon(true);
            listener.start();
        } catch (IOException e) {
            getOrCreateLog("GROUP").getChildren().add(styledSystemBanner("Server unreachable: " + e.getMessage()));
        }
    }

    private void handleIncoming(ChatPacket p) {
        if (p.type == ChatPacket.Type.USER_LIST) {
            updateOnlineUsersUI(p.users);
            return;
        }

        String targetTab;
        if ("GROUP".equals(p.recipient) || "AI".equals(p.recipient)) {
            targetTab = p.recipient;
        } else {
            // Private message: add this person to LATEST MESSAGES and bump to top
            targetTab = p.sender.equals(username) ? p.recipient : p.sender;
            ensurePrivateConversationCard(targetTab, true);
        }

        if ("AI".equals(targetTab) && !p.sender.equals(username) && "AI".equals(currentChannel)) {
            headerStatusLabel.setText("Gemini Assistant • Always Ready");
        }

        VBox log = getOrCreateLog(targetTab);
        String now = LocalTime.now().format(TIME_FMT);
        boolean isMine = p.sender.equals(username);

        if ("SYSTEM".equals(p.sender)) {
            log.getChildren().add(styledSystemBanner(p.content));
            return;
        }

        if (p.type == ChatPacket.Type.TEXT) {
            log.getChildren().add(styledBubbleMsg(p.sender, p.content, now, isMine));
            updateConversationPreview(targetTab, (isMine ? "You: " : "") + p.content, now);
        } else if (p.type == ChatPacket.Type.FILE) {
            if (isImageFile(p.content)) {
                log.getChildren().add(styledImageMsg(p.sender, p.content, p.data, now, isMine));
                updateConversationPreview(targetTab, "📷 Photo", now);
            } else {
                log.getChildren().add(styledDocumentMsg(p.sender, p.content, p.data, now, isMine));
                updateConversationPreview(targetTab, "📄 " + p.content, now);
            }
        } else if (p.type == ChatPacket.Type.AUDIO) {
            log.getChildren().add(styledAudioMsg(p.sender, p.data, now, isMine));
            updateConversationPreview(targetTab, "🎤 Voice message (" + formatAudioDuration(p.data) + ")", now);
        }

        if (!targetTab.equals(currentChannel) && !isMine) {
            unreadCounts.put(targetTab, unreadCounts.getOrDefault(targetTab, 0) + 1);
            refreshCardSelection(targetTab);
            applyDmFilter();
        }
    }

    private void updateConversationPreview(String channelKey, String previewText, String timeText) {
        Label pLbl = previewLabels.get(channelKey);
        Label tLbl = timeLabels.get(channelKey);
        if (pLbl != null) pLbl.setText(previewText);
        if (tLbl != null) tLbl.setText(timeText);
    }

    private HBox styledBubbleMsg(String sender, String text, String time, boolean isMine) {
        VBox bubble = new VBox(3);
        bubble.setPadding(new Insets(9, 13, 9, 13));
        bubble.setMaxWidth(440);
        bubble.getStyleClass().add(isMine ? "bubble-outgoing" : "bubble-incoming");

        if (!isMine) {
            Label author = new Label(sender);
            author.getStyleClass().add("bubble-sender");
            bubble.getChildren().add(author);
        }

        Label body = new Label(text);
        body.setWrapText(true);
        body.getStyleClass().add("bubble-text");

        Label timeLbl = new Label(time);
        timeLbl.getStyleClass().add("bubble-time");
        HBox timeRow = new HBox(timeLbl);
        timeRow.setAlignment(Pos.CENTER_RIGHT);

        bubble.getChildren().addAll(body, timeRow);

        HBox row = new HBox(bubble);
        row.setAlignment(isMine ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        return row;
    }

    private HBox styledDocumentMsg(String sender, String filename, byte[] fileData, String time, boolean isMine) {
        VBox bubble = new VBox(6);
        bubble.setPadding(new Insets(10, 12, 10, 12));
        bubble.setMaxWidth(380);
        bubble.getStyleClass().add(isMine ? "bubble-outgoing" : "bubble-incoming");

        if (!isMine) {
            Label author = new Label(sender);
            author.getStyleClass().add("bubble-sender");
            bubble.getChildren().add(author);
        }

        Label fileIcon = new Label("📄");
        fileIcon.setStyle("-fx-font-size: 22px;");

        Label nameLbl = new Label(filename);
        nameLbl.setStyle("-fx-text-fill: #2B4C32; -fx-font-weight: bold; -fx-font-size: 13px;");

        Label sizeLbl = new Label(formatFileSize(fileData != null ? fileData.length : 0) + " • " + time);
        sizeLbl.setStyle("-fx-text-fill: #6E7A70; -fx-font-size: 11px;");

        VBox fileInfo = new VBox(2, nameLbl, sizeLbl);
        HBox.setHgrow(fileInfo, Priority.ALWAYS);

        Button downloadBtn = new Button("⬇ Save");
        downloadBtn.getStyleClass().add("pill-send-btn");
        downloadBtn.setOnAction(e -> saveBytesToFile(filename, fileData, downloadBtn));

        HBox card = new HBox(10, fileIcon, fileInfo, downloadBtn);
        card.setAlignment(Pos.CENTER_LEFT);
        card.getStyleClass().add("file-card");

        bubble.getChildren().add(card);

        HBox row = new HBox(bubble);
        row.setAlignment(isMine ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        return row;
    }

    private HBox styledImageMsg(String sender, String filename, byte[] imageBytes, String time, boolean isMine) {
        VBox bubble = new VBox(6);
        bubble.setPadding(new Insets(8));
        bubble.setMaxWidth(280);
        bubble.getStyleClass().add(isMine ? "bubble-outgoing" : "bubble-incoming");

        if (!isMine) {
            Label author = new Label(sender);
            author.getStyleClass().add("bubble-sender");
            bubble.getChildren().add(author);
        }

        Image img = new Image(new ByteArrayInputStream(imageBytes));
        ImageView imageView = new ImageView(img);
        imageView.setFitWidth(256);
        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);
        imageView.setStyle("-fx-cursor: hand;");

        Rectangle clip = new Rectangle(256, img.getWidth() > 0 ? (256 * img.getHeight() / img.getWidth()) : 170);
        clip.setArcWidth(14);
        clip.setArcHeight(14);
        imageView.setClip(clip);

        imageView.setOnMouseClicked(e -> openWhatsAppImageViewer(sender, filename, imageBytes, img, time));

        Button inlineSaveBtn = new Button("⬇ Save");
        inlineSaveBtn.setStyle("-fx-background-color: rgba(125,152,127,0.18); -fx-text-fill: #3E5940; "
                + "-fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 2 8; -fx-background-radius: 10; -fx-cursor: hand;");
        inlineSaveBtn.setOnAction(e -> saveBytesToFile(filename, imageBytes, inlineSaveBtn));

        Label timeLbl = new Label(time);
        timeLbl.getStyleClass().add("bubble-time");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox footerRow = new HBox(6, inlineSaveBtn, spacer, timeLbl);
        footerRow.setAlignment(Pos.CENTER_LEFT);

        bubble.getChildren().addAll(imageView, footerRow);

        HBox row = new HBox(bubble);
        row.setAlignment(isMine ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        return row;
    }

    private void openWhatsAppImageViewer(String sender, String filename, byte[] imageBytes, Image img, String time) {
        if (primaryStage == null || primaryStage.getScene() == null) return;

        Node currentRoot = primaryStage.getScene().getRoot();
        StackPane hostLayer;
        if (currentRoot instanceof StackPane existingStack && "appOverlayHost".equals(existingStack.getId())) {
            hostLayer = existingStack;
        } else {
            hostLayer = new StackPane(currentRoot);
            hostLayer.setId("appOverlayHost");
            primaryStage.getScene().setRoot(hostLayer);
        }

        hostLayer.setMinSize(0, 0);

        BorderPane lightbox = new BorderPane();
        lightbox.setMinSize(0, 0);
        lightbox.setStyle("-fx-background-color: #141414;");
        lightbox.prefWidthProperty().bind(hostLayer.widthProperty());
        lightbox.prefHeightProperty().bind(hostLayer.heightProperty());
        lightbox.maxWidthProperty().bind(hostLayer.widthProperty());
        lightbox.maxHeightProperty().bind(hostLayer.heightProperty());

        Runnable closeLightbox = () -> hostLayer.getChildren().remove(lightbox);

        String displaySender = sender.equals(username) ? "You" : sender;
        StackPane senderAvatar = createCircularAvatar(displaySender.substring(0, 1).toUpperCase(), "#4E6E51", 34, false);

        Label nameLbl = new Label(displaySender);
        nameLbl.setStyle("-fx-text-fill: #FFFFFF; -fx-font-weight: bold; -fx-font-size: 13px;");

        Label timeLbl = new Label("Today at " + time);
        timeLbl.setStyle("-fx-text-fill: #9E9E9E; -fx-font-size: 11px;");

        VBox senderMeta = new VBox(1, nameLbl, timeLbl);
        senderMeta.setAlignment(Pos.CENTER_LEFT);

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);

        Button downloadBtn = new Button("⬇  Save Image");
        downloadBtn.setStyle("-fx-background-color: #2C2C2C; -fx-text-fill: #FFFFFF; -fx-font-size: 12px; "
                + "-fx-font-weight: bold; -fx-padding: 6 14; -fx-background-radius: 16; -fx-cursor: hand;");
        downloadBtn.setOnAction(e -> saveBytesToFile(filename, imageBytes, downloadBtn));

        Button closeBtn = new Button("✕");
        closeBtn.setStyle("-fx-background-color: #2C2C2C; -fx-text-fill: #FFFFFF; -fx-font-size: 14px; "
                + "-fx-font-weight: bold; -fx-min-width: 34; -fx-min-height: 34; -fx-background-radius: 17; -fx-cursor: hand;");
        closeBtn.setOnAction(e -> closeLightbox.run());

        HBox topBar = new HBox(12, senderAvatar, senderMeta, topSpacer, downloadBtn, closeBtn);
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setMinHeight(54);
        topBar.setPrefHeight(54);
        topBar.setPadding(new Insets(10, 18, 10, 18));
        topBar.setStyle("-fx-background-color: #1F1F1F; -fx-border-color: rgba(255,255,255,0.08); -fx-border-width: 0 0 1 0;");
        lightbox.setTop(topBar);

        StackPane imageCanvas = new StackPane();
        imageCanvas.setMinSize(0, 0);
        imageCanvas.setStyle("-fx-background-color: #141414;");
        imageCanvas.setPadding(new Insets(16));

        ImageView fullView = new ImageView(img);
        fullView.setPreserveRatio(true);
        fullView.setSmooth(true);
        fullView.fitWidthProperty().bind(Bindings.max(80, hostLayer.widthProperty().subtract(32)));
        fullView.fitHeightProperty().bind(Bindings.max(80, hostLayer.heightProperty().subtract(54 + 32)));

        imageCanvas.getChildren().add(fullView);
        imageCanvas.setOnMouseClicked(e -> {
            if (e.getTarget() == imageCanvas) {
                closeLightbox.run();
            }
        });
        lightbox.setCenter(imageCanvas);

        hostLayer.getChildren().add(lightbox);
    }

    private void saveBytesToFile(String filename, byte[] data, Button feedbackBtn) {
        FileChooser saveChooser = new FileChooser();
        saveChooser.setTitle("Save File");
        saveChooser.setInitialFileName(filename != null && !filename.isBlank() ? filename : "photo.png");
        File dest = saveChooser.showSaveDialog(primaryStage);
        if (dest != null && data != null) {
            try {
                Files.write(dest.toPath(), data);
                if (feedbackBtn != null) {
                    feedbackBtn.setText("✅ Saved");
                }
            } catch (IOException ex) {
                showError("Could not save file: " + ex.getMessage());
            }
        }
    }

    private HBox styledAudioMsg(String sender, byte[] audioBytes, String sentTime, boolean isMine) {
        VBox bubble = new VBox(4);
        bubble.setPadding(new Insets(9, 12, 9, 12));
        bubble.getStyleClass().add(isMine ? "bubble-outgoing" : "bubble-incoming");

        if (!isMine) {
            Label author = new Label(sender);
            author.getStyleClass().add("bubble-sender");
            bubble.getChildren().add(author);
        }

        String durationStr = formatAudioDuration(audioBytes);
        Button playBtn = new Button("▶  Play Voice Message (" + durationStr + ")");
        playBtn.getStyleClass().add("pill-send-btn");
        playBtn.setOnAction(e -> {
            try {
                File temp = File.createTempFile("voice_", ".wav");
                Files.write(temp.toPath(), audioBytes);
                new MediaPlayer(new Media(temp.toURI().toString())).play();
            } catch (Exception ex) {
                showError("Audio playback failed: " + ex.getMessage());
            }
        });

        Label timeLbl = new Label(sentTime);
        timeLbl.getStyleClass().add("bubble-time");
        HBox timeRow = new HBox(timeLbl);
        timeRow.setAlignment(Pos.CENTER_RIGHT);

        bubble.getChildren().addAll(playBtn, timeRow);
        HBox row = new HBox(bubble);
        row.setAlignment(isMine ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        return row;
    }

    private HBox styledSystemBanner(String text) {
        Label pill = new Label(text);
        pill.setStyle("-fx-background-color: rgba(255,255,255,0.28); -fx-text-fill: #FFFFFF; -fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 4 12; -fx-background-radius: 12;");
        HBox row = new HBox(pill);
        row.setAlignment(Pos.CENTER);
        return row;
    }

    // =========================================================================
    // 5. HELPERS
    // =========================================================================

    private String formatAudioDuration(byte[] wavBytes) {
        if (wavBytes == null || wavBytes.length <= 44) return "0:00";
        long pcmBytes = wavBytes.length - 44L;
        long totalSeconds = Math.max(1, Math.round(pcmBytes / 32000.0));
        long mins = totalSeconds / 60;
        long secs = totalSeconds % 60;
        return String.format("%d:%02d", mins, secs);
    }

    private StackPane createCircularAvatar(String text, String bgHex, double size, boolean showOnlineDot) {
        Circle circle = new Circle(size / 2.0);
        circle.setFill(Color.web(bgHex));
        circle.setStroke(Color.web("#FFFFFF", 0.65));
        circle.setStrokeWidth(1.5);

        Label lbl = new Label(text);
        lbl.setStyle("-fx-text-fill: #FFFFFF; -fx-font-weight: bold; -fx-font-size: " + (int) (size * 0.4) + "px;");

        StackPane pane = new StackPane(circle, lbl);
        pane.setMinSize(size, size);
        pane.setMaxSize(size, size);

        if (showOnlineDot) {
            Circle dot = new Circle(5, Color.web("#2ECC71"));
            dot.setStroke(Color.WHITE);
            dot.setStrokeWidth(1.5);
            StackPane.setAlignment(dot, Pos.BOTTOM_RIGHT);
            pane.getChildren().add(dot);
        }
        return pane;
    }

    private boolean isImageFile(String filename) {
        if (filename == null) return false;
        String lower = filename.toLowerCase();
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".bmp") || lower.endsWith(".webp");
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private byte[] wrapWav(byte[] pcm, int sampleRate) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             DataOutputStream dos = new DataOutputStream(out)) {
            dos.writeBytes("RIFF");
            dos.writeInt(Integer.reverseBytes(36 + pcm.length));
            dos.writeBytes("WAVEfmt ");
            dos.writeInt(Integer.reverseBytes(16));
            dos.writeShort(Short.reverseBytes((short) 1));
            dos.writeShort(Short.reverseBytes((short) 1));
            dos.writeInt(Integer.reverseBytes(sampleRate));
            dos.writeInt(Integer.reverseBytes(sampleRate * 2));
            dos.writeShort(Short.reverseBytes((short) 2));
            dos.writeShort(Short.reverseBytes((short) 16));
            dos.writeBytes("data");
            dos.writeInt(Integer.reverseBytes(pcm.length));
            dos.write(pcm);
            return out.toByteArray();
        } catch (IOException e) {
            return pcm;
        }
    }

    private void sendPacket(ChatPacket p) {
        new Thread(() -> {
            try {
                synchronized (out) {
                    out.writeObject(p);
                    out.flush();
                }
            } catch (IOException e) {
                Platform.runLater(() -> showError("Send failed: " + e.getMessage()));
            }
        }).start();
    }

    private void showError(String msg) {
        getOrCreateLog(currentChannel).getChildren().add(styledSystemBanner(msg));
    }
}