package dev.dejavuthischunk.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.dejavuthischunk.impl.WorldgenHooks;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkStatusTasks.class)
abstract class ChunkStatusTasksMixin {
	@Unique
	private static final String STARTS_AVAILABLE = "Lnet/minecraft/server/level/ServerLevel;onStructureStartsAvailable(Lnet/minecraft/world/level/chunk/ChunkAccess;)V";

	@Inject(method = "generateStructureStarts", at = @At(value = "INVOKE", target = STARTS_AVAILABLE))
	private static void dejavuthischunk$injectGeneratedStarts(
		WorldGenContext context, ChunkStep step, StaticCache2D<GenerationChunkHolder> chunks, ChunkAccess chunk,
		CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir
	) {
		WorldgenHooks.beforeStructureStartsAvailable(context, chunk, true);
	}

	@Inject(method = "loadStructureStarts", at = @At(value = "INVOKE", target = STARTS_AVAILABLE))
	private static void dejavuthischunk$injectLoadedStarts(
		WorldGenContext context, ChunkStep step, StaticCache2D<GenerationChunkHolder> chunks, ChunkAccess chunk,
		CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir
	) {
		WorldgenHooks.beforeStructureStartsAvailable(context, chunk, false);
	}

	@Inject(method = "generateFeatures", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/blending/Blender;generateBorderTicks(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/chunk/ChunkAccess;)V"))
	private static void dejavuthischunk$afterDecoration(
		WorldGenContext context, ChunkStep step, StaticCache2D<GenerationChunkHolder> chunks, ChunkAccess chunk,
		CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir, @Local WorldGenRegion region
	) {
		WorldgenHooks.afterDecoration(context, region, chunk);
	}
}
