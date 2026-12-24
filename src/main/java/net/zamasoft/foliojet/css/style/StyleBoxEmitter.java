package net.zamasoft.foliojet.css.style;

import net.zamasoft.foliojet.layout.box.params.RowGroupType;
import net.zamasoft.foliojet.layout.box.params.CaptionSideMode;
import net.zamasoft.foliojet.layout.box.params.Align;
import net.zamasoft.foliojet.layout.box.params.PageBreakMode;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.box.params.WritingModeVariant;
import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.StyleContext;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.CSSFloatValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.PositionValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.css3.TransformValue;
import net.zamasoft.foliojet.css.value.ext.CSSJRubyValue;
import net.zamasoft.foliojet.css.impl.property.box.CSSFloat;
import net.zamasoft.foliojet.css.impl.property.box.CSSPosition;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.box.LogicalSide;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.Opacity;
import net.zamasoft.foliojet.css.impl.property.box.Rotate;
import net.zamasoft.foliojet.css.impl.property.box.Scale;
import net.zamasoft.foliojet.css.impl.property.box.Transform;
import net.zamasoft.foliojet.css.impl.property.box.Translate;
import net.zamasoft.foliojet.css.impl.property.text.BlockFlow;
import net.zamasoft.foliojet.css.impl.property.ext.CSSJRuby;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJHtmlAlign;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJInternalImage;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.content.FlowContainer;
import net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox;
import net.zamasoft.foliojet.layout.box.impl.AbsoluteReplacedBox;
import net.zamasoft.foliojet.layout.box.impl.FlexBox;
import net.zamasoft.foliojet.layout.box.impl.FloatBlockBox;
import net.zamasoft.foliojet.layout.box.impl.FloatReplacedBox;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.impl.FlowReplacedBox;
import net.zamasoft.foliojet.layout.box.impl.GridBox;
import net.zamasoft.foliojet.layout.box.impl.InlineBlockBox;
import net.zamasoft.foliojet.layout.box.impl.InlineBox;
import net.zamasoft.foliojet.layout.box.impl.InlineReplacedBox;
import net.zamasoft.foliojet.layout.box.impl.MulticolumnBlockBox;
import net.zamasoft.foliojet.layout.box.impl.TableBox;
import net.zamasoft.foliojet.layout.box.impl.TableCellBox;
import net.zamasoft.foliojet.layout.box.impl.TableColumnBox;
import net.zamasoft.foliojet.layout.box.impl.TableColumnGroupBox;
import net.zamasoft.foliojet.layout.box.impl.TableRowBox;
import net.zamasoft.foliojet.layout.box.impl.TableRowGroupBox;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.PosType;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.FlexParams;
import net.zamasoft.foliojet.layout.box.params.FloatPos;
import net.zamasoft.foliojet.layout.box.params.FootnotePos;
import net.zamasoft.foliojet.layout.box.params.PageFloatPos;
import net.zamasoft.foliojet.layout.box.params.PageMarginNotePos;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.GridParams;
import net.zamasoft.foliojet.layout.box.params.InlineParams;
import net.zamasoft.foliojet.layout.box.params.InlinePos;
import net.zamasoft.foliojet.layout.box.params.InnerTableParams;
import net.zamasoft.foliojet.layout.box.params.RectFrame;
import net.zamasoft.foliojet.layout.box.params.ReplacedParams;
import net.zamasoft.foliojet.layout.box.params.TableCaptionPos;
import net.zamasoft.foliojet.layout.box.params.TableCellPos;
import net.zamasoft.foliojet.layout.box.params.TableColumnPos;
import net.zamasoft.foliojet.layout.box.params.TableParams;
import net.zamasoft.foliojet.layout.box.params.TableRowGroupPos;
import net.zamasoft.foliojet.layout.box.params.TableRowPos;
import net.zamasoft.foliojet.layout.imposition.Imposition;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.props.OutputPrintMode;
import net.zamasoft.foliojet.ua.props.UAProps;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.box.Side;
import net.zamasoft.foliojet.ua.BoundSide;

/**
 * Dispatches boxes by display value and completes anonymous table structure
 * (split out of StyleBuilder on 2026-07-30. State is accessed through {@link StyleBuildContext}).
 *
 * <p>
 * Anonymous table completion is iterative with an explicit stack (an {@code OpenStep}
 * chain, 2026-07-30). Preserves the old recursion's order: corrections
 * and insertions inside out, emission outside in (see the comment on {@link #_startStyle}).
 * </p>
 */
public final class StyleBoxEmitter {
	/**
	 * Entry point for repeated content: generates only layout events from computed styles.
	 * Does not enter cascade, counter, string-set, or main-source recording processing.
	 */
	public static final class Replay implements StyleBuildContext {
		private CSSStyle current;
		private final StyleBoxEmitter emitter;
		private final java.util.function.Consumer<net.zamasoft.foliojet.layout.segment.SegmentEvent> events;
		private boolean inTextBlock;
		private boolean rightSide;

		public Replay(final UserAgent ua, final CSSStyle root, final boolean rightSide,
				final java.util.function.Consumer<net.zamasoft.foliojet.layout.segment.SegmentEvent> events) {
			this.current = root;
			this.rightSide = rightSide;
			this.events = events;
			final StyleContext empty = new StyleContext(new net.zamasoft.foliojet.css.CSSStyleSheet(), null);
			this.emitter = new StyleBoxEmitter(this, new RecordingLayoutSink(events),
					new BoxStyleMapper(ua, empty), null, ua, null);
		}

		public void start(final CSSStyle style) {
			this.emitter._startStyle(style);
		}

		/** Closes the explicit element and its added anonymous boxes back to the original parent. */
		public void end(final CSSStyle parent) {
			while (this.current != parent) {
				this.emitter._endStyle();
			}
		}

		public void text(final String text, final boolean fixed) {
			if (text.isEmpty()) {
				return;
			}
			final byte display = Display.get(this.current);
			final boolean table = display == DisplayValue.TABLE || display == DisplayValue.INLINE_TABLE
					|| display == DisplayValue.TABLE_ROW || display == DisplayValue.TABLE_ROW_GROUP
					|| display == DisplayValue.TABLE_HEADER_GROUP || display == DisplayValue.TABLE_FOOTER_GROUP;
			if (table && text.isBlank()) {
				return;
			}
			final CSSStyle parent = this.current;
			if (table || display == DisplayValue.CONTENTS) {
				final CSSStyle inline = parent.inheritAnonStyle(CSSElement.ANON);
				inline.set(Display.INFO, DisplayValue.INLINE_VALUE);
				this.start(inline);
			}
			this.events.accept(new net.zamasoft.foliojet.layout.segment.SegmentEvent.Text(-1, text, fixed));
			this.end(parent);
		}

		public CSSStyle getCurrentStyle() { return this.current; }
		public void setCurrentStyle(final CSSStyle style) { this.current = style; }
		public FlowBlockBox getHtmlRootBlock() { return null; }
		public void setHtmlRootBlock(final FlowBlockBox box) { throw new IllegalStateException(); }
		public boolean isInBody() { return true; }
		public void setInBody(final boolean inBody) { throw new IllegalStateException(); }
		public boolean isInTextBlock() { return this.inTextBlock; }
		public void setInTextBlock(final boolean inTextBlock) { this.inTextBlock = inTextBlock; }
		public boolean isRightSide() { return this.rightSide; }
		public void setRightSide(final boolean rightSide) { this.rightSide = rightSide; }
		public void checkMarker() { /* Do not change body list numbering from repeated content. */ }
	}
	private final StyleBuildContext context;
	private final RecordingLayoutSink sink;
	private final BoxStyleMapper mapper;
	private final PageSequence pageSequence;
	private final UserAgent ua;
	private final Imposition imposition;
	/**
	 * Whether a notice (2823) for an ineffective combination has been issued (2026-08-29).
	 * Since documents commonly repeat the same pattern, report only once per kind.
	 */
	private boolean flexFallbackReported = false;
	private boolean gridFallbackReported = false;
	/** Grid column occupancy for each open table (innermost first). {@link TableSlotTracker}. */
	private final java.util.ArrayDeque<TableSlotTracker> tableSlots = new java.util.ArrayDeque<>();
	/** Open wrappers in normal flow whose computed position stays absolute for their descendants. */
	private final java.util.Set<CSSStyle> convertedWrappers = java.util.Collections
			.newSetFromMap(new java.util.IdentityHashMap<>());

