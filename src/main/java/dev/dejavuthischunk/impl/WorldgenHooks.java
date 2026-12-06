package dev.dejavuthischunk.impl;

import dev.dejavuthischunk.api.ChunkDecision;
import dev.dejavuthischunk.api.RetrogenContext;
import dev.dejavuthischunk.api.RetrogenEvents;
import dev.dejavuthischunk.api.RetrogenPhase;
import dev.dejavuthischunk.api.RetrogenTarget;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.WorldGenContext;

/** Entry points for the chunk status pipeline mixin. Called on worldgen and chunk loading threads. */
public final class WorldgenHooks {
	private WorldgenHooks() {
	}

	public static void beforeStructureStartsAvailable(WorldGenContext context, ChunkAccess chunk, boolean generated) {
		StructureRetrogen.injectStarts(context.level(), context.generator(), chunk, generated);
	}

	/**
	 * Stamps a chunk that just ran biome decoration. Stamping here rather than on load keeps chunks that were
	 * saved half generated before the library was installed eligible for retrogen.
	 */
	public static void afterDecoration(WorldGenContext context, WorldGenRegion region, ChunkAccess chunk) {
		ServerLevel level = context.level();
		ResolvedTargets resolved = TargetRegistry.resolved(level.registryAccess());
		if (resolved.isEmpty()) {
			return;
		}
		ChunkStamps stamps = ChunkStamps.of(chunk);
		ChunkStamps updated = stamps;
		RetrogenContext retrogenContext = new RetrogenContext(level, chunk, true);

		for (ResolvedTargets.ResolvedFeature feature : resolved.features()) {
			RetrogenTarget target = feature.target();
			if (!target.appliesTo(level.dimension()) || updated.isUpToDate(RetrogenPhase.FEATURES, target)) {
				continue;
			}
			if (!target.coveredByWorldgen()) {
				ChunkDecision decision = RetrogenScheduler.decide(retrogenContext, target, RetrogenPhase.FEATURES);
				if (decision == ChunkDecision.DEFER) {
					continue;
				}
				if (decision == ChunkDecision.PROCEED && FeatureReplayer.chunkHasBiome(chunk, feature.target().biomes())) {
					FeatureReplayer.place(region, context.generator(), chunk, feature);
					RetrogenEvents.APPLIED.invoker().onApplied(retrogenContext, target, RetrogenPhase.FEATURES);
				}
			}
			updated = updated.with(RetrogenPhase.FEATURES, target);
		}

		// Vanilla decoration has just placed every start referenced by this chunk, including injected ones.
		if (StructureRetrogen.structuresEnabled(level)) {
			for (ResolvedTargets.ResolvedStructure structure : resolved.structures()) {
				if (structure.target().appliesTo(level.dimension())) {
					updated = updated.with(RetrogenPhase.STRUCTURE_PIECES, structure.target());
				}
			}
		}

		if (updated != stamps) {
			ChunkStamps.update(chunk, updated);
		}
	}
}
