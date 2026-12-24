package net.zamasoft.foliojet.css.style;

import java.awt.geom.AffineTransform;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.Declaration;
import net.zamasoft.foliojet.css.MarginBoxName;
import net.zamasoft.foliojet.css.StyleContext;
import net.zamasoft.foliojet.css.counterstyle.CounterStyles;
import net.zamasoft.foliojet.css.value.AttrValue;
import net.zamasoft.foliojet.css.value.CounterValue;
import net.zamasoft.foliojet.css.value.CountersValue;
import net.zamasoft.foliojet.css.value.QuoteValue;
import net.zamasoft.foliojet.css.value.QuotesValue;
import net.zamasoft.foliojet.css.value.TargetCounterValue;
import net.zamasoft.foliojet.css.value.TargetTextValue;
import net.zamasoft.foliojet.css.value.URIValue;
import net.zamasoft.foliojet.css.value.StringFunctionValue;
import net.zamasoft.foliojet.css.value.ElementFunctionValue;
import net.zamasoft.foliojet.ua.PageAssignmentState;
import net.zamasoft.foliojet.css.value.StringValue;
import net.zamasoft.foliojet.css.value.TextAlignValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.VerticalAlignValue;
import net.zamasoft.foliojet.css.value.VisibilityValue;
import net.zamasoft.foliojet.css.util.BoxValueUtils;
import net.zamasoft.foliojet.css.impl.property.box.BoxSizing;
import net.zamasoft.foliojet.css.impl.property.box.LogicalSide;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.impl.property.box.Side;
import net.zamasoft.foliojet.css.impl.property.box.VerticalAlign;
import net.zamasoft.foliojet.css.impl.property.box.Visibility;
import net.zamasoft.foliojet.css.impl.property.content.Content;
import net.zamasoft.foliojet.css.impl.property.content.Quotes;
import net.zamasoft.foliojet.css.impl.property.text.TextAlign;
import net.zamasoft.foliojet.css.impl.property.text.TextFillColor;
import net.zamasoft.foliojet.layout.DocumentBuilder;
import net.zamasoft.foliojet.layout.MeasurePageGenerator;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.impl.InlineReplacedBox;
import net.zamasoft.foliojet.layout.box.impl.PageBox;
import net.zamasoft.foliojet.layout.box.impl.TargetCounterSlotImage;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.content.Container;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.CellAlign;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.InlinePos;
import net.zamasoft.foliojet.layout.box.params.ReplacedParams;
import net.zamasoft.foliojet.layout.box.params.RectFrame;
import net.zamasoft.foliojet.layout.box.params.TypesettingMode;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.foliojet.layout.sizing.MeasuredIntrinsics;
import net.zamasoft.foliojet.layout.visitor.Visitor;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.CounterScope;
import net.zamasoft.foliojet.ua.ImageLoadDiagnostics;
import net.zamasoft.foliojet.ua.PageRef;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.props.UAProps;
import net.zamasoft.foliojet.css.style.running.RunningRenderer;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.text.TextRole;