	StyleBoxEmitter(final StyleBuildContext context, final RecordingLayoutSink sink, final BoxStyleMapper mapper,
			final PageSequence pageSequence, final UserAgent ua, final Imposition imposition) {
		this.context = context;
		this.sink = sink;
		this.mapper = mapper;
		this.pageSequence = pageSequence;
		this.ua = ua;
		this.imposition = imposition;
	}

	void requireRoot(byte direction, WritingMode progression, WritingModeVariant writingModeVariant) {
		// Output the pending HTML root
		if (!this.context.isInBody()) {
			this.context.setInBody(true);
			if (this.context.getHtmlRootBlock() != null) {
				// Page drawing method
				final BlockParams params = this.context.getHtmlRootBlock().getBlockParams();
				params.direction = direction;
				params.flow = progression;
				params.writingModeVariant = writingModeVariant;
			}
			this.pageSequence.setProgression(progression);
			this.pageSequence.setInlineProgression(direction, writingModeVariant);
			if (this.context.getHtmlRootBlock() != null
					&& this.context.getHtmlRootBlock().getBlockParams().getInlineProgressionSign() < 0) {
				// The root element has no parent to take its side from: it starts where the lines of the page do, at
				// the right or at the bottom (2026-12-24: an html of a set width stood at the left of a right-to-left
				// document)
				this.context.getHtmlRootBlock().alignAlongLine(Align.END);
			}
			// Named pages: apply root (html)'s page used value to all pages
			// (mid-document transitions and names under body are handled during layout)
			if (this.context.getHtmlRootBlock() != null && this.context.getHtmlRootBlock()
					.getPos() instanceof net.zamasoft.foliojet.layout.box.params.AbstractBlockLevelPos blockLevel) {
				this.pageSequence.setPageName(blockLevel.pageName);
			}
			// Right binding
			boolean right;
			OutputPrintMode printMode = UAProps.OUTPUT_PRINT_MODE.get(this.ua);
			if (printMode == OutputPrintMode.LEFT_SIDE) {
				right = false;
			} else if (printMode == OutputPrintMode.RIGHT_SIDE) {
				right = true;
			} else {
				right = progression == WritingMode.RL
						|| (progression == WritingMode.TB && direction == AbstractTextParams.DIRECTION_RTL);
			}
			if (right) {
				this.imposition.setBoundSide(BoundSide.RIGHT);
				this.context.setRightSide(true);
			}
			if (this.context.getHtmlRootBlock() != null) {
				this.sink.start(this.context.getHtmlRootBlock());
				this.context.setHtmlRootBlock(null);
			}
		}
	}

	/**
	 * Returns whether this is a <b>full-area absolutely positioned wrapper</b> under the root (2026-08-17; see the
	 * caller's comment for the reasoning).
	 *
	 * <p>
	 * Deliberately narrow conditions: (1) the box fills the area: {@code height:100%} or more, or {@code top:0} and
	 * {@code bottom:0}, and {@code width:100%} or more, or a width set by its left and right insets (a full-height
	 * sidebar of a set width is not one); (2) the parent is html/body, or the ancestors up to html/body are wrappers
	 * that fill the area themselves,
	 * at most {@link #MAX_WRAPPER_DEPTH} of them: position static or relative, {@code height} of 100% or more, no
	 * transform (2026-11-30). Deeper full-area positioning in a box of its content's height is left alone: it overlays
	 * content on purpose (the gradient over a hero image, modal backgrounds). Both bookdown and GitBook books
	 * ({@code .book{position:relative;height:100%} .book-body{position:absolute;top:0;right:0;bottom:0;left:0}}) and
	 * every ExDoc manual ({@code .body-wrapper{display:flex;height:100%} .content{position:absolute;width:100%;
	 * height:100%}}) set the whole text so, one wrapper below the body: it came out on one page, cut at its end (Chrome
	 * 6 and 79 pages). Its insets are dropped where it is turned to normal flow ({@link #toNormalFlow}): bookdown's
	 * {@code left:300px} (the place of its table of contents, hidden in print) would have shifted the text off the page.
	 * </p>
	 * <p>
	 * A box of its content's height at the top left of the document is one too (2026-12-14, measured round 5 of COPPER
	 * 4): {@code top:0}, {@code bottom}, {@code height} and {@code z-index} auto, {@code left} and {@code right} auto or
	 * 0, at least as wide as the page area ({@code width:100%} or more, or a length), its ancestors up to html/body
	 * static, not transformed, of any height. The whole text of safer-networking.org
	 * ({@code body > .wrapper {position:absolute; top:0; width:100%}}), nxtbook.com
	 * ({@code html, body {position:absolute; top:0; left:0; width:100%}}) and novonordisk.com
	 * ({@code main.root {position:absolute; top:0; left:0; width:1200px}} in a static div) came out on one page (Chrome
	 * 3, 10 and 5). Overlaid headers have a z-index; a box hidden off the page has an offset or is narrow.
	 * </p>
	 * <p>
	 * The body itself is one at its static place too ({@code top:auto}), and a {@code main} element at any depth
	 * (2026-12-15, real-site rounds 64 and 65): dvdfab.cn sets {@code :root body {position:absolute}} and
	 * erli.pl's print style sheet {@code main {position:absolute; top:0; left:0; width:100%}} four static boxes down.
	 * Only the first page of their text came out (Chrome 33 and 7 pages). The body is the document, and the main
	 * element is its text, not a layer over it.
	 * </p>
	 * <p>
	 * A {@code main} may also be at its static place at any depth (2026-12-19, isu.edu, real-site round 66).
	 * The print style sheet sets {@code #content, #contentArea {position:absolute; width:100%}} on the main
	 * element and a div inside two static boxes. Only the first page came out (Chrome 5). A wrapper below the body
	 * already turned to normal flow serves as the root for this check. Inside it any element may have {@code top:0}
	 * or {@code top:auto}, with at most {@link #MAX_WRAPPER_DEPTH} static, untransformed boxes in between
	 * (no depth limit for {@code main}).
	 * </p>
	 */
	private boolean isFullViewportWrapper(final CSSStyle style) {
		final net.zamasoft.foliojet.css.value.Value zIndex = style.get(net.zamasoft.foliojet.css.impl.property.box.ZIndex.INFO);
		if (zIndex instanceof net.zamasoft.foliojet.css.value.IntegerValue z && z.getInteger() < 0) {
			// A layer behind the content, not a wrapper of it (2026-12-09, real-site round 29, trunkbaseddevelopment.com:
			// the empty white .backdrop {position:absolute; top:0; right:0; bottom:0; left:0; z-index:-1} over the
			// body's blue was turned to normal flow and 0 high; the whole page printed blue, the blue headings unseen)
			return false;
		}
		final boolean fullHeight = isFullRatio(LogicalSide.sizeWithoutMax(style, true))
				|| isZeroLength(Inset.get(style, net.zamasoft.foliojet.css.impl.property.box.Side.TOP))
						&& isZeroLength(Inset.get(style, net.zamasoft.foliojet.css.impl.property.box.Side.BOTTOM));
		final Value width = LogicalSide.sizeWithoutMax(style, false);
		final boolean fullWidth = isFullRatio(width) || width == net.zamasoft.foliojet.css.value.KeywordValue.AUTO
				&& isLength(Inset.get(style, net.zamasoft.foliojet.css.impl.property.box.Side.LEFT))
				&& isLength(Inset.get(style, net.zamasoft.foliojet.css.impl.property.box.Side.RIGHT));
		final boolean content = !(fullHeight && fullWidth);
		// A transformed body still carries the document text across pages.
		final boolean body = isElement(style, "body");
		if (content && !isContentWrapperCandidate(style, this.ua, body)) {
			return false;
		}
		// Visibility is not checked: descendants can override it. novonordisk.com prints only its main element with
		// {@code body * {visibility:hidden}} and {@code .root {position:absolute; left:0; top:0}}, the main itself hidden
		// and its content visible (2026-12-19, A/B of real-site rounds 66 to 75). Kept absolute, the text stopped at
		// the end of the first page (Chrome 5 pages). Opacity cannot be overridden, so a transparent box stays.
		if (Opacity.get(style) == 0f || !body && !isUntransformed(style)) {
			return false;
		}
		final boolean main = content && isElement(style, "main");
		int wrappers = 0;
		for (CSSStyle parentStyle = style.getParentStyle(); parentStyle != null; parentStyle = parentStyle
				.getParentStyle()) {
			if (!(parentStyle.getCSSElement() instanceof CSSElement pce)) {
				return false;
			}
			final String pName = pce.lName();
			if ("body".equalsIgnoreCase(pName) || "html".equalsIgnoreCase(pName)) {
				return !content || main || body || isWrapperOffset(Inset.get(style, Side.TOP), this.ua);
			}
			if (content && this.convertedWrappers.contains(parentStyle)) {
				return true;
			}
			if (++wrappers > MAX_WRAPPER_DEPTH && !main
					|| !(content ? isContentWrapperAncestor(parentStyle) : isFullAreaWrapper(parentStyle))) {
				return false;
			}
		}
		return false;
	}

