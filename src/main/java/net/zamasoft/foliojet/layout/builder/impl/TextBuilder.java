package net.zamasoft.foliojet.layout.builder.impl;

import net.zamasoft.foliojet.layout.fragment.BreakOpportunity;

import net.zamasoft.foliojet.layout.box.content.BreakToken;

import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.constraint.FloatExclusion;

import java.util.ArrayList;
import java.util.List;

import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractLineBox;
import net.zamasoft.foliojet.layout.box.AbstractTextBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IInlineBox;
import net.zamasoft.foliojet.layout.box.impl.FirstLineBox;
import net.zamasoft.foliojet.layout.box.impl.InlineBox;
import net.zamasoft.foliojet.layout.box.impl.LineBox;
import net.zamasoft.foliojet.layout.box.impl.TextBlockBox;
import net.zamasoft.foliojet.layout.box.params.AbstractLineParams;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.InlineParams;
import net.zamasoft.foliojet.layout.box.params.InlinePos;
import net.zamasoft.foliojet.layout.box.params.TypesettingMode;
import net.zamasoft.foliojet.layout.box.params.WritingModeVariant;

import net.zamasoft.foliojet.layout.builder.InlineQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineAbsoluteQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineEndQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineReplacedQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineStartQuad;
import net.zamasoft.foliojet.layout.builder.LayoutContext.Flow;
import net.zamasoft.foliojet.layout.constraint.ExclusionSpace;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.pdfg2d.gc.font.FontListMetrics;
import net.zamasoft.pdfg2d.gc.font.FontMetrics;
import net.zamasoft.pdfg2d.gc.font.FontStyle;
import net.zamasoft.pdfg2d.gc.text.Element;
import net.zamasoft.pdfg2d.gc.text.GlyphHandler;
import net.zamasoft.pdfg2d.gc.text.Text;
import net.zamasoft.pdfg2d.gc.text.TextControl;
import net.zamasoft.pdfg2d.gc.text.TextImpl;
import net.zamasoft.pdfg2d.gc.text.layout.control.Control;
import net.zamasoft.pdfg2d.gc.text.layout.control.SoftHyphen;
import net.zamasoft.pdfg2d.gc.text.layout.control.Tab;
import net.zamasoft.pdfg2d.gc.text.layout.control.WhiteSpace;

/**
 * Builds a text block.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: TextBuilder.java 1593 2019-12-03 07:02:17Z miyabe $
 */
public class TextBuilder {

	/**
	 * Returns the advance for one tab (tab-size, 2026-08-29): the distance from the position {@code lineAxis},
	 * measured from line start, to the next tab stop (an integer multiple of tab width). Does not advance if tab width
	 * is nonpositive (specification: 0 makes tabs zero-width).
	 */
	static double tabAdvance(final AbstractTextParams params, final double lineAxis) {
		double width = params.tabSize;
		if (params.tabSizeIsMultiple) {
			width *= params.getFontListMetrics().getSpaceAdvance();
		}
		if (width <= 0) {
			return 0;
		}
		return width - (lineAxis % width);
	}

	/**
	 * The line-end frames of the inlines on {@link #textParamStack}, as each was when it opened (2026-12-12): the box's
	 * frame loses its end side at the first line it breaks, and a word in a framed inline broken onto a third line ran
	 * its closing border past the item (a review of the fix). As the end quad's advance (BuilderGlyphHandler), the top
	 * of a bottom-to-top inline progression.
	 */
	private final List<Double> openEndAdvances = new ArrayList<>();

	private static double endAdvance(final InlineBox box) {
		final AbstractTextParams params = box.getTextParams();
		return params.flow.isVertical() && params.writingModeVariant != WritingModeVariant.NORMAL
				&& TypesettingMode.inlineProgression(params.flow, params.writingModeVariant,
						params.direction) == TypesettingMode.InlineProgression.BOTTOM_TO_TOP
							? box.getFrame().getFrameTop()
							: box.getFrame().getFrameLineEnd(params.flow);
	}

	/** The innermost text parameters to which the control character belongs. */
	private AbstractTextParams currentTextParams() {
		if (this.textParamStack == null || this.textParamStack.isEmpty()) {
			return this.lineBox.getTextParams();
		}
		return ((InlineBox) this.textParamStack.get(this.textParamStack.size() - 1)).getTextParams();
	}

	/**
	 * A placed inline box.
	 *
	 * @author MIYABE Tatsuhiko
	 * @version $Id: TextBuilder.java 1593 2019-12-03 07:02:17Z miyabe $
	 */
	protected static class Inline {
		public final InlineBox box;
		public double baseline;
		/**
		 * The line-height a frameless inline lends the line once it holds an image (2026-12-12), or NaN: what it adds
		 * above and below the line's baseline. See {@link TextBuilder#lendInlineLineHeights}.
		 */
		public double lentAscent = Double.NaN, lentDescent = Double.NaN;
		/**
		 * The line-height that one aligned to the top (or the bottom) of the line lends instead, or NaN: the least the
		 * line is tall when it closes (2026-12-12, {@link TextBuilder#closeLineHeight}).
		 */
		public double lentExtent = Double.NaN;
		public boolean lentTop;

		public Inline(InlineBox inline) {
			this.box = inline;
		}
	}

	private final BlockBuilder builder;
	private final byte paragraphDirection;

	/**
	 * State of the nearest ancestor's {@code line-clamp} (null if absent; 2026-08-29). Counts every {@link #addLine}
	 * and discards lines beyond N.
	 */
	private final net.zamasoft.foliojet.layout.builder.LineClampState lineClamp;

	/**
	 * Text block under construction.
	 */
	TextBlockBox textBlockBox;

	/**
	 * Stack of inline boxes under construction.
	 */
	private List<Inline> inlineStack = null;

	private List<InlineBox> textParamStack = null;

	/**
	 * Flags indicating the units at line start, the beginning, and the preceding break.
	 */
	private boolean lineHead, firstUnit, last;

	/** The first formatted line of this element has not yet been finalized. */
	private boolean firstFormattedLine;

	/**
	 * Breaks the line on the next inline or text addition.
	 */
	private boolean toLineFeed = false;

	/**
	 * Space collapsing and wrapping.
	 */
	private boolean collapseSpaces, wrap;

	/**
	 * Word splitting.
	 */
	private byte breakWord;

	private double textIndent, letterSpacing, minLineAxis, maxLineSize, maxPageSize, lastSpaceAdvance;

	private double pageAxis = 0;

	private double lineAxis = 0;

	private AbstractLineBox lineBox;

	private TextImpl text = null;

	private List<Element> textBuffer = new ArrayList<Element>();

	/**
	 * The spaces of the buffer that collapse at the end of a line (white-space: normal, nowrap, pre-line), for {@link
	 * #collapseFramedTrailingSpaces} (2026-10-11).
	 */
	private final java.util.Set<WhiteSpace> collapsibleSpaces = java.util.Collections
			.newSetFromMap(new java.util.IdentityHashMap<>());

	/**
	 * A collapsed space to put in the place of a collapsible one, which stays as it was delivered for laying the lines
	 * out again (2026-12-15, {@link net.zamasoft.foliojet.layout.text.CollapsedSpace}).
	 */
	private WhiteSpace collapsed(final WhiteSpace space) {
		if (space instanceof net.zamasoft.foliojet.layout.text.CollapsedSpace) {
			return space;
		}
		final WhiteSpace collapsed = new net.zamasoft.foliojet.layout.text.CollapsedSpace(
				this.currentTextParams().getFontListMetrics(), space);
		if (this.collapsibleSpaces.remove(space)) {
			this.collapsibleSpaces.add(collapsed);
		}
		return collapsed;
	}

	private double unitAdvance = 0;

	/**
	 * Last break opportunity that fit.
	 */
	private BreakOpportunity opportunity = BreakOpportunity.NONE;

	/**
	 * Selected breakpoint sequence for Knuth-Plass line breaking ({@code text-wrap-style: pretty}) (2026-07-23).
	 * Non-null only during optimized replay by {@link TotalFitSession}. Bound to this instance; the rest of a paragraph
	 * that a page break splits keeps the lines by {@link #keptBreaks} instead. Always null on the default legacy path,
	 * leaving behavior unchanged.
	 */
	TotalFitProjection.Plan totalFitPlan = null;

	/**
	 * The glyphs from the start of the paragraph after which a balanced or pretty layout broke the paragraph this text
	 * block continues, in ascending order ({@link #keepBreaks}), null for none (2026-12-16). Laid out greedily, the rest
	 * of a balanced paragraph that a page break split was a full line and a word alone on the next page.
	 */
	private int[] keptBreaks = null;

	/**
	 * The glyphs of the paragraph this block took, counting those before it ({@link #keepBreaks}). Glyphs, not source
	 * offsets: the rest of a split paragraph comes back with offsets counted again from each text's start, which a
	 * character reference within a word moved (jebbit's "everyone&amp;#x27;s").
	 */
	private int glyphsTaken = 0;

	/** The kept break the last line was broken at, so that a flush with no glyph since takes it once. */
	private int keptBreakTaken = -1;

	private final net.zamasoft.foliojet.layout.RetainedTextLimit retainedTextLimit;

	public TextBuilder(BlockBuilder builder, BreakToken breakToken) {
		this.builder = builder;
		this.retainedTextLimit = net.zamasoft.foliojet.layout.RetainedTextLimit.get(builder);
		this.lineClamp = net.zamasoft.foliojet.layout.builder.LineClampState.find(builder);
		final Flow flow = builder.getFlow();
		final BlockParams params = flow.box.getBlockParams();
		this.paragraphDirection = params.direction;
		this.textBlockBox = new TextBlockBox(params, breakToken);

		if (!breakToken.midFlow()) {
			this.textIndent = flow.box.getTextIndent();
		} else {
			this.textIndent = 0;
		}
		final AbstractLineBox lineBox;
		if (!breakToken.midFlow() && params.firstLineStyle != null) {
			lineBox = new FirstLineBox(params.firstLineStyle);
		} else {
			lineBox = new LineBox(params);
		}

		this.last = !breakToken.midLine();
		this.firstFormattedLine = !breakToken.midFlow();
		this.lineBox = lineBox;
		this.lineBox.setBidiBaseDirection(this.paragraphDirection);
		this.lineHead = this.firstUnit = true;
		this.lastSpaceAdvance = 0;
		this.changeTextState(params);
	}

	/**
	 * Switches text parameters.
	 *
	 * @param params
	 */
	private void changeTextState(AbstractTextParams params) {
		switch (params.whiteSpace) {
		case AbstractTextParams.WHITE_SPACE_PRE:
			this.collapseSpaces = false;
			this.wrap = false;
			break;

		case AbstractTextParams.WHITE_SPACE_NOWRAP:
			this.collapseSpaces = true;
			this.wrap = false;
			break;

		case AbstractTextParams.WHITE_SPACE_NORMAL:
			this.collapseSpaces = true;
			this.wrap = true;
			break;

		case AbstractTextParams.WHITE_SPACE_PRE_LINE:
			this.collapseSpaces = true;
			this.wrap = true;
			break;

		case AbstractTextParams.WHITE_SPACE_PRE_WRAP:
			this.collapseSpaces = false;
			this.wrap = true;
			break;
		default:
			throw new IllegalStateException();
		}
		if (this.wrap) {
			this.breakWord = params.wordWrap;
		} else {
			this.breakWord = AbstractTextParams.WORD_WRAP_NORMAL;
		}
		this.letterSpacing = LayoutUtils.computeLength(params.letterSpacing, this.builder.getFlowBox().getLineSize());
		// Japanese spacing (text-autospace, text-spacing-trim): follow effective flags and trim policy across inline
		// boundaries. Keep pair state; pairs across a boundary use the current element's values.
		// Vertical writing uses the same mechanism (gap is xadvance on the logical inline axis).
		this.autospace.setFlags(params.textAutospace);
		this.autospace.setTrimOff(params.textSpacingTrimOff);
		// Hang line-end punctuation (hanging-punctuation: allow-end).
		this.hangingEnd = params.hangingPunctuationEnd;

	}

	/** Whether this line contains text (Text, visible Control, or leader). */
	private boolean lineHasText = false;

	/** Whether this line contains an image or inline block (atomic inline). */
	private boolean lineHasAtomic = false;

	/**
	 * Adds a strut using the block's font and line-height (CSS 2.1 §10.8) to textless lines containing only images or
	 * inline blocks (2026-09-02).
	 *
	 * <p>
	 * Only for standards-mode documents (with DOCTYPE); omit in quirks mode, as browsers do. Leave text-bearing lines
	 * alone, since their text already contributes the block font height (applying this to all lines changed 77 tests
	 * because the text-line height formula differs from the strut formula; this restriction leaves every text line
	 * unchanged). In Acid2's image-height-test, an image in a {@code font: 20em} line appeared at the line top because
	 * the strut was missing.
	 * </p>
	 */
	/**
	 * The line-heights lent by inlines aligned to the top and the bottom of the line (2026-12-12): the line is at least
	 * as tall when it closes, growing downward from its top or upward from its bottom, after the strut, which comes
	 * last too.
	 */
	private double lineTopExtent, lineBottomExtent;

	/** The strut, then what the inlines aligned to the top or the bottom of the line lent it. */
	private void closeLineHeight(final AbstractLineBox line) {
		this.addStrutIfTextless(line);
		this.growToLentExtents(line);
	}

	/**
	 * Grows the line to what the inlines aligned to its top or bottom lent it, counting the strut it gets when it closes
	 * (2026-12-12). Before the line is aligned: a top-aligned image went where the top of the line had been before it
	 * grew (a review of the fix).
	 */
	private void growToLentExtents(final AbstractLineBox line) {
		if (this.lineTopExtent == 0 && this.lineBottomExtent == 0) {
			return;
		}
		final double[] strut = this.textlessStrut(line);
		for (final boolean top : new boolean[] { true, false }) {
			final double extent = top ? this.lineTopExtent : this.lineBottomExtent;
			double ascent = line.hasAscentDescent() ? line.getAscent() : 0;
			double descent = line.hasAscentDescent() ? line.getDescent() : 0;
			if (strut != null) {
				ascent = Math.max(ascent, strut[0]);
				descent = Math.max(descent, strut[1]);
			}
			final double rest = extent - (ascent + descent);
			if (rest > 0) {
				line.addAscentDescent(top ? ascent : ascent + rest, top ? descent + rest : descent);
			}
		}
		this.lineTopExtent = this.lineBottomExtent = 0;
	}

	private void addStrutIfTextless(final AbstractLineBox line) {
		final double[] strut = this.textlessStrut(line);
		if (strut != null) {
			line.addAscentDescent(strut[0], strut[1]);
		}
	}

	/** The strut {@link #addStrutIfTextless} gives the line, or null. */
	private double[] textlessStrut(final AbstractLineBox line) {
		if (this.lineHasText || !this.lineHasAtomic) {
			return null;
		}
		final AbstractTextParams params = line.getTextParams();
		final double lineHeight = line.getLineParams().lineHeight;
		if (params == null || !params.strictLineBox || LayoutUtils.isNone(lineHeight) || params.fontStyle == null) {
			// Omit the strut in quirks mode (HTML without DOCTYPE), as browsers do. A list-marker box holding a
			// bullet image (disc, circle, square) is always strict: the bullet stands for the glyph browsers draw
			// (StyleEventMachine, 2026-10-08). Marker lines used to get no strut at all, so the marker box was only as
			// tall as the bullet, the enclosing line split the rest of its line-height above and below it, and a
			// bullet list's first line came out taller than the others (14.4pt instead of 12pt for 10pt text).
			return null;
		}
		return strutAscentDescent(params, lineHeight);
	}

