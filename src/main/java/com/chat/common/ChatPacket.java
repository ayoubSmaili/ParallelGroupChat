package com.chat.common;

import java.io.Serializable;
import java.util.List;

/**
 * Serializable Data Transfer Object sent between ChatClientApp and ChatServer
 * over raw TCP ObjectInputStream / ObjectOutputStream.
 */
public class ChatPacket implements Serializable {
    public enum Type { LOGIN, TEXT, FILE, AUDIO, USER_LIST }

    public Type type;
    public String sender;
    public String recipient;   // "GROUP", "AI", or target username for private chat
    public String content;     // Message text, emoji, or filename
    public byte[] data;        // File or audio bytes
    public List<String> users; // Online user list

    public ChatPacket(Type type, String sender, String recipient, String content, byte[] data) {
        this.type = type;
        this.sender = sender;
        this.recipient = recipient;
        this.content = content;
        this.data = data;
    }

    public static ChatPacket userList(List<String> users) {
        ChatPacket p = new ChatPacket(Type.USER_LIST, "SYSTEM", "GROUP", "", null);
        p.users = users;
        return p;
    }
}