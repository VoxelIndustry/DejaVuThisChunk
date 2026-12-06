package dev.dejavuthischunk.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/** Seeded like vanilla decoration: same result as a fresh chunk if the biome lists the feature at {@link #step()}. */
public final class FeatureTarget extends RetrogenTarget {
	private final List<ResourceKey<PlacedFeature>> features;
	private final GenerationStep.Decoration step;
	private final boolean biomeCheck;
	private final Predicate<Holder<Biome>> biomes;

	private FeatureTarget(Builder builder) {
		super(builder);
		if (builder.features.isEmpty()) {
			throw new IllegalArgumentException("Feature target " + id() + " has no features");
		}
		this.features = List.copyOf(builder.features);
		this.step = builder.step;
		this.biomeCheck = builder.biomeCheck;
		this.biomes = builder.biomes;
	}

	public static Builder builder(Identifier id) {
		return new Builder(id);
	}

	public List<ResourceKey<PlacedFeature>> features() {
		return features;
	}

	public GenerationStep.Decoration step() {
		return step;
	}

	/** False drops {@code minecraft:biome} placement modifiers instead of checking the biome's feature list. */
	public boolean biomeCheck() {
		return biomeCheck;
	}

	public Predicate<Holder<Biome>> biomes() {
		return biomes;
	}

	public static final class Builder extends RetrogenTarget.Builder<FeatureTarget, Builder> {
		private final List<ResourceKey<PlacedFeature>> features = new ArrayList<>();
		private GenerationStep.Decoration step = GenerationStep.Decoration.UNDERGROUND_ORES;
		private boolean biomeCheck = true;
		private Predicate<Holder<Biome>> biomes = biome -> true;

		private Builder(Identifier id) {
			super(id);
		}

		public Builder feature(ResourceKey<PlacedFeature> feature) {
			features.add(Objects.requireNonNull(feature, "feature"));
			return this;
		}

		public Builder feature(Identifier feature) {
			return feature(ResourceKey.create(Registries.PLACED_FEATURE, feature));
		}

		public Builder step(GenerationStep.Decoration step) {
			this.step = Objects.requireNonNull(step, "step");
			return this;
		}

		public Builder biomeCheck(boolean biomeCheck) {
			this.biomeCheck = biomeCheck;
			return this;
		}

		public Builder biomes(Predicate<Holder<Biome>> biomes) {
			this.biomes = Objects.requireNonNull(biomes, "biomes");
			return this;
		}

		public Builder biomes(TagKey<Biome> tag) {
			return biomes(biome -> biome.is(tag));
		}

		@Override
		public FeatureTarget build() {
			return new FeatureTarget(this);
		}
	}
}
