package com.tungsten;

import com.tungsten.platform.NativeBridge;
import com.tungsten.platform.TungstenConfig;

import net.fabricmc.api.ModInitializer;

import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Tungsten implements ModInitializer {
	public static final String MOD_ID = "tungsten";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		TungstenConfig config = TungstenConfig.get();
		NativeBridge nativeBridge = NativeBridge.get();
		LOGGER.info("Tungsten initialized (config active={}, native={})",
				config.enabled, nativeBridge.available() ? "available" : "unavailable");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
