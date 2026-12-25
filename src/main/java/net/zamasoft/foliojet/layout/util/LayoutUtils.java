package net.zamasoft.foliojet.layout.util;

import net.zamasoft.foliojet.layout.box.params.WritingMode;

import java.awt.geom.AffineTransform;

import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.PosType;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.box.params.AbstractStaticPos;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.Length;
import net.zamasoft.foliojet.layout.box.params.Offset;
import net.zamasoft.foliojet.layout.builder.Builder;
import net.zamasoft.foliojet.layout.builder.impl.BlockBuilder;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.NoOpGC;
import net.zamasoft.pdfg2d.gc.font.FontManager;
import net.zamasoft.pdfg2d.gc.font.FontFamilyList;
import net.zamasoft.pdfg2d.gc.font.FontPolicyList;
import net.zamasoft.pdfg2d.gc.text.TextLayoutHandler;
import net.zamasoft.pdfg2d.gc.text.breaking.TextBreakingRulesBundle;
import net.zamasoft.pdfg2d.gc.text.layout.PageLayoutGlyphHandler;

/**
 * 
 * @author MIYABE Tatsuhiko
 * @version $Id: LayoutUtils.java 1574 2018-10-26 02:44:00Z miyabe $
 */
public final class LayoutUtils {
	private LayoutUtils() {
		// unused
	}

	// magic number
	public static final double NONE = Double.MAX_VALUE * 0.958324758437;

	public static final boolean isNone(double v) {
		return v == NONE;
	}

	/**
	 * Sentinel meaning "how far this box paints on the sheet cannot be measured" (added 2026-07-27).
	 *
	 * <p>
	 * Returned by {@link net.zamasoft.foliojet.layout.box.IBox#paintedPageExtent} for
	 * <b>fragments whose contents are not yet finalized</b> (such as a text block tail awaiting
	 * source replay). Decisions treat it as "paints without limit," so blank-page suppression
	 * always chooses the <b>safe side</b> (= make the page break; do not discard the fragment).
	 * </p>
	 *
	 * <p>
	 * <b>Do not use this value as a layout dimension.</b>
	 * Use it only in comparisons that ask "is there anything to paint?"
	 * </p>
	 */
	public static final double PAINTS_UNKNOWN = Double.POSITIVE_INFINITY;

	/**
	 * Maximum absolute coordinate/dimension allowed in a display list (points).
	 *
	 * <p>
	 * 1e8 pt is about 3,500 km, nearly 7,000 times the PDF page-size limit of 14,400 pt (200 inches),
	 * well beyond any legitimate layout. Conversely, {@link #NONE} (around 10<sup>308</sup>),
	 * values derived from it by arithmetic, or {@code Double.MAX_VALUE} carried as "unconstrained"
	 * always exceed this limit if they leak into positions or finalized dimensions.
	 * </p>
	 */
	public static final double DRAWABLE_LIMIT = 1e8;

	/**
	 * Returns whether a value is safe to pass to drawing (finite and plausible for printed material).
	 *
	 * <p>
	 * <b>Why {@link #isNone(double)} is insufficient.</b>
	 * {@code isNone} matches only <b>the sentinel itself</b>, so it cannot detect
	 * <b>a sentinel transformed by scaling arithmetic</b> ({@code NONE / 2},
	 * {@code -NONE}, or a coordinate-transform scale). These pass through despite remaining
	 * garbage coordinates around 10<sup>307</sup>. {@code NaN} passes through the same hole
	 * ({@code isNone(NaN)} is false because {@code NaN != NONE}).
	 * Neither causes an exception; instead, <b>content silently disappears without appearing
	 * anywhere on the sheet</b>. This is the worst failure mode for business forms,
	 * so reject out-of-range values.
	 * </p>
	 *
	 * <p>
	 * (Addition such as {@code NONE + 10} is not an escape route: double spacing at this magnitude
	 * is around 10<sup>292</sup>, so not a single bit changes.)
	 * </p>
	 *
	 * <p>
	 * All comparisons with {@code NaN} are false, so these two inequalities reject it automatically
	 * (no explicit {@code isNaN} is needed).
	 * </p>
	 *
	 * <p>
	 * <b>Unprotected hole.</b> {@code NONE - NONE} becomes zero. A difference between sentinels
	 * can turn into a plausible coordinate, so a range check cannot detect it
	 * (documented in {@code DrawableRangeGuardTest}).
	 * </p>
	 *
	 * <p>
	 * Used to <b>fail closed through assertions</b>. Assertions are disabled in production, so the cost
	 * is zero. Do not apply this to constraints (e.g., {@code Double.MAX_VALUE} meaning "no upper limit"
	 * for {@code max-width}); constraints are legitimately huge.
	 * Apply it only to <b>positions and finalized dimensions</b>.
	 * </p>
	 */
	public static final boolean isDrawable(double v) {
		return v > -DRAWABLE_LIMIT && v < DRAWABLE_LIMIT;
	}

	public static final double THRESHOLD = .5;

	/**
	 * Returns a negative value for a &lt; b, positive for a &gt; b, and zero for a = b.<br>
	 * Use this for comparisons in line wrapping, floats, line positioning, and page-break control
	 * to prevent incorrect decisions due to numerical error.
	 *
	 * @param a
	 * @param b
	 * @return
	 */
	public static int compare(double a, double b) {
		// Treat differences below 0.5 as equal
		// IE appears to truncate, while Firefox rounds to one decimal place
		// Note: rounding before comparison can produce different decisions for the same difference,
		// so even after determining that content overflows the page,
		// decisions could contradict each other during box splitting
		double diff = a - b;
		if (diff < THRESHOLD && diff > -THRESHOLD) {
			return 0;
		}
		return a < b ? -1 : 1;
	}