	/**
	 * A box of its content's height, at least as wide as the page area. Whether {@code top:auto} is allowed
	 * depends on where the ancestor walk ends ({@link #isFullViewportWrapper}).
	 */
	private static boolean isContentWrapperCandidate(final CSSStyle style, final UserAgent ua, final boolean body) {
		final Value auto = net.zamasoft.foliojet.css.value.KeywordValue.AUTO;
		// The body's z-index does not make it a layer over the page (2026-12-19, real-site round 85, carnegie.org:
		// body {z-index:1} and, under 768px, html body {position:absolute}; only the first page came out, Chrome 7)
		if (!body && style.get(net.zamasoft.foliojet.css.impl.property.box.ZIndex.INFO) != auto
				|| LogicalSide.sizeWithoutMax(style, true) != auto
				|| Inset.get(style, Side.TOP) != auto && !isWrapperOffset(Inset.get(style, Side.TOP), ua)
				|| Inset.get(style, Side.BOTTOM) != auto
				|| !isAutoOrZero(Inset.get(style, Side.LEFT)) || !isAutoOrZero(Inset.get(style, Side.RIGHT))) {
			return false;
		}
		final Value width = LogicalSide.sizeWithoutMax(style, false);
		// width:auto between left:0 and right:0 fills the width (2026-12-19, round 71, providerportal.com:
		// #container {position:absolute; left:0; top:0; right:0; min-height:100%} printed one page cut at its end)
		return isFullRatio(width) || width instanceof AbsoluteLengthValue length
				&& length.getLength() >= net.zamasoft.foliojet.css.util.ConfiguredPage.contentArea(ua)[0]
				|| width == auto && isZeroLength(Inset.get(style, Side.LEFT)) && isZeroLength(Inset.get(style, Side.RIGHT));
	}

	/** Whether the style is of the HTML element of the local name. */
	private static boolean isElement(final CSSStyle style, final String name) {
		return style.getCSSElement() instanceof CSSElement element && name.equalsIgnoreCase(element.lName());
	}

	/** An ancestor between content wrappers: static, of any height, not transformed. */
	private static boolean isContentWrapperAncestor(final CSSStyle style) {
		return CSSPosition.get(style) == PositionValue.STATIC && isUntransformed(style);
	}

	private static boolean isUntransformed(final CSSStyle style) {
		// TransformValue.create checks the matrix and all four percentage translation coefficients.
		final TransformValue identity = TransformValue.IDENTITY_TRANSFORM_VALUE;
		return style.get(Transform.INFO) == identity && Translate.get(style) == identity
				&& Rotate.get(style) == identity && Scale.get(style) == identity;
	}

	private static boolean isAutoOrZero(final Value value) {
		return value == net.zamasoft.foliojet.css.value.KeywordValue.AUTO || isZeroLength(value);
	}

	/** Maximum intervening wrappers up to html/body or a converted wrapper ({@link #isFullViewportWrapper}). */
	private static final int MAX_WRAPPER_DEPTH = 3;

	/** An ancestor that fills the area itself: static or relative, at least 100% high, not transformed. */
	private static boolean isFullAreaWrapper(final CSSStyle style) {
		final byte position = CSSPosition.get(style);
		if (position != PositionValue.STATIC && position != PositionValue.RELATIVE) {
			return false;
		}
		return isFullRatio(LogicalSide.sizeWithoutMax(style, true)) && isUntransformed(style);
	}

	private static boolean isFullRatio(final Value value) {
		return value instanceof net.zamasoft.foliojet.css.value.PercentageValue percentage
				&& percentage.getRatio() >= 1.0;
	}

	private static boolean isLength(final Value value) {
		return value instanceof net.zamasoft.foliojet.css.value.AbsoluteLengthValue
				|| value instanceof net.zamasoft.foliojet.css.value.PercentageValue;
	}

	/**
	 * Turns a full-area absolute wrapper to normal flow ({@link #isFullViewportWrapper}): its insets are dropped, so
	 * they do not shift it as a relative offset. It stays the containing block of the absolute boxes in it.
	 */
	private void toNormalFlow(final CSSStyle style) {
		this.convertedWrappers.add(style);
		// Keep a downward offset as a top margin: penguinrandomhouse.com sets .page-wrap {top:118px} below the
		// fixed masthead (2026-12-19); dropped, the masthead covered the top of the text.
		if (Inset.get(style, Side.TOP) instanceof AbsoluteLengthValue top && top.getLength() > 0) {
			final Value margin = Margin.get(style, Side.TOP);
			final double base = margin instanceof AbsoluteLengthValue length ? length.getLength()
					: margin == net.zamasoft.foliojet.css.value.KeywordValue.AUTO ? 0 : Double.NaN;
			if (!Double.isNaN(base)) {
				style.set(Margin.TOP, AbsoluteLengthValue.create(this.ua, base + top.getLength()),
						CSSStyle.MODE_IMPORTANT);
			}
		}
		for (final Inset inset : new Inset[] { Inset.TOP, Inset.RIGHT, Inset.BOTTOM, Inset.LEFT, Inset.BLOCK_START,
				Inset.BLOCK_END, Inset.INLINE_START, Inset.INLINE_END }) {
			style.set(inset, net.zamasoft.foliojet.css.value.KeywordValue.AUTO, CSSStyle.MODE_IMPORTANT);
		}
	}

	/**
	 * The top of a content wrapper: zero, or a length down to the page area's height ({@link #toNormalFlow}). A box
	 * hidden off the page has a negative or a larger offset. penguinrandomhouse.com's page wrapper
	 * ({@code .page-wrap {position:absolute; top:118px; width:100%; left:0%}}) printed one page (Chrome 5;
	 * 2026-12-19, real-site round 71).
	 */
	private static boolean isWrapperOffset(final Value value, final UserAgent ua) {
		return isZeroLength(value) || value instanceof AbsoluteLengthValue length && length.getLength() > 0
				&& length.getLength() <= net.zamasoft.foliojet.css.util.ConfiguredPage.contentArea(ua)[1];
	}

