package net.zamasoft.foliojet.layout.sizing;

import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * Intrinsic sizes (sizes derived from content).
 * <ul>
 * <li>minContent — Min-content size (line-axis size of the longest unbreakable run)</li>
 * <li>maxContent — Max-content size (line-axis size when laid out without wrapping)</li>
 * <li>minPage — Minimum page-axis size</li>
 * <li>columnInflated — Whether {@code minContent} includes <b>multiplication by the column count</b></li>
 * <li>maxContentPage — Page-axis size laid out at the max-content line size: the lines a forced break or a block ends,
 * stacked. What content of the other axis takes of its parent's line axis (2026-10-27, triage §113: taken as
 * {@code minPage}, the thickest one line, a vertical heading of two lines in a horizontal table ran into the next cell).
 * {@code minPage} where not measured.</li>
 * </ul>
 *
 * <p>
 * <b>Why {@code columnInflated} is needed</b> (2026-07-28).
 * The min-content size of multi-column layout is "column count × content's min-content size + gaps";
 * nesting multiplies these factors. Using this as the {@code fit-content} lower bound can
 * <b>exceed the paper's line-axis size without limit</b>: four columns alone multiply it by four.
 * But <b>columns can be narrowed</b> (simply divide the line-axis space by the column count again),
 * so this lower bound need not be honored.
 * </p>
 *
 * <p>
 * In contrast, min-content sizes from <b>indivisible boxes explicitly specified by the author</b>,
 * such as an image with {@code height:150mm}, should be honored: shrinking to fit the paper
 * only makes their content overflow further. The values alone cannot distinguish these cases,
 * so <b>measurement records and carries whether multiplication by the column count took effect</b>.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public record IntrinsicSizes(double minContent, double maxContent, double minPage, boolean columnInflated,
		double maxContentPage) {
	public static final IntrinsicSizes ZERO = new IntrinsicSizes(0, 0, 0);

	/**
	 * These sizes of the content of a flex or grid item that is itself the box of {@code params}: for a form control of
	 * a percentage width, nothing for the min-content and its natural width for the max-content (compressible, CSS Sizing
	 * 3 §5.2.2), as the measurement counts one inside another box. {@code input{width: 100%}} counted its placeholder,
	 * so a search form in a flex header could not shrink and pushed the buttons after it past the paper (2026-12-25,
	 * measured round 120 of COPPER 4).
	 */
	public IntrinsicSizes ofItem(final BlockParams params) {
		return params.naturalLineSize > 0 && params.size.getLineType(params.flow).needsReference()
				? new IntrinsicSizes(0, params.naturalLineSize, this.minPage, false, this.maxContentPage)
				: this;
	}

	/**
	 * These sizes of the content of a flex or grid item that is, or for a wrapper holds, the box of {@code params}, when
	 * its {@code aspect-ratio} and a definite page-axis size give its line-axis size (CSS Sizing 4 §5.1, CSS Flexbox
	 * §9.2 3B): both are that size, though not less than the content's own min-content where the automatic minimum holds
	 * ({@code autoMin}). Taken from the content alone, the photos of a row, absolutely positioned in
	 * boxes of {@code height: 15.5rem; aspect-ratio: 1.33}, had no width and were not drawn (2026-12-25, real-site
	 * round 117, unobravo.com).
	 *
	 * @param base      what a percentage of the page axis is of, NaN if indefinite
	 * @param stretched the border-box size the item is stretched to along the page axis, NaN if it is not
	 * @param wrapped   whether these sizes take in the box's own margins, border and padding
	 */
	public IntrinsicSizes throughRatio(final BlockParams params, final double base, final double stretched,
			final boolean autoMin, final boolean wrapped) {
		final WritingMode flow = params.flow;
		if (!(params.aspectRatio > 0) || params.size.getLineType(flow) != LengthType.AUTO
				|| params.getType() == net.zamasoft.foliojet.layout.box.params.ParamsType.TABLE) {
			return this;
		}
		final boolean vertical = flow.isVertical(), borderBox = params.boxSizing == BoxSizingMode.BORDER_BOX;
		final double lineFrame = frame(params, !vertical), pageFrame = frame(params, vertical);
		// On the scale of the box-sizing, which the ratio is of too
		double page;
		switch (params.size.getPageType(flow)) {
		case AUTO:
			page = borderBox ? stretched : stretched - pageFrame;
			break;
		case ABSOLUTE:
			page = params.size.getPageLength(flow);
			break;
		default:
			page = !(base > 0) ? Double.NaN
					: vertical ? LayoutUtils.computeDimensionWidth(params.size, base)
							: LayoutUtils.computeDimensionHeight(params.size, base);
			break;
		}
		if (!(page > 0)) {
			return this;
		}
		if (params.maxSize.getPageType(flow) == LengthType.ABSOLUTE) {
			page = Math.min(page, params.maxSize.getPageLength(flow));
		}
		if (params.minSize.getPageType(flow) == LengthType.ABSOLUTE) {
			page = Math.max(page, params.minSize.getPageLength(flow));
		}
		double line = vertical ? page / params.aspectRatio : page * params.aspectRatio;
		line = Math.max(0, borderBox ? line - lineFrame : line);
		if (wrapped) {
			final Insets margin = params.frame.margin;
			line += lineFrame + (vertical
					? absolute(margin.getTop(), margin.getTopType()) + absolute(margin.getBottom(), margin.getBottomType())
					: absolute(margin.getLeft(), margin.getLeftType()) + absolute(margin.getRight(), margin.getRightType()));
		}
		if (autoMin && !params.overflow.isScrollContainer()) {
			line = Math.max(line, this.minContent);
		}
		return new IntrinsicSizes(line, line, this.minPage, false, this.maxContentPage);
	}

	/** The content size of a box along the page axis by a length of its own, NaN for any other size. */
	public static double contentPage(final BlockParams params) {
		if (params.size.getPageType(params.flow) != LengthType.ABSOLUTE) {
			return Double.NaN;
		}
		final double page = params.size.getPageLength(params.flow);
		return params.boxSizing == BoxSizingMode.BORDER_BOX
				? Math.max(0, page - frame(params, params.flow.isVertical()))
				: page;
	}

	/** The absolute border and padding along the width, or the height. */
	private static double frame(final BlockParams params, final boolean width) {
		final Insets padding = params.frame.padding;
		return width
				? params.frame.border.getFrameWidth() + absolute(padding.getLeft(), padding.getLeftType())
						+ absolute(padding.getRight(), padding.getRightType())
				: params.frame.border.getFrameHeight() + absolute(padding.getTop(), padding.getTopType())
						+ absolute(padding.getBottom(), padding.getBottomType());
	}

	private static double absolute(final double value, final LengthType type) {
		return type == LengthType.ABSOLUTE ? value : 0;
	}

	/** Intrinsic sizes without multiplication by the column count ({@code columnInflated = false}). */
	public IntrinsicSizes(final double minContent, final double maxContent, final double minPage) {
		this(minContent, maxContent, minPage, false);
	}

	/** Intrinsic sizes without a measured {@code maxContentPage} ({@code minPage}). */
	public IntrinsicSizes(final double minContent, final double maxContent, final double minPage,
			final boolean columnInflated) {
		this(minContent, maxContent, minPage, columnInflated, minPage);
	}
}
