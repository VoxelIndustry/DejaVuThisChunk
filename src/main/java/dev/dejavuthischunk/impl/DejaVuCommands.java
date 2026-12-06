package dev.dejavuthischunk.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.dejavuthischunk.api.DejaVuThisChunk;
import dev.dejavuthischunk.api.RetrogenTarget;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

final class DejaVuCommands {
	private static final int MAX_RADIUS = 32;

	private DejaVuCommands() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal(DejaVuThisChunk.MOD_ID)
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("status").executes(DejaVuCommands::status))
			.then(Commands.literal("pause").executes(context -> setPaused(context, true)))
			.then(Commands.literal("resume").executes(context -> setPaused(context, false)))
			.then(Commands.literal("recheck")
				.then(Commands.argument("radius", IntegerArgumentType.integer(0, MAX_RADIUS))
					.executes(context -> recheck(context, null))))
			.then(Commands.literal("reset")
				.then(Commands.argument("target", IdentifierArgument.id())
					.suggests((context, builder) -> SharedSuggestionProvider.suggestResource(DejaVuThisChunk.targets().stream().map(RetrogenTarget::id), builder))
					.then(Commands.argument("radius", IntegerArgumentType.integer(0, MAX_RADIUS))
						.executes(context -> recheck(context, IdentifierArgument.getId(context, "target")))))));
	}

	private static int status(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		RetrogenScheduler scheduler = RetrogenScheduler.get();
		source.sendSuccess(() -> Component.literal("DejaVuThisChunk: " + DejaVuThisChunk.targets().size() + " target(s)"
			+ (scheduler.isPaused() ? ", paused" : "") + (DejaVuConfig.get().enabled ? "" : ", disabled in config")), false);
		for (RetrogenTarget target : DejaVuThisChunk.targets()) {
			source.sendSuccess(() -> Component.literal(" - " + target), false);
		}
		for (ServerLevel level : source.getServer().getAllLevels()) {
			int pending = scheduler.pendingChunks(level);
			if (pending > 0) {
				source.sendSuccess(() -> Component.literal(" " + level.dimension().identifier() + ": " + pending + " chunk(s) queued"), false);
			}
		}
		return 1;
	}

	private static int setPaused(CommandContext<CommandSourceStack> context, boolean paused) {
		RetrogenScheduler.get().setPaused(paused);
		context.getSource().sendSuccess(() -> Component.literal("Retrogen " + (paused ? "paused" : "resumed")), true);
		return 1;
	}

	private static int recheck(CommandContext<CommandSourceStack> context, Identifier resetTarget) {
		CommandSourceStack source = context.getSource();
		if (resetTarget != null && DejaVuThisChunk.target(resetTarget).isEmpty()) {
			source.sendFailure(Component.literal("Unknown retrogen target " + resetTarget));
			return 0;
		}
		int radius = IntegerArgumentType.getInteger(context, "radius");
		ServerLevel level = source.getLevel();
		ChunkPos center = ChunkPos.containing(BlockPos.containing(source.getPosition()));
		int queued = 0;
		for (int x = center.x() - radius; x <= center.x() + radius; x++) {
			for (int z = center.z() - radius; z <= center.z() + radius; z++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
				if (chunk == null) {
					continue;
				}
				if (resetTarget != null) {
					DejaVuThisChunk.clearStamps(chunk, resetTarget);
				}
				if (DejaVuThisChunk.requestCheck(level, chunk.getPos())) {
					queued++;
				}
			}
		}
		int checked = queued;
		source.sendSuccess(() -> Component.literal("Rechecking " + checked + " loaded chunk(s)"), true);
		return checked;
	}
}
