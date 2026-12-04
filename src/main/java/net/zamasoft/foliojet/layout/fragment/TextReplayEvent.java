package net.zamasoft.foliojet.layout.fragment;

import net.zamasoft.pdfg2d.gc.font.FontMetrics;
import net.zamasoft.pdfg2d.gc.font.FontStyle;
import net.zamasoft.pdfg2d.gc.text.TextControl;

/**
 * Normalized events for shaped text.
 *
 * <p>
 * Carries glyph/control/run boundaries finalized at the WordHyphenator output
 * (the BuilderGlyphHandler input) as values. Open paragraphs are handed off through this sequence,
 * not through the shaper's internal state (designed 2026-07-17).
 * ControlQuad carries inline quads and controls by reference
 * (value recipes go together with removal of box dependencies from inline continuations).
 * </p>
 */
public sealed interface TextReplayEvent {
	/** Start of a text run. */
	record RunStart(int charOffset, FontStyle fontStyle, FontMetrics fontMetrics) implements TextReplayEvent {
	}

	/** A glyph (chars is an exclusively owned copy). */
	record Glyph(int charOffset, char[] chars, int gid) implements TextReplayEvent {
	}

	/** End of a text run. */
	record RunEnd() implements TextReplayEvent {
	}

	/** A control or inline quad (carried by reference). */
	record ControlQuad(TextControl quad) implements TextReplayEvent {
	}

	/** Line flush. */
	record Flush() implements TextReplayEvent {
	}
}
