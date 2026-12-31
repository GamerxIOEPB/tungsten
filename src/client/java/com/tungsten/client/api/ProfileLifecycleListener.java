package com.tungsten.client.api;

import com.tungsten.profile.ProfileStats;

/** Notified when a capture starts or completes. */
public interface ProfileLifecycleListener {
    default void onCaptureStarted(String owner, String label) {
    }

    default void onCaptureStopped(String owner, String label, ProfileStats stats) {
    }
}