	/**
	 * Computes strut ascent/descent from the block font and line-height (shared by {@link #addStrutIfTextless} and
	 * {@link #getVirtualClosedPageAxis}).
	 */
	private static double[] strutAscentDescent(final AbstractTextParams params, final double lineHeight) {
		double ascent, descent;
		if (params.isVerticalTypesetting()) {
			// Vertical writing: glyph bounds extend half the size on each side of the center line.
			ascent = descent = params.fontStyle.getSize() / 2.0;
		} else {
			// CSS 2.1 strut metrics come from the first available font, as the inline boxes' (2026-12-03,
			// FontListMetrics). The maximum over the entire list also changed with an incomplete list during
			// parallel font-index warm-up (imageTest's msn.htm differed once in four runs).
			final net.zamasoft.pdfg2d.gc.font.FontListMetrics flm = params.getFontListMetrics();
			ascent = flm.getAscent();
			descent = flm.getDescent();
		}
		final double textHeight = ascent + descent;
		if (!LayoutUtils.isNone(lineHeight) && lineHeight != textHeight) {
			final double half = (lineHeight - textHeight) / 2.0;
			ascent += half;
			descent += half;
		}
		return new double[] { ascent, descent };
	}

	/** Measurement lines do not mutate input boxes, such as by compressing atomic inlines. */
	private boolean measuringLine;

	/**
	 * Virtual position after closing a line with preceding content alone. Does not modify body lines, runs, or
	 * inlines. Applies the same startInline/addElement as finalization to measurement boxes and maximizes
	 * ascent/descent separately. Borrows only glyph metrics from a word awaiting hyphenation, without finalizing or
	 * consuming it.
	 */
	double getVirtualClosedPageAxis(final java.util.function.Consumer<GlyphHandler> pending) {
		final TextBuilder measure = new TextBuilder(this.builder, BreakToken.NONE);
		measure.measuringLine = true;
		measure.lineBox = this.lineBox instanceof FirstLineBox
				? new FirstLineBox((net.zamasoft.foliojet.layout.box.params.FirstLineParams) this.lineBox.getLineParams())
				: new LineBox((BlockParams) this.lineBox.getLineParams());
		// 2026-12-09, jperm.net menu: an empty measurement copy must not seed a zero descent.
		if (this.lineBox.hasAscentDescent()) {
			measure.lineBox.addAscentDescent(this.lineBox.getAscent(), this.lineBox.getDescent());
		}
		measure.lineHasText = this.lineHasText;
		measure.lineHasAtomic = this.lineHasAtomic;
		measure.pageAxis = this.pageAxis;
		measure.lineAxis = this.lineAxis;
		measure.textIndent = this.textIndent;
		measure.maxLineSize = this.maxLineSize;
		measure.maxPageSize = this.maxPageSize;
		measure.minLineAxis = this.minLineAxis;
		measure.firstUnit = this.firstUnit;
		measure.last = this.last;
		measure.firstFormattedLine = this.firstFormattedLine;
		measure.lineHead = this.lineHead;
		measure.lastSpaceAdvance = this.lastSpaceAdvance;
		measure.opportunity = this.opportunity;
		measure.unitAdvance = this.unitAdvance;
		measure.fontStyle = this.fontStyle == null ? this.builder.getOpenRunFontStyle() : this.fontStyle;
		measure.fontMetrics = this.fontMetrics == null ? this.builder.getOpenRunFontMetrics() : this.fontMetrics;
		measure.textParamStack = this.textParamStack == null ? null : new ArrayList<>(this.textParamStack);
		measure.openEndAdvances.addAll(this.openEndAdvances);
		measure.breakableTexts.addAll(this.breakableTexts);
		measure.breakableFrames.addAll(this.breakableFrames);
		measure.lineTopExtent = this.lineTopExtent;
		measure.lineBottomExtent = this.lineBottomExtent;
		measure.changeTextState(this.currentTextParams());
		if (this.inlineStack != null) {
			measure.inlineStack = new ArrayList<>();
			for (final Inline inline : this.inlineStack) {
				final Inline copy = new Inline(copyInlineForMeasurement(inline.box));
				copy.baseline = inline.baseline;
				copy.lentAscent = inline.lentAscent;
				copy.lentDescent = inline.lentDescent;
				copy.lentExtent = inline.lentExtent;
				copy.lentTop = inline.lentTop;
				measure.inlineStack.add(copy);
			}
		}
		final List<Element> buffer = new ArrayList<>(this.textBuffer);
		if (this.text != null) {
			measure.text = measureTextSlice(this.text, 0, this.text.getGlyphCount());
			buffer.set(buffer.indexOf(this.text), measure.text);
			if (this.breakableTexts.contains(this.text)) {
				measure.breakableTexts.add(measure.text);
			}
		}
		measure.textBuffer = buffer;
		measure.autospace.copyFrom(this.autospace, this.text, measure.text);
		pending.accept(new GlyphHandler() {
			public void startTextRun(final int offset, final FontStyle style, final FontMetrics metrics) {
				measure.startTextRun(style, metrics);
			}
			public void glyph(final int offset, final char[] chars, final int off, final byte len, final int gid) {
				measure.glyph(offset, chars, off, len, gid);
			}
			public void endTextRun() {
				if (measure.text != null) measure.endTextRun();
			}
			public void control(final TextControl control) {
				measure.control(measure.copyPendingControl(control));
			}
			public void flush() {
				// Record only ordinary inter-character break candidates. Do not add lines to the body or parent builder.
				if (!measure.wrap || buffer.isEmpty()) return;
				if (measure.firstUnit && measure.lineAxis > 0) {
					measure.locateLine();
					measure.firstUnit = false;
				}
				if (!measure.bufferHoldsOnlyOutsideMarker() && (measure.opportunity.elementCount() == 0
						|| LayoutUtils.compare(measure.lineAxis - measure.lastSpaceAdvance,
								measure.maxLineSize - measure.textIndent) <= 0)) {
					measure.opportunity = measure.captureOpportunity();
				}
			}
			public void close() { }
		});
		final double trailingSpace = measure.lastSpaceAdvance;
		// Even if final delivery reveals overflow, do not finalize the body line. Virtually close the preceding lines
		// using only existing break candidates and the fallback (the absolute position does not become a new
		// candidate). As many lines as the fallback breaks (2026-12-12, reviews of the fix): an absolute box after a
		// word broken there went onto the word's last line.
		List<Element> rest = buffer;
		boolean locate = measure.firstUnit;
		while (!measure.firstUnit) {
			final double overflow = measure.lineAxis - trailingSpace - (measure.maxLineSize - measure.textIndent);
			if (LayoutUtils.compare(overflow, 0) <= 0) {
				break;
			}
			BreakOpportunity at = measure.opportunity;
			final BreakOpportunity better = measure.betterOpportunity(measure.maxLineSize - measure.textIndent);
			if (better != null) {
				at = better;
			}
			if (at.elementCount() == 0 || measure.tryJlreqLineShrink(overflow, false)) {
				break;
			}
			int from = at.elementCount();
			final int glyphs = at.glyphCount();
			if (glyphs > 0 && rest.get(from - 1) instanceof TextImpl run && glyphs < run.getGlyphCount()) {
				final TextImpl head = measureTextSlice(run, 0, glyphs);
				final TextImpl tail = measureTextSlice(run, glyphs, run.getGlyphCount());
				if (measure.breakableTexts.contains(run)) {
					measure.breakableTexts.add(head);
					measure.breakableTexts.add(tail);
				}
				rest.set(from - 1, head);
				rest.add(from, tail);
			}
			for (int i = 0; i < from; ++i) {
				measure.measureElement(rest.get(i));
			}
			measure.closeLineHeight(measure.lineBox);
			measure.pageAxis += measure.lineBox.getPageSize();
			measure.lineBox = new LineBox(this.textBlockBox.getBlockParams());
			measure.lineHasText = measure.lineHasAtomic = false;
			final List<Inline> inlines = measure.inlineStack;
			measure.inlineStack = null;
			if (inlines != null) {
				for (final Inline inline : inlines) {
					final InlineBox continued = inline.box.splitLine(true);
					continued.fixLineAxis(this.builder.getFlowBox());
					measure.startInline(continued);
				}
			}
			if (measure.collapseSpaces) {
				while (from < rest.size() && rest.get(from) instanceof WhiteSpace) {
					++from;
				}
			}
			rest = new ArrayList<>(rest.subList(from, rest.size()));
			measure.textBuffer = rest;
			measure.opportunity = BreakOpportunity.NONE;
			measure.textIndent = 0;
			// The width of the next line, beside the floats where it is (review 7 of the fix): the first line's width
			// beside a float broke the second again, and an absolute box after it went a line too far, over the text
			// after the block
			measure.lineAxis = 0;
			measure.locateLine();
			for (final Element e : rest) {
				measure.lineAxis += e.getAdvance();
			}
			locate = true;
		}
		for (final Element e : rest) {
			measure.measureElement(e);
		}
		measure.closeLineHeight(measure.lineBox);
		if (measure.lineBox.getPageSize() == 0) {
			return measure.pageAxis;
		}
		if (locate) {
			// nowrap/pre has not yet passed through locateLine. Read exclusions with the same search.
			measure.textBuffer = rest;
			measure.locateLine();
		}
		return measure.pageAxis + measure.lineBox.getPageSize();
	}

	/** Copies mutable undelivered controls for measurement, since downstream processing sets their widths. */
	private TextControl copyPendingControl(final TextControl control) {
		if (control instanceof InlineQuad quad) {
			final WritingMode flow = this.currentTextParams().flow;
			final InlineQuad copy;
			switch (quad.getType()) {
			case InlineQuad.INLINE_START:
			case InlineQuad.INLINE_END: {
				final InlineBox box = copyInlineForMeasurement((InlineBox) quad.getBox());
				final boolean start = quad.getType() == InlineQuad.INLINE_START;
				copy = start ? InlineQuad.createInlineBoxStartQuad(box) : InlineQuad.createInlineBoxEndQuad(box);
				final AbstractTextParams params = box.getTextParams();
				final boolean reverse = params.flow.isVertical() && params.writingModeVariant != WritingModeVariant.NORMAL
						&& TypesettingMode.inlineProgression(params.flow, params.writingModeVariant, params.direction)
								== TypesettingMode.InlineProgression.BOTTOM_TO_TOP;
				copy.advance = start ? (reverse ? box.getFrame().getFrameBottom() : box.getFrame().getFrameLineStart(flow))
						: (reverse ? box.getFrame().getFrameTop() : box.getFrame().getFrameLineEnd(flow));
				break;
			}
			case InlineQuad.INLINE_REPLACED:
				copy = InlineQuad.createReplacedBoxQuad(((InlineReplacedQuad) quad).box);
				copy.advance = quad.getBox().getLineExtent(flow);
				break;
			case InlineQuad.INLINE_BLOCK:
				copy = InlineQuad.createInlineBlockBoxQuad(((InlineQuad.InlineBlockQuad) quad).box);
				copy.advance = quad.getBox().getLineExtent(flow);
				break;
			case InlineQuad.INLINE_ABSOLUTE:
				copy = InlineQuad.createInlineAbsoluteBoxQuad(((InlineAbsoluteQuad) quad).box);
				break;
			default:
				throw new IllegalStateException();
			}
			return copy;
		}
		if (control instanceof WhiteSpace space) {
			final var metrics = this.currentTextParams().getFontListMetrics();
			final WhiteSpace copy = new WhiteSpace(metrics, space.getCharOffset());
			copy.setWordSpacing(space.getAdvance() - metrics.getSpaceAdvance());
			return copy;
		}
		if (control instanceof Tab tab) {
			return new Tab(this.currentTextParams().getFontListMetrics(), tab.getCharOffset());
		}
		return control;
	}

	private static TextImpl measureTextSlice(final Text run, final int from, final int to) {
		final TextImpl copy = new TextImpl(run.getCharOffset(), run.getFontStyle(), run.getFontMetrics());
		copy.setLetterSpacing(run.getLetterSpacing());
		int charOffset = 0;
		for (int i = 0; i < to; ++i) {
			final byte length = run.getClusterLengths()[i];
			if (i >= from) {
				copy.appendGlyph(run.getChars(), charOffset, length, run.getGlyphIds()[i]);
				if (run.xAdvances() != null) {
					copy.addXAdvance(i - from, run.xAdvances().get(i));
				}
			}
			charOffset += length;
		}
		return copy;
	}

	private static InlineBox copyInlineForMeasurement(final InlineBox box) {
		final InlineBox copy = new InlineBox(box.getInlineParams(), box.getInlinePos());
		copy.getFrame().frame = box.getFrame().frame;
		copy.getFrame().margin.set(box.getFrame().margin);
		copy.getFrame().padding.set(box.getFrame().padding);
		// addAscentDescent adds the frame, so first subtract that frame once from the original outer size.
		final var frame = box.getFrame();
		if (box.getTextParams().flow.isVertical()) {
			final boolean sideways = box.getTextParams().writingModeVariant == WritingModeVariant.SIDEWAYS_CCW;
			copy.addAscentDescent(box.getAscent() - (sideways ? frame.getFrameLeft() : frame.getFrameRight()),
					box.getDescent() - (sideways ? frame.getFrameRight() : frame.getFrameLeft()));
		} else {
			copy.addAscentDescent(box.getAscent() - frame.getFrameTop(), box.getDescent() - frame.getFrameBottom());
		}
		return copy;
	}

	private void measureElement(final Element element) {
		if (element instanceof InlineQuad quad) {
			switch (quad.getType()) {
			case InlineQuad.INLINE_START:
				this.startInline(copyInlineForMeasurement((InlineBox) quad.getBox()));
				break;
			case InlineQuad.INLINE_END:
				this.endInline();
				break;
			case InlineQuad.INLINE_BLOCK:
			case InlineQuad.INLINE_REPLACED:
				this.startInline((IInlineBox) quad.getBox());
				this.endInline();
				break;
			case InlineQuad.INLINE_ABSOLUTE:
				break;
			default:
				throw new IllegalStateException();
			}
		} else if (element instanceof Control control && control.getControlChar() == '\n') {
			// Do not create a new line after a processed br. Pass preserved spaces, tabs, and leaders to addElement.
		} else {
			this.addElement(element);
		}
	}