	/**
	 * Returns true if the box's line-axis size depends on content (requiring a measurement pass).
	 * This predicate family centralizes two-pass decisions (ARCHITECTURE.md §5.2b).
	 * For absolute positioning, only ABSOLUTE specifications count as fixed
	 * (percentages and inset-derived sizes depend on content).
	 *
	 * <p>
	 * Determine axes from <b>the box's own writing direction</b> (2026-08-10).
	 * They must match shrinkToFit's internal axes (this.params.flow). Using the parent's flow
	 * misaligns axes for orthogonal blocks, incorrectly concluding "no measurement needed from
	 * the specified page-axis size, even though the box's own line axis is auto."
	 * The line-axis fit-content then became zero from empty measurements, making the box and content
	 * disappear (a horizontal block with height inside a vertical writing document).
	 * Equivalent to the old behavior for boxes sharing the parent's axes.
	 *
	 * @param blockBox target box
	 * @return true if measurement is required
	 */
	public static boolean needsIntrinsicSizing(AbstractContainerBox blockBox) {
		final BlockParams params = blockBox.getBlockParams();
		if (params.hasIntrinsicLine()) {
			// An intrinsic-size keyword in any of width/min-width/max-width
			// (2026-08-29): even if width is definite, as in width:10pt; min-width:max-content,
			// min/max still require measurement
			return true;
		}
		final LengthType lineType = params.size.getLineType(params.flow);
		if (blockBox.getPos().getType() == PosType.ABSOLUTE) {
			return lineType != LengthType.ABSOLUTE
					|| blockBox instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox absolute
							&& (absolute.isPageAxisFromContainer() || absolute.isLineAxisFromInline()
									// the table's width is not known while its rows are read (2026-12-25)
									|| absolute.getTableBlock() != null);
		}
		if (net.zamasoft.foliojet.layout.sizing.CyclicPercent.active()
				&& (lineType == LengthType.RELATIVE || lineType == LengthType.MIXED)) {
			// While an intrinsic size is measured, a percentage width is cyclic and counts as auto (2026-10-09)
			return true;
		}
		return lineType == LengthType.AUTO;
	}

	/**
	 * Draws text.
	 *
	 * @param gc
	 * @param fontSize
	 * @param text
	 * @param x
	 * @param y
	 * @param width
	 */
	public static void drawText(GC gc, FontPolicyList fontPolicy, double fontSize, String text, double x, double y,
			double width) throws GraphicsException {
		assert isDrawable(x) : "描画位置xが異常: " + x;
		assert isDrawable(y) : "描画位置yが異常: " + y;
		assert isDrawable(width) : "描画幅が異常: " + width;
		try (final var gcState = gc.begin()) {
			gc.transform(AffineTransform.getTranslateInstance(x, y));
			layOutText(gc, fontPolicy, fontSize, text, width);
		}
	}

	/**
	 * The widest line and the height of the text as {@link #drawText} sets it in lines of {@code width}, drawn nowhere
	 * (2026-12-14). A word longer than the line makes the widest line wider than {@code width}.
	 *
	 * @return the widest line's advance and the height of the lines
	 */
	public static double[] measureText(FontManager fontManager, FontPolicyList fontPolicy, double fontSize, String text,
			double width) throws GraphicsException {
		final PageLayoutGlyphHandler lines = layOutText(new NoOpGC(fontManager), fontPolicy, fontSize, text, width);
		return new double[] { lines.getMaxLineAdvance(), lines.getMaxPageAdvance() };
	}

	private static PageLayoutGlyphHandler layOutText(GC gc, FontPolicyList fontPolicy, double fontSize, String text,
			double width) throws GraphicsException {
		final PageLayoutGlyphHandler lineHandler = new PageLayoutGlyphHandler(gc);
		lineHandler.setLineAdvance(width);
		final TextLayoutHandler tlf = new TextLayoutHandler(gc, TextBreakingRulesBundle.getRules(null), lineHandler);
		tlf.setFontFamilies(FontFamilyList.SERIF);
		tlf.setFontPolicy(fontPolicy);
		tlf.setFontSize(fontSize);
		tlf.characters(text);
		tlf.flush();
		lineHandler.close();
		return lineHandler;
	}

	/**
	 * Calculates a length.
	 *
	 * @param length
	 * @param ref
	 * @return
	 */
	public static double computeLength(Length length, double ref) {
		if (length.getType() == LengthType.MIXED && ref == LayoutUtils.NONE) {
			return LayoutUtils.NONE;
		}
		return resolve(length.getType(), length.getLength(), length.getRatio(), ref, LayoutUtils.NONE);
	}

	/**
	 * The length of the given type: {@code value} for ABSOLUTE, {@code value * ref} for RELATIVE,
	 * {@code value + ratio * ref} for MIXED and {@code auto} for AUTO. The reference is used as it is: callers that
	 * give {@link #NONE} for an undefined reference test for it themselves.
	 */
	private static double resolve(final LengthType type, final double value, final double ratio, final double ref,
			final double auto) {
		switch (type) {
		case ABSOLUTE:
			return value;
		case RELATIVE:
			return value * ref;
		case MIXED:
			return value + ratio * ref;
		case AUTO:
			return auto;
		default:
			throw new IllegalStateException();
		}
	}

	/**
	 * Calculates insets, treating AUTO as zero.
	 *
	 * @param ainsets
	 * @param insets
	 * @param refSize
	 */
	public static void computeMarginsAutoToZero(AbsoluteInsets ainsets, Insets insets, double refSize) {
		ainsets.top = resolve(insets.getTopType(), insets.getTop(), insets.getTopRatio(), refSize, 0);
		ainsets.right = resolve(insets.getRightType(), insets.getRight(), insets.getRightRatio(), refSize, 0);
		ainsets.bottom = resolve(insets.getBottomType(), insets.getBottom(), insets.getBottomRatio(), refSize, 0);
		ainsets.left = resolve(insets.getLeftType(), insets.getLeft(), insets.getLeftRatio(), refSize, 0);
	}

	/**
	 * The used paddings. A calc() that comes out negative is clamped to 0, as padding cannot be negative (CSS Values 4
	 * 10.12; 2026-12-19, real-site round 76, nsta.org: {@code .wrapper{padding:0 calc(50% - 570px)}} is -221px at 698px,
	 * and the cards ran 165pt past both edges of the paper; Chrome clamps it to 0).
	 */
	public static void computePaddings(AbsoluteInsets ainsets, Insets insets, double refSize) {
		final double top = padding(insets.getTopType(), insets.getTop(), insets.getTopRatio(), refSize);
		final double right = padding(insets.getRightType(), insets.getRight(), insets.getRightRatio(), refSize);
		final double bottom = padding(insets.getBottomType(), insets.getBottom(), insets.getBottomRatio(), refSize);
		final double left = padding(insets.getLeftType(), insets.getLeft(), insets.getLeftRatio(), refSize);
		ainsets.top = Math.max(0, top);
		ainsets.right = Math.max(0, right);
		ainsets.bottom = Math.max(0, bottom);
		ainsets.left = Math.max(0, left);
	}

	/** One side of {@link #computePaddings}; a padding is never auto. */
	private static double padding(final LengthType type, final double value, final double ratio, final double ref) {
		if (type == LengthType.AUTO) {
			throw new IllegalStateException();
		}
		return resolve(type, value, ratio, ref, 0);
	}

