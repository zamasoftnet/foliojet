package net.zamasoft.foliojet.layout.box.params;

/**
 * A box enclosed by borders and padding.
 *
 * <p>
 * This box can contain only one box inside it.
 * </p>
 *
 * <p>
 * Also holds box-shadow (shadows) and outline (2026-08-29). Both are decorations that do not affect dimensions.
 * They are drawn with the frame and carried with it into segment replay (BlockParamsFields copies {@code frame} as
 * a whole), so keeping them here is safer than adding separate params fields.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: RectFrame.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class RectFrame {
	public static final RectFrame NULL_FRAME = new RectFrame(Insets.NULL_INSETS, RectBorder.NONE_RECT_BORDER,
			Background.NULL_BACKGROUND, Insets.NULL_INSETS, null, null);
	public final Insets margin;

	public final RectBorder border;

	public final Background background;

	public final Insets padding;

	/** The box-shadow shadows (frontmost first). Null if absent. */
	public final BoxShadow[] shadows;

	/** The outline. Null if absent. */
	public final Outline outline;

	/** A side of {@link #cutSides}. */
	public static final int CUT_TOP = 1, CUT_RIGHT = 2, CUT_BOTTOM = 4, CUT_LEFT = 8;

	/**
	 * The sides of the box that a break cut off this fragment ({@link #CUT_TOP} and the rest), for its shadows: the box
	 * goes on there, so its shadows are drawn as if it were not broken and cut at the fragment's edge
	 * ({@code box-decoration-break: slice}, the initial value). A {@link CloningRectFrame} has none: each of its
	 * fragments casts the whole shadows (2026-12-14, measured round 6, currentaffairs.org: the 268px black band of
	 * {@code .body-container--blog-post {box-shadow: inset 0 268px 0 #000}}, a backdrop of its masthead, came
	 * back at the top of each of its 30 pages and hid the article's title on the second).
	 */
	public final int cutSides;

	public static RectFrame create(Insets margin, RectBorder border, Background background, Insets padding) {
		return create(margin, border, background, padding, null, null);
	}

	public static RectFrame create(Insets margin, RectBorder border, Background background, Insets padding,
			BoxShadow[] shadows, Outline outline) {
		margin = margin == null ? Insets.NULL_INSETS : margin;
		border = border == null ? RectBorder.NONE_RECT_BORDER : border;
		background = background == null ? Background.NULL_BACKGROUND : background;
		padding = padding == null ? Insets.NULL_INSETS : padding;
		if (shadows != null && shadows.length == 0) {
			shadows = null;
		}
		if (margin.isNull() && border.isNull() && !border.hasHiddenSide() && !border.isRounded()
				&& !background.isVisible() & padding.isNull() && shadows == null && outline == null) {
			// A table with every side hidden (frame=void with rules) keeps its frame: the hidden sides win the
			// collapsing border conflicts of its edges (2026-10-09). So does a box with rounded corners and nothing
			// else (2026-12-05): they clip its image, and a round avatar without a border came out square (dev.to,
			// ProPublica's authors, ABC's banners).
			return NULL_FRAME;
		}
		return new RectFrame(margin, border, background, padding, shadows, outline);
	}

	RectFrame(Insets margin, RectBorder border, Background background, Insets padding, BoxShadow[] shadows,
			Outline outline) {
		this(margin, border, background, padding, shadows, outline, 0);
	}

	private RectFrame(Insets margin, RectBorder border, Background background, Insets padding, BoxShadow[] shadows,
			Outline outline, int cutSides) {
		this.margin = margin;
		this.border = border;
		this.background = background;
		this.padding = padding;
		this.shadows = shadows;
		this.outline = outline;
		this.cutSides = cutSides;
	}

	/**
	 * This frame for a box with {@code box-decoration-break: clone} ({@link CloningRectFrame}, 2026-11-15); itself
	 * when it has neither a border to close nor a scroll image to distinguish from slice.
	 */
	public RectFrame cloningAtBreaks() {
		// 2026-12-07, round 19, insidekyoto-one-day: keep clone distinct even without a border,
		// so only slice backgrounds stop restarting their dark band on later pages.
		if (!this.border.isVisible() && !this.background.hasScrollImage()) {
			return this;
		}
		return new CloningRectFrame(this, null);
	}

	/**
	 * {@link #cut} where a break (or a {@code column-span: all} element) cuts a block box: the frame of a
	 * {@code box-decoration-break: clone} box goes on painting its whole border ({@link #paintedBorder}).
	 */
	public RectFrame cutAtBreak(boolean top, boolean right, boolean bottom, boolean left) {
		return this.cut(top, right, bottom, left);
	}

	/**
	 * The border a fragment of a {@code box-decoration-break: clone} box paints in place of {@link #border}: the box's
	 * whole border, with the sides a break cut away. They are painted inside the fragment's own area, so the layout is
	 * that of the cut {@link #border}. Null when {@link #border} is what is painted.
	 */
	public RectBorder paintedBorder() {
		return null;
	}

	/**
	 * This frame without the given cut sides in {@link #paintedBorder}: the fragment goes on into the next fragment of
	 * the same box there (they were put back together in one column), so no border closes it ({@link #isJoined}).
	 */
	public RectFrame joinedAt(boolean top, boolean right, boolean bottom, boolean left) {
		return this;
	}

	/** Whether {@link #joinedAt} joined this fragment to its neighbour on the top, right, bottom or left side. */
	public boolean isJoined(boolean top, boolean right, boolean bottom, boolean left) {
		return false;
	}

	/** Whether a fragment paints sides of the border that a break cut away ({@link #paintedBorder}). */
	public final boolean paintsCutBorder() {
		final RectBorder painted = this.paintedBorder();
		return painted != null && painted.isVisible();
	}

	/** This frame with {@link #paintedBorder} for its border, to paint a fragment of a clone box; itself without one. */
	public final RectFrame painted() {
		final RectBorder painted = this.paintedBorder();
		return painted == null ? this
				: new RectFrame(this.margin, painted, this.background, this.padding, this.shadows, this.outline);
	}

	/** Whether page fragments share the scroll image's positioning area. */
	public final boolean slicesBackground() {
		return !(this instanceof CloningRectFrame);
	}

	public boolean isVisible() {
		return this.background.isVisible() || this.border.isVisible() || this.shadows != null
				|| this.outline != null;
	}

	public boolean isNull() {
		return this.margin.isNull() && this.border.isNull() && this.padding.isNull() && !this.background.isVisible()
				&& this.shadows == null && this.outline == null;
	}

	public RectFrame cut(boolean top, boolean right, boolean bottom, boolean left) {
		Insets newMargin = this.margin.cut(top, right, bottom, left);
		RectBorder newBorder = this.border.cut(top, right, bottom, left);
		Insets newPadding = this.padding.cut(top, right, bottom, left);

		// Outlines go round each fragment; shadows are cut at the cut sides (cutSides).
		final RectFrame cut = RectFrame.create(newMargin, newBorder, this.background, newPadding, this.shadows,
				this.outline);
		// The arguments are the sides kept: the others are cut
		final int sides = this.cutSides | (top ? 0 : CUT_TOP) | (right ? 0 : CUT_RIGHT) | (bottom ? 0 : CUT_BOTTOM)
				| (left ? 0 : CUT_LEFT);
		if (cut.shadows == null || sides == 0) {
			return cut;
		}
		return new RectFrame(cut.margin, cut.border, cut.background, cut.padding, cut.shadows, cut.outline, sides);
	}

	public String toString() {
		return "[margin=" + this.margin + ",border=" + this.border + ",background=" + this.background + ",padding="
				+ this.padding + (this.shadows == null ? "" : ",shadows=" + java.util.Arrays.toString(this.shadows))
				+ (this.outline == null ? "" : ",outline=" + this.outline) + "]";
	}
}
