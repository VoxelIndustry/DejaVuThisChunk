package dev.dejavuthischunk.api;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/** Structure heights come from the noise generator; in old chunks the real terrain can differ. */
@FunctionalInterface
public interface StructureAnchor {
	StructureAnchor NONE = context -> 0;

	int verticalOffset(StructureStartContext context);

	/** Shifts by the median difference between the real terrain and the terrain the generator expected. */
	static StructureAnchor surface() {
		return surface(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.OCEAN_FLOOR);
	}

	static StructureAnchor surface(Heightmap.Types expected, Heightmap.Types actual) {
		return context -> {
			if (context.start().getPieces().isEmpty()) {
				return 0;
			}
			ChunkPos chunkPos = context.chunk().getPos();
			BoundingBox chunkColumns = new BoundingBox(
				chunkPos.getMinBlockX(), Integer.MIN_VALUE, chunkPos.getMinBlockZ(),
				chunkPos.getMaxBlockX(), Integer.MAX_VALUE, chunkPos.getMaxBlockZ()
			);
			StructurePiece first = context.start().getPieces().getFirst();
			BoundingBox box = first.getBoundingBox();
			int[][] samples = {
				{(box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2},
				{box.minX(), box.minZ()}, {box.maxX(), box.minZ()}, {box.minX(), box.maxZ()}, {box.maxX(), box.maxZ()}
			};
			IntArrayList deltas = new IntArrayList();
			for (int[] sample : samples) {
				if (chunkColumns.isInside(sample[0], 0, sample[1])) {
					deltas.add(heightDelta(context, expected, actual, sample[0], sample[1]));
				}
			}
			if (deltas.isEmpty()) {
				deltas.add(heightDelta(context, expected, actual, chunkPos.getMiddleBlockX(), chunkPos.getMiddleBlockZ()));
			}
			deltas.sort(null);
			return deltas.getInt(deltas.size() / 2);
		};
	}

	private static int heightDelta(StructureStartContext context, Heightmap.Types expected, Heightmap.Types actual, int x, int z) {
		int generated = context.generator().getBaseHeight(x, z, expected, context.chunk(), context.randomState());
		int real = context.chunk().getHeight(actual, x, z) + 1;
		return real - generated;
	}
}