	/**
	 * Calculates the width of a Dimension. Returns NaN for AUTO.
	 *
	 * @param size
	 * @param ref
	 * @return
	 */
	public static double computeDimensionWidth(Dimension size, double ref) {
		return dimension(size.getWidthType(), size.getWidth(), size.getWidthRatio(), ref);
	}

	/**
	 * Calculates the height of a Dimension. Returns NaN for AUTO.
	 *
	 * @param size
	 * @param ref
	 * @return
	 */
	public static double computeDimensionHeight(Dimension size, double ref) {
		return dimension(size.getHeightType(), size.getHeight(), size.getHeightRatio(), ref);
	}

	/** One axis of a Dimension: a percentage or calc() of an undefined reference is NONE, as AUTO is. */
	private static double dimension(final LengthType type, final double value, final double ratio, final double ref) {
		if (type.needsReference() && ref == LayoutUtils.NONE) {
			return LayoutUtils.NONE;
		}
		return resolve(type, value, ratio, ref, LayoutUtils.NONE);
	}

	/**
	 * Calculates the line-axis size of a Dimension. Returns NONE for AUTO.
	 *
	 * @param size dimensions
	 * @param flow writing direction determining the axes
	 * @param ref  reference for relative values
	 * @return line-axis size
	 */
	public static double computeDimensionLine(Dimension size, WritingMode flow, double ref) {
		return flow.isVertical() ? computeDimensionHeight(size, ref) : computeDimensionWidth(size, ref);
	}

	/**
	 * Returns the physical X coordinate of a child placed at logical coordinates
	 * (line axis: childLineStart; page axis: childPageStart/childPageEnd)
	 * relative to the parent's physical origin x.
	 *
	 * <h2>Only this method and {@link #drawY} know the page-axis direction</h2>
	 *
	 * <p>
	 * Writing direction consists of <b>two independent attributes</b>:
	 * <b>which physical dimension is the page axis</b> and <b>whether that axis advances positively
	 * or negatively</b>. {@link WritingMode#isVertical()} answers the former and is used throughout
	 * the code, but <b>only this method and {@link #drawY} convert the latter into physical
	 * coordinates across all of main</b> (verified by measurement on 2026-07-25).
	 * </p>
	 *
	 * <table border="1">
	 * <caption>Page-axis dimension and direction</caption>
	 * <tr><th>Writing direction</th><th>Page axis</th><th>Direction</th><th>Added to X</th></tr>
	 * <tr><td>TB (horizontal writing)</td><td>Y</td><td>Positive (top → bottom)</td><td>Line axis only</td></tr>
	 * <tr><td>RL (vertical writing, right → left)</td><td>X</td><td><b>Negative</b></td>
	 * <td>{@code parentPageExtent - childPageEnd}</td></tr>
	 * <tr><td>LR (vertical writing, left → right)</td><td>X</td><td>Positive</td><td>{@code childPageStart}</td></tr>
	 * </table>
	 *
	 * <p>
	 * LR has the same "just add the start" form as TB not by coincidence,
	 * but because both <b>advance in the positive direction</b>.
	 * </p>
	 *
	 * <p>
	 * <b>Do not bypass this method with custom sign calculations.</b>
	 * Handwritten {@code x += parent inner size; x - child pageAxis - child size} is an RL-only
	 * formula and fails for LR (when implementing LR on 2026-07-25, ten handwritten instances
	 * were found across FlowContainer, Floatings, tables, and rescue splitting;
	 * all were consolidated into this method).
	 * </p>
	 *
	 * @param flow             writing direction
	 * @param x                parent's physical X origin
	 * @param parentPageExtent parent's page-axis size
	 * @param childPageStart   child's page-axis start
	 * @param childPageEnd     child's page-axis end (start + child size)
	 * @param childLineStart   child's line-axis start
	 * @return child's physical X coordinate
	 */
	public static double drawX(WritingMode flow, double x, double parentPageExtent, double childPageStart,
			double childPageEnd, double childLineStart) {
		return switch (flow) {
		case TB -> x + childLineStart;
		case RL -> x + parentPageExtent - childPageEnd;
		case LR -> x + childPageStart;
		};
	}

	/**
	 * Returns the page-axis <b>direction</b> (+1 or -1).
	 *
	 * <p>
	 * {@link #drawX} converts "logical position → physical coordinate," but operations that
	 * <b>shift something already in physical coordinates along the page axis</b>
	 * (e.g., cell {@code vertical-align}) need the same direction.
	 * TB and LR are positive; <b>only RL is negative</b>.
	 * Added 2026-07-25 for vertical-lr support; previously, code branched on {@code isVertical()}
	 * and used {@code -=} specifically for RL.
	 * </p>
	 *
	 * @param flow writing direction
	 * @return +1 for a positive page-axis direction, -1 for a negative direction (RL)
	 */
	public static double pageAxisSign(WritingMode flow) {
		return flow == WritingMode.RL ? -1 : 1;
	}

	/**
	 * Returns the physical Y coordinate of a child at a logical position relative to the
	 * parent's physical origin y. See {@link #drawX} for direction handling
	 * (in vertical writing the page axis is X, so Y always depends only on the line axis,
	 * with no difference between RL and LR).
	 *
	 * @param flow           writing direction
	 * @param y              parent's physical Y origin
	 * @param childPageStart child's page-axis start
	 * @param childLineStart child's line-axis start
	 * @return child's physical Y coordinate
	 */
	public static double drawY(WritingMode flow, double y, double childPageStart, double childLineStart) {
		return flow.isVertical() ? y + childLineStart : y + childPageStart;
	}

	/**
	 * Returns the physical start of the logical inline interval {@code [start, end]}.
	 *
	 * <p>
	 * When sideways inline progression is bottom to top, preserves logical positions and reverses
	 * to {@code lineExtent - end} only when converting to physical coordinates.
	 * Normal vertical writing keeps its existing coordinates. To map a point, call with
	 * {@code start == end}. The inverse mapping is the same.
	 * </p>
	 *
	 * @param params     line's layout direction
	 * @param lineExtent physical size of the inline axis
	 * @param start      logical interval start
	 * @param end        logical interval end
	 * @return position from the physical top
	 */
	public static double inlineToPhysical(final AbstractTextParams params, final double lineExtent,
			final double start, final double end) {
		if (params.flow.isVertical()
				&& net.zamasoft.foliojet.layout.box.params.TypesettingMode.isHorizontal(params.flow,
						params.writingModeVariant)
				&& net.zamasoft.foliojet.layout.box.params.TypesettingMode.inlineProgression(params.flow,
						params.writingModeVariant, params.direction)
						== net.zamasoft.foliojet.layout.box.params.TypesettingMode.InlineProgression.BOTTOM_TO_TOP) {
			return lineExtent - end;
		}
		return start;
	}