	/**
	 * Adds a line to the text block.
	 */
	private void addLine(AbstractLineBox lineBox) {
		this.closeLineHeight(lineBox);
		this.lineHasText = false;
		this.lineHasAtomic = false;
		final double pageAdvance = lineBox.getAscent() + lineBox.getDescent();
		if (this.lineClamp != null) {
			if (this.lineClamp.exhausted()) {
				// line-clamp (2026-08-29): discard lines beyond N (contribute neither height nor
				// drawing). Only now is content after line N confirmed,
				// so apply the ellipsis held for line N.
				this.lineClamp.truncatePending(this.builder);
				return;
			}
			if (this.lineClamp.countLine()) {
				// Line N: if nothing follows, leave it unchanged (no ellipsis),
				// so store only the truncation method. Freeze values at line closure.
				final double avail = this.maxLineSize, lineStart = this.minLineAxis;
				this.lineClamp.setPending(this.builder, this.builder.pageAxis + this.pageAxis + pageAdvance,
						() -> this.applyLineClampEllipsis(lineBox, lineStart, avail));
			}
		}
		this.textBlockBox.addLine(lineBox, this.pageAxis);
		// Upright vertical text takes no bidi reordering (BidiParagraphLayout.resolve returns at once for it), so its
		// lines are not queued: the queue held every line of the paragraph, pages already emitted included, to its end.
		if (!this.textBlockBox.getBlockParams().isVerticalTypesetting()) {
			this.builder.noteBidiLine(this.textBlockBox, lineBox);
		}
		this.pageAxis += pageAdvance;
		assert !LayoutUtils.isNone(this.pageAxis);
		if (pageAdvance > 0) {
			this.builder.poLastMargin = this.builder.neLastMargin = 0;
		}
	}

	/**
	 * Recomputes pair adjustment at an intra-run split boundary (autospace gap minus punctuation compression) (to
	 * undo an applied adjustment when splitting moves the boundary across lines). The adjustment is pure and can be
	 * recomputed without recording. Approximate autospace flags with current values; inaccurate only when an inline
	 * switch combines with a split inside an old run.
	 */
	private double boundaryAdjustment(final TextImpl head, final TextImpl tail) {
		final char[] headChars = head.getChars();
		final int prevCp = Character.codePointBefore(headChars, head.getCharCount());
		final int cp = Character.codePointAt(tail.getChars(), 0);
		final double fontSize = head.getFontStyle().getSize();
		final int prevGid = head.getGlyphIds()[head.getGlyphCount() - 1];
		final int gid = tail.getGlyphIds()[0];
		// Same check as AutospaceTracker.gapBefore (Japanese/Latin spacing also after proportional punctuation, 2026-09-14).
		final boolean proportionalPunctuation = net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses
				.proportionalPunctuation(prevCp, head.getFontMetrics(), prevGid, fontSize,
						head.getFontStyle().getDirection());
		final double gap = net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.gapEm(prevCp, cp,
				this.autospace.getFlags(), proportionalPunctuation) * fontSize;
		double trim = 0;
		if (!this.autospace.isTrimOff() && head.getFontMetrics().getKerning(prevGid, gid) == 0) {
			trim = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.cappedPairTrim(prevCp,
					head.getFontMetrics(), prevGid, fontSize, head.getFontStyle(), cp, tail.getFontMetrics(),
					gid, tail.getFontStyle().getSize(), tail.getFontStyle());
		}
		return gap - trim;
	}

	/**
	 * Takes back the pair adjustment of the run that starts the next line when this line broke between two runs
	 * (2026-10-09; CSS Text 4 text-autospace and JLREQ: no Japanese/Latin space, no pair trim across a line break).
	 * The next line starts at the first buffered element from {@code from} on that takes room; zero-width inline
	 * boundaries before it keep the pair, as they do when the adjustment is made.
	 */
	private void dropLeadAdjustmentAtLineStart(final int from) {
		for (int i = from; i < this.textBuffer.size(); ++i) {
			final Element e = (Element) this.textBuffer.get(i);
			if (e instanceof TextImpl run) {
				final Double adjustment = this.runLeadAdjustments.remove(run);
				if (adjustment != null && run.getGlyphCount() > 0) {
					run.addXAdvance(0, -adjustment);
					this.lineAxis -= adjustment;
				}
				return;
			}
			if (e.getAdvance() != 0) {
				return;
			}
		}
	}

	/**
	 * Next page-direction position to try when a line does not fit.
	 *
	 * <p>
	 * For rectangular floats, jump to the bottom as before (width is unchanged until then). For floats with {@code
	 * shape-outside}, move down by the line height and search again: the band widens in the lower half of a circle, so
	 * jumping to its bottom prevents wrapping around it (2026-08-29). Every step advances at least 1 pt and is capped
	 * at the float bottom, so the retry loop always terminates.
	 * </p>
	 */
	private static double nextSearchPage(final FloatExclusion exclusion, final double pageStart,
			final double lineHeight) {
		final double pageEnd = exclusion.pageSpan().end();
		if (exclusion.shape() == null) {
			return pageEnd;
		}
		return Math.min(pageEnd, pageStart + Math.max(lineHeight, 1));
	}

	/**
	 * Whether the first line can fit in the current fragment while avoiding page floats. Without page floats, always
	 * returns true and delegates to existing line placement.
	 */
	static boolean hasFirstLineBandInFragment(final BlockBuilder builder, final double fragmentLimit) {
		if (builder.pageFloatExclusionsForLineLayout().isEmpty()) {
			return true;
		}
		final BlockParams params = builder.getFlowBox().getBlockParams();
		final double lineHeight = !builder.breakToken.midFlow() && params.firstLineStyle != null
				? params.firstLineStyle.lineHeight
				: params.lineHeight;
		if (LayoutUtils.compare(lineHeight, 0) <= 0) {
			return true;
		}
		double pageStart = builder.pageAxis;
		final double lineStart0 = builder.lineAxis;
		final double lineEnd0 = lineStart0 + builder.getFlowBox().getLineSize();
		for (;;) {
			final ExclusionSpace.LineScan found = builder.scanLineBandForLineLayout(pageStart, lineHeight,
					lineStart0, lineEnd0);
			double maxPageSize = fragmentLimit - pageStart;
			if (found.maxPageSizeSet()) {
				maxPageSize = Math.min(maxPageSize, found.maxPageSize());
			}
			if (LayoutUtils.compare(found.lineEnd() - found.lineStart(), lineHeight) >= 0) {
				return LayoutUtils.compare(maxPageSize, lineHeight) >= 0;
			}
			if (found.startExclusion() == null && found.endExclusion() == null) {
				// If the containing block itself is smaller than one line height, leave it to the existing
				// overflow handling instead of repeatedly breaking pages because of page floats.
				return true;
			}
			if (found.endExclusion() == null) {
				pageStart = nextSearchPage(found.startExclusion(), pageStart, lineHeight);
			} else if (found.startExclusion() == null) {
				pageStart = nextSearchPage(found.endExclusion(), pageStart, lineHeight);
			} else {
				pageStart = Math.min(nextSearchPage(found.startExclusion(), pageStart, lineHeight),
						nextSearchPage(found.endExclusion(), pageStart, lineHeight));
			}
		}
	}

	/**
	 * Adjusts the position of the line currently under construction.
	 */
	private void locateLine() {
		double pageStart = this.builder.pageAxis + this.pageAxis;
		double lineStart = this.builder.lineAxis;
		this.maxPageSize = Double.MAX_VALUE;

		this.maxLineSize = this.builder.getFlowBox().getLineSize();
		if (this.builder.hasLineExclusions()) {
			final double lineHeight = this.lineBox.getLineParams().lineHeight;
			final double lineEnd0 = this.builder.lineAxis + this.maxLineSize;
			// The lines of a block that does not wrap stay beside its floats and run out of the block, as in browsers:
			// moved below them, the long headline of a list item one line high (overflow: hidden) was gone
			// (2026-12-25, measured round 123, mydrivers.com). Where floats take the whole width, they move all the same.
			final byte whiteSpace = this.builder.getFlowBox().getBlockParams().whiteSpace;
			final boolean stays = whiteSpace == AbstractTextParams.WHITE_SPACE_NOWRAP
					|| whiteSpace == AbstractTextParams.WHITE_SPACE_PRE;
			// Scan ordinary floats and page floats as separate immutable snapshots
			// on each iteration.
			for (;;) {
				// Left and right edges of the space available for a line.
				final ExclusionSpace.LineScan found = this.builder.scanLineBandForLineLayout(pageStart, lineHeight,
						this.builder.lineAxis, lineEnd0);
				lineStart = found.lineStart();
				if (found.maxPageSizeSet()) {
					// Existing code updates this.maxPageSize only in this branch;
					// the previous outer for(;;) iteration's value can remain
					// (2026-07-23: actual state carry-over between iterations, as in BlockBuilder.addBound;
					// always update only conditionally).
					this.maxPageSize = found.maxPageSize();
				}
				this.maxLineSize = found.lineEnd() - found.lineStart();
				if (LayoutUtils.compare(this.maxLineSize, this.lineAxis) >= 0
						|| stays && LayoutUtils.compare(this.maxLineSize, 0) > 0) {
					// Enough width is available.
					break;
				}
				// If not enough, move down once and search again.
				if (found.startExclusion() == null && found.endExclusion() == null) {
					break;
				}
				if (found.endExclusion() == null) {
					pageStart = nextSearchPage(found.startExclusion(), pageStart, lineHeight);
				} else if (found.startExclusion() == null) {
					pageStart = nextSearchPage(found.endExclusion(), pageStart, lineHeight);
				} else {
					double startEnd = nextSearchPage(found.startExclusion(), pageStart, lineHeight);
					double endEnd = nextSearchPage(found.endExclusion(), pageStart, lineHeight);
					if (startEnd > endEnd) {
						pageStart = endEnd;
					} else {
						pageStart = startEnd;
					}
				}
			}
		}

		assert LayoutUtils.compare(pageStart - this.builder.pageAxis, this.pageAxis) >= 0;
		this.pageAxis = pageStart - this.builder.pageAxis;
		assert !LayoutUtils.isNone(this.pageAxis);
		this.minLineAxis = lineStart - this.builder.lineAxis;

		// Flush-start punctuation (JLREQ cl-01). In horizontal and vertical writing,
		// move the leading half-em space of a fullwidth-equivalent opening bracket outside the line. Per CSS Text 4,
		// apply flush-start only for trim-start; normal/space-all retain the leading half-em space,
		// the other JLREQ option.
		final AbstractLineParams lineParams = this.lineBox.getLineParams();
		// space-first keeps full width only on the block's first line and after forced line breaks;
		// use flush-start only after automatic wrapping. Existing this.last is true
		// for a forced preceding break or the first line, and false for automatic wrapping.
		final boolean trimStart = lineParams.textSpacingTrimStart
				|| (lineParams.textSpacingSpaceFirst && !this.last);
		for (int i = 0; i < this.textBuffer.size(); ++i) {
			Element e = (Element) this.textBuffer.get(i);
			if (e.getAdvance() == 0) {
				continue;
			}
			if (e instanceof Text) {
				final Text text = (Text) e;
				final double fontSize = text.getFontStyle().getSize();
				final boolean wide = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver
						.isWide(text.getFontMetrics(), text.getGlyphIds()[0], fontSize,
								text.getFontStyle().getDirection());
				final int firstCodePoint = Character.codePointAt(text.getChars(), 0);
				double headIndent = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver
						.lineHeadIndent(firstCodePoint, wide, trimStart) * fontSize;
				if (lineParams.hangingPunctuationFirst && this.firstFormattedLine) {
					headIndent += net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.firstHang(
							firstCodePoint, wide, text.getFontMetrics().getAdvance(text.getGlyphIds()[0]), fontSize,
							trimStart);
				}
				if (headIndent != 0) {
					// Apply flush-start even on the block's first line, preserving the author's
					// text-indent as the reference position.
					this.textIndent += headIndent;
				}
			}
			break;
		}
	}

	/**
	 * Returns the current text box.
	 *
	 * @return
	 */
	private AbstractTextBox getTextBox() {
		if (this.inlineStack == null || this.inlineStack.isEmpty()) {
			return this.lineBox;
		}
		Inline inline = (Inline) this.inlineStack.get(this.inlineStack.size() - 1);
		return inline.box;
	}

