# DejaVuThisChunk — integration guide for coding agents

This document is written for an AI coding agent (or a developer) who has to make an **existing Fabric mod's
world generation retrogen-capable** with DejaVuThisChunk. Read it fully before editing anything. It is
self-contained: you should not need to read the library's source.

**Goal of the integration:** every feature and structure the mod adds to world generation also appears in
chunks that were generated before the mod (or a new version of it) was installed.

**Out of scope:** reshaping terrain, changing biomes, carvers, noise settings, surface rules, new dimensions,
custom chunk generators. These cannot be retrogenned with this library — report them to the user instead of
trying to work around it.

---

## 0. Hard facts (do not guess these)

| Item | Value |
|---|---|
| Minecraft | `26.3` (unobfuscated, **Mojang names**: `Identifier`, `ResourceKey`, `ServerLevel`, `ChunkAccess`, ...) |
| Fabric Loader | `>=0.20.1` |
| Fabric API | `0.168.0+26.3` or newer 26.3 build |
| Java | 25 |
| Loom | non-remapping `net.fabricmc.fabric-loom` 1.19.x — use `implementation` / `compileOnly`, **never** `modImplementation` |
| Maven coordinates | `dev.dejavuthischunk:dejavuthischunk:0.1.0` |
| Mod id | `dejavuthischunk` |
| Entrypoint key | `dejavuthischunk` → interface `dev.dejavuthischunk.api.DejaVuThisChunkEntrypoint` |
| Public API package | `dev.dejavuthischunk.api` — **only** use this package. Never import `dev.dejavuthischunk.impl` or `dev.dejavuthischunk.mixin`. |

The library is not on a public Maven yet. Unless the user gives you a repository, tell them to run
`./gradlew publishToMavenLocal` in the DejaVuThisChunk checkout and add `mavenLocal()` to the consumer's
repositories.

---

## 1. Inventory the mod's world generation

Find every place the mod adds content to world generation. Search the consumer repo for:

| Search for | What it means |
|---|---|
| `BiomeModifications.addFeature(` / `BiomeModifications.create(` | Placed features added to biomes (Fabric Biome API). Note the `GenerationStep.Decoration` argument and the `ResourceKey<PlacedFeature>`. |
| `data/<ns>/worldgen/placed_feature/*.json` | Placed features. The file path gives the id: `data/mymod/worldgen/placed_feature/ore_tin.json` → `mymod:ore_tin`. |
| `data/<ns>/worldgen/biome/*.json` (`"features"` arrays) | Features listed directly in a biome. The index of the inner array is the decoration step (0 = `RAW_GENERATION` ... 10 = `TOP_LAYER_MODIFICATION`). |
| `data/<ns>/worldgen/structure_set/*.json` | Structure sets → structure retrogen. The id is the set id, not the structure id. |
| `data/<ns>/worldgen/structure/*.json`, `Registries.STRUCTURE`, `StructureType` | Structures. Find which structure set references each one. |
| Datagen providers (`FabricDynamicRegistryProvider`, `bootstrap(BootstrapContext<PlacedFeature>)`, `...<StructureSet>`) | Same as the JSON above, generated in code. |
| Mixins into `ChunkGenerator`, `NoiseBasedChunkGenerator`, `ChunkStatusTasks` | Custom generation logic. Usually **not** retrogennable; report it. |

Write the inventory down as a table before coding:

| Content | Kind | Registry id | Step | Added via | Dimension | Surface or underground |
|---|---|---|---|---|---|---|
| Tin ore | placed feature | `mymod:ore_tin` | `UNDERGROUND_ORES` | BiomeModifications | overworld | underground |
| Crypt | structure set | `mymod:crypts` | — | datapack | overworld | underground |

## 2. Map each row to a target

### 2.1 Placed features → `FeatureTarget`

One `FeatureTarget` per **group of features that should be versioned together** (usually one per logical
feature, or one per "release" of a batch of ores).

Rules:

1. **`step` must equal the decoration step the feature is registered at** (the `BiomeModifications`
   argument, or the biome JSON array index). The library seeds placement exactly like vanilla using the
   feature's index in that step; a wrong step gives different, non-vanilla results.
2. **`coveredByWorldgen`**
   - `true` (default) when the feature is already added to biomes (BiomeModifications / biome JSON). New
     chunks get it from vanilla and are only stamped.
   - `false` only when the mod deliberately does **not** add the feature to biomes and wants the library to
     place it in both old and new chunks.