	public static double computeInsetsTop(Insets insets, double ref) {
		return resolve(insets.getTopType(), insets.getTop(), insets.getTopRatio(), ref, LayoutUtils.NONE);
	}

	public static double computeInsetsLeft(Insets insets, double ref) {
		return resolve(insets.getLeftType(), insets.getLeft(), insets.getLeftRatio(), ref, LayoutUtils.NONE);
	}

	public static double computeInsetsRight(Insets insets, double ref) {
		return resolve(insets.getRightType(), insets.getRight(), insets.getRightRatio(), ref, LayoutUtils.NONE);
	}

	public static double computeInsetsBottom(Insets insets, double ref) {
		return resolve(insets.getBottomType(), insets.getBottom(), insets.getBottomRatio(), ref, LayoutUtils.NONE);
	}

	/**
	 * Captures the containing block's physical percentage bases once, before fragmentation changes its size.
	 * Sizing passes with provisional dimensions must not call this. Continuations share their first fragment's pos;
	 * replay templates preserve a captured value and leave uncaptured values for the actual layout to resolve.
	 */
	public static void recordRelativeOffsetBase(final IBox box, final AbstractContainerBox containerBox) {
		final AbstractStaticPos pos = relativeOffsetPosToRecord(box);
		if (pos != null) {
			pos.relativeOffsetBase = offsetBase(containerBox);
			pos.relativeOffsetWrapper = isRelativeOffsetWrapper(box);
		}
	}

	/** Captures an already resolved physical base, including grid areas whose page size may be indefinite. */
	public static void recordRelativeOffsetBase(final IBox box, final Dimension base) {
		final AbstractStaticPos pos = relativeOffsetPosToRecord(box);
		if (pos != null) {
			pos.relativeOffsetBase = base;
			pos.relativeOffsetWrapper = isRelativeOffsetWrapper(box);
		}
	}

	private static AbstractStaticPos relativeOffsetPosToRecord(final IBox box) {
		if (!(box.getPos() instanceof AbstractStaticPos pos) || pos.relativeOffsetBase != null) {
			return null;
		}
		// Capture authored items too, so a continuation cannot mistake one for a neutral wrapper.
		final boolean item = box instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox
				|| box instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox;
		if (!item && (pos.offset == null
				|| !pos.offset.getXType().needsReference() && !pos.offset.getYType().needsReference())) {
			return null;
		}
		return pos;
	}

	/** Neutral item wrappers carry their parent's bases for the authored element immediately inside them. */
	private static boolean isRelativeOffsetWrapper(final IBox box) {
		return box instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox flex && flex.isNeutralLineFill()
				|| box instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox grid && !grid.isTakeover();
	}

	/** The horizontal relative offset, using the containing block captured during layout, never the draw context. */
	public static double computeOffsetX(final AbstractStaticPos pos) {
		final Offset offset = pos.offset;
		final boolean relative = offset.getXType().needsReference();
		if (relative && (pos.relativeOffsetBase == null || pos.relativeOffsetBase.getWidthType() == LengthType.AUTO)) {
			return 0;
		}
		// Only a percentage or calc() reads the base, which may be missing otherwise.
		return resolve(offset.getXType(), offset.getX(), offset.getXRatio(),
				relative ? pos.relativeOffsetBase.getWidth() : 0, 0);
	}

	/**
	 * The base of a percentage offset of a relatively positioned box (2026-12-06, round 17 of the real-site test): the
	 * containing block's available line size and definite page size, as a percentage of an indefinite page size
	 * is auto (CSS 2.1 §9.3.2). Percentages used to be taken as 0, and a heading centered by
	 * {@code position: relative; top: 50%; transform: translateY(-50%)} in a {@code height: 100vh} section went up by
	 * half its height, off the top of the page (Colorlib's themes).
	 */
	private static Dimension offsetBase(final AbstractContainerBox container) {
		if (container.getPos() instanceof AbstractStaticPos pos && pos.relativeOffsetWrapper) {
			return pos.relativeOffsetBase == null ? Dimension.AUTO_DIMENSION : pos.relativeOffsetBase;
		}
		final boolean vertical = container.getBlockParams().flow.isVertical();
		// 2026-12-07: percentages in columns use the column's line size, also on the physical Y axis.
		final double lineSize = container.getLineSize();
		// Use the whole percentage chain for offsets (2026-12-22, measured round 115 of COPPER 4, nobleflash.com).
		final double fallback = container instanceof FlowBlockBox flow ? flow.getRelativeOffsetPageSize() : Double.NaN;
		final boolean specified = container.isSpecifiedPageSize();
		final boolean definitePage = specified || !Double.isNaN(fallback);
		final double pageSize = specified ? container.getInnerPageExtent(container.getBlockParams().flow)
				: definitePage ? fallback : 0;
		// 2026-12-07: indefinite is not definite zero; a mixed percentage offset must become auto as a whole.
		final LengthType pageType = definitePage ? LengthType.ABSOLUTE : LengthType.AUTO;
		return vertical ? Dimension.create(pageSize, lineSize, pageType, LengthType.ABSOLUTE)
				: Dimension.create(lineSize, pageSize, LengthType.ABSOLUTE, pageType);
	}

	/** The vertical relative offset; a percentage with an indefinite base makes the whole offset auto. */
	public static double computeOffsetY(final AbstractStaticPos pos) {
		final Offset offset = pos.offset;
		final boolean relative = offset.getYType().needsReference();
		if (relative && (pos.relativeOffsetBase == null || pos.relativeOffsetBase.getHeightType() == LengthType.AUTO)) {
			return 0;
		}
		// Only a percentage or calc() reads the base, which may be missing otherwise.
		return resolve(offset.getYType(), offset.getY(), offset.getYRatio(),
				relative ? pos.relativeOffsetBase.getHeight() : 0, 0);
	}

	/**
	 * How far a relative offset and a transform move the box along the page axis of a writing mode when it is drawn,
	 * towards the page's end. A transform counts when it only moves the box, by a length.
	 */
	public static double drawnPageShift(final IBox box, final WritingMode flow) {
		final boolean vertical = flow.isVertical();
		double shift = 0;
		if (box.getPos() instanceof AbstractStaticPos pos && pos.offset != null) {
			shift = vertical ? computeOffsetX(pos) : computeOffsetY(pos);
		}
		final Params params = box.getParams();
		if (params.transform.getType() == AffineTransform.TYPE_TRANSLATION && params.transformTxRatio == 0
				&& params.transformTyRatio == 0 && params.transformTxRatioH == 0 && params.transformTyRatioW == 0) {
			shift += vertical ? params.transform.getTranslateX() : params.transform.getTranslateY();
		}
		return flow == WritingMode.RL ? -shift : shift;
	}