	private void startInline(IInlineBox box) {
		AbstractTextBox textBox = this.getTextBox();
		textBox.addInline(box);

		double baseline;
		if (this.inlineStack == null) {
			this.inlineStack = new ArrayList<Inline>();
			baseline = 0;
		} else if (this.inlineStack.isEmpty()) {
			baseline = 0;
		} else {
			Inline parentInline = (Inline) this.inlineStack.get(this.inlineStack.size() - 1);
			baseline = parentInline.baseline;
		}

		switch (box.getType()) {
		case INLINE: {
			InlineBox inlineBox = (InlineBox) box;
			InlineParams params = inlineBox.getInlineParams();
			InlinePos pos = box.getInlinePos();
			FontListMetrics flm = params.getFontListMetrics();
			double ascent = flm.getAscent();
			double descent = flm.getDescent();
			inlineBox.addAscentDescent(ascent, descent);

			AbstractTextParams textParams = textBox.getTextParams();
			double start = textParams.flow.isVertical() && textParams.writingModeVariant != WritingModeVariant.NORMAL
					&& TypesettingMode.inlineProgression(textParams.flow, textParams.writingModeVariant,
							textParams.direction) == TypesettingMode.InlineProgression.BOTTOM_TO_TOP
						? inlineBox.getFrame().getFrameBottom()
						: inlineBox.getFrame().getFrameLineStart(textParams.flow);
			this.lineBox.addAdvance(start);
			inlineBox.addAdvance(start);
			Inline inline = new Inline(inlineBox);
			this.inlineStack.add(inline);

			// Set the baseline.
			double verticalAlign = pos.verticalAlign.getVerticalAlign(textBox, this.lineBox, ascent, descent,
					pos.lineHeight, baseline);
			inline.baseline = baseline + verticalAlign;

			if (inlineBox.getFrame().getFrameWidth() > 0) {
				// Apply line-height.
				double lineHeight = pos.lineHeight;
				lineHeight = Math.max(this.lineBox.getLineParams().lineHeight, lineHeight);
				double textHeight = ascent + descent;
				if (lineHeight != textHeight) {
					lineHeight = (lineHeight - textHeight) / 2.0;
					ascent = (ascent + lineHeight);
					descent = (descent + lineHeight);
				}
				ascent = ascent + verticalAlign + baseline;
				descent = descent - verticalAlign - baseline;
				this.lineBox.addAscentDescent(ascent, descent);
			} else if (textParams.strictLineBox && !LayoutUtils.isNone(pos.lineHeight)
					&& pos.verticalAlign instanceof net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy css
					&& (css.getVerticalAlignType() == net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy.TOP
							|| css.getVerticalAlignType() == net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy.BOTTOM)) {
				// One aligned to the top or bottom of the line goes where the line ends up, so it lends only how tall
				// the line is (2026-12-12): lent from where the line was when it opened, the nested objects of
				// vertical-align: bottom around the eyes of Acid2 pushed the line down and the eyes under their place;
				// not lent at all, a span of vertical-align: bottom and line-height: 40pt round an image left a line
				// of 13pt (a review of the fix).
				inline.lentExtent = pos.lineHeight;
				inline.lentTop = css.getVerticalAlignType() == net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy.TOP;
			} else if (textParams.strictLineBox && !LayoutUtils.isNone(pos.lineHeight)) {
				// A frameless inline lends the line its own line-height once it holds an image (CSS 2.1 §10.8;
				// lendInlineLineHeights). Its text lends it as it comes (addElement), an inline block takes the
				// line-height it inherits, and one with none of them keeps an otherwise empty line empty (§9.4.2).
				// Quirks mode leaves it out, as browsers do.
				final double half = (pos.lineHeight - (ascent + descent)) / 2.0;
				inline.lentAscent = ascent + half + verticalAlign + baseline;
				inline.lentDescent = descent + half - verticalAlign - baseline;
			}
		}
			break;

		case REPLACED:
		case BLOCK: {
			if (box instanceof net.zamasoft.foliojet.layout.box.AbstractReplacedBox replaced) {
				// An inline block takes the line-height it inherits as its own (below). Not the ::footnote-call round
				// a footnote number (2026-12-12): a call in a figure caption of 10pt lines took the 14pt line-height
				// of its note, which the call inherits; the inlines round it lend theirs. A target-counter() slot
				// lends as the number it stands for would.
				this.lendInlineLineHeights(replaced.getReplacedParams().image instanceof net.zamasoft.foliojet.layout.box.impl.FootnoteLabelImage);
			}
			final IInlineBox inlineBox = box;
			final AbstractLineParams lineParams = this.lineBox.getLineParams();
			final double advance = inlineBox.getLineExtent(lineParams.flow);
			textBox.addAdvance(advance);
			if (this.lineBox != textBox) {
				this.lineBox.addAdvance(advance);
			}
			this.inlineStack.add(null);

			final InlinePos pos = box.getInlinePos();
			if (pos.verticalAlign instanceof net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy va
					&& va.getVerticalAlignType() == net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy.BASELINE
					&& !(box instanceof net.zamasoft.foliojet.layout.box.impl.OutsideMarkerBox)
					&& !(box instanceof net.zamasoft.foliojet.layout.box.impl.InsideMarkerBox)) {
				// Strut candidates (addStrutIfTextless). Baseline-aligned boxes remain above the baseline
				// even if line ascent/descent grows later, so their positions stay unchanged.
				// Top/bottom/middle alignment uses the line height at that moment, so a later strut
				// would shift them; exclude them. Also exclude list-marker boxes.
				this.lineHasAtomic = true;
			}
			double descent, ascent;
			if (box.getType() == BoxType.BLOCK) {
				// Baseline for inline blocks and tables.
				final AbstractContainerBox inlineBlockBox = (AbstractContainerBox) box;
				final BlockParams params = inlineBlockBox.getBlockParams();
				if (!this.measuringLine && params.textCombine == net.zamasoft.foliojet.css.value.TextCombineValue.ALL
						&& lineParams.flow.isVertical() && !params.flow.isVertical()
						&& inlineBlockBox instanceof net.zamasoft.foliojet.layout.box.AbstractStaticBlockBox stf) {
					// **Fit tate-chu-yoko (all) into a 1 em cell** (css-writing-modes-4
					// §9.1.3, 2026-08-11). Now that layout at natural width is complete, replace the width
					// with 1 em and apply a horizontal affine transform to the content. This also makes
					// the apparent width used by the line (= ascent/descent below) 1 em.
					final java.awt.geom.GeneralPath ink = new java.awt.geom.GeneralPath();
					final RootBuilder root = this.builder.getPageContext();
					if (root != null) {
						stf.textShapeQuiet(root.getCurrentPageBox(), ink, new java.awt.geom.AffineTransform(), 0, 0);
					}
					stf.compressTextCombine(params.fontStyle.getSize(), ink.getCurrentPoint() == null ? null
							: ink.getBounds2D());
				}
				final boolean verticalLine = lineParams.flow.isVertical();
				descent = inlineBlockBox.inlineDescent(lineParams);
				ascent = (verticalLine ? inlineBox.getWidth() : inlineBox.getHeight()) - descent;
			} else {
				// Image baseline.
				switch (lineParams.flow) {
				case WritingMode.TB:
					// Horizontal writing (images with a baseline, i.e. formulas, have it above the bottom;
					// same value as AbstractTextBox.verticalAlign and drawing).
					descent = ((net.zamasoft.foliojet.layout.box.AbstractReplacedBox) box).getBaselineDescent();
					ascent = box.getHeight() - descent;
					break;
				case WritingMode.LR:
				case WritingMode.RL:
					// Vertical writing.
					ascent = box.getWidth();
					descent = ascent = ascent / 2.0;
					break;
				default:
					throw new IllegalStateException();
				}
			}

			final double verticalAlign = pos.verticalAlign.getVerticalAlign(textBox, this.lineBox, ascent, descent,
					pos.lineHeight, baseline);

			if (box instanceof net.zamasoft.foliojet.layout.box.impl.InlineReplacedBox replaced
					&& replaced.getReplacedParams().generatedListMarker && lineParams.lineHeight == 0) {
				// Preserve the existing image contribution at normal and other nonzero line heights.
				// 2026-12-09, jperm.net menu: the bullet is ink, not a minimum line height. Its sole
				// marker line uses font metrics with half-leading, including negative descent. The outer
				// marker box inherits that line's size and baseline. Keep image geometry and verticalAlign
				// above unchanged so drawing keeps the same offset from the text baseline.
				final double[] markerMetrics = strutAscentDescent(lineParams, lineParams.lineHeight);
				ascent = markerMetrics[0];
				descent = markerMetrics[1];
			} else if (box.getType() == BoxType.BLOCK) {
				// Apply line-height.
				double lineHeight = pos.lineHeight;
				lineHeight = Math.max(this.lineBox.getLineParams().lineHeight, lineHeight);
				double textHeight = ascent + descent;
				if (lineHeight > textHeight) {
					lineHeight = (lineHeight - textHeight) / 2.0;
					ascent = (ascent + lineHeight);
					descent = (descent + lineHeight);
				}
			}

			ascent = ascent + verticalAlign + baseline;
			descent = descent - verticalAlign - baseline;

			// Top/bottom alignment still uses a provisional line baseline. Keep its origin floor;
			// these shifted atomic bounds are not negative half-leading from text or a strut.
			if (pos.verticalAlign instanceof net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy va
					&& (va.getVerticalAlignType() == net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy.TOP
							|| va.getVerticalAlignType() == net.zamasoft.foliojet.layout.box.content.CSSVerticalAlignPolicy.BOTTOM)) {
				this.lineBox.addAscentDescent(0, 0);
			}
			this.lineBox.addAscentDescent(ascent, descent);
		}
			break;

		default:
			throw new IllegalStateException();
		}
	}

	private void endInline() {
		// Silently discard INLINE_END without a start (2026-08-17; same reason as
		// INLINE_END in control()).
		if (this.inlineStack == null || this.inlineStack.isEmpty()) {
			return;
		}
		Inline inline = (Inline) this.inlineStack.remove(this.inlineStack.size() - 1);
		if (inline != null) {
			InlineBox inlineBox = inline.box;
			inlineBox.closeInline();

			AbstractLineParams params = this.lineBox.getLineParams();
			final double end = params.flow.isVertical() && params.writingModeVariant != WritingModeVariant.NORMAL
					&& TypesettingMode.inlineProgression(params.flow, params.writingModeVariant,
							params.direction) == TypesettingMode.InlineProgression.BOTTOM_TO_TOP
						? inlineBox.getFrame().getFrameTop()
						: inlineBox.getFrame().getFrameLineEnd(params.flow);
			final double advance = inlineBox.getLineExtent(params.flow) + end;
			inlineBox.addAdvance(end);
			this.lineBox.addAdvance(end);
			AbstractTextBox textBox = this.getTextBox();
			if (this.lineBox != textBox) {
				textBox.addAdvance(advance);
			}
		}
	}

	private void addRetainedText(final long payloadBytes) {
		if (!this.measuringLine && this.retainedTextLimit != null) {
			this.retainedTextLimit.add(payloadBytes);
		}
	}

	/**
	 * Adds to the line the line-height the frameless inlines around an image lend it (2026-12-12,
	 * the header of aij.or.jp: an image-only logo link with line-height: 80px was as tall as the image, so the navigation
	 * bar after the header came up over the buttons floated beside it). Each lends it once a line.
	 */
	private void lendInlineLineHeights(final boolean exceptInnermost) {
		final int count = this.inlineStack.size() - (exceptInnermost ? 1 : 0);
		for (int i = 0; i < count; ++i) {
			final Inline inline = this.inlineStack.get(i);
			if (inline == null) {
				continue;
			}
			if (!Double.isNaN(inline.lentAscent)) {
				this.lineBox.addAscentDescent(inline.lentAscent, inline.lentDescent);
				inline.lentAscent = inline.lentDescent = Double.NaN;
			}
			if (!Double.isNaN(inline.lentExtent)) {
				if (inline.lentTop) {
					this.lineTopExtent = Math.max(this.lineTopExtent, inline.lentExtent);
				} else {
					this.lineBottomExtent = Math.max(this.lineBottomExtent, inline.lentExtent);
				}
				inline.lentExtent = Double.NaN;
			}
		}
	}

	private void addElement(Element e) {
		final AbstractTextBox textBox = this.getTextBox();

		final double advance = e.getAdvance();
		double ascent;
		double descent;
		if (e instanceof Text) {
			final Text text = (Text) e;
			this.addRetainedText(2L * text.getCharCount());
			textBox.addText(text);
			ascent = text.getAscent();
			descent = text.getDescent();
			assert !LayoutUtils.isNone(ascent + descent);
			this.lineHasText = true;
		} else if (e instanceof Control) {
			final Control control = (Control) e;
			// Control has no getCharCount; it represents the single UTF-16 character from getControlChar().
			this.addRetainedText(2L);
			textBox.addControl(control);
			if ((control.getControlChar() == ' ' || control.getControlChar() == SoftHyphen.CHAR)
					&& control.getAdvance() == 0) {
				return;
			}
			ascent = control.getAscent();
			descent = control.getDescent();
			assert !LayoutUtils.isNone(ascent + descent);
			this.lineHasText = true;
		} else if (e instanceof net.zamasoft.foliojet.layout.text.LeaderQuad leader) {
			// leader(): contribute to line height using pattern dimensions.
			textBox.addLeader(leader);
			ascent = leader.runs[0].getAscent();
			descent = leader.runs[0].getDescent();
			assert !LayoutUtils.isNone(ascent + descent);
			this.lineHasText = true;
		} else {
			throw new IllegalStateException();
		}
		textBox.addAdvance(advance);
		if (this.lineBox != textBox) {
			this.lineBox.addAdvance(advance);

			final AbstractTextBox parentText;
			final double baseline;
			if (this.inlineStack.size() >= 2) {
				final Inline parentInline = (Inline) this.inlineStack.get(this.inlineStack.size() - 2);
				baseline = parentInline.baseline;
				parentText = parentInline.box;
			} else {
				baseline = 0;
				parentText = this.lineBox;
			}
			final InlineBox inlineBox = (InlineBox) textBox;
			final InlinePos pos = inlineBox.getInlinePos();

			final double verticalAlign = pos.verticalAlign.getVerticalAlign(parentText, this.lineBox, ascent, descent,
					pos.lineHeight, baseline);
			double lineHeight = pos.lineHeight;
			// Apply the line's line-height.
			{
				final double textHeight = this.lineBox.getLineParams().lineHeight;
				if (!LayoutUtils.isNone(textHeight)) {
					lineHeight = Math.max(textHeight, lineHeight);
				}
			}
			assert !LayoutUtils.isNone(lineHeight);
			final double textHeight = ascent + descent;
			// Apply line-height.
			if (lineHeight != textHeight) {
				lineHeight = (lineHeight - textHeight) / 2.0;
				ascent = (ascent + lineHeight);
				descent = (descent + lineHeight);
				ascent = ascent + verticalAlign + baseline;
				descent = descent - verticalAlign - baseline;
			}
			assert !LayoutUtils.isNone(ascent + descent);
		} else {
			double lineHeight = this.lineBox.getLineParams().lineHeight;
			// Apply line-height.
			final double textHeight = ascent + descent;
			if (lineHeight != textHeight) {
				lineHeight = (lineHeight - textHeight) / 2.0;
				ascent = (ascent + lineHeight);
				descent = (descent + lineHeight);
			}
			assert !LayoutUtils.isNone(ascent + descent);
		}
		this.lineBox.addAscentDescent(ascent, descent);
	}

	double getActualPageAxis() {
		return this.pageAxis + this.lineBox.getPageSize();
	}

	/**
	 * Narrows the available width of the line under construction to absolute coordinate {@code newAbsLineEnd} for
	 * same-line placement of line-end floats ({@code BlockBuilder.tryFloatOnCurrentLine}, 2026-08-08). Returns {@code
	 * false} without changing state if the line has not been positioned (before locateLine) or existing content
	 * (textIndent + finalized and pending advances) does not fit the new width.
	 */
	boolean narrowCurrentLine(final double newAbsLineEnd) {
		if (this.lineBox == null || this.firstUnit) {
			return false;
		}
		final double newMaxLineSize = newAbsLineEnd - (this.builder.lineAxis + this.minLineAxis);
		if (LayoutUtils.compare(newMaxLineSize, this.textIndent + this.lineAxis) < 0) {
			return false;
		}
		if (newMaxLineSize < this.maxLineSize) {
			this.maxLineSize = newMaxLineSize;
		}
		return true;
	}

	double getPageAxis() {
		return this.pageAxis;
	}

	/**
	 * Extent that actually advances normal flow. A dedicated line for an outside marker overlaid at a table's start
	 * remains separate in reading order while sharing the following table's page position.
	 */
	double getFlowPageAdvance() {
		return this.textBlockBox.overlaysFollowingBlock() ? 0 : this.pageAxis;
	}

	double getLineAxis() {
		return this.lineAxis;
	}

	/**
	 * Starts a new line.
	 *
	 * @param last
	 */
	private boolean newLine(boolean last) {
		// text-autospace: an actual line break severs the pair (no gap across lines).
		this.autospace.reset();
		// Line-end compression/hanging extent for this line (set before align).
		if (this.pendingEndHang != 0) {
			this.lineBox.setEndHangAdvance(this.pendingEndHang);
			this.pendingEndHang = 0;
		}
		boolean lineAdded = false;
		if (this.drawLine(last, !last)) {
			this.firstFormattedLine = false;
			final AbstractLineBox lineBox = this.lineBox;
			final LineBox newLineBox = lineBox.splitLine(this.textBlockBox.getBlockParams());
			newLineBox.setBidiBaseDirection(this.paragraphDirection);

			// StringBuilder text = new StringBuilder();
			// lineBox.getText(text);

			// A line rebuilt after a page break can retain hyphens materialized during its previous
			// layout (2026-08-31). Hyphens are meaningful only at line end,
			// so remove them before alignment. See AbstractTextBox#removeStrayHyphens for details.
			final double strayHyphen = lineBox.removeStrayHyphens();
			if (strayHyphen != 0) {
				lineBox.addAdvance(-strayHyphen);
			}
			this.growToLentExtents(lineBox);
			lineBox.align(this.textIndent, this.minLineAxis, this.maxLineSize, last);
			this.applyTextOverflow(lineBox);
			if (this.inlineStack != null && !this.inlineStack.isEmpty()) {
				final AbstractTextParams lineParams = this.lineBox.getTextParams();
				this.lineBox = newLineBox;
				// TODO Avoid regenerating inlineStack.
				List<Inline> inlineStack = this.inlineStack;
				this.inlineStack = null;

				for (int i = 0; i < inlineStack.size(); ++i) {
					Inline inline = (Inline) inlineStack.get(i);
					InlineBox oldInline = inline.box;
					InlineBox newInline = oldInline.splitLine(true);
					newInline.fixLineAxis(this.builder.getFlowBox());
					this.startInline(newInline);
				}
				for (int i = inlineStack.size() - 1; i >= 1; --i) {
					Inline inline = (Inline) inlineStack.get(i);
					Inline parent = (Inline) inlineStack.get(i - 1);
					parent.box.addAdvance(inline.box.getLineExtent(lineParams.flow));
				}
			} else {
				this.lineBox = newLineBox;
			}
			this.addLine(lineBox);
			if (last) {
				this.builder.resolveBidiParagraph(this.textBlockBox.getBlockParams());
			}
			lineAdded = true;
		}

		this.last = last;
		this.textIndent = 0;
		this.lineHead = this.firstUnit = true;
		this.lastSpaceAdvance = 0;
		if (last) {
			return lineAdded;
		}
		// Wrapping.
		if (!this.collapseSpaces) {
			return lineAdded;
		}
		// Collapse leading spaces.
		for (int i = 0; i < this.textBuffer.size(); ++i) {
			Element e = (Element) this.textBuffer.get(i);
			if (e instanceof WhiteSpace) {
				WhiteSpace whiteSpace = (WhiteSpace) e;
				this.lineAxis -= whiteSpace.getAdvance();
				this.textBuffer.set(i, this.collapsed(whiteSpace));
				continue;
			}
			this.lineHead = false;
			break;
		}
		return lineAdded;
	}

