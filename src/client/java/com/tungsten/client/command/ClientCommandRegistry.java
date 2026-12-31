package com.tungsten.client.command;

import com.tungsten.Tungsten;
import com.tungsten.client.api.ClientCommandHandler;
import com.tungsten.client.api.CommandFeedback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/** Registry of local slash commands intercepted before they reach the server. */
public final class ClientCommandRegistry {
    private static final ConcurrentHashMap<String, ClientCommandHandler> HANDLERS = new ConcurrentHashMap<>();

    private ClientCommandRegistry() {
    }

    public static void register(String root, ClientCommandHandler handler) {
        String normalized = normalizeRoot(root);
        if (handler == null) {
            throw new IllegalArgumentException("handler");
        }
        ClientCommandHandler previous = HANDLERS.put(normalized, handler);
        if (previous != null && previous != handler) {
            Tungsten.LOGGER.warn("Replacing local client command /{}", normalized);
        }
    }

    public static void unregister(String root, ClientCommandHandler handler) {
        if (root == null) {
            return;
        }
        String normalized = normalizeRoot(root);
        if (handler == null) {
            HANDLERS.remove(normalized);
        } else {
            HANDLERS.remove(normalized, handler);
        }
    }

    public static boolean hasRoot(String root) {
        if (root == null) {
            return false;
        }
        String normalized = normalizeRoot(root);
        return HANDLERS.containsKey(normalized);
    }

    /**
     * Handles a chat input line when its command root is registered locally.
     * Returns true when the line was consumed and must not be sent to the server.
     */
    public static boolean tryHandle(String rawMessage) {
        if (rawMessage == null) {
            return false;
        }
        String trimmed = rawMessage.trim();
        if (trimmed.length() < 2 || trimmed.charAt(0) != '/') {
            return false;
        }
        String body = trimmed.substring(1).trim();
        if (body.isEmpty()) {
            return false;
        }
        String[] tokens = body.split("\\s+");
        String root = tokens[0].toLowerCase(Locale.ROOT);
        ClientCommandHandler handler = HANDLERS.get(root);
        if (handler == null) {
            return false;
        }
        String[] args = Arrays.copyOfRange(tokens, 1, tokens.length);
        CommandFeedback feedback = new ChatFeedback();
        try {
            handler.handle(args, feedback);
        } catch (Throwable error) {
            Tungsten.LOGGER.warn("Local command /{} failed: {}", root, error.toString());
            feedback.error("Command failed: " + error.getMessage());
        }
        return true;
    }

    private static String normalizeRoot(String root) {
        if (root == null) {
            throw new IllegalArgumentException("root");
        }
        String normalized = root.trim().toLowerCase(Locale.ROOT);
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("root");
        }
        return normalized;
    }

    private static final class ChatFeedback implements CommandFeedback {
        @Override
        public void info(String message) {
            send(message);
        }

        @Override
        public void error(String message) {
            send(message);
        }

        private static void send(String message) {
            if (message == null || message.isEmpty()) {
                return;
            }
            try {
                Minecraft minecraft = Minecraft.getInstance();
                if (minecraft != null && minecraft.gui != null && minecraft.gui.hud != null) {
                    minecraft.gui.hud.getChat().addClientSystemMessage(Component.literal(message));
                    return;
                }
            } catch (Throwable ignored) {
                // Fall through to the log when the chat component is unavailable.
            }
            Tungsten.LOGGER.info("{}", message);
        }
    }
}
