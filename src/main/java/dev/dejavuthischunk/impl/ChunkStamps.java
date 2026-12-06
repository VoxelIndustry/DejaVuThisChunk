package dev.dejavuthischunk.impl;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.dejavuthischunk.api.DejaVuThisChunk;
import dev.dejavuthischunk.api.RetrogenPhase;
import dev.dejavuthischunk.api.RetrogenTarget;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;

/** Immutable per-chunk ledger: for each phase, the version of every target applied to the chunk. */
public record ChunkStamps(Map<RetrogenPhase, Map<Identifier, Integer>> phases) {
	public static final ChunkStamps EMPTY = new ChunkStamps(Map.of());

	private static final Codec<Map<Identifier, Integer>> VERSIONS = Codec.unboundedMap(Identifier.CODEC, Codec.INT);
	public static final Codec<ChunkStamps> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		VERSIONS.optionalFieldOf("features", Map.of()).forGetter(stamps -> stamps.versions(RetrogenPhase.FEATURES)),
		VERSIONS.optionalFieldOf("structure_starts", Map.of()).forGetter(stamps -> stamps.versions(RetrogenPhase.STRUCTURE_STARTS)),
		VERSIONS.optionalFieldOf("structure_pieces", Map.of()).forGetter(stamps -> stamps.versions(RetrogenPhase.STRUCTURE_PIECES))
	).apply(instance, (features, starts, pieces) -> {
		EnumMap<RetrogenPhase, Map<Identifier, Integer>> phases = new EnumMap<>(RetrogenPhase.class);
		phases.put(RetrogenPhase.FEATURES, Map.copyOf(features));
		phases.put(RetrogenPhase.STRUCTURE_STARTS, Map.copyOf(starts));
		phases.put(RetrogenPhase.STRUCTURE_PIECES, Map.copyOf(pieces));
		return new ChunkStamps(phases);
	}));

	public static final AttachmentType<ChunkStamps> TYPE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(DejaVuThisChunk.MOD_ID, "stamps"),
		builder -> builder.persistent(CODEC)
	);

	public ChunkStamps {
		phases = Map.copyOf(phases);
	}

	public static void init() {
		// Forces class loading so the attachment type is registered before any chunk is deserialized.
	}

	public static ChunkStamps of(ChunkAccess chunk) {
		return unwrap(chunk).getAttachedOrElse(TYPE, EMPTY);
	}

	public static void update(ChunkAccess chunk, ChunkStamps stamps) {
		ChunkAccess target = unwrap(chunk);
		target.setAttached(TYPE, stamps);
		target.markUnsaved();
	}

	static ChunkAccess unwrap(ChunkAccess chunk) {
		return chunk instanceof ImposterProtoChunk imposter ? imposter.getWrapped() : chunk;
	}

	public Map<Identifier, Integer> versions(RetrogenPhase phase) {
		return phases.getOrDefault(phase, Map.of());
	}

	public OptionalInt version(RetrogenPhase phase, Identifier target) {
		Integer version = versions(phase).get(target);
		return version == null ? OptionalInt.empty() : OptionalInt.of(version);
	}

	public boolean isUpToDate(RetrogenPhase phase, RetrogenTarget target) {
		return versions(phase).getOrDefault(target.id(), 0) >= target.version();
	}

	public ChunkStamps with(RetrogenPhase phase, RetrogenTarget target) {
		EnumMap<RetrogenPhase, Map<Identifier, Integer>> copy = mutableCopy();
		Map<Identifier, Integer> versions = new HashMap<>(versions(phase));
		versions.put(target.id(), target.version());
		copy.put(phase, versions);
		return new ChunkStamps(copy);
	}

	public ChunkStamps without(Identifier target) {
		EnumMap<RetrogenPhase, Map<Identifier, Integer>> copy = mutableCopy();
		copy.replaceAll((phase, versions) -> {
			Map<Identifier, Integer> filtered = new HashMap<>(versions);
			filtered.remove(target);
			return filtered;
		});
		return new ChunkStamps(copy);
	}

	private EnumMap<RetrogenPhase, Map<Identifier, Integer>> mutableCopy() {
		EnumMap<RetrogenPhase, Map<Identifier, Integer>> copy = new EnumMap<>(RetrogenPhase.class);
		for (RetrogenPhase phase : RetrogenPhase.values()) {
			copy.put(phase, versions(phase));
		}
		return copy;
	}
}
