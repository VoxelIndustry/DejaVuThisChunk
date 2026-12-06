package dev.dejavuthischunk.gametest;

import dev.dejavuthischunk.api.DejaVuThisChunkEntrypoint;
import dev.dejavuthischunk.api.FeatureTarget;
import dev.dejavuthischunk.api.RetrogenEvents;
import dev.dejavuthischunk.api.RetrogenRegistrar;
import dev.dejavuthischunk.api.StructureAnchor;
import dev.dejavuthischunk.api.StructureTarget;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.GenerationStep;

public final class TestTargets implements DejaVuThisChunkEntrypoint {
	static final AtomicInteger GENERATION_PLACEMENTS = new AtomicInteger();
	static final AtomicInteger RETROGEN_PLACEMENTS = new AtomicInteger();

	static FeatureTarget covered;
	static FeatureTarget placedByLibrary;
	static StructureTarget structure;

	@Override
	public void registerRetrogenTargets(RetrogenRegistrar registrar) {
		covered = registrar.register(FeatureTarget.builder(id("covered_ore"))
			.feature(Identifier.withDefaultNamespace("ore_diamond"))
			.step(GenerationStep.Decoration.UNDERGROUND_ORES)
			.build());
		placedByLibrary = registrar.register(FeatureTarget.builder(id("library_ore"))
			.feature(Identifier.withDefaultNamespace("ore_emerald"))
			.biomeCheck(false)
			.coveredByWorldgen(false)
			.version(2)
			.build());
		structure = registrar.register(StructureTarget.builder(id("pyramids"))
			.structureSet(Identifier.withDefaultNamespace("desert_pyramids"))
			.anchor(StructureAnchor.surface())
			.build());

		RetrogenEvents.APPLIED.register((context, target, phase) -> {
			if (target == placedByLibrary && context.duringGeneration()) {
				GENERATION_PLACEMENTS.incrementAndGet();
			} else if (target == covered && !context.duringGeneration()) {
				RETROGEN_PLACEMENTS.incrementAndGet();
			}
		});
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("dejavuthischunk_gametest", path);
	}
}