	public static void calculateReplacedSize(Builder builder, AbstractReplacedBox replacedBox) {
		if (!builder.isTwoPass()) {
			recordRelativeOffsetBase(replacedBox, builder.getFlowBox());
		}
		//
		// ■ Width and height calculation
		//
		double refWidth, refHeight, refMaxWidth, refMaxHeight;
		final AbstractContainerBox containerBox = builder.getFlowBox();
		final BlockParams params = containerBox.getBlockParams();
		final double lineSize = containerBox.getLineSize();
		// The inner flow of position:relative also serves as a context box for absolute positioning,
		// but remains the containing block for normal-flow replaced elements.
		// Search the context side only when the root at the builder boundary is itself the context;
		// do not omit definite sizes held by nested contexts from the flow search.
		final boolean rootContext = containerBox == builder.getRootBox()
				&& containerBox == builder.getContextBox();
		// The neutral wrapper of a flex item is not the element's containing block: its padding resolves against the
		// flex container, as the wrapper's own insets do (2026-10-10)
		final double insetBase = net.zamasoft.foliojet.layout.box.impl.FlexItemBox.elementInsetBase(containerBox,
				lineSize);
		replacedBox.calculateFrame(insetBase);
		if (params.flow.isVertical()) {
			// Vertical writing
			AbstractContainerBox box;
			if (rootContext) {
				box = builder.getFixedWidthContextBox();
			} else {
				box = builder.getFixedWidthFlowBox();
			}
			if (box == null) {
				if (builder.getContextBox().getType() == BoxType.TABLE_CELL && builder instanceof BlockBuilder) {
					// When a page break occurred inside a cell
					return;
				}
				refMaxWidth = refWidth = LayoutUtils.NONE;
				refMaxHeight = refHeight = LayoutUtils.NONE;
			} else {
				refWidth = box.getType()== BoxType.PAGE ? LayoutUtils.NONE : pageAxisReference(box, true);
				refMaxWidth = pageAxisReference(box, true);
				// Find a flow when line width is unreliable because this is not normal flow
				if (builder.isTwoPass()) {
					refMaxHeight =refHeight = LayoutUtils.NONE;
				} else if (containerBox.getPos().getType() != PosType.FLOW
						&& containerBox.getPos().getType() != PosType.FLOAT
						&& containerBox.getPos().getType() != PosType.TABLE_CELL
						&& !sizedShrinkToFitRoot(builder, containerBox)) {
					if (rootContext) {
						box = builder.getFixedHeightContextBox();
					} else {
						box = builder.getFixedHeightFlowBox();
					}
					if (box == null) {
						refMaxHeight =refHeight = LayoutUtils.NONE;
					} else {
						refMaxHeight =refHeight = box.getLineSize();
					}
				} else {
					refMaxHeight =refHeight = lineSize;
				}
			}
		} else {
			// Horizontal writing
			AbstractContainerBox box;
			if (rootContext) {
				box = builder.getFixedHeightContextBox();
			} else {
				box = builder.getFixedHeightFlowBox();
			}
			if (box == null) {
				if (builder.getContextBox().getType() == BoxType.TABLE_CELL && builder instanceof BlockBuilder) {
					// When a page break occurred inside a cell
					return;
				}
				refMaxHeight = refHeight = LayoutUtils.NONE;
				refMaxWidth = refWidth = LayoutUtils.NONE;
			} else {
				refHeight = box.getType()== BoxType.PAGE ? LayoutUtils.NONE : pageAxisReference(box, false);
				refMaxHeight = pageAxisReference(box, false);
				// Find a flow when line width is unreliable because this is not normal flow
				if (builder.isTwoPass()) {
					refMaxWidth = refWidth = LayoutUtils.NONE;
				} else if (containerBox.getPos().getType() != PosType.FLOW
						&& containerBox.getPos().getType() != PosType.FLOAT
						&& containerBox.getPos().getType() != PosType.TABLE_CELL
						&& !sizedShrinkToFitRoot(builder, containerBox)) {
					if (rootContext) {
						box = builder.getFixedWidthContextBox();
					} else {
						box = builder.getFixedWidthFlowBox();
					}
					if (box == null) {
						refMaxWidth = refWidth = LayoutUtils.NONE;
					} else {
						refMaxWidth = refWidth = box.getLineSize();
					}
				} else {
					refMaxWidth = refWidth = lineSize;
				}
			}
		}
		// A line-axis percentage against the scratch page's line is cyclic in the max-content measurement and counts as
		// auto: the natural size (2026-10-09). In the min-content one it resolves against 0, as compressible replaced
		// elements contribute 0 (CSS Sizing 3 §5.2). Resolved against 10^6, a width: 100% image made its inline-block
		// as wide as the page.
		if (net.zamasoft.foliojet.layout.sizing.CyclicPercent.maxContent()) {
			if (params.flow.isVertical()) {
				if (net.zamasoft.foliojet.layout.sizing.CyclicPercent.cyclic(refHeight)) {
					refMaxHeight = refHeight = LayoutUtils.NONE;
				}
			} else if (net.zamasoft.foliojet.layout.sizing.CyclicPercent.cyclic(refWidth)) {
				refMaxWidth = refWidth = LayoutUtils.NONE;
			}
		}
		// A page-axis percentage needs a containing block of definite page-axis size (CSS 2.1 §10.5); in one of auto
		// size it counts as auto, the natural size or the ratio (2026-11-26). The nearest ancestor of a specified size
		// stood in: an icon's svg of height: 100% in an auto-high block took the height of a box of height: 100vh far
		// above it (BBC Sport's search box, 540pt high, its table pushed off the page).
		if (builder instanceof net.zamasoft.foliojet.layout.builder.impl.TwoPassBlockBuilder measuring
				&& !isRelativeOffsetWrapper(containerBox)) {
			// Nothing measured has its page-axis size yet (2026-12-25, measured rounds 120 and 124 of COPPER 4)
			final double page = measuring.getDefinitePage();
			if (params.flow.isVertical()) {
				refMaxWidth = refWidth = page;
			} else {
				refMaxHeight = refHeight = page;
			}
		} else if (containerBox instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox
				|| containerBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox) {
			// The item itself (or the area/container behind a neutral wrapper) is the containing block.
			// Never skip it for a taller ancestor while its size is still auto
			// (2026-12-20, real-site round 99, symbl.cc: the image covered the label).
			final Dimension base = offsetBase(containerBox);
			final double page = base.getPageType(params.flow) == LengthType.ABSOLUTE
					? base.getPageLength(params.flow) : NONE;
			if (params.flow.isVertical()) {
				refMaxWidth = refWidth = page;
			} else {
				refMaxHeight = refHeight = page;
			}
		} else if (containerBox instanceof net.zamasoft.foliojet.layout.box.impl.TableCellBox cell) {
			final double page = cellPageBase(cell);
			if (params.flow.isVertical()) {
				refMaxWidth = refWidth = page;
			} else {
				refMaxHeight = refHeight = page;
			}
		} else if (!pageAxisDefinite(containerBox)) {
			if (params.flow.isVertical()) {
				refMaxWidth = refWidth = LayoutUtils.NONE;
			} else {
				refMaxHeight = refHeight = LayoutUtils.NONE;
			}
		}
		final net.zamasoft.foliojet.layout.box.params.ReplacedParams rp = replacedBox.getReplacedParams();
		if (rp.flow.isVertical() == params.flow.isVertical() && rp.size.getWidthType() == LengthType.AUTO
				&& rp.size.getHeightType() == LengthType.AUTO
				&& LayoutUtils.isNone(params.flow.isVertical() ? refHeight : refWidth)) {
			// While the line is measured, an auto size needs no basis along the page axis either: an SVG of no size of its
			// own in a line contributes nothing whatever the height of its block (2026-12-25, measured round 126,
			// hianime.ro: an icon in a span of 20 x 20px made the floated bar as wide as its viewBox, 384pt)
			if (params.flow.isVertical()) {
				refWidth = LayoutUtils.NONE;
			} else {
				refHeight = LayoutUtils.NONE;
			}
		}
		// Fill the neutral wrapper (flex item) along the line axis (2026-08-09). The wrapper has
		// already resolved authored percentages against the flex container (NeutralTransfer), so
		// reapplying the same percentage to the wrapper's inner size in the child applies it twice
		// (width:50% shrinks to the equivalent of 25%). Replace the percentage reference so the child's
		// expression returns exactly the wrapper's inner size; 100% is a fixed point, unchanged. Absolute lengths
		// are not applied twice, so leave them alone.
		// The wrapper is the element's border box and holds its margins (NeutralTransfer, 2026-10-10): the element
		// leaves its own margins out, and for content-box its border and padding come off the wrapper's inner size
		final net.zamasoft.foliojet.layout.box.impl.FlexItemBox wrapper = containerBox
				instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox item && item.isNeutralLineFill() ? item : null;
		double definiteWidth = LayoutUtils.NONE, definiteHeight = LayoutUtils.NONE;
		final double itemLimit = wrapper != null ? LayoutUtils.NONE : stretchedItemLimit(containerBox);
		if (!LayoutUtils.isNone(itemLimit)) {
			if (params.flow.isVertical()) {
				refMaxWidth = LayoutUtils.isNone(refMaxWidth) ? itemLimit : refMaxWidth;
			} else {
				refMaxHeight = LayoutUtils.isNone(refMaxHeight) ? itemLimit : refMaxHeight;
			}
		}
		if (wrapper != null) {
			wrapper.setReplacedChild(replacedBox);
			final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = replacedBox.getFrame();
			frame.margin.top = frame.margin.right = frame.margin.bottom = frame.margin.left = 0;
			final double stretched = wrapper.getStretchedPage();
			if (stretched > 0) {
				// Stretched in a single-line row of a definite page-axis size (2026-12-01, FlexItemBox.stretchedPage):
				// the size along the page axis is decided before the line's, which the ratio then gives
				final boolean borderBox = replacedBox.getReplacedParams().boxSizing == BoxSizingMode.BORDER_BOX;
				if (params.flow.isVertical()) {
					definiteWidth = borderBox ? stretched : Math.max(0, stretched - frame.getBorderWidth());
				} else {
					definiteHeight = borderBox ? stretched : Math.max(0, stretched - frame.getBorderHeight());
				}
			}
			if (!LayoutUtils.isNone(wrapper.getPageBase())) {
				// Percentages along the page axis are of the flex container (FlexItemBox.pageBase)
				if (params.flow.isVertical()) {
					refWidth = refMaxWidth = wrapper.getPageBase();
				} else {
					refHeight = refMaxHeight = wrapper.getPageBase();
				}
			}
			// Keep the unresolved line-axis reference during intrinsic measurement (2026-12-08, round 20,
			// mariadb-mysql-compatibility-guide: the header logo disappeared). The wrapper is not sized yet;
			// its initial zero must not replace NONE. Only final layout avoids applying the percentage twice.
			if (!builder.isTwoPass()) {
				final Dimension size = replacedBox.getReplacedParams().size;
				final boolean borderBox = replacedBox.getReplacedParams().boxSizing == BoxSizingMode.BORDER_BOX;
				if (params.flow.isVertical()) {
					final double innerHeight = withoutBox(containerBox.getInnerHeight(),
							borderBox ? 0 : frame.getBorderHeight());
					if (size.getHeightType() == LengthType.RELATIVE && size.getHeight() != 0) {
						refHeight = refMaxHeight = innerHeight / size.getHeight();
					} else if (size.getHeightType() == LengthType.MIXED && size.getHeightRatio() != 0) {
						refHeight = refMaxHeight = (innerHeight - size.getHeight()) / size.getHeightRatio();
					}
				} else {
					final double innerWidth = withoutBox(containerBox.getInnerWidth(), borderBox ? 0 : frame.getBorderWidth());
					if (size.getWidthType() == LengthType.RELATIVE && size.getWidth() != 0) {
						refWidth = refMaxWidth = innerWidth / size.getWidth();
					} else if (size.getWidthType() == LengthType.MIXED && size.getWidthRatio() != 0) {
						refWidth = refMaxWidth = (innerWidth - size.getWidth()) / size.getWidthRatio();
					}
				}
			}
		}
		replacedBox.calculateSize(refWidth, refHeight, refMaxWidth, refMaxHeight, definiteWidth, definiteHeight);
		if (!LayoutUtils.isNone(itemLimit) && LayoutUtils.isNone(params.flow.isVertical() ? refWidth : refHeight)
				&& replacedBox.getReplacedParams().size.getPageType(params.flow).needsReference()
				&& replacedBox.getPageExtent(params.flow) > itemLimit) {
			// Higher than the item can be, which then is as high as its maximum and the basis of the percentage
			replacedBox.calculateSize(params.flow.isVertical() ? itemLimit : refWidth,
					params.flow.isVertical() ? refHeight : itemLimit, refMaxWidth, refMaxHeight);
		}
		if (wrapper != null && !builder.isTwoPass()
				&& (wrapper.isReplacedMainFill() || wrapper.isReplacedCrossFill())) {
			// In a row the flex algorithm sized the wrapper, its constraints included: the element fills it along the
			// main axis, whatever its own width, as the flex item itself does in Chrome (2026-10-10). Its own
			// percentages resolved again against the wrapper shrank it (max-width: 35% of its own item), and with a
			// flex-basis, flex-grow or flex-shrink an absolute width stayed as it was beside the item's size. In a
			// column the wrapper's width is the item's cross size, stretched or from the element's width and limits:
			// left to calculateSize, width 40pt, height 80pt and min-height: 90% took CSS 2.1's ratio-keeping table and
			// came out 45 x 90 (Chrome 40 x 90)
			final boolean vertical = params.flow.isVertical();
			final double inner = vertical ? containerBox.getInnerHeight() : containerBox.getInnerWidth();
			if (!LayoutUtils.isNone(inner)) {
				final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = replacedBox.getFrame();
				replacedBox.fillLine(vertical,
						Math.max(0, inner - (vertical ? frame.getBorderHeight() : frame.getBorderWidth())),
						vertical ? refWidth : refHeight, vertical ? refMaxWidth : refMaxHeight);
			}
		}
	}