	/** A zero length or 0% (2026-12-19: penguinrandomhouse.com's {@code left: 0%}). */
	private static boolean isZeroLength(final Value value) {
		return value instanceof net.zamasoft.foliojet.css.value.AbsoluteLengthValue length && length.getLength() == 0
				|| value instanceof net.zamasoft.foliojet.css.value.PercentageValue percentage && percentage.getRatio() == 0;
	}

	/**
	 * Params of the block that replaces a floated flex or grid container (2026-10-10): the ones display: block gets, so
	 * the element, the text settings and everything else are those of a block.
	 */
	private BlockParams fallbackBlockParams(final CSSStyle style) {
		final BlockParams params = new BlockParams();
		this.mapper.setupBlockParams(params, style, this.context.getCurrentStyle(), this.context.isInBody(),
				this.pageSequence);
		return params;
	}

	AbstractBlockBox createBlockBox(CSSStyle style, BlockParams params, byte position, byte display,
			byte floating) {
		final AbstractBlockBox blockBox;
		if (position == PositionValue.ABSOLUTE || position == PositionValue.FIXED) {
			final AbsolutePos pos = new AbsolutePos();
			this.mapper.setupAbsolutePos(pos, style);
			blockBox = new AbsoluteBlockBox(params, pos);
		} else if (display == DisplayValue.INLINE_BLOCK || display == DisplayValue.INLINE_TABLE) {
			final InlinePos pos = new InlinePos();
			this.mapper.setupInlinePos(pos, style);
			blockBox = new InlineBlockBox(params, pos);
		} else if (CSSFloatValue.isPageFloat(floating)) {
			// Page floats (2026-08-02): as with footnotes, keep PosType=FLOAT and use
			// the separate builder lifecycle, handing off to the page ledger (RootBuilder)
			// at the end. After placement, top becomes an exclusion region for Root line scanning.
			final PageFloatPos pos = new PageFloatPos(
					floating == CSSFloatValue.PAGE_TOP || floating == CSSFloatValue.PAGE_BLOCK_START,
					floating == CSSFloatValue.PAGE_TOP || floating == CSSFloatValue.PAGE_BOTTOM);
			this.mapper.setupStaticPos(pos, style);
			pos.spanColumns = net.zamasoft.foliojet.css.impl.property.column.ColumnSpan
					.get(style) == net.zamasoft.foliojet.layout.box.params.FlowPos.COLUMN_SPAN_ALL;
			blockBox = new FloatBlockBox(params, pos);
		} else if (floating == CSSFloatValue.PAGE_NOTE_START || floating == CSSFloatValue.PAGE_NOTE_END) {
			// JLREQ parallel notes. Place separately in the page's logical inline-axis margins.
			final PageMarginNotePos pos = new PageMarginNotePos(floating == CSSFloatValue.PAGE_NOTE_START);
			this.mapper.setupStaticPos(pos, style);
			blockBox = new FloatBlockBox(params, pos);
		} else if (floating == CSSFloatValue.FOOTNOTE) {
			// Footnotes (2026-07-31): use the separate builder lifecycle with
			// FootnotePos (PosType=FLOAT). Unlike left/right floats, do not use FloatSide/clear,
			// and hand off to the page footnote ledger at the end instead of addBound to the parent.
			// Vertical writing is supported (axis-neutral occupancy, area at type-area block-end,
			// upright number labels using limited tate-chu-yoko: deliberate specification deviation).
			final FootnotePos pos = new FootnotePos();
			this.mapper.setupStaticPos(pos, style);
			blockBox = new FloatBlockBox(params, pos);
		} else if (floating != CSSFloatValue.NONE && !CSSFloatValue.isPageLevel(floating)) {
			final FloatPos pos = new FloatPos();
			this.mapper.setupFloatPos(pos, style, this.context.isRightSide());
			blockBox = new FloatBlockBox(params, pos);
		} else {
			final FlowPos pos = new FlowPos();
			this.mapper.setupFlowPos(pos, style, this.context.isRightSide());
			final CSSStyle parentStyle = style.getParentStyle();
			if (parentStyle != null) {
				pos.align = CSSJHtmlAlign.get(parentStyle);
			}
			blockBox = new FlowBlockBox(params, pos);
		}
		return blockBox;
	}

	CSSStyle startColumns(CSSStyle style, AbstractContainerBox box) {
		int c = LayoutUtils.getColumnCount(box);
		// While C is delayed, the box is not built yet. Do not fix the used column count
		// for column-width to 1 here; emit a wrapper and determine it from containing dimensions after reservation.
		if (c > 1 || (this.sink.isFootnoteInputDelayed()
				&& !LayoutUtils.isNone(box.getBlockParams().columns.width))) {
			final BlockParams params = box.getBlockParams();
			final BlockParams mcParams = new BlockParams();
			final FlowPos mcPos = new FlowPos();
			final CSSStyle mc = style.inheritAnonStyle(CSSElement.ANON);
			this.mapper.setupBlockParams(mcParams, mc, this.context.getCurrentStyle(), this.context.isInBody(), this.pageSequence);
			this.mapper.setupFlowPos(mcPos, mc, this.context.isRightSide());
			mcParams.columns = params.columns;
			// Columns that fill in turn fill the page-axis size a flex or grid container gives the element as a specified
			// one (CSS Flexbox §9.8, CSS Grid §6.2; 2026-12-11, a signature sheet: a text block of flex: 1 and
			// column-count: 4 in a column of height: 420mm ran on in one column past the page, where Chrome fills four;
			// the same in a stretched row item, a grid area, and a column nested in a column)
			final boolean flexed = params.columns.fill == net.zamasoft.foliojet.layout.box.params.Columns.FILL_AUTO
					&& PageDefinite.givenByContainer(style);
			final boolean width = params.size.getWidthType() != LengthType.AUTO || flexed && params.flow.isVertical();
			final boolean height = params.size.getHeightType() != LengthType.AUTO
					|| flexed && !params.flow.isVertical();
			if (width) {
				if (height) {
					mcParams.size = Dimension.create(1, 1, LengthType.RELATIVE, LengthType.RELATIVE);
				} else {
					mcParams.size = Dimension.create(1, 0, LengthType.RELATIVE, LengthType.AUTO);
				}
			} else if (height) {
				mcParams.size = Dimension.create(0, 1, LengthType.AUTO, LengthType.RELATIVE);
			}
			final MulticolumnBlockBox mcBox = new MulticolumnBlockBox(mcParams, mcPos);
			this.sink.start(mcBox);
			style = mc;
		}
		return style;
	}

