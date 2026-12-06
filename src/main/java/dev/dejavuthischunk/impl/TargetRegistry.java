package dev.dejavuthischunk.impl;

import dev.dejavuthischunk.api.RetrogenTarget;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;

public final class TargetRegistry {
	private static final Map<Identifier, RetrogenTarget> TARGETS = new LinkedHashMap<>();
	private static volatile boolean frozen;
	private static volatile List<RetrogenTarget> snapshot = List.of();
	private static volatile ResolvedTargets resolved;

	private TargetRegistry() {
	}

	public static synchronized <T extends RetrogenTarget> T register(T target) {
		Objects.requireNonNull(target, "target");
		if (frozen) {
			throw new IllegalStateException("Retrogen target " + target.id() + " registered after the server started; register during mod initialization");
		}
		if (TARGETS.putIfAbsent(target.id(), target) != null) {
			throw new IllegalStateException("Duplicate retrogen target id " + target.id());
		}
		snapshot = List.copyOf(TARGETS.values());
		DejaVuThisChunkMod.LOGGER.debug("Registered retrogen target {}", target);
		return target;
	}

	public static Collection<RetrogenTarget> all() {
		return snapshot;
	}

	public static RetrogenTarget get(Identifier id) {
		for (RetrogenTarget target : snapshot) {
			if (target.id().equals(id)) {
				return target;
			}
		}
		return null;
	}

	static synchronized void freeze() {
		frozen = true;
	}

	/** Server scoped: worldgen registries differ between servers (worlds) in the same game session. */
	static ResolvedTargets resolved(RegistryAccess registries) {
		ResolvedTargets current = resolved;
		if (current != null && current.registries() == registries) {
			return current;
		}
		synchronized (TargetRegistry.class) {
			if (resolved == null || resolved.registries() != registries) {
				resolved = ResolvedTargets.resolve(registries, snapshot, DejaVuConfig.get());
			}
			return resolved;
		}
	}

	static synchronized void clearResolved() {
		resolved = null;
	}
}
