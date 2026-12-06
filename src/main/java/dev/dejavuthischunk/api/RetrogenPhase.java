package dev.dejavuthischunk.api;

public enum RetrogenPhase {
	FEATURES("features"),
	/** Writes structure starts into their origin chunk. Places no blocks. */
	STRUCTURE_STARTS("structure_starts"),
	STRUCTURE_PIECES("structure_pieces");

	private final String serializedName;

	RetrogenPhase(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}
}
