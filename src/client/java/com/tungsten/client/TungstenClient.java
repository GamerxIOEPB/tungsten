package com.tungsten.client;

import com.tungsten.Tungsten;
import com.tungsten.client.platform.BackendGuard;
import com.tungsten.client.platform.ThreadAffinity;
import com.tungsten.client.profile.ManualProfileManager;
import com.tungsten.platform.NativeBridge;
import com.tungsten.platform.TungstenConfig;
import com.tungsten.tick.ThreadBudget;

import net.fabricmc.api.ClientModInitializer;

import java.util.Arrays;

public class TungstenClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ThreadBudget.setVulkanGate(BackendGuard::isVulkan);
		ThreadAffinity.install();
		ManualProfileManager.install();
		TungstenConfig config = TungstenConfig.get();
		NativeBridge bridge = NativeBridge.get();
		Tungsten.LOGGER.info(
				"Tungsten client initialized (enabled={}, native={}, renderCpu={}, workerCpus={})",
				config.enabled,
				bridge.available() ? "available" : "unavailable",
				config.renderCpu,
				Arrays.toString(config.workerCpus));
	}
}
