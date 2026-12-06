package dev.dejavuthischunk.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.dejavuthischunk.api.DejaVuThisChunk;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

public final class DejaVuConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static volatile DejaVuConfig instance = new DejaVuConfig();

	public boolean enabled = true;
	public int chunksPerTick = 4;
	public int maxMillisPerTick = 10;
	public List<String> disabledTargets = new ArrayList<>();

	public static DejaVuConfig get() {
		return instance;
	}

	static void load() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve(DejaVuThisChunk.MOD_ID + ".json");
		DejaVuConfig config = new DejaVuConfig();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file)) {
				DejaVuConfig read = GSON.fromJson(reader, DejaVuConfig.class);
				if (read != null) {
					config = read;
				}
			} catch (IOException | JsonParseException e) {
				DejaVuThisChunkMod.LOGGER.error("Could not read {}, using defaults", file, e);
			}
		}
		config.chunksPerTick = Math.max(1, config.chunksPerTick);
		config.maxMillisPerTick = Math.max(1, config.maxMillisPerTick);
		if (config.disabledTargets == null) {
			config.disabledTargets = new ArrayList<>();
		}
		instance = config;
		try (Writer writer = Files.newBufferedWriter(file)) {
			GSON.toJson(config, writer);
		} catch (IOException e) {
			DejaVuThisChunkMod.LOGGER.warn("Could not write {}", file, e);
		}
	}
}
