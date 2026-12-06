package dev.dejavuthischunk.impl;

import dev.dejavuthischunk.api.ChunkDecision;
import dev.dejavuthischunk.api.RetrogenContext;
import dev.dejavuthischunk.api.RetrogenEvents;
import dev.dejavuthischunk.api.RetrogenPhase;
import dev.dejavuthischunk.api.StructureStartContext;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

final class StructureRetrogen {
	/** ChunkGenerator#createReferences only looks this far for starts, so no start can reach further. */
	private static final int REFERENCE_RANGE = 8;

	private StructureRetrogen() {
	}

	static boolean structuresEnabled(ServerLevel level) {
		return level.getServer().getWorldGenSettings().options().generateStructures();
	}

	/**
	 * Phase {@link RetrogenPhase#STRUCTURE_STARTS}. Called for every chunk entering the STRUCTURE_STARTS
	 * step, generated or read from disk, before the level indexes its starts. Runs off the server thread.
	 */
	static void injectStarts(ServerLevel level, ChunkGenerator generator, ChunkAccess rawChunk, boolean generated) {
		ResolvedTargets resolved = TargetRegistry.resolved(level.registryAccess());
		if (resolved.structures().isEmpty() || !structuresEnabled(level)) {
			return;
		}
		ChunkAccess chunk = ChunkStamps.unwrap(rawChunk);
		ChunkStamps stamps = ChunkStamps.of(chunk);
		ChunkStamps updated = stamps;
		RetrogenContext context = new RetrogenContext(level, chunk, generated);

		for (ResolvedTargets.ResolvedStructure structure : resolved.structures()) {
			if (!structure.target().appliesTo(level.dimension()) || updated.isUpToDate(RetrogenPhase.STRUCTURE_STARTS, structure.target())) {
				continue;
			}
			if (generated && structure.target().coveredByWorldgen()) {
				updated = updated.with(RetrogenPhase.STRUCTURE_STARTS, structure.target());
				continue;
			}
			ChunkDecision decision = RetrogenScheduler.decide(context, structure.target(), RetrogenPhase.STRUCTURE_STARTS);
			if (decision == ChunkDecision.DEFER) {
				continue;
			}
			if (decision == ChunkDecision.PROCEED) {
				try {
					tryCreateStart(level, generator, chunk, structure, generated);
				} catch (RuntimeException e) {
					DejaVuThisChunkMod.LOGGER.error("Retrogen target {} failed to compute a structure start in chunk {}", structure.target().id(), chunk.getPos(), e);
				}
				RetrogenEvents.APPLIED.invoker().onApplied(context, structure.target(), RetrogenPhase.STRUCTURE_STARTS);
			}
			updated = updated.with(RetrogenPhase.STRUCTURE_STARTS, structure.target());
		}
		if (updated != stamps) {
			ChunkStamps.update(chunk, updated);
		}
	}

	/** Same selection as ChunkGenerator#createStructures, restricted to one structure set. */
	private static void tryCreateStart(ServerLevel level, ChunkGenerator generator, ChunkAccess chunk, ResolvedTargets.ResolvedStructure resolved, boolean generated) {
		StructureSet set = resolved.set().value();
		for (StructureSet.StructureSelectionEntry entry : set.structures()) {
			StructureStart existing = chunk.getStartForStructure(entry.structure().value());
			if (existing != null && existing.isValid()) {
				return;
			}
		}
		ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
		ChunkPos pos = chunk.getPos();
		if (!state.possibleStructureSets().contains(resolved.set()) || !set.placement().isStructureChunk(state, pos.x(), pos.z())) {
			return;
		}
		RandomState randomState = state.randomState();
		Climate.Sampler sampler = randomState.createClimateSampler(SamplerContext.builder().enableCaches().build());
		List<StructureSet.StructureSelectionEntry> options = new ArrayList<>(set.structures());
		if (options.size() == 1) {
			tryGenerate(level, generator, chunk, resolved, options.getFirst(), state, sampler, generated);
			return;
		}
		WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
		random.setLargeFeatureSeed(state.getLevelSeed(), pos.x(), pos.z());
		int total = options.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
		while (!options.isEmpty()) {
			int choice = random.nextInt(total);
			int index = 0;
			for (StructureSet.StructureSelectionEntry option : options) {
				choice -= option.weight();
				if (choice < 0) {
					break;
				}
				index++;
			}
			StructureSet.StructureSelectionEntry selected = options.get(index);
			if (tryGenerate(level, generator, chunk, resolved, selected, state, sampler, generated)) {
				return;
			}
			options.remove(index);
			total -= selected.weight();
		}
	}

