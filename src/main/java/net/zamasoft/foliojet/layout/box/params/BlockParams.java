package net.zamasoft.foliojet.layout.box.params;

/**
 * Block box parameters.
 * 
 * @author MIYABE Tatsuhiko
 * @version $Id: BlockParams.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class BlockParams extends AbstractLineParams {
	public RectFrame frame = RectFrame.NULL_FRAME;

	/**
	 * Effective CSS opacity is zero, independently of visibility (2026-12-07, round 19,
	 * hillwalk-west-highland / hillwalk-dingle-way: hidden carousel overflow inserted blank pages).
	 * Unlike visibility:hidden, descendants cannot undo this with visibility:visible.
	 */
	public boolean subtreeOpacityZero = false;

	public FirstLineParams firstLineStyle = null;

	public PageBreakMode pageBreakInside = PageBreakMode.AUTO;

	public byte orphans = 2;

	public byte widows = 2;

	public Dimension size = Dimension.AUTO_DIMENSION;

	public Dimension minSize = Dimension.ZERO_DIMENSION;

	public Dimension maxSize = Dimension.AUTO_DIMENSION;

	/** The anonymous flex or grid inside its element's shrink-to-fit inline-block (2026-12-20). */
	public boolean inlineContainer;

	/** The shrink-to-fit inline-block or float around an inline-flex or inline-grid (2026-12-21, floats 2026-12-25). */
	public boolean containerWrapper;

	/**
	 * The natural line-axis content size of a form control (an input field's {@code size}, a textarea's {@code cols}:
	 * the {@code -cssj-auto-width} its {@code width: auto} computes to), 0 for other boxes (2026-10-09). When the
	 * line-axis size is a cyclic percentage, it is what the control contributes to a max-content size instead
	 * (CSS Sizing 3 §5.2; {@link net.zamasoft.foliojet.layout.sizing.CyclicPercent}).
	 */
	public double naturalLineSize = 0;

	/**
	 * Intrinsic size keywords specified for line-direction width/min-width/max-width (height properties
	 * in vertical writing) (2026-08-29). null if absent. When present, the corresponding line-direction
	 * value in {@code size}/{@code minSize}/{@code maxSize} is AUTO (see {@link IntrinsicSize}).
	 */
	public IntrinsicSize intrinsicLine = null;

	public IntrinsicSize intrinsicMinLine = null;

	public IntrinsicSize intrinsicMaxLine = null;

	public BoxSizingMode boxSizing = BoxSizingMode.CONTENT_BOX;

	public OverflowMode overflow = OverflowMode.VISIBLE;

	public static final byte TEXT_OVERFLOW_CLIP = 0;
	public static final byte TEXT_OVERFLOW_ELLIPSIS = 1;

	/**
	 * {@code text-overflow} (css-overflow-3, 2026-08-29). Meaningful only when overflow is not visible
	 * (TextBuilder.applyTextOverflow).
	 */
	public byte textOverflow = TEXT_OVERFLOW_CLIP;

	/**
	 * Line count for {@code line-clamp}/{@code -webkit-line-clamp} (0 = none; 2026-08-29).
	 * Truncates this block's inline content (including lines in nested blocks) at N lines; if more content
	 * follows, truncates line N with an ellipsis ({@code TextBuilder} and {@code LineClampState}).
	 */
	public int lineClamp = 0;

	/**
	 * {@code display: flow-root} (2026-08-29). Like overflow:hidden, creates an independent BFC,
	 * prevents inner floats from leaking into the parent's exclusion area, and extends auto height
	 * to the bottom of inner floats. Does not apply a drawing clip.
	 */
	public boolean flowRoot = false;

	/**
	 * Width/height ratio for {@code aspect-ratio} (0 = unspecified; 2026-08-29). For non-replaced boxes,
	 * adding {@code auto} has no meaning, so only the ratio is stored.
	 * Applied by {@code FlowBlockBox.calculateSize}/{@code AbstractStaticBlockBox.shrinkToFit}.
	 */
	public double aspectRatio = 0;

	/**
	 * {@code align-content} places all content of a normal block container along the block axis
	 * (CSS Box Alignment Level 3 §5.1.1).
	 * Flex/Grid use the same-named fields specific to their respective layouts.
	 */
	public BoxAlignment blockAlignContent = BoxAlignment.NORMAL;

	/**
	 * Paint clip from the gradient approximation of mask-image (see MaskImage).
	 * Applies only the same drawing clip as overflow: hidden, without affecting layout.
	 */
	public boolean paintClip = false;

	/** {@code clip-path} shape (null if absent; 2026-08-22). */
	public ClipPathShape clipPath = null;

	/**
	 * Returns whether content overflowing the box is excluded from drawing (2026-10-02).
	 *
	 * <p>
	 * If any of {@code overflow} clipping, {@link #paintClip}, or {@code clip-path} applies, overflow
	 * is not measured as painted content (for page-splitting metrics). Although {@code clip-path} can
	 * specify shapes extending outside the reference box, it is treated here as clipping at the box:
	 * after splitting, each fragment clips again using its own reference box ({@link ClipPathShape}),
	 * so counting overflow when cutting would reveal previously hidden content in the next fragment.
	 * </p>
	 */
	public boolean clipsOverflowPaint() {
		return this.overflowClipsPageAxis() || this.paintClip || this.clipPath != null;
	}

	/**
	 * Whether anything clips the box's overflow on either axis: {@link #clipsOverflowPaint} with an overflow clip across
	 * the page axis too, which keeps a float from the page area's line start as before (2026-12-13).
	 */
	public boolean clipsAnyOverflowPaint() {
		return this.overflow.clipsPaint() || this.paintClip || this.clipPath != null;
	}

	/** {@link #overflowAxes}: both axes clip. */
	public static final byte OVERFLOW_BOTH = 0;

	/** {@link #overflowAxes}: only the horizontal axis clips ({@code overflow-x: clip; overflow-y: visible}). */
	public static final byte OVERFLOW_X = 1;

	/** {@link #overflowAxes}: only the vertical axis clips ({@code overflow-y: clip; overflow-x: visible}). */
	public static final byte OVERFLOW_Y = 2;

	/**
	 * The axes {@link #overflow} clips (2026-12-13): {@code clip} with {@code visible} on the other axis clips its own
	 * axis only, as CSS Overflow 3 and Chrome do
	 * ({@link net.zamasoft.foliojet.css.impl.property.box.Overflow#clipAxes}).
	 */
	public byte overflowAxes = OVERFLOW_BOTH;

	/** Whether overflow clips the horizontal axis. */
	public boolean overflowClipsX() {
		return this.overflow.clipsPaint() && this.overflowAxes != OVERFLOW_Y;
	}

	/** Whether overflow clips the vertical axis. */
	public boolean overflowClipsY() {
		return this.overflow.clipsPaint() && this.overflowAxes != OVERFLOW_X;
	}

	/**
	 * Whether overflow clips the page axis: the content running past the box in that direction is not painted, and
	 * does not count where a page is cut.
	 */
	public boolean overflowClipsPageAxis() {
		return this.flow.isVertical() ? this.overflowClipsX() : this.overflowClipsY();
	}

	public Columns columns = Columns.NONE_COLUMNS;

	/**
	 * Whether line-direction sizing requires measuring content (intrinsic size) (2026-08-29).
	 * If true for a normal-flow block, routes it through the same two-pass path as floats
	 * (TwoPassBlockBuilder → shrinkToFit).
	 */
	public boolean hasIntrinsicLine() {
		return this.intrinsicLine != null || this.intrinsicMinLine != null || this.intrinsicMaxLine != null;
	}

	public ParamsType getType() {
		return ParamsType.BLOCK;
	}

	public String toString() {
		return super.toString() + "[frame=" + this.frame + "[firstLineStyle=" + this.firstLineStyle
				+ ",pageBreakInside=" + this.pageBreakInside + ",orphans=" + this.orphans + ",widows=" + this.widows
				+ ",size=" + this.size + ",minSize=" + this.minSize + ",maxSize=" + this.maxSize + ",boxSizing="
				+ this.boxSizing + ",overflow=" + this.overflow + ",textOverflow=" + this.textOverflow + ",lineClamp=" + this.lineClamp
				+ ",aspectRatio=" + this.aspectRatio
				+ ",blockAlignContent=" + this.blockAlignContent
				+ ",paintClip=" + this.paintClip + ",columns="
				+ this.columns + "]";
	}
}
