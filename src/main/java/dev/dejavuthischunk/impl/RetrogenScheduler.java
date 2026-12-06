package dev.dejavuthischunk.impl;

import dev.dejavuthischunk.api.ChunkDecision;
import dev.dejavuthischunk.api.RetrogenContext;
import dev.dejavuthischunk.api.RetrogenEvents;
import dev.dejavuthischunk.api.RetrogenPhase;
import dev.dejavuthischunk.api.RetrogenTarget;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Retrogen pass over chunks that are already generated. Server thread only.
 *
 * <p>A chunk is processed only once its 3x3 neighbourhood is loaded, because features may write one chunk
 * away in every direction. Neighbours are never force loaded: the chunk waits until they load on their own.
 */
public final class RetrogenScheduler {
	private static final RetrogenScheduler INSTANCE = new RetrogenScheduler();

	private final Map<ResourceKey<Level>, LevelQueue> queues = new HashMap<>();
	private boolean paused;

	private static final class LevelQueue {
		final LongLinkedOpenHashSet ready = new LongLinkedOpenHashSet();
		final LongOpenHashSet waitingForNeighbours = new LongOpenHashSet();

		int size() {
			return ready.size() + waitingForNeighbours.size();
		}
	}

	public static RetrogenScheduler get() {
		return INSTANCE;
	}

	static ChunkDecision decide(RetrogenContext context, RetrogenTarget target, RetrogenPhase phase) {
		ChunkDecision decision = target.filter().test(context);
		if (decision != ChunkDecision.PROCEED) {
			return decision;
		}
		return RetrogenEvents.ALLOW_CHUNK.invoker().allowChunk(context, target, phase);
	}

	public boolean isPaused() {
		return paused;
	}

	public void setPaused(boolean paused) {
		this.paused = paused;
	}

	public int pendingChunks(ServerLevel level) {
		LevelQueue queue = queues.get(level.dimension());
		return queue == null ? 0 : queue.size();
	}

	void clear() {
		queues.clear();
	}

