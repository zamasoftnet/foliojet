package net.zamasoft.foliojet.layout.box.params;

/**
 * Table parameters.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: TableParams.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class TableParams extends BlockParams {
	public static final byte BORDER_SEPARATE = 0;

	public static final byte BORDER_COLLAPSE = 1;

	public static final byte LAYOUT_AUTO = 0;

	public static final byte LAYOUT_FIXED = 1;

	public double borderSpacingH, borderSpacingV;

	public byte borderCollapse = BORDER_SEPARATE;

	public byte layout = LAYOUT_AUTO;

	/**
	 * Whether the columns run from right to left: a horizontal table with {@code direction: rtl} (2026-12-14, measured
	 * round 3, smart-radius.com: CSS 2.1 §17.2 puts the first column at the right, and the table of a right-to-left
	 * page showed its values under the page's fixed menu instead). The cells, columns and collapsed borders are laid
	 * out from the line start as in ltr and mirrored across the table when drawn, as {@code FlexBuilder.lineAxisRtl}
	 * does for flex lines. Vertical writing keeps its line axis.
	 */
	public final boolean lineRtl() {
		return !this.flow.isVertical() && this.direction == DIRECTION_RTL;
	}

	public ParamsType getType() {
		return ParamsType.TABLE;
	}

	public String toString() {
		return super.toString() + "[borderSpacingH=" + this.borderSpacingH + ",borderSpacingV=" + this.borderSpacingV
				+ ",borderCollapse=" + this.borderCollapse + ",layout=" + this.layout + "]";
	}
}