	/**
	 * {@code text-overflow: ellipsis} (css-overflow-3 §4, 2026-08-29).
	 *
	 * <p>
	 * When the block's {@code overflow} is not visible and finalized line content exceeds the available width (a
	 * single nowrap line or an unbreakable long word), clip the line end at available width minus ellipsis width and
	 * draw an ellipsis there ({@link AbstractLineBox#setEllipsis}). Clipping avoids relayout, preserving line content
	 * and glyphs (clipped characters remain in PDF text extraction). Use the first font in the block's font-family
	 * containing "…" (U+2026), or "..." if none. Start-side ellipsis for right-to-left horizontal writing (direction:
	 * rtl) is unsupported (no action). This does not truncate by line count (as line-clamp does).
	 * </p>
	 */
	private void applyTextOverflow(final AbstractLineBox lineBox) {
		final BlockParams bp = this.textBlockBox.getBlockParams();
		if (bp.textOverflow != BlockParams.TEXT_OVERFLOW_ELLIPSIS || !bp.overflow.clipsPaint()
				|| bp.direction != AbstractTextParams.DIRECTION_LTR || bp.fontManager == null
				|| bp.fontStyle == null) {
			return;
		}
		final double avail = this.maxLineSize;
		// Same effective line-width definition as align() (excludes hanging line-end extent, includes indent).
		final double used = lineBox.getLineSize() - lineBox.getEndHangAdvance() + this.textIndent;
		if (LayoutUtils.compare(used, avail) <= 0) {
			return;
		}
		final TextImpl ellipsis = ellipsisText(bp);
		if (ellipsis == null) {
			return;
		}
		final double clipExtent = this.minLineAxis + avail - ellipsis.getAdvance();
		lineBox.setEllipsis(ellipsis, Math.max(0, clipExtent));
	}

	/**
	 * Truncates line N of {@code line-clamp} with an ellipsis (2026-08-29). Uses the same mechanism as {@link
	 * #applyTextOverflow} (clipping + extra drawing), but the line need not fill the width: the cut position is the
	 * lesser of content end (including alignment offset) and available width minus ellipsis width. For short content,
	 * the ellipsis follows immediately; for long content, the final glyphs are clipped and replaced by the ellipsis
	 * (does not reshape the final word as Chrome does). rtl is unsupported (no action).
	 */
	private void applyLineClampEllipsis(final AbstractLineBox lineBox, final double lineStart, final double avail) {
		final BlockParams bp = this.textBlockBox.getBlockParams();
		if (bp.direction != AbstractTextParams.DIRECTION_LTR || bp.fontManager == null || bp.fontStyle == null) {
			return;
		}
		final TextImpl ellipsis = ellipsisText(bp);
		if (ellipsis == null) {
			return;
		}
		final double contentEnd = lineBox.getLineAlign() + lineBox.getLineSize() - lineBox.getEndHangAdvance();
		final double boxEnd = lineStart + avail - ellipsis.getAdvance();
		lineBox.setEllipsis(ellipsis, Math.max(0, Math.min(contentEnd, boxEnd)));
	}

	/** Ellipsis glyph sequence (U+2026, or "..." if unavailable). Null if it cannot be created. */
	private static TextImpl ellipsisText(final BlockParams bp) {
		final FontListMetrics flm = bp.fontManager.getFontListMetrics(bp.fontStyle);
		String s = "…";
		FontMetrics fm = ellipsisFont(flm, 0x2026);
		if (fm == null) {
			s = "...";
			fm = ellipsisFont(flm, '.');
		}
		if (fm == null) {
			return null;
		}
		final net.zamasoft.pdfg2d.font.Font font = fm instanceof net.zamasoft.pdfg2d.font.FontMetricsImpl impl
				? impl.getFont()
				: fm.getFontSource().createFont();
		final TextImpl text = new TextImpl(-1, bp.fontStyle, fm);
		for (int i = 0; i < s.length(); ++i) {
			final char c = s.charAt(i);
			text.appendGlyph(new char[] { c }, 0, (byte) 1, font.toGID(c));
		}
		text.pack();
		return text;
	}

	private static FontMetrics ellipsisFont(final FontListMetrics flm, final int c) {
		for (int i = 0; i < flm.getLength(); ++i) {
			final FontMetrics fm = flm.getFontMetrics(i);
			final net.zamasoft.pdfg2d.font.FontSource source = fm.getFontSource();
			// Exclude the missing-glyph fallback font, which claims it can display anything.
			if (source instanceof net.zamasoft.pdfg2d.pdf.font.cid.missing.MissingCIDFontSource
					|| !source.canDisplay(c)) {
				continue;
			}
			return fm;
		}
		return null;
	}

	/**
	 * Generates a line.
	 *
	 * @param last {@code true} to align as the last line and consume the whole buffer
	 * @param materializeBreakHyphen {@code true} to materialize the soft hyphen at the confirmed break position
	 * @return true if content was added to the line
	 */
	private boolean drawLine(final boolean last, final boolean materializeBreakHyphen) {
		if (this.firstUnit) {
			this.locateLine();
			this.firstUnit = false;
		}
		final int count;
		if (last) {
			count = this.textBuffer.size();
		} else {
			count = this.opportunity.elementCount();
		}
		// TODO Make assert count > 0 hold here.
		assert count > 0 || last;

		boolean content;
		if (count > 0) {
			this.allocateLeaders(count, last);
			this.collapseFramedTrailingSpaces(count);
			TextImpl trimEndCandidate = null;
			for (int i = 0; i < count; ++i) {
				Element e = (Element) this.textBuffer.get(i);
				if (e instanceof Text) {
					final TextImpl text = (TextImpl) e;
					if (i == count - 1) {
						if (last || this.opportunity.glyphCount() == 0 || this.opportunity.glyphCount() == text.getGlyphCount()) {
							// Last line or
							// not ending in text.
							// Only one unit's width is available.
							text.pack();
							if (this.text == text) {
								this.text = null;
							}
						} else {
							// Split at a breakable position.
							e = text.split(this.opportunity.glyphCount());
							TextImpl prevText = (TextImpl) e;
							// The run object keeps the tail: its lead adjustment belongs to the head on this line
							this.runLeadAdjustments.remove(text);
							// Undo kerning at the split and calculate the position
							// (font-layer kern is GPOS only; punctuation compression/autospace
							// adjustments are undone below).
							this.lineAxis += text.getFontMetrics().getKerning(prevText.glyphIds[prevText.glyphCount - 1],
									text.glyphIds[0]);
							// Undo pair adjustment at the split boundary (equivalent to the old split's
							// kern restoration). The adjustment is on xadvance[0] of the current glyph,
							// the first glyph of the tail after splitting.
							final double edgeAdjustment = this.boundaryAdjustment(prevText, text);
							if (edgeAdjustment != 0) {
								text.addXAdvance(0, -edgeAdjustment);
								this.lineAxis -= edgeAdjustment;
							}
							this.textBuffer.add(i, e);
						}
					}
					this.addElement(e);
					this.runLeadAdjustments.remove(e);
					trimEndCandidate = (TextImpl) e;
				} else if (e instanceof TextControl) {
					final TextControl quad = (TextControl) e;
					this.placeControl(quad, materializeBreakHyphen && i == count - 1);
					// Collapsed trailing spaces and zero-width boundaries do not prevent
					// the preceding punctuation from being at line end. If any other inline element
					// or leader follows, the punctuation is not at line end.
					if (!(e instanceof Control) && e.getAdvance() != 0) {
						trimEndCandidate = null;
					}
				} else {
					throw new IllegalStateException();
				}
				this.lineAxis -= e.getAdvance();
			}

			if (trimEndCandidate != null) {
				double endHang = this.lineBox.getEndHangAdvance();
				if (this.lineBox.getLineParams().textSpacingTrimEnd) {
					endHang = Math.max(endHang, this.endTrim(trimEndCandidate));
				}
				if (this.lineBox.getLineParams().hangingPunctuationForceEnd) {
					endHang = Math.max(endHang, this.forceEndHang(trimEndCandidate));
				}
				this.lineBox.setEndHangAdvance(endHang);
			}

			double lastSpaceAdvance = 0;
			for (int i = count - 1; i >= 0; --i) {
				Element e = (Element) this.textBuffer.get(i);
				if (last && this.isPreservedSpace(e)) {
					// Preserved spaces and tabs at the end of a paragraph or before a forced break stay on the line
					// (2026-12-19): Chrome counts them in the width of a shrink-to-fit box and in the alignment. They
					// were dropped, so a button's "Get started" with a white-space: pre space for its own inline-block
					// came out "Getstarted". In pre-wrap and break-spaces, spaces that do not fit have already gone to
					// a line of their own (#flush counts them).
					break;
				}
				if (e instanceof Control) {
					Control c = (Control) e;
					lastSpaceAdvance += c.getAdvance();
					continue;
				}
				if (e.getAdvance() <= 0) {
					continue;
				}
				break;
			}
			this.lineBox.addAdvance(-lastSpaceAdvance);
			for (int i = 0; i < count; ++i) {
				this.collapsibleSpaces.remove(this.textBuffer.get(i));
			}
			this.dropLeadAdjustmentAtLineStart(count);
			int remainder = this.textBuffer.size() - count;
			for (int i = 0; i < remainder; ++i) {
				this.textBuffer.set(i, this.textBuffer.get(count + i));
			}
			for (int i = 0; i < count; ++i) {
				this.textBuffer.remove(this.textBuffer.size() - 1);
			}
			// Replay after the progress guard may deliver only INLINE_END without
			// a corresponding start. Check whether content actually entered the line,
			// not whether an element was consumed. Calling align() on an empty line
			// violates AbstractLineBox's invariant.
			content = this.lineBox.getContentCount() > 0;
		} else {
			content = false;
		}

		this.opportunity = this.captureOpportunity();
		if (!this.breakableTexts.isEmpty() || !this.breakableFrames.isEmpty()) {
			final java.util.Set<Element> remaining = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
			remaining.addAll(this.textBuffer);
			this.breakableTexts.retainAll(remaining);
			this.breakableFrames.retainAll(remaining);
		}
		this.builder.checkFloatings();
		return content;
	}

	/** A space of white-space: pre, pre-wrap or break-spaces, or a tab, which does not collapse at the line end. */
	private boolean isPreservedSpace(final Element e) {
		return e instanceof Tab || e instanceof WhiteSpace space
				&& !(space instanceof net.zamasoft.foliojet.layout.text.CollapsedSpace)
				&& !this.collapsibleSpaces.contains(space);
	}

	/**
	 * Collapses the spaces at the end of the line that only inline starts and ends follow, one of them with an advance
	 * (padding, a border or a margin; 2026-10-11). Chrome removes them there too: {@code <span style="padding-right:
	 * 12px">AAAA </span>} is the characters and the padding wide, right-aligned as well. They stayed on the line and
	 * pushed the padding out. The spaces after the last such edge go as before, by {@code lastSpaceAdvance}. Only
	 * collapsible spaces, inline starts and ends, absolute placeholders and soft hyphens may follow them: anything else,
	 * even without width (text, a preserved space or tab, a leader, an inline-block, a replaced element), ends them, as
	 * Chrome keeps the space before it (2026-10-11).
	 *
	 * @param count the number of elements of the line in the buffer
	 */
	private void collapseFramedTrailingSpaces(final int count) {
		boolean framed = false;
		for (int i = count - 1; i >= 0; --i) {
			final Element e = this.textBuffer.get(i);
			if (e instanceof WhiteSpace space) {
				if (!this.collapsibleSpaces.contains(space)) {
					return;
				}
				if (framed) {
					this.lineAxis -= space.getAdvance();
					this.textBuffer.set(i, this.collapsed(space));
				}
				continue;
			}
			if (e instanceof InlineStartQuad || e instanceof InlineEndQuad) {
				framed |= e.getAdvance() != 0;
				continue;
			}
			if (e instanceof InlineQuad quad && quad.getType() == InlineQuad.INLINE_ABSOLUTE
					|| e instanceof Control control && control.getControlChar() == SoftHyphen.CHAR) {
				continue;
			}
			return;
		}
	}

	/**
	 * Distributes remaining width among leaders in the selected line range ({@code leader()}).
	 *
	 * <p>
	 * Always reset all leaders to minimum width before distribution (so previous allocations do not leak when TwoPass
	 * recording/replay redrives the same instance). If the line splits within text (= full line), remaining width is
	 * ≈0 by definition, so keep minimum widths. Include collapsed trailing spaces in remaining width (they are removed
	 * before align). Leaders consume the remainder before justify, so inter-character justification on leader lines
	 * naturally becomes ≈0.
	 * </p>
	 */
	private void allocateLeaders(final int count, final boolean last) {
		List<net.zamasoft.foliojet.layout.text.LeaderQuad> leaders = null;
		double natural = 0;
		for (int i = 0; i < count; ++i) {
			final Element e = (Element) this.textBuffer.get(i);
			if (e instanceof net.zamasoft.foliojet.layout.text.LeaderQuad leader) {
				leader.advance = leader.minAdvance;
				leader.endOffset = 0;
				if (leaders == null) {
					leaders = new ArrayList<>();
				}
				leaders.add(leader);
			}
			natural += e.getAdvance();
		}
		if (leaders == null) {
			return;
		}
		if (!last && count > 0 && this.textBuffer.get(count - 1) instanceof Text tail
				&& this.opportunity.glyphCount() > 0 && this.opportunity.glyphCount() != tail.getGlyphCount()) {
			// Splitting a line within text means it is full. Remaining width is ≈0, so keep minimum widths.
			return;
		}
		// Exclude only the controls that line-end trimming will remove before alignment.
		double trailing = 0;
		for (int i = count - 1; i >= 0; --i) {
			final Element e = (Element) this.textBuffer.get(i);
			if (last && this.isPreservedSpace(e)) {
				break;
			}
			if (e instanceof Control control) {
				trailing += control.getAdvance();
				continue;
			}
			if (e.getAdvance() <= 0) {
				continue;
			}
			break;
		}
		final double extra = (this.maxLineSize - this.textIndent) - (natural - trailing);
		if (extra > 0) {
			final double share = extra / leaders.size();
			for (final net.zamasoft.foliojet.layout.text.LeaderQuad leader : leaders) {
				leader.advance += share;
				this.lineAxis += share;
			}
		}
		// Origin for line-end phase alignment: distance from each leader's end to the end of line content.
		double after = -trailing;
		for (int i = count - 1; i >= 0; --i) {
			final Element e = (Element) this.textBuffer.get(i);
			if (e instanceof net.zamasoft.foliojet.layout.text.LeaderQuad leader) {
				leader.endOffset = Math.max(0, after);
			}
			after += e.getAdvance();
		}
	}

