package dev.dejavuthischunk.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

public record RetrogenContext(ServerLevel level, ChunkAccess chunk, boolean duringGeneration) {
}