	void _startStyle(final CSSStyle startStyle) {
		// Replace self-recursion for anonymous table completion with an explicit stack (2026-07-30).
		// Invariant: head corrections and anonymous-parent insertion run inside out (discovery order),
		// box emission outside in: the same order as the old recursion
		// (fix(style)→fix(anon)→…→emit(anonN)→…→emit(style)). Capture display/position/htmlRoot
		// at correction time (e.g. a caption still dispatches as TABLE_CAPTION after conversion
		// to BLOCK, as with the old local variable).
		final java.util.ArrayDeque<OpenStep> chain = new java.util.ArrayDeque<>();
		CSSStyle style = startStyle;
		while (true) {
			CSSStyle inserted = null;

			if (CSSJRuby.get(style) != CSSJRubyValue.NONE) {
				// Ruby-related elements (ruby/rb/rt) create no boxes; pass through as ordinary INLINE
				// (annotated-text approach, specification decision on 2026-07-25). The text processing
				// layer (StyledTextUnitizer) assembles units using the rubyRole marker
				// as its guide.
				style.set(Display.INFO, DisplayValue.INLINE_VALUE, CSSStyle.MODE_IMPORTANT);
			}
			// Fix the root HTML tag to block
			boolean htmlRoot = false;
			if (!this.context.isInBody() && this.context.getHtmlRootBlock() == null) {
				final CSSElement ce = style.getCSSElement();
				if (ce.isPseudoClass(CSSElement.PC_ROOT)) {
					htmlRoot = true;
				}
				style.set(Display.INFO, DisplayValue.BLOCK_VALUE, CSSStyle.MODE_IMPORTANT);
				style.set(CSSFloat.INFO, CSSFloatValue.NONE_VALUE, CSSStyle.MODE_IMPORTANT);
				final byte position = CSSPosition.get(style);
				if (position == PositionValue.ABSOLUTE || position == PositionValue.FIXED) {
					style.set(CSSPosition.INFO, PositionValue.STATIC_VALUE, CSSStyle.MODE_IMPORTANT);
				}
			}

			// SPEC CSS 2.1 9.7 computation is already implemented in Display
			final byte display = Display.getOuter(style);
			byte position = CSSPosition.get(style);
			if (position == PositionValue.ABSOLUTE && display != DisplayValue.CONTENTS
					&& this.isFullViewportWrapper(style)) {
				// **Convert full-area absolute positioning directly under the root to normal flow** (2026-08-17).
				//
				// The Read the Docs theme's
				// {@code .wy-grid-for-nav{position:absolute;width:100%;height:100%}}
				// is an example of a **full-area screen layout wrapper** around the entire body text.
				// This pattern is common on documentation sites (two documents in the real-world corpus:
				// mathjax-docs and rtd-theme; their theme's print CSS also fails to undo it).
				// Absolute positioning is intentionally not fragmented
				// (ARCHITECTURE §5.10: arbitrarily splitting intended overflow for watermarks or decorations
				// would be wrong), so leaving it unchanged stacks hundreds of pages of body text
				// **onto one page, losing all content**.
				//
				// Filling the viewport has no meaning in print, and Chrome printing also flows the content
				// across pages. See isFullViewportWrapper for the cases that also cover nested wrappers.
				// Localized absolute positioning for watermarks, bleed, etc. is unaffected.
				// Validated the decision with zero differences across 592 imageTest documents and
				// observations of the real-world corpus (user approval, 2026-08-17).
				position = PositionValue.STATIC;
				this.toNormalFlow(style);
			}
			if (position == PositionValue.STATIC || position == PositionValue.RELATIVE
					|| position == PositionValue.STICKY) {
				// Complete tags
				final CSSStyle parentStyle = style.getParentStyle();
				if (parentStyle != null) {
					// display:contents ancestors have no boxes, so anonymous-box completion treats
					// the nearest non-contents ancestor as the parent (2026-08-07).
					final short parentDisplay = Display.getFlattenedParentDisplay(style);
					// **float has no effect on flex or grid items**
					// (CSS Flexbox §3: "float and clear do not create floating or
					// clearance for flex items"; CSS Grid §3 has the same wording).
					//
					// Until 2026-08-03 it was not ignored, so {@code float:left} on a flex container's
					// child made it a <b>float that could not span pages</b>.
					// Content exceeding the sheet was all stacked on the first page, with the rest
					// outside the paper: <b>content loss</b>.
					//
					// Sphinx's classic theme uses exactly this pattern
					// ({@code div.document{display:flex}} +
					// {@code div.documentwrapper{float:left;width:100%}});
					// importing Python's official documentation collapsed 23 pages of body text
					// onto one page. Many technical documents use Sphinx, so the impact is broad.
					// Regression: files/unittest/0510-flex/float-item.html.
					if (parentDisplay == DisplayValue.FLEX || parentDisplay == DisplayValue.GRID) {
						style.set(CSSFloat.INFO, CSSFloatValue.NONE_VALUE, CSSStyle.MODE_IMPORTANT);
					}
					switch (display) {
					case DisplayValue.TABLE_CELL: {
						// CSS 2.1 17.2.1 #1
						// Insert a table row above a table cell
						if (parentDisplay != DisplayValue.TABLE_ROW) {
							final CSSStyle row = style.insertAnonStyle(CSSElement.ANON_TR);
							row.set(Display.INFO, DisplayValue.TABLE_ROW_VALUE);
							inserted = row;
						}
					}
						break;

					case DisplayValue.TABLE_ROW: {
						// CSS 2.1 17.2.1 #2
						// Insert a table row group above a table row
						if (!DisplayValue.isRowGroup(parentDisplay)) {
							CSSStyle rowGroup = style.insertAnonStyle(CSSElement.ANON_TBODY);
							rowGroup.set(Display.INFO, DisplayValue.TABLE_ROW_GROUP_VALUE);
							inserted = rowGroup;
						}
					}
						break;

					case DisplayValue.TABLE_COLUMN_GROUP:
						if (parentDisplay == DisplayValue.TABLE_COLUMN_GROUP
								|| parentDisplay == DisplayValue.TABLE_COLUMN) {
							break;
						}
					case DisplayValue.TABLE_ROW_GROUP:
					case DisplayValue.TABLE_HEADER_GROUP:
					case DisplayValue.TABLE_FOOTER_GROUP: {
						// CSS 2.1 17.2.1 #2
						// Insert a table above a table column group or row group
						if (!DisplayValue.isTable(parentDisplay)) {
							CSSStyle table = style.insertAnonStyle(CSSElement.ANON_TBODY);
							if (parentDisplay == DisplayValue.INLINE) {
								table.set(Display.INFO, DisplayValue.INLINE_TABLE_VALUE);
							} else {
								table.set(Display.INFO, DisplayValue.TABLE_VALUE);
							}
							inserted = table;
						}
					}
						break;

					case DisplayValue.TABLE_COLUMN: {
						// Insert a table above a table column
						if (!DisplayValue.isTable(parentDisplay) && parentDisplay != DisplayValue.TABLE_COLUMN_GROUP) {
							CSSStyle table = style.insertAnonStyle(CSSElement.ANON_TABLE);
							if (parentDisplay == DisplayValue.INLINE) {
								table.set(Display.INFO, DisplayValue.INLINE_TABLE_VALUE);
							} else {
								table.set(Display.INFO, DisplayValue.TABLE_VALUE);
							}
							inserted = table;
						}
					}
						break;

					case DisplayValue.TABLE_CAPTION:
						if (!DisplayValue.isTabularContainer(parentDisplay)) {
							// Convert a table caption to a block
							style.set(Display.INFO, DisplayValue.BLOCK_VALUE, CSSStyle.MODE_IMPORTANT);
						}
						break;

					case DisplayValue.TABLE:
					case DisplayValue.BLOCK:
					case DisplayValue.GRID:
					case DisplayValue.FLEX:
					case DisplayValue.LIST_ITEM:
					case DisplayValue.INLINE_TABLE:
					case DisplayValue.INLINE:
					case DisplayValue.INLINE_BLOCK:
						// Insert a cell above tables, blocks, and inlines inside a table
						if (DisplayValue.isTabularContainer(parentDisplay)) {
							CSSStyle anon = style.insertAnonStyle(CSSElement.ANON_TD);
							anon.set(Display.INFO, DisplayValue.TABLE_CELL_VALUE);
							inserted = anon;
						}
						break;

					case DisplayValue.CONTENTS:
						// A contents element itself creates no box, so needs no completion
						break;

					default:
						throw new IllegalStateException();
					}
				}
			}


			chain.push(new OpenStep(style, htmlRoot, display, position));
			if (inserted == null) {
				break;
			}
			style = inserted;
		}
		while (!chain.isEmpty()) {
			this.openBox(chain.pop());
		}
	}

	/**
	 * Inline and absolutely positioned flex/grid containers open an outer box and an anonymous
	 * formatting context. Close both when the element ends.
	 */
	private final java.util.Set<CSSStyle> wrappedContainers = java.util.Collections
			.newSetFromMap(new java.util.IdentityHashMap<>());

