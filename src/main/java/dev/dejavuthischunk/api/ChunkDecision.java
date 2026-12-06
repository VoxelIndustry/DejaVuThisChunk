package dev.dejavuthischunk.api;

public enum ChunkDecision {
	PROCEED,
	/** Stamp the chunk as done without touching it; it will never be retried at this version. */
	SKIP,
	DEFER;

	public ChunkDecision and(ChunkDecision other) {
		return this.ordinal() >= other.ordinal() ? this : other;
	}
}
