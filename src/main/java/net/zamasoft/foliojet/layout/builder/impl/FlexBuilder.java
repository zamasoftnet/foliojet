package net.zamasoft.foliojet.layout.builder.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import net.zamasoft.foliojet.layout.box.impl.FlexBox;
import net.zamasoft.foliojet.layout.box.impl.FlexItemBox;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.BoxAlignment;
import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.FlexContentAlignment;
import net.zamasoft.foliojet.layout.box.params.FlexItemSpec;
import net.zamasoft.foliojet.layout.box.params.FlexParams;
import net.zamasoft.foliojet.layout.box.params.FlexWrap;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.RectFrame;
import net.zamasoft.foliojet.layout.box.params.ReplacedParams;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.builder.Builder;
import net.zamasoft.foliojet.layout.builder.LayoutContext;
import net.zamasoft.foliojet.layout.builder.LayoutStack;
import net.zamasoft.foliojet.layout.builder.RetainedFlex;
import net.zamasoft.foliojet.layout.fragment.ContinuationStats;
import net.zamasoft.foliojet.layout.fragment.LayoutSource;
import net.zamasoft.foliojet.layout.sizing.FlexItemMetrics;
import net.zamasoft.foliojet.layout.sizing.FlexItemMetricsResolver;
import net.zamasoft.foliojet.layout.sizing.FlexLengthResolver;
import net.zamasoft.foliojet.layout.sizing.FlexLineBreaker;
import net.zamasoft.foliojet.layout.sizing.IntrinsicSizes;
import net.zamasoft.foliojet.layout.sizing.Sizing;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * Coordinator for Flex construction (2026-08-02; like {@code GridBuilder}, it is pushed onto
 * {@code DocumentBuilder.builderStack} but is not a {@code Builder}).
 * Opens a {@link FlexItemBox} and item builder (TwoPass recording) for each direct child,
 * then resolves §9.7 and places the items at Flex end.
 *
 * <p>
 * The bind structure is shared by row/column. {@link MainAxis} centralizes their main-axis
 * differences (logical accessors for Dimension/Insets/frame). The 2026-08-02 unification
 * replaced duplicate bindLines/bindColumn implementations with shared measurement
 * ({@link #buildMetrics}), line breaking ({@link #breakMainLines}), §9.7 application
 * ({@link #resolveMainSizes}), cross-axis distribution ({@link #distributeCross}), and
 * main-axis distribution ({@link MainDistribution}). The remaining differences are the
 * physical placement mapping (row uses line offset for the main axis and addFlow for cross;
 * column reverses them) and row-only measured cross sizes (post-bind stretch, §9.4, and
 * auto margins). {@link #placeRow}/{@link #placeColumn} handle these respectively.
 * </p>
 *
 * <p>
 * Content-dependent column basis (auto-height items) is permanently outside the subset. The classifier falls back
 * to a single column for the entire container (per-item fallback is prohibited).
 * </p>
 */
public final class FlexBuilder implements RetainedFlex, net.zamasoft.foliojet.layout.builder.ItemCoordinator {

	/** Total items constructed, not the number of TwoPass body records. */
	public static final AtomicLong FLEX_ITEM_RECORDS = new AtomicLong();

	/** Number of bound items (including fallback paths). */
	public static final AtomicLong FLEX_ITEM_BINDS = new AtomicLong();

	/** Number of empty anonymous items discarded. */
	public static final AtomicLong FLEX_ITEM_EMPTY_ANON_DROPS = new AtomicLong();

	/** Container fallbacks due to column basis:content. */
	public static final AtomicLong FLEX_COLUMN_FALLBACKS_CONTENT_BASIS = new AtomicLong();

	/** Fallbacks due to column basis:auto + auto main size (requires content height). */
	public static final AtomicLong FLEX_COLUMN_FALLBACKS_AUTO_MAIN = new AtomicLong();

	private final Builder host;

	/** Parent LayoutStack for item builders (the same instance as {@code host}). */
	private final LayoutStack hostStack;

	private final FlexBox flexBox;

	private final List<FlexItemContent> items = new ArrayList<>();

	/** Builder for the open item (element or anonymous), or null when none is open. */
	private TwoPassBlockBuilder openItemBuilder;

	private FlexItemBox openItemBox;

	private boolean openItemAnonymous;

	private FlexItemSpec openItemSpec = FlexItemSpec.DEFAULT;

	/** Original authored box for takeover (matches endBox; null for neutral/anonymous items). */
	private FlowBlockBox openItemSource;
	private long openItemAnchor = -1;

	/** Bind runs only once. */
	private boolean bound;

	/** See {@link #streamedInFlow}. */
	private boolean streamed;

	FlexBuilder(final Builder host, final FlexBox flexBox) {
		this.host = host;
		this.hostStack = (LayoutStack) host;
		this.flexBox = flexBox;
	}

	@Override
	public net.zamasoft.foliojet.layout.box.IBox getItemHostBox() {
		return this.flexBox;
	}

	@Override
	public FlexBox getFlexBox() {
		return this.flexBox;
	}

	public boolean hasOpenElementItem() {
		return this.openItemBuilder != null && !this.openItemAnonymous;
	}

	public boolean hasOpenItem() {
		return this.openItemBuilder != null;
	}

	/** Returns whether {@code box} is the original box of the open takeover element item. */
	public boolean isElementItemSource(final Object box) {
		return this.openItemSource != null && this.openItemSource == box;
	}

	/**
	 * The params of the elements held by neutral wrappers (2026-10-10). The wrapper takes the element's sizes, but the
	 * element keeps its frame, which the item's contributions need, and its overflow, which decides the item's automatic
	 * minimum.
	 */
	private final java.util.Map<Object, BlockParams> neutralBlocks = new java.util.IdentityHashMap<>();

	/** The params of the replaced element in each neutral wrapper (2026-10-10, {@link #replacedContentSuggestion}). */
	private final java.util.Map<Object, net.zamasoft.foliojet.layout.box.params.ReplacedParams> neutralImages = new java.util.IdentityHashMap<>();

	/** Params for a neutral item ({@link NeutralItemParams}). */
	private BlockParams itemParams() {
		return NeutralItemParams.of(this.flexBox.getFlexParams());
	}

	/**
	 * Opens an element item for a plain block direct child (takeover: the item box itself
	 * inherits the authored child's params/pos; the original outer box is not constructed).
	 * The caller pushes the returned builder.
	 */
	public TwoPassBlockBuilder startElementItem(final FlowBlockBox source, final FlexItemSpec spec) {
		final FlexItemBox itemBox = new FlexItemBox(source.getBlockParams(), (FlowPos) source.getPos());
		final double page = this.definiteInnerPage();
		if (page > 0) {
			// Stretched in a single-line row of definite size, its size is definite before its content (CSS Flexbox §9.8
			// 1; 2026-12-11, FlexItemContent.bind: columns that fill in turn had no height to fill)
			final double stretched = this.stretchedReplacedPage(spec, NeutralTransfer.of(source.getBlockParams()), page);
			if (stretched > 0) {
				itemBox.setStretchedPage(stretched);
			}
		}
		final TwoPassBlockBuilder builder = this.startItem(itemBox, false, spec);
		this.openItemSource = source;
		this.openItemAnchor = source.getSourceAnchor();
		return builder;
	}

	/**
	 * Authored dimensions taken over by a neutral wrapper (generalized from direct
	 * BlockParams passing on 2026-08-09: a replaced element's ReplacedParams is not BlockParams).
	 */
	public record NeutralTransfer(Dimension size, Dimension minSize, Dimension maxSize, BoxSizingMode boxSizing,
			Insets margin, boolean replaced, BlockParams block,
			net.zamasoft.foliojet.layout.box.params.ReplacedParams image) {
		/**
		 * Takeover from a block (a button laid out as a flex container, say). The element's params go too (2026-10-10):
		 * its intrinsic size keywords ({@code min-width: max-content} kept the element whole but left the wrapper free
		 * to shrink, so the next item overlapped it: Primer's size buttons), and its frame, which stays with the
		 * element inside the wrapper but counts in the item's contributions.
		 */
		public static NeutralTransfer of(final BlockParams p) {
			return p == null ? null
					: new NeutralTransfer(p.size, p.minSize, p.maxSize, p.boxSizing, p.frame.margin, false, p, null);
		}

		/**
		 * Takeover from a replaced element (2026-08-09). Without this, the wrapper always has
		 * size:auto and the flex base size falls back to maxContent, the two-pass measurement.
		 * A replaced element's % width has no basis during two-pass measurement
		 * (LayoutUtils.calculateReplacedSize uses refWidth=NONE during twoPass), so an svg
		 * without intrinsic dimensions (viewBox only, width=100%) measures as 0. The item's
		 * main size is then 0 and its width collapses to 0 (the second half of the real bug
		 * that made NHK News navigation chevrons disappear). At bind time, the wrapper's resolved
		 * width serves as lineSize, the child's % basis.
		 */
		public static NeutralTransfer of(final net.zamasoft.foliojet.layout.box.params.ReplacedParams p) {
			// The wrapper is the element's border box and takes its margins (2026-10-09): the flex algorithm sizes and
			// places it as Chrome does the element, margins (auto, negative and percentages too) outside its size, and
			// the element fills it (LayoutUtils.calculateReplacedSize). For content-box the sizes take the border and
			// the padding in. Taken over as they were, the margins stayed inside a wrapper as wide as the content box:
			// the next item overlapped an icon's margin-right (the svg icon of a button).
			final double[] w = boxExtent(p, false), h = boxExtent(p, true);
			return new NeutralTransfer(withBox(p.size, w, h), withBox(p.minSize, w, h), withBox(p.maxSize, w, h),
					p.boxSizing, p.frame.margin, true, null, p);
		}

		/**
		 * {absolute part, percentage part} of a replaced element's border and padding along the width (or the height)
		 * when its size is the content box's (box-sizing: content-box); {0, 0} for border-box (2026-10-10).
		 */
		private static double[] boxExtent(final net.zamasoft.foliojet.layout.box.params.ReplacedParams p,
				final boolean height) {
			if (p.boxSizing == BoxSizingMode.BORDER_BOX) {
				return new double[] { 0, 0 };
			}
			final RectFrame frame = p.frame;
			final Insets padding = frame.padding;
			final double[] a = height ? part(padding.getTop(), padding.getTopRatio(), padding.getTopType())
					: part(padding.getLeft(), padding.getLeftRatio(), padding.getLeftType());
			final double[] b = height ? part(padding.getBottom(), padding.getBottomRatio(), padding.getBottomType())
					: part(padding.getRight(), padding.getRightRatio(), padding.getRightType());
			return new double[] {
					a[0] + b[0] + (height ? frame.border.getFrameHeight() : frame.border.getFrameWidth()), a[1] + b[1] };
		}

		/** {absolute part, percentage part} of an inset (a percentage is held as its ratio). */
		private static double[] part(final double value, final double ratio, final LengthType type) {
			return switch (type) {
			case ABSOLUTE -> new double[] { value, 0 };
			case RELATIVE -> new double[] { 0, value };
			case MIXED -> new double[] { value, ratio };
			default -> new double[] { 0, 0 };
			};
		}

		/** The dimension plus border and padding ({absolute, ratio} per axis); auto stays auto. */
		private static Dimension withBox(final Dimension d, final double[] w, final double[] h) {
			if ((w[0] == 0 && w[1] == 0 || d.getWidthType() == LengthType.AUTO)
					&& (h[0] == 0 && h[1] == 0 || d.getHeightType() == LengthType.AUTO)) {
				return d;
			}
			final double[] pw = plus(d.getWidthType(), d.getWidth(), d.getWidthRatio(), w);
			final double[] ph = plus(d.getHeightType(), d.getHeight(), d.getHeightRatio(), h);
			return Dimension.create(pw[0], pw[1], ph[0], ph[1], plusType(d.getWidthType(), w),
					plusType(d.getHeightType(), h));
		}

		/** {absolute part, percentage part} of a length plus an extent. */
		private static double[] plus(final LengthType type, final double value, final double ratio, final double[] e) {
			return switch (type) {
			case ABSOLUTE -> new double[] { value + e[0], e[1] };
			case RELATIVE -> new double[] { e[0], value + e[1] };
			case MIXED -> new double[] { value + e[0], ratio + e[1] };
			default -> new double[] { value, ratio };
			};
		}

		private static LengthType plusType(final LengthType type, final double[] e) {
			if (type == LengthType.AUTO || e[0] == 0 && e[1] == 0) {
				return type;
			}
			return type == LengthType.ABSOLUTE && e[1] == 0 ? LengthType.ABSOLUTE : LengthType.MIXED;
		}
	}

	/**
	 * Opens a neutral wrapper element item for a non-plain child (table, nested container, etc.).
	 * {@code sourceAnchor} is the authored child's anchor.
	 *
	 * <p>
	 * When non-null, {@code authored} contains the authored child's params.
	 * <b>Take over its line-axis size specifications (size/min/max) into the wrapper</b>
	 * (2026-08-08). The old wrapper always had size:auto, losing specifications such as
	 * {@code width:50%} on nested flex containers and collapsing to shrink-to-fit
	 * (the real bug that stacked the high-school baseball strip on the asahi.com home page
	 * at one-character width). Prevent double resolution in the child by treating it as
	 * fill (auto) via {@link FlexItemBox#markNeutralLineFill}; direct mutation of child params
	 * is unusable because item body replay (rematerialization) loses it. Keep the wrapper
	 * auto on the page axis so the child's specification applies (stretching only the wrapper
	 * would separate its background/frame from the child).
	 * </p>
	 */
	public TwoPassBlockBuilder startNeutralElementItem(final FlexItemSpec spec, final NeutralTransfer authored,
			final long sourceAnchor) {
		final BlockParams wrapper = this.itemParams();
		final boolean transfer = authored != null;
		if (transfer) {
			final boolean vertical = this.flow().isVertical();
			wrapper.size = lineOnly(authored.size(), vertical);
			wrapper.minSize = lineOnly(authored.minSize(), vertical);
			wrapper.maxSize = lineOnly(authored.maxSize(), vertical);
			if (authored.replaced() && !this.flexBox.getFlexParams().flexDirection.isRow()) {
				// In a column the page axis is the main axis: a replaced element's height and min and max heights size
				// its wrapper as they do the flex item in Chrome (2026-10-10). Left to the content, a wrapper with
				// min-height: 80pt shrank to 40pt and the next item overlapped the image. Percentages go too, of the
				// container as for the element (min-height: 90%, max-height: 30%). The padding they take in is a
				// percentage of the container's line size, not of its height (padding-top: 10% made a 40pt image 50pt
				// high in a 200 x 100pt column, Chrome 60)
				final double[] box = authored.image() == null ? null : NeutralTransfer.boxExtent(authored.image(),
						!vertical);
				final double line = this.flexBox.getLineSize();
				wrapper.size = withPage(wrapper.size, withPageBox(authored.size(), box, line, vertical), vertical);
				wrapper.minSize = withPage(wrapper.minSize, withPageBox(authored.minSize(), box, line, vertical),
						vertical);
				wrapper.maxSize = withPage(wrapper.maxSize, withPageBox(authored.maxSize(), box, line, vertical),
						vertical);
			}
			wrapper.boxSizing = authored.boxSizing();
			// The keywords of an element in the other writing mode size the wrapper's page axis (a vertical child's
			// min-height: max-content is not a min-width), which the wrapper leaves to the element.
			final BlockParams block = authored.block();
			if (block != null && block.flow.isVertical() == vertical) {
				wrapper.intrinsicLine = block.intrinsicLine;
				wrapper.intrinsicMinLine = block.intrinsicMinLine;
				wrapper.intrinsicMaxLine = block.intrinsicMaxLine;
			}
			// Auto margins absorb free space at the item (wrapper) level (§8.1),
			// so take over only auto edges into the wrapper (2026-08-09: the real bug where
			// a nested Bootstrap navbar .ml-auto container did not align to the right edge).
			// Auto margins left inside are harmless because the wrapper has no internal free space
			// (no double shift). Non-auto margins are visually equivalent inside, so leave them there.
			final Insets margin = authored.margin();
			if (authored.replaced()) {
				// A replaced element's wrapper takes all its margins, which the element then leaves out (2026-10-10,
				// NeutralTransfer.of(ReplacedParams))
				wrapper.frame = RectFrame.create(margin, null, null, null);
			} else if (margin.getTopType() == LengthType.AUTO || margin.getRightType() == LengthType.AUTO
					|| margin.getBottomType() == LengthType.AUTO || margin.getLeftType() == LengthType.AUTO) {
				wrapper.frame = RectFrame.create(
						Insets.create(0, 0, 0, 0,
								margin.getTopType() == LengthType.AUTO ? LengthType.AUTO : LengthType.ABSOLUTE,
								margin.getRightType() == LengthType.AUTO ? LengthType.AUTO : LengthType.ABSOLUTE,
								margin.getBottomType() == LengthType.AUTO ? LengthType.AUTO : LengthType.ABSOLUTE,
								margin.getLeftType() == LengthType.AUTO ? LengthType.AUTO : LengthType.ABSOLUTE),
						null, null, null);
			}
		}
		final FlexItemBox itemBox = new FlexItemBox(wrapper, new FlowPos());
		if (transfer) {
			itemBox.markNeutralLineFill();
			if (authored.block() != null) {
				this.neutralBlocks.put(itemBox, authored.block());
			}
			if (authored.image() != null) {
				this.neutralImages.put(itemBox, authored.image());
			}
			if (authored.replaced() && this.flexBox.getFlexParams().flexDirection.isRow()) {
				itemBox.markReplacedMainFill();
			} else if (authored.replaced()) {
				itemBox.markReplacedCrossFill();
			}
			if (authored.replaced()) {
				final double page = this.definiteInnerPage();
				if (page > 0) {
					itemBox.setPageBase(page);
					final double stretched = this.stretchedReplacedPage(spec, authored, page);
					if (stretched > 0) {
						itemBox.setStretchedPage(stretched);
					}
				}
			} else if (authored.block() instanceof net.zamasoft.foliojet.layout.box.params.FlexParams
					|| authored.block() instanceof net.zamasoft.foliojet.layout.box.params.GridParams) {
				// A column container stretched in the row takes the size as its main size (2026-12-11,
				// FlexBox.takeContainerPage); a row container and a grid as their cross size, where they align their
				// items (2026-12-14, measured round 1 A/B: here.com's menu button, centered in a row container stretched
				// in its header row, stood at the row's top; GridBox.takeWrapperPage)
				final double page = this.definiteInnerPage();
				if (page > 0) {
					final double stretched = this.stretchedReplacedPage(spec, authored, page);
					if (stretched > 0) {
						itemBox.setStretchedPage(stretched);
					}
				}
			}
			if (!authored.replaced() && authored.block() != null) {
				// A flex or grid container's percentage page size is of the row's definite size, not of the wrapper's
				// (2026-12-13, measured round 1: xtb.com's testimonial cards, columns of height: 100% in a swiper row
				// of height: 545px, grew to their content and their text went past the row's clip; Chrome makes them
				// 545px). FlexBox.takeContainerPage and GridBox.takeWrapperPage take it.
				final LengthType pageType = authored.size().getPageType(this.flow());
				final double base = this.percentPageBase();
				if ((pageType == LengthType.RELATIVE || pageType == LengthType.MIXED) && base > 0) {
					itemBox.setPageBase(base);
				}
			}
		}
		final TwoPassBlockBuilder builder = this.startItem(itemBox, false, spec);
		this.openItemAnchor = sourceAnchor;
		return builder;
	}

	/** Dimension retaining only the line-axis component (page axis auto; line axis is height in vertical writing). */
	private static Dimension lineOnly(final Dimension d, final boolean vertical) {
		return vertical
				? Dimension.create(0, 0, d.getHeight(), d.getHeightRatio(), LengthType.AUTO, d.getHeightType())
				: Dimension.create(d.getWidth(), d.getWidthRatio(), 0, 0, d.getWidthType(), LengthType.AUTO);
	}

	/**
	 * Whether an item's page-axis size is definite for its content's percentages (CSS Flexbox §9.8, 2026-11-26,
	 * FlexItemBox.contentPageDefinite): the container's is, and the item is stretched along it in a single-line row
	 * or flexed along it in a column.
	 */
	private boolean contentPageDefinite(final FlexItemSpec spec) {
		// An absolute length, or a percentage of a definite containing block (a flex container of height: 100%
		// in a box of 200pt)
		if (!(this.definiteInnerPage() > 0) && !this.flexBox.isSpecifiedPageSize()) {
			return false;
		}
		final FlexParams params = this.flexBox.getFlexParams();
		if (!params.flexDirection.isRow()) {
			return true;
		}
		return this.isSingleLine()
				&& BoxAlignment.resolve(spec.alignSelf(), params.alignItems) == BoxAlignment.STRETCH;
	}

	/** Whether the items of a row that may wrap came out in one line as high as the row, known once they are measured. */
	private boolean fitsOneLine;

	private boolean isSingleLine() {
		return this.fitsOneLine || !this.flexBox.getFlexParams().flexWrap.isWrap();
	}

	/**
	 * A row of definite page-axis size that may wrap and does not stretches its items to that size as a row of nowrap
	 * does, and it is definite for their contents (2026-12-25, measured round 129, overclockers.co.uk: Bootstrap's
	 * {@code .row.h-100}, whose column of height: 100% had items of flex-basis: 0 around absolute pictures; they came
	 * out 0 high and the pictures were lost).
	 */
	private void stretchInOneLine() {
		this.fitsOneLine = true;
		final double page = this.definiteInnerPage();
		for (final FlexItemContent item : this.items) {
			final BlockParams own = item.itemBox.getBlockParams();
			final BlockParams authored = this.neutralBlocks.getOrDefault(item.itemBox, own);
			final double stretched = page > 0 && own.flow.isVertical() == this.flow().isVertical()
					? this.stretchedPage(item.spec, authored.size, authored.frame.margin, page)
					: Double.NaN;
			if (stretched > 0) {
				item.itemBox.setStretchedPage(stretched);
			}
		}
	}

	/**
	 * The border-box page-axis size of a replaced element stretched in a single-line row of definite page-axis size
	 * {@code page} ({@code FlexItemBox.stretchedPage}, 2026-12-01): the container's inner size less the element's
	 * margins along it, when the element's own page-axis size is auto and neither margin is auto (CSS Flexbox §9.4 11);
	 * NaN otherwise, and for percentage margins.
	 */
	private double stretchedReplacedPage(final FlexItemSpec spec, final NeutralTransfer authored, final double page) {
		return this.stretchedPage(spec, authored.size(), authored.margin(), page);
	}

	/** {@link #stretchedReplacedPage} of an element of {@code size} and {@code margin}; NaN too without {@code page}. */
	private double stretchedPage(final FlexItemSpec spec, final Dimension size, final Insets margin, final double page) {
		final FlexParams params = this.flexBox.getFlexParams();
		if (!params.flexDirection.isRow() || !this.isSingleLine()
				|| BoxAlignment.resolve(spec.alignSelf(), params.alignItems) != BoxAlignment.STRETCH) {
			return Double.NaN;
		}
		final WritingMode flow = this.flow();
		if (size.getPageType(flow) != LengthType.AUTO) {
			return Double.NaN;
		}
		final boolean vertical = flow.isVertical();
		final LengthType startType = vertical ? margin.getLeftType() : margin.getTopType();
		final LengthType endType = vertical ? margin.getRightType() : margin.getBottomType();
		if (startType != LengthType.ABSOLUTE || endType != LengthType.ABSOLUTE) {
			return Double.NaN;
		}
		return page - (vertical ? margin.getLeft() + margin.getRight() : margin.getTop() + margin.getBottom());
	}

	/**
	 * The container's inner page-axis size when its specified size is an absolute length, from its params (its box is
	 * not sized yet while its items are measured); NaN otherwise (2026-10-10, FlexItemBox.pageBase).
	 */
	private double definiteInnerPage() {
		final FlexParams params = this.flexBox.getFlexParams();
		final WritingMode flow = this.flow();
		double page;
		if (params.size.getPageType(flow) == LengthType.ABSOLUTE && !this.flexBox.hasFlexedPage()) {
			page = params.size.getPageLength(flow);
		} else if (this.flexBox.hasDefinitePageSize()) {
			// Taken from its container (2026-12-11, FlexBox.takeContainerPage), its absolute size too when its wrapper
			// was flexed to another (2026-12-13)
			page = this.flexBox.definitePageLength();
		} else {
			return Double.NaN;
		}
		if (params.boxSizing == BoxSizingMode.BORDER_BOX) {
			// The border and the padding as resolved (a percentage padding too: it is of the container's own
			// containing block, known once the container starts), at least their absolute parts
			final Insets padding = params.frame.padding;
			final double absolute = flow.isVertical()
					? params.frame.border.getFrameWidth() + absolute(padding.getLeft(), padding.getLeftType())
							+ absolute(padding.getRight(), padding.getRightType())
					: params.frame.border.getFrameHeight() + absolute(padding.getTop(), padding.getTopType())
							+ absolute(padding.getBottom(), padding.getBottomType());
			page -= Math.max(absolute, this.flexBox.getFrame().getBorderPageExtent(flow));
		}
		return page;
	}

	/**
	 * What a percentage page size of a row item resolves against (2026-12-10, real-site round 36, kali.org): the
	 * definite inner page size within the container's own absolute min and max, NaN when they are percentages (codex
	 * review: height: 100px with max-height: 50px gave the item 100px in a container of 50px).
	 */
	private double percentPageBase() {
		double page = this.definiteInnerPage();
		if (!(page >= 0)) {
			return Double.NaN;
		}
		final FlexParams params = this.flexBox.getFlexParams();
		final WritingMode flow = this.flow();
		// What the border box less the inner size is, for a border-box min or max: the size of its box-sizing less the
		// inner size; the box's when it took its size from its container: the
		// params hold the percentage or calc() (2026-12-13, codex review: calc(100% - 20px) gave a frame of -100 and the
		// default min of 0 raised the basis by it)
		final double outer = params.size.getPageType(flow) == LengthType.ABSOLUTE && !this.flexBox.hasFlexedPage()
				? params.size.getPageLength(flow)
				: this.flexBox.definitePageLength();
		final double frame = outer - page;
		final LengthType maxType = params.maxSize.getPageType(flow);
		if (maxType == LengthType.ABSOLUTE) {
			page = Math.min(page, params.maxSize.getPageLength(flow) - frame);
		} else if (maxType != LengthType.AUTO) {
			return Double.NaN;
		}
		final LengthType minType = params.minSize.getPageType(flow);
		if (minType == LengthType.ABSOLUTE) {
			page = Math.max(page, params.minSize.getPageLength(flow) - frame);
		} else if (minType != LengthType.AUTO) {
			return Double.NaN;
		}
		return Math.max(0, page);
	}

	/**
	 * The min-content contribution of a compressible replaced element to its flex ancestors (CSS Sizing 3 §5.2.2).
	 * Resolve percentages against zero only for this contribution, keeping the absolute part of calc() and the
	 * frame. Check the element's own sizes since the wrapper's may include percentage padding.
	 * Apply a cyclic maximum here only, before the flex basis clamp (Flexbox §9.9.1). A non-shrinkable
	 * row item still contributes at least its definite flex base size (cyrisma.com).
	 *
	 * On gamingonlinux.com (2026-12-19) an img with width="740" and max-width: 100% gave the link around it
	 * 740px of min-content and pushed the article off the page.
	 */
	private double compressibleLineMinimum(final ReplacedParams image, final double measured) {
		final WritingMode flow = this.flow();
		final LengthType size = image.size.getLineType(flow);
		final LengthType max = image.maxSize.getLineType(flow);
		if (!size.needsReference() && !max.needsReference()) {
			return Double.NaN;
		}
		final double frame = paddingLine(image.frame, 0) + borderLine(image.frame);
		final double extra = image.boxSizing == BoxSizingMode.BORDER_BOX ? 0 : frame;
		double min = size == LengthType.AUTO ? measured : lineValue(image.size, 0) + extra;
		if (max != LengthType.AUTO) {
			min = Math.min(min, lineValue(image.maxSize, 0) + extra);
		}
		return Math.max(frame, min);
	}

	/**
	 * The content size suggestion of a replaced element along the main axis (CSS Flexbox §4.5), on its wrapper's scale,
	 * the border box (2026-10-10): the other axis's absolute size, within its absolute min and max, through the ratio,
	 * else the natural size; then within the min and max of the other axis through the ratio and within its own absolute
	 * max. NaN (the measured min-content stays) without either, and for a percentage on the other axis, whose transferred
	 * size the measured min-content already gives (it resolves the percentage against the container): katex's logo,
	 * height: 80%, came out 67.88pt (Chrome 60.35). An SVG with only a viewBox has no natural size, though the image
	 * reports the viewBox as its size: frontiers-art's logo, height: 100%, took its viewBox of 2811 as the suggestion and
	 * was drawn 2108pt wide. A specified aspect-ratio of a border-box element is of its border box, as in
	 * {@code AbstractReplacedBox}; a natural ratio is of the content box. A stretched element's definite size along the
	 * other axis ({@code FlexItemBox.stretchedPage}, the border box; NaN without) counts as its absolute size there
	 * (2026-12-01).
	 */
	static double replacedContentSuggestion(final net.zamasoft.foliojet.layout.box.params.ReplacedParams p,
			final boolean vertical, final double stretched) {
		final double nw = p.image.getWidth(), nh = p.image.getHeight();
		final boolean natural = nw > 0 && nh > 0;
		final boolean specifiedRatio = p.aspectRatio > 0 && !(p.aspectRatioAuto && natural);
		final double ratio = specifiedRatio ? p.aspectRatio : natural ? nw / nh : 0;
		LengthType crossType = vertical ? p.size.getWidthType() : p.size.getHeightType();
		if (crossType != LengthType.ABSOLUTE && crossType != LengthType.AUTO) {
			return Double.NaN;
		}
		final boolean stretchedCross = crossType == LengthType.AUTO && stretched > 0;
		if (stretchedCross) {
			crossType = LengthType.ABSOLUTE;
		}
		if (crossType == LengthType.AUTO && p.image.getIntrinsic() != net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.SIZE) {
			// Nothing gives an image without a natural size a size along the line: no suggestion, as in Chrome, where
			// it shrinks with its container. The measured min-content is the size the image reports, its viewBox
			// (2026-12-07, round 18: a viewBox-only icon of 512 in tuta.com's 24px inline-flex span stayed 384pt
			// wide over the label beside it)
			return 0;
		}
		if (percentage(vertical ? p.minSize.getWidthType() : p.minSize.getHeightType())
				|| percentage(vertical ? p.maxSize.getWidthType() : p.maxSize.getHeightType())) {
			// The measured min-content resolves a percentage limit (max-height: 50% of a 40pt row: 40 x 20, Chrome)
			return Double.NaN;
		}
		final boolean borderBox = p.boxSizing == BoxSizingMode.BORDER_BOX;
		final double crossBox = boxAbsolute(p, !vertical), mainBox = boxAbsolute(p, vertical);
		// The box the ratio is of: the border box for a specified ratio of a border-box element, else the content box
		final boolean ratioOfBorder = specifiedRatio && borderBox;
		final double crossMin = absoluteCross(p.minSize, vertical), crossMax = absoluteCross(p.maxSize, vertical);
		double main;
		if (crossType == LengthType.ABSOLUTE && ratio > 0) {
			// The stretched size is of the border box; the cross size here is on the scale of the box-sizing
			double cross = stretchedCross ? (borderBox ? stretched : Math.max(0, stretched - crossBox))
					: vertical ? p.size.getWidth() : p.size.getHeight();
			if (!Double.isNaN(crossMax)) {
				cross = Math.min(cross, crossMax);
			}
			if (!Double.isNaN(crossMin)) {
				cross = Math.max(cross, crossMin);
			}
			main = throughRatio(cross, ratio, vertical, borderBox, ratioOfBorder, crossBox, mainBox);
		} else {
			if (p.image.getIntrinsic() != net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.SIZE) {
				return Double.NaN;
			}
			main = vertical ? nh : nw;
			if (!(main > 0)) {
				return Double.NaN;
			}
			main += mainBox;
			if (ratio > 0) {
				if (!Double.isNaN(crossMax)) {
					main = Math.min(main,
							throughRatio(crossMax, ratio, vertical, borderBox, ratioOfBorder, crossBox, mainBox));
				}
				if (!Double.isNaN(crossMin)) {
					main = Math.max(main,
							throughRatio(crossMin, ratio, vertical, borderBox, ratioOfBorder, crossBox, mainBox));
				}
			}
		}
		final LengthType maxType = vertical ? p.maxSize.getHeightType() : p.maxSize.getWidthType();
		if (maxType == LengthType.ABSOLUTE) {
			final double max = vertical ? p.maxSize.getHeight() : p.maxSize.getWidth();
			main = Math.min(main, borderBox ? max : max + mainBox);
		}
		return Math.max(0, main);
	}

	private static boolean percentage(final LengthType type) {
		return type == LengthType.RELATIVE || type == LengthType.MIXED;
	}

	/** The absolute min or max size of a replaced element along the other axis than the line, NaN otherwise. */
	private static double absoluteCross(final Dimension d, final boolean vertical) {
		return (vertical ? d.getWidthType() : d.getHeightType()) == LengthType.ABSOLUTE
				? (vertical ? d.getWidth() : d.getHeight())
				: Double.NaN;
	}

	/**
	 * The border-box size along the line of a replaced element whose size along the other axis is {@code cross} on the
	 * scale of its box-sizing, through {@code ratio} (width / height).
	 */
	private static double throughRatio(final double cross, final double ratio, final boolean vertical,
			final boolean borderBox, final boolean ratioOfBorder, final double crossBox, final double mainBox) {
		// The other axis on the ratio's box
		final double c = borderBox && !ratioOfBorder ? Math.max(0, cross - crossBox)
				: !borderBox && ratioOfBorder ? cross + crossBox : cross;
		final double m = vertical ? c / ratio : c * ratio;
		return ratioOfBorder ? m : m + mainBox;
	}

	/** The absolute border and padding of a replaced element along the height (or the width). */
	private static double boxAbsolute(final net.zamasoft.foliojet.layout.box.params.ReplacedParams p,
			final boolean height) {
		final Insets padding = p.frame.padding;
		return height
				? p.frame.border.getFrameHeight() + absolute(padding.getTop(), padding.getTopType())
						+ absolute(padding.getBottom(), padding.getBottomType())
				: p.frame.border.getFrameWidth() + absolute(padding.getLeft(), padding.getLeftType())
						+ absolute(padding.getRight(), padding.getRightType());
	}

	private static double absolute(final double value, final LengthType type) {
		return type == LengthType.ABSOLUTE ? value : 0;
	}

	/**
	 * {@code d} with the percentage part of {@code box} (the element's border and padding along the page axis, which
	 * {@link NeutralTransfer#of(net.zamasoft.foliojet.layout.box.params.ReplacedParams)} added to its page-axis size)
	 * resolved against {@code line}, the container's line size, of which a padding percentage is (2026-10-10).
	 */
	private static Dimension withPageBox(final Dimension d, final double[] box, final double line,
			final boolean vertical) {
		if (box == null || box[1] == 0 || LayoutUtils.isNone(line)) {
			return d;
		}
		final LengthType type = vertical ? d.getWidthType() : d.getHeightType();
		if (type != LengthType.MIXED) {
			return d;
		}
		final double value = (vertical ? d.getWidth() : d.getHeight()) + box[1] * line;
		final double ratio = (vertical ? d.getWidthRatio() : d.getHeightRatio()) - box[1];
		final LengthType resolved = ratio == 0 ? LengthType.ABSOLUTE : LengthType.MIXED;
		return vertical
				? Dimension.create(value, ratio, d.getHeight(), d.getHeightRatio(), resolved, d.getHeightType())
				: Dimension.create(d.getWidth(), d.getWidthRatio(), value, ratio, d.getWidthType(), resolved);
	}

	/** {@code line} with the page-axis component of {@code d} unless that is auto. */
	private static Dimension withPage(final Dimension line, final Dimension d, final boolean vertical) {
		if (vertical) {
			return d.getWidthType() == LengthType.AUTO ? line
					: Dimension.create(d.getWidth(), d.getWidthRatio(), line.getHeight(), line.getHeightRatio(),
							d.getWidthType(), line.getHeightType());
		}
		return d.getHeightType() == LengthType.AUTO ? line
				: Dimension.create(line.getWidth(), line.getWidthRatio(), d.getHeight(), d.getHeightRatio(),
						line.getWidthType(), d.getHeightType());
	}

	/** Opens an anonymous item for direct text (reuses it if already open). */
	public TwoPassBlockBuilder requireAnonymousItem(final long sourceAnchor) {
		if (this.openItemBuilder != null && this.openItemAnonymous) {
			return null; // Already open (no need to push again)
		}
		final TwoPassBlockBuilder builder = this.startItem(new FlexItemBox(this.itemParams(), new FlowPos()), true,
				FlexItemSpec.DEFAULT);
		this.openItemAnchor = sourceAnchor;
		return builder;
	}

	private TwoPassBlockBuilder startItem(final FlexItemBox itemBox, final boolean anonymous,
			final FlexItemSpec spec) {
		assert this.openItemBuilder == null : "前のitemが閉じられていない";
		itemBox.setContentPageDefinite(this.contentPageDefinite(spec));
		final TwoPassBlockBuilder builder = new TwoPassBlockBuilder(this.hostStack, itemBox);
		builder.tagRootKind(ContinuationStats.TwoPassRootKind.FLEX_ITEM);
		this.openItemBuilder = builder;
		this.openItemBox = itemBox;
		this.openItemAnonymous = anonymous;
		this.openItemSpec = spec;
		this.openItemSource = null;
		this.openItemAnchor = -1;
		return builder;
	}

	/** Finalizes the open item (recording completion point). Discards empty anonymous items. */
	public void itemClosed() {
		final TwoPassBlockBuilder builder = this.openItemBuilder;
		final FlexItemBox itemBox = this.openItemBox;
		final boolean anonymous = this.openItemAnonymous;
		final FlexItemSpec spec = this.openItemSpec;
		final boolean takeover = this.openItemSource != null;
		final long anchor = this.openItemAnchor;
		this.openItemBuilder = null;
		this.openItemBox = null;
		this.openItemAnonymous = false;
		this.openItemSpec = FlexItemSpec.DEFAULT;
		this.openItemSource = null;
		this.openItemAnchor = -1;
		if (anonymous && !builder.hasLayoutContent() && !itemBox.paintsAnything()) {
			FLEX_ITEM_EMPTY_ANON_DROPS.incrementAndGet();
			return;
		}
		FLEX_ITEM_RECORDS.incrementAndGet();
		builder.tagItemKind(anonymous, takeover);
		builder.sealBodyForRangeBind(anchor, anonymous
				? net.zamasoft.foliojet.layout.fragment.RangeHandle.ReplayMode.ANONYMOUS_CHILDREN
				: takeover
					? net.zamasoft.foliojet.layout.fragment.RangeHandle.ReplayMode.CHILDREN_ONLY
					: net.zamasoft.foliojet.layout.fragment.RangeHandle.ReplayMode.ROOTED_SUBTREE);
		this.items.add(new FlexItemContent(itemBox, builder, this.itemSizes(builder, itemBox, spec), anonymous, spec));
	}

	/** The intrinsic sizes of an item: its content's, or what its aspect-ratio makes of a definite page-axis size. */
	private IntrinsicSizes itemSizes(final TwoPassBlockBuilder builder, final FlexItemBox itemBox, final FlexItemSpec spec) {
		final IntrinsicSizes sizes = builder.getIntrinsicSizes().ofItem(itemBox.getBlockParams());
		final BlockParams element = this.neutralBlocks.get(itemBox);
		final BlockParams params = element == null ? itemBox.getBlockParams() : element;
		if (!(params.aspectRatio > 0) || params.flow.isVertical() != this.flow().isVertical()) {
			return sizes;
		}
		final double stretched = this.stretchedPage(spec, params.size, params.frame.margin, this.definiteInnerPage());
		return sizes.throughRatio(params, this.percentPageBase(), stretched,
				params.flow.isVertical() ? spec.minHeightAuto() : spec.minWidthAuto(), element != null);
	}

	/**
	 * Flex end: passes the execution plan to the host. BlockBuilder calls
	 * {@link #bind} immediately; TwoPass retains it in the ownership ledger and binds
	 * after width resolution.
	 */
	public void finish() {
		assert this.openItemBuilder == null : "item未クローズでFlex終端に到達";
		this.host.addFlex(this);
	}

	// ------------------------------------------------------------------
	// Logical axes

	/** Container writing mode (basis for logical axis mapping). */
	private WritingMode flow() {
		return this.flexBox.getFlexParams().flow;
	}

	/**
	 * Logical main-axis accessors (unified on 2026-08-02). The row main axis is the line axis;
	 * the column main axis is the page axis. Centralize axis selection for Dimension/Insets/
	 * border/automatic minimum checks here to share the bind structure.
	 * {@code marginBase} is the basis for resolving Insets percentages. CSS uses the inline
	 * size (container inner line-axis size) for both horizontal and vertical margins/padding.
	 */
	private final class MainAxis {
		final boolean mainIsLine;

		/** Percentage basis for main-axis dimensions (width/height). */
		final double mainBase;

		/** Percentage basis for margins/padding (always the container inner line-axis size). */
		final double marginBase;

		MainAxis(final boolean mainIsLine, final double mainBase, final double marginBase) {
			this.mainIsLine = mainIsLine;
			this.mainBase = mainBase;
			this.marginBase = marginBase;
		}

		double mainGap() {
			final FlexParams params = FlexBuilder.this.flexBox.getFlexParams();
			return this.mainIsLine ? this.columnGap(params) : params.rowGap;
		}

		double crossGap() {
			final FlexParams params = FlexBuilder.this.flexBox.getFlexParams();
			return this.mainIsLine ? params.rowGap : this.columnGap(params);
		}

		/** The column gap with its percentage of the inner line size (2026-11-29, GapValueUtils.toGap). */
		private double columnGap(final FlexParams params) {
			// a gap that comes out negative is 0 (CSS Values 4 10.12, 2026-12-19: the second item went off the line)
			return Math.max(0, params.columnGap + params.columnGapRatio * Math.max(0, this.marginBase));
		}

		/** Main-axis dimension (auto = NaN; resolve % against {@code mainBase}). */
		double mainValue(final Dimension size) {
			return this.mainIsLine ? lineValue(size, this.mainBase) : pageValue(size, this.mainBase);
		}

		/** Main-axis maximum size (none = +∞). */
		double mainMaxValue(final Dimension size) {
			final double value = this.mainValue(size);
			return Double.isNaN(value) ? Double.POSITIVE_INFINITY : Math.max(0, value);
		}

		/** Sum of main-axis borders and padding. */
		double mainFrame(final RectFrame frame) {
			return this.mainIsLine ? paddingLine(frame, this.marginBase) + borderLine(frame)
					: paddingPage(frame, this.marginBase) + borderPage(frame);
		}

		/** Sum of main-axis margins (auto counts as 0). */
		double mainMargin(final RectFrame frame) {
			return this.mainIsLine ? marginLine(frame, this.marginBase)
					: marginPage(frame, this.marginBase);
		}

		double replacedSuggestion(final ReplacedParams image, final FlexItemBox box) {
			final WritingMode flow = FlexBuilder.this.flow();
			if (this.mainIsLine) {
				return replacedContentSuggestion(image, flow.isVertical(), box.getStretchedPage());
			}
			// In a definite column with a percentage height or limit, the definite width gives the
			// minimum height through the aspect ratio. Keep the measured height for the flex basis.
			if (!Double.isNaN(this.mainBase) && image.size.getLineType(flow) == LengthType.ABSOLUTE
					&& (image.size.getPageType(flow).needsReference() || image.maxSize.getPageType(flow).needsReference())) {
				return replacedContentSuggestion(image, !flow.isVertical(), Double.NaN);
			}
			return Double.NaN;
		}

		/** Checks main-axis min-size:auto (§4.5; FlexItemSpec records whether it was declared). */
		boolean minMainAuto(final FlexItemSpec spec) {
			final boolean vertical = FlexBuilder.this.flow().isVertical();
			return this.mainIsLine == !vertical ? spec.minWidthAuto() : spec.minHeightAuto();
		}
	}

	// ------------------------------------------------------------------
	// Bind structure (shared by row/column)

	/**
	 * Assembles Flex (converts all items to numeric values with FlexItemMetricsResolver,
	 * resolves main-axis sizes through §9.7 = FlexLengthResolver, and places them).
	 * Call while the host's active flow is this FlexBox (at DocumentBuilder FLOW end for
	 * live processing; likewise between StartFlow(FlexBox) and EndFlow for range replay).
	 */
	@Override
	public boolean streamedInFlow() {
		return this.streamed;
	}

	@Override
	public void bind(final Builder hostBuilder) {
		assert !this.bound : "Flexの二重bind";
		this.bound = true;
		try (FlexMeasureMemo.Scope memo = FlexMeasureMemo.enter()) {
			this.bindItems((BlockBuilder) hostBuilder);
		}
	}

	private void bindItems(final BlockBuilder target) {
		final FlexParams params = this.flexBox.getFlexParams();
		final boolean mainIsLine = params.flexDirection.isRow();
		final double innerLine = this.flexBox.getLineSize();
		if (!mainIsLine && !this.columnMainResolvable(target)) {
			return; // Container fallback already applied (an item that cannot be measured)
		}
		// A column's main size is its specified height when absolute; otherwise (stage 2 of
		// docs/design/column-flex-indefinite-main-design.md) it follows from the items below.
		final boolean definiteMain = mainIsLine || this.flexBox.hasDefinitePageSize();
		MainAxis axis = new MainAxis(mainIsLine,
				mainIsLine ? innerLine : definiteMain ? this.flexBox.getInnerPageExtent(params.flow) : Double.NaN,
				innerLine);
		// Column: the cross sizes come first, then the items whose main size depends on their content are measured
		// at them (2026-10-08; before that such containers were stacked in one column).
		final double[] crossWidths = mainIsLine ? null : new double[this.items.size()];
		final double[] crossExtras = mainIsLine ? null : new double[this.items.size()];
		final double[] measuredMain = mainIsLine ? null
				: this.measureColumnItems(target, innerLine, !definiteMain, crossWidths, crossExtras);
		// Lines are collected in order-modified document order (css-flexbox-1 §9.3); a reverse main axis only
		// mirrors the items inside each line. Reversing the whole sequence before breaking put the last item on
		// the first line and could regroup the lines (fit sweep seed 11931726, 2026-10-07).
		final int[] ordered = this.visualOrder();
		final List<FlexItemMetrics> orderedMetrics = this.buildMetrics(ordered, axis, measuredMain);
		if (!definiteMain) {
			axis = new MainAxis(false, this.indefiniteColumnMain(orderedMetrics, axis), innerLine);
		}
		final List<FlexLineBreaker.Line> lines = this.breakMainLines(orderedMetrics, axis);
		final boolean reversed = params.flexDirection.isReverse();
		final int[] seq = reversed ? reverseWithinLines(ordered, lines) : ordered;
		final List<FlexItemMetrics> metrics = reversed ? reverseWithinLines(orderedMetrics, lines) : orderedMetrics;
		final double[] mainSizeByOriginal = this.resolveMainSizes(seq, metrics, lines, axis);
		if (mainIsLine && this.streamsInFlow(target, axis, metrics, lines, mainSizeByOriginal)) {
			// The host's own flow advanced with the item: no line ledger, no cursor to synchronize
			this.streamed = true;
			target.releaseRetainedFlow();
			this.items.get(0).stream(target, axis.marginBase, axis.mainBase);
			FLEX_ITEM_BINDS.incrementAndGet();
			return;
		}
		if (mainIsLine) {
			this.placeRow(target, axis, seq, metrics, lines, mainSizeByOriginal);
		} else {
			this.placeColumn(target, axis, seq, metrics, lines, mainSizeByOriginal, crossWidths, crossExtras);
		}
		this.syncHostCursor(target, params);
	}

	/**
	 * Whether the single item of a row container is laid out in the live host's flow (2026-10-09, closed-after C of
	 * copperpdf4/docs/design/retained-container-relayout-design.md). Only where nothing but the item's own content
	 * sets the line: the container has no definite or minimum page-axis size (so stretch and cross alignment do
	 * nothing), and the item fills the line (its auto margins are 0, and it takes the line's extent as a block). Only a host that breaks pages live takes it; a measuring host, a restyle or a replayed range binds as
	 * before.
	 */
	private boolean streamsInFlow(final BlockBuilder target, final MainAxis axis, final List<FlexItemMetrics> metrics,
			final List<FlexLineBreaker.Line> lines, final double[] mainSizeByOriginal) {
		if (this.items.size() != 1 || lines.size() != 1) {
			return false;
		}
		if (!(target instanceof RootBuilder root) || !root.breaksPagesLive()
				|| net.zamasoft.foliojet.layout.fragment.ReplayIntent.current() != net.zamasoft.foliojet.layout.fragment.ReplayIntent.MAIN) {
			return false;
		}
		final FlexParams params = this.flexBox.getFlexParams();
		final WritingMode flow = params.flow;
		if (this.flexBox.hasDefinitePageSize() || params.size.getPageType(flow) != LengthType.AUTO
				|| params.maxSize.getPageType(flow) != LengthType.AUTO) {
			return false;
		}
		final LengthType minType = params.minSize.getPageType(flow);
		if (minType != LengthType.AUTO
				&& !(minType == LengthType.ABSOLUTE && (flow.isVertical() ? params.minSize.getWidth()
						: params.minSize.getHeight()) <= 0)) {
			return false;
		}
		final FlexItemContent item = this.items.get(0);
		final net.zamasoft.foliojet.layout.box.params.BlockParams itemParams = item.itemBox.getBlockParams();
		if (itemParams.flow.isVertical() != flow.isVertical() || itemParams.aspectRatio > 0) {
			return false;
		}
		return Math.abs(mainSizeByOriginal[0] + metrics.get(0).outerMainExtra() - axis.mainBase) < 0.01;
	}

	/**
	 * Pre-scans whether every item whose column main-axis size depends on its content can be measured (2026-10-08).
	 * Until then any such item made the whole container fall back to one stacked column; now
	 * {@link FlexItemContent#measureMain} measures them, and only an item that cannot be replicated (a multi-column
	 * item) still falls back, for the entire container, without binding any body.
	 * Check the logical page axis: the main axis of a vertical-writing column is physical width.
	 */
	private boolean columnMainResolvable(final BlockBuilder target) {
		final boolean indefinite = !this.flexBox.hasDefinitePageSize();
		for (final FlexItemContent item : this.items) {
			if (this.measuresContent(item, indefinite) && item.itemBox.newMeasureReplica() == null) {
				if (item.spec.basis().isContent()) {
					FLEX_COLUMN_FALLBACKS_CONTENT_BASIS.incrementAndGet();
				} else {
					FLEX_COLUMN_FALLBACKS_AUTO_MAIN.incrementAndGet();
				}
				this.bindFallback(target);
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether a column item's main size comes from its content: {@link FlexItemContent#hasContentMain}, or, in a
	 * container whose main size is indefinite, a percentage basis, which then behaves as {@code content} whatever the
	 * height (css-flexbox-1 §7.2.3; {@code flex: 1; height: 100pt} used the 100pt, 2026-10-08), or an
	 * {@code auto} basis with a percentage height, which behaves as {@code auto} (an aspect-ratio thumbnail with
	 * {@code height: 100%} took no room, ourworldindata 2026-10-08).
	 */
	private boolean measuresContent(final FlexItemContent item, final boolean indefiniteMain) {
		if (item.hasContentMain(this.flow())) {
			return true;
		}
		if (!indefiniteMain) {
			return false;
		}
		final net.zamasoft.foliojet.css.value.FlexBasisValue basis = item.spec.basis();
		if (basis.isAuto()) {
			return item.itemBox.getBlockParams().size.getPageType(this.flow()) != LengthType.ABSOLUTE;
		}
		return !(basis.getSize() instanceof net.zamasoft.foliojet.css.value.AbsoluteLengthValue)
				&& !(basis.getSize() instanceof net.zamasoft.foliojet.css.value.CalcLengthValue calc
						&& calc.getRatio() == 0);
	}

	/**
	 * Column cross sizes before line breaking (explicit width, stretch for a single nowrap column, otherwise
	 * fit-content) and the main sizes of the items that depend on their content, measured at those cross sizes
	 * (the simulated minPage for the others; 2026-10-08).
	 */
	private double[] measureColumnItems(final BlockBuilder target, final double innerLine,
			final boolean indefiniteMain, final double[] crossWidthByOriginal, final double[] itemCrossExtras) {
		final FlexParams params = this.flexBox.getFlexParams();
		final double[] measured = new double[this.items.size()];
		for (int oi = 0; oi < this.items.size(); ++oi) {
			final FlexItemContent item = this.items.get(oi);
			final BlockParams p = item.itemBox.getBlockParams();
			final RectFrame frame = p.frame;
			final double lineExtras = marginLine(frame, innerLine) + paddingLine(frame, innerLine)
					+ borderLine(frame);
			final BoxAlignment align = this.resolveAlign(item, false);
			// For border-box, subtract the frame to obtain inner size (excludes margins)
			final double borderBoxAdjust = p.boxSizing == BoxSizingMode.BORDER_BOX
					? lineExtras - marginLine(frame, innerLine)
					: 0;
			final double available = Math.max(0, innerLine - lineExtras);
			final net.zamasoft.foliojet.layout.box.params.IntrinsicSize keyword = this.ownLine(p, p.intrinsicLine);
			final double crossWidth;
			if (p.size.getLineType(params.flow) != LengthType.AUTO) {
				// Explicit width
				crossWidth = this.clampCross(item,
						Math.max(0, lineValue(p.size, innerLine) - borderBoxAdjust + this.wrappedFrame(item, innerLine)),
						innerLine, borderBoxAdjust, available);
			} else if (keyword != null) {
				// width: max-content and the like (2026-10-10): stretched, it lost to the column's width
				crossWidth = this.clampCross(item, this.resolveKeyword(p, keyword, item, available, innerLine),
						innerLine, borderBoxAdjust, available);
			} else if (align == BoxAlignment.STRETCH && !params.flexWrap.isWrap() && !this.crossAutoMargin(item)) {
				// Stretch for a single nowrap column fills the container inner size (not with an auto cross margin,
				// §9.4 step 11). Column stretch with wrap happens after column width resolution (placeColumn).
				crossWidth = this.clampCross(item, available, innerLine, borderBoxAdjust, available);
			} else {
				final double percent = this.wrappedPercentFrame(item, innerLine);
				crossWidth = this.clampCross(item, Sizing.fitContent(item.sizes.minContent() + percent,
						item.sizes.maxContent() + percent, available), innerLine, borderBoxAdjust, available);
			}
			crossWidthByOriginal[oi] = crossWidth;
			itemCrossExtras[oi] = lineExtras;
			final double content = this.measuresContent(item, indefiniteMain) || this.measuresAutomaticMinimum(item)
					? item.measureMain(target, crossWidth, innerLine, params.flow, this.hasOwnPage(item))
					: Double.NaN;
			measured[oi] = Double.isNaN(content) ? item.sizes.minPage() : content;
		}
		return measured;
	}

	/**
	 * Whether a column item with a definite flex basis is measured for its automatic minimum (2026-10-25, fit sweep
	 * seed 37360492): an item whose min main size is auto and whose overflow is visible is at least as long as its
	 * content (css-flexbox-1 §4.5), as a streamed column makes it ({@code FlowBlockBox.applyStreamedFlexBasis}). It
	 * kept the simulated minPage, so a {@code column-reverse} item with {@code flex: 2 2 24pt} stayed 24pt and its
	 * content overflowed it, in vertical-rl past the paper's left edge. In a container of a definite main size too
	 * (2026-12-14, measured round 51 of COPPER 4, pluginboutique.com): in {@code height: 1px; min-height:
	 * calc(100vh - 56px)}, a {@code flex: 1} main took only what the tall footer left, its product list ran under the
	 * footer and was cut at the page, where Chrome keeps it as long as its content and lets the container overflow.
	 * An item that cannot be replicated keeps minPage rather than making the container fall back.
	 */
	private boolean measuresAutomaticMinimum(final FlexItemContent item) {
		return !item.spec.basis().isAuto()
				&& (this.flow().isVertical() ? item.spec.minWidthAuto() : item.spec.minHeightAuto())
				&& !this.scrollContainer(item);
	}

	/**
	 * Clamps a column item's cross size (its content-box width) by its own min/max width (2026-10-08): a stretched or
	 * fit-content item stays within {@code max-width} (css-flexbox-1 §9.4 step 11). Until then bulma's launch banner
	 * text ({@code max-width: 20rem}, centered) ran across the whole container once a column with an indefinite main
	 * size was retained.
	 *
	 * @param borderBoxAdjust the line-axis padding and border when the item is border-box (min/max are border-box)
	 */
	private double clampCross(final FlexItemContent item, final double crossWidth, final double innerLine,
			final double borderBoxAdjust, final double available) {
		final BlockParams p = item.itemBox.getBlockParams();
		// A neutral wrapper's sizes are its element's, given for the element's box-sizing box (2026-10-10)
		final double frame = this.wrappedFrame(item, innerLine);
		double width = crossWidth;
		final net.zamasoft.foliojet.layout.box.params.IntrinsicSize maxKeyword = this.ownLine(p, p.intrinsicMaxLine);
		final double max = maxKeyword != null ? this.resolveKeyword(p, maxKeyword, item, available, innerLine)
				: lineValue(p.maxSize, innerLine) - borderBoxAdjust + frame;
		if (!Double.isNaN(max)) {
			width = Math.min(width, max);
		}
		// Keywords too (2026-10-10): min-width: max-content kept the element whole, until it filled its wrapper
		final net.zamasoft.foliojet.layout.box.params.IntrinsicSize minKeyword = this.ownLine(p, p.intrinsicMinLine);
		final double min = minKeyword != null ? this.resolveKeyword(p, minKeyword, item, available, innerLine)
				: lineValue(p.minSize, innerLine) - borderBoxAdjust + frame;
		if (!Double.isNaN(min)) {
			width = Math.max(width, min);
		}
		// A wrapped element is no narrower than its padding and border (2026-10-11): a border-box width under its
		// percentage padding, taken against the container, left the next column over the element
		final BlockParams element = this.neutralBlocks.get(item.itemBox);
		if (element != null) {
			width = Math.max(width, marginLine(element.frame, innerLine)
					+ paddingLine(element.frame, innerLine) + borderLine(element.frame));
		}
		return Math.max(0, width);
	}

	/**
	 * A column item's intrinsic size keyword as a cross size (its content-box width): its content's min-content or
	 * max-content, or fit-content within its argument or the available width (2026-10-10). A wrapped element's content
	 * takes the percentages of its frame against {@code innerLine} (2026-10-11).
	 */
	private double resolveKeyword(final BlockParams p,
			final net.zamasoft.foliojet.layout.box.params.IntrinsicSize keyword, final FlexItemContent item,
			final double available, final double innerLine) {
		double bound = available;
		if (keyword.hasArgument()) {
			final double argument = LayoutUtils.computeLength(keyword.argument(), available);
			if (!LayoutUtils.isNone(argument)) {
				bound = Math.max(0, argument + this.wrappedFrame(item, available)
						- (p.boxSizing == BoxSizingMode.BORDER_BOX && this.neutralBlocks.get(item.itemBox) == null
								? paddingLine(p.frame, available) + borderLine(p.frame)
								: 0));
			}
		}
		final double percent = this.wrappedPercentFrame(item, innerLine);
		return Math.max(0, keyword.resolve(item.sizes.minContent() + percent, item.sizes.maxContent() + percent, bound));
	}

	/**
	 * The used main size of a column whose own main size is indefinite (2026-10-08): the items' hypothetical
	 * outer main sizes and gaps, clamped by the container's absolute min/max main size. With wrap, a max lets lines
	 * break at it (Chrome does); without wrap, the items shrink to it (§9.7).
	 */
	private double indefiniteColumnMain(final List<FlexItemMetrics> metrics, final MainAxis axis) {
		final FlexParams params = this.flexBox.getFlexParams();
		double sum = metrics.size() > 1 ? axis.mainGap() * (metrics.size() - 1) : 0;
		for (final FlexItemMetrics m : metrics) {
			sum += m.hypotheticalMain() + m.outerMainExtra();
		}
		final double max = params.maxSize.getPageType(params.flow) == LengthType.ABSOLUTE
				? Math.max(0, params.maxSize.getPageLength(params.flow)) - pageFrameAdjust(params)
				: Double.POSITIVE_INFINITY;
		final double min = params.minSize.getPageType(params.flow) == LengthType.ABSOLUTE
				? Math.max(0, params.minSize.getPageLength(params.flow) - pageFrameAdjust(params))
				: 0;
		return Math.max(min, Math.min(sum, max));
	}

	/** The container's page-axis border+padding when box-sizing is border-box (min/max are border-box sizes then). */
	private double pageFrameAdjust(final FlexParams params) {
		return params.boxSizing == BoxSizingMode.BORDER_BOX
				? paddingPage(params.frame, this.flexBox.getLineSize()) + borderPage(params.frame)
				: 0;
	}

	/** Converts all items in visual order to §9.7 inputs (main-axis measurements). */
	private List<FlexItemMetrics> buildMetrics(final int[] seq, final MainAxis axis, final double[] measuredMain) {
		final List<FlexItemMetrics> metrics = new ArrayList<>(seq.length);
		for (final int oi : seq) {
			final FlexItemContent item = this.items.get(oi);
			final BlockParams p = item.itemBox.getBlockParams();
			// For column, the intrinsic main size is the content height measured at the item's cross size
			// (2026-10-08); items that were not measured keep the simulated minPage (an approximation).
			double maxContent = axis.mainIsLine ? item.sizes.maxContent() : measuredMain[oi];
			double minContent = axis.mainIsLine ? item.sizes.minContent() : measuredMain[oi];
			final ReplacedParams image = this.neutralImages.get(item.itemBox);
			if (image != null) {
				// A percentage can lower the min-content contribution to an ancestor (CSS Sizing 3 §5.2.2)
				// without lowering the item's own content size suggestion (Flexbox §4.5).
				final double suggestion = axis.replacedSuggestion(image, item.itemBox);
				if (!Double.isNaN(suggestion)) {
					minContent = suggestion;
				}
			}
			// The item of a neutral wrapper is the element it holds (2026-10-11 in a row): its sizes, in its own
			// box-sizing, its padding and border as the frame, its margins as the item's (a replaced element's are the
			// wrapper's own); the wrapper's measured content, the element's margin or border box, less them. In a column
			// too for a flex or grid container and a table (2026-12-25: one of height: 100% above a label did not shrink
			// by the label's height, which was printed over what followed the column; nor did its min-height hold)
			final WrappedFrame wrapped = axis.mainIsLine ? this.wrappedFrameOf(item, axis.marginBase)
					: this.wrappedPageFrameOf(item, axis.marginBase);
			final Dimension size, minSize, maxSize;
			final double mainFrame, mainMargin;
			final boolean borderBox;
			if (wrapped == null) {
				size = p.size;
				minSize = p.minSize;
				maxSize = p.maxSize;
				mainFrame = axis.mainFrame(p.frame);
				mainMargin = axis.mainMargin(p.frame);
				borderBox = p.boxSizing == BoxSizingMode.BORDER_BOX;
			} else {
				size = wrapped.size();
				minSize = wrapped.minSize();
				maxSize = wrapped.maxSize();
				mainFrame = wrapped.paddingBorder();
				mainMargin = axis.mainMargin(p.frame) + wrapped.margins();
				borderBox = wrapped.borderBox();
				// The measured content counted no percentage of the frame, its basis unknown then (cy2). A replaced
				// element sized by its content keeps the size it measured, its ratio taken through its padding
				// unresolved (q2): its percentage padding comes out of its content
				final double measuredExtra = !axis.mainIsLine ? wrapped.extra()
						: this.wrappedFrameOf(item, 0).extra() + (image != null && this.contentSized(item, image)
								? this.wrappedPercentFrame(item, axis.marginBase)
								: 0);
				minContent = Math.max(0, minContent - measuredExtra);
				maxContent = Math.max(0, maxContent - measuredExtra);
			}
			// The element's overflow decides (2026-10-10), along the page axis too (2026-12-13, measured round 1:
			// xtb.com's testimonial cards, a column of a display: flex; overflow: hidden image box over the text in a
			// card of a set height; the box kept its image's height and pushed the text out of the card, where Chrome
			// shrinks it). The page axis read the wrapper's own overflow, always visible, lest a wrapper shrunk below its
			// element let the element overlap the next item; the element now takes the shrunk size and clips there, as
			// it does with min-height: 0.
			final boolean scroll = this.scrollContainer(item);
			final double keywordFrame = borderBox ? mainFrame : 0;
			final double minMain;
			if (axis.mainIsLine && this.ownLine(p, p.intrinsicMinLine) != null) {
				// min-width: max-content and the like (2026-10-09): the item's own content size, in the box-sizing of
				// min-width. It was 0, so a row shrank its items below their words (Primer's buttons).
				minMain = this.intrinsicMain(p, p.intrinsicMinLine, minContent, maxContent, axis, keywordFrame);
			} else {
				minMain = axis.minMainAuto(item.spec) ? Double.NaN : Math.max(0, zeroIfNaN(axis.mainValue(minSize)));
			}
			// width: min-content and the like, and max-width: min-content (2026-10-10): the element applied them itself
			// until it filled its wrapper
			final net.zamasoft.foliojet.layout.box.params.IntrinsicSize width = axis.mainIsLine
					? this.ownLine(p, p.intrinsicLine)
					: null;
			final net.zamasoft.foliojet.layout.box.params.IntrinsicSize max = axis.mainIsLine
					? this.ownLine(p, p.intrinsicMaxLine)
					: null;
			double preferred = width != null ? this.intrinsicMain(p, width, minContent, maxContent, axis, keywordFrame)
					: axis.mainValue(size);
			if (!axis.mainIsLine && wrapped != null
					&& this.neutralBlocks.get(item.itemBox) instanceof net.zamasoft.foliojet.layout.box.params.TableParams) {
				// A table is never lower than its rows, whatever its height says (CSS 2.1 §17.5.3)
				preferred = Math.max(preferred, minContent + keywordFrame);
			}
			metrics.add(FlexItemMetricsResolver.resolve(new FlexItemMetricsResolver.Input(oi,
					item.spec.grow(), item.spec.shrink(), item.spec.basis(), preferred,
					minMain,
					max != null ? this.intrinsicMain(p, max, minContent, maxContent, axis, keywordFrame)
							: axis.mainMaxValue(maxSize),
					mainFrame, mainMargin, borderBox, scroll, minContent, maxContent, axis.mainBase)));
		}
		return metrics;
	}

	/**
	 * The size an intrinsic width, min-width or max-width ({@code max-content}, {@code min-content},
	 * {@code fit-content(L)}) asks of a row item, in the item's box-sizing box, as
	 * {@code AbstractBlockBox.resolveIntrinsicLine} does for a block: fit-content is bounded by L, else by the
	 * container's inner line size.
	 */
	private double intrinsicMain(final BlockParams p, final net.zamasoft.foliojet.layout.box.params.IntrinsicSize keyword,
			final double minContent, final double maxContent, final MainAxis axis, final double borderBoxFrame) {
		double bound = axis.mainBase;
		if (keyword.hasArgument()) {
			final double argument = LayoutUtils.computeLength(keyword.argument(), axis.mainBase);
			if (!LayoutUtils.isNone(argument)) {
				bound = argument - borderBoxFrame;
			}
		}
		return Math.max(0, keyword.resolve(minContent, maxContent, bound)) + borderBoxFrame;
	}

	/**
	 * What the flex algorithm sizes for a neutral wrapper in a row (2026-10-11): the element's line-axis sizes in its
	 * own box-sizing ({@code borderBox}), its padding and border, and the margins it keeps inside the wrapper (a block's;
	 * a replaced element's are the wrapper's own). {@code extra} is what the wrapper's content adds to the element's
	 * content box.
	 */
	private record WrappedFrame(Dimension size, Dimension minSize, Dimension maxSize, boolean borderBox,
			double paddingBorder, double margins) {
		double extra() {
			return this.paddingBorder + this.margins;
		}
	}

	/**
	 * Whether a replaced item's main size comes from its content (2026-10-11): no flex basis or width of its own. Its
	 * content is measured with its percentage padding unresolved, and its ratio taken through the unresolved padding.
	 */
	private boolean contentSized(final FlexItemContent item,
			final net.zamasoft.foliojet.layout.box.params.ReplacedParams image) {
		final net.zamasoft.foliojet.css.value.FlexBasisValue basis = item.spec.basis();
		return (basis.isAuto() && image.size.getLineType(this.flow()) == LengthType.AUTO) || basis.isContent();
	}

	/**
	 * The percentage part, at {@code base}, of the line-axis frame that a neutral wrapper's measured content includes
	 * (2026-10-11): a block's margins and padding, a replaced element's padding. The content is measured before
	 * percentages have a basis, so its sizes lack it. 0 for other items.
	 */
	private double wrappedPercentFrame(final FlexItemContent item, final double base) {
		final BlockParams element = this.neutralBlocks.get(item.itemBox);
		if (element != null) {
			return marginLine(element.frame, base) - marginLine(element.frame, 0)
					+ paddingLine(element.frame, base) - paddingLine(element.frame, 0);
		}
		final net.zamasoft.foliojet.layout.box.params.ReplacedParams image = this.neutralImages.get(item.itemBox);
		return image == null ? 0 : paddingLine(image.frame, base) - paddingLine(image.frame, 0);
	}

	/**
	 * What a replaced item's own flex basis adds to compare with its wrapper, the element's border box (2026-10-11): the
	 * padding and border of a content-box element, as the row sizes it ({@link #wrappedFrameOf}); its width the wrapper
	 * took in already (NeutralTransfer.of). An image with flex: 0 0 60px and padding: 0 10px contributed 60px to its
	 * container's width and was laid out 80px wide. 0 for other items and for flex-basis: auto.
	 */
	private double replacedBasisFrame(final FlexItemContent item) {
		final net.zamasoft.foliojet.layout.box.params.ReplacedParams image = this.neutralImages.get(item.itemBox);
		if (image == null || item.spec.basis().isAuto() || image.boxSizing == BoxSizingMode.BORDER_BOX) {
			return 0;
		}
		return paddingLine(image.frame, 0) + borderLine(image.frame);
	}

	/** See {@link WrappedFrame}; null for an item that is not a neutral wrapper. */
	private WrappedFrame wrappedFrameOf(final FlexItemContent item, final double base) {
		final BlockParams element = this.neutralBlocks.get(item.itemBox);
		final BlockParams p = item.itemBox.getBlockParams();
		if (element != null) {
			// The wrapper took the element's sizes as they are (startNeutralElementItem)
			return new WrappedFrame(p.size, p.minSize, p.maxSize, element.boxSizing == BoxSizingMode.BORDER_BOX,
					paddingLine(element.frame, base) + borderLine(element.frame),
					marginLine(element.frame, base));
		}
		final net.zamasoft.foliojet.layout.box.params.ReplacedParams image = this.neutralImages.get(item.itemBox);
		if (image != null) {
			return new WrappedFrame(image.size, image.minSize, image.maxSize,
					image.boxSizing == BoxSizingMode.BORDER_BOX,
					paddingLine(image.frame, base) + borderLine(image.frame), 0);
		}
		return null;
	}

	/**
	 * What the flex algorithm sizes for a neutral wrapper in a column (2026-12-25), as {@link #wrappedFrameOf} along the
	 * page axis; null for another item and for a replaced element, whose wrapper took these sizes
	 * ({@link #startNeutralElementItem}).
	 */
	private WrappedFrame wrappedPageFrameOf(final FlexItemContent item, final double base) {
		final BlockParams element = this.neutralBlocks.get(item.itemBox);
		return element == null || element.flow.isVertical() != this.flow().isVertical() ? null
				: new WrappedFrame(element.size, element.minSize, element.maxSize,
						element.boxSizing == BoxSizingMode.BORDER_BOX,
						paddingPage(element.frame, base) + borderPage(element.frame), marginPage(element.frame, base));
	}

	/** Whether the item is a neutral wrapper of an element with a page-axis size of its own. */
	private boolean hasOwnPage(final FlexItemContent item) {
		final WrappedFrame wrapped = this.wrappedPageFrameOf(item, 0);
		return wrapped != null && wrapped.size().getPageType(this.flow()) != LengthType.AUTO;
	}

	/** The wrapper's main size for the element's: its content box plus what the wrapper's content adds (2026-10-11). */
	private double wrapperMain(final FlexItemContent item, final double mainSize, final double base) {
		final WrappedFrame wrapped = this.flexBox.getFlexParams().flexDirection.isRow()
				? this.wrappedFrameOf(item, base) : this.wrappedPageFrameOf(item, base);
		return wrapped == null ? mainSize : mainSize + wrapped.extra();
	}

	/** Breaks main-axis lines (rows for row, columns for column) (§9.3; nowrap is a single line). */
	private List<FlexLineBreaker.Line> breakMainLines(final List<FlexItemMetrics> metrics, final MainAxis axis) {
		if (this.flexBox.getFlexParams().flexWrap.isWrap()) {
			return FlexLineBreaker.breakLines(metrics, axis.mainBase, axis.mainGap());
		}
		if (this.items.isEmpty()) {
			return List.of();
		}
		return List.of(new FlexLineBreaker.Line(0, this.items.size()));
	}

	/** Resolves §9.7 per line, making used main-axis sizes accessible by source index. */
	private double[] resolveMainSizes(final int[] seq, final List<FlexItemMetrics> metrics,
			final List<FlexLineBreaker.Line> lines, final MainAxis axis) {
		final double[] byOriginal = new double[this.items.size()];
		for (final FlexLineBreaker.Line line : lines) {
			final double[] sizes = FlexLengthResolver.resolve(metrics.subList(line.from(), line.to()),
					axis.mainBase, axis.mainGap());
			for (int k = line.from(); k < line.to(); ++k) {
				byOriginal[seq[k]] = sizes[k - line.from()];
			}
		}
		return byOriginal;
	}

	/**
	 * Distributes main-axis free space (§9.5 + §8.1). Auto margins consume free space before
	 * justify-content (any auto margin disables justification; column excludes auto margins
	 * from its subset and passes {@code autoMargins}=0).
	 * justify-content treats stretch as flex-start.
	 *
	 * <p>
	 * <b>A line along the line axis that does not fit (negative free space)</b> keeps its first items in the box and
	 * runs past the end of the main axis, and with {@code flex-end} keeps the last ones (css-flexbox-1 §8.2, Chrome).
	 * The items arrive here in physical order, a reversed main axis already mirrored and its justify-content with it
	 * (the default of {@code row-reverse} is END): a line packed at the far end starts {@code free} before the box.
	 * Until 2026-11-12 the offset was 0 whenever the line did not fit, which on a reversed axis put the <i>first</i>
	 * item of the document past the far edge (sweep fit seed 90416903: the table of a row-reverse flex in vertical
	 * writing lay 800pt below the page, where 19124 and Chrome print it). What stays at 0, on purpose:
	 * </p>
	 * <ul>
	 * <li>center, space-around and space-evenly: packed at the start, the safe fallback (Chrome centers the overflow
	 * of center and loses both ends). space-between falls back to flex-start, the far end on a reversed axis.</li>
	 * <li>auto margins take no part: negative free space leaves them 0 and justify-content decides.</li>
	 * <li>a main axis along the page axis (column, column-reverse): what does not fit goes on to the next pages,
	 * where Chrome puts the first items of column-reverse above the box. Print keeps the content.</li>
	 * <li>{@code direction: rtl} in vertical writing: its line axis is not mirrored, so the rule above would start
	 * the line at the wrong side. Horizontal rtl is laid out from the inline start and mirrored
	 * ({@link #lineAxisRtl}), so the rule holds there.</li>
	 * </ul>
	 *
	 * @param lineAxis whether the main axis runs along the line axis (the row caller)
	 */
	private record MainDistribution(double leading, double between, double autoShare) {
	}

	private MainDistribution distributeMain(final double free, final int count, final int autoMargins,
			final double mainGap, final boolean lineAxis) {
		final FlexParams params = this.flexBox.getFlexParams();
		final FlexContentAlignment justify = params.justifyContent;
		if (free < 0) {
			final boolean farEnd = lineAxis
					&& (params.direction != net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL
							|| this.lineAxisRtl())
					&& (justify == FlexContentAlignment.END
							|| params.flexDirection.isReverse() && justify == FlexContentAlignment.SPACE_BETWEEN);
			return new MainDistribution(farEnd ? free : 0, mainGap, 0);
		}
		if (autoMargins > 0) {
			return new MainDistribution(0, mainGap, free > 0 ? free / autoMargins : 0);
		}
		return new MainDistribution(justify.leadingOffset(free, count),
				mainGap + justify.betweenOffset(free, count), 0);
	}

	/**
	 * Distributes lines on the cross axis (§9.6, wrap only). normal/stretch adds equally to
	 * each line; other values use FlexContentAlignment arithmetic for leading/between space.
	 * {@code extents} holds line cross sizes (modified by addition).
	 */
	private record CrossDistribution(double leading, double between) {
	}

	private CrossDistribution distributeCross(final double[] extents, final double innerCross,
			final double crossGap) {
		final FlexParams params = this.flexBox.getFlexParams();
		double content = extents.length > 1 ? crossGap * (extents.length - 1) : 0;
		for (final double extent : extents) {
			content += extent;
		}
		double leading = 0;
		double between = extents.length > 1 ? crossGap : 0;
		final double freeCross = innerCross - content;
		// Only plain or unsafe center and end can overflow above an atomic inline row. A paginated
		// container keeps its first line at the start for page breaking.
		if (freeCross < 0 && params.inlineContainer && params.flexDirection.isRow()) {
			leading = switch (params.alignContent) {
			case CENTER -> freeCross / 2;
			case END -> freeCross;
			default -> 0;
			};
		}
		if (freeCross > 0 && extents.length > 0) {
			if (params.alignContent == FlexContentAlignment.STRETCH
					|| params.alignContent == FlexContentAlignment.NORMAL) {
				final double share = freeCross / extents.length;
				for (int i = 0; i < extents.length; ++i) {
					extents[i] += share;
				}
			} else {
				leading = params.alignContent.leadingOffset(freeCross, extents.length);
				between += params.alignContent.betweenOffset(freeCross, extents.length);
			}
		}
		return new CrossDistribution(leading, between);
	}

	/**
	 * Combines align-self:auto → align-items into the used value (§9.6). For wrap-reverse
	 * (cross-axis reversal), swap start/end. Plain start/end are treated as flex-start/end,
	 * since flex-* overwhelmingly dominates flex usage. Strict writing-mode-relative
	 * start/end is outside the subset.
	 */
	private BoxAlignment resolveAlign(final FlexItemContent item, final boolean crossReversed) {
		final BoxAlignment align = BoxAlignment.resolve(item.spec.alignSelf(),
				this.flexBox.getFlexParams().alignItems);
		if (crossReversed) {
			return align == BoxAlignment.START ? BoxAlignment.END
					: align == BoxAlignment.END || align == BoxAlignment.SAFE_END ? BoxAlignment.START : align;
		}
		return align;
	}

	// ------------------------------------------------------------------
	// Placement (row/column reverse the physical mapping; only this part has two implementations)

	/**
	 * Places row items. Cross sizes are measured (item page extents after bind).
	 * Bind all items in source order with the §9.7 main sizes, then apply line cross size =
	 * maximum within the line, §9.4 (single nowrap line + definite cross size uses the
	 * container inner cross size as line height), align-content, stretch growth (takeover
	 * makes authored backgrounds follow), cross/main-axis auto margins, and wrap-reverse
	 * line order plus start/end reversal.
	 */
	private void placeRow(final BlockBuilder target, final MainAxis axis, final int[] seq,
			final List<FlexItemMetrics> metrics, final List<FlexLineBreaker.Line> lines,
			final double[] mainSizeByOriginal) {
		final FlexParams params = this.flexBox.getFlexParams();
		this.flexBox.markFlexLayout();
		if (params.flexWrap.isWrap() && lines.size() == 1
				&& (params.alignContent == FlexContentAlignment.STRETCH
						|| params.alignContent == FlexContentAlignment.NORMAL)) {
			this.stretchInOneLine();
		}
		// Bind in source order (preserve source order for Tagged PDF reading order and structure).
		final double percentPageBase = this.percentPageBase();
		for (int i = 0; i < this.items.size(); ++i) {
			final FlexItemContent item = this.items.get(i);
			if (item.itemBox.getBlockParams().flow.isVertical() == params.flow.isVertical()) {
				item.percentPageBase(percentPageBase);
			}
			if (this.resolveAlign(item, false) == BoxAlignment.STRETCH && !this.crossAutoMargin(item)
					&& item.itemBox.getBlockParams().size.getPageType(params.flow) == LengthType.AUTO) {
				item.itemBox.markStretchedCross();
			}
			item.bind(target, this.wrapperMain(item, mainSizeByOriginal[i], axis.marginBase), axis.marginBase);
			FLEX_ITEM_BINDS.incrementAndGet();
		}
		// Main-axis placement per line (line offset). Cross placement follows line distribution.
		final double[] lineExtents = new double[lines.size()];
		for (int li = 0; li < lines.size(); ++li) {
			final FlexLineBreaker.Line line = lines.get(li);
			double lineUsed = axis.mainGap() * (line.count() - 1);
			int autoMargins = 0;
			for (int k = line.from(); k < line.to(); ++k) {
				final FlexItemContent item = this.items.get(seq[k]);
				lineUsed += item.itemBox.getLineExtent(params.flow);
				lineExtents[li] = Math.max(lineExtents[li], item.itemBox.getPageExtent(params.flow));
				autoMargins += (this.mainMarginAuto(item, false) ? 1 : 0)
						+ (this.mainMarginAuto(item, true) ? 1 : 0);
			}
			final MainDistribution dist = this.distributeMain(axis.mainBase - lineUsed, line.count(),
					autoMargins, axis.mainGap(), true);
			double lineCursor = dist.leading();
			for (int k = line.from(); k < line.to(); ++k) {
				final FlexItemContent item = this.items.get(seq[k]);
				if (this.mainMarginAuto(item, false)) {
					lineCursor += dist.autoShare();
				}
				// The natural position includes the item margin, so offset accumulates preceding items.
				final double physicalLine = this.lineToPhysical(params, axis.mainBase, lineCursor,
						lineCursor + item.itemBox.getLineExtent(params.flow));
				item.itemBox.setFlexLineOffset(physicalLine, params.flow.isVertical());
				lineCursor += item.itemBox.getLineExtent(params.flow)
						+ (this.mainMarginAuto(item, true) ? dist.autoShare() : 0)
						+ (k < line.to() - 1 ? dist.between() : 0);
			}
		}
		// Cross-axis line distribution. Provisionally resolve the total content cross size,
		// then obtain free space as the difference from the definite cross size
		// (getInnerPageExtent returns the specified height if present).
		double content = lines.size() > 1 ? axis.crossGap() * (lines.size() - 1) : 0;
		for (final double extent : lineExtents) {
			content += extent;
		}
		this.flexBox.setPageAxis(content);
		final double innerCross = this.flexBox.getInnerPageExtent(params.flow);
		// 2026-12-20: An atomic inline row can overflow on either side without moving a page break.
		// Align against its clamped height even when only max-height limited the content.
		final double singleCross = params.inlineContainer ? innerCross : this.definiteInnerPage();
		final boolean unsafeCross = !params.flexWrap.isWrap() && (params.inlineContainer || singleCross > 0);
		CrossDistribution dist = new CrossDistribution(0, lines.size() > 1 ? axis.crossGap() : 0);
		if (params.flexWrap.isWrap()) {
			dist = this.distributeCross(lineExtents, innerCross, axis.crossGap());
		} else if (unsafeCross && lines.size() == 1) {
			// §9.4 15: a single line of a definite cross size is the container's inner cross size, also when an item is
			// higher (2026-12-01); the line took the highest item's size, so a centered item higher than the line did not
			// overflow it and the others centered on that item (BBC's logo, see the alignment below)
			lineExtents[0] = singleCross;
		} else if (lines.size() == 1 && innerCross > lineExtents[0]) {
			// §9.4: single line (nowrap) + definite cross size uses the container inner cross size as line height.
			lineExtents[0] = innerCross;
		}
		// Cross alignment (use line heights after distribution). wrap-reverse
		// reverses the visual order of lines.
		final boolean crossReversed = params.flexWrap == FlexWrap.WRAP_REVERSE;
		double crossCursor = dist.leading();
		// **Record line boundaries for page breaks** (2026-08-07). Store items in the same
		// order as addFlow so FlexBox.split can directly look up "which item belongs to which line"
		// without searching across containers (the same role as the
		// rows/cells lists in TableRowGroupBox).
		final List<FlexBox.Line> flexLines = new ArrayList<>(lines.size());
		final List<FlexItemBox> flexLineItems = new ArrayList<>(this.items.size());
		final double[] flexLineOffsets = new double[this.items.size()];
		for (int v = 0; v < lines.size(); ++v) {
			final int li = crossReversed ? lines.size() - 1 - v : v;
			final FlexLineBreaker.Line line = lines.get(li);
			final double lineExtent = lineExtents[li];
			final double lineStart = crossCursor;
			final int lineStartFlow = flexLineItems.size();
			for (int k = line.from(); k < line.to(); ++k) {
				final FlexItemContent item = this.items.get(seq[k]);
				final BoxAlignment align = this.resolveAlign(item, crossReversed);
				// Cross-axis auto margins precede align-self/stretch (§8.1):
				// auto at start aligns to the end; auto on both sides centers.
				final boolean crossStartAuto = this.crossMarginAuto(item, false);
				final boolean crossEndAuto = this.crossMarginAuto(item, true);
				double crossOffset = 0;
				if (crossStartAuto || crossEndAuto) {
					final double freeCross = Math.max(0, lineExtent - item.itemBox.alignmentExtent(lineExtent));
					crossOffset = crossStartAuto && crossEndAuto ? freeCross / 2
							: crossStartAuto ? freeCross : 0;
				} else if (align == BoxAlignment.STRETCH) {
					// Stretch only items with auto cross size to line height. The takeover design
					// makes authored backgrounds and frames follow unchanged.
					if (item.itemBox.getBlockParams().size.getPageType(params.flow) == LengthType.AUTO) {
						final double deficit = lineExtent - item.itemBox.getPageExtent(params.flow);
						if (deficit > 0) {
							item.itemBox.setPageAxis(item.itemBox.getInnerPageExtent(params.flow) + deficit);
							item.itemBox.passPageSizeToReplaced(false);
						}
						item.itemBox.fillStretchedPercentages();
					}
				} else {
					final double freeCross = lineExtent - item.itemBox.alignmentExtent(lineExtent);
					// An item higher than the line overflows it on both sides when centered and above it when at the
					// end (the default, unsafe, alignment of CSS Box Alignment §4.4, as in Chrome), in a single line of
					// an absolute page-axis size or an atomic inline row (2026-12-20). BBC's logo in a link of 132px
					// centered in a band of 64px overflowed only below the band (2026-12-01). Elsewhere the overflow stays
					// below, as it did: the line's start would move above the box, which page breaking measures from.
					// Safe alignment keeps the top of the overflowing rv3/c4a item visible (2026-12-20).
					final boolean safe = align == BoxAlignment.SAFE_CENTER || align == BoxAlignment.SAFE_END;
					final double free = unsafeCross && !safe ? freeCross : Math.max(0, freeCross);
					crossOffset = switch (align) {
					case CENTER, SAFE_CENTER -> free / 2;
					case END, SAFE_END -> free;
					default -> 0;
					};
				}
				this.flexBox.getContainer().addFlow(item.itemBox, crossCursor + crossOffset);
				flexLineOffsets[flexLineItems.size()] = crossOffset;
				flexLineItems.add(item.itemBox);
			}
			flexLines.add(new FlexBox.Line(lineStartFlow, line.to() - line.from(), lineStart, lineExtent));
			crossCursor += lineExtent + (v < lines.size() - 1 ? dist.between() : 0);
		}
		if (!this.items.isEmpty()) {
			this.flexBox.setFlexLines(flexLines, flexLineItems, flexLineOffsets);
		}
		this.flexBox.setPageAxis(this.items.isEmpty() ? 0 : Math.max(content, crossCursor));
	}

	/**
	 * Places column items. Cross sizes are computed in advance, in this
	 * processing order: without reading body height, resolve column cross size as the
	 * maximum item explicit width/fit-content, align-content distribution, and stretch items
	 * following column width, then bind. After bind, impose the main size with setPageAxis
	 * (the §9.7 result takes precedence over specified height). Auto margins are outside
	 * the column subset. wrap-reverse reverses column order and item alignment start/end,
	 * symmetrically with row.
	 */
	private void placeColumn(final BlockBuilder target, final MainAxis axis, final int[] seq,
			final List<FlexItemMetrics> metrics, final List<FlexLineBreaker.Line> cols,
			final double[] mainSizeByOriginal, final double[] crossWidthByOriginal, final double[] itemCrossExtras) {
		final FlexParams params = this.flexBox.getFlexParams();
		this.flexBox.markFlexLayout();
		final double innerLine = axis.marginBase;
		final int count = this.items.size();
		// Column cross width = maximum item cross size (explicit width/stretch/fit-content, measureColumnItems)
		final double[] colCross = new double[cols.size()];
		for (int ci = 0; ci < cols.size(); ++ci) {
			final FlexLineBreaker.Line col = cols.get(ci);
			for (int k = col.from(); k < col.to(); ++k) {
				final int oi = seq[k];
				colCross[ci] = Math.max(colCross[ci], crossWidthByOriginal[oi] + itemCrossExtras[oi]);
			}
		}
		if (!params.flexWrap.isWrap() && cols.size() == 1) {
			// A single-line container's line is as wide as the container (§9.4 step 15), so align-items/align-self
			// center and end place narrower items across the whole width (2026-10-08; they stayed at the start)
			colCross[0] = Math.max(colCross[0], innerLine);
		}
		// Cross distribution of columns (wrap only) + stretch items following the resolved column width
		CrossDistribution dist = new CrossDistribution(0, cols.size() > 1 ? axis.crossGap() : 0);
		if (params.flexWrap.isWrap()) {
			dist = this.distributeCross(colCross, innerLine, axis.crossGap());
			for (int ci = 0; ci < cols.size(); ++ci) {
				final FlexLineBreaker.Line col = cols.get(ci);
				for (int k = col.from(); k < col.to(); ++k) {
					final int oi = seq[k];
					final FlexItemContent item = this.items.get(oi);
					final BlockParams p = item.itemBox.getBlockParams();
					if (this.resolveAlign(item, false) == BoxAlignment.STRETCH
							&& p.size.getLineType(params.flow) == LengthType.AUTO && this.ownLine(p, p.intrinsicLine) == null
							&& !this.crossAutoMargin(item)) {
						final double borderBoxAdjust = p.boxSizing == BoxSizingMode.BORDER_BOX
								? itemCrossExtras[oi] - marginLine(p.frame, innerLine)
								: 0;
						crossWidthByOriginal[oi] = this.clampCross(item, Math.max(crossWidthByOriginal[oi],
								colCross[ci] - itemCrossExtras[oi]), innerLine, borderBoxAdjust,
								Math.max(0, innerLine - itemCrossExtras[oi]));
					}
				}
			}
		}
		// Bind in source order (preserve source order for Tagged PDF reading order and structure).
		for (int i = 0; i < count; ++i) {
			final FlexItemContent item = this.items.get(i);
			// In a definite column the post-flexing size is definite even with a content basis (Flexbox §9.8).
			final boolean contentOnly = item.spec.basis().isContent() && !this.flexBox.hasDefinitePageSize();
			item.bind(target, crossWidthByOriginal[i], axis.marginBase,
					contentOnly ? FlexItemContent.NO_PAGE_SIZE
							: this.wrapperMain(item, mainSizeByOriginal[i], axis.marginBase));
			FLEX_ITEM_BINDS.incrementAndGet();
		}
		// Place in visual order. Stack columns along the cross axis (wrap-reverse reverses column order).
		final boolean crossReversed = params.flexWrap == FlexWrap.WRAP_REVERSE;
		double crossCursor = dist.leading();
		double lastMainEnd = 0;
		// Item starts along the page axis, for synthesizing the page-axis ledger (below)
		final double[] starts = new double[count];
		double singleColLeading = 0;
		final List<FlexItemBox> placed = new ArrayList<>(count);
		for (int v = 0; v < cols.size(); ++v) {
			final int ci = crossReversed ? cols.size() - 1 - v : v;
			final FlexLineBreaker.Line col = cols.get(ci);
			double used = axis.mainGap() * (col.count() - 1);
			for (int k = col.from(); k < col.to(); ++k) {
				used += mainSizeByOriginal[seq[k]] + metrics.get(k).outerMainExtra();
			}
			// Main-axis auto margins (the page-axis ones of a column) take the free space first (§8.1, 2026-10-11)
			int autoMargins = 0;
			for (int k = col.from(); k < col.to(); ++k) {
				final FlexItemContent item = this.items.get(seq[k]);
				autoMargins += (this.crossMarginAuto(item, false) ? 1 : 0) + (this.crossMarginAuto(item, true) ? 1 : 0);
			}
			final MainDistribution main = this.distributeMain(axis.mainBase - used, col.count(), autoMargins,
					axis.mainGap(), false);
			double mainCursor = main.leading();
			singleColLeading = main.leading();
			for (int k = col.from(); k < col.to(); ++k) {
				final FlexItemContent item = this.items.get(seq[k]);
				if (this.crossMarginAuto(item, false)) {
					mainCursor += main.autoShare();
				}
				// Resolve the main (page) size (the §9.7 result takes precedence over specified height).
				item.itemBox.setColumnMainSize(this.wrapperMain(item, mainSizeByOriginal[seq[k]], axis.marginBase));
				item.itemBox.passPageSizeToReplaced(true);
				// Cross alignment (line axis): remaining space in the column + column start position.
				// wrap-reverse swaps start/end symmetrically with row (2026-08-02: removed
				// an asymmetry found while checking the unification).
				final double freeCross = Math.max(0, colCross[ci] - item.itemBox.getLineExtent(params.flow));
				final BoxAlignment align = this.resolveAlign(item, crossReversed);
				// Cross-axis auto margins (the line-axis ones of a column) precede align-self (§8.1, 2026-10-08;
				// tailwind's mx-auto button stayed at the start)
				final boolean crossStartAuto = this.mainMarginAuto(item, false);
				final boolean crossEndAuto = this.mainMarginAuto(item, true);
				final double crossOffset = crossStartAuto || crossEndAuto
						? (crossStartAuto && crossEndAuto ? freeCross / 2 : crossStartAuto ? freeCross : 0)
						: align == BoxAlignment.CENTER || align == BoxAlignment.SAFE_CENTER ? freeCross / 2
						: align == BoxAlignment.END || align == BoxAlignment.SAFE_END ? freeCross : 0;
				final double logicalLine = crossCursor + crossOffset;
				final double physicalLine = this.lineToPhysical(params, innerLine, logicalLine,
						logicalLine + item.itemBox.getLineExtent(params.flow));
				item.itemBox.setFlexLineOffset(physicalLine, params.flow.isVertical());
				this.flexBox.getContainer().addFlow(item.itemBox, mainCursor);
				starts[placed.size()] = mainCursor;
				placed.add(item.itemBox);
				mainCursor += mainSizeByOriginal[seq[k]] + metrics.get(k).outerMainExtra()
						+ (this.crossMarginAuto(item, true) ? main.autoShare() : 0)
						+ (k < col.to() - 1 ? main.between() : 0);
			}
			lastMainEnd = Math.max(lastMainEnd, mainCursor);
			crossCursor += colCross[ci] + (v < cols.size() - 1 ? dist.between() : 0);
		}
		this.flexBox.setPageAxis(count == 0 ? 0 : Math.max(axis.mainBase, lastMainEnd));
		// **Synthesize the page-axis ledger** (2026-08-18): a single column simply stacks items
		// on the page axis, so passing a ledger with one item per line lets the same
		// line splitting mechanism as row ({@code FlexBox.split}) work unchanged. Previously it was atomic
		// and fell back to rescue splitting (band clipping), slicing lines at band boundaries
		// in 37% of real documents (app-shell body flex). Storing line starts in the ledger
		// also handles main-axis alignment with leading>0 (center, etc.) directly (2026-08-19).
		if (cols.size() == 1 && !placed.isEmpty()) {
			final List<FlexBox.Line> flexLines = new ArrayList<>(placed.size());
			for (int k = 0; k < placed.size(); ++k) {
				final double end = k + 1 < placed.size() ? starts[k + 1]
						: starts[k] + placed.get(k).getPageExtent(params.flow);
				flexLines.add(new FlexBox.Line(k, 1, starts[k], end - starts[k]));
			}
			this.flexBox.setFlexLines(flexLines, placed);
		} else if (!placed.isEmpty()) {
			// Columns side by side are one line whose items lie at their own offsets in it, as align-self puts them in a
			// row (2026-12-25): cut there, every column goes on. Without a ledger an item longer than a low container ran
			// off the paper.
			this.flexBox.setFlexLines(List.of(new FlexBox.Line(0, placed.size(), 0, lastMainEnd)), placed, starts);
		}
	}

	/**
	 * Single-column fallback (for content-dependent column basis).
	 * Stack items vertically as blocks filling the container inner size.
	 * Do not collapse margins.
	 */
	private void bindFallback(final BlockBuilder target) {
		final FlexParams params = this.flexBox.getFlexParams();
		this.flexBox.markFlexLayout();
		final double innerLine = this.flexBox.getLineSize();
		double pageCursor = 0;
		final List<FlexBox.Line> flexLines = new ArrayList<>(this.items.size());
		final List<FlexItemBox> flexLineItems = new ArrayList<>(this.items.size());
		for (final FlexItemContent item : this.items) {
			final RectFrame frame = item.itemBox.getBlockParams().frame;
			final double lineExtras = marginLine(frame, innerLine) + paddingLine(frame, innerLine)
					+ borderLine(frame);
			item.bind(target, Math.max(0, innerLine - lineExtras), innerLine);
			FLEX_ITEM_BINDS.incrementAndGet();
			this.flexBox.getContainer().addFlow(item.itemBox, pageCursor);
			final double extent = item.itemBox.getPageExtent(params.flow);
			// Page-axis ledger with one item per line (2026-08-18, as synthesized in placeColumn).
			// The fallback path also stacks vertically, so the line splitting mechanism applies unchanged.
			flexLines.add(new FlexBox.Line(flexLineItems.size(), 1, pageCursor, extent));
			flexLineItems.add(item.itemBox);
			pageCursor += extent;
		}
		this.flexBox.setPageAxis(pageCursor);
		if (!flexLineItems.isEmpty()) {
			this.flexBox.setFlexLines(flexLines, flexLineItems);
		}
		this.syncHostCursor(target, params);
	}

	// ------------------------------------------------------------------
	// RetainedFlex (TwoPass host, absorption into parent range)

	/**
	 * Intrinsic content-box size contribution of the entire Flex (single-row
	 * approximation of §9.9). Line axis: min=Σ(item min-content + absolute frame portion),
	 * max=Σ(item max-content + same). For % frames, only the absolute portion counts because
	 * the basis is unresolved (a conservative approximation; bind resolves the width exactly).
	 * Page-axis min is the maximum item minPage (single line). Excludes the frame
	 * (the measurer's normal path adds it exactly once).
	 */
	@Override
	public IntrinsicSizes getIntrinsicSizes() {
		if (!this.flexBox.getFlexParams().flexDirection.isRow()) {
			return this.columnIntrinsicSizes();
		}
		double min = 0, max = 0, minPage = 0, maxPage = 0;
		boolean columnInflated = false;
		final boolean wrap = this.flexBox.getFlexParams().flexWrap.isWrap();
		for (final FlexItemContent item : this.items) {
			final RectFrame frame = item.itemBox.getBlockParams().frame;
			final double extra = marginLine(frame, 0) + paddingLine(frame, 0) + borderLine(frame);
			final double[] contribution = this.lineContributions(item, true);
			// With wrap, min is the "largest item" (each item can wrap to a new line), without the flex basis clamp
			// (Chrome); with nowrap, use the sum.
			min = wrap ? Math.max(min, contribution[2] + extra) : min + contribution[0] + extra;
			max += contribution[1] + extra;
			minPage = Math.max(minPage, item.sizes.minPage());
			maxPage = Math.max(maxPage, item.sizes.maxContentPage());
			columnInflated |= item.sizes.columnInflated() && this.narrows(item);
		}
		if (this.items.size() > 1) {
			// The percentage part contributes zero to intrinsic sizes.
			final double gaps = Math.max(0, this.flexBox.getFlexParams().columnGap) * (this.items.size() - 1);
			max += gaps;
			if (!wrap) {
				min += gaps;
			}
		}
		// The page-axis extent at the max-content line size, as a block passes its own on (2026-11-03): a flex in a flex
		// item counted the items' minPage only, 0 for a line of text, and a block of the other writing mode holding it
		// was 0 thick (the neighbourhood of fuzz-repro/orthogonal-flex-in-float)
		return new IntrinsicSizes(min, Math.max(min, max), minPage, columnInflated, Math.max(minPage, maxPage));
	}

	/**
	 * Whether a row can narrow this item, and the columns in it, below its min-content (2026-11-02, triage §159): it
	 * shrinks and has no automatic minimum. Cut to the paper for columns the row cannot narrow, a flex left its items
	 * outside the box and past the paper, where neither a break nor a rescue saw them: a vertical-rl flex on a horizontal
	 * page lost what stood below the sheet.
	 */
	private boolean narrows(final FlexItemContent item) {
		final BlockParams p = item.itemBox.getBlockParams();
		return item.spec.shrink() > 0 && (this.scrollContainer(item) || this.ownLine(p, p.intrinsicMinLine) != null
				|| !(this.flow().isVertical() ? item.spec.minHeightAuto() : item.spec.minWidthAuto()));
	}

	/**
	 * Intrinsic sizes of a column: the line axis is the cross axis, so the widest item decides min and max (§9.9.1),
	 * counting the item's own width but not its flex-basis (a main-axis length). One that wraps is as wide as its
	 * columns side by side at max-content ({@link #wrappedColumnsLine}). The page-axis min stacks the items and the gaps. Until 2026-10-08 the
	 * row sum applied: a column holding an image and a few lines measured as wide as all of them side by side, and a
	 * grid track sized by it pushed the card past the paper (frontiers-art, once a column with an indefinite main
	 * size was retained).
	 */
	private IntrinsicSizes columnIntrinsicSizes() {
		double min = 0, max = 0, minPage = 0, maxPage = 0;
		boolean columnInflated = false;
		for (final FlexItemContent item : this.items) {
			final RectFrame frame = item.itemBox.getBlockParams().frame;
			final double extra = marginLine(frame, 0) + paddingLine(frame, 0) + borderLine(frame);
			final double[] contribution = this.lineContributions(item, false);
			min = Math.max(min, contribution[0] + extra);
			max = Math.max(max, contribution[1] + extra);
			minPage += item.sizes.minPage();
			maxPage += item.sizes.maxContentPage();
			columnInflated |= item.sizes.columnInflated();
		}
		if (this.items.size() > 1) {
			minPage += this.flexBox.getFlexParams().rowGap * (this.items.size() - 1);
			maxPage += this.flexBox.getFlexParams().rowGap * (this.items.size() - 1);
		}
		if (this.flexBox.getFlexParams().flexWrap.isWrap()) {
			max = Math.max(max, this.wrappedColumnsLine());
		}
		return new IntrinsicSizes(min, Math.max(min, max), minPage, columnInflated, Math.max(minPage, maxPage));
	}

	/**
	 * The line extent of a wrapping column at max-content: its columns, broken at its definite or maximum main size with
	 * every item laid out at its max-content, and the gaps between them (2026-12-25, as Chrome sizes it; the box beside
	 * a shrink-to-fit one was drawn over the second column). 0 for a column that grows with its items.
	 */
	private double wrappedColumnsLine() {
		final FlexParams params = this.flexBox.getFlexParams();
		double main = this.definiteInnerPage();
		if (Double.isNaN(main)) {
			if (params.maxSize.getPageType(params.flow) != LengthType.ABSOLUTE) {
				return 0;
			}
			main = Math.max(0, params.maxSize.getPageLength(params.flow) - pageFrameAdjust(params));
		}
		final MainAxis axis = new MainAxis(false, main, 0);
		final int[] seq = this.visualOrder();
		final double[] measured = new double[this.items.size()];
		for (int i = 0; i < measured.length; ++i) {
			measured[i] = this.items.get(i).sizes.maxContentPage();
		}
		double line = 0;
		final List<FlexLineBreaker.Line> columns = this.breakMainLines(this.buildMetrics(seq, axis, measured), axis);
		for (final FlexLineBreaker.Line column : columns) {
			double widest = 0;
			for (int k = column.from(); k < column.to(); ++k) {
				final FlexItemContent item = this.items.get(seq[k]);
				final RectFrame frame = item.itemBox.getBlockParams().frame;
				widest = Math.max(widest, this.lineContributions(item, false)[1] + marginLine(frame, 0)
						+ paddingLine(frame, 0) + borderLine(frame));
			}
			line += widest;
		}
		return line + Math.max(0, params.columnGap) * Math.max(0, columns.size() - 1);
	}

	/**
	 * An item's min-content and max-content contributions to the container's line, inside its own frame (2026-10-10,
	 * CSS Flexbox §9.9.1 as Chrome sizes them), and the min-content one without the flex basis clamp, which a wrapping
	 * row takes. The item's content size, or its own width: an absolute length (2026-08-05: an empty item with
	 * {@code width:20pt} counted as 0, nested flex containers measured only their text, and default flex-shrink
	 * collapsed the inner items to width 0) or a keyword resolved against the content. In a row, a definite flex base
	 * size caps it when the item cannot grow and floors it when it cannot shrink. Then max-width caps it and min-width
	 * floors it (min wins): a keyword, an absolute length, or for an auto min-width in a row the automatic minimum
	 * (§4.5) of an item whose overflow is visible. Until then the flex basis and the width only floored the
	 * content size and neither max-width nor min-width counted: an item with {@code flex: 1 1 300px} asked 300px of the
	 * container's min-content (Chrome asks its longest word), and a row of buttons with {@code min-width: max-content}
	 * counted only their min-content, so the column holding them shrank below them (Primer's main column, by 113px).
	 *
	 * <p>
	 * An element in a neutral wrapper (a flex or grid container, a table) keeps its frame inside the wrapper, whose
	 * measured content is the element's margin box: its sizes, given for its box-sizing box, take that frame in.
	 * </p>
	 */
	private double[] lineContributions(final FlexItemContent item, final boolean row) {
		final BlockParams p = item.itemBox.getBlockParams();
		final BlockParams element = this.neutralBlocks.get(item.itemBox);
		final double frame = paddingLine(p.frame, 0) + borderLine(p.frame);
		// What a length in the box-sizing box adds or takes off to compare with the content size
		final double adjust = element == null ? (p.boxSizing == BoxSizingMode.BORDER_BOX ? -frame : 0)
				: this.wrappedFrame(item, 0);
		final ReplacedParams image = this.neutralImages.get(item.itemBox);
		final double maxContent = item.sizes.maxContent();
		final double minimum = image == null ? Double.NaN : this.compressibleLineMinimum(image, maxContent);
		final double minContent = Double.isNaN(minimum) ? item.sizes.minContent() : minimum;
		final double[] width = this.lineSize(p, p.intrinsicLine, p.size, adjust, minContent, maxContent);
		double low = Double.isNaN(width[0]) || !Double.isNaN(minimum) ? minContent : width[0];
		double high = Double.isNaN(width[1]) ? maxContent : width[1];
		double unclamped = low;
		if (row) {
			final double basis = this.absoluteBasis(item);
			if (!Double.isNaN(basis)) {
				final double inner = Math.max(0, basis + adjust + this.replacedBasisFrame(item));
				if (item.spec.grow() == 0) {
					low = Math.min(low, inner);
					high = Math.min(high, inner);
				}
				if (item.spec.shrink() == 0) {
					low = Math.max(low, inner);
					high = Math.max(high, inner);
				}
			}
		}
		final double[] max = this.lineSize(p, p.intrinsicMaxLine, p.maxSize, adjust, minContent, maxContent);
		if (!Double.isNaN(max[0])) {
			low = Math.min(low, max[0]);
			unclamped = Math.min(unclamped, max[0]);
			high = Math.min(high, max[1]);
		}
		double[] min;
		if (this.ownLine(p, p.intrinsicMinLine) == null
				&& (this.flow().isVertical() ? item.spec.minHeightAuto() : item.spec.minWidthAuto())) {
			// min-width: auto. In a row, the automatic minimum of an item that does not clip its content: the content
			// size suggestion (the min-content within max-width), or the width when it is smaller. Otherwise none.
			double auto = Double.NaN;
			if (row && !this.scrollContainer(item)) {
				auto = Double.isNaN(max[0]) ? minContent : Math.min(minContent, max[0]);
				if (!Double.isNaN(width[0])) {
					auto = Math.min(auto, width[0]);
				}
			}
			min = new double[] { auto, auto };
		} else {
			min = this.lineSize(p, p.intrinsicMinLine, p.minSize, adjust, minContent, maxContent);
		}
		if (!Double.isNaN(min[0])) {
			low = Math.max(low, min[0]);
			unclamped = Math.max(unclamped, min[0]);
			high = Math.max(high, min[1]);
		}
		return new double[] { Math.max(0, low), Math.max(0, high), Math.max(0, unclamped) };
	}

	/**
	 * An item's width, min-width or max-width as sizes to compare with its content {for the min-content contribution,
	 * for the max-content one}; NaN for none. A keyword is resolved against the content: fit-content is the min-content
	 * for the min-content contribution and the max-content for the other (no space to fit, or all of it), unless its
	 * argument bounds it. A length is in the box-sizing box, which {@code adjust} turns into the content's.
	 */
	private double[] lineSize(final BlockParams p, final net.zamasoft.foliojet.layout.box.params.IntrinsicSize keyword,
			final Dimension size, final double adjust, final double minContent, final double maxContent) {
		final net.zamasoft.foliojet.layout.box.params.IntrinsicSize own = this.ownLine(p, keyword);
		if (own == null) {
			final double length = this.absoluteLine(size);
			final double v = Double.isNaN(length) ? Double.NaN : Math.max(0, length + adjust);
			return new double[] { v, v };
		}
		double low = 0, high = Double.POSITIVE_INFINITY;
		if (own.hasArgument()) {
			final double argument = LayoutUtils.computeLength(own.argument(), 0);
			if (!LayoutUtils.isNone(argument)) {
				low = high = Math.max(0, argument + adjust);
			}
		}
		return new double[] { own.resolve(minContent, maxContent, low), own.resolve(minContent, maxContent, high) };
	}

	/**
	 * Whether an item is a scroll container, so that its automatic minimum is 0 (CSS Flexbox §4.5). For a neutral
	 * wrapper, the overflow of the element it holds (2026-10-10): the wrapper's own is always visible, so an element
	 * with overflow: hidden kept its content's width where Chrome lets it shrink (shadcn-docs' language select, 108.9pt
	 * where Chrome takes 76.5). For a replaced element, its own overflow too (2026-12-14, measured round 52 of COPPER
	 * 4, etc.uz: a {@code <svg width="241" height="241">} chevron in a 12px flex box kept 241px and its arrow, 180pt
	 * wide, lay over the top of every page under the fixed navigation; an inline svg is overflow: hidden, as in
	 * Chrome's UA sheet, and shrinks to the box, an img is not and keeps its size).
	 */
	private boolean scrollContainer(final FlexItemContent item) {
		final net.zamasoft.foliojet.layout.box.params.ReplacedParams image = this.neutralImages.get(item.itemBox);
		if (image != null) {
			return image.overflow.isScrollContainer();
		}
		final BlockParams element = this.neutralBlocks.get(item.itemBox);
		return (element != null ? element : item.itemBox.getBlockParams()).overflow.isScrollContainer();
	}

	/**
	 * What a neutral wrapper's sizes need added to compare with what the element it holds takes (2026-10-10): its
	 * line-axis margins, and its padding and border when its sizes are its content box's. The wrapper takes the
	 * element's sizes as given (startNeutralElementItem) and the element keeps its frame inside it, its margins too
	 * (2026-10-11): a 24px element with margin-left: 8px came out 16px wide after its margin, the next item 8px early
	 * (Chrome 24px), and a content-box element with min-width: 100px and padding: 0 10px came out 100px (Chrome 120px).
	 * 0 for other items.
	 */
	private double wrappedFrame(final FlexItemContent item, final double base) {
		final BlockParams element = this.neutralBlocks.get(item.itemBox);
		if (element == null) {
			return 0;
		}
		return marginLine(element.frame, base) + (element.boxSizing == BoxSizingMode.BORDER_BOX ? 0
				: paddingLine(element.frame, base) + borderLine(element.frame));
	}

	/**
	 * An intrinsic size keyword of an item (its min-width: max-content, say) when the item's own line is the
	 * container's; null otherwise (a vertical item's keywords size its height, the container's page axis).
	 */
	private net.zamasoft.foliojet.layout.box.params.IntrinsicSize ownLine(final BlockParams p,
			final net.zamasoft.foliojet.layout.box.params.IntrinsicSize keyword) {
		return keyword != null && p.flow.isVertical() == this.flow().isVertical() ? keyword : null;
	}

	/** An absolute line-axis length of a Dimension; NaN for auto and percentages (unresolved while measuring). */
	private double absoluteLine(final Dimension size) {
		return size.getLineType(this.flow()) == LengthType.ABSOLUTE ? size.getLineLength(this.flow()) : Double.NaN;
	}

	/** The item's flex basis when it is an absolute length, or its absolute width for {@code flex-basis: auto}; else NaN. */
	private double absoluteBasis(final FlexItemContent item) {
		final net.zamasoft.foliojet.css.value.FlexBasisValue basis = item.spec.basis();
		if (basis.isAuto()) {
			return this.absoluteLine(item.itemBox.getBlockParams().size);
		}
		return !basis.isContent() && basis.getSize() instanceof net.zamasoft.foliojet.css.value.AbsoluteLengthValue length
				? length.getLength()
				: Double.NaN;
	}

	/**
	 * Validation phase for converting the parent to a range (same structure as
	 * GridBuilder.collectAbsorbableItems, no side effects). Validate and list all item bodies
	 * as ordinary nested builders. Already bound items cannot be absorbed (fail closed).
	 */
	boolean collectAbsorbableItems(final LayoutSource log, final long fromId, final long toId,
			final List<TwoPassBlockBuilder> out, final List<RetainedTableBuilder> outTables,
			final List<net.zamasoft.foliojet.layout.fragment.RangeHandle> outRanges,
			final Set<Long> ownedAbsoluteAnchors, final Set<TwoPassBlockBuilder> seen) {
		if (this.bound) {
			return false;
		}
		for (final FlexItemContent item : this.items) {
			if (!item.collectAbsorbable(log, fromId, toId, outRanges, ownedAbsoluteAnchors)) {
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------
	// Physical-axis helpers (WritingMode handles orientation)

	/** Line-axis Dimension value (auto = NaN; resolve % against the reference size; height in vertical writing). */
	private double lineValue(final Dimension size, final double base) {
		return axisValue(size.getLineType(this.flow()), size.getLineLength(this.flow()),
				size.getLineRatio(this.flow()), base);
	}

	/** Page-axis Dimension value (auto = NaN; resolve % against the reference size; width in vertical writing). */
	private double pageValue(final Dimension size, final double base) {
		return axisValue(size.getPageType(this.flow()), size.getPageLength(this.flow()),
				size.getPageRatio(this.flow()), base);
	}

	/**
	 * Resolves dimension values.
	 *
	 * <p>
	 * <b>{@link LengthType#RELATIVE} (a pure percentage) stores the ratio in the value field</b>
	 * ({@code Length.create(ratio, RELATIVE)}). Only {@link LengthType#MIXED}
	 * (calc() combining an absolute length and a percentage) uses the ratio field.
	 *
	 * <p>
	 * Until 2026-08-03, this calculated "length + ratio × basis" without inspecting the type.
	 * As a result, <b>a flex item with {@code width: 66.66%} was read as "0.67 pt", raised
	 * to the automatic minimum size, and collapsed to min-content width</b>.
	 * Bootstrap 5 grids use {@code .row > * { width: 100% }} and
	 * {@code .col-N { width: X% }}, so <b>every Bootstrap document ended up with a type area
	 * that broke after every word</b>. Found in the first document of wave 0, which imported
	 * full-scale documents (PLAN §3). A sweep of 20 million documents never caught it:
	 * the generator does not specify % widths on flex items.
	 * Regression: files/unittest/3120-FLEXBOX/percentage-width.html.
	 */
	private static double axisValue(final LengthType type, final double length, final double ratio,
			final double base) {
		switch (type) {
		case AUTO:
			return Double.NaN;
		case ABSOLUTE:
			return length;
		case RELATIVE:
			return length * base;
		case MIXED:
			return length + ratio * base;
		default:
			throw new IllegalStateException(String.valueOf(type));
		}
	}

	private static double zeroIfNaN(final double value) {
		return Double.isNaN(value) ? 0 : value;
	}

	/**
	 * Line-axis margin sum (absolute part + ratio × basis; auto = 0; top/bottom in vertical writing). The padding
	 * variants clamp each edge to 0 (2026-12-19).
	 */
	private double marginLine(final RectFrame frame, final double base) {
		return insetsAxis(frame.margin, base, this.flow().isVertical(), false);
	}

	private double paddingLine(final RectFrame frame, final double base) {
		return insetsAxis(frame.padding, base, this.flow().isVertical(), true);
	}

	/** Page-axis margin sum (as {@link #marginLine}; left/right in vertical writing). */
	private double marginPage(final RectFrame frame, final double base) {
		return insetsAxis(frame.margin, base, !this.flow().isVertical(), false);
	}

	private double paddingPage(final RectFrame frame, final double base) {
		return insetsAxis(frame.padding, base, !this.flow().isVertical(), true);
	}

	/**
	 * Insets sum on the specified physical axis (horizontal=true: top/bottom; false: left/right).
	 *
	 * <p>
	 * Reading percentages has the same pitfall as {@link #axisValue}: {@code RELATIVE}
	 * stores the ratio in the value field. Flex items with {@code padding: 5%} were treated
	 * as 0.05 pt (fixed along with the width issue on 2026-08-03).
	 */
	private static double insetsAxis(final Insets insets, final double base, final boolean horizontal,
			final boolean padding) {
		final double start, end;
		if (horizontal) {
			start = insetValue(insets.getTopType(), insets.getTop(), insets.getTopRatio(), base);
			end = insetValue(insets.getBottomType(), insets.getBottom(), insets.getBottomRatio(), base);
		} else {
			start = insetValue(insets.getLeftType(), insets.getLeft(), insets.getLeftRatio(), base);
			end = insetValue(insets.getRightType(), insets.getRight(), insets.getRightRatio(), base);
		}
		// Clamp each resolved padding edge separately. Margins can be negative.
		return padding ? Math.max(0, start) + Math.max(0, end) : start + end;
	}

	/** One edge of Insets (auto is 0 and contributes nothing to the sum). */
	private static double insetValue(final LengthType type, final double length, final double ratio,
			final double base) {
		if (type == LengthType.AUTO) {
			return 0;
		}
		return axisValue(type, length, ratio, base);
	}

	/** Sum of line-axis border widths (top/bottom in vertical writing). */
	private double borderLine(final RectFrame frame) {
		return this.flow().isVertical() ? frame.border.getTop().width + frame.border.getBottom().width
				: frame.border.getLeft().width + frame.border.getRight().width;
	}

	/** Sum of page-axis border widths (left/right in vertical writing). */
	private double borderPage(final RectFrame frame) {
		return this.flow().isVertical() ? frame.border.getLeft().width + frame.border.getRight().width
				: frame.border.getTop().width + frame.border.getBottom().width;
	}

	/**
	 * Returns whether a main-axis (line-axis) margin is auto (end = trailing; top/bottom in vertical writing). The
	 * start is the right one in horizontal rtl ({@link #lineAxisRtl}).
	 */
	private boolean mainMarginAuto(final FlexItemContent item, final boolean end) {
		final Insets margin = item.itemBox.getBlockParams().frame.margin;
		if (this.flow().isVertical()) {
			return (end ? margin.getBottomType() : margin.getTopType()) == LengthType.AUTO;
		}
		return (end != this.lineAxisRtl() ? margin.getRightType() : margin.getLeftType()) == LengthType.AUTO;
	}

	/**
	 * Whether the line axis runs from right to left: a horizontal container with {@code direction: rtl} (2026-11-30).
	 * Its items are placed along the line axis from the inline start, as in ltr, and mirrored in
	 * {@link #lineToPhysical}: the first item at the right, {@code justify-content: flex-start} and
	 * {@code align-items: flex-start} of a column at the right, {@code row-reverse} from the left. Each item keeps its
	 * physical margins, which the mirrored extent holds. Until then the items of an rtl row ran from the left (Chrome
	 * from the right), which turned the stars of the rating widgets that reverse their order with {@code direction:
	 * rtl} the wrong way round, and the navigations of right-to-left pages. Vertical writing keeps its line axis.
	 */
	private boolean lineAxisRtl() {
		final FlexParams params = this.flexBox.getFlexParams();
		return !params.flow.isVertical()
				&& params.direction == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL;
	}

	/** The physical start of the line-axis interval {@code [start, end]} measured from the inline start. */
	private double lineToPhysical(final FlexParams params, final double lineExtent, final double start,
			final double end) {
		return this.lineAxisRtl() ? lineExtent - end : LayoutUtils.inlineToPhysical(params, lineExtent, start, end);
	}

	/** Whether a column item has an auto cross-axis margin (a line-axis one): it is not stretched (§9.4 step 11). */
	private boolean crossAutoMargin(final FlexItemContent item) {
		return this.mainMarginAuto(item, false) || this.mainMarginAuto(item, true);
	}

	/**
	 * Returns whether a page-axis margin is auto at the start or the end side (a row's cross axis; a column's main
	 * axis since 2026-10-11): right/left in vertical-rl, left/right in vertical-lr. vertical-rl read the left margin as
	 * the start until 2026-10-11, so margin-left: auto put an item at the left of a row (Chrome at the right).
	 */
	private boolean crossMarginAuto(final FlexItemContent item, final boolean end) {
		final Insets margin = item.itemBox.getBlockParams().frame.margin;
		final WritingMode flow = this.flow();
		if (flow.isVertical()) {
			return (end == (flow == WritingMode.LR) ? margin.getRightType() : margin.getLeftType()) == LengthType.AUTO;
		}
		return (end ? margin.getBottomType() : margin.getTopType()) == LengthType.AUTO;
	}

	/**
	 * Returns item indexes in order-modified document order (ascending {@code order}, ties kept in recording
	 * order, §5.4). Line breaking uses this order; a reverse main axis then mirrors the items within
	 * each line ({@link #reverseWithinLines}), and the justify side is mirrored by the mapper's toFlexJustify.
	 * Binding stays in source order (keeps the Tagged PDF reading order and structure in source order).
	 */
	private int[] visualOrder() {
		final Integer[] seq = new Integer[this.items.size()];
		for (int i = 0; i < seq.length; ++i) {
			seq[i] = i;
		}
		Arrays.sort(seq,
				(x, y) -> Integer.compare(this.items.get(x).spec.order(), this.items.get(y).spec.order()));
		final int[] result = new int[seq.length];
		for (int i = 0; i < seq.length; ++i) {
			result[i] = seq[i];
		}
		return result;
	}

	/** Mirrors each line's range of {@code seq} in place on a copy (reverse main axis, 2026-10-07). */
	private static int[] reverseWithinLines(final int[] seq, final List<FlexLineBreaker.Line> lines) {
		final int[] result = seq.clone();
		for (final FlexLineBreaker.Line line : lines) {
			for (int k = line.from(); k < line.to(); ++k) {
				result[k] = seq[line.from() + line.to() - 1 - k];
			}
		}
		return result;
	}

	/** The same mirroring for the per-position metrics. */
	private static <T> List<T> reverseWithinLines(final List<T> list, final List<FlexLineBreaker.Line> lines) {
		final List<T> result = new ArrayList<>(list);
		for (final FlexLineBreaker.Line line : lines) {
			for (int k = line.from(); k < line.to(); ++k) {
				result.set(k, list.get(line.from() + line.to() - 1 - k));
			}
		}
		return result;
	}

	/** Synchronizes the host flow cursor (same structure as the end of GridBuilder.bind). */
	private void syncHostCursor(final BlockBuilder target, final FlexParams params) {
		final LayoutContext.Flow active = target.getFlow();
		assert active.box == this.flexBox : "Flex bindでactive flowがFlexではない: " + active.box;
		target.setPageAxis(active.pageAxis + this.flexBox.getInnerPageExtent(params.flow));
	}
}