	/**
	 * Removes the frame, background, dimensions, transform and clip handled by the outer box from the
	 * wrapped inner anonymous container's box parameters. Leaves container-specific
	 * values, such as tracks and item alignment, unchanged.
	 */
	private static void anonymizeWrappedParams(final BlockParams inner) {
		inner.frame = net.zamasoft.foliojet.layout.box.params.RectFrame.NULL_FRAME;
		inner.size = net.zamasoft.foliojet.layout.box.params.Dimension.AUTO_DIMENSION;
		inner.minSize = net.zamasoft.foliojet.layout.box.params.Dimension.ZERO_DIMENSION;
		inner.maxSize = net.zamasoft.foliojet.layout.box.params.Dimension.AUTO_DIMENSION;
		inner.boxSizing = net.zamasoft.foliojet.layout.box.params.BoxSizingMode.CONTENT_BOX;
		// The outer box already transforms and clips everything inside it. Kept on the inner box, the element's
		// transform and zoom moved, turned or scaled the items a second time, and its clip-path cut them again at the
		// inner box, inside the outer box's padding (2026-12-05, forward.com: the print header's
		// translateX(-50%) put its logo half a page to the left, off the paper).
		inner.transform = new java.awt.geom.AffineTransform();
		inner.transformTxRatio = 0;
		inner.transformTyRatio = 0;
		inner.transformTxRatioH = 0;
		inner.transformTyRatioW = 0;
		inner.zoom = 1;
		inner.clipPath = null;
	}

	/** Intrinsic keywords and overflow also belong to the shrink-to-fit inline-block. */
	private static void anonymizeInlineParams(final BlockParams inner) {
		anonymizeWrappedParams(inner);
		inner.inlineContainer = true;
		inner.intrinsicLine = inner.intrinsicMinLine = inner.intrinsicMaxLine = null;
		inner.aspectRatio = 0;
		inner.overflow = net.zamasoft.foliojet.layout.box.params.OverflowMode.VISIBLE;
		inner.paintClip = false;
	}

	private void startInlineContainer(final CSSStyle style, final byte display) {
		this.wrappedContainers.add(style);
		if (display == DisplayValue.FLEX) {
			final FlexParams inner = new FlexParams();
			this.mapper.setupFlexParams(inner, style, this.context.getCurrentStyle(), this.context.isInBody(),
					this.pageSequence);
			anonymizeInlineParams(inner);
			this.sink.start(new FlexBox(inner, new FlowPos()));
		} else {
			final GridParams inner = new GridParams();
			this.mapper.setupGridParams(inner, style, this.context.getCurrentStyle(), this.context.isInBody(),
					this.pageSequence);
			anonymizeInlineParams(inner);
			this.sink.start(new GridBox(inner, new FlowPos()));
		}
	}

	/** Captured data for one opening level (display/position/htmlRoot at correction time). */
	private record OpenStep(CSSStyle style, boolean htmlRoot, byte display, byte position) {
	}

