package dev.dejavuthischunk.api;

import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/** Old chunks get no terrain blending around structures; prefer underground ones or use {@link #anchor()}. */
public final class StructureTarget extends RetrogenTarget {
	private final ResourceKey<StructureSet> structureSet;
	private final StructureAnchor anchor;
	private final Predicate<StructureStartContext> startFilter;

	private StructureTarget(Builder builder) {
		super(builder);
		this.structureSet = Objects.requireNonNull(builder.structureSet, "structureSet");
		this.anchor = builder.anchor;
		this.startFilter = builder.startFilter;
	}

	public static Builder builder(Identifier id) {
		return new Builder(id);
	}

	public ResourceKey<StructureSet> structureSet() {
		return structureSet;
	}

	/** Applied only to starts computed for chunks that already had terrain. */
	public StructureAnchor anchor() {
		return anchor;
	}

	public Predicate<StructureStartContext> startFilter() {
		return startFilter;
	}

	public static final class Builder extends RetrogenTarget.Builder<StructureTarget, Builder> {
		private ResourceKey<StructureSet> structureSet;
		private StructureAnchor anchor = StructureAnchor.NONE;
		private Predicate<StructureStartContext> startFilter = context -> true;

		private Builder(Identifier id) {
			super(id);
		}

		public Builder structureSet(ResourceKey<StructureSet> structureSet) {
			this.structureSet = Objects.requireNonNull(structureSet, "structureSet");
			return this;
		}

		public Builder structureSet(Identifier structureSet) {
			return structureSet(ResourceKey.create(Registries.STRUCTURE_SET, structureSet));
		}

		public Builder anchor(StructureAnchor anchor) {
			this.anchor = Objects.requireNonNull(anchor, "anchor");
			return this;
		}

		public Builder startFilter(Predicate<StructureStartContext> startFilter) {
			this.startFilter = this.startFilter.and(Objects.requireNonNull(startFilter, "startFilter"));
			return this;
		}

		@Override
		public StructureTarget build() {
			return new StructureTarget(this);
		}
	}
}
