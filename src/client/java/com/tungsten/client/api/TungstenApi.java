package com.tungsten.client.api;

import com.tungsten.client.command.ClientCommandRegistry;
import com.tungsten.client.platform.BackendGuard;
import com.tungsten.client.profile.ClientProfiler;
import com.tungsten.profile.ProfileStats;

/**
 * Stable public surface for companion mods such as Tungsten Bench. All methods
 * except pure capability checks must be called on the client thread.
 */
public final class TungstenApi {
    public static final int API_VERSION = 1;
    public static final String CORE_MOD_ID = "tungsten";

    private TungstenApi() {
    }

    public static int apiVersion() {
        return API_VERSION;
    }

    public static boolean isVulkanBackend() {
        return BackendGuard.isVulkan();
    }

    public static boolean isRecording() {
        return ClientProfiler.isRecording();
    }

    public static boolean claimExternalOwner(String owner) {
        return ClientProfiler.claimExternalOwner(owner);
    }

    public static void releaseExternalOwner(String owner) {
        ClientProfiler.releaseExternalOwner(owner);
    }

    public static String externalOwner() {
        return ClientProfiler.externalOwner();
    }

    public static ProfileCapture startCapture(String owner, String label, CaptureOptions options) {
        return ClientProfiler.startExternalCapture(owner, label, options);
    }

    public static ProfileStats currentStats() {
        return ClientProfiler.currentStats();
    }

    public static void setUnfocusedCapSuspended(boolean suspended) {
        ClientProfiler.setUnfocusedCapSuspended(suspended);
    }

    public static boolean isUnfocusedCapSuspended() {
        return ClientProfiler.isUnfocusedCapSuspended();
    }

    public static void registerClientCommand(String root, ClientCommandHandler handler) {
        ClientCommandRegistry.register(root, handler);
    }

    public static void unregisterClientCommand(String root, ClientCommandHandler handler) {
        ClientCommandRegistry.unregister(root, handler);
    }

    public static void addClientTick(Runnable callback) {
        ClientProfiler.addClientTickCallback(callback);
    }

    public static void removeClientTick(Runnable callback) {
        ClientProfiler.removeClientTickCallback(callback);
    }

    public static void addProfileListener(ProfileLifecycleListener listener) {
        ClientProfiler.addProfileListener(listener);
    }

    public static void removeProfileListener(ProfileLifecycleListener listener) {
        ClientProfiler.removeProfileListener(listener);
    }
}
