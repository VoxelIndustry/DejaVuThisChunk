package dev.dejavuthischunk.impl;

import dev.dejavuthischunk.mixin.ChunkGeneratorAccessor;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

final class FeatureReplayer {
	private static final int UNLISTED_FEATURE_INDEX_BASE = 1 << 16;

	private FeatureReplayer() {
	}

	static boolean chunkHasBiome(ChunkAccess chunk, Predicate<Holder<Biome>> predicate) {
		boolean[] found = {false};
		for (LevelChunkSection section : chunk.getSections()) {
			section.getBiomes().getAll(biome -> {
				if (!found[0] && predicate.test(biome)) {
					found[0] = true;
				}
			});
			if (found[0]) {
				return true;
			}
		}
		return false;
	}

	/** {@code level} is a WorldGenRegion during generation and the ServerLevel during retrogen. */
	static void place(WorldGenLevel level, ChunkGenerator generator, ChunkAccess chunk, ResolvedTargets.ResolvedFeature resolved) {
		BlockPos origin = SectionPos.of(chunk.getPos(), level.getMinSectionY()).origin();
		WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
		long decorationSeed = random.setDecorationSeed(level.getSeed(), origin.getX(), origin.getZ());
		int stepIndex = resolved.target().step().ordinal();
		List<FeatureSorter.StepFeatureData> steps = ((ChunkGeneratorAccessor) generator).dejavuthischunk$featuresPerStep().get();
		FeatureSorter.StepFeatureData stepData = stepIndex < steps.size() ? steps.get(stepIndex) : null;
		FeaturePlacer placer = new FeaturePlacer(level, generator);

		for (int i = 0; i < resolved.placed().size(); i++) {
			PlacedFeature feature = resolved.placed().get(i);
			random.setFeatureSeed(decorationSeed, featureIndex(stepData, feature, resolved, i), stepIndex);
			try {
				if (resolved.target().biomeCheck()) {
					placer.placeWithBiomeCheck(feature, random, origin);
				} else {
					placer.place(resolved.withoutBiomeFilter().get(i), random, origin);
				}
			} catch (RuntimeException e) {
				DejaVuThisChunkMod.LOGGER.error("Retrogen target {} failed to place {} in chunk {}", resolved.target().id(), resolved.keys().get(i).identifier(), chunk.getPos(), e);
			}
		}
	}

	/** Vanilla seeds each feature with its index in the step; features no biome lists get a stable fallback. */
	private static int featureIndex(FeatureSorter.StepFeatureData stepData, PlacedFeature feature, ResolvedTargets.ResolvedFeature resolved, int position) {
		int index = stepData == null ? -1 : stepData.indexMapping().applyAsInt(feature);
		if (index >= 0) {
			return index;
		}
		return UNLISTED_FEATURE_INDEX_BASE + Math.floorMod(resolved.keys().get(position).identifier().hashCode(), UNLISTED_FEATURE_INDEX_BASE);
	}
}
