package dev.dejavuthischunk.api;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;

/** Server thread, except for phase STRUCTURE_STARTS, STRUCTURE_START_ADDED, and when {@link RetrogenContext#duringGeneration()}. */
public final class RetrogenEvents {
	/** Most restrictive answer wins: DEFER over SKIP over PROCEED. */
	public static final Event<AllowChunk> ALLOW_CHUNK = EventFactory.createArrayBacked(AllowChunk.class, listeners -> (context, target, phase) -> {
		ChunkDecision decision = ChunkDecision.PROCEED;
		for (AllowChunk listener : listeners) {
			decision = decision.and(listener.allowChunk(context, target, phase));
		}
		return decision;
	});

	public static final Event<Applied> APPLIED = EventFactory.createArrayBacked(Applied.class, listeners -> (context, target, phase) -> {
		for (Applied listener : listeners) {
			listener.onApplied(context, target, phase);
		}
	});

	public static final Event<StructureStartAdded> STRUCTURE_START_ADDED = EventFactory.createArrayBacked(StructureStartAdded.class, listeners -> context -> {
		for (StructureStartAdded listener : listeners) {
			listener.onStructureStartAdded(context);
		}
	});

	private RetrogenEvents() {
	}

	@FunctionalInterface
	public interface AllowChunk {
		ChunkDecision allowChunk(RetrogenContext context, RetrogenTarget target, RetrogenPhase phase);
	}

	@FunctionalInterface
	public interface Applied {
		void onApplied(RetrogenContext context, RetrogenTarget target, RetrogenPhase phase);
	}

	@FunctionalInterface
	public interface StructureStartAdded {
		void onStructureStartAdded(StructureStartContext context);
	}
}
