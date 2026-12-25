package net.zamasoft.foliojet.layout.box.impl;

import net.zamasoft.foliojet.layout.box.TextShapeSink;
import net.zamasoft.foliojet.layout.fragment.LineCutter;
import net.zamasoft.foliojet.layout.fragment.SplitResult;

import net.zamasoft.foliojet.layout.box.content.BreakToken;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.List;

import java.util.Deque;

import net.zamasoft.foliojet.css.impl.lang.CSSJTextUnitizer;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.AbstractBox;
import net.zamasoft.foliojet.layout.box.AbstractLineBox;
import net.zamasoft.foliojet.layout.box.AbstractTextBox;
import net.zamasoft.foliojet.layout.box.DrawStep;
import net.zamasoft.foliojet.layout.box.FinishLayoutStep;
import net.zamasoft.foliojet.layout.box.GetTextStep;
import net.zamasoft.foliojet.layout.box.TextShapeStep;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IFlowBox;
import net.zamasoft.foliojet.layout.box.IFramedBox;
import net.zamasoft.foliojet.layout.box.IPageBreakableBox;
import net.zamasoft.foliojet.layout.box.content.BreakMode;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.FirstLineParams;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.Pos;
import net.zamasoft.foliojet.layout.box.params.TextBlockPos;
import net.zamasoft.foliojet.layout.builder.impl.BlockBuilder;
import net.zamasoft.foliojet.layout.builder.impl.BuilderGlyphHandler;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.visitor.Visitor;
import net.zamasoft.pdfg2d.gc.text.FilterGlyphHandler;
import net.zamasoft.pdfg2d.gc.text.layout.control.Control;

/**
 * A box that can contain only text.
 * 
 * @author MIYABE Tatsuhiko
 * @version $Id: TextBlockBox.java 1631 2022-05-15 05:43:49Z miyabe $
 */
public class TextBlockBox extends AbstractBox implements IPageBreakableBox, IFlowBox {
	/**
	 * Outlines the box's outer edges with a light purple border.
	 */

	/**
	 * A placed line.
	 * 
	 * @author MIYABE Tatsuhiko
	 * @version $Id: TextBlockBox.java 1631 2022-05-15 05:43:49Z miyabe $
	 */
	protected static class Line {
		public final AbstractLineBox box;
		public final double pageAxis;

		public Line(AbstractLineBox line, double pageAxis) {
			this.box = line;
			this.pageAxis = pageAxis;
		}

		public double getPageEnd() {
			return this.pageAxis + this.box.getAscent() + this.box.getDescent();
		}

		public String toString() {
			return this.box.toString();
		}
	}

	protected final BlockParams params;

	/**
	 * List of lines in the text block.
	 */
	protected final List<Line> lines = new ArrayList<Line>();

	protected double lineSize = 0;

	/**
	 * Continuation state of this text block.
	 */
	protected final BreakToken breakToken;

	public TextBlockBox(final BlockParams params, final BreakToken breakToken) {
		this.params = params;
		this.breakToken = breakToken;
	}

	/**
	 * The glyphs from the start of the paragraph after which a balanced or pretty layout broke its lines, in ascending
	 * order, the glyphs of the paragraph before this block, and the line size the lines were broken at (2026-12-16):
	 * the rest of the paragraph that a page break splits off keeps them on the next page ({@link #restyle}). Null when
	 * the lines were broken greedily.
	 */
	private int[] plannedBreaks = null;

	private int plannedBefore = 0;

	private double plannedLineSize = Double.NaN;

	/** @see #plannedBreaks */
	public final void setPlannedBreaks(final int[] breaks, final int before, final double lineSize) {
		this.plannedBreaks = breaks;
		this.plannedBefore = before;
		this.plannedLineSize = lineSize;
	}

	public final BoxType getType() {
		return BoxType.TEXT_BLOCK;
	}

	public final Params getParams() {
		return this.params;
	}

	public final BlockParams getBlockParams() {
		return this.params;
	}

	public final Pos getPos() {
		return TextBlockPos.POS;
	}

	public final double getFirstAscent() {
		double ascent = 0;
		if (this.lines != null && !this.lines.isEmpty()) {
			Line line = (Line) this.lines.get(0);
			ascent += line.box.getAscent();
		}
		return ascent;
	}

	public final double getLastDescent() {
		double descent = 0;
		if (this.lines != null && !this.lines.isEmpty()) {
			final Line line = (Line) this.lines.get(this.lines.size() - 1);
			descent += line.box.getDescent();
		}
		return descent;
	}

	/** Where the first line ends, or infinity if there is none. */
	public final double firstLineEnd() {
		return this.lines.isEmpty() ? Double.POSITIVE_INFINITY : this.lines.get(0).getPageEnd();
	}

	public final double getLineSize() {
		return this.lineSize;
	}

