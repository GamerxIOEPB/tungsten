package com.tungsten.client.api;

/** Feedback sink for locally handled client commands. */
public interface CommandFeedback {
    void info(String message);

    void error(String message);
}
