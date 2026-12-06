# DejaVuThisChunk

A Fabric library for Minecraft **26.3** that adds the features and structures of newly installed mods to
chunks that were generated before those mods existed ("retrogen"). Several mods can use it at the same time:
each registers its own *targets*, and every chunk keeps a per-target ledger so nothing runs twice.

## Using it from your mod

> Using an AI coding agent? Point it at [docs/AGENT_INTEGRATION.md](docs/AGENT_INTEGRATION.md): a
> step-by-step guide for inventorying a mod's worldgen and wiring it to this library.

```groovy
dependencies {
    implementation "dev.dejavuthischunk:dejavuthischunk:0.1.0"
}
```

Register targets during mod initialization, either directly or through the optional entrypoint (which is only
called when DejaVuThisChunk is installed, so it can stay a soft dependency):

```json
"entrypoints": {
    "dejavuthischunk": ["com.example.MyRetrogen"]
}
```

```java
public final class MyRetrogen implements DejaVuThisChunkEntrypoint {
    @Override
    public void registerRetrogenTargets(RetrogenRegistrar registrar) {
        registrar.register(FeatureTarget.builder(Identifier.fromNamespaceAndPath("mymod", "tin_ore"))
            .feature(Identifier.fromNamespaceAndPath("mymod", "ore_tin"))   // a placed feature
            .step(GenerationStep.Decoration.UNDERGROUND_ORES)
            .dimensions(Level.OVERWORLD)
            .build());

        registrar.register(FeatureTarget.builder(Identifier.fromNamespaceAndPath("mymod", "berry_bushes"))
            .feature(Identifier.fromNamespaceAndPath("mymod", "patch_berries"))
            .step(GenerationStep.Decoration.VEGETAL_DECORATION)
            .skipInhabitedChunks(20 * 60 * 30)   // leave chunks players spent 30+ minutes in alone
            .build());

        registrar.register(StructureTarget.builder(Identifier.fromNamespaceAndPath("mymod", "crypts"))
            .structureSet(Identifier.fromNamespaceAndPath("mymod", "crypts"))
            .build());

        registrar.register(StructureTarget.builder(Identifier.fromNamespaceAndPath("mymod", "watchtowers"))
            .structureSet(Identifier.fromNamespaceAndPath("mymod", "watchtowers"))
            .anchor(StructureAnchor.surface())
            .build());
    }
}
```

`DejaVuThisChunk.register(target)` works the same from a normal `ModInitializer`.

### Target options

| Option | Applies to | Meaning |
|---|---|---|
| `version(int)` | all | Stamped on each chunk. Raise it to run the target again everywhere. Default `1`. |
| `dimensions(...)` | all | Restrict to these dimensions. Default: all. |
| `coveredByWorldgen(bool)` | all | `true` (default): regular worldgen already produces it (BiomeModifications, datapack structure set), so new chunks are just stamped. `false`: the library also places it in new chunks during generation. |
| `filter(ChunkFilter)` | all | Return `PROCEED`, `SKIP` (stamp as done without running) or `DEFER` (leave unstamped, retry on next load). |
| `skipInhabitedChunks(ticks)` | all | Shortcut filter on `ChunkAccess#getInhabitedTime()`. |
| `step(...)` | features | Decoration step, used for vanilla-identical seeding. |
| `biomeCheck(bool)` | features | `true` (default): `minecraft:biome` placement modifiers check the biome's feature list, like vanilla. `false`: those modifiers are dropped. |
| `biomes(...)` | features | Only chunks containing a matching biome. |
| `anchor(StructureAnchor)` | structures | Vertical correction for starts computed in old terrain. `StructureAnchor.surface()` shifts by the median difference between real and generator-predicted height. |
| `startFilter(...)` | structures | Veto a computed start before it is saved. |

### Events (`RetrogenEvents`)

- `ALLOW_CHUNK` – any mod can `SKIP` or `DEFER` a chunk for any target (protection mods, claims...).
- `APPLIED` – after a target ran in a chunk.
- `STRUCTURE_START_ADDED` – after a start was written into an old chunk.

