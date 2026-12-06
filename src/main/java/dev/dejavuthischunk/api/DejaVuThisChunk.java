package dev.dejavuthischunk.api;

import dev.dejavuthischunk.impl.ChunkStamps;
import dev.dejavuthischunk.impl.RetrogenScheduler;
import dev.dejavuthischunk.impl.TargetRegistry;
import java.util.Collection;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;

public final class DejaVuThisChunk {
	public static final String MOD_ID = "dejavuthischunk";
	public static final String ENTRYPOINT = MOD_ID;

	private DejaVuThisChunk() {
	}

	/** @throws IllegalStateException once a server has started (register during mod init) or if the id is taken */
	public static <T extends RetrogenTarget> T register(T target) {
		return TargetRegistry.register(target);
	}

	public static Collection<RetrogenTarget> targets() {
		return TargetRegistry.all();
	}

	public static Optional<RetrogenTarget> target(Identifier id) {
		return Optional.ofNullable(TargetRegistry.get(id));
	}

	public static OptionalInt appliedVersion(ChunkAccess chunk, Identifier target, RetrogenPhase phase) {
		return ChunkStamps.of(chunk).version(phase, target);
	}

	public static boolean isUpToDate(ChunkAccess chunk, RetrogenTarget target, RetrogenPhase phase) {
		return ChunkStamps.of(chunk).isUpToDate(phase, target);
	}

	public static void clearStamps(ChunkAccess chunk, Identifier target) {
		ChunkStamps.update(chunk, ChunkStamps.of(chunk).without(target));
	}

	/** Server thread only. Returns false if the chunk is not loaded. */
	public static boolean requestCheck(ServerLevel level, ChunkPos pos) {
		return RetrogenScheduler.get().requestCheck(level, pos);
	}

	public static int pendingChunks(ServerLevel level) {
		return RetrogenScheduler.get().pendingChunks(level);
	}
}