	private static boolean tryGenerate(
		ServerLevel level, ChunkGenerator generator, ChunkAccess chunk, ResolvedTargets.ResolvedStructure resolved,
		StructureSet.StructureSelectionEntry entry, ChunkGeneratorStructureState state, Climate.Sampler sampler, boolean generated
	) {
		Structure structure = entry.structure().value();
		StructureStart existing = chunk.getStartForStructure(structure);
		int references = existing != null ? existing.getReferences() : 0;
		StructureStart start = structure.generate(
			entry.structure(), level.dimension(), level.registryAccess(), generator, generator.getBiomeSource(), sampler,
			state.randomState(), level.getStructureTemplateManager(), state.getLevelSeed(), chunk.getPos(), references,
			chunk, structure.biomes()::contains
		);
		if (!start.isValid()) {
			return false;
		}
		boolean hasTerrain = !generated && chunk.getPersistedStatus().isOrAfter(ChunkStatus.FEATURES);
		if (hasTerrain) {
			StructureStartContext anchorContext = new StructureStartContext(level, chunk, generator, state.randomState(), resolved.target(), start);
			int offset = resolved.target().anchor().verticalOffset(anchorContext);
			if (offset != 0) {
				start = moved(start, structure, chunk.getPos(), references, offset);
			}
		}
		StructureStartContext context = new StructureStartContext(level, chunk, generator, state.randomState(), resolved.target(), start);
		if (!resolved.target().startFilter().test(context)) {
			return true;
		}
		chunk.setStartForStructure(structure, start);
		chunk.markUnsaved();
		RetrogenEvents.STRUCTURE_START_ADDED.invoker().onStructureStartAdded(context);
		return true;
	}

	private static StructureStart moved(StructureStart start, Structure structure, ChunkPos pos, int references, int offset) {
		List<StructurePiece> pieces = start.getPieces();
		for (StructurePiece piece : pieces) {
			piece.move(0, offset, 0);
		}
		// A fresh instance: StructureStart caches its bounding box the first time it is asked for it.
		return new StructureStart(structure, pos, references, new PiecesContainer(pieces));
	}

	/**
	 * Phase {@link RetrogenPhase#STRUCTURE_PIECES}, server thread. A chunk that already references a start was
	 * decorated with it by vanilla, so a reference is added and pieces placed only where none existed;
	 * this makes the phase safe to repeat.
	 */
	static void placePieces(ServerLevel level, LevelChunk chunk, ResolvedTargets.ResolvedStructure resolved, ResolvedTargets targets) {
		ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
		if (!state.possibleStructureSets().contains(resolved.set())) {
			return;
		}
		StructurePlacement placement = resolved.set().value().placement();
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		ChunkPos pos = chunk.getPos();
		BoundingBox writableArea = writableArea(chunk);

		for (int sourceX = pos.x() - REFERENCE_RANGE; sourceX <= pos.x() + REFERENCE_RANGE; sourceX++) {
			for (int sourceZ = pos.z() - REFERENCE_RANGE; sourceZ <= pos.z() + REFERENCE_RANGE; sourceZ++) {
				if (!placement.isStructureChunk(state, sourceX, sourceZ)) {
					continue;
				}
				ChunkAccess source = sourceX == pos.x() && sourceZ == pos.z()
					? chunk
					: level.getChunkSource().getChunk(sourceX, sourceZ, ChunkStatus.STRUCTURE_STARTS, true);
				if (source == null) {
					continue;
				}
				long sourceKey = ChunkPos.pack(sourceX, sourceZ);
				for (StructureSet.StructureSelectionEntry entry : resolved.set().value().structures()) {
					Structure structure = entry.structure().value();
					StructureStart start = source.getStartForStructure(structure);
					if (start == null || !start.isValid()
						|| !start.getBoundingBox().intersects(pos.getMinBlockX(), pos.getMinBlockZ(), pos.getMaxBlockX(), pos.getMaxBlockZ())
						|| chunk.getReferencesForStructure(structure).contains(sourceKey)) {
						continue;
					}
					chunk.addReferenceForStructure(structure, sourceKey);
					start.placeInChunk(level, level.structureManager(), generator, structureRandom(level, pos, structure, targets), writableArea, pos);
					chunk.markUnsaved();
				}
			}
		}
	}

	/** Same seed ChunkGenerator#applyBiomeDecoration would use for this structure in this chunk. */
	private static WorldgenRandom structureRandom(ServerLevel level, ChunkPos pos, Structure structure, ResolvedTargets targets) {
		BlockPos origin = SectionPos.of(pos, level.getMinSectionY()).origin();
		WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
		long decorationSeed = random.setDecorationSeed(level.getSeed(), origin.getX(), origin.getZ());
		random.setFeatureSeed(decorationSeed, targets.structureIndexInStep().getOrDefault(structure, 0), structure.step().ordinal());
		return random;
	}

	private static BoundingBox writableArea(ChunkAccess chunk) {
		ChunkPos pos = chunk.getPos();
		LevelHeightAccessor height = chunk.getHeightAccessorForGeneration();
		return new BoundingBox(pos.getMinBlockX(), height.getMinY() + 1, pos.getMinBlockZ(), pos.getMaxBlockX(), height.getMaxY(), pos.getMaxBlockZ());
	}
}