	/**
	 * The page-axis size a replaced element in a table cell takes its percentages of: the cell's own specified length,
	 * else NONE, as auto (2026-12-25, measured round 122 of COPPER 4). The row is as high as its content, so the size
	 * of the cell is known only after it. The height the cell or the table had so far, 0, made every picture of
	 * {@code height: 100%} or {@code max-height: 100%} vanish where one of them has a height
	 * (kusurinomadoguchi.com: the logo in a {@code display: table} circle).
	 */
	private static double cellPageBase(final net.zamasoft.foliojet.layout.box.impl.TableCellBox cell) {
		final BlockParams params = cell.getBlockParams();
		if (params.size.getPageType(params.flow) != LengthType.ABSOLUTE) {
			return NONE;
		}
		return Math.max(0, params.size.getPageLength(params.flow) - (params.boxSizing == BoxSizingMode.BORDER_BOX
				? cell.getFrame().getBorderPageExtent(params.flow)
				: 0));
	}

	/**
	 * The inner page-axis size of the flow a builder is in, when it is definite, else NONE: of a laid out box its own,
	 * of a measured one ({@code TwoPassBlockBuilder}) what the styles say.
	 */
	public static double definitePage(final Builder builder) {
		if (builder instanceof net.zamasoft.foliojet.layout.builder.impl.TwoPassBlockBuilder measuring) {
			return measuring.getDefinitePage();
		}
		final AbstractContainerBox box = builder.getFlowBox();
		final Dimension base = offsetBase(box);
		final WritingMode flow = box.getBlockParams().flow;
		return base.getPageType(flow) == LengthType.ABSOLUTE ? base.getPageLength(flow) : NONE;
	}