	/** Emits boxes for one level (dispatch part of the old _startStyle, moved verbatim). */
	private void openBox(final OpenStep step) {
		this.sink.beginSource(step.style().getCSSElement());
		// Non-final because startColumns (multi-column wrapper) replaces style (same as the old code)
		CSSStyle style = step.style();
		final boolean htmlRoot = step.htmlRoot();
		final byte display = step.display();
		final byte position = step.position();
		// Set up positioning
		byte floating = CSSFloat.get(style);

		// Process each box type
		switch (display) {
		case DisplayValue.BLOCK:
		case DisplayValue.INLINE_BLOCK: {
			// Block
			final Image image = CSSJInternalImage.getImage(style);
			if (image != null) {
				// Image
				final AbstractReplacedBox replacedBox;
				boolean inline = false;
				ReplacedParams params;
				if (position == PositionValue.ABSOLUTE || position == PositionValue.FIXED) {
					final AbsolutePos pos = new AbsolutePos();
					params = new ReplacedParams();
					this.mapper.setupReplacedParams(image, params, style, this.context.isInBody(), this.pageSequence);
					this.mapper.setupAbsolutePos(pos, style);
					replacedBox = new AbsoluteReplacedBox(params, pos);
				} else if (display == DisplayValue.INLINE_BLOCK) {
					final InlinePos pos = new InlinePos();
					params = new ReplacedParams();
					this.mapper.setupReplacedParams(image, params, style, this.context.isInBody(), this.pageSequence);
					this.mapper.setupInlinePos(pos, style);
					inline = true;
					replacedBox = new InlineReplacedBox(params, pos);
				} else if (floating != CSSFloatValue.NONE && !CSSFloatValue.isPageLevel(floating)) {
					// Page-level floats (footnotes/page floats) on replaced elements fall back to
					// normal flow (wrapping in a block element still makes them work as before).
					final FloatPos pos = new FloatPos();
					params = new ReplacedParams();
					this.mapper.setupReplacedParams(image, params, style, this.context.isInBody(), this.pageSequence);
					this.mapper.setupFloatPos(pos, style, this.context.isRightSide());
					replacedBox = new FloatReplacedBox(params, pos);
				} else {
					final FlowPos pos = new FlowPos();
					params = new ReplacedParams();
					this.mapper.setupReplacedParams(image, params, style, this.context.isInBody(), this.pageSequence);
					this.mapper.setupFlowPos(pos, style, this.context.isRightSide());
					final CSSStyle parentStyle = style.getParentStyle();
					if (parentStyle != null) {
						pos.align = CSSJHtmlAlign.get(parentStyle);
					}
					replacedBox = new FlowReplacedBox(params, pos);
				}
				this.requireRoot(AbstractTextParams.DIRECTION_LTR, WritingMode.TB, WritingModeVariant.NORMAL);
				if (inline) {
					this.context.checkMarker();
				}
				this.sink.replaced(replacedBox);
			} else {
				// Block box
				final BlockParams params = new BlockParams();
				this.mapper.setupBlockParams(params, style, this.context.getCurrentStyle(), this.context.isInBody(), this.pageSequence);
				if (display == DisplayValue.INLINE_BLOCK
						&& (Display.get(style) == DisplayValue.FLEX || Display.get(style) == DisplayValue.GRID)) {
					params.containerWrapper = true;
				}
				final AbstractBlockBox blockBox = this.createBlockBox(style, params, position, display, floating);
				// Defer output of the HTML root
				if (blockBox.getPos().getType() == PosType.FLOW && htmlRoot) {
					this.context.setHtmlRootBlock((FlowBlockBox) blockBox);
					break;
				}
				this.requireRoot(params.direction, params.flow, params.writingModeVariant);
				if (blockBox.getPos().getType() == PosType.INLINE) {
					this.context.checkMarker();
				}
				this.sink.start(blockBox);

				final byte inner = display == DisplayValue.INLINE_BLOCK ? Display.get(style) : display;
				if (inner == DisplayValue.FLEX || inner == DisplayValue.GRID) {
					this.startInlineContainer(style, inner);
				} else {
					style = this.startColumns(style, blockBox);
				}
			}
			this.context.setInTextBlock(false);
		}
			break;

		case DisplayValue.INLINE: {
			Image image = CSSJInternalImage.getImage(style);
			InlinePos pos = new InlinePos();
			if (image != null) {
				// Inline image
				ReplacedParams params = new ReplacedParams();
				this.mapper.setupReplacedParams(image, params, style, this.context.isInBody(), this.pageSequence);
				this.mapper.setupInlinePos(pos, style);
				AbstractReplacedBox replaced = new InlineReplacedBox(params, pos);
				this.requireRoot(AbstractTextParams.DIRECTION_LTR, WritingMode.TB, WritingModeVariant.NORMAL);
				this.context.checkMarker();
				this.sink.replaced(replaced);
			} else {
				// Inline box
				InlineParams params = new InlineParams();
				this.mapper.setupInlineParams(params, style, this.context.isInBody(), this.pageSequence);
				this.mapper.setupInlinePos(pos, style);
				InlineBox inline = new InlineBox(params, pos);
				this.requireRoot(params.direction, params.flow, params.writingModeVariant);
				this.sink.start(inline);
			}
		}
			break;
		case DisplayValue.LIST_ITEM: {
			// List item
			final BlockParams params = new BlockParams();
			this.mapper.setupBlockParams(params, style, this.context.getCurrentStyle(), this.context.isInBody(), this.pageSequence);
			final AbstractBlockBox listItem = this.createBlockBox(style, params, position, display, floating);
			this.requireRoot(params.direction, params.flow, params.writingModeVariant);
			this.sink.start(listItem);
		}
			break;

		case DisplayValue.FLEX: {
			// Block-level flex, including blockified inline-flex.
			final net.zamasoft.foliojet.layout.box.params.FlexParams params = new net.zamasoft.foliojet.layout.box.params.FlexParams();
			this.mapper.setupFlexParams(params, style, this.context.getCurrentStyle(), this.context.isInBody(),
					this.pageSequence);
			final AbstractBlockBox blockBox;
			if ((position == PositionValue.STATIC || position == PositionValue.RELATIVE
					|| position == PositionValue.STICKY)
					&& floating == CSSFloatValue.NONE) {
				final FlowPos pos = new FlowPos();
				this.mapper.setupFlowPos(pos, style, this.context.isRightSide());
				final CSSStyle parentStyle = style.getParentStyle();
				if (parentStyle != null) {
					pos.align = CSSJHtmlAlign.get(parentStyle);
				}
				blockBox = new net.zamasoft.foliojet.layout.box.impl.FlexBox(params, pos);
			} else if ((position == PositionValue.ABSOLUTE || position == PositionValue.FIXED)
					&& floating == CSSFloatValue.NONE) {
				// Wrap absolutely positioned Flex containers the same way as Grid (2026-09-02)
				final net.zamasoft.foliojet.layout.box.params.FlexParams inner = new net.zamasoft.foliojet.layout.box.params.FlexParams();
				this.mapper.setupFlexParams(inner, style, this.context.getCurrentStyle(), this.context.isInBody(),
						this.pageSequence);
				anonymizeWrappedParams(inner);
				final AbstractBlockBox wrapper = this.createBlockBox(style, params, position, DisplayValue.BLOCK,
						floating);
				// The inner box takes the wrapper's height when it is definite (FlexBox.takeContainerPage, 2026-12-14)
				inner.pageDefiniteByStyle = ((AbsoluteBlockBox) wrapper).isPageAxisDefiniteByStyle();
				this.sink.start(wrapper);
				this.wrappedContainers.add(style);
				blockBox = new net.zamasoft.foliojet.layout.box.impl.FlexBox(inner, new FlowPos());
			} else {
				// Do not silently discard (user report, 2026-08-29): report with 2823 that the
				// declaration was parsed but its context prevents it from taking effect.
				if (!this.flexFallbackReported) {
					this.flexFallbackReported = true;
					this.ua.message(net.zamasoft.foliojet.message.MessageCodes.WARN_INEFFECTIVE_CSS_COMBINATION,
							"display: flex",
							net.zamasoft.foliojet.message.MessageCodeUtils.detail("2823.flex-not-in-flow"));
				}
				// The block that replaces the container is set up as display: block sets it up (2026-10-10). With the
				// flex params kept, the shrink-to-fit measurement of a float replayed its content in a flex container
				// (the measure wrapper follows the params), where text directly inside opened an anonymous item that
				// the recording never had, and the conversion failed (TwoPass NO_RANGE, A/B ff-e).
				blockBox = this.createBlockBox(style, this.fallbackBlockParams(style), position, DisplayValue.BLOCK,
						floating);
			}
			this.requireRoot(params.direction, params.flow, params.writingModeVariant);
			this.sink.start(blockBox);
		}
			break;

		case DisplayValue.GRID: {
			// Block-level grid, including blockified inline-grid.
			final net.zamasoft.foliojet.layout.box.params.GridParams params = new net.zamasoft.foliojet.layout.box.params.GridParams();
			this.mapper.setupGridParams(params, style, this.context.getCurrentStyle(), this.context.isInBody(),
					this.pageSequence);
			final AbstractBlockBox blockBox;
			if ((position == PositionValue.STATIC || position == PositionValue.RELATIVE
					|| position == PositionValue.STICKY)
					&& floating == CSSFloatValue.NONE) {
				final FlowPos pos = new FlowPos();
				this.mapper.setupFlowPos(pos, style, this.context.isRightSide());
				final CSSStyle parentStyle = style.getParentStyle();
				if (parentStyle != null) {
					pos.align = CSSJHtmlAlign.get(parentStyle);
				}
				blockBox = new net.zamasoft.foliojet.layout.box.impl.GridBox(params, pos);
			} else if ((position == PositionValue.ABSOLUTE || position == PositionValue.FIXED)
					&& floating == CSSFloatValue.NONE) {
				// Absolutely positioned Grid containers (2026-09-02). Absolute positioning of a
				// type area within a sheet is a standard print pattern, so cannot be excluded.
				// Wrap one **anonymous static Grid box** inside an absolutely positioned box
				// (which handles frame/background/dimensions). Insets determine the dimensions,
				// so the containing block is definite and layout is straightforward. Close both at element end.
				final net.zamasoft.foliojet.layout.box.params.GridParams inner = new net.zamasoft.foliojet.layout.box.params.GridParams();
				this.mapper.setupGridParams(inner, style, this.context.getCurrentStyle(), this.context.isInBody(),
						this.pageSequence);
				anonymizeWrappedParams(inner);
				final AbstractBlockBox wrapper = this.createBlockBox(style, params, position, DisplayValue.BLOCK,
						floating);
				// The inner grid takes the wrapper's height when it is definite (GridBox.takeWrapperPage, 2026-12-14)
				inner.pageDefiniteByStyle = ((AbsoluteBlockBox) wrapper).isPageAxisDefiniteByStyle();
				this.sink.start(wrapper);
				this.wrappedContainers.add(style);
				blockBox = new net.zamasoft.foliojet.layout.box.impl.GridBox(inner, new FlowPos());
			} else {
				if (!this.gridFallbackReported) {
					this.gridFallbackReported = true;
					this.ua.message(net.zamasoft.foliojet.message.MessageCodes.WARN_INEFFECTIVE_CSS_COMBINATION,
							"display: grid",
							net.zamasoft.foliojet.message.MessageCodeUtils.detail("2823.grid-not-in-flow"));
				}
				// Block params, as for a flex container that falls back (2026-10-10).
				blockBox = this.createBlockBox(style, this.fallbackBlockParams(style), position, DisplayValue.BLOCK,
						floating);
			}
			this.requireRoot(params.direction, params.flow, params.writingModeVariant);
			this.sink.start(blockBox);
		}
			break;

		case DisplayValue.TABLE:
		case DisplayValue.INLINE_TABLE: {
			// Table
			final TableParams params = new TableParams();
			this.mapper.setupTableParams(params, style, this.context.getCurrentStyle(), this.context.isInBody(), this.pageSequence);
			final AbstractBlockBox blockBox = this.createBlockBox(style, params, position, display, floating);
			if (blockBox.getPos().getType() == PosType.FLOW) {
				if (CSSJHtmlAlign.get(style) == Align.CENTER) {
					((FlowPos) blockBox.getPos()).align = Align.CENTER;
				}
			}
			TableBox table = new TableBox(params, blockBox);
			this.requireRoot(AbstractTextParams.DIRECTION_LTR, WritingMode.TB, WritingModeVariant.NORMAL);
			this.sink.start(table);
			this.context.setInTextBlock(false);
			this.tableSlots.push(new TableSlotTracker(style));
		}
			break;

		case DisplayValue.TABLE_CAPTION: {
			// Table caption
			final TableCaptionPos pos = new TableCaptionPos();
			final BlockParams params = new BlockParams();
			this.mapper.setupTableCaptionPos(pos, style, this.context.isRightSide());
			this.mapper.setupBlockParams(params, style, this.context.getCurrentStyle(), this.context.isInBody(), this.pageSequence);
			params.pageBreakInside = PageBreakMode.AVOID;
			switch (pos.captionSide) {
			case CaptionSideMode.BEFORE:
				pos.pageBreakAfter = PageBreakMode.AVOID;
				break;
			case CaptionSideMode.AFTER:
				pos.pageBreakBefore = PageBreakMode.AVOID;
				break;
			default:
				throw new IllegalStateException();
			}
			final FlowBlockBox caption = new FlowBlockBox(params, pos);
			this.requireRoot(params.direction, params.flow, params.writingModeVariant);
			this.sink.start(caption);
			this.context.setInTextBlock(false);
		}
			break;

		case DisplayValue.TABLE_COLUMN_GROUP: {
			// Table column group
			final TableColumnPos pos = new TableColumnPos();
			final InnerTableParams params = new InnerTableParams();
			this.mapper.setupTableColumn(params, pos, style);
			final TableColumnGroupBox columnGroup = new TableColumnGroupBox(params, pos);
			this.sink.start(columnGroup);
			this.context.setInTextBlock(false);
		}
			break;

		case DisplayValue.TABLE_COLUMN: {
			// Table column
			TableColumnPos pos = new TableColumnPos();
			InnerTableParams params = new InnerTableParams();
			this.mapper.setupTableColumn(params, pos, style);
			TableColumnBox column = new TableColumnBox(params, pos);
			this.sink.start(column);
			this.context.setInTextBlock(false);
		}
			break;

		case DisplayValue.TABLE_HEADER_GROUP: {
			// Table header group
			final TableRowGroupPos pos = new TableRowGroupPos();
			final InnerTableParams params = new InnerTableParams();
			this.mapper.setupTableRowGroup(params, pos, style, RowGroupType.HEADER, this.context.isRightSide());
			TableRowGroupBox rowGroup = new TableRowGroupBox(params, pos);
			this.sink.start(rowGroup);
			this.context.setInTextBlock(false);
			this.beginSlotRowGroup();
		}
			break;

		case DisplayValue.TABLE_ROW_GROUP: {
			// Table row group
			final TableRowGroupPos pos = new TableRowGroupPos();
			final InnerTableParams params = new InnerTableParams();
			this.mapper.setupTableRowGroup(params, pos, style, RowGroupType.BODY, this.context.isRightSide());
			TableRowGroupBox rowGroup = new TableRowGroupBox(params, pos);
			this.sink.start(rowGroup);
			this.context.setInTextBlock(false);
			this.beginSlotRowGroup();
		}
			break;

		case DisplayValue.TABLE_FOOTER_GROUP: {
			// Table footer group
			TableRowGroupPos pos = new TableRowGroupPos();
			InnerTableParams params = new InnerTableParams();
			this.mapper.setupTableRowGroup(params, pos, style, RowGroupType.FOOTER, this.context.isRightSide());
			TableRowGroupBox rowGroup = new TableRowGroupBox(params, pos);
			this.sink.start(rowGroup);
			this.context.setInTextBlock(false);
			this.beginSlotRowGroup();
		}
			break;

		case DisplayValue.TABLE_ROW: {
			// Table row
			TableRowPos pos = new TableRowPos();
			InnerTableParams params = new InnerTableParams();
			this.mapper.setupTableRow(params, pos, style, this.context.isRightSide());
			TableRowBox row = new TableRowBox(params, pos);
			this.sink.start(row);
			this.context.setInTextBlock(false);
			final TableSlotTracker slots = this.tableSlots.peek();
			if (slots != null) {
				slots.beginRow();
			}
		}
			break;

		case DisplayValue.TABLE_CELL: {
			// Table cell
			final TableCellPos pos = new TableCellPos();
			final BlockParams params = new BlockParams();
			this.mapper.setupTableCellPos(pos, style, this.context.isRightSide());
			this.mapper.setupBlockParams(params, style, this.context.getCurrentStyle(), this.context.isInBody(), this.pageSequence);
			final TableCellBox cell = new TableCellBox(params, pos, new FlowContainer());
			this.sink.start(cell);
			this.context.setInTextBlock(false);
			final TableSlotTracker slots = this.tableSlots.peek();
			if (slots != null) {
				slots.placeCell(pos.colspan, pos.rowspan);
			}

			// Start multi-column layout
			style = this.startColumns(style, cell);
		}
			break;

		case DisplayValue.CONTENTS:
			// display:contents (CSS Display 3 §2.5, 2026-08-07). Creates no box for the element
			// itself; children flow directly into the currently open box (the nearest non-contents
			// ancestor's box). Push the style onto the stack: children inherit from it during
			// style resolution. StyleEventMachine.characters wraps direct text
			// in an anonymous inline.
			break;

		default:
			throw new IllegalStateException();
		}

		this.context.setCurrentStyle(style);
	}