Listeners run on the server thread, except during generation (`RetrogenContext#duringGeneration()`), for the
`STRUCTURE_STARTS` phase and for `STRUCTURE_START_ADDED`, which run on worldgen / chunk loading threads.

### Queries

`DejaVuThisChunk.appliedVersion(chunk, id, phase)`, `isUpToDate(...)`, `clearStamps(...)`,
`requestCheck(level, pos)`, `pendingChunks(level)`.

## How it works

**Ledger.** A persistent Fabric data attachment (`dejavuthischunk:stamps`) on each chunk maps
`phase -> target id -> version`. No side files, so saves don't slow down as the world grows.

**Stamping new chunks.** A mixin on `ChunkStatusTasks.generateFeatures` stamps a chunk right after vanilla
biome decoration, not on load. Chunks saved half generated before the library was installed therefore stay
eligible. Fabric API carries the attachment over when the proto chunk becomes a full chunk.

**Features.** On `ServerChunkEvents.CHUNK_LOAD`, chunks with outdated stamps are queued. At the end of each
level tick a few are processed (`chunksPerTick`, `maxMillisPerTick`), only once their 3x3 neighbourhood is
loaded, because features write up to one chunk away. Neighbours are never force loaded. Placement uses
`WorldgenRandom#setDecorationSeed` + `setFeatureSeed(seed, index, step)` with the vanilla feature index and
26.3's `FeaturePlacer#placeWithBiomeCheck`, with the `ServerLevel` as the `WorldGenLevel`.

**Structures**, in two phases per structure set:

1. *Starts* (no blocks). Hooked into both `generateStructureStarts` and `loadStructureStarts`, so every chunk
   read from disk gets its missing starts computed — with vanilla's exact selection logic for the set — before
   the level indexes them and before any new neighbour can generate references against it. This prevents
   structures being cut off at the border between old and new terrain.
2. *Pieces*. For each queued old chunk, the source chunks within 8 chunks that the set's placement selects
   are read, and every start that overlaps the chunk but is not yet referenced by it gets a reference and has
   its pieces placed, clipped to the chunk, seeded like vanilla. A chunk that already references a start was
   decorated by vanilla, so the phase is safe to repeat.

New chunks next to old ones pick the injected starts up through vanilla's own reference and decoration steps.

**Limits.** Terrain blending around structures (the beardifier) only runs while terrain is generated, so it
can't happen in old chunks. Underground and self-contained structures look best; for surface structures use
`StructureAnchor.surface()`, which moves the structure but doesn't reshape the land around it. Structure
phases are skipped when the world has structure generation turned off.

## Server admins

`config/dejavuthischunk.json`:

```json
{ "enabled": true, "chunksPerTick": 4, "maxMillisPerTick": 10, "disabledTargets": ["mymod:watchtowers"] }
```

Commands (permission level 2): `/dejavuthischunk status | pause | resume | recheck <radius> | reset <target> <radius>`.

## Building

JDK 25. `./gradlew build` produces the jar, sources and javadoc. `./gradlew runGameTest` boots a headless
26.3 server and runs the game tests in `src/gametest`.

## Releasing

Two workflows in `.github/workflows`:

- **`release-pr.yml`** (every push to `main`): when `main` differs from `release`, keeps one pull request
  `main -> release` open. New commits on `main` show up in it automatically. When it opens a new pull request
  it increments `mod_version` in `gradle.properties` (patch by default; run it manually from the Actions tab to
  pick `minor` or `major`) and commits that to `main`. A version that has no `v<version>` tag yet is
  released as is instead of being skipped. It creates the `release` branch from the first commit if missing.
- **`publish-release.yml`** (every push to `release`): if the push is the merge of that pull request and
  the approver's latest review on its final commit is an approval, it builds, runs the game tests and
  publishes the jars as GitHub release `v<version>`. Otherwise it publishes nothing.

The approver is `@Ourten`, or the `RELEASE_APPROVER` repository variable if set. GitHub only enforces
branch protection on private repositories with a paid plan, so on the free plan merging is not blocked by
GitHub itself; the approval check happens in the publish workflow. With a paid plan or a public repository,
also add a ruleset on `release` requiring one approving review. The bot commits to `main`, so `main` must
not block pushes from GitHub Actions.
