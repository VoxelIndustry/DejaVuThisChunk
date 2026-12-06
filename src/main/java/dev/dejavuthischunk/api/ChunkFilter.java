package dev.dejavuthischunk.api;

@FunctionalInterface
public interface ChunkFilter {
	ChunkFilter ALWAYS = context -> ChunkDecision.PROCEED;

	ChunkDecision test(RetrogenContext context);

	default ChunkFilter and(ChunkFilter other) {
		return context -> {
			ChunkDecision first = test(context);
			return first == ChunkDecision.PROCEED ? other.test(context) : first;
		};
	}

	static ChunkFilter skipInhabitedAbove(long inhabitedTicks) {
		return context -> context.chunk().getInhabitedTime() > inhabitedTicks ? ChunkDecision.SKIP : ChunkDecision.PROCEED;
	}
}