	/** Runs built where a word may break between characters (overflow-wrap: anywhere or break-word; 2026-12-12). */
	private final java.util.Set<TextImpl> breakableTexts = java.util.Collections
			.newSetFromMap(new java.util.IdentityHashMap<>());

	/**
	 * Inline starts with an opening frame in text where a word may break between characters (2026-12-12): a word may
	 * break before them, as {@link IntrinsicMeasurer} counts the frame with the next character, even after a child of
	 * white-space: nowrap (a review of the fix: a nowrap M and a nowrap MM with a border after it stayed on one line,
	 * over the next item).
	 */
	private final java.util.Set<Element> breakableFrames = java.util.Collections
			.newSetFromMap(new java.util.IdentityHashMap<>());

	/**
	 * Where an overflowing line breaks instead of {@link #opportunity}, or null (2026-12-12, a review of the fix): at
	 * the last place a word that breaks anywhere may break and the line holds, when the line up to
	 * {@link #opportunity} does not hold (or there is none). The line makes those breaks only where a character does
	 * not fit, so the characters before a child that does not break (white-space: nowrap) or before frames stayed
	 * together with it past the line: MM and a nowrap MM after them on one line over the next item. Also where the
	 * line is measured before it closes (getVirtualClosedPageAxis).
	 */
	private BreakOpportunity betterOpportunity(final double maxLineAxis) {
		if (this.breakableTexts.isEmpty() && this.breakableFrames.isEmpty() || this.opportunity.elementCount() > 0
				&& LayoutUtils.compare(this.axisUpTo(this.opportunity), maxLineAxis) <= 0) {
			return null;
		}
		// Nor where the line holds without the frames that close inlines at its start, left there by the break before
		// them (review 7 of the fix): the closing padding of a link that ended with a space went to the next line, as in
		// 19216, and broke the next link as Nex / t
		double leading = 0;
		for (final Element e : this.textBuffer) {
			if (!(e instanceof InlineEndQuad)) {
				break;
			}
			leading += e.getAdvance();
		}
		if (leading > 0 && LayoutUtils.compare(
				this.axisUpTo(new BreakOpportunity(this.textBuffer.size(), 0, null)) - leading, maxLineAxis) <= 0) {
			return null;
		}
		BreakOpportunity best = null;
		double axis = 0;
		// Where a break between runs goes: after the frames that close inlines, before those that open them
		int afterEnd = 0;
		double axisAfterEnd = 0;
		// Whether the line holds anything before afterEnd: not after an outside list marker alone (review 7 of the fix),
		// where the line put 1. alone and #12345 on the next over the next item, nor after frames and spaces alone
		boolean content = false;
		boolean contentBeforeAfterEnd = false;
		for (int i = 0; i < this.textBuffer.size() && LayoutUtils.compare(axisAfterEnd, maxLineAxis) <= 0; ++i) {
			final Element e = this.textBuffer.get(i);
			if (e instanceof TextImpl text && this.breakableTexts.contains(text) && text.getGlyphCount() > 0) {
				// At its start too, even after a child of white-space: nowrap, as IntrinsicMeasurer counts (a review of the
				// fix): 1920×1080 with the numbers nowrap stayed on one line over the next item
				if (contentBeforeAfterEnd && LayoutUtils.compare(axisAfterEnd, maxLineAxis) <= 0) {
					best = new BreakOpportunity(afterEnd, 0, null);
				}
				final int[] gids = text.getGlyphIds();
				final net.zamasoft.pdfg2d.gc.font.FontMetrics metrics = text.getFontMetrics();
				final net.zamasoft.pdfg2d.gc.text.GlyphAdvances x = text.xAdvances();
				double glyphAxis = axis;
				for (int g = 0; g < text.getGlyphCount(); ++g) {
					if (LayoutUtils.compare(glyphAxis, maxLineAxis) > 0) {
						break;
					}
					if (g > 0) {
						best = new BreakOpportunity(i + 1, g, null);
					}
					glyphAxis += metrics.getAdvance(gids[g]) - (g > 0 ? metrics.getKerning(gids[g - 1], gids[g]) : 0)
							+ text.getLetterSpacing() + (x != null ? x.get(g) : 0);
				}
				axis += e.getAdvance();
				content = true;
				afterEnd = i + 1;
				axisAfterEnd = axis;
				contentBeforeAfterEnd = true;
			} else if (e instanceof InlineEndQuad) {
				axis += e.getAdvance();
				afterEnd = i + 1;
				axisAfterEnd = axis;
				contentBeforeAfterEnd = content;
			} else if (e instanceof InlineStartQuad) {
				if (contentBeforeAfterEnd && this.breakableFrames.contains(e)) {
					best = new BreakOpportunity(afterEnd, 0, null);
				}
				axis += e.getAdvance();
			} else {
				// A run that does not break, a space, an image: the line's own opportunities serve there
				axis += e.getAdvance();
				content |= e instanceof Text text ? text.getGlyphCount() > 0
						: !(e instanceof WhiteSpace || isOutsideMarker(e)) && e.getAdvance() != 0;
				afterEnd = i + 1;
				axisAfterEnd = axis;
				contentBeforeAfterEnd = content;
			}
		}
		return best;
	}

	/**
	 * The width of the buffer up to the opportunity, without the spaces at its end, as {@link #drawLine} counts the line
	 * (2026-12-12): with them a word that ended at the end of the line did not fit, and break-word broke the next word
	 * between its characters ("o / f" in a paragraph of break-word).
	 */
	private double axisUpTo(final BreakOpportunity opportunity) {
		double axis = 0;
		double trailingSpaces = 0;
		final int count = opportunity.elementCount();
		for (int i = 0; i < count; ++i) {
			final Element e = this.textBuffer.get(i);
			final double advance;
			if (i == count - 1 && e instanceof TextImpl text && opportunity.glyphCount() > 0
					&& opportunity.glyphCount() < text.getGlyphCount()) {
				advance = measureTextSlice(text, 0, opportunity.glyphCount()).getAdvance();
			} else {
				advance = e.getAdvance();
			}
			axis += advance;
			if (e instanceof Control) {
				trailingSpaces += advance;
			} else if (advance > 0) {
				trailingSpaces = 0;
			}
		}
		return axis - trailingSpaces;
	}

	/**
	 * Captures the current buffer state as a break opportunity. If the buffer ends in a soft hyphen, retains it for
	 * materialization at the cut (including when carried over at the remainder's end).
	 */
	private BreakOpportunity captureOpportunity() {
		final SoftHyphen hyphen = !this.textBuffer.isEmpty()
				&& this.textBuffer.get(this.textBuffer.size() - 1) instanceof SoftHyphen sh ? sh : null;
		return new BreakOpportunity(this.textBuffer.size(), this.text != null ? this.text.getGlyphCount() : 0, hyphen);
	}

	FontStyle fontStyle;
	FontMetrics fontMetrics;

	/** text-autospace pair tracking. */
	private final net.zamasoft.foliojet.layout.text.spacing.AutospaceTracker autospace = new net.zamasoft.foliojet.layout.text.spacing.AutospaceTracker();

	/**
	 * The pair adjustment (autospace gap less punctuation trim) put before the first glyph of a buffered run, against
	 * the last glyph of the run before it (2026-10-09). A line that breaks between the two runs takes it back from the
	 * run that starts the next line, as {@link #boundaryAdjustment} does for a break inside a run: otherwise the
	 * Japanese/Latin quarter-em stayed at the start of the next line (「号」 at 0.25em after 「41」 wrapped).
	 */
	private final java.util.Map<TextImpl, Double> runLeadAdjustments = new java.util.IdentityHashMap<>();

	/** Flag enabling hanging-punctuation: allow-end. */
	private boolean hangingEnd;

	/**
	 * Line-end compression/hanging extent for the line completed by the next newLine.
	 */
	private double pendingEndHang;

	/** JLREQ 3.8.3 compression point. Only hang moves the effective line end outward without changing drawing width. */
	private static final class JlreqShrinkPoint {
		final TextImpl text;
		final int glyphIndex;
		final double capacity;
		final boolean hang;

		JlreqShrinkPoint(final TextImpl text, final int glyphIndex, final double capacity, final boolean hang) {
			this.text = text;
			this.glyphIndex = glyphIndex;
			this.capacity = capacity;
			this.hang = hang;
		}
	}

	private static final class JlreqGlyph {
		final TextImpl text;
		final int glyphIndex;
		final int codePoint;
		final int gid;
		final double fontSize;

		JlreqGlyph(final TextImpl text, final int glyphIndex, final int codePoint) {
			this.text = text;
			this.glyphIndex = glyphIndex;
			this.codePoint = codePoint;
			this.gid = text.getGlyphIds()[glyphIndex];
			this.fontSize = text.getFontStyle().getSize();
		}
	}

	/**
	 * Compresses the current break candidate in the six JLREQ 3.8.3 stages (Latin word spaces → line-end punctuation →
	 * line-end middle dots → internal middle dots → brackets/commas → Japanese/Latin spacing). If the full capacity
	 * cannot make it fit, changes nothing and falls back to the preceding candidate as before.
	 */
	private boolean tryJlreqLineShrink(final double overflow) {
		return this.tryJlreqLineShrink(overflow, true);
	}

	/** Virtual closure for a static position checks only whether compression can fit; it does not alter advances. */
	@SuppressWarnings("unchecked")
	private boolean tryJlreqLineShrink(final double overflow, final boolean apply) {
		if (!(overflow > 0)) {
			return true;
		}
		final List<JlreqShrinkPoint>[] stages = new List[8];
		for (int i = 1; i < stages.length; ++i) {
			stages[i] = new ArrayList<>();
		}

		JlreqGlyph prev = null;
		JlreqGlyph beforeSpace = null;
		WhiteSpace pendingSpace = null;
		JlreqGlyph tail = null;
		for (final Element element : this.textBuffer) {
			if (element instanceof TextImpl text) {
				final char[] chars = text.getChars();
				final byte[] clusterLengths = text.getClusterLengths();
				int charIndex = 0;
				for (int glyphIndex = 0; glyphIndex < text.getGlyphCount(); ++glyphIndex) {
					final int cp = Character.codePointAt(chars, charIndex);
					final JlreqGlyph current = new JlreqGlyph(text, glyphIndex, cp);
					if (pendingSpace != null) {
						if (beforeSpace != null && net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.western(beforeSpace.codePoint) && net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.western(cp)) {
							final double min = Math.min(beforeSpace.fontSize, current.fontSize) / 4.0;
							addJlreqShrinkPoint(stages[1], current, Math.max(0, pendingSpace.getAdvance() - min));
						}
						pendingSpace = null;
						beforeSpace = null;
						prev = null;
					}
					if (prev != null) {
						addJlreqBoundaryShrinkPoints(stages, prev, current, !this.autospace.isTrimOff());
					}
					prev = tail = current;
					charIndex += clusterLengths[glyphIndex];
				}
				continue;
			}
			if (element instanceof WhiteSpace whiteSpace) {
				beforeSpace = prev;
				pendingSpace = whiteSpace;
				prev = null;
				continue;
			}
			if (element instanceof SoftHyphen) {
				continue;
			}
			if (element instanceof InlineQuad inline
					&& (inline.getType() == InlineQuad.INLINE_START || inline.getType() == InlineQuad.INLINE_END)
					&& inline.getAdvance() == 0) {
				continue;
			}
			prev = null;
			pendingSpace = null;
			beforeSpace = null;
			// After an atomic inline (formula, image, inline-block), the preceding character is no longer at line end
			// (2026-10-04, publishing report). Without clearing it, the trailing half of "。" was counted as compressible
			// at line end, placing a box that did not fit on the same line past the type area's right edge. Starts/ends
			// of framed inline elements and absolute-position placeholders only attach to text, so keep the line-end character.
			if (!(element instanceof InlineQuad quad && (quad.getType() == InlineQuad.INLINE_START
					|| quad.getType() == InlineQuad.INLINE_END || quad.getType() == InlineQuad.INLINE_ABSOLUTE))) {
				tail = null;
			}
		}

		if (tail != null) {
			addJlreqLineEndShrinkPoints(stages, tail);
		}

		double total = 0;
		for (int stage = 1; stage < stages.length; ++stage) {
			for (final JlreqShrinkPoint point : stages[stage]) {
				total += point.capacity;
			}
		}
		if (LayoutUtils.compare(total, overflow) < 0) {
			return false;
		}
		if (!apply) {
			return true;
		}

		double remainder = overflow;
		double physical = 0;
		double hang = 0;
		for (int stage = 1; stage < stages.length && remainder > 0.0001; ++stage) {
			double capacity = 0;
			for (final JlreqShrinkPoint point : stages[stage]) {
				capacity += point.capacity;
			}
			if (capacity <= 0) {
				continue;
			}
			final double used = Math.min(remainder, capacity);
			for (final JlreqShrinkPoint point : stages[stage]) {
				final double amount = used * point.capacity / capacity;
				if (point.hang) {
					hang += amount;
				} else if (amount != 0) {
					point.text.addXAdvance(point.glyphIndex, -amount);
					physical += amount;
				}
			}
			remainder -= used;
		}
		this.lineAxis -= physical;
		this.pendingEndHang = hang;
		return true;
	}

	/**
	 * Applies control elements arranged on the line (break hyphens, inline starts/ends, replaced elements, absolute
	 * positioning, control characters, and leaders) to the line under construction (extracted from {@link #drawLine}
	 * on 2026-10-05; the body was merely moved).
	 *
	 * @param quad             control element
	 * @param breakHyphenHere  true for the last element of a line at a confirmed break (materializes the break hyphen)
	 */
	private void placeControl(final TextControl quad, final boolean breakHyphenHere) {
		if (breakHyphenHere && quad == this.opportunity.hyphen()) {
			// The line broke at a soft-hyphen opportunity, so materialize the hyphen.
			//
			// A block end closed by a page split reaches here with last=true, so
			// !last alone cannot detect it. Pass whether the break is confirmed to materialize it.
			final TextImpl hyphen = this.opportunity.hyphen().getText();
			if (hyphen.getGlyphCount() > 0) {
				// hyphenate-character:"" breaks without displaying a character.
				this.addElement(hyphen);
			}
			// The line keeps the soft hyphen as well: laying it out again drops the hyphen (AbstractTextBox.restyle), and
			// the word could no more break here (2026-11-01). Each layout used up the breaks it took: in a table cell of
			// many pages the hyphens were gone by page 6, and long words ran out of a narrow column into the next.
			this.addElement((TextControl) quad);
		} else if (quad instanceof InlineQuad) {
			// Inline box.
			final InlineQuad inlineQuad = (InlineQuad) quad;
			switch (inlineQuad.getType()) {
			case InlineQuad.INLINE_START: {
				// Inline start.
				final InlineStartQuad inlineStartQuad = (InlineStartQuad) inlineQuad;
				this.startInline(inlineStartQuad.box);
			}
				break;

			case InlineQuad.INLINE_END: {
				// Inline end.
				this.endInline();
			}
				break;

			case InlineQuad.INLINE_REPLACED: {
				// Replaced box.
				final InlineReplacedQuad inlineReplacedQuad = (InlineReplacedQuad) inlineQuad;
				this.startInline((IInlineBox) inlineReplacedQuad.box);
				this.endInline();
			}
				break;

			case InlineQuad.INLINE_BLOCK: {
				// Block box.
				this.startInline((IInlineBox) inlineQuad.getBox());
				this.endInline();
			}
				break;

			case InlineQuad.INLINE_ABSOLUTE: {
				// Absolutely positioned box.
				final InlineAbsoluteQuad inlineAbsoluteQuad = (InlineAbsoluteQuad) inlineQuad;
				this.getTextBox().addAbsolute(inlineAbsoluteQuad.box);
				this.builder.inlineAbsoluteAdded();
			}
				break;

			default:
				throw new IllegalStateException();
			}
		} else if (quad instanceof Control) {
			final Control control = (Control) quad;
			this.addElement(control);
		} else if (quad instanceof net.zamasoft.foliojet.layout.text.LeaderQuad leaderQuad) {
			// leader(): store in the line with the allocated width.
			this.addElement(leaderQuad);
		} else {
			throw new IllegalStateException();
		}
	}