	/**
	 * The inner page-axis size a box being measured will have, when it is definite, by its style and that of its
	 * containing block; else NONE (2026-12-25, measured rounds 120 and 124 of COPPER 4). Measuring sets the line axis of
	 * boxes only, and the 0 of the other one stood for it: a logo of height: 100% or max-height: 100% in a link of
	 * height: 48px, or a block of height: 100%, in a flex item, a grid column or a float had no width, and was not drawn
	 * (egger.com, msg.group).
	 *
	 * @param container the box that holds it, or null
	 * @param base      the definite inner page-axis size of {@code container}, or NONE
	 */
	public static double definitePage(final AbstractContainerBox box, final AbstractContainerBox container, final double base) {
		if (isRelativeOffsetWrapper(box)) {
			return base;
		}
		final BlockParams params = box.getBlockParams();
		final WritingMode flow = params.flow;
		final double percent = container == null || container.getBlockParams().flow.isVertical() != flow.isVertical()
				|| box instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox
				|| box instanceof net.zamasoft.foliojet.layout.box.impl.TableCellBox ? NONE : base;
		final double frame = container == null ? box.getFrame().getBorderPageExtent(flow)
				: net.zamasoft.foliojet.layout.box.impl.FlexItemBox.framePage(container, params.frame, flow);
		final double outside = params.boxSizing == BoxSizingMode.BORDER_BOX ? frame : 0;
		final LengthType type = params.size.getPageType(flow);
		double page;
		if (type == LengthType.ABSOLUTE || type.needsReference() && !isNone(percent)
				&& !(box instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox)) {
			page = pageLimit(params.size, flow, percent, 0) - outside;
		} else if (box instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox absolute) {
			return absolute.getDefinitePageAxis();
		} else if (type == LengthType.AUTO && box instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox item
				&& item.getStretchedPage() > 0) {
			// (the border box)
			return Math.max(0, item.getStretchedPage() - frame);
		} else {
			return NONE;
		}
		page = Math.min(page, pageLimit(params.maxSize, flow, percent, Double.POSITIVE_INFINITY) - outside);
		page = Math.max(page, pageLimit(params.minSize, flow, percent, 0) - outside);
		return Math.max(0, page);
	}

	/**
	 * The inner page-axis size a flex or grid item stretched in its row can have at most, by a maximum of its own that
	 * is a length; NONE for any other box. The stretched size is definite for the percentages in the item (Flexbox
	 * §9.8, CSS Grid §6.2), but it is known only after them: a picture of {@code max-height: 100%} in an item of
	 * {@code max-height: 485px; overflow: hidden} was laid out at its full size and lost its lower third (2026-12-25,
	 * measured round 120 of COPPER 4). A picture that reaches the maximum makes the item as high as that.
	 */
	private static double stretchedItemLimit(final AbstractContainerBox container) {
		final boolean stretched = container instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox grid
				? grid.isStretchedPage()
				: container instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox flex && flex.isStretchedCross();
		final BlockParams params = container.getBlockParams();
		if (!stretched || container.isSpecifiedPageSize()
				|| params.maxSize.getPageType(params.flow) != LengthType.ABSOLUTE) {
			return NONE;
		}
		return Math.max(0, params.maxSize.getPageLength(params.flow) - (params.boxSizing == BoxSizingMode.BORDER_BOX
				? container.getFrame().getBorderPageExtent(params.flow)
				: 0));
	}

