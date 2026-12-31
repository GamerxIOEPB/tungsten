package com.tungsten.client.api;

/** Handler for a local client command root such as {@code /tungsten} or {@code /bench}. */
@FunctionalInterface
public interface ClientCommandHandler {
    void handle(String[] args, CommandFeedback feedback);
}