/**
 * Layout and drawing of page margin boxes (css-page-3 §7).
 *
 * <p>
 * Called when a page is finalized (drawPage). Does not touch the live StyleBuilder /
 * DocumentBuilder / LayoutSource. Lays out each box in an isolated mini-layout with a
 * fresh DocumentBuilder (same isolation principle as SourceReplayer).
 * </p>
 *
 * <p>
 * Content: strings; counter()/counters() (page-level counters: page/pages and those from @page counter-*);
 * string() and element() (GCPM); and since 2026-12-24 what {@code ::before} takes: url() images, quotes, leader(),
 * attr() (of the root element, as in Chrome), target-counter()/target-counters()/target-text() (under the flow's
 * conditions). They were dropped without a message. A box is a block whose style inherits from the page context
 * (PageSequence.pageStyle: the {@code @page} rules, not the root element), mapped as any block's text is;
 * vertical-align (top/middle/bottom) and margin/border/padding/background are the box's own.
 * Vertical writing (writing-mode) since 2026-09-06: vertical-align controls top/bottom alignment,
 * the group of lines is centered in the band, and the background fills the region
 * (matching Vivliostyle observations). Width distribution uses the basic css-page-3 §7.3 form
 * (center takes precedence; otherwise proportional to max-content).
 * Absolute {@code width}/{@code height} (2026-10-15) size the box inside its region and put it
 * against the page area, as Vivliostyle does: center boxes stay centered, auto margins center the box.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
final class MarginBoxes {
	/** A sufficiently large dimension for max-content measurement. */
	private static final double INFINITE = 1e6;

	private MarginBoxes() {
		// pure functions
	}

	/**
	 * Lays out and draws the page's margin boxes.
	 *
	 * @param ua           user agent
	 * @param styleContext style context (obtains margin box declarations)
	 * @param pageElement  current page pseudo-element (:left/:right/:first)
	 * @param pageContext  makes the style of the page context, the parent of the boxes' styles
	 * @param pageBox      finalized page
	 * @param drawer       drawing destination (coordinates originate at the page content area)
	 * @param visitor      visitor
	 * @param blank        whether this is an empty page caused by a forced page break ({@code @page :blank})
	 */
	static void draw(final UserAgent ua, final StyleContext styleContext, final CSSElement pageElement,
			final String pageName, final Supplier<CSSStyle> pageContext, final PageBox pageBox, final Drawer drawer,
			final Visitor visitor, final RunningRenderer running, final boolean blank) {
		final Map<MarginBoxName, Declaration> declarations = styleContext.pageMarginBoxes(pageElement, pageName,
				blank);
		if (declarations.isEmpty()) {
			return;
		}
		final CSSStyle context = pageContext.get();
		final BoxStyleMapper mapper = new BoxStyleMapper(ua, styleContext);
		final Map<MarginBoxName, Box> boxes = new EnumMap<MarginBoxName, Box>(MarginBoxName.class);
		for (final Map.Entry<MarginBoxName, Declaration> e : declarations.entrySet()) {
			final Box box = Box.create(ua, mapper, context, e.getKey(), e.getValue(), running);
			if (box != null) {
				boxes.put(e.getKey(), box);
			}
		}
		if (boxes.isEmpty()) {
			return;
		}

		// Drawer coordinates originate at the page content area (paper origin is (-margin.left, -margin.top)).
		// PageBox width/height cover the whole sheet, so subtract margins.
		final AbsoluteInsets margin = pageBox.getFrame().margin;
		final double contentW = pageBox.getWidth() - margin.left - margin.right;
		final double contentH = pageBox.getHeight() - margin.top - margin.bottom;

		// Top/bottom bands (content area width between corners). A box of explicit height sits against the page area.
		band(ua, boxes, MarginBoxName.TOP_LEFT, MarginBoxName.TOP_CENTER, MarginBoxName.TOP_RIGHT, 0, -margin.top,
				contentW, margin.top, 1, drawer, visitor);
		band(ua, boxes, MarginBoxName.BOTTOM_LEFT, MarginBoxName.BOTTOM_CENTER, MarginBoxName.BOTTOM_RIGHT, 0,
				contentH, contentW, margin.bottom, 0, drawer, visitor);

		// Corners
		corner(ua, boxes.get(MarginBoxName.TOP_LEFT_CORNER), -margin.left, -margin.top, margin.left, margin.top, 1, 1,
				drawer, visitor);
		corner(ua, boxes.get(MarginBoxName.TOP_RIGHT_CORNER), contentW, -margin.top, margin.right, margin.top, 0, 1,
				drawer, visitor);
		corner(ua, boxes.get(MarginBoxName.BOTTOM_LEFT_CORNER), -margin.left, contentH, margin.left, margin.bottom, 1,
				0, drawer, visitor);
		corner(ua, boxes.get(MarginBoxName.BOTTOM_RIGHT_CORNER), contentW, contentH, margin.right, margin.bottom, 0, 0,
				drawer, visitor);

		// Side columns (content area height between corners)
		column(ua, boxes, MarginBoxName.LEFT_TOP, MarginBoxName.LEFT_MIDDLE, MarginBoxName.LEFT_BOTTOM, -margin.left,
				0, margin.left, contentH, 1, drawer, visitor);
		column(ua, boxes, MarginBoxName.RIGHT_TOP, MarginBoxName.RIGHT_MIDDLE, MarginBoxName.RIGHT_BOTTOM, contentW,
				0, margin.right, contentH, 0, drawer, visitor);
	}

	/**
	 * Distributes widths and places the three boxes in a top/bottom band (basic css-page-3 §7.3:
	 * if a center box exists, fix it at the center with equal sides; otherwise proportional to max-content).
	 */
	private static void band(final UserAgent ua, final Map<MarginBoxName, Box> boxes, final MarginBoxName leftName,
			final MarginBoxName centerName, final MarginBoxName rightName, final double x, final double y,
			final double w, final double h, final double ay, final Drawer drawer, final Visitor visitor) {
		final Box left = boxes.get(leftName);
		final Box center = boxes.get(centerName);
		final Box right = boxes.get(rightName);
		if (left == null && center == null && right == null) {
			return;
		}
		final double[] widths = shares(left == null ? null : left.widths(ua), center == null ? null : center.widths(ua),
				right == null ? null : right.widths(ua), w);
		place(ua, left, x, y, widths[0], h, 0, crossY(left, ay), drawer, visitor);
		place(ua, center, x + (w - widths[1]) / 2, y, widths[1], h, 0.5, crossY(center, ay), drawer, visitor);
		place(ua, right, x + w - widths[2], y, widths[2], h, 1, crossY(right, ay), drawer, visitor);
	}

	/**
	 * Distributes heights and places the three boxes in a side column (vertical version of a band).
	 */
	private static void column(final UserAgent ua, final Map<MarginBoxName, Box> boxes, final MarginBoxName topName,
			final MarginBoxName middleName, final MarginBoxName bottomName, final double x, final double y,
			final double w, final double h, final double ax, final Drawer drawer, final Visitor visitor) {
		final Box top = boxes.get(topName);
		final Box middle = boxes.get(middleName);
		final Box bottom = boxes.get(bottomName);
		if (top == null && middle == null && bottom == null) {
			return;
		}
		final double[] heights = shares(top == null ? null : top.heights(ua, w, h),
				middle == null ? null : middle.heights(ua, w, h), bottom == null ? null : bottom.heights(ua, w, h), h);
		place(ua, top, x, y, w, heights[0], crossX(top, ax), 0, drawer, visitor);
		place(ua, middle, x, y + (h - heights[1]) / 2, w, heights[1], crossX(middle, ax), 0.5, drawer, visitor);
		place(ua, bottom, x, y + h - heights[2], w, heights[2], crossX(bottom, ax), 1, drawer, visitor);
	}

	/**
	 * What a box takes along its edge, margins, border and padding included.
	 *
	 * @param explicit  its width (height in a side column) when one is specified, infinite when auto
	 * @param preferred the size of its content on one line
	 * @param minimum   the least it can be drawn in: its longest word, or the lines of a side box
	 * @param em        its font size, the space to the text of a longer box that wraps beside it
	 */
	private record Sizes(double explicit, DoubleSupplier preferred, DoubleSupplier minimum, double em) {
	}

	/**
	 * The shares of the three boxes of an edge (css-page-3 §7.3): a middle box takes the size of its content and the
	 * boxes beside it half of the rest each; without one a box of explicit size keeps it and the other takes the rest,
	 * and two auto boxes share in proportion to their content; a box alone takes the edge.
	 *
	 * <p>
	 * Where the contents do not fit side by side, the edge is cut into one part more than it has boxes (2026-12-24). A
	 * box that needs no more than a part keeps its line, and the longer ones wrap one em away from it: they have a part
	 * each, and share the rest in proportion to what they lack. A middle box as long as the edge, or an explicit size
	 * as large, left the others nothing, and the page number beside a long title was not in the PDF at all. This
	 * differs from css-page-3 and Chrome, which shrink every box in proportion: the page number would wrap too. No
	 * share is less than its box can be drawn in, and shares may overlap for that.
	 * </p>
	 *
	 * @return the sizes of the first box, from the start of the edge, of the middle box, and of the last, at its end
	 */
	private static double[] shares(final Sizes first, final Sizes middle, final Sizes last, final double total) {
		if (middle == null && (first == null || last == null)) {
			return new double[] { total, 0, total };
		}
		final double firstLeast = least(first, total), lastLeast = least(last, total);
		if (middle != null) {
			double size = preferred(middle);
			if (size + 2 * Math.max(preferred(first), preferred(last)) > total) {
				// the boxes beside it are as wide as each other: one of two parts
				size = share(size, 2 * Math.max(preferredApart(first), preferredApart(last)), total / 4, total / 2, total);
				size = Math.max(Math.min(size, total - 2 * Math.max(firstLeast, lastLeast)), least(middle, total));
			}
			final double rest = (total - size) / 2;
			return new double[] { Math.max(rest, firstLeast), size, Math.max(rest, lastLeast) };
		}
		double share;
		if (Double.isFinite(first.explicit)) {
			share = first.explicit;
		} else if (Double.isFinite(last.explicit)) {
			share = total - last.explicit;
		} else {
			final double a = preferred(first), b = preferred(last);
			if (a + b <= total) {
				share = a + b <= 0 ? total / 2 : total * a / (a + b);
				return new double[] { share, 0, total - share };
			}
			share = share(preferredApart(first), preferredApart(last), total / 3, total / 3, total);
		}
		share = Math.max(Math.min(share, total - lastLeast), firstLeast);
		return new double[] { share, 0, Math.max(total - share, lastLeast) };
	}

	/** The share of {@code a}, which does not fit beside {@code b}: its part, and the rest by what each still lacks. */
	private static double share(final double a, final double b, final double partOfA, final double partOfB,
			final double total) {
		final double sureA = Math.min(a, partOfA), sureB = Math.min(b, partOfB);
		return sureA + (total - sureA - sureB) * (a - sureA) / (a - sureA + b - sureB);
	}

	private static double preferred(final Sizes sizes) {
		return sizes == null ? 0 : sizes.preferred.getAsDouble();
	}

	private static double preferredApart(final Sizes sizes) {
		return sizes == null ? 0 : preferred(sizes) + sizes.em;
	}

	private static double least(final Sizes sizes, final double total) {
		return sizes == null ? 0 : Math.min(sizes.minimum.getAsDouble(), total);
	}

	/** Places a corner box against the page area's corner; auto margins center it on that axis. */
	private static void corner(final UserAgent ua, final Box box, final double x, final double y, final double w,
			final double h, final double ax, final double ay, final Drawer drawer, final Visitor visitor) {
		place(ua, box, x, y, w, h, crossX(box, ax), crossY(box, ay), drawer, visitor);
	}

	/** Position on the cross axis of a top/bottom band: auto margin-top and margin-bottom center the box. */
	private static double crossY(final Box box, final double ay) {
		return box != null && box.autoMarginY ? 0.5 : ay;
	}

	/** Position on the cross axis of a side column: auto margin-left and margin-right center the box. */
	private static double crossX(final Box box, final double ax) {
		return box != null && box.autoMarginX ? 0.5 : ax;
	}

	/**
	 * Lays out and draws a box in a rectangle (vertical position follows vertical-align).
	 * A box of explicit width or height narrower than the rectangle takes that size and sits at {@code ax}/{@code ay}
	 * of the slack (0 start, 0.5 center, 1 end).
	 */
	private static void place(final UserAgent ua, final Box box, double x, double y, double w, double h,
			final double ax, final double ay, final Drawer drawer, final Visitor visitor) {
		if (box == null || w <= 0 || h <= 0) {
			return;
		}
		// A size larger than the region is kept too: the box reaches out of the region on the side away from the
		// page area (a 40pt badge in a 30pt margin stays round).
		if (Double.isFinite(box.outerWidth())) {
			x += (w - box.outerWidth()) * ax;
			w = box.outerWidth();
		}
		if (Double.isFinite(box.outerHeight())) {
			y += (h - box.outerHeight()) * ay;
			h = box.outerHeight();
		}
		final boolean text = box.running == null;
		final PageBox mini = box.layout(ua, w, h, text);
		if (mini == null) {
			return;
		}
		final boolean vertical = box.params.flow.isVertical();
		// Align on physical axes (2026-09-06, user handoff §4, Vivliostyle observations):
		// vertical-align controls top/bottom (y) alignment in both horizontal and vertical writing.
		// Vertical writing stacks lines along x, so center the group of lines in the band
		// (do not use text-align for inline-axis alignment in vertical writing; Box.create fixes it to start).
		// Horizontal padding/margins only narrow the content box and do not affect wrapping;
		// vertical padding/margins shorten the line length.
		// Lay out a vertical mini-page once with line length=region height (so percentage
		// padding uses the same basis as placement). Keep the frame (background/borders)
		// over the whole region and shift only the content by dy (as in Vivliostyle: the background fills the region).
		// If line start is the physical bottom (sideways-lr, vertical rtl), content is already
		// at the bottom, so shift dy toward the top by the remaining space. Running templates
		// align along the inline axis using their own text-align; do not add dy and double the alignment.
		// String boxes are fixed to the region, so determine alignment inside padding (the content box)
		// from the inner container's actual size. Running templates retain the previous behavior
		// (box matches content size; alignment uses the mini-page's outer dimensions).
		final RectFrame frame = box.params.frame;
		final Container inner = text ? innerContainer(mini) : null;
		final double innerW = text ? Math.max(0, w - frame.margin.getLeft() - frame.margin.getRight()
				- frame.border.getFrameWidth() - frame.padding.getLeft() - frame.padding.getRight()) : w;
		final double innerH = text ? Math.max(0, h - frame.margin.getTop() - frame.margin.getBottom()
				- frame.border.getFrameHeight() - frame.padding.getTop() - frame.padding.getBottom()) : h;
		final double blockSize = inner != null ? inner.getContentSize() : mini.getContainer().getContentSize();
		final double extent = !vertical ? blockSize
				: box.running != null ? h : MeasuredIntrinsics.usedLineExtent(inner, box.params.flow);
		final double slack = Math.max(0, innerH - extent);
		double dy;
		switch (box.verticalAlign) {
		case START:
			dy = 0;
			break;
		case END:
			dy = slack;
			break;
		default:
			// MIDDLE / BASELINE (treated as middle in margin boxes)
			dy = slack / 2;
			break;
		}
		if (vertical && inlineStartsAtBottom(box.params)) {
			dy -= slack;
		}
		final double dx = vertical ? Math.max(0, (innerW - blockSize) / 2) : 0;
		// frames is the background/border layer; draw is the content layer (same two layers as PageBox.drawFlow).
		// A vertical RL mini-page stacks lines from the right edge, so shift x to the left.
		final double drawX = x + (box.params.flow == WritingMode.RL ? -dx : dx);
		final double drawY = y + dy;
		// Running heads and page numbers are not body text (the run kind of Paged SVG)
		mini.pushTextRole(TextRole.MARGIN);
		try {
			if (box.running != null) {
				RunningRenderer.draw(mini, drawer, drawX, drawY);
			} else {
				// Keep the frame (background/borders) in the box fixed to the region; align only the drawn content.
				mini.frames(mini, drawer, null, new AffineTransform(), x, y);
				mini.draw(mini, drawer, visitor, null, new AffineTransform(), drawX, drawY, drawX, drawY);
			}
		} finally {
			mini.popTextRole();
		}
	}

	/** The inner container of the mini-page's first block box (the margin box itself). */
	private static Container innerContainer(final PageBox mini) {
		final AbstractContainerBox[] found = { null };
		mini.getContainer().eachFlowBox(b -> {
			if (found[0] == null && b instanceof AbstractContainerBox c) {
				found[0] = c;
			}
		});
		return found[0] == null ? mini.getContainer() : found[0].getContainer();
	}

	/**
	 * Whether line start is the physical bottom in a vertical mini-page (content already at the bottom).
	 * Use the same conditions as actual line-box reversal: for sideways,
	 * {@code LayoutUtils.inlineToPhysical} always reverses BOTTOM_TO_TOP progression;
	 * for ordinary vertical rtl, {@code AbstractLineBox} swaps start/end only when paragraph
	 * bidi is enabled (2026-09-06).
	 */
	private static boolean inlineStartsAtBottom(final BlockParams params) {
		if (TypesettingMode.usesSidewaysInlineAxis(params.flow, params.writingModeVariant)) {
			return TypesettingMode.inlineProgression(params.flow, params.writingModeVariant,
					params.direction) == TypesettingMode.InlineProgression.BOTTOM_TO_TOP;
		}
		return params.direction == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL;
	}

	/** One piece of a margin box's content, in order: text, an inline image or number field, or a leader. */
	private sealed interface Part {
		/** Feeds the piece into the box being laid out. */
		void layout(DocumentBuilder doc);
	}

	private record Text(String text) implements Part {
		public void layout(final DocumentBuilder doc) {
			final char[] ch = this.text.toCharArray();
			doc.characters(-1, ch, 0, ch.length, false);
		}
	}

	private record Replaced(ReplacedParams params) implements Part {
		public void layout(final DocumentBuilder doc) {
			// Laid out more than once (measurement, placement): a box each time, as for text
			doc.addReplacedBox(new InlineReplacedBox(this.params, new InlinePos()));
		}
	}

	private record Leader(String pattern) implements Part {
		public void layout(final DocumentBuilder doc) {
			// Its box asks for the whole edge, and gets what the boxes beside it leave (see shares)
			doc.addLeader(this.pattern);
		}
	}

	/**
	 * The composed result for one margin box (style + content).
	 */
	private static final class Box {
		final BlockParams params;

		final List<Part> parts;
		final RunningRenderer.Content running;

		final CellAlign verticalAlign;

		/** Explicit width and height including padding, border and margins; infinite when auto. */
		private double outerWidth = Double.POSITIVE_INFINITY, outerHeight = Double.POSITIVE_INFINITY;

		/** Whether both margins on the axis are auto (the box then centers in its region). */
		boolean autoMarginX, autoMarginY;

		private double preferredWidth = -1, minimumWidth = -1;

		private Box(BlockParams params, List<Part> parts, CellAlign verticalAlign, RunningRenderer.Content running) {
			this.params = params;
			this.parts = parts;
			this.verticalAlign = verticalAlign;
			this.running = running;
		}

		double outerWidth() {
			return this.outerWidth;
		}

		double outerHeight() {
			return this.outerHeight;
		}

		/** What the box takes of a top or bottom band. */
		Sizes widths(final UserAgent ua) {
			final double em = this.params.fontStyle.getSize();
			return Double.isFinite(this.outerWidth)
					? new Sizes(this.outerWidth, this::outerWidth, this::outerWidth, em)
					: new Sizes(this.outerWidth, () -> this.preferredWidth(ua), () -> this.minimumWidth(ua), em);
		}

		/**
		 * What the box takes of a side column of the given width: vertical lines can be cut, horizontal ones keep their
		 * height.
		 */
		Sizes heights(final UserAgent ua, final double width, final double availableHeight) {
			final double em = this.params.fontStyle.getSize();
			if (Double.isFinite(this.outerHeight)) {
				return new Sizes(this.outerHeight, this::outerHeight, this::outerHeight, em);
			}
			final DoubleSupplier height = () -> this.preferredHeight(ua, width, availableHeight);
			return new Sizes(this.outerHeight, height,
					this.params.flow.isVertical() ? () -> this.preferredHeight(ua, width, 0) : height, em);
		}

		/**
		 * Composes a box from declarations. Returns null if no content is generated.
		 */
		static Box create(final UserAgent ua, final BoxStyleMapper mapper, final CSSStyle context,
				final MarginBoxName name, final Declaration declaration, final RunningRenderer renderer) {
			// 2026-12-24: a child of the page context, so font, color and the other inherited properties come from
			// @page (the style had no parent: always the initial 16px black serif, and font-size: 2em was 32px
			// whatever the page said). var() reaches the root element through the page context's fallback.
			final CSSStyle style = CSSStyle.getCSSStyle(ua, context, CSSElement.BEFORE);
			// UA defaults for each box position (equivalent to css-page-3 Appendix A).
			// Set before applyProperties so declarations can override them.
			style.set(TextAlign.INFO, defaultTextAlign(name));
			style.set(VerticalAlign.INFO, defaultVerticalAlign(name));
			declaration.applyProperties(style);

			final Value[] contents = Content.get(style);
			if (contents == null) {
				return null;
			}
			// 2026-12-24: the text properties of any block (text-transform, text-indent, text-decoration, text-shadow,
			// ... were not carried: a hand-written list of nine fields). Of the properties of the box itself only
			// visibility applies: opacity, transform, filter, blend mode, zoom and z-index do nothing on a margin
			// box (as before, and as in Chrome).
			final BlockParams params = new BlockParams();
			params.element = style.getCSSElement();
			mapper.setupText(params, style);
			mapper.setupLine(params, style);
			if (Visibility.get(style) != VisibilityValue.VISIBLE) {
				params.opacity = 0f;
			}
			final Parts parts = new Parts(ua, style, params);
			RunningRenderer.Content running = null;
			for (final Value v : contents) {
				switch (v) {
				case StringValue str -> parts.text(str.getString());
				case CounterValue counter -> parts
						.text(CounterStyles.of(ua).text(counterValue(ua, counter.getName()), counter.getStyle()));
				case CountersValue counters -> parts
						.text(CounterStyles.of(ua).text(counterValue(ua, counters.getName()), counters.getStyle()));
				case StringFunctionValue sf -> {
					final PageAssignmentState.Resolution<String> result = ua.getPassContext().getStringState()
							.resolve(sf.getName(), sf.getMode());
					if (result.presence() == PageAssignmentState.Presence.VALUE) {
						parts.text(result.value());
					}
				}
				case ElementFunctionValue element -> {
					running = renderer.prepare(element, style);
					if (running == null) {
						return null;
					}
				}
				case QuoteValue quote -> parts.quote(quote);
				case AttrValue attr -> {
					final String value = parts.attr(attr.getName(), "attr(" + attr.getName() + ")");
					if (value != null) {
						parts.text(value);
					}
				}
				case URIValue uri -> parts.image(uri.getURI());
				case TargetCounterValue target -> parts.targetCounter(target);
				case TargetTextValue target -> parts.targetText(target);
				case net.zamasoft.foliojet.css.value.LeaderValue leader -> parts.add(new Leader(leader.getPattern()));
				default -> throw new IllegalStateException(String.valueOf(v));
				}
			}

			params.frame = RectFrame.create(
					BoxValueUtils.toInsets(Margin.get(style, Side.TOP), Margin.get(style, Side.RIGHT),
							Margin.get(style, Side.BOTTOM), Margin.get(style, Side.LEFT)),
					BoxStyleMapper.createRectBorder(style), BoxStyleMapper.createBackground(style),
					BoxValueUtils.toInsets(Padding.get(style, Side.TOP), Padding.get(style, Side.RIGHT),
							Padding.get(style, Side.BOTTOM), Padding.get(style, Side.LEFT)));
			if (params.flow.isVertical()) {
				// place() uses vertical-align for inline-axis (top/bottom) alignment in vertical writing.
				// The mini-page line length is exactly the band height, so setting center here
				// would move a vertical-align: top running header to the vertical center.
				params.textAlign = net.zamasoft.foliojet.layout.box.params.AbstractLineParams.TEXT_ALIGN_START;
				params.textAlignLast = net.zamasoft.foliojet.layout.box.params.AbstractLineParams.TEXT_ALIGN_START;
			}
			final Box box = new Box(params, parts.list(), VerticalAlign.getForTableCell(style), running);
			// Absolute width/height only; percentages and keywords stay auto. So does a size whose padding or margin on
			// that axis is a percentage (it resolves against the box itself here) or whose outer size is not positive.
			final RectFrame frame = params.frame;
			final boolean contentBox = BoxSizing.get(style) != BoxSizingMode.BORDER_BOX;
			if (LogicalSide.sizeWithoutMax(style, false) instanceof AbsoluteLengthValue width
					&& !frame.margin.getLeftType().needsReference() && !frame.margin.getRightType().needsReference()
					&& !frame.padding.getLeftType().needsReference() && !frame.padding.getRightType().needsReference()) {
				final double outer = width.getLength() + frame.margin.getLeft() + frame.margin.getRight()
						+ (contentBox ? frame.border.getFrameWidth() + frame.padding.getLeft() + frame.padding.getRight()
								: 0);
				if (outer > 0) {
					box.outerWidth = outer;
				}
			}
			if (LogicalSide.sizeWithoutMax(style, true) instanceof AbsoluteLengthValue height
					&& !frame.margin.getTopType().needsReference() && !frame.margin.getBottomType().needsReference()
					&& !frame.padding.getTopType().needsReference() && !frame.padding.getBottomType().needsReference()) {
				final double outer = height.getLength() + frame.margin.getTop() + frame.margin.getBottom()
						+ (contentBox ? frame.border.getFrameHeight() + frame.padding.getTop()
								+ frame.padding.getBottom() : 0);
				if (outer > 0) {
					box.outerHeight = outer;
				}
			}
			box.autoMarginX = Margin.get(style, Side.LEFT) == KeywordValue.AUTO
					&& Margin.get(style, Side.RIGHT) == KeywordValue.AUTO;
			box.autoMarginY = Margin.get(style, Side.TOP) == KeywordValue.AUTO
					&& Margin.get(style, Side.BOTTOM) == KeywordValue.AUTO;
			return box;
		}

		/**
		 * Measures max-content width through actual layout (caches the result).
		 */
		double preferredWidth(final UserAgent ua) {
			if (this.preferredWidth < 0) {
				this.preferredWidth = this.measureWidth(ua, INFINITE);
			}
			return this.preferredWidth;
		}

		/** Measures the width of the longest piece that cannot be cut (caches the result). */
		double minimumWidth(final UserAgent ua) {
			if (this.minimumWidth < 0) {
				this.minimumWidth = this.params.flow.isVertical() ? this.preferredWidth(ua) : this.measureWidth(ua, 0);
			}
			return this.minimumWidth;
		}

		private double measureWidth(final UserAgent ua, final double available) {
			final PageBox box = this.layout(ua, available, INFINITE, false);
			return box == null ? 0 : this.params.flow.isVertical() ? box.getContainer().getContentSize()
					: MeasuredIntrinsics.usedLineExtent(box.getContainer(), this.params.flow);
		}

		/**
		 * Measures content height when laid out at the given width. For vertical writing,
		 * uses line length=available height (same percentage-padding basis as placement;
		 * infinite height would let padding alone fill the region).
		 * For horizontal writing, uses infinite height to obtain the natural height.
		 */
		double preferredHeight(final UserAgent ua, final double width, final double availableHeight) {
			final PageBox mini = this.layout(ua, width, this.params.flow.isVertical() ? availableHeight : INFINITE, false);
			return mini == null ? 0 : this.params.flow.isVertical()
					? MeasuredIntrinsics.usedLineExtent(mini.getContainer(), this.params.flow)
					: mini.getContainer().getContentSize();
		}

		/**
		 * Lays out the content in an isolated mini-layout. With {@code fill}, fixes the box size
		 * to the region (width×height, excluding margin): background and borders cover the entire
		 * region, and {@link MarginBoxes#place} aligns the content (Vivliostyle observations,
		 * 2026-09-06: margin box backgrounds fill the allocated region in both writing modes).
		 * Measurement (preferredWidth/Height) needs natural dimensions, so does not fix the size.
		 */
		PageBox layout(final UserAgent ua, final double width, final double height, final boolean fill) {
			if (this.running != null) {
				return this.running.layout(this.params, width, height);
			}
			if (fill) {
				final Insets margin = this.params.frame.margin;
				this.params.boxSizing = BoxSizingMode.BORDER_BOX;
				this.params.size = Dimension.create(Math.max(0, width - margin.getLeft() - margin.getRight()),
						Math.max(0, height - margin.getTop() - margin.getBottom()), LengthType.ABSOLUTE,
						LengthType.ABSOLUTE);
			} else {
				this.params.boxSizing = BoxSizingMode.CONTENT_BOX;
				this.params.size = Dimension.AUTO_DIMENSION;
			}
			final MeasurePageGenerator pg = new MeasurePageGenerator(ua, this.params, width, height, null, false);
			final DocumentBuilder doc = new DocumentBuilder(pg);
			doc.setPageMode(DocumentBuilder.PAGE_MODE_NO_BREAK);
			doc.startBox(new FlowBlockBox(this.params, new FlowPos()));
			for (final Part part : this.parts) {
				part.layout(doc);
			}
			doc.endBox();
			doc.end();
			return pg.getLastPage();
		}

		/**
		 * The content of one margin box as it is evaluated: the rules of {@code ::before} (StyleEventMachine), with the
		 * root element as the element {@code attr()} reads.
		 */
		private static final class Parts {
			private final UserAgent ua;
			private final CSSStyle style;
			private final BlockParams block;
			private final List<Part> parts = new ArrayList<Part>();
			private final StringBuilder text = new StringBuilder();
			private int quoteLevel = 0;

			Parts(final UserAgent ua, final CSSStyle style, final BlockParams block) {
				this.ua = ua;
				this.style = style;
				this.block = block;
			}

			void text(final String text) {
				this.text.append(text);
			}

			void add(final Part part) {
				if (this.text.length() > 0) {
					this.parts.add(new Text(this.text.toString()));
					this.text.setLength(0);
				}
				if (part != null) {
					this.parts.add(part);
				}
			}

			List<Part> list() {
				this.add(null);
				return this.parts;
			}

			/** An image or number field in the line: of the box's properties it takes visibility. */
			private void replaced(final Image image) {
				final ReplacedParams params = new ReplacedParams();
				params.element = this.block.element;
				params.opacity = this.block.opacity;
				params.image = image;
				this.add(new Replaced(params));
			}

			void image(final URI uri) {
				// The boxes are made anew for every page: an image that could not be read is not asked for again
				final java.util.Set<String> reported = this.ua.getUAContext().getReportedIneffectiveCombinationDetails();
				final String unreadable = "page-margin box/" + uri;
				if (reported.contains(unreadable)) {
					return;
				}
				final Image image = ImageLoadDiagnostics.load(this.ua, uri,
						(resolvedUri, source) -> this.ua.getImage(source));
				if (image != null) {
					this.replaced(image);
				} else {
					reported.add(unreadable);
				}
			}

			void quote(final QuoteValue quote) {
				final boolean open = quote.getQuote() == QuoteValue.OPEN_QUOTE
						|| quote.getQuote() == QuoteValue.NO_OPEN_QUOTE;
				if (!open) {
					if (this.quoteLevel == 0) {
						return;
					}
					--this.quoteLevel;
				}
				final Value[] quotes = Quotes.get(this.style);
				if (quotes != null && (quote.getQuote() == QuoteValue.OPEN_QUOTE
						|| quote.getQuote() == QuoteValue.CLOSE_QUOTE)) {
					final QuotesValue pair = (QuotesValue) quotes[Math.min(this.quoteLevel, quotes.length - 1)];
					this.text(open ? pair.getOpen() : pair.getClose());
				}
				if (open) {
					++this.quoteLevel;
				}
			}

			/**
			 * The root element's attribute, as in Chrome: a margin box has no element of its own. An attribute the
			 * root element lacks is reported once per document: the author meant some element of the document.
			 */
			String attr(final String name, final String what) {
				final CSSStyle root = this.ua.getDocumentContext().getRootStyle();
				final CSSElement element = root == null ? null : root.getCSSElement();
				final String value = element == null || element.atts == null ? null : element.atts.getValue(name);
				if (value == null) {
					this.warn(what, net.zamasoft.foliojet.message.MessageCodeUtils.detail("2823.margin-box-attr"));
				}
				return value;
			}

			private void warn(final String what, final String detail) {
				if (this.ua.getUAContext().getReportedIneffectiveCombinationDetails().add(what + "/" + detail)) {
					this.ua.message(MessageCodes.WARN_INEFFECTIVE_CSS_COMBINATION, what, detail);
				}
			}

			private URI target(final byte type, final String ref, final String what) throws URISyntaxException {
				if (type == TargetCounterValue.ATTR && this.attr(ref, what + "(attr(" + ref + "))") == null) {
					return null;
				}
				final CSSStyle root = this.ua.getDocumentContext().getRootStyle();
				final String target = GeneratedContentResolver.targetRef(type, ref,
						root == null ? null : root.getCSSElement());
				return target == null ? null : PageRef.targetURI(this.ua.getDocumentContext().getEncoding(),
						this.ua.getDocumentContext().getBaseURI(), target);
			}

			/**
			 * {@code target-counter()} and {@code target-counters()} under the flow's conditions
			 * (StyleEventMachine.pageRef): a fixed-width field in a one-pass PDF, the previous pass's number when
			 * the document is laid out more than once, a warning otherwise.
			 */
			void targetCounter(final TargetCounterValue target) {
				final boolean slot = GeneratedContentResolver.targetCounterSlot(this.ua, target, this.style);
				if (!slot && !UAProps.PROCESSING_PAGE_REFERENCES.getBoolean(this.ua)
						&& !PageRef.laidOutMoreThanOnce(this.ua)) {
					GeneratedContentResolver.warnPageReferencesDisabled(this.ua);
				}
				try {
					final URI uri = this.target(target.getType(), target.getRef(), "target-counter");
					if (uri == null) {
						return;
					}
					if (slot) {
						this.replaced(new TargetCounterSlotImage(this.ua, uri, target.getCounter(),
								target.getNumberStyleType(), this.style.getFontStyle(), TextFillColor.get(this.style)));
						return;
					}
					final String separator = target.getSeparator();
					final List<Integer> numbers = this.ua.getUAContext().getPageRef().counterView(this.ua.isLastPass())
							.counters(uri, target.getCounter(), separator != null);
					final StringBuilder text = new StringBuilder();
					for (final int number : separator == null ? numbers : numbers.stream().distinct().toList()) {
						if (text.length() > 0) {
							text.append(separator);
						}
						text.append(CounterStyles.of(this.ua).text(number, target.getNumberStyleType()));
					}
					this.text(text.toString());
				} catch (final URISyntaxException e) {
					this.ua.message(MessageCodes.WARN_BAD_LINK_URI, e.getMessage());
				}
			}

			/** {@code target-text()} under the flow's conditions (StyleEventMachine.targetText). */
			void targetText(final TargetTextValue target) {
				if (!UAProps.PROCESSING_PAGE_REFERENCES.getBoolean(this.ua)) {
					GeneratedContentResolver.warnPageReferencesDisabled(this.ua);
				}
				try {
					final URI uri = this.target(target.getType(), target.getRef(), "target-text");
					final PageRef.Fragment fragment = uri == null ? null
							: this.ua.getUAContext().getPageRef().getFragment(uri);
					if (fragment != null && fragment.text != null) {
						this.text(fragment.text);
					}
				} catch (final URISyntaxException e) {
					this.ua.message(MessageCodes.WARN_BAD_LINK_URI, e.getMessage());
				}
			}
		}

		private static int counterValue(final UserAgent ua, final String name) {
			// Margin boxes use page-level (level 0) counters
			// (page / pages / @page counter-*). Document-tree counters are unsupported
			// because they need a snapshot at the page break (no FINE log:
			// zero for an undefined counter is as specified).
			final CounterScope scope = ua.getPassContext().getCounterScope(0, false);
			if (scope != null && scope.defined(name)) {
				return scope.get(name);
			}
			return 0;
		}

		private static Value defaultTextAlign(final MarginBoxName name) {
			return switch (name) {
			case TOP_LEFT_CORNER, BOTTOM_LEFT_CORNER -> TextAlignValue.RIGHT_VALUE;
			case TOP_RIGHT_CORNER, BOTTOM_RIGHT_CORNER -> TextAlignValue.LEFT_VALUE;
			case TOP_LEFT, BOTTOM_LEFT -> TextAlignValue.LEFT_VALUE;
			case TOP_CENTER, BOTTOM_CENTER -> TextAlignValue.CENTER_VALUE;
			case TOP_RIGHT, BOTTOM_RIGHT -> TextAlignValue.RIGHT_VALUE;
			// Side boxes are centered
			default -> TextAlignValue.CENTER_VALUE;
			};
		}

		private static Value defaultVerticalAlign(final MarginBoxName name) {
			return switch (name) {
			case LEFT_TOP, RIGHT_TOP -> VerticalAlignValue.TOP_VALUE;
			case LEFT_BOTTOM, RIGHT_BOTTOM -> VerticalAlignValue.BOTTOM_VALUE;
			default -> VerticalAlignValue.MIDDLE_VALUE;
			};
		}
	}
}