	private static void addJlreqShrinkPoint(final List<JlreqShrinkPoint> points, final JlreqGlyph glyph,
			final double capacity) {
		if (capacity > 0.0001) {
			points.add(new JlreqShrinkPoint(glyph.text, glyph.glyphIndex, capacity, false));
		}
	}

	private static void addJlreqBoundaryShrinkPoints(final List<JlreqShrinkPoint>[] stages,
			final JlreqGlyph prev, final JlreqGlyph current, final boolean punctuationTrim) {
		final net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass pc = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass
				.of(prev.codePoint);
		final net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass cc = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass
				.of(current.codePoint);

		// Boundary compression is on the current glyph's xadvance (negative = compression). The half-em
		// already removed by JLREQ 3.1 consecutive-punctuation compression (pairTrim) must be deducted
		// from stages 4 and 5. Otherwise, the ） in "）。" compresses from half-em to solid, and 。
		// intrudes into ）'s glyph bounds (2026-09-11, user report "（乙36）。").
		final net.zamasoft.pdfg2d.gc.text.GlyphAdvances xa = current.text.xAdvances();
		final double existing = xa == null ? 0 : xa.get(current.glyphIndex);
		double applied = Math.max(0, -existing);

		// Half-em and quarter-em spaces belong to fullwidth (1 em) punctuation glyphs. Proportional punctuation
		// (e.g. "、" at 0.5 em in IPA P Gothic, "【" at 0.5 em in GenEi M Gothic) lacks them, so
		// use the same isWide check as pairTrim to set capacity to 0. Counting them overlaps glyph bounds
		// (2026-09-11: randomized tests with different fonts gave "・（" a −0.25 em advance in IPAPGothic
		// and a 0.2 em overlap for "文【" in GenEi M Gothic).
		final boolean prevWide = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.isWide(
				prev.text.getFontMetrics(), prev.gid, prev.fontSize, prev.text.getFontStyle().getDirection());
		final boolean currentWide = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.isWide(
				current.text.getFontMetrics(), current.gid, current.fontSize, current.text.getFontStyle().getDirection());

		// Stage 5: half-em space before cl-01 and after cl-02/cl-07. Do not compress after cl-06.
		double punctuation = 0;
		if (punctuationTrim) {
			if (cc == net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass.OPENING && currentWide) {
				punctuation += current.fontSize / 2.0;
			}
			if ((pc == net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass.CLOSING
					|| net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.isComma(prev.codePoint)) && prevWide) {
				punctuation += prev.fontSize / 2.0;
			}
			final double consumed = Math.min(punctuation, applied);
			punctuation -= consumed;
			applied -= consumed;
		}

		// Stage 4: compress quarter-em spaces before and after cl-05 to solid.
		double middleDot = 0;
		if (punctuationTrim) {
			if (pc == net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass.MIDDLE_DOT && prevWide) {
				middleDot += prev.fontSize / 4.0;
			}
			if (cc == net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass.MIDDLE_DOT && currentWide) {
				middleDot += current.fontSize / 4.0;
			}
			middleDot = Math.max(0, middleDot - applied);
		}

		// Stage 6: compress text-autospace quarter-em gaps to a minimum eighth-em. Quarter-em gaps after
		// proportional punctuation (AutospaceTracker.gapBefore, 2026-09-14) compress at the same stage.
		final boolean japaneseLatin = isJapaneseLatinBoundary(prev.codePoint, current.codePoint)
				|| !prevWide && net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.western(current.codePoint)
						&& net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.of(prev.codePoint)
								== net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.Kind.PUNCTUATION;
		double autospace = 0;
		if (japaneseLatin && existing > 0) {
			final double ideographSize = net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses
					.ideographFirst(prev.codePoint) ? prev.fontSize : current.fontSize;
			autospace = Math.min(existing, ideographSize / 8.0);
		}
		if (middleDot == 0 && punctuation == 0 && autospace == 0) {
			return;
		}
		// Same pen-to-pen distance as drawText. Do not subtract already applied compression (existing) twice.
		final FontMetrics prevMetrics = prev.text.getFontMetrics();
		final double kerning = prev.text == current.text ? prevMetrics.getKerning(prev.gid, current.gid) : 0;
		final double penDistance = prevMetrics.getAdvance(prev.gid) + prev.text.getLetterSpacing() - kerning + existing;
		final double gap = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.inkGap(
				prevMetrics, prev.gid, prev.fontSize, prev.text.getFontStyle(), current.text.getFontMetrics(),
				current.gid, current.fontSize, current.text.getFontStyle(), penDistance);
		double remaining = Double.isNaN(gap) ? Double.POSITIVE_INFINITY : Math.max(0, gap);
		// Stages sharing a boundary share the budget in their actual consumption order, 4 → 5 → 6.
		middleDot = Math.min(middleDot, remaining);
		remaining = Math.max(0, remaining - middleDot);
		punctuation = Math.min(punctuation, remaining);
		remaining = Math.max(0, remaining - punctuation);
		autospace = Math.min(autospace, remaining);
		addJlreqShrinkPoint(stages[4], current, middleDot);
		addJlreqShrinkPoint(stages[5], current, punctuation);
		addJlreqShrinkPoint(stages[6], current, autospace);
	}

	private void addJlreqLineEndShrinkPoints(final List<JlreqShrinkPoint>[] stages, final JlreqGlyph tail) {
		final net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass cls = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass
				.of(tail.codePoint);
		final boolean wide = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.isWide(
				tail.text.getFontMetrics(), tail.gid, tail.fontSize, tail.text.getFontStyle().getDirection());
		final double advance = tail.text.getFontMetrics().getAdvance(tail.gid);
		final boolean force = this.lineBox.getLineParams().hangingPunctuationForceEnd
				&& cls == net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass.PUNCTUATION;
		if (force) {
			stages[2].add(new JlreqShrinkPoint(null, -1, advance, true));
			return;
		}
		double trim = 0;
		if (!this.autospace.isTrimOff()) {
			trim = net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.endTrim(tail.codePoint,
					wide, tail.fontSize);
			if (trim > 0) {
				final int stage = cls == net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass.MIDDLE_DOT
						? 3 : 2;
				stages[stage].add(new JlreqShrinkPoint(null, -1, trim, true));
			}
		}
		if (wide && this.hangingEnd
				&& cls == net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingClass.PUNCTUATION
				&& advance > trim) {
			// allow-end is extra rescue after exhausting all six JLREQ stages.
			stages[7].add(new JlreqShrinkPoint(null, -1, advance - trim, true));
		}
	}

	private static boolean isJapaneseLatinBoundary(final int prev, final int current) {
		final net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.Kind pk = net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses
				.of(prev);
		final net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.Kind ck = net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses
				.of(current);
		return pk == net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.Kind.IDEOGRAPH && net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.western(current)
				|| ck == net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.Kind.IDEOGRAPH
						&& net.zamasoft.foliojet.layout.text.spacing.TextAutospaceClasses.western(prev);
	}

	/** Unconditional line-end compression for trim-both/auto. */
	private double endTrim(final TextImpl text) {
		if (text.getGlyphCount() <= 0) {
			return 0;
		}
		final int cp = Character.codePointBefore(text.getChars(), text.getCharCount());
		final int gid = text.getGlyphIds()[text.getGlyphCount() - 1];
		final double fontSize = text.getFontStyle().getSize();
		return net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.endTrim(cp,
				net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.isWide(text.getFontMetrics(), gid,
						fontSize, text.getFontStyle().getDirection()),
				fontSize);
	}

	/** Unconditional hanging extent for hanging-punctuation: force-end. */
	private double forceEndHang(final TextImpl text) {
		if (text.getGlyphCount() <= 0) {
			return 0;
		}
		final int cp = Character.codePointBefore(text.getChars(), text.getCharCount());
		final int gid = text.getGlyphIds()[text.getGlyphCount() - 1];
		return net.zamasoft.foliojet.layout.text.spacing.JapaneseSpacingResolver.forceEndHang(cp,
				text.getFontMetrics().getAdvance(gid));
	}

	public void startTextRun(FontStyle fontStyle, FontMetrics fontMetrics) {
		assert this.text == null;
		// assert fontStyle != null;
		this.fontStyle = fontStyle;
		this.fontMetrics = fontMetrics;
	}

	public void glyph(int charOffset, char[] ch, int coff, byte clen, int gid) {
		++this.glyphsTaken;
		// **If the font was not inherited, restore it from the open run**
		// (2026-08-17). When the progress guard abandons an automatic page break,
		// a TextBuilder rebuilt midway can receive characters without receiving startTextRun.
		// These are the same values BlockBuilder.glyph uses when lazily creating TextBuilder,
		// so supplying them here does not change layout.
		// **Do not fail**: let livelock degrade layout and complete conversion
		// (ARCHITECTURE §5.13).
		if (this.fontStyle == null || this.fontMetrics == null) {
			final FontStyle openStyle = this.builder.getOpenRunFontStyle();
			final FontMetrics openMetrics = this.builder.getOpenRunFontMetrics();
			if (openStyle != null && openMetrics != null) {
				this.fontStyle = openStyle;
				this.fontMetrics = openMetrics;
			} else {
				// No restoration source either. Cannot measure the character, so discard it
				// (content in this range has already been lost by abandoning the livelock).
				return;
			}
		}
		// if (this.breakWord && this.unitAdvance > 0) {
		// if (this.firstUnit) {
		// this.locateLine();
		// this.firstUnit = false;
		// }
		// this.flush();
		// }
		// Japanese spacing: adjust the boundary with the preceding cluster: autospace gap
		// (positive) and punctuation compression (negative, same run only, as in the original font-layer kern).
		final double fontSize = this.fontStyle == null ? 0 : this.fontStyle.getSize();
		double autospaceGap = this.autospace.gapBefore(ch, coff, fontSize);
		double punctuationTrim = this.autospace.trimBefore(ch, coff, gid, this.text, this.fontMetrics, fontSize,
				this.fontStyle);
		if (!this.measuringLine && this.breakWord != AbstractTextParams.WORD_WRAP_NORMAL && this.unitAdvance > 0) {
			if (this.firstUnit) {
				this.locateLine();
				this.firstUnit = false;
			}
			// Predict wrapping (formula defined by GlyphMeasureStep; preserve the existing addition order).
			double lineAxis = this.unitAdvance + this.letterSpacing + autospaceGap - punctuationTrim;
			if (this.text == null) {
				lineAxis += this.fontMetrics.getAdvance(gid);
			} else {
				lineAxis += this.text.glyphAdvance(gid);
			}
			final double maxLineAxis = this.maxLineSize - this.textIndent;
			if (LayoutUtils.compare(lineAxis, maxLineAxis) > 0) {
				this.flush();
				// If flush actually split the line, the tracker has already reset;
				// apply no adjustment to a pair across lines (recompute).
				autospaceGap = this.autospace.gapBefore(ch, coff, fontSize);
				punctuationTrim = this.autospace.trimBefore(ch, coff, gid, this.text, this.fontMetrics, fontSize,
						this.fontStyle);
			}
		}

		if (this.text == null) {
			assert this.fontStyle != null;
			assert this.fontMetrics != null;
			this.text = new TextImpl(charOffset, this.fontStyle, this.fontMetrics);
			this.text.setLetterSpacing(this.letterSpacing);
			this.textBuffer.add(this.text);
			if (this.breakWord != AbstractTextParams.WORD_WRAP_NORMAL) {
				this.breakableTexts.add(this.text);
			}
		}

		// Use the sole definition of the CSS width formula (GlyphMeasureStep). Add to line accounting
		// in the existing two steps, baseAndSpacing → adjustment, preserving floating-point order.
		final net.zamasoft.foliojet.layout.text.GlyphMeasureStep step = new net.zamasoft.foliojet.layout.text.GlyphMeasureStep(
				this.text.appendGlyph(ch, coff, clen, gid), this.letterSpacing, autospaceGap, punctuationTrim);
		final double advance = step.baseAndSpacing();
		this.unitAdvance += advance;
		this.lineAxis += advance;
		final double adjustment = step.adjustment();
		if (adjustment != 0) {
			// Embed in the current glyph's xadvance (= space before that glyph, same convention as CIDKeyedFont/
			// ruby distribute) and add to line accounting.
			this.text.addXAdvance(this.text.getGlyphCount() - 1, adjustment);
			this.unitAdvance += adjustment;
			this.lineAxis += adjustment;
			if (this.text.getGlyphCount() == 1) {
				// The pair adjustment with the run before (another font or a zero-width inline boundary): undone if
				// the line breaks between the two runs (see drawLine).
				this.runLeadAdjustments.put(this.text, adjustment);
			}
		}
		this.autospace.glyphAdded(this.text, fontSize, ch, coff, clen, gid);
		this.lastSpaceAdvance = 0;
		this.lineHead = false;

		if (LayoutUtils.compare(this.text.getAscent() + this.text.getDescent(), this.maxPageSize) > 0) {
			// Force wrapping when the line-height limit is exceeded.
			this.maxLineSize = 0;
		}

		if (this.text.getGlyphCount() > 10000) {
			// Prevent excessively long runs.
			this.endTextRun();
			this.startTextRun(this.fontStyle, this.fontMetrics);
		}
	}

	public void endTextRun() {
		if (this.text == null) {
			// Nothing is open: the run-size cap in glyph() closed the text with what was the run's last glyph (an
			// unbroken token of exactly 10001 glyphs, or a multiple of it), so no glyph opened another text before
			// the shaper ended the run.
			return;
		}
		assert this.text.getGlyphCount() > 0;
		this.text.pack();
		this.text = null;
	}