	void onChunkLoad(ServerLevel level, LevelChunk chunk) {
		if (!level.getServer().isSameThread()) {
			level.getServer().execute(() -> onChunkLoad(level, chunk));
			return;
		}
		ChunkPos pos = chunk.getPos();
		LevelQueue queue = queues.get(level.dimension());
		if (queue != null && !queue.waitingForNeighbours.isEmpty()) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					long neighbour = ChunkPos.pack(pos.x() + dx, pos.z() + dz);
					if (queue.waitingForNeighbours.remove(neighbour)) {
						queue.ready.add(neighbour);
					}
				}
			}
		}
		if (needsWork(level, chunk)) {
			queues.computeIfAbsent(level.dimension(), key -> new LevelQueue()).ready.add(pos.pack());
		}
	}

	void onChunkUnload(ServerLevel level, LevelChunk chunk) {
		LevelQueue queue = queues.get(level.dimension());
		if (queue != null) {
			long key = chunk.getPos().pack();
			queue.ready.remove(key);
			queue.waitingForNeighbours.remove(key);
		}
	}

	public boolean requestCheck(ServerLevel level, ChunkPos pos) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
		if (chunk == null) {
			return false;
		}
		if (needsWork(level, chunk)) {
			queues.computeIfAbsent(level.dimension(), key -> new LevelQueue()).ready.add(pos.pack());
		}
		return true;
	}

	void tick(ServerLevel level) {
		DejaVuConfig config = DejaVuConfig.get();
		LevelQueue queue = queues.get(level.dimension());
		if (paused || !config.enabled || queue == null || queue.ready.isEmpty()) {
			return;
		}
		ServerChunkCache chunks = level.getChunkSource();
		long deadline = System.nanoTime() + config.maxMillisPerTick * 1_000_000L;
		int processed = 0;
		while (!queue.ready.isEmpty() && processed < config.chunksPerTick && System.nanoTime() < deadline) {
			long key = queue.ready.removeFirstLong();
			ChunkPos pos = ChunkPos.unpack(key);
			LevelChunk chunk = chunks.getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			if (!neighboursLoaded(chunks, pos)) {
				queue.waitingForNeighbours.add(key);
				continue;
			}
			process(level, chunk);
			processed++;
		}
	}

	private static boolean neighboursLoaded(ServerChunkCache chunks, ChunkPos pos) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if ((dx != 0 || dz != 0) && chunks.getChunkNow(pos.x() + dx, pos.z() + dz) == null) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean needsWork(ServerLevel level, LevelChunk chunk) {
		if (!DejaVuConfig.get().enabled) {
			return false;
		}
		ResolvedTargets resolved = TargetRegistry.resolved(level.registryAccess());
		if (resolved.isEmpty()) {
			return false;
		}
		ChunkStamps stamps = ChunkStamps.of(chunk);
		for (ResolvedTargets.ResolvedFeature feature : resolved.features()) {
			if (feature.target().appliesTo(level.dimension()) && !stamps.isUpToDate(RetrogenPhase.FEATURES, feature.target())) {
				return true;
			}
		}
		if (!StructureRetrogen.structuresEnabled(level)) {
			return false;
		}
		for (ResolvedTargets.ResolvedStructure structure : resolved.structures()) {
			if (structure.target().appliesTo(level.dimension()) && !stamps.isUpToDate(RetrogenPhase.STRUCTURE_PIECES, structure.target())) {
				return true;
			}
		}
		return false;
	}

	private static void process(ServerLevel level, LevelChunk chunk) {
		ResolvedTargets resolved = TargetRegistry.resolved(level.registryAccess());
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		RetrogenContext context = new RetrogenContext(level, chunk, false);
		ChunkStamps stamps = ChunkStamps.of(chunk);
		ChunkStamps updated = stamps;

		for (ResolvedTargets.ResolvedFeature feature : resolved.features()) {
			RetrogenTarget target = feature.target();
			if (!target.appliesTo(level.dimension()) || updated.isUpToDate(RetrogenPhase.FEATURES, target)) {
				continue;
			}
			ChunkDecision decision = decide(context, target, RetrogenPhase.FEATURES);
			if (decision == ChunkDecision.DEFER) {
				continue;
			}
			if (decision == ChunkDecision.PROCEED && FeatureReplayer.chunkHasBiome(chunk, feature.target().biomes())) {
				FeatureReplayer.place(level, generator, chunk, feature);
				RetrogenEvents.APPLIED.invoker().onApplied(context, target, RetrogenPhase.FEATURES);
			}
			updated = updated.with(RetrogenPhase.FEATURES, target);
		}

		if (StructureRetrogen.structuresEnabled(level)) {
			for (ResolvedTargets.ResolvedStructure structure : resolved.structures()) {
				RetrogenTarget target = structure.target();
				if (!target.appliesTo(level.dimension()) || updated.isUpToDate(RetrogenPhase.STRUCTURE_PIECES, target)) {
					continue;
				}
				ChunkDecision decision = decide(context, target, RetrogenPhase.STRUCTURE_PIECES);
				if (decision == ChunkDecision.DEFER) {
					continue;
				}
				if (decision == ChunkDecision.PROCEED) {
					try {
						StructureRetrogen.placePieces(level, chunk, structure, resolved);
					} catch (RuntimeException e) {
						DejaVuThisChunkMod.LOGGER.error("Retrogen target {} failed to place structure pieces in chunk {}", target.id(), chunk.getPos(), e);
					}
					RetrogenEvents.APPLIED.invoker().onApplied(context, target, RetrogenPhase.STRUCTURE_PIECES);
				}
				updated = updated.with(RetrogenPhase.STRUCTURE_PIECES, target);
			}
		}

		if (updated != stamps) {
			ChunkStamps.update(chunk, updated);
		}
	}
}
