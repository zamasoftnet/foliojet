package net.zamasoft.foliojet.layout.text;

import net.zamasoft.pdfg2d.gc.font.FontListMetrics;
import net.zamasoft.pdfg2d.gc.text.layout.control.WhiteSpace;

/**
 * A collapsible space that a line collapsed at its start or end, put in the place of the space (2026-12-15). It takes no
 * room and stands for the space it replaced, which laying the lines out again delivers
 * ({@code AbstractTextBox.restyle}): the collapse is a decision of the layout, not part of the text, as a hyphen
 * materialized at a line end is not. The space itself was collapsed before, and laying the lines out again at other
 * breaks joined the words around it: a paragraph moved whole to a page of another width ("twothree"), and a balanced
 * heading moved to the next page by orphans and laid out again greedily (clan.su, "любыесервисы").
 */
public final class CollapsedSpace extends WhiteSpace {
	private final WhiteSpace original;

	/**
	 * @param flm      any font list metrics (the advance is collapsed and the extents are the original's)
	 * @param original the space collapsed
	 */
	public CollapsedSpace(final FontListMetrics flm, final WhiteSpace original) {
		super(flm, original.getCharOffset());
		this.original = original instanceof CollapsedSpace collapsed ? collapsed.original : original;
		this.collapse();
	}

	/** The space as it was delivered, before the line collapsed it. */
	public WhiteSpace original() {
		return this.original;
	}

	@Override
	public void setWordSpacing(final double wordSpacing) {
		// Stays collapsed
	}

	@Override
	public double getAscent() {
		return this.original.getAscent();
	}

	@Override
	public double getDescent() {
		return this.original.getDescent();
	}
}