	public void control(TextControl quad) {
		assert this.text == null;
		// text-autospace: controls (spaces, line breaks, replaced elements, etc.) sever pairs
		// (no autospace for pairs with explicit whitespace). Zero-width inline starts/ends, however,
		// are merely boundaries and preserve pairs (Japanese/Latin boundaries across spans also receive
		// autospace, as specified).
		if (!(quad instanceof InlineQuad inlineQuad
				&& (inlineQuad.getType() == InlineQuad.INLINE_START
						|| inlineQuad.getType() == InlineQuad.INLINE_END)
				&& inlineQuad.getAdvance() == 0)) {
			this.autospace.reset();
		}
		if (quad instanceof Control) {
			// Control code.
			Control control = (Control) quad;
			switch (control.getControlChar()) {
			case SoftHyphen.CHAR:
				break;

			case '\n':
				// Line-break character.
				this.toLineFeed = true;
				break;

			case '\t':
				// Tab character. Width uses tab-size (css-text-3, 2026-08-29): a multiplier scales
				// the current font's single-space advance; a length is used directly.
				// Tab stops are integer multiples of tab width from line start (fixed at 24 pt until 2026-08-29).
				Tab tab = (Tab) control;
				tab.advance = tabAdvance(this.currentTextParams(), this.lineAxis);
				// The spaces before it are not at the end of the line (2026-10-11)
				this.lastSpaceAdvance = 0;
				break;

			case '\u0020':
				// Space.
				if (!this.collapseSpaces) {
					// A preserved space: the collapsible ones before it are not at the end of the line
					// (2026-10-11; a padded inline start no longer resets this)
					this.lastSpaceAdvance = 0;
					break;
				}
				WhiteSpace whiteSpace = (WhiteSpace) control;
				if (this.lineHead) {
					// Collapse leading space.
					quad = this.collapsed(whiteSpace);
				} else {
					// Collapse trailing space.
					this.lastSpaceAdvance = whiteSpace.getAdvance();
					this.collapsibleSpaces.add(whiteSpace);
				}
				break;

			default:
				throw new IllegalStateException();
			}
		} else if (quad instanceof net.zamasoft.foliojet.layout.text.LeaderQuad) {
			// leader(): participate in line-break decisions at minimum width (one pattern period).
			// Allocate widths at the start of drawLine.
			this.lineHead = false;
		} else {
			AbstractTextParams params;
			if (this.textParamStack == null || this.textParamStack.isEmpty()) {
				params = this.lineBox.getTextParams();
			} else {
				final InlineBox box = (InlineBox) this.textParamStack.get(this.textParamStack.size() - 1);
				params = box.getTextParams();
			}

			final InlineQuad inlineQuad = (InlineQuad) quad;
			switch (inlineQuad.getType()) {
			case InlineQuad.INLINE_START: {
				final InlineStartQuad inlineStartQuad = (InlineStartQuad) inlineQuad;
				if (!this.measuringLine && this.breakWord != AbstractTextParams.WORD_WRAP_NORMAL && this.unitAdvance > 0
						&& quad.getAdvance() > 0) {
					// A word breaks before an inline whose opening frame does not fit after it, as before a character
					// (2026-12-12, a review of the fix): MM with the border of the i after it ran past the item. The
					// line's width first, as for a character: it was 0 before the first line was placed, and an
					// opening border of 1pt after the first M broke the line there.
					if (this.firstUnit) {
						this.locateLine();
						this.firstUnit = false;
					}
					if (LayoutUtils.compare(this.unitAdvance + quad.getAdvance(), this.maxLineSize - this.textIndent) > 0) {
						this.flush();
					}
				}
				if (this.breakWord != AbstractTextParams.WORD_WRAP_NORMAL && quad.getAdvance() > 0) {
					this.breakableFrames.add(inlineStartQuad);
				}
				params = inlineStartQuad.box.getTextParams();
				this.changeTextState(params);
				if (this.textParamStack == null) {
					this.textParamStack = new ArrayList<InlineBox>();
				}
				assert this.textParamStack.isEmpty() || ((IBox) this.textParamStack.get(this.textParamStack.size() - 1))
						.getParams().element != params.element : params.element;
				this.textParamStack.add(inlineStartQuad.box);
				this.openEndAdvances.add(endAdvance(inlineStartQuad.box));
				// A frame (padding, border, margin) keeps the spaces before it collapsible at the end of the line, as in
				// Chrome (collapseFramedTrailingSpaces, 2026-10-11): lastSpaceAdvance stays
			}
				break;

			case InlineQuad.INLINE_END: {
				final InlineEndQuad inlineEndQuad = (InlineEndQuad) inlineQuad;
				// **INLINE_END can arrive without a start** (2026-08-17).
				// When the progress guard abandons an automatic page break, content is placed
				// with overflow in place, and a builder rebuilt midway may receive only the end
				// without seeing the matching INLINE_START. The guard's contract
				// (ARCHITECTURE §5.13) is to <b>degrade without failing conversion</b>,
				// so do not fail here. Observed: the w3c-jlreq glossary table
				// caused the entire conversion to fail with NullPointerException.
				if (this.textParamStack != null && !this.textParamStack.isEmpty()) {
					this.textParamStack.remove(this.textParamStack.size() - 1);
					// The closing frame as it was when the inline opened (2026-12-12): the end quad measures the box,
					// which loses its end side at the first line the inline breaks, and a word in a framed inline
					// broken twice took no room for its closing border on its last line (a review of the fix). The
					// line draws it from the continued box (endInline).
					inlineEndQuad.advance = this.openEndAdvances.remove(this.openEndAdvances.size() - 1);
				}
				if (this.textParamStack == null || this.textParamStack.isEmpty()) {
					params = this.lineBox.getTextParams();
				} else {
					final InlineBox box = (InlineBox) this.textParamStack.get(this.textParamStack.size() - 1);
					params = box.getTextParams();
				}

				this.changeTextState(params);
				// As at an inline start, the spaces before stay collapsible at the end of the line (2026-10-11)
			}
				break;

			case InlineQuad.INLINE_REPLACED:
			case InlineQuad.INLINE_BLOCK:
				final double lineHeight = inlineQuad.getBox().getPageExtent(params.flow);
				if (LayoutUtils.compare(lineHeight, this.maxPageSize) > 0) {
					// Force wrapping when the line-height limit is exceeded.
					this.maxLineSize = 0;
				}
				if (!isOutsideMarker(quad)) {
					// An outside marker takes no room: the spaces after it still lead the line (2026-10-30)
					this.lineHead = false;
				}
				// The spaces before it are not at the end of the line (2026-10-11)
				this.lastSpaceAdvance = 0;
				break;

			case InlineQuad.INLINE_ABSOLUTE:
				break;

			default:
				throw new IllegalStateException();
			}
		}
		this.unitAdvance += quad.getAdvance();
		this.lineAxis += quad.getAdvance();
		this.textBuffer.add(quad);
	}

	/**
	 * Returns true when a line break occurs.
	 *
	 * @return
	 */
	public boolean flush() {
		if (this.totalFitPlan != null) {
			// During optimized replay (text-wrap-style: pretty), break lines only at flushes selected by K-P.
			return this.plannedFlush();
		}
		if (this.keptBreaks != null && this.keptFlush()) {
			return true;
		}
		this.unitAdvance = 0;
		if (this.textBuffer.isEmpty()) {
			return false;
		}
		if (this.lineAxis > 0) {
			if (this.firstUnit) {
				this.locateLine();
				this.firstUnit = false;
			}
			if (LayoutUtils.compare(this.lineAxis - this.lastSpaceAdvance, this.maxLineSize - this.textIndent) > 0) {
				// A line that runs past the line end gives the kept breaks up: greedy layout from its last opportunity,
				// on the next page too (codex 2026-12-16)
				if (this.keptBreaks != null) {
					this.keptBreaks = null;
					this.textBlockBox.setPlannedBreaks(null, 0, Double.NaN);
				}
				final BreakOpportunity better = this.betterOpportunity(this.maxLineSize - this.textIndent);
				if (better != null) {
					this.opportunity = better;
				}
			}
			if (this.opportunity.elementCount() > 0) {
				double lineAxis = this.lineAxis - this.lastSpaceAdvance;
				double maxLineAxis = this.maxLineSize - this.textIndent;
				if (LayoutUtils.compare(lineAxis, maxLineAxis) > 0) {
					// JLREQ 3.8.3: if the current candidate fits after compression in priority order,
					// keep the whole buffer on this line. Otherwise, leave it unchanged and use the existing candidate.
					// A buffer ending at a soft hyphen breaks there with the hyphen drawn, so the compression makes room
					// for it too (2026-12-01): the hyphen ran past the line end by its width, cut off by the page
					// area's clip in arXiv's paragraphs ("di / mensional").
					double overflow = lineAxis - maxLineAxis;
					if (this.textBuffer.get(this.textBuffer.size() - 1) instanceof SoftHyphen softHyphen) {
						overflow += softHyphen.getText().getAdvance();
					}
					if (this.tryJlreqLineShrink(overflow)) {
						this.opportunity = this.captureOpportunity();
					}
					// Wrapping within a text block.
					final boolean ret = this.newLine(false);
					return ret;
				}
			}
		}
		if (this.toLineFeed) {
			// Line-break character.
			final boolean ret = this.newLine(true);
			this.toLineFeed = false;
			return ret;
		}
		if (!this.firstUnit && this.textBuffer.get(this.textBuffer.size() - 1) instanceof SoftHyphen) {
			// Allow a soft-hyphen break only if materializing the hyphen does not overflow the line.
			// However, allow it if the preceding portion alone already overflows (no other break point).
			final SoftHyphen softHyphen = (SoftHyphen) this.textBuffer.get(this.textBuffer.size() - 1);
			final double lineAxis = this.lineAxis - this.lastSpaceAdvance;
			final double maxLineAxis = this.maxLineSize - this.textIndent;
			if (LayoutUtils.compare(lineAxis, maxLineAxis) <= 0
					&& LayoutUtils.compare(lineAxis + softHyphen.getText().getAdvance(), maxLineAxis) > 0) {
				return false;
			}
		}
		//if (this.wrap) {
		if (!this.bufferHoldsOnlyOutsideMarker()) {
			this.opportunity = this.captureOpportunity();
		}
		//}
		return false;
	}

	/**
	 * Whether the buffer holds an outside list marker and nothing that takes room on the line besides inline starts,
	 * inline ends and collapsed spaces. The marker sits outside the line, so a break after it is no break at all: a
	 * list item's first image, inline block or long word wider than the line went to a second line, leaving the
	 * marker alone on an empty first line (fit seed 47551580, 2026-10-30). Chrome breaks nowhere there. An inside
	 * marker takes room and keeps its break.
	 */
	private boolean bufferHoldsOnlyOutsideMarker() {
		boolean marker = false;
		for (final Element e : this.textBuffer) {
			if (isOutsideMarker(e)) {
				marker = true;
			} else if (!(e instanceof InlineStartQuad || e instanceof InlineEndQuad || e instanceof WhiteSpace)
					|| e.getAdvance() != 0) {
				return false;
			}
		}
		return marker;
	}

	private static boolean isOutsideMarker(final Element e) {
		return e instanceof InlineQuad quad && quad.getType() == InlineQuad.INLINE_BLOCK
				&& quad.getBox() instanceof net.zamasoft.foliojet.layout.box.impl.OutsideMarkerBox;
	}

	/**
	 * Flushes according to the K-P selected plan (only when {@link #totalFitPlan} is non-null). K-P has already
	 * checked overflow and soft-hyphen fit, so skip those checks and finalize the whole buffer as one line at a
	 * selected flush (consume-once prevents another break on reentry through {@code while(flush())}). The existing
	 * {@link #newLine} family handles physical generation: turning the buffer, already processed for kinsoku
	 * (line-breaking rules), into a line, materializing hyphens, regenerating inlines, and justification.
	 */
	private boolean plannedFlush() {
		this.unitAdvance = 0;
		if (this.textBuffer.isEmpty()) {
			return false;
		}
		if (!this.totalFitPlan.takeBreakAtCursor()) {
			return false;
		}
		if (this.toLineFeed) {
			// Treat an explicit line break (forced breakpoint) as a last line, as in legacy.
			final boolean ret = this.newLine(true);
			this.toLineFeed = false;
			return ret;
		}
		this.opportunity = this.captureOpportunity();
		return this.newLine(false);
	}

	/**
	 * Breaks the line at a kept break of a paragraph laid out again ({@link #keepBreaks}): {@link TotalFitSession}
	 * chooses the first flush after the last glyph of a line, as this does. Any other flush, a forced break included,
	 * takes the greedy path, which gives the kept breaks up when a line runs past the line end (a float on the new
	 * page, glyphs that do not come back as they went).
	 *
	 * @return true when the line is broken here
	 */
	private boolean keptFlush() {
		if (this.textBuffer.isEmpty() || this.toLineFeed || this.glyphsTaken == this.keptBreakTaken
				|| java.util.Arrays.binarySearch(this.keptBreaks, this.glyphsTaken) < 0) {
			return false;
		}
		if (this.lineAxis > 0) {
			if (this.firstUnit) {
				this.locateLine();
				this.firstUnit = false;
			}
			double lineAxis = this.lineAxis - this.lastSpaceAdvance;
			if (this.textBuffer.get(this.textBuffer.size() - 1) instanceof SoftHyphen softHyphen) {
				// with the hyphen drawn at the line end, as greedy layout counts it (codex 2026-12-16)
				lineAxis += softHyphen.getText().getAdvance();
			}
			if (LayoutUtils.compare(lineAxis, this.maxLineSize - this.textIndent) > 0) {
				// Greedy layout breaks it (compressed, or at its last opportunity) and gives the kept breaks up
				return false;
			}
		}
		this.unitAdvance = 0;
		this.keptBreakTaken = this.glyphsTaken;
		this.opportunity = this.captureOpportunity();
		return this.newLine(false);
	}

	/**
	 * Breaks the lines of this block, the rest of a paragraph that a page break split, after the given counts of glyphs
	 * from the start of the paragraph, where its balanced or pretty layout broke them ({@link TotalFitSession}), the
	 * glyphs before this block being {@code before}; and passes them on to the rest of this block in its turn.
	 */
	void keepBreaks(final int[] breaks, final int before, final double lineSize) {
		this.keptBreaks = breaks;
		this.glyphsTaken = before;
		// The break before this block was taken on the page before: a soft hyphen or a space the block begins with
		// takes no line of its own (codex 2026-12-16, a line of only a hyphen after "&shy;&shy;")
		this.keptBreakTaken = before;
		this.textBlockBox.setPlannedBreaks(breaks, before, lineSize);
	}

	void finish(final boolean fragmentBreak) {
		// End of the text block.
		// assert this.textParamStack == null || this.textParamStack.isEmpty();
		// fragmentBreak=true means the caller has confirmed that the type area is full
		// and text continues in a later fragment, not that the body text has ended.
		if (!this.drawLine(true, fragmentBreak)) {
			// A TextBuilder that only discarded unmatched INLINE_END for recovery
			// may finish without any lines.
			if (fragmentBreak) {
				this.builder.previewBidiParagraph(this.textBlockBox.getBlockParams());
			} else {
				this.builder.resolveBidiParagraph(this.textBlockBox.getBlockParams());
			}
			return;
		}
		this.growToLentExtents(this.lineBox);
		this.lineBox.align(this.textIndent, this.minLineAxis, this.maxLineSize, true);
		// Apply text-overflow to the block's final line too (a nowrap line passes only here).
		this.applyTextOverflow(this.lineBox);
		this.addLine(this.lineBox);
		if (fragmentBreak) {
			this.builder.previewBidiParagraph(this.textBlockBox.getBlockParams());
		} else {
			this.builder.resolveBidiParagraph(this.textBlockBox.getBlockParams());
		}
	}
}
