package dev.dejavuthischunk.api;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Raising {@link #version()} makes every chunk stamped with a lower version eligible again. */
public abstract sealed class RetrogenTarget permits FeatureTarget, StructureTarget {
	private final Identifier id;
	private final int version;
	private final Set<ResourceKey<Level>> dimensions;
	private final ChunkFilter filter;
	private final boolean coveredByWorldgen;

	protected RetrogenTarget(Builder<?, ?> builder) {
		this.id = Objects.requireNonNull(builder.id, "id");
		if (builder.version < 1) {
			throw new IllegalArgumentException("Retrogen target " + id + " must have a version >= 1");
		}
		this.version = builder.version;
		this.dimensions = Set.copyOf(builder.dimensions);
		this.filter = builder.filter;
		this.coveredByWorldgen = builder.coveredByWorldgen;
	}

	public Identifier id() {
		return id;
	}

	public int version() {
		return version;
	}

	/** Empty means every dimension. */
	public Set<ResourceKey<Level>> dimensions() {
		return dimensions;
	}

	public boolean appliesTo(ResourceKey<Level> dimension) {
		return dimensions.isEmpty() || dimensions.contains(dimension);
	}

	public ChunkFilter filter() {
		return filter;
	}

	/** True: vanilla worldgen already produces it in new chunks, which are only stamped. False: the library places it there too. */
	public boolean coveredByWorldgen() {
		return coveredByWorldgen;
	}

	@Override
	public String toString() {
		return getClass().getSimpleName() + "[" + id + " v" + version + "]";
	}

	@SuppressWarnings("unchecked")
	public abstract static class Builder<T extends RetrogenTarget, B extends Builder<T, B>> {
		private final Identifier id;
		private int version = 1;
		private final HashSet<ResourceKey<Level>> dimensions = new HashSet<>();
		private ChunkFilter filter = ChunkFilter.ALWAYS;
		private boolean coveredByWorldgen = true;

		protected Builder(Identifier id) {
			this.id = Objects.requireNonNull(id, "id");
		}

		public B version(int version) {
			this.version = version;
			return (B) this;
		}

		@SafeVarargs
		public final B dimensions(ResourceKey<Level>... dimensions) {
			this.dimensions.addAll(Set.of(dimensions));
			return (B) this;
		}

		public B filter(ChunkFilter filter) {
			this.filter = this.filter.and(Objects.requireNonNull(filter, "filter"));
			return (B) this;
		}

		public B skipInhabitedChunks(long ticks) {
			return filter(ChunkFilter.skipInhabitedAbove(ticks));
		}

		public B coveredByWorldgen(boolean coveredByWorldgen) {
			this.coveredByWorldgen = coveredByWorldgen;
			return (B) this;
		}

		public abstract T build();
	}
}