3. **`biomeCheck`**
   - `true` (default): any `minecraft:biome` placement modifier passes only in biomes whose generation
     settings list the feature. Correct whenever the feature is added to biomes.
   - `false`: `minecraft:biome` modifiers are removed before placement. **Required** when the feature is not
     listed in any biome (typically together with `coveredByWorldgen(false)`), otherwise it never places.
     Restrict where it goes with `.biomes(TagKey<Biome>)` or `.biomes(Predicate<Holder<Biome>>)` and
     `.dimensions(...)`.
4. Restrict with `.dimensions(Level.OVERWORLD)` (etc.) when the feature only belongs in some dimensions.
5. For **surface** features (trees, plants, rocks, lakes), add `.skipInhabitedChunks(ticks)` so player bases
   are left alone. `getInhabitedTime()` counts ticks; 20 ticks = 1 second. A sensible default is
   `20 * 60 * 30` (30 minutes). Underground ores usually don't need it.

### 2.2 Structure sets → `StructureTarget`

One `StructureTarget` per **structure set** the mod adds.

Rules:

1. Pass the **structure set** id to `.structureSet(...)`, never the structure id.
2. `coveredByWorldgen` stays `true` (default) for datapack/datagen structure sets: vanilla already generates
   every registered structure set in new chunks.
3. Choose the anchor:

   | Structure | Anchor |
   |---|---|
   | Underground, buried, or fully self-contained (dungeons, crypts, vaults) | `StructureAnchor.NONE` (default) |
   | Sits on land (towers, houses, ruins) | `StructureAnchor.surface()` |
   | Sits on the water surface | `StructureAnchor.surface(Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.WORLD_SURFACE)` |
   | Anything else | implement `StructureAnchor` yourself (return a Y offset) |

   The anchor only applies to starts computed for chunks that already had terrain. Old terrain is **never**
   reshaped or blended around a structure; warn the user that surface structures in old chunks may look less
   natural than in new chunks.
4. Optional `.startFilter(context -> ...)` to veto a start before it is saved (for example reject starts whose
   origin chunk is inhabited, or whose real stored biome is wrong). Returning `false` discards that start
   permanently.
5. A structure must fit within **8 chunks** of its start chunk in every direction (vanilla's reference
   range). This is already required by vanilla; flag any structure that might exceed it.

### 2.3 Ids and versions

- Target ids are global across all mods: always use the consumer mod's namespace, e.g.
  `Identifier.fromNamespaceAndPath("mymod", "tin_ore")`.
- Start at `version(1)` (the default). Never decrease a version and never reuse an id for different content.
- Raising a **feature** target's version re-runs it in every chunk stamped with a lower version, including
  chunks where it already ran — ores get placed a second time. Only bump when that is intended (for example
  the feature changed substantially). Add a new target id instead when adding new features later.
- Raising a **structure** target's version is safe: pieces are only placed where a chunk does not yet
  reference the start.

## 3. Write the integration

### 3.1 Gradle (consumer `build.gradle`)

Soft dependency (recommended — the mod works without DejaVuThisChunk installed):

```groovy
repositories {
    mavenLocal() // or the repository the user provides
}

dependencies {
    compileOnly "dev.dejavuthischunk:dejavuthischunk:0.1.0"
    // To test in the dev environment, also put it on the runtime classpath:
    runtimeOnly "dev.dejavuthischunk:dejavuthischunk:0.1.0"
}
```

Hard dependency: use `implementation` instead of `compileOnly` + `runtimeOnly`, and add
`"dejavuthischunk": "*"` to `depends` below.

### 3.2 `fabric.mod.json`

```json
{
  "entrypoints": {
    "dejavuthischunk": ["com.example.mymod.compat.MyModRetrogen"]
  },
  "suggests": {
    "dejavuthischunk": "*"
  }
}
```

Merge into the existing file; do not replace other entrypoints. The `dejavuthischunk` entrypoint is only
loaded by DejaVuThisChunk, so referencing API classes there is safe with a `compileOnly` dependency.
**Never** reference `dev.dejavuthischunk.*` classes from the mod's `main` entrypoint or any always-loaded class
when the dependency is soft — that crashes with `NoClassDefFoundError` when the library is absent.

### 3.3 Entrypoint class

Put it in its own compat package (e.g. `com.example.mymod.compat`).