	/** The inner size of a flex item's wrapper less its replaced child's border and padding; NONE stays NONE. */
	private static double withoutBox(final double inner, final double box) {
		return LayoutUtils.isNone(inner) ? inner : inner - box;
	}

	/**
	 * Whether the container is the root of a single-pass builder laying out the content of an inline-block or an
	 * absolutely positioned box, whose size is then determined (2026-10-09). Its inner size, not the nearest ancestor
	 * with a specified size, is the percentage basis: a width: 100% image in an inline-block was as wide as the page
	 * (CSS Sizing 3 §5.2). Floats are already in the list of the caller.
	 */
	private static boolean sizedShrinkToFitRoot(final Builder builder, final AbstractContainerBox containerBox) {
		if (builder.isTwoPass() || containerBox != builder.getRootBox()) {
			return false;
		}
		final PosType type = containerBox.getPos().getType();
		return type == PosType.INLINE || type == PosType.ABSOLUTE;
	}

	/**
	 * Containing block's inner page-axis size used as the percentage-size reference for replaced elements
	 * (2026-10-04). An absolutely positioned box of auto size has only the content so far as its inner size
	 * during layout, so use a size determined independently of the content
	 * (if unavailable, resolve as NONE=auto). Using the inner size directly as the reference made
	 * {@code height: 100%} images zero-sized and invisible.
	 */
	/**
	 * A min or max page-axis size: an absolute length, a percentage or calc() of {@code base} when it is known (not NaN),
	 * {@code fallback} otherwise (2026-12-13).
	 */
	public static double pageLimit(final net.zamasoft.foliojet.layout.box.params.Dimension limit,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow, final double base, final double fallback) {
		final LengthType type = limit.getPageType(flow);
		if (type.needsReference() && !(base >= 0)) {
			return fallback;
		}
		return resolve(type, limit.getPageLength(flow), limit.getPageRatio(flow), base, fallback);
	}

	/**
	 * Whether a replaced element's page-axis percentages have a basis in its containing block (2026-11-26,
	 * {@link #calculateReplacedSize}). Blocks in the flow, floats, inline-blocks and absolutely positioned boxes of
	 * auto page-axis size defer them, and flex items not made definite by their container
	 * ({@code FlexItemBox.contentPageDefinite}). The rest keep the nearest box of a specified size as before: the page,
	 * grid items, table cells, a flex item's neutral wrapper (its own rules follow) and the areas of footnotes, page
	 * floats and margin notes. An inline-block's own percentage page-axis size takes the same gate
	 * ({@code AbstractStaticBlockBox.shrinkToFit}, 2026-12-05).
	 */
	public static boolean pageAxisDefinite(final AbstractContainerBox containerBox) {
		if (containerBox.isSpecifiedPageSize()) {
			// A length, or a percentage of a definite containing block (html, body { height: 100% } and what is in
			// them); not one of an auto-high one
			return true;
		}
		if (containerBox instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox) {
			// Definite by a size of its own or by insets at both ends (isSpecifiedPageSize above), and by nothing else
			// (2026-12-24, real-site A/B, hyperx.com). It counted as definite whatever its size: an inline-block of
			// height: 100% in a badge of top: -9px; min-height: 23px took the height of the page, and the badge was
			// drawn as a wedge 770pt long (Chrome takes auto; replaced elements already did, by the box's own
			// definite size).
			return false;
		}
		if (containerBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox item) {
			return item.isNeutralLineFill() || item.isContentPageDefinite();
		}
		if (containerBox instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox) {
			return true;
		}
		final net.zamasoft.foliojet.layout.box.params.Pos pos = containerBox.getPos();
		if (pos instanceof net.zamasoft.foliojet.layout.box.params.FootnotePos
				|| pos instanceof net.zamasoft.foliojet.layout.box.params.PageFloatPos
				|| pos instanceof net.zamasoft.foliojet.layout.box.params.PageMarginNotePos) {
			return true;
		}
		final PosType type = pos.getType();
		return type != PosType.FLOW && type != PosType.FLOAT && type != PosType.INLINE;
	}

	private static double pageAxisReference(final AbstractContainerBox box, final boolean vertical) {
		if (box instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox absolute
				&& absolute.getBlockParams().flow.isVertical() == vertical) {
			return absolute.getDefinitePageAxis();
		}
		return vertical ? box.getInnerWidth() : box.getInnerHeight();
	}

	public static double getMaxAdvance(final AbstractContainerBox box) {
		final BlockParams params = box.getBlockParams();
		final double lineSize;
		if (params.flow.isVertical()) {
			// Vertical writing
			lineSize = box.getInnerHeight();
		} else {
			// Horizontal writing
			lineSize = box.getInnerWidth();
		}
		return lineSize;
	}

	/**
	 * Minimum <b>used value</b> of {@code column-width} (1 px = 0.75 pt).
	 *
	 * <p>
	 * css-multicol-1 §3.1 states that "{@code column-width:0} is valid as a specified and computed value,
	 * but <b>the used value never falls below 1 px</b>." Actual browsers behave the same way.
	 * </p>
	 *
	 * <p>
	 * This concerns <b>termination, not appearance</b>. Allowing zero causes division by zero in
	 * {@link #getColumnCount}, attempts to create {@code (int)Infinity} = 2,147,483,647 columns,
	 * and effectively never terminates (WPT {@code css-multicol/zero-column-width-layout.html}).
	 * </p>
	 */
	private static final double MIN_COLUMN_WIDTH = 0.75;

	public static int getColumnCount(final AbstractContainerBox box) {
		final BlockParams params = box.getBlockParams();
		if (LayoutUtils.isNone(params.columns.width)) {
			return params.columns.count;
		}
		final double lineSize = LayoutUtils.getMaxAdvance(box);
		// Apply the used-value minimum before dividing (see {@link #MIN_COLUMN_WIDTH}).
		// Since gap cannot be negative, the divisor is now always positive
		final double width = Math.max(params.columns.width, MIN_COLUMN_WIDTH);
		if (width >= lineSize) {
			return 1;
		}
		final int count = (int) Math.floor((lineSize + params.columns.gap) / (width + params.columns.gap));
		// The branch above has width < lineSize, so count should be >= 1, but
		// ensure it cannot become zero or negative when lineSize is NaN or huge
		// because callers interpret a column count of zero as "not multi-column," changing the meaning
		return Math.max(1, count);
	}


}
