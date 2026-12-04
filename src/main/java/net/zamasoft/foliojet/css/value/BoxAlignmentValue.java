package net.zamasoft.foliojet.css.value;

/**
 * Keyword values for Box Alignment properties (2026-07-31). Correspond by name to layout-side
 * {@code BoxAlignment} (mapped in BoxStyleMapper).
 * baseline and safe/unsafe prefixes are outside the subset (invalid declaration,
 * not silently discarded). flex-start/flex-end and space-* are accepted too (the property-side
 * list determines acceptance; the Grid mapper falls back to NORMAL for unsupported values).
 *
 * @author MIYABE Tatsuhiko
 */
public enum BoxAlignmentValue implements Value {
	AUTO("auto"), NORMAL("normal"), START("start"), CENTER("center"), END("end"), STRETCH("stretch"),
	/** flex-start/flex-end (start/end, except on a reversed flex axis; see BoxStyleMapper). */
	FLEX_START("flex-start"), FLEX_END("flex-end"),
	/** Content distribution (not accepted by self-alignment properties). */
	SPACE_BETWEEN("space-between"), SPACE_AROUND("space-around"), SPACE_EVENLY("space-evenly");

	private final String text;

	private BoxAlignmentValue(final String text) {
		this.text = text;
	}

	@Override
	public String toString() {
		return this.text;
	}
}
