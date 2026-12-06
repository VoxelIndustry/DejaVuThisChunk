package dev.dejavuthischunk.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** Built on chunk loading threads: code receiving it must not load other chunks. */
public record StructureStartContext(
	ServerLevel level,
	ChunkAccess chunk,
	ChunkGenerator generator,
	RandomState randomState,
	StructureTarget target,
	StructureStart start
) {
}
