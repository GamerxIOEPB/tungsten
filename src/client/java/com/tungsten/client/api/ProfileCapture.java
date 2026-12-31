package com.tungsten.client.api;

import com.tungsten.profile.ProfileStats;

/** Handle for a programmatically started capture. */
public interface ProfileCapture {
    String label();

    String owner();

    boolean active();

    /**
     * Stops the capture and returns its summary. When the capture was started
     * with {@link CaptureOptions.Builder#writeReport(boolean)}, a report directory
     * is written first.
     */
    ProfileStats stop();

    /** Stops and discards the capture without writing a report. */
    void abort();
}
