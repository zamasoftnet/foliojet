package net.zamasoft.foliojet.layout.box.params;

/**
 * Parameters for absolute positioning.
 * 
 * @author MIYABE Tatsuhiko
 * @version $Id: AbsolutePos.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class AbsolutePos implements Pos {
	/**
	 * Position settings for the top, bottom, left, and right.
	 */
	public Insets location = Insets.AUTO_INSETS;

	/**
	 * Position when location is AUTO.
	 */
	public AutoPosition autoPosition = AutoPosition.BLOCK;

	/**
	 * How much of the room left in the box that holds it goes before the box, from the side that box starts, along an
	 * axis without insets: 0 at its start, 0.5 in the middle, 1 at its end (2026-12-25). Of a child of a flex or grid
	 * container, which aligns it as it would its only item.
	 */
	public double alignX, alignY;

	/**
	 * Whether the containing block is a relatively positioned inline reached through inlines (2026-12-07), whose size
	 * is known only when its line is finished. Only on the inline route.
	 */
	public boolean inlineContainingBlock;

	/**
	 * Positioning reference.
	 */
	public Fiducial fiducial = Fiducial.CONTEXT;

	/** A fixed box held by a local containing block still prevents its ancestor from changing pages. */
	public boolean fixedInContext;

	public boolean isFixed() {
		return this.fiducial == Fiducial.ALL_PAGE || this.fixedInContext;
	}

	public PosType getType() {
		return PosType.ABSOLUTE;
	}

	/** Logical block axis requiring a static position. In vertical writing, checks the left/right insets. */
	public boolean usesStaticPageAxis(final WritingMode flow) {
		return flow.isVertical()
				? this.location.getLeftType() == LengthType.AUTO && this.location.getRightType() == LengthType.AUTO
				: this.location.getTopType() == LengthType.AUTO && this.location.getBottomType() == LengthType.AUTO;
	}

	public String toString() {
		return super.toString() + "[location=" + this.location + ",fixed=" + this.fiducial + ",autoPosition="
				+ this.autoPosition + "]";
	}
}
