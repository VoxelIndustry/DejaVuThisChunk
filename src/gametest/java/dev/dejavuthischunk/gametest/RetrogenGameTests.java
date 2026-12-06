package dev.dejavuthischunk.gametest;

import dev.dejavuthischunk.api.DejaVuThisChunk;
import dev.dejavuthischunk.api.RetrogenPhase;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

public final class RetrogenGameTests {
	private static LevelChunk testChunk(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos pos = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO));
		return level.getChunkSource().getChunkNow(pos.x(), pos.z());
	}

	@GameTest
	public void newChunksAreStampedAtDecoration(GameTestHelper helper) {
		LevelChunk chunk = testChunk(helper);
		helper.assertTrue(chunk != null, "test chunk is not loaded");
		helper.assertTrue(DejaVuThisChunk.isUpToDate(chunk, TestTargets.covered, RetrogenPhase.FEATURES), "covered feature target was not stamped");
		helper.assertTrue(DejaVuThisChunk.appliedVersion(chunk, TestTargets.placedByLibrary.id(), RetrogenPhase.FEATURES).orElse(0) == 2, "library feature target was not stamped at version 2");
		helper.assertTrue(TestTargets.GENERATION_PLACEMENTS.get() > 0, "library feature target never ran during generation");
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void clearedChunksAreRetrogenned(GameTestHelper helper) {
		LevelChunk chunk = testChunk(helper);
		helper.assertTrue(chunk != null, "test chunk is not loaded");
		int before = TestTargets.RETROGEN_PLACEMENTS.get();
		DejaVuThisChunk.clearStamps(chunk, TestTargets.covered.id());
		helper.assertTrue(!DejaVuThisChunk.isUpToDate(chunk, TestTargets.covered, RetrogenPhase.FEATURES), "stamp was not cleared");
		helper.assertTrue(DejaVuThisChunk.requestCheck(helper.getLevel(), chunk.getPos()), "chunk could not be queued");
		helper.succeedWhen(() -> {
			helper.assertTrue(DejaVuThisChunk.isUpToDate(chunk, TestTargets.covered, RetrogenPhase.FEATURES), "chunk not retrogenned yet");
			helper.assertTrue(TestTargets.RETROGEN_PLACEMENTS.get() > before, "APPLIED event not fired");
		});
	}
}