	public final double getPageSize() {
		// A split-remainder carrier, or a block that discarded only an unmatched INLINE_END
		// during recovery, has no lines yet or no longer has them. Its geometric size is 0;
		// leave the conservative painting check to PAINTS_UNKNOWN in paintedPageExtent().
		if (this.lines.isEmpty()) {
			return 0;
		}
		Line line = (Line) this.lines.get(this.lines.size() - 1);
		return line.getPageEnd();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * <b>A text block with no lines is "unmeasurable"</b>: the tail fragment of a split paragraph is
	 * waiting for content not yet replayed from source, so it must not be declared to paint nothing.
	 * Doing so makes blank-page suppression wrongly conclude that the entire fragment can be discarded,
	 * <b>losing content</b>. Returns {@link net.zamasoft.foliojet.layout.util.LayoutUtils#PAINTS_UNKNOWN}
	 * to always choose the conservative result (= there is content to paint). {@link #getPageSize()},
	 * which returns the geometric size, returns 0 when empty; painting presence is handled separately.
	 * </p>
	 *
	 * <p>
	 * <b>A text block whose lines all hold nothing paints nothing</b>, wherever its lines sit (2026-10-11): lines of no
	 * extent and no ellipsis holding only inline boxes that paint no frame (in no fragment: a fragment's cut edges come
	 * back for drawing), carry no id or link, and hold nothing themselves. The end of an inline element
	 * left on a line of its own goes down past a float, and the block reached that far: when the float was a continuation
	 * that kept the rest of its definite size (4c3a010e, taken out on 2026-10-11), a page holding only the two answered
	 * that it paints, and stayed as a blank page (sweep seed 11846535). Such a line at the start answered 0 already. Any
	 * other line keeps the answer where the last line ends. A collapsed white space (no advance) holds nothing either
	 * (2026-10-18): the white space after a float that ends an anonymous block went down past the continuation of the
	 * float alone on the last page, and kept that page as a blank one (sweep seed 25836309, triage §75).
	 * </p>
	 */
	@Override
	public double paintedPageExtent(final net.zamasoft.foliojet.layout.box.params.WritingMode flow) {
		if (this.lines.isEmpty()) {
			return LayoutUtils.PAINTS_UNKNOWN;
		}
		if (flow.isVertical() == this.params.flow.isVertical() && this.linesHoldNothing()) {
			return 0;
		}
		return this.getPageExtent(flow);
	}

	/** Check just the line that triggered a flush, without rescanning a long hidden paragraph. */
	public boolean lastLinePaintsVisibly() {
		return !this.lines.isEmpty() && paintsVisibly(this.lines.get(this.lines.size() - 1).box);
	}

	/** Visible overflow of lines already placed, measured from the start of this text block. */
	public boolean hasVisibleLineAfter(final double limit) {
		for (final Line line : this.lines) {
			if (LayoutUtils.compare(line.getPageEnd(), limit) > 0 && paintsVisibly(line.box)) {
				return true;
			}
		}
		return false;
	}

	private static boolean paintsVisibly(final AbstractLineBox line) {
		// An atomic inline moves as a whole with the line. Walk its placed children too:
		// visibility can be restored inside a hidden box, even across a block boundary.
		final Deque<IBox> pending = new java.util.ArrayDeque<>();
		pending.push(line);
		while (!pending.isEmpty()) {
			final IBox current = pending.pop();
			if (current instanceof InlineBox inline && inline.getInlineParams().subtreeOpacityZero
					|| current.getParams() instanceof BlockParams block && block.subtreeOpacityZero) {
				continue;
			}
			if (current instanceof AbstractTextBox box) {
				final boolean visible = box.getTextParams().opacity != 0;
				if (visible && (box instanceof AbstractLineBox row && row.getEllipsis() != null
						|| box instanceof InlineBox inline && inline.getFrame().isVisible()
						|| box.getTextParams() instanceof FirstLineParams first && first.background.isVisible())) {
					return true;
				}
				for (final Object content : box.getLogicalContents()) {
					if (content instanceof AbstractTextBox.Inline inline) {
						pending.push(inline.box);
					} else if (content instanceof IBox positioned) {
						pending.push(positioned);
					} else if (visible && (!(content instanceof Control control) || control.getAdvance() != 0)) {
						return true;
					}
				}
			} else if (!(current instanceof TextBlockBox) && current.getParams().opacity != 0) {
				// Keep the conservative rule for visible atomic and positioned boxes.
				return true;
			} else {
				current.forEachAssignmentChild(pending::push);
			}
		}
		return false;
	}

	private boolean linesHoldNothing() {
		for (int i = 0; i < this.lines.size(); ++i) {
			final AbstractLineBox line = ((Line) this.lines.get(i)).box;
			if (line.getAscent() + line.getDescent() > 0 || line.getEllipsis() != null || !holdsNothing(line)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether a line has no height and holds only collapsed white space. Unlike {@link #holdsNothing}, an empty inline
	 * box counts as something here: a footnote call or a running element's assignment can rest on it.
	 */
	private static boolean isCollapsedSpaceLine(final AbstractLineBox line) {
		if (line.getAscent() + line.getDescent() > 0 || line.getEllipsis() != null) {
			return false;
		}
		for (final Object content : line.getLogicalContents()) {
			if (!(content instanceof net.zamasoft.pdfg2d.gc.text.layout.control.WhiteSpace space)
					|| space.getAdvance() != 0) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether a text box holds only collapsed white space and inline boxes that paint no frame, mark nothing and hold
	 * nothing themselves.
	 */
	private static boolean holdsNothing(final net.zamasoft.foliojet.layout.box.AbstractTextBox box) {
		for (final Object content : box.getLogicalContents()) {
			// Exactly 0, not LayoutUtils.compare: many spaces of a small advance add up to a decorated run
			if (content instanceof net.zamasoft.pdfg2d.gc.text.layout.control.WhiteSpace space
					&& space.getAdvance() == 0) {
				continue;
			}
			if (!(content instanceof net.zamasoft.foliojet.layout.box.AbstractTextBox.Inline inline)
					|| !(inline.box instanceof InlineBox inlineBox) || inlineBox.getFrame().isVisible()
					|| inlineBox.getInlineParams().frame.isVisible() || marksSomething(inlineBox)
					|| !holdsNothing(inlineBox)) {
				return false;
			}
		}
		return true;
	}

	/** Whether the element of an inline box has an id (a destination) or an href (a link annotation). */
	private static boolean marksSomething(final InlineBox box) {
		final net.zamasoft.foliojet.css.StructureElement element = box.getParams().element;
		if (element == null) {
			return false;
		}
		if (element.id() != null) {
			return true;
		}
		final org.xml.sax.Attributes atts = element.atts();
		if (atts != null) {
			if (net.zamasoft.foliojet.xml.vocab.CSSJML.ANCHOR_ATTR.getValue(atts) != null) {
				// <a name>, a destination too (see CSSJML.ANCHOR_ATTR)
				return true;
			}
			for (int i = 0; i < atts.getLength(); ++i) {
				if ("href".equals(atts.getLocalName(i))) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Text is painted <b>only within lines</b>. If the page-direction height occupied by lines is 0,
	 * there is nowhere to place glyph bounds (ink) or underlines, so nothing is painted
	 * ({@link #getPageSize()} is the end of the last line, i.e., the sum of all line heights).
	 * </p>
	 *
	 * <p>
	 * <b>With no lines, this also answers "paints"</b>, because {@link #paintedPageExtent} returns
	 * {@link LayoutUtils#PAINTS_UNKNOWN}. The tail fragment of a split paragraph is a container that
	 * will receive content through source replay; discarding it as empty <b>loses content</b>
	 * (see that method's Javadoc).
	 * </p>
	 *
	 * <p>
	 * <b>A line holding an absolutely positioned box paints</b>, as {@code FlowContainer.paintsAnything} answers for
	 * one in a block (2026-10-26): the box paints wherever its offsets put it, while the line takes no room. An
	 * inline-level one alone on the last page left that page painting nothing, and the page was dropped with the box
	 * and its content (sweep WILD seed 42500063).
	 * </p>
	 */
	@Override
	public boolean paintsAnything() {
		if (LayoutUtils.compare(this.paintedPageExtent(this.params.flow), 0) > 0) {
			return true;
		}
		for (int i = 0; i < this.lines.size(); ++i) {
			if (holdsAbsolute(((Line) this.lines.get(i)).box)) {
				return true;
			}
		}
		return false;
	}

	/** Whether a text box holds an absolutely positioned box, directly or in an inline box. */
	private static boolean holdsAbsolute(final net.zamasoft.foliojet.layout.box.AbstractTextBox box) {
		for (final Object content : box.getLogicalContents()) {
			if (content instanceof net.zamasoft.foliojet.layout.box.IAbsoluteBox
					|| content instanceof net.zamasoft.foliojet.layout.box.AbstractTextBox.Inline inline
							&& inline.box instanceof net.zamasoft.foliojet.layout.box.AbstractTextBox inner
							&& holdsAbsolute(inner)) {
				return true;
			}
		}
		return false;
	}

	public final double getWidth() {
		if (this.params.flow.isVertical()) {
			// Vertical writing
			return this.getPageSize();
		} else {
			// Horizontal writing
			return this.lineSize;
		}
	}

	public final double getHeight() {
		if (this.params.flow.isVertical()) {
			// Vertical writing
			return this.lineSize;
		} else {
			// Horizontal writing
			return this.getPageSize();
		}
	}

	public final double getInnerWidth() {
		return this.getWidth();
	}

	public final double getInnerHeight() {
		return this.getHeight();
	}

	/**
	 * Enumerates line boxes (read-only; exposed for footnote-call traversal).
	 *
	 * @param action operation to apply to each line
	 */
	public final void forEachLine(final java.util.function.Consumer<net.zamasoft.foliojet.layout.box.AbstractLineBox> action) {
		for (int i = 0; i < this.lines.size(); ++i) {
			action.accept(this.lines.get(i).box);
		}
	}

	public final void addLine(AbstractLineBox lineBox, double pageAxis) {
		// Adding a line may change the answer to "has content" (see the note in FlowContainer).
		if (this.getContentParent() != null) {
			this.getContentParent().invalidateNonDecorationContent();
		}
		assert !LayoutUtils.isNone(pageAxis);
		this.lines.add(new Line(lineBox, pageAxis));
		// This extension has little meaning outside IE compatibility mode.
		// (Exclude line-end compression/hanging from logical width, i.e., use the effective width.)
		this.lineSize = Math.max(lineBox.getLineSize() - lineBox.getEndHangAdvance(), this.lineSize);
	}

	/**
	 * Whether this block contains only an outside marker emitted separately just before a table.
	 */
	public final boolean overlaysFollowingBlock() {
		return this.lines.size() == 1 && this.lines.get(0).box.containsOnlyOverlayOutsideMarker();
	}

	public final void finishLayoutSelf(IFramedBox containerBox) {
	}

	public final void pushFinishLayoutChildren(final IFramedBox containerBox, final Deque<FinishLayoutStep> worklist) {
		// Push in reverse order (last line first) to preserve the original traversal order (first line first).
		for (int i = this.lines.size() - 1; i >= 0; --i) {
			Line line = (Line) this.lines.get(i);
			worklist.push(IBox.step(line.box, containerBox));
		}
	}

	public final void pushGetTextSteps(StringBuilder textBuff, Deque<GetTextStep> worklist) {
		// Push in reverse order (last line first) to preserve the original traversal order (first line first).
		for (int i = this.lines.size() - 1; i >= 0; --i) {
			Line line = (Line) this.lines.get(i);
			worklist.push(IBox.getTextStep(line.box, textBuff));
		}
	}

	/**
	 * Returns the physical bottom edge of the sole line when no progress is possible at line boundaries
	 * (= no line-splitting cut point exists). Returns {@link LayoutUtils#NONE} if progress is possible
	 * (added 2026-07-25, rescue splitting).
	 *
	 * <p>
	 * Rescue splitting of an oversized line checks this value <b>before calling</b>
	 * {@link #split(double, byte)}. At the fragment start ({@code FLAGS_FIRST}), {@link LineCutter}
	 * <b>unconditionally</b> returns {@code KEEP} if there is effectively only one line, so it is drawn
	 * with overflow even when capacity is exceeded. Thus, the cut result cannot distinguish this lack
	 * of progress. Huge fonts, tall inline blocks, inline tables, ruby units, and inline replaced elements
	 * all converge here as one tall line (without separate branches).
	 * </p>
	 *
	 * <p>
	 * <b>Do not apply rescue splitting when there are multiple lines</b>. Line splitting actually makes
	 * progress (keeping the first line and sending the rest to the next fragment), so this is not a
	 * no-progress point. Geometrically cutting the entire paragraph here clearly degrades output:
	 * every page shows a band of every line (observed with {@code files/unittest/2010-LIMIT/line.html}).
	 * A paragraph whose first line alone is extremely tall still overflows as before.
	 * </p>
	 *
	 * <p>
	 * Trailing lines of collapsed white space do not count (2026-11-01, fit sweep seed 53252716). The white space after
	 * an inline-block wider than its line falls on a line of its own below the box; taken for a second line, it kept the
	 * box from rescue and everything past the page was lost.
	 * </p>
	 *
	 * <p>
	 * A first line that holds an inline block counts as unbreakable even with lines after it (2026-11-30, real-site
	 * test §22: a WordPress theme lays the whole article out as an {@code inline-block} followed by an
	 * {@code inline-block} footer). Kept whole, its part past the page was lost: 9 of 12 pages of the article. That
	 * line is block content set in a line, not oversized glyphs, so rescue cuts it as it cuts the same box alone; the
	 * lines after it follow in the rescued fragments. Lines of glyphs alone keep the rule above.
	 * </p>
	 *
	 * @return the bottom edge of the sole line (or of a first line holding an inline block) if no progress is
	 *         possible; {@code NONE} otherwise
	 */
	public final double getUnbreakableLinePageEnd() {
		if (this.lines.isEmpty()) {
			return LayoutUtils.NONE;
		}
		int lineCount = this.lines.size();
		while (lineCount > 1 && isCollapsedSpaceLine(((Line) this.lines.get(lineCount - 1)).box)) {
			--lineCount;
		}
		final double[] lineStarts = new double[lineCount];
		final double[] lineEnds = new double[lineCount];
		this.measureLines(lineStarts, lineEnds);
		if (!LineCutter.singleEffectiveLine(lineStarts, lineEnds) && !holdsInlineBlock(((Line) this.lines.get(0)).box)) {
			return LayoutUtils.NONE;
		}
		return lineEnds[0];
	}

	/**
	 * Whether a line holds an inline block or an inline table, directly or inside inline boxes. Ruby and warichu units
	 * and list markers are inline blocks that stand for characters, and do not count.
	 */
	private static boolean holdsInlineBlock(final AbstractLineBox line) {
		final Deque<net.zamasoft.foliojet.layout.box.AbstractTextBox> boxes = new java.util.ArrayDeque<>();
		boxes.push(line);
		while (!boxes.isEmpty()) {
			for (final Object content : boxes.pop().getLogicalContents()) {
				if (!(content instanceof net.zamasoft.foliojet.layout.box.AbstractTextBox.Inline inline)) {
					continue;
				}
				if (inline.box instanceof InlineBox inner) {
					boxes.push(inner);
				} else if (inline.box instanceof InlineBlockBox block && !(block instanceof RubyUnitBox)
						&& !(block instanceof WarichuUnitBox) && !(block instanceof InsideMarkerBox)
						&& !(block instanceof OutsideMarkerBox)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Returns where the first line starts, from the top of this box ({@code NONE} without lines). It is above
	 * zero only when the line was pushed down past floats while it was located.
	 */
	public final double getFirstLinePageStart() {
		if (this.lines.isEmpty()) {
			return LayoutUtils.NONE;
		}
		return ((Line) this.lines.get(0)).pageAxis;
	}

	/** Collects each line's top and bottom edges (distances from this box's top edge). */
	private void measureLines(final double[] lineStarts, final double[] lineEnds) {
		for (int i = 0; i < lineStarts.length; ++i) {
			final Line line = (Line) this.lines.get(i);
			lineStarts[i] = line.pageAxis;
			lineEnds[i] = line.getPageEnd();
		}
	}

	public final double getCutPoint(double pageAxis) {
		if (this.lines.isEmpty()) {
			return pageAxis;
		}
		for (int i = 0; i < this.lines.size(); ++i) {
			final Line line = (Line) this.lines.get(i);
			final double bottom = line.pageAxis + line.box.getPageExtent(this.getBlockParams().flow);
			if (LayoutUtils.compare(bottom, pageAxis) >= 0) {
				pageAxis = bottom;
				break;
			}
		}

		return pageAxis;
	}

	/**
	 * Returns the line boundary immediately before the proposed position. Rounds down rather
	 * than up as getCutPoint does; returns 0 if no line boundary precedes the proposed position.
	 *
	 * @param pageAxis proposed position
	 * @return the immediately preceding line boundary (0 if none)
	 */
	public final double getCutPointBelow(final double pageAxis) {
		double result = 0;
		for (int i = 0; i < this.lines.size(); ++i) {
			final Line line = (Line) this.lines.get(i);
			final double bottom = line.pageAxis + line.box.getPageExtent(this.getBlockParams().flow);
			if (LayoutUtils.compare(bottom, pageAxis) > 0) {
				break;
			}
			result = bottom;
		}
		return result;
	}

	/**
	 * Returns the line boundary before the proposed position that the actual cut ({@code LineCutter}) would take, for
	 * column balancing: at least {@code orphans} lines before it and {@code widows} after it; 0 if there is none
	 * (2026-11-15, reported in a book layout). Balancing took the boundary after a paragraph's first line, the
	 * actual cut moved that line to the next column (and the heading kept with it), and the last column ran past the
	 * balanced height into the column-span: all element after it.
	 *
	 * @param pageAxis proposed position
	 * @return the boundary (0 if none)
	 */
	public final double getBalanceCutPointBelow(final double pageAxis) {
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.getBlockParams().flow;
		int last = -1;
		for (int i = 0; i < this.lines.size(); ++i) {
			final Line line = (Line) this.lines.get(i);
			if (LayoutUtils.compare(line.pageAxis + line.box.getPageExtent(flow), pageAxis) > 0) {
				break;
			}
			last = i;
		}
		if (last < this.lines.size() - 1) {
			last = Math.min(last, this.lines.size() - 1 - Math.max(1, this.params.widows));
			if (last + 1 < Math.max(1, this.params.orphans)) {
				return 0;
			}
		}
		if (last < 0) {
			return 0;
		}
		final Line line = (Line) this.lines.get(last);
		return line.pageAxis + line.box.getPageExtent(flow);
	}

	/** The page extent of the longest line, which no column break cuts (column balancing). */
	public final double getLongestLinePageExtent() {
		double extent = 0;
		for (int i = 0; i < this.lines.size(); ++i) {
			extent = Math.max(extent, ((Line) this.lines.get(i)).box.getPageExtent(this.getBlockParams().flow));
		}
		return extent;
	}

	/**
	 * Returns whether the first line ending after {@code from} also ends after {@code pageAxis} (column balancing,
	 * {@code FlowContainer.getBalanceCutPointBelow}).
	 *
	 * @param from     the start of the column
	 * @param pageAxis the proposed position
	 * @return true if a column from {@code from} to {@code pageAxis} cannot hold that line
	 */
	public final boolean firstLineEndsAfter(final double from, final double pageAxis) {
		for (int i = 0; i < this.lines.size(); ++i) {
			final Line line = (Line) this.lines.get(i);
			final double bottom = line.pageAxis + line.box.getPageExtent(this.getBlockParams().flow);
			if (LayoutUtils.compare(bottom, from) > 0) {
				return LayoutUtils.compare(bottom, pageAxis) > 0;
			}
		}
		return false;
	}

	public final void pushDrawSteps(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip,
			AffineTransform transform, double contextX, double contextY, double x, double y,
			Deque<DrawStep> worklist) {
		assert !LayoutUtils.isNone(x);
		assert !LayoutUtils.isNone(y);
		visitor.visitBox(transform, this, drawer, x, y);

		// Push in reverse order (last line first) to preserve the original traversal order (first line first).
		for (int i = this.lines.size() - 1; i >= 0; --i) {
			Line line = (Line) this.lines.get(i);
			AbstractLineBox lineBox = line.box;
			// Draw (logical → physical conversion is centralized in LayoutUtils.drawX/drawY).
			worklist.push(IBox.drawStep(lineBox, pageBox, drawer, visitor, clip, transform, contextX, contextY,
					LayoutUtils.drawX(this.params.flow, x, this.getPageSize(), line.pageAxis, line.getPageEnd(), 0),
					LayoutUtils.drawY(this.params.flow, y, line.pageAxis, 0)));
		}
	}

	public void pushTextShapeSteps(PageBox pageBox, TextShapeSink sink, AffineTransform transform, double x, double y,
			Deque<TextShapeStep> worklist) {
		// Push in reverse order (last line first) to preserve the original traversal order (first line first).
		for (int i = this.lines.size() - 1; i >= 0; --i) {
			Line line = (Line) this.lines.get(i);
			AbstractLineBox lineBox = line.box;
			worklist.push(IBox.textShapeStep(lineBox, pageBox, sink, transform,
					LayoutUtils.drawX(this.params.flow, x, this.getPageSize(), line.pageAxis, line.getPageEnd(), 0),
					LayoutUtils.drawY(this.params.flow, y, line.pageAxis, 0)));
		}
	}

	/**
	 * Cuts in the page direction at a line boundary (the typed protocol of pillar 2c).
	 * {@link LineCutter} decides the cut; for Split, mutates this box to retain only the lines
	 * for the previous page.
	 *
	 * @param pageLimit distance from the box's outer edge to the cut line
	 * @param flags     bitwise OR of IPageBreakableBox.FLAGS_*
	 * @return the cut result
	 */
	public final SplitResult split(final double pageLimit, final byte flags) {
		assert (!this.lines.isEmpty());
		// FLAGS_LAST applies to actual elements, not virtual text blocks.

		final double pageSize = this.getPageExtent(this.params.flow);
		final double[] lineStarts = new double[this.lines.size()];
		final double[] lineEnds = new double[this.lines.size()];
		this.measureLines(lineStarts, lineEnds);
		final LineCutter.Decision decision = LineCutter.decide(pageLimit, pageSize, this.params.lineHeight,
				this.params.orphans, this.params.widows, (flags & IPageBreakableBox.FLAGS_FIRST) != 0,
				(flags & IPageBreakableBox.FLAGS_AVOID_PROBE) != 0, lineStarts, lineEnds);
		switch (decision) {
		case LineCutter.Decision.Keep keep:
			return SplitResult.KEEP;
		case LineCutter.Decision.Move move:
			return SplitResult.MOVE;
		case LineCutter.Decision.CutAfter(final int lastLine): {
			// Move the cut line and subsequent lines (widows) to the next page's fragment.
			final int firstWidow = lastLine + 1;
			final double top = ((Line) this.lines.get(firstWidow)).pageAxis;
			// Resume position = the trailing character end of the preceding fragment (through the cut line).
			// The remainder's initial firstCharOffset may shift due to rounding when Text is split
			// during line breaking, so derive it from the retained portion's end.
			final int resumeOffset = ((Line) this.lines.get(lastLine)).box.lastCharEnd();
			final BreakToken token = ((Line) this.lines.get(lastLine)).box.isLast()
					? new BreakToken.MidFlow(resumeOffset)
					: new BreakToken.MidLine(resumeOffset);
			final TextBlockBox nextTextBlock = new TextBlockBox(this.params, token);
			for (int i = firstWidow; i < this.lines.size(); ++i) {
				final Line line = (Line) this.lines.get(i);
				nextTextBlock.addLine(line.box, line.pageAxis - top);
			}
			while (this.lines.size() > firstWidow) {
				this.lines.remove(this.lines.size() - 1);
			}
			this.aloneLineSize = Double.NaN;
			assert !this.lines.isEmpty();
			assert !nextTextBlock.lines.isEmpty();
			// Finalize handoff content at the break. Capture the remainder's
			// normalized event sequence here and discard the lines. The carrier transports
			// only slice+breakToken (live cutting, immutable transport,
			// reconstruction on resume.
			// No path reads the remainder's lines or dimensions before resume).
			// The lines before the break go with the remainder as the bidi context of the paragraph. Upright vertical
			// text takes no bidi reordering, so it carries none (the chain kept every earlier line of the paragraph).
			net.zamasoft.foliojet.layout.text.bidi.BidiReplayPrefix bidiPrefix =
					net.zamasoft.foliojet.layout.text.bidi.BidiReplayPrefix.EMPTY;
			if (!this.getBlockParams().isVerticalTypesetting()) {
				final List<AbstractLineBox> bidiPrefixLines = new ArrayList<>();
				for (int i = 0; i <= lastLine; ++i) {
					bidiPrefixLines.add(((Line) this.lines.get(i)).box);
				}
				bidiPrefix = ((Line) this.lines.get(0)).box.getBidiReplayPrefix().append(bidiPrefixLines);
			}
			nextTextBlock.slice = nextTextBlock.recordSlice(bidiPrefix);
			nextTextBlock.lines.clear();
			if (this.plannedBreaks != null) {
				int before = this.plannedBefore;
				for (final Line line : this.lines) {
					before += line.box.glyphCount();
				}
				nextTextBlock.setPlannedBreaks(this.plannedBreaks, before, this.plannedLineSize);
			}
			return new SplitResult.Split(nextTextBlock);
		}
		}
	}

	public final SplitResult split(double pageLimit, BreakMode mode, byte flags) {
		assert !(mode instanceof BreakMode.ForceBreakMode);
		return this.split(pageLimit, flags);
	}

	@Override
	public void forEachAssignmentChild(final java.util.function.Consumer<IBox> action) {
		if (this.lines != null) {
			for (final Line line : this.lines) {
				action.accept(line.box);
			}
		}
	}

	/**
	 * Normalized event sequence of the remainder captured at the break.
	 * Non-null only for split fragments (carriers).
	 */
	private net.zamasoft.foliojet.layout.fragment.TextReplaySlice slice;

	public final void restyle(final BlockBuilder builder) {
		// An empty block without a slice was finalized by recovering from and discarding
		// only an unmatched INLINE_END. It has neither source nor lines to replay.
		// Split remainders have a slice even with no lines, so they are not absorbed here.
		if (this.slice == null && this.lines.isEmpty()) {
			return;
		}
		assert this.slice != null || !this.lines.isEmpty();
		builder.setBreakToken(this.breakToken);
		// The carrier is a slice. Split fragments were captured at the break;
		// capture all others (all restyle paths) here. Capture → replay produces
		// structurally identical call sequences, so behavior is unchanged.
		final net.zamasoft.foliojet.layout.fragment.TextReplaySlice slice = this.slice != null ? this.slice
				: this.recordSlice();
		builder.keepBreaks(this.plannedBreaks, this.plannedBefore, this.plannedLineSize);
		try {
			slice.replay(new BuilderGlyphHandler(builder));
		} finally {
			builder.keepBreaks(null, 0, Double.NaN);
		}
	}

	/** How many text blocks stayed instead of being laid out again ({@link #keepLines}, 2026-10-31, for tests). */
	public static final java.util.concurrent.atomic.AtomicLong LINES_KEPT = new java.util.concurrent.atomic.AtomicLong();

	/**
	 * The line size at which a layout by itself made these lines ({@link #noteLaidOutAlone}), NaN when none did or
	 * when they are not to be taken for a repeat of it.
	 */
	private double aloneLineSize = Double.NaN;

	/**
	 * Records that the builder that closed this block laid its text out with nothing but its line size to go by
	 * ({@link BlockBuilder#relaysTextAlone()}), so that the same layout will repeat ({@link #keepLines}) if the lines are
	 * of text alone ({@link #holdsPlainText()}).
	 */
	public final void noteLaidOutAlone(final BlockBuilder builder) {
		// text-wrap: pretty and balance lay a paragraph out differently depending on whether the page is being resumed
		if (this.slice == null && !this.lines.isEmpty() && !this.overlaysFollowingBlock()
				&& this.params.textWrapStyle == BlockParams.TEXT_WRAP_STYLE_AUTO && this.holdsPlainText()) {
			this.aloneLineSize = builder.getFlowBox().getLineSize();
		}
	}

	/** Whether {@link #keepLines} can take these lines for what a layout would repeat. */
	public final boolean laidOutAlone() {
		return !Double.isNaN(this.aloneLineSize);
	}

	/**
	 * Whether the lines hold what laying them out again at the same line size repeats (2026-10-31): text, control
	 * characters and inline boxes of the same. Replaced elements, inline blocks and absolutely positioned boxes depend
	 * on the sizes around them, and so does a line with an inline box off its baseline (vertical-align: top). A soft
	 * hyphen does not repeat either: a word broken at one on the first layout stays whole on the next (sat-isfaction).
	 */
	public final boolean holdsPlainText() {
		for (int i = 0; i < this.lines.size(); ++i) {
			if (!holdsPlainText(((Line) this.lines.get(i)).box)) {
				return false;
			}
		}
		return true;
	}

	private static boolean holdsPlainText(final net.zamasoft.foliojet.layout.box.AbstractTextBox box) {
		for (final Object content : box.getLogicalContents()) {
			if (content instanceof net.zamasoft.pdfg2d.gc.text.TextImpl text) {
				if (text.materializedHyphen) {
					return false;
				}
			} else if (content instanceof net.zamasoft.pdfg2d.gc.text.layout.control.SoftHyphen) {
				return false;
			} else if (!(content instanceof net.zamasoft.pdfg2d.gc.text.Text
					|| content instanceof net.zamasoft.pdfg2d.gc.text.layout.control.Control)) {
				if (!(content instanceof net.zamasoft.foliojet.layout.box.AbstractTextBox.Inline inline)
						|| !(inline.box instanceof InlineBox inlineBox) || inline.verticalAlign != 0
						|| !holdsPlainText(inlineBox)) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Takes the lines of this block for what laying them out again here would give (2026-10-31). A table cell or a float
	 * broken across pages is laid out again at each page, all that remains of it: a body of 6,000 paragraphs in one took
	 * 30s and 32GB. A paragraph laid out once at this line size with nothing around it comes out the same every time,
	 * so it stays.
	 *
	 * @return true when the block now sits at the cursor of {@code builder}
	 */
	public final boolean keepLines(final BlockBuilder builder) {
		if (this.aloneLineSize != builder.getFlowBox().getLineSize()
				|| this.params != builder.getFlowBox().getBlockParams()) {
			return false;
		}
		// TextBuilder locates each line from the cursor and back (locateLine): what that rounds is kept too
		final double start = builder.getPageAxis();
		double pageAxis = 0;
		boolean endsMargins = false;
		for (int i = 0; i < this.lines.size(); ++i) {
			final Line line = (Line) this.lines.get(i);
			pageAxis = start + pageAxis - start;
			if (pageAxis != line.pageAxis) {
				this.lines.set(i, new Line(line.box, pageAxis));
			}
			final double advance = line.box.getAscent() + line.box.getDescent();
			pageAxis += advance;
			endsMargins |= advance > 0;
		}
		if (!builder.placeTextBlock(this, this.breakToken, pageAxis, endsMargins)) {
			return false;
		}
		LINES_KEPT.incrementAndGet();
		return true;
	}

	/**
	 * Captures the normalized event sequence of the remaining lines.
	 * Captured at the output of the WordHyphenator equivalent (unitizer), this is the same sequence
	 * that restyle delivers to BuilderGlyphHandler.
	 */
	private net.zamasoft.foliojet.layout.fragment.TextReplaySlice recordSlice() {
		final net.zamasoft.foliojet.layout.text.bidi.BidiReplayPrefix bidiPrefix = this.lines.isEmpty()
				? net.zamasoft.foliojet.layout.text.bidi.BidiReplayPrefix.EMPTY
				: ((Line) this.lines.get(0)).box.getBidiReplayPrefix();
		return this.recordSlice(bidiPrefix);
	}

	private net.zamasoft.foliojet.layout.fragment.TextReplaySlice recordSlice(
			final net.zamasoft.foliojet.layout.text.bidi.BidiReplayPrefix bidiPrefix) {
		return net.zamasoft.foliojet.layout.fragment.TextReplaySlice.record(gh -> {
			final FilterGlyphHandler textUnitizer = new CSSJTextUnitizer(this.params);
			textUnitizer.setGlyphHandler(gh);
			for (int i = 0; i < this.lines.size(); ++i) {
				final Line line = (Line) this.lines.get(i);
				line.box.restyle(textUnitizer, i == 0);
			}
			textUnitizer.close();
		}, bidiPrefix);
	}

	public final boolean avoidBreakAfter() {
		return false;
	}

	public final boolean avoidBreakBefore() {
		return false;
	}

	public String toString() {
		return super.toString() + "/lineCount=" + this.lines.size();
	}
}
