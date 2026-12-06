package dev.dejavuthischunk.impl;

import dev.dejavuthischunk.api.DejaVuThisChunk;
import dev.dejavuthischunk.api.DejaVuThisChunkEntrypoint;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DejaVuThisChunkMod implements ModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger(DejaVuThisChunk.MOD_ID);

	@Override
	public void onInitialize() {
		ChunkStamps.init();
		DejaVuConfig.load();
		invokeEntrypoints();

		RetrogenScheduler scheduler = RetrogenScheduler.get();
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			TargetRegistry.freeze();
			TargetRegistry.clearResolved();
			scheduler.clear();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TargetRegistry.clearResolved();
			scheduler.clear();
		});
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> scheduler.onChunkLoad(level, chunk));
		ServerChunkEvents.CHUNK_UNLOAD.register(scheduler::onChunkUnload);
		ServerTickEvents.END_LEVEL_TICK.register(scheduler::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> DejaVuCommands.register(dispatcher));
	}

	private static void invokeEntrypoints() {
		for (EntrypointContainer<DejaVuThisChunkEntrypoint> container : FabricLoader.getInstance().getEntrypointContainers(DejaVuThisChunk.ENTRYPOINT, DejaVuThisChunkEntrypoint.class)) {
			try {
				container.getEntrypoint().registerRetrogenTargets(DejaVuThisChunk::register);
			} catch (RuntimeException e) {
				throw new IllegalStateException("Mod " + container.getProvider().getMetadata().getId() + " failed to register its retrogen targets", e);
			}
		}
	}
}
