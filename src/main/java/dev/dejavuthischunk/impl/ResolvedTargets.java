package dev.dejavuthischunk.impl;

import dev.dejavuthischunk.api.FeatureTarget;
import dev.dejavuthischunk.api.RetrogenTarget;
import dev.dejavuthischunk.api.StructureTarget;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;

record ResolvedTargets(
	RegistryAccess registries,
	List<ResolvedFeature> features,
	List<ResolvedStructure> structures,
	Map<Structure, Integer> structureIndexInStep
) {
	record ResolvedFeature(FeatureTarget target, List<ResourceKey<PlacedFeature>> keys, List<PlacedFeature> placed, List<PlacedFeature> withoutBiomeFilter) {
	}

	record ResolvedStructure(StructureTarget target, Holder<StructureSet> set) {
	}

	boolean isEmpty() {
		return features.isEmpty() && structures.isEmpty();
	}

	static ResolvedTargets resolve(RegistryAccess registries, List<RetrogenTarget> targets, DejaVuConfig config) {
		Registry<PlacedFeature> placedFeatures = registries.lookupOrThrow(Registries.PLACED_FEATURE);
		Registry<StructureSet> structureSets = registries.lookupOrThrow(Registries.STRUCTURE_SET);
		List<ResolvedFeature> features = new ArrayList<>();
		List<ResolvedStructure> structures = new ArrayList<>();

		for (RetrogenTarget target : targets) {
			if (config.disabledTargets.contains(target.id().toString())) {
				DejaVuThisChunkMod.LOGGER.info("Retrogen target {} is disabled in the config", target.id());
				continue;
			}
			switch (target) {
				case FeatureTarget feature -> resolveFeature(feature, placedFeatures).ifPresent(features::add);
				case StructureTarget structure -> structureSets.get(structure.structureSet()).ifPresentOrElse(
					set -> structures.add(new ResolvedStructure(structure, set)),
					() -> DejaVuThisChunkMod.LOGGER.warn("Retrogen target {} is inactive: unknown structure set {}", structure.id(), structure.structureSet().identifier())
				);
			}
		}
		features.sort(Comparator.comparingInt(feature -> feature.target().step().ordinal()));
		DejaVuThisChunkMod.LOGGER.info("Retrogen active with {} feature target(s) and {} structure target(s)", features.size(), structures.size());
		return new ResolvedTargets(registries, List.copyOf(features), List.copyOf(structures), indexStructures(registries));
	}

	private static Optional<ResolvedFeature> resolveFeature(FeatureTarget target, Registry<PlacedFeature> registry) {
		List<ResourceKey<PlacedFeature>> keys = new ArrayList<>();
		List<PlacedFeature> placed = new ArrayList<>();
		List<PlacedFeature> withoutBiomeFilter = new ArrayList<>();
		for (ResourceKey<PlacedFeature> key : target.features()) {
			Optional<Holder.Reference<PlacedFeature>> holder = registry.get(key);
			if (holder.isEmpty()) {
				DejaVuThisChunkMod.LOGGER.warn("Retrogen target {} references unknown placed feature {}; it is ignored", target.id(), key.identifier());
				continue;
			}
			PlacedFeature feature = holder.get().value();
			keys.add(key);
			placed.add(feature);
			withoutBiomeFilter.add(new PlacedFeature(feature.feature(), feature.placement().stream().filter(modifier -> !(modifier instanceof BiomeFilter)).toList()));
		}
		if (placed.isEmpty()) {
			DejaVuThisChunkMod.LOGGER.warn("Retrogen target {} is inactive: none of its features exist", target.id());
			return Optional.empty();
		}
		return Optional.of(new ResolvedFeature(target, List.copyOf(keys), List.copyOf(placed), List.copyOf(withoutBiomeFilter)));
	}

	/** Mirrors the per-step structure ordering of ChunkGenerator#applyBiomeDecoration, which seeds placement. */
	private static Map<Structure, Integer> indexStructures(RegistryAccess registries) {
		Map<Structure, Integer> indices = new IdentityHashMap<>();
		int[] nextIndexPerStep = new int[64];
		registries.lookupOrThrow(Registries.STRUCTURE).stream().forEach(structure -> {
			int step = structure.step().ordinal();
			indices.put(structure, nextIndexPerStep[step]++);
		});
		return Collections.unmodifiableMap(indices);
	}
}
