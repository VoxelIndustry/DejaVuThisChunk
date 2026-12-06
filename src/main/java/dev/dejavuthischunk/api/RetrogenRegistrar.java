package dev.dejavuthischunk.api;

@FunctionalInterface
public interface RetrogenRegistrar {
	<T extends RetrogenTarget> T register(T target);
}