```java
package com.example.mymod.compat;

import dev.dejavuthischunk.api.DejaVuThisChunkEntrypoint;
import dev.dejavuthischunk.api.FeatureTarget;
import dev.dejavuthischunk.api.RetrogenRegistrar;
import dev.dejavuthischunk.api.StructureAnchor;
import dev.dejavuthischunk.api.StructureTarget;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.GenerationStep;

public final class MyModRetrogen implements DejaVuThisChunkEntrypoint {
    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("mymod", path);
    }

    @Override
    public void registerRetrogenTargets(RetrogenRegistrar registrar) {
        registrar.register(FeatureTarget.builder(id("tin_ore"))
            .feature(id("ore_tin"))
            .feature(id("ore_tin_buried"))
            .step(GenerationStep.Decoration.UNDERGROUND_ORES)
            .dimensions(Level.OVERWORLD)
            .build());

        registrar.register(FeatureTarget.builder(id("berry_patches"))
            .feature(id("patch_berries"))
            .step(GenerationStep.Decoration.VEGETAL_DECORATION)
            .skipInhabitedChunks(20 * 60 * 30)
            .build());

        registrar.register(StructureTarget.builder(id("crypts"))
            .structureSet(id("crypts"))
            .build());

        registrar.register(StructureTarget.builder(id("watchtowers"))
            .structureSet(id("watchtowers"))
            .anchor(StructureAnchor.surface())
            .skipInhabitedChunks(20 * 60 * 30)
            .build());
    }
}
```

If the mod already keeps its `ResourceKey<PlacedFeature>` / `ResourceKey<StructureSet>` constants, pass
those (`.feature(MyFeatures.ORE_TIN)`, `.structureSet(MyStructureSets.CRYPTS)`) instead of re-typing ids, so
the two can never drift apart.

With a hard dependency you may instead call `DejaVuThisChunk.register(target)` from the mod's
`ModInitializer.onInitialize()`. Either way, registration must finish before the server starts; later calls
throw `IllegalStateException`.

## 4. Optional hooks

Use only when the mod has a real need.

```java
// Veto or postpone any target in some chunks (claims, protected areas...).
RetrogenEvents.ALLOW_CHUNK.register((context, target, phase) ->
    isProtected(context.level(), context.chunk().getPos()) ? ChunkDecision.SKIP : ChunkDecision.PROCEED);

// React after a target ran in a chunk.
RetrogenEvents.APPLIED.register((context, target, phase) -> { /* ... */ });

// React after a structure start was written into an old chunk.
RetrogenEvents.STRUCTURE_START_ADDED.register(context -> { /* context.start(), context.chunk() */ });
```

`ChunkDecision`: `PROCEED` runs, `SKIP` marks the chunk done without running (never retried at this version),
`DEFER` leaves it unmarked so it is retried the next time the chunk loads. Across listeners and the target's
own filter, the most restrictive answer wins (`DEFER` > `SKIP` > `PROCEED`).

**Threading contract — read before writing any filter, anchor or listener:**

- `ChunkFilter`, `ALLOW_CHUNK`, `APPLIED` run on the server thread **except** in the `STRUCTURE_STARTS` phase
  and when `context.duringGeneration()` is true; then they run on worldgen / chunk loading threads.
- `StructureAnchor`, `startFilter` and `STRUCTURE_START_ADDED` always run on chunk loading threads.
- Code running off the server thread must be thread-safe, must not load or generate chunks, must not touch
  entities, players or other mutable server state. Read only from the provided context.

## 5. API reference

`dev.dejavuthischunk.api`:

| Type | Members |
|---|---|
| `DejaVuThisChunk` | `MOD_ID`, `ENTRYPOINT`, `register(T)`, `targets()`, `target(Identifier)` → `Optional`, `appliedVersion(ChunkAccess, Identifier, RetrogenPhase)` → `OptionalInt`, `isUpToDate(ChunkAccess, RetrogenTarget, RetrogenPhase)`, `clearStamps(ChunkAccess, Identifier)`, `requestCheck(ServerLevel, ChunkPos)` (server thread; false if not loaded), `pendingChunks(ServerLevel)` |
| `RetrogenTarget` (sealed: `FeatureTarget`, `StructureTarget`) | builder: `version(int)`, `dimensions(ResourceKey<Level>...)`, `filter(ChunkFilter)` (filters combine), `skipInhabitedChunks(long)`, `coveredByWorldgen(boolean)`, `build()` |
| `FeatureTarget.builder(Identifier)` | `feature(ResourceKey<PlacedFeature>)`, `feature(Identifier)`, `step(GenerationStep.Decoration)` (default `UNDERGROUND_ORES`), `biomeCheck(boolean)` (default `true`), `biomes(TagKey<Biome>)`, `biomes(Predicate<Holder<Biome>>)` |
| `StructureTarget.builder(Identifier)` | `structureSet(ResourceKey<StructureSet>)`, `structureSet(Identifier)` (required), `anchor(StructureAnchor)` (default `NONE`), `startFilter(Predicate<StructureStartContext>)` (filters combine) |
| `StructureAnchor` | `int verticalOffset(StructureStartContext)`, `NONE`, `surface()`, `surface(Heightmap.Types expected, Heightmap.Types actual)` |
| `StructureStartContext` (record) | `level()`, `chunk()` (the start's origin chunk, real terrain), `generator()`, `randomState()`, `target()`, `start()` |
| `ChunkFilter` | `ChunkDecision test(RetrogenContext)`, `ALWAYS`, `and(ChunkFilter)`, `skipInhabitedAbove(long)` |
| `RetrogenContext` (record) | `level()`, `chunk()`, `duringGeneration()` |
| `ChunkDecision` | `PROCEED`, `SKIP`, `DEFER` |
| `RetrogenPhase` | `FEATURES`, `STRUCTURE_STARTS`, `STRUCTURE_PIECES` |
| `RetrogenEvents` | `ALLOW_CHUNK`, `APPLIED`, `STRUCTURE_START_ADDED` |
| `RetrogenRegistrar` | `T register(T target)` |
| `DejaVuThisChunkEntrypoint` | `void registerRetrogenTargets(RetrogenRegistrar)` |

What the library does on its own (do **not** reimplement): per-chunk bookkeeping, queueing, waiting for
loaded neighbours, vanilla-identical seeding, structure start injection before neighbours generate,
reference handling, config (`config/dejavuthischunk.json`, including `disabledTargets`) and admin commands.
Do not write mixins into world generation for retrogen purposes, and do not store your own "already
generated" markers.

## 6. Verify

1. **Build:** the consumer's `./gradlew build` must pass.
2. **Ids resolve:** start a dev server/world and check the log. For every target, a missing registry entry is
   logged as `Retrogen target <id> references unknown placed feature ...` or
   `... is inactive: unknown structure set ...`. A typo here is the most common integration bug. The line
   `Retrogen active with N feature target(s) and M structure target(s)` must count all your targets.
3. **Status:** in game, `/dejavuthischunk status` lists the targets and the per-dimension queue.
4. **Real retrogen test** (ask the user to do this, or do it if you can drive the game):
   1. Create a world **without** the consumer mod, explore a few hundred blocks, quit.
   2. Add the consumer mod and DejaVuThisChunk, load the same world, revisit that area.
   3. Confirm features / structures now appear in the old chunks and that nothing appears twice in chunks
      generated after installation.
   4. `/dejavuthischunk reset <target> <radius>` clears one target's marks around the player and re-runs it,
      which is useful for iterating quickly (feature targets will place again on top of existing ones).
5. **Automated test (optional):** with Fabric's gametest API, assert
   `DejaVuThisChunk.isUpToDate(chunk, target, RetrogenPhase.FEATURES)` for a freshly generated chunk, then
   `clearStamps`, `requestCheck`, and assert it becomes up to date again within a few hundred ticks. The
   gametest world is superflat with structures disabled, so it validates wiring, not block placement.

## 7. Common mistakes

- Using `modImplementation` or Yarn/intermediary names — 26.3 has neither.
- Passing a structure id where a structure set id is expected.
- `step` different from the step the feature is registered at.
- `coveredByWorldgen(false)` with `biomeCheck(true)` on a feature that no biome lists → nothing is placed.
- `coveredByWorldgen(false)` on a feature that **is** added to biomes → new chunks get it twice.
- Referencing `dev.dejavuthischunk` classes outside the `dejavuthischunk` entrypoint with a soft dependency.
- Registering targets lazily (on server start, on world load, in a command) → `IllegalStateException`.
- Bumping a feature target's version for a cosmetic change → duplicated ores everywhere.
- Loading chunks, or touching world state, inside filters/anchors that run off-thread.

## 8. What to report back to the user

- The inventory table from step 1, with the target each row was mapped to (or why it can't be retrogenned).
- Anchors chosen for surface structures and the warning that old terrain is not blended.
- Whether the dependency is soft or hard, and what the user must do to get the jar (`publishToMavenLocal` or
  a repository).
- Which verification steps you ran and which are left to the user.