	void _endStyle() {
		final CSSStyle style = this.context.getCurrentStyle();
		final byte closing = Display.get(style);
		if (closing == DisplayValue.TABLE_ROW) {
			this.fillSlotGaps(style);
		} else if ((closing == DisplayValue.TABLE || closing == DisplayValue.INLINE_TABLE)
				&& CSSJInternalImage.getImage(style) == null) {
			this.tableSlots.poll();
		}
		this.sink.endContentsSource(style);
		if (!this.context.isInBody()) {
			this.context.setInBody(true);
			this._startStyle(style);
		}
		final byte endDisplay = Display.getOuter(style);
		// contents created no box when opened (CONTENTS branch in openBox),
		// so there is no box to close.
		if (CSSJInternalImage.getImage(style) == null && endDisplay != DisplayValue.CONTENTS) {
			this.sink.end();
			if (this.wrappedContainers.remove(style)) {
				this.sink.end();
			}
		}
		switch (endDisplay) {
		case DisplayValue.TABLE:
		case DisplayValue.INLINE_TABLE:
		case DisplayValue.BLOCK:
		case DisplayValue.GRID:
		case DisplayValue.FLEX:
		case DisplayValue.LIST_ITEM:
		case DisplayValue.TABLE_CAPTION:
		case DisplayValue.TABLE_COLUMN_GROUP:
		case DisplayValue.TABLE_COLUMN:
		case DisplayValue.TABLE_HEADER_GROUP:
		case DisplayValue.TABLE_ROW_GROUP:
		case DisplayValue.TABLE_FOOTER_GROUP:
		case DisplayValue.TABLE_ROW:
		case DisplayValue.TABLE_CELL:
			this.context.setInTextBlock(false);
			break;

		case DisplayValue.INLINE_BLOCK:
			this.context.setInTextBlock(true);
			break;

		case DisplayValue.INLINE:
		case DisplayValue.CONTENTS:
			break;

		default:
			throw new IllegalStateException();
		}

		this.convertedWrappers.remove(style);
		this.context.setCurrentStyle(style.getParentStyle());
	}

	private void beginSlotRowGroup() {
		final TableSlotTracker slots = this.tableSlots.peek();
		if (slots != null) {
			slots.beginRowGroup();
		}
	}

	/**
	 * Before closing a row, fills empty columns after this row's cells and before continuing
	 * rowspans with empty anonymous cells (2026-09-29; rationale in {@link TableSlotTracker}).
	 */
	private void fillSlotGaps(final CSSStyle row) {
		final TableSlotTracker slots = this.tableSlots.peek();
		if (slots == null) {
			return;
		}
		while (slots.hasGapBeforeCarried()) {
			final CSSStyle cell = row.inheritAnonStyle(CSSElement.ANON_TD);
			cell.set(Display.INFO, DisplayValue.TABLE_CELL_VALUE);
			// Inheriting a row direction orthogonal to the table makes cells orthogonal too, changing row splitting.
			cell.set(BlockFlow.INFO, slots.table.get(BlockFlow.INFO));
			this._startStyle(cell);
			this._endStyle();
		}
		slots.endRow();
	}

}
