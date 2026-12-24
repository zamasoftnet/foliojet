package net.zamasoft.foliojet.layout.builder.impl;

import net.zamasoft.foliojet.layout.box.params.FloatSide;

import net.zamasoft.foliojet.layout.box.params.PageBreakMode;

import net.zamasoft.foliojet.layout.box.params.ClearMode;

import java.util.logging.Level;
import java.util.logging.Logger;

import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractInnerTableBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IFloatBox;
import net.zamasoft.foliojet.layout.box.IPageBreakableBox;
import net.zamasoft.foliojet.layout.box.content.BreakMode;
import net.zamasoft.foliojet.layout.box.content.BreakMode.AutoBreakMode;
import net.zamasoft.foliojet.layout.box.content.BreakMode.ForceBreakMode;
import net.zamasoft.foliojet.layout.box.content.BreakMode.TableForceBreakMode;
import net.zamasoft.foliojet.layout.box.content.Container;
import net.zamasoft.foliojet.layout.box.content.FloatMeasurement;
import net.zamasoft.foliojet.layout.box.content.FlowContainer;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.impl.TableBox;
import net.zamasoft.foliojet.layout.box.impl.TableRowBox;
import net.zamasoft.foliojet.layout.box.impl.TableRowGroupBox;
import net.zamasoft.foliojet.layout.box.params.PosType;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.FloatPos;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.constraint.AxisSpan;

import net.zamasoft.foliojet.layout.builder.LayoutStack;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.util.DebugFlags;

/**
 * Abstract builder that coordinates page/column breaks (automatic, forced, and multi-column).
 * Correction on 2026-07-19: the old Javadoc was left over from RootBuilder and incorrectly
 * said "Builds the entire document". As noted in ARCHITECTURE.md naming ledger §8,
 * most of this file actually coordinates automatic/forced/column splits.
 * {@link RootBuilder} is the concrete subclass for the document root.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: BreakableBuilder.java 1561 2018-07-04 11:44:21Z miyabe $
 */
public abstract class BreakableBuilder extends BlockBuilder {
	private static final Logger LOG = Logger.getLogger(BreakableBuilder.class.getName());

	public static final byte MODE_NO_BREAK = 0;
	public static final byte MODE_AUTO = 1;
	public static final byte MODE_PAGE_BREAK = 2;

	/**
	 * Page break mode.
	 */
	protected byte mode;

	protected PageBreakMode pageSide;

	protected int breakDepth = -1;

	/**
	 * Count of lines that can be deferred to the next page.
	 */
	protected int widows = 0;

	/**
	 * Flag to apply a page-break-after break at the next point.
	 */
	protected PageBreakMode breakAfter = null;

	/**
	 * Flag allowing a forced break immediately before.
	 */
	protected boolean canBreakBefore = true;

	/**
	 * Whether anything was placed on the current page since it began (2026-10-24; RootBuilder clears it when it turns
	 * the page, a column break does not): lines, a box added whole (absolutely positioned too), or a closed block that
	 * takes room or paints. A box only opened (the open ancestors, a continuation) is not, nor an empty block that takes
	 * no room. A page-name transition reads it to tell a page that has not begun from one that holds something.
	 */
	protected boolean placedOnPage = false;

	/**
	 * Whether no break has been begun yet (2026-10-24, set by {@code RootBuilder}, cleared by {@link #beginBreak}): the
	 * document starts with {@link #canBreakBefore} off, as every later page does, and anything placed turns it on.
	 * Until then the start took every forced break and dropped the page if it painted nothing, which an {@code @page}
	 * background defeated; once something is on it, it still takes them, although {@link #canBreakBefore} counts less
	 * (not an empty block of definite height, the cover under an {@code @page :first} background, nor an absolutely
	 * positioned box or a page float).
	 */
	protected boolean firstPage = false;

	/** Records that something was placed on this page ({@link #placedOnPage}). */
	protected final void notePlaced() {
		this.placedOnPage = true;
		if (this.firstPage) {
			this.canBreakBefore = true;
		}
	}

	@Override
	void inlineAbsoluteAdded() {
		this.notePlaced();
	}

	/**
	 * Flag allowing a natural page break between blocks.
	 */
	protected boolean interflowBreak = true;

	/**
	 * Whether the resume of this page left it overflowing with the breaks off (2026-10-09, set by {@code RootBuilder}):
	 * the closing box that breaks for the overflow keeps breaking until it fits, as a closing flex or grid does, since
	 * nothing else may come to break the rest. That break uses it up; a box that fits or paints nothing leaves it to the
	 * boxes closing after it. Every break clears it ({@link #beginBreak}), so it never reaches another page.
	 */
	protected boolean resumedOverflow = false;

	/**
	 * Nesting depth of relayout (resuming the remainder after a break).
	 * When replayed content overflows the new page, another page break occurs inside resume.
	 * With a boolean, completion of the inner resume would clear the outer resume context.
	 */
	private int restyleNesting = 0;

	protected final boolean isRestyling() {
		return this.restyleNesting > 0;
	}

	/**
	 * The text run the shaper had open when each resume began (2026-11-14, sweep triage §224). A break taken at a flush
	 * between a run's start and its first glyph lays the rest out again on this builder, and the lines it replays end
	 * their own runs; the glyphs after the flush still belong to the run opened before it. Without the run they came
	 * with neither a text block nor a font, and the conversion stopped ("glyph outside a text run").
	 */
	private final java.util.ArrayDeque<OpenRun> resumedRuns = new java.util.ArrayDeque<>();

	protected final void beginRestyling() {
		++this.restyleNesting;
		this.resumedRuns.push(this.openRun());
	}

	protected final void endRestyling() {
		--this.restyleNesting;
		assert this.restyleNesting >= 0;
		this.reopenRun(this.resumedRuns.pop());
	}

	protected final java.util.EnumSet<FloatSide> breakFloats = java.util.EnumSet.noneOf(FloatSide.class);

	protected TableBox lastTableBox;

	/**
	 * Whether this host breaks pages live (actual state, not a declaration): page-break mode, outside any barrier,
	 * not restyling, no open text, and able to fragment further. A single-item row flex lays its item out in such a
	 * host's flow ({@code FlexBuilder.streamsInFlow}).
	 */
	public final boolean breaksPagesLive() {
		return this.mode == MODE_PAGE_BREAK && this.breakDepth == -1 && !this.isRestyling()
				&& this.textSession == null && this.textBuilder == null && this.canFragmentFurther();
	}

	public BreakableBuilder(LayoutStack layoutStack, AbstractContainerBox contextBox, byte mode) {
		super(layoutStack, contextBox);
		this.mode = mode;
	}

	/**
	 * Forced page break for an auto-layout table.
	 *  
	 * @param tableBox
	 * @return
	 */
	private TableForceBreakMode firstTableForceBreak(TableBox tableBox) {
		// *** Tables have headers and footers, so do not apply left/right page break specifications.
		if (tableBox.getTableBodyCount() <= 0) {
			return null;
		}
		final WritingMode tableFlow = tableBox.getTableParams().flow;
		double last = this.pageAxis
				- (tableBox.getInnerPageExtent(tableFlow) + tableBox.getFrame().getFramePageEnd(tableFlow));
		if (tableBox.getTableHeader() != null) {
			last += tableBox.getTableHeader().getPageSize();
		}
		if (tableBox.getTableFooter() != null) {
			last += tableBox.getTableFooter().getPageSize();
		}
		// The scan is pure TableCutter logic. It stops at the first row past the cut line, so it gets the
		// rows up to that one: this runs once a page, and all the remaining rows of a 64,000-row table took 36% of the
		// conversion (2026-10-31).
		final double pageLimit = this.getPageLimit();
		final int groupCount = tableBox.getTableBodyCount();
		final double[][] rowSizes = new double[groupCount][];
		final PageBreakMode[] groupBefore = new PageBreakMode[groupCount];
		final PageBreakMode[] groupAfter = new PageBreakMode[groupCount];
		final PageBreakMode[][] rowBefore = new PageBreakMode[groupCount][];
		final PageBreakMode[][] rowAfter = new PageBreakMode[groupCount][];
		double scanned = last;
		boolean past = false;
		for (int g = 0; g < groupCount; ++g) {
			final TableRowGroupBox rowGroupBox = tableBox.getTableBody(g);
			groupBefore[g] = rowGroupBox.getTableRowGroupPos().pageBreakBefore;
			groupAfter[g] = rowGroupBox.getTableRowGroupPos().pageBreakAfter;
			int rowCount = 0;
			while (!past && rowCount < rowGroupBox.getTableRowCount()) {
				scanned += rowGroupBox.getTableRow(rowCount++).getPageSize();
				past = LayoutUtils.compare(scanned, pageLimit) > 0;
			}
			rowSizes[g] = new double[rowCount];
			rowBefore[g] = new PageBreakMode[rowCount];
			rowAfter[g] = new PageBreakMode[rowCount];
			for (int r = 0; r < rowCount; ++r) {
				final TableRowBox rowBox = rowGroupBox.getTableRow(r);
				rowSizes[g][r] = rowBox.getPageSize();
				rowBefore[g][r] = rowBox.getTableRowPos().pageBreakBefore;
				rowAfter[g][r] = rowBox.getTableRowPos().pageBreakAfter;
			}
		}
		final net.zamasoft.foliojet.layout.fragment.TableCutter.ForceBreakAt at = net.zamasoft.foliojet.layout.fragment.TableCutter
				.firstForceBreak(pageLimit, last, rowSizes, groupBefore, groupAfter, rowBefore, rowAfter);
		if (at == null) {
			return null;
		}
		final AbstractInnerTableBox box = at.row() >= 0 ? tableBox.getTableBody(at.rowGroup()).getTableRow(at.row())
				: tableBox.getTableBody(at.rowGroup());
		return new TableForceBreakMode(box, at.breakMode(), at.rowGroup(), at.row());
	}

	/**
	 * Whether named page transitions are supported (true only for {@code RootBuilder},
	 * which owns page context). {@code ColumnBuilder} for column splitting, etc. does not
	 * participate in page-name decisions.
	 */
	protected boolean supportsNamedPages() {
		return false;
	}

	/** Current page name (only when {@link #supportsNamedPages} is true). */
	protected String currentPageName() {
		return null;
	}

	/** Sets the page name starting with the next generated page. */
	protected void setNextPageName(final String pageName) {
	}

	/**
	 * Issues a page break for a page-name transition. The {@code namedTransition} flag
	 * omits the closing page from output if it is blank.
	 */
	private void namedTransitionBreak() {
		this.forceBreak(new ForceBreakMode(this.getFlowBox(), PageBreakMode.PAGE, true));
	}

	/**
	 * Decides page-break-before (2026-08-01: unified the switches duplicated verbatim in
	 * {@code startFlowBlock} and {@code addBound}). Returns the mode requiring a forced break.
	 * The caller retains AVOID side effects (clearing {@code interflowBreak}, only on the
	 * {@code startFlowBlock} path).
	 *
	 * @return mode for {@code forceBreak}, or {@code null} if no break is needed
	 */
	private PageBreakMode resolveForcedBreakBefore(final PageBreakMode pageBreakBefore) {
		switch (pageBreakBefore) {
		case PageBreakMode.PAGE:
		case PageBreakMode.COLUMN:
			if (this.canBreakBefore) {
				return pageBreakBefore;
			}
			return null;
		case PageBreakMode.VERSO:
		case PageBreakMode.RECTO:
			if (!this.isRestyling() && (this.canBreakBefore || pageBreakBefore != this.pageSide)) {
				return pageBreakBefore;
			}
			return null;
		case PageBreakMode.IF_VERSO:
			if (!this.isRestyling() && this.pageSide == PageBreakMode.VERSO) {
				return PageBreakMode.RECTO;
			}
			return null;
		case PageBreakMode.IF_RECTO:
			if (!this.isRestyling() && this.pageSide == PageBreakMode.RECTO) {
				return PageBreakMode.VERSO;
			}
			return null;
		case PageBreakMode.AUTO:
		case PageBreakMode.AVOID:
			return null;
		default:
			throw new IllegalStateException(String.valueOf(pageBreakBefore));
		}
	}

	/**
	 * The forced breaks of a {@link ColumnBuilder}, which lays out the columns of a multicol of definite size and the
	 * balanced columns of one of auto size: it turns no page, so it takes the column break alone, for this box's
	 * break-before: column and for a break-after: column pending from the box before it. Both at one place are one
	 * break. Past the last column the content stays in that column: the next one would be off the paper, as the line
	 * axis cannot be fragmented.
	 *
	 * <p>
	 * 2026-12-24: until now only break-before: column in a multicol of definite size was taken here. break-after:
	 * column was never taken, and the balanced columns took neither: the page's builder had broken the column in the
	 * first layout, and balancing put the two blocks back into one column (Chrome starts the second column there).
	 * The pending break is taken before the box, whatever room the box takes at its start: taken at its first line (as
	 * pages do, {@link #takesRoomAtStart}) it left an empty first part of the box at the end of the column, and a page
	 * that then had to cut the multicol moved it whole.
	 * </p>
	 *
	 * @param box the box that starts, or null before text
	 */
	private void forceColumnBreakBefore(final IBox box, final PageBreakMode pageBreakBefore) {
		// The parts of a block that was cut share its break values, and columns laid out again from their boxes start
		// and end each part here: the break is before the first part and after the last. The part that follows has the
		// position object of the one that asked for the break after it, and the break waits for the last one.
		if (this.breakAfter == PageBreakMode.COLUMN && box != null && box.getPos() == this.columnBreakAfterOf) {
			this.breakAfter = null;
		}
		// So a continuation is no place for a break: its own break-before was before its first part, and the pending
		// one waits for what the continuation holds (the next part of the box that asked for it, or what follows it).
		if (box instanceof FlowBlockBox block && block.isContinuation()) {
			return;
		}
		if (this.breakAfter != PageBreakMode.COLUMN
				&& !(pageBreakBefore == PageBreakMode.COLUMN && this.canBreakBefore)) {
			return;
		}
		final AbstractContainerBox multicol = (AbstractContainerBox) this.contextFlow.box;
		// Without a page context (a measure, one stack laid out again) a column break cannot resume
		if (this.getPageContext() != null && multicol.getActualColumnCount() < multicol.getColumnCount()) {
			this.forceBreak(PageBreakMode.COLUMN);
		}
	}

	/** In a {@link ColumnBuilder}, the position object of the box whose break-after: column is pending. */
	private net.zamasoft.foliojet.layout.box.params.Pos columnBreakAfterOf;

	/**
	 * Takes the forced breaks that meet before a box: the break-after pending from the box before it and the box's own
	 * break-before (2026-12-24, one rule for {@link #startFlowBlock} and {@link #addBound}). The two are the same break
	 * point: one break, the later value deciding the side (css-break-3 3.1). {@code addBound} took them one after the
	 * other, so a recto after and a verso before turned two pages more than Chrome before an image, a float or an
	 * inline-block; blocks had this since 2026-11-26.
	 *
	 * @param takesPending whether a page takes the pending break-after before this box: not before a block that takes
	 *                     no room at its start, which leaves it to what it holds ({@link #takesRoomAtStart})
	 * @return whether the box changes the page name and no break was made for it: the caller makes one
	 *         ({@link #namedTransitionBreak})
	 */
	private boolean breakBefore(final IBox box, final PageBreakMode before, final boolean takesPending) {
		if (this.mode != MODE_PAGE_BREAK) {
			this.forceColumnBreakBefore(box, before);
			return false;
		}
		// Named pages: switch the name first (all subsequent breaks
		// create pages with the new name).
		final boolean namedTransition = this.resolveNamedPageTransition(box);
		boolean forcedBreak = false;
		boolean beforeTaken = false;
		if (this.breakAfter != null && takesPending) {
			// Page break from the preceding page-break-after
			final PageBreakMode after = this.breakAfter;
			if (before == PageBreakMode.PAGE || before == PageBreakMode.VERSO || before == PageBreakMode.RECTO) {
				// This box's own forced break is the same break point: one break, the later value deciding
				// the side (css-break-3 3.1; a recto after and a verso before turned two pages, 2026-11-26)
				this.forceBreak(before);
				beforeTaken = true;
				forcedBreak = true;
			} else {
				this.forceBreak(after);
				// a column break is no new page: a page-name transition still breaks (2026-11-26)
				forcedBreak = after != PageBreakMode.COLUMN;
			}
		}
		final PageBreakMode forced = beforeTaken ? null : this.resolveForcedBreakBefore(before);
		if (forced != null) {
			this.forceBreak(forced);
			forcedBreak |= forced != PageBreakMode.COLUMN;
		}
		return namedTransition && !forcedBreak;
	}

	/**
	 * Decides page-break-after (2026-08-01: unified the inconsistent switches in
	 * {@code addBound} and {@code endFlowBlock}). Defer PAGE/COLUMN and same-side
	 * VERSO/RECTO until the next boundary ({@code breakAfter}); break immediately for
	 * opposite-side VERSO/RECTO and IF_*. Previously, {@code addBound} lacked
	 * IF_VERSO/IF_RECTO cases, so valid CSS values (such as {@code page-break-after: if-recto}
	 * on floats) caused IllegalStateException. Resolved by adopting the
	 * {@code endFlowBlock} decision rules. The caller retains the AVOID side effect
	 * (clearing {@code interflowBreak}).
	 */
	private void applyBreakAfter(final IBox box, final PageBreakMode pageBreakAfter) {
		if (this.mode != MODE_PAGE_BREAK) {
			// The columns of a ColumnBuilder: the column break alone. It is taken before the box that follows, or
			// the text, not before the end border of the block around this box: the border stays with it, as in
			// Chrome (forceColumnBreakBefore, 2026-12-24)
			if (pageBreakAfter == PageBreakMode.COLUMN) {
				this.breakAfter = pageBreakAfter;
				this.columnBreakAfterOf = box.getPos();
			}
			return;
		}
		switch (pageBreakAfter) {
		case PageBreakMode.PAGE:
		case PageBreakMode.COLUMN:
			this.breakAfter = pageBreakAfter;
			break;
		case PageBreakMode.VERSO:
		case PageBreakMode.RECTO:
			if (pageBreakAfter != this.pageSide) {
				this.forceBreak(pageBreakAfter);
				break;
			}
			this.breakAfter = pageBreakAfter;
			break;
		case PageBreakMode.IF_VERSO:
			if (this.pageSide == PageBreakMode.VERSO) {
				this.forceBreak(PageBreakMode.RECTO);
			}
			break;
		case PageBreakMode.IF_RECTO:
			if (this.pageSide == PageBreakMode.RECTO) {
				this.forceBreak(PageBreakMode.VERSO);
			}
			break;
		case PageBreakMode.AUTO:
		case PageBreakMode.AVOID:
			break;
		default:
			throw new IllegalStateException(String.valueOf(pageBreakAfter));
		}
	}

	/**
	 * Decides page-name transitions at class-A boundaries. If the name changes, switch it first
	 * and return true. After processing explicit breaks, the caller issues one transition
	 * break if no break has occurred yet, avoiding a double break when combined with an
	 * author break. Synthetic boxes (element==null) do not participate in the boundary.
	 */
	private boolean resolveNamedPageTransition(final net.zamasoft.foliojet.layout.box.IBox box) {
		if (!this.supportsNamedPages() || this.isRestyling() || box.getParams().element == null
				|| !(box.getPos() instanceof net.zamasoft.foliojet.layout.box.params.AbstractBlockLevelPos pos)) {
			return false;
		}
		if (java.util.Objects.equals(pos.pageName, this.currentPageName())) {
			return false;
		}
		this.setNextPageName(pos.pageName);
		return true;
	}

	public void startFlowBlock(FlowBlockBox flowBox) {
		this.requireNoOpenTextBuilder(flowBox.getParams().element);

		boolean canBreakAfter = false;
		boolean takesRoomAtStart = false;
		switch (flowBox.getType()) {
		case BLOCK:
			AbstractBlockBox blockBox = flowBox;
			// Allow page-break-after before the boundary.
			final WritingMode rootFlow = this.getRootBox().getBlockParams().flow;
			if (rootFlow.isVertical()) {
				// The start border: the right one in vertical-rl, the left one in vertical-lr (2026-10-26)
				canBreakAfter = !(rootFlow == WritingMode.LR ? blockBox.getFrame().frame.border.getLeft()
						: blockBox.getFrame().frame.border.getRight()).isNull();
			} else {
				canBreakAfter = !blockBox.getFrame().frame.border.getTop().isNull();
			}
			takesRoomAtStart = canBreakAfter || takesRoomAtStart(blockBox, rootFlow);
			break;
		}

		if (this.mode != MODE_NO_BREAK && this.breakDepth == -1) {
			// Page break due to clear
			final FlowPos pos = (FlowPos) flowBox.getPos();
			while (this.breakByClear(pos))
				;

			// Check forced page break immediately before.
			final boolean namedTransition = this.breakBefore(flowBox, pos.pageBreakBefore, takesRoomAtStart);
			if (this.mode == MODE_PAGE_BREAK && pos.pageBreakBefore == PageBreakMode.AVOID) {
				this.interflowBreak = false;
			}
			if (namedTransition) {
				// If no explicit break occurs, the transition issues one itself, even at page start
				// (canBreakBefore=false). If the old page is blank, drawPage’s namedTransition check
				// drops it without consuming a page side or counter.
				// This is equivalent to replacing the unresolved old-name page with a new-name page.
				// If it already has visible ink, retain it as a page.
				this.namedTransitionBreak();
			}
		}

		if (this.breakDepth == -1) {
			// Pagination contract (2026-07-22): both axis changes (TB⇄RL/LR) and
			// direction changes on the same axis (RL⇄LR) make this ancestor chain atomic.
			// Generalize the treatment of orthogonal-writing-mode tables to normal-flow
			// blocks as well. PaginationContract is the authoritative decision point.
			if (net.zamasoft.foliojet.layout.fragment.PaginationContract.isChainAtomicBoundary(
					this.getFlow().box.getBlockParams().flow, flowBox)) {
				this.breakDepth = 0;
			}
		} else {
			++this.breakDepth;
		}
		super.startFlowBlock(flowBox);
		// Non-multicolumn boxes (most body/cell boxes) cannot be hosts. Exit here to avoid
		// running eligibility checks for every cell in an 8,000-row table.
		if (flowBox.getColumnCount() > 1) {
			final RootBuilder footnoteRoot = this.getPageContext();
			if (footnoteRoot != null) footnoteRoot.openFootnoteColumn(this, this.getFlow());
		}
		if (canBreakAfter) {
			this.canBreakBefore = true;
			this.interflowBreak = true;
		}
	}

	/**
	 * Whether a block takes room at its start, before anything in it (2026-11-26): padding or a margin on its page-axis
	 * start, or a length of its own along the page axis (a start border is {@code canBreakAfter}). A break-after pending
	 * from a preceding box breaks before such a block, as break-before does, so that its start goes to the new page
	 * with it, margin included, as in Chrome (CSS Fragmentation 3, 5.2: the margins after a forced break are kept).
	 * Before, the break waited for the first line in it: its padding and margin stayed on the previous page, a block of
	 * a height alone stayed there whole, and one holding only absolutely positioned boxes never broke (sections of a
	 * page's height drawn off the paper, found with 9,903 local SVG files laid out one page each). A block that takes
	 * no room still waits, as before: an empty block at the end of a document makes no page.
	 *
	 * <p>
	 * 2026-12-24: a block that paints (a background, a border, a shadow, an outline) does not wait either. The break
	 * then cut it at its first line, and its empty first part was painted down to the end of the page or column: a
	 * band of the block's background under the box with break-after (Chrome starts the block on the new page). Nor
	 * does a block with columns: a column break pending before it is a break of the columns around it, and taken at
	 * its first line it broke the block's own columns, leaving the first of them empty. An empty one of these at the end
	 * of a document does make a page, as in Chrome: whether anything will follow in it is not known here.
	 * </p>
	 */
	private static boolean takesRoomAtStart(final AbstractBlockBox blockBox, final WritingMode rootFlow) {
		final net.zamasoft.foliojet.layout.box.params.RectFrame frame = blockBox.getFrame().frame;
		if (frame.isVisible() || startsPositive(frame.padding, rootFlow) || startsPositive(frame.margin, rootFlow)) {
			return true;
		}
		final net.zamasoft.foliojet.layout.box.params.BlockParams params = blockBox.getBlockParams();
		// The element's box, before its columns are counted (a column-width needs the box's line size)
		if (params.columns.count > 1 || !LayoutUtils.isNone(params.columns.width)) {
			return true;
		}
		return params.size.getPageType(rootFlow) == net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE
				&& params.size.getPageLength(rootFlow) > 0
				|| params.minSize.getPageType(rootFlow) == net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE
						&& params.minSize.getPageLength(rootFlow) > 0;
	}

	/**
	 * Whether an inset's page-axis start side is surely positive: a length, a percentage (of the line axis), or a calc()
	 * of both when neither part is negative (calc(10pt - 5%) may well be 0).
	 */
	private static boolean startsPositive(final net.zamasoft.foliojet.layout.box.params.Insets insets,
			final WritingMode rootFlow) {
		final double length, ratio;
		final net.zamasoft.foliojet.layout.box.params.LengthType type;
		if (!rootFlow.isVertical()) {
			length = insets.getTop();
			ratio = insets.getTopRatio();
			type = insets.getTopType();
		} else if (rootFlow == WritingMode.LR) {
			length = insets.getLeft();
			ratio = insets.getLeftRatio();
			type = insets.getLeftType();
		} else {
			length = insets.getRight();
			ratio = insets.getRightRatio();
			type = insets.getRightType();
		}
		return switch (type) {
		case ABSOLUTE -> length > 0;
		case RELATIVE -> ratio > 0;
		case MIXED -> length >= 0 && ratio >= 0 && (length > 0 || ratio > 0);
		default -> false;
		};
	}

	private final boolean breakByClear(final FlowPos pos) {
		// Page break due to block clear
		this.checkAbort();
		this.requireNoOpenTextBuilder("(no context)");
		boolean breakFloats = false;
		switch (pos.clear) {
		case ClearMode.NONE:
			return false;

		case ClearMode.START:
			if (this.breakFloats.contains(FloatSide.START)) {
				breakFloats = true;
			}
			break;

		case ClearMode.END:
			if (this.breakFloats.contains(FloatSide.END)) {
				breakFloats = true;
			}
			break;

		case ClearMode.BOTH:
			if (!this.breakFloats.isEmpty()) {
				breakFloats = true;
			}
			break;

		default:
			throw new IllegalStateException();
		}
		if (!breakFloats) {
			return false;
		}

		if (LOG.isLoggable(Level.FINE)) {
			LOG.fine("page break [block clear]");
		}

		// Extend the height to force a split.
		double savePageAxis = this.pageAxis;
		this.pageAxis = this.getPageLimit() + 1;
		boolean breaked = this.autoBreak();
		if (!breaked) {
			this.pageAxis = savePageAxis;
		}
		if (this.textBuilder != null) {
			this.endTextBlock();
		}
		// **Return false if the page break fails** (2026-07-29).
		//
		// The caller ({@link #startFlowBlock}) loops with
		// {@code while (this.breakByClear(pos));}. If the break fails,
		// rewinding `pageAxis` restores **exactly the state before the call**,
		// so returning true here repeats the same call forever.
		// `this.breakFloats` is unchanged too, so the branch result is identical each time.
		//
		// Observed (seed 213026): looped for 120 seconds without emitting a page,
		// with 17,522 abandoned attempts inside. `autoBreak` returns false
		// when the progress guarantee guard detects float livelock
		// ({@code ContinuationStats.guardBreakProgress}) and
		// abandons the page break.
		return breaked;
	}

	public final void addBound(IBox box) {
		this.placeBound(box, false);
	}

	/**
	 * Whether a block placed whole ({@link #addBound}, a block of the other axis laid out again) breaks at once when it
	 * runs past the limit: only in balanced columns ({@link ColumnBuilder#layingOutBalanced}). On a page the next check,
	 * at the latest when its parent closes, breaks before it.
	 */
	protected boolean checksWholeBlocks() {
		return false;
	}

	/**
	 * Places a table fragment of {@code IncrementalTableBuilder}, which breaks its table between rows itself, so the
	 * host does not break it (2026-10-11: the host told the two apart by asking {@code TableBuildPlanner} again which
	 * plan the table had, judged against this host rather than the one that started the table).
	 */
	final void addIncrementalTable(final TableBox tableBox) {
		this.placeBound(tableBox, true);
	}

	private void placeBound(final IBox box, final boolean selfBreakingTable) {
		// Prevent page break checks (forceBreak, etc.) from interleaving with K-P accumulation;
		// if accumulating, finalize via legacy before checking.
		if (this.textSession != null) {
			this.textSession.abortToLegacy();
		}
		if (this.mode == MODE_NO_BREAK || this.breakDepth != -1) {
			super.addBound(box);
			this.notePlaced();
			return;
		}

		PageBreakMode pageBreakBefore, pageBreakAfter;
		switch (box.getPos().getType()) {
		case FLOW: {
			// Normal flow
			this.requireNoOpenTextBuilder("(no context)");
			final FlowPos pos = (FlowPos) box.getPos();
			pageBreakBefore = pos.pageBreakBefore;
			pageBreakAfter = pos.pageBreakAfter;
			// Page break due to clear
			while (this.breakByClear(pos))
				;
			break;
		}
		case FLOAT: {
			// Floating box
			final FloatPos pos = (FloatPos) box.getPos();
			pageBreakBefore = pos.pageBreakBefore;
			pageBreakAfter = pos.pageBreakAfter;
			break;
		}
		case ABSOLUTE: {
			// Absolute positioning
			super.addBound(box);
			this.notePlaced();
			return;
		}
		case TABLE: {
			pageBreakAfter = pageBreakBefore = PageBreakMode.AUTO;
			break;
		}
		default:
			throw new IllegalStateException();
		}

		// Check forced page break immediately before (floats/tables/replaced elements: the same decision as
		// startFlowBlock).
		if (this.breakBefore(box, pageBreakBefore, true)) {
			this.namedTransitionBreak();
		}

		super.addBound(box);
		if (!this.isRestyling()) {
			switch (box.getType()) {
			case TABLE:
				if (!selfBreakingTable) {
					this.breakTable((TableBox) box);
				}
				break;
			case BLOCK:
				if (box.getPos().getType() == PosType.FLOW && this.checksWholeBlocks()
						&& LayoutUtils.compare(this.pageAxis, this.getPageLimit()) > 0) {
					if (LOG.isLoggable(Level.FINE)) {
						LOG.fine("page break [interflow whole block]");
					}
					this.autoBreak();
				}
				break;
			case RESCUE:
				// 2026-07-25 (rescue splitting): rescue fragments pass through addBound
				// <b>only for float remainders</b> (normal-flow remainders
				// use the dedicated addRescueBound() entry point). Floats do not advance
				// the page-axis cursor, so no automatic page break check is needed here.
				assert box.getPos().getType() == PosType.FLOAT : box;
				break;
			case REPLACED: {
				if (box.getPos().getType() != PosType.FLOW) {
					break;
				}
				for (;;) {
					this.checkAbort();
					final double pageLimit = this.getPageLimit();
					if (LayoutUtils.compare(this.pageAxis, pageLimit) <= 0
							|| box.getParams().opacity == 0 && this.insideFittingBlock(pageLimit)) {
						break;
					}
					// Automatic page break
					if (LOG.isLoggable(Level.FINE)) {
						LOG.fine("page break [interflow image]");
					}
					if (!this.autoBreak()) {
						break;
					}
					continue;

				}
				break;
			}
			default:
				throw new IllegalStateException();
			}
		} else {
			if (box.getType() == BoxType.TABLE) {
				this.lastTableBox = (TableBox) box;
			}
		}

		this.notePlaced();
		this.canBreakBefore = true;
		this.interflowBreak = true;

		// Check forced page break immediately after.
		if (this.mode == MODE_PAGE_BREAK && pageBreakAfter == PageBreakMode.AVOID) {
			this.interflowBreak = false;
		}
		this.applyBreakAfter(box, pageBreakAfter);
	}

	/**
	 * Breaks the page inside a table just added to the flow until what remains fits (2026-10-08, extracted from
	 * {@link #addBound}). Each split replaces the remainder through {@code lastTableBox}, which the page break sets.
	 *
	 * <p>
	 * Exits, in the order of the original loop:
	 * </p>
	 * <ol>
	 * <li>a forced break in the table: break and continue with the remainder the break left in {@code lastTableBox}</li>
	 * <li>it fits</li>
	 * <li>no break point: {@code lastTableBox} stays {@code null}</li>
	 * <li>broken, but no remainder</li>
	 * <li>broken: continue with the remainder</li>
	 * </ol>
	 */
	private void breakTable(TableBox tableBox) {
		for (;;) {
			this.checkAbort();
			// Check forced table page breaks
			if (this.mode == MODE_PAGE_BREAK) {
				final TableForceBreakMode mode = this.firstTableForceBreak(tableBox);
				if (mode != null) {
					this.forceBreak(mode);
					tableBox = this.lastTableBox;
					continue;
				}
			}

			if (LayoutUtils.compare(this.pageAxis, this.getPageLimit()) <= 0) {
				return;
			}

			// Automatic page break
			if (LOG.isLoggable(Level.FINE)) {
				LOG.fine("page break [in table]");
			}
			this.lastTableBox = null;
			if (!this.autoBreak() || this.lastTableBox == null) {
				// No break point (table headers and footers may not fit), or no remainder
				return;
			}
			tableBox = this.lastTableBox;
		}
	}

	/**
	 * Places a visual rescue split remainder in the flow and breaks the page if it still
	 * overflows (introduced 2026-07-25).
	 *
	 * <p>
	 * The loop has the same structure as {@code case REPLACED} in {@code addBound()}.
	 * It <b>always</b> exits if {@code autoBreak()} returns {@code false} (no page break point),
	 * so it cannot loop forever here. {@code VisualRescuePlanner} structurally guarantees
	 * progress (each page break consumes a strictly positive amount).
	 * </p>
	 */
	@Override
	public void addRescueBound(final net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox box) {
		super.addRescueBound(box);
		if (!this.isRestyling() && this.mode != MODE_NO_BREAK && this.breakDepth == -1) {
			for (;;) {
				this.checkAbort();
				if (LayoutUtils.compare(this.pageAxis, this.getPageLimit()) <= 0) {
					break;
				}
				if (LOG.isLoggable(Level.FINE)) {
					LOG.fine("page break [rescue fragment]");
				}
				if (!this.autoBreak()) {
					break;
				}
			}
		}
		this.notePlaced();
		this.canBreakBefore = true;
		this.interflowBreak = true;
	}

	protected final void requireTextBlock() {
		if (this.mode != MODE_NO_BREAK && this.breakDepth == -1 && this.breakAfter != null) {
			// Check forced page break immediately before.
			// Page break from the preceding page-break-after
			if (this.mode == MODE_PAGE_BREAK) {
				this.forceBreak(this.breakAfter);
			} else {
				this.forceColumnBreakBefore(null, PageBreakMode.AUTO);
			}
		}
		if (this.mode != MODE_NO_BREAK && this.breakDepth == -1) {
			for (;;) {
				final double pageLimit = this.getPageLimit();
				if (TextBuilder.hasFirstLineBandInFragment(this, pageLimit)) {
					break;
				}
				if (!this.canFragmentAutomatically()) {
					this.dropFloatsWaitingOnSlide();
					break;
				}
				this.checkAbort();
				// Page float exclusions prevent the first line from fitting in the type area.
				// Before creating an empty TextBlockBox, use normal fragment splitting,
				// then recheck on the next page with its replaced page exclusions.
				final double savedPageAxis = this.pageAxis;
				this.pageAxis = pageLimit + 1;
				if (!this.autoBreak(true)) {
					this.pageAxis = savedPageAxis;
					break;
				}
				if (this.textBuilder != null) {
					// **Close the text block created by page break processing** (2026-09-17).
					// By the depth convention (OpenShape.of), the continuation always ends in open text, so resume
					// returns with the trailing TextBlockBox open. This point is reached when no text is open
					// (textBuilder==null), so that is **a text block (fragment) already closed earlier**.
					// The logical paragraph need not have ended:
					// flush() also temporarily closes text that has a continuation. The continuation arrives as the
					// event in the current call, at the new block created next. `endTextBlock()`, `breakByClear()`, and float splitting
					// loops all had this cleanup, but this page break alone lacked it.
					// super.requireTextBlock() then failed conversion because "the text builder remained open
					// at a block boundary" (six wild sweep cases: pages where page float
					// exclusions prevented the first line from fitting). Reusing it open is wrong:
					// the incoming control would enter the previous block, duplicating inline starts.
					this.endTextBlock();
				}
			}
		}
		super.requireTextBlock();
	}

	public final void flush() {
		// While K-P accumulates, only record flush events (inter-line page break checks
		// run when replay at session end passes through this method).
		if (this.textSession != null && this.textSession.recordFlush()) {
			return;
		}
		if (this.textBuilder == null) {
			// If the text block is empty (textBuilder has not been created),
			// flush does nothing. Same null guard as BlockBuilder.flush().
			// Reachable example: a `div` containing only a soft hyphen (U+00AD) directly.
			// StyledTextUnitizer creates a textShaper, but WordHyphenator
			// silently drops the Marker (hyphens:manual with no fontMetrics),
			// so no glyph/control reaches the builder; the shaper close chain
			// calls only flush(). BlockBuilder was fixed on 2026-07-24,
			// but this equivalent path remained unchanged (2026-07-25).
			return;
		}
		while (this.textBuilder.flush()) {
			// Line break occurred
			if (this.mode == MODE_NO_BREAK || this.breakDepth != -1) {
				continue;
			}

			// Check inter-line page breaks after a line break.
			TextBuilder tbb = this.textBuilder;
			double pageAxis = this.pageAxis;
			pageAxis += this.textBuilder.getPageAxis();
			if (pageAxis > 0) {
				this.canBreakBefore = true;
				this.interflowBreak = true;
			}

			// Automatic page break
			final double pageLimit = this.getPageLimit();
			if (LayoutUtils.compare(pageAxis, pageLimit) <= 0) {
				// No overflow yet
				continue;
			}
			if (this.insideFittingBlock(pageLimit) && !tbb.textBlockBox.lastLinePaintsVisibly()) {
				continue;
			}
			++this.widows;

			final BlockParams params = this.textBuilder.textBlockBox.getBlockParams();
			if (this.widows < Math.max(2, params.widows)) {
				// Insufficient widows
				continue;
			}

			if (!this.canFragmentAutomatically()) {
				// No more fragments can be created (multi-column layout exhausted its columns, or a slide).
				// Closing the text block here leaves it unable to reopen,
				// and this.textBuilder would be used while null. **Do not close it**;
				// let content overflow in place (2026-07-28).
				this.dropFloatsWaitingOnSlide();
				continue;
			}

			// Close the current fragment because the type area is full, not because the body has ended.
			// If SoftHyphen is at this fragment’s line end, materialize
			// hyphenate-character as for normal wrapping.
			super.endTextBlock(true);

			if (LOG.isLoggable(Level.FINE)) {
				LOG.fine("page break [interline]/" + pageAxis + "/" + this.widows);
			}
			final boolean broke = this.autoBreak();
			if (!broke || this.textBuilder == null) {
				// RootBuilder.pageBreak() returns false when the split target is KEEP/MOVE
				// and no page break point can be created. The original TextBuilder
				// has already been finalized into the current fragment by endTextBlock(),
				// so do not create an empty continuation TextBuilder. If another run actually arrives,
				// startTextRun() lazily creates it as usual. Even on a successful page break,
				// resume creates no TextBuilder if the split line has no remaining events.
				// In that case too, finish flush without synthesizing a nonexistent run.
				return;
			}

			// Restore TextRun
			this.textBuilder.startTextRun(tbb.fontStyle, tbb.fontMetrics);
		}
	}

	@Override
	void textBlockEnded(final double start) {
		if (this.pageAxis > start) {
			// Lines (collapsed white space between blocks makes none)
			this.notePlaced();
		}
		if (this.pageAxis > 0) {
			this.canBreakBefore = true;
			this.interflowBreak = true;
		}
	}

	/**
	 * Closing an unfragmented block of definite size restores the cursor to its own end. Until then, invisible
	 * overflow can stay in place. Look through anonymous blocks, but leave column breaks and replay alone.
	 */
	private boolean insideFittingBlock(final double pageLimit) {
		if (!(this instanceof RootBuilder) || this.isRestyling()) {
			return false;
		}
		boolean fits = false;
		for (int i = this.getFlowCount() - 1; i > 0; --i) {
			final Flow flow = this.getFlow(i);
			if (flow.box.getColumnCount() > 1) {
				return false;
			}
			if (!fits && flow.box instanceof FlowBlockBox block) {
				final WritingMode axis = block.getBlockParams().flow;
				if (block.isSpecifiedPageSize() && !block.isContinuation()
						&& LayoutUtils.compare(flow.pageAxis + flow.collapsedThrough + block.getInnerPageExtent(axis),
								pageLimit) <= 0) {
					fits = true;
				} else if (block.getBlockParams().opacity != 0 && block.getFrame().isVisible()) {
					// The growing block itself paints, even if its text does not.
					return false;
				}
			}
		}
		return fits;
	}

	public final void endTextBlock() {
		final double start = this.pageAxis;
		super.endTextBlock();
		this.textBlockEnded(start);
		if (this.restylesRowSplitItem() && this.relaysTextAlone() && this.lastClosedTextBlock() != null) {
			// A replay gave these lines: the next page need not ask it again (FlowContainer.keepsLines)
			this.lastClosedTextBlock().noteLaidOutAlone(this);
		}

		if (this.mode != MODE_NO_BREAK && this.breakDepth == -1) {
			double pageLimit = this.getPageLimit();
			if (!this.interflowBreak || LayoutUtils.compare(pageLimit, this.pageAxis) >= 0) {
				return;
			}
			// An inline reopened after a tall block may be empty, or it may carry visible text of its own.
			if (this.insideFittingBlock(pageLimit) && (this.lastClosedTextBlock() == null
					|| !this.lastClosedTextBlock().hasVisibleLineAfter(pageLimit - start))) {
				return;
			}
			// Automatic page break
			if (LOG.isLoggable(Level.FINE)) {
				LOG.fine("page break [after text]" + pageLimit + "/" + this.pageAxis);
			}
			if (this.autoBreak()) {
				if (this.textBuilder != null) {
					// Close the text block created by page break processing.
					this.endTextBlock();
				}
			}
		}
	}

	public final void endFlowBlock() {
		try (var retained = this.takeRetainedFlow()) {
			this.endBreakableFlowBlock();
		}
	}

	/** Whether the open column of a multicol holds floats that run past the page. */
	private boolean floatsPastPage(final Flow flow) {
		final net.zamasoft.foliojet.layout.box.content.Container owner = flow.box.getContainer();
		final net.zamasoft.foliojet.layout.box.content.FlowContainer column = owner instanceof net.zamasoft.foliojet.layout.box.content.ColumnsContainer columns
				? columns.getLastColumn()
				: owner instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer flows ? flows : null;
		if (column == null) {
			return false;
		}
		// In a wrapper only with no lines: a block with content in the column has its own breaks to come (a float in one
		// reached by this loop was laid out again and again and its text drawn 11 times, FloatProgressGuardTest)
		final double floatsEnd = LayoutUtils.compare(column.getContentSize(), 0) <= 0 ? column.nestedFloatingPageEnd()
				: column.floatingPageEnd();
		return LayoutUtils.compare(flow.pageAxis + floatsEnd, this.getPageLimit()) > 0;
	}

	private void endBreakableFlowBlock() {
		this.requireNoOpenTextBuilder("(no context)");
		assert !this.flowStack.isEmpty();
		Flow flow = (Flow) this.flowStack.get(this.flowStack.size() - 1);

		// Floats in a multicol are placed in the coordinates of the one band before the columns (classifyFloatPlacement)
		// and only a line below them reaches a break: a multicol ending in floats past the page stayed on it, off the
		// paper (2026-11-02). Do what that line would do.
		while (this.mode != MODE_NO_BREAK && this.breakDepth == -1 && flow.box.getColumnCount() > 1
				&& this.floatsPastPage(flow)) {
			this.checkAbort();
			this.pageAxis = this.getPageLimit() + 1;
			if (!this.autoBreak()) {
				break;
			}
			if (this.textBuilder != null) {
				this.endTextBlock();
			}
			flow = (Flow) this.flowStack.get(this.flowStack.size() - 1);
		}

		if (this.breakDepth == -1 && flow.box.canColumnBreak()) {
			// Break the page if the bottom border of the multi-column layout extends beyond the page.
			// Measure along the page axis: the physical height in vertical writing is the line axis, which made
			// portrait pages try a refused break at every close and missed real overflows on square or landscape
			// pages (writing-mode-column2.html, 2026-10-08).
			final double columnLimit = flow.pageAxis + flow.box.getInnerPageExtent(flow.box.getBlockParams().flow);
			// Calculate the bottom frame width.
			final double lastFrame = this.lastFrame(flow, 1);
			if (LayoutUtils.compare(columnLimit, this.getPageOwnerLimit() - lastFrame) > 0) {
				final BreakMode mode = new AutoBreakMode(flow.box, this.getPageOwnerLimit());
				final byte flags = IPageBreakableBox.FLAGS_FIRST | IPageBreakableBox.FLAGS_LAST;
				// A refused column break (no break point, Keep/Move) has still reset the pending break state
				// (beginBreak). Restore it, or the interflow check below is skipped and the multicol stays on this
				// page however far it overflows: fit sweep seed 12465506 (2026-10-08), a vertical-rl multicol whose
				// last child is a float after an orthogonal box wider than the paper put the whole document on one
				// page, off the paper; an in-flow block after the float made it break.
				final boolean interflow = this.interflowBreak;
				final boolean canBreak = this.canBreakBefore;
				final PageBreakMode pendingAfter = this.breakAfter;
				final java.util.EnumSet<FloatSide> pendingFloats = java.util.EnumSet.copyOf(this.breakFloats);
				if (!this.columnBreak(flow, mode, flags, lastFrame, 1)) {
					this.interflowBreak = interflow;
					this.canBreakBefore = canBreak;
					this.breakAfter = pendingAfter;
					this.breakFloats.addAll(pendingFloats);
				}
			}
		}

		boolean canBreakAfter = false;
		switch (flow.box.getType()) {
		case RESCUE:
			// 2026-07-25 (confirmed in rescue splitting): this checks
			// the first box in flowStack, the "container box" currently being closed.
			// Rescue fragments structurally cannot be pushed onto flowStack
			// (fragments are only placed in flows as indivisible leaves; they are never opened).
			// Thus this branch is unreachable. If it ever becomes reachable, explicitly add
			// the design rule that split edges have no decoration, so the fragment itself
			// never has a "border permitting a page break immediately after the boundary".
			throw new IllegalStateException("救済断片はコンテナとして開かれない: " + flow.box);
		case BLOCK:
			AbstractBlockBox blockBox = (AbstractBlockBox) flow.box;
			// Allow forced page-break-after immediately after the boundary.
			final WritingMode rootFlow = this.getRootBox().getBlockParams().flow;
			if (rootFlow.isVertical()) {
				// The end border: the left one in vertical-rl, the right one in vertical-lr (2026-10-26)
				if (!(rootFlow == WritingMode.LR ? blockBox.getFrame().frame.border.getRight()
						: blockBox.getFrame().frame.border.getLeft()).isNull()) {
					this.canBreakBefore = true;
					this.interflowBreak = true;
					canBreakAfter = true;
				}
			} else {
				if (!blockBox.getFrame().frame.border.getBottom().isNull()) {
					this.canBreakBefore = true;
					this.interflowBreak = true;
					canBreakAfter = true;
				}
			}
			if (blockBox instanceof net.zamasoft.foliojet.layout.box.PageAtomicBox) {
				// **Always enable the trailing overflow check when closing flex/grid**
				// (2026-08-17). Their content is built by TwoPass recording (MODE_NO_BREAK)
				// and takes the early return at the start of addBound(), so unlike normal blocks
				// they close without ever setting interflowBreak. For these boxes, whose bind advances
				// the cursor all at once, the following interflow check is
				// **the only automatic page break opportunity**. If preceding content leaves
				// the flag false (observed in the pandoc manual’s
				// .container{display:flex} after nav), the check is skipped,
				// piling the entire 130,000 pt body onto one page and overflowing off the sheet.
				// A preceding normal addBound makes it work by chance, so the document-structure
				// dependency obscures the defect.
				this.canBreakBefore = true;
				this.interflowBreak = true;
			}
			break;
		}
		if (this.mode != MODE_NO_BREAK && this.breakDepth == -1) {
			if (this.breakAfter == PageBreakMode.COLUMN && flow.box.getColumnCount() > 1) {
				// 2026-12-24: a column break pending after the last box of a multicol has no column to go to. Carried
				// past the multicol it broke the page before what follows (Chrome does nothing there).
				this.breakAfter = null;
			}
			// Check forced page breaks immediately before the trailing boundary.
			if (this.breakAfter != null && canBreakAfter && this.mode == MODE_PAGE_BREAK) {
				this.forceBreak(this.breakAfter);
			}
			// Split floating boxes inside the root box.
			if (this.flowStack.size() == 1) {
				while (!this.breakFloats.isEmpty()) {
					this.checkAbort();
					if (!this.canFragmentAutomatically()) {
						// No more fragments can be created (multi-column layout exhausted its columns, or a slide).
						// Exiting without clearing reservations causes an **infinite loop**
						// (only beginBreak() clears breakFloats).
						// Leave floats in the last column and let them overflow.
						// (2026-07-28)
						this.breakFloats.clear();
						break;
					}
					if (LOG.isLoggable(Level.FINE)) {
						LOG.fine("page break [floats]");
					}
					// Extend the height to ensure a split.
					this.pageAxis = this.getPageLimit() + 1;
					this.autoBreak();
					if (this.textBuilder != null) {
						// If a split float still overflows the next fragment, continuation replay
						// opens a text block and reserves breakFloats again.
						// The next loop iteration again breaks the column at a block boundary,
						// so close it immediately after each split, as in breakByClear().
						this.endTextBlock();
					}
				}
			}

			// Retrieve the flow object after the page break.
			flow = (Flow) this.flowStack.get(this.flowStack.size() - 1);
			if (this.textBuilder != null) {
				// Close the text block created by page break processing.
				this.endTextBlock();
			}
		}

		final RootBuilder footnoteRoot = flow.box.getColumnCount() > 1 ? this.getPageContext() : null;
		final boolean closesColumnOwner = footnoteRoot != null
				&& footnoteRoot.isEligibleFootnoteColumnOwner(this, flow.box);
		if (footnoteRoot != null) footnoteRoot.closeFootnoteColumn(flow.box);
		super.endFlowBlock();
		// An empty anchor block takes no room and leaves the page unbegun. Only the block's own frame: what it holds was
		// placed already (searching the descendants at every closing level of a deep nest would be quadratic).
		final boolean tookRoom = LayoutUtils
				.compare(flow.box.getPageExtent(this.getRootBox().getBlockParams().flow), 0) > 0;
		if (!this.placedOnPage && (tookRoom || flow.box.getFrame().isVisible())) {
			this.notePlaced();
		}
		if (tookRoom) {
			// A block that took room on this page may be followed by a forced break, as a line may: a break-after
			// moves an empty block of a height to a new page (startFlowBlock), and a break-before after it did nothing
			// (2026-11-26). Natural breaks (interflowBreak) stay as they were.
			this.canBreakBefore = true;
		}
		// After balance resolves the multi-column height, check whether the collected column notes fit.
		if (footnoteRoot != null && closesColumnOwner) footnoteRoot.settleRecoveredFootnotes(this.pageAxis);
		if (this.breakDepth != -1) {
			--this.breakDepth;
		}
		this.afterFlowBlockClosed(flow);

		if (this.mode != MODE_NO_BREAK && this.breakDepth == -1) {
			double pageLimit = closesColumnOwner ? this.getPageOwnerLimit() : this.getPageLimit();
			FlowBlockBox flowBox = (FlowBlockBox) flow.box;

			final FlowPos pos = (FlowPos) flowBox.getPos();
			if (pos.pageBreakAfter == PageBreakMode.AVOID) {
				this.interflowBreak = false;
			} else if (!this.interflowBreak && tookRoom
					&& LayoutUtils.compare(this.pageAxis - (this.poLastMargin + this.neLastMargin), pageLimit) > 0
					&& this.inksBeyondPage(flow, flowBox, pageLimit)) {
				// A block whose content paints past the page is content placed on it, as a line is (2026-12-15, round 62,
				// doctorville.co.kr): blocks holding only floats set no natural break, and after a page break three such
				// sections of a definite height that clip their overflow went on below the last page, off the paper.
				// Measured only past the page: the ink is searched through the descendants. The frames of the blocks do
				// not count, the absolutely positioned boxes only by their own content (2026-12-15, boursobank.com): an
				// empty white card and a section's white layer of position: absolute and height: 100%, cut in the
				// section's bottom padding,
				// broke there, and the next section, pushed past the next page, went whole to the page after, leaving
				// one blank.
				this.interflowBreak = true;
			}
			if (this.interflowBreak) {
				// If the lowest box’s bottom border extends beyond the page’s inner bottom edge
				// Automatic page break. **If the closed box is flex/grid (PageAtomicBox),
				// repeat until it fits** (2026-08-17). Previously this ran only once,
				// so an indivisible box spanning multiple pages, such as
				// a real document with body{display:flex;flex-direction:column},
				// received one rescue split, then its remainder stayed on page 2
				// without another check, leaving overflow at the end. Like the for(;;)
				// in TABLE addBound, this is the only automatic page break opportunity
				// for these boxes, so it must also handle repetition. Normal blocks have separate
				// per-line checks, so keep their single attempt (measurements confirmed that an unconditional
				// loop breaks blank-page suppression and existing fuzz behavior).
				// Exit when autoBreak returns false (for example, abandonment by the progress guarantee guard),
				// so the loop cannot run forever.
				final boolean repeat = flowBox instanceof net.zamasoft.foliojet.layout.box.PageAtomicBox
						|| this.resumedOverflow;
				for (;;) {
					final double pageAxis = this.pageAxis - (this.poLastMargin + this.neLastMargin);
					// A flex or grid whose items paint past the page breaks though its own box ends on it (2026-10-30,
					// fit sweep seed 49415336): its items are laid out apart and never took the cursor past the limit,
					// so content overflowing a definite size ran off the paper (Chrome carries it to the next page).
					if (LayoutUtils.compare(pageAxis, pageLimit) <= 0
							&& !(flowBox instanceof net.zamasoft.foliojet.layout.box.PageAtomicBox atomic
									&& atomic.isPageAtomicNow())
							|| !this.paintsBeyondPage(flow, flowBox, pageLimit)) {
						break;
					}
					if (flowBox.getBlockParams().flow == this.getRootBox().getBlockParams().flow
							&& this.insideFittingBlock(pageLimit) && flowBox.getContainer() instanceof FlowContainer content
							&& !content.hasVisibleOverflow(pageLimit - flow.pageAxis)) {
						break;
					}
					if (LOG.isLoggable(Level.FINE)) {
						LOG.fine("page break [interflow]" + "/" + flowBox.getParams().element);
					}
					this.checkAbort();
					this.resumedOverflow = false;
					if (!this.autoBreak() || !repeat || this.flowStack.isEmpty()) {
						// autoBreak can empty flowStack during a page break
						// (observed in fuzzing: retrieving from the empty stack causes IndexOutOfBounds).
						break;
					}
					// The limit of the page the remainder is on now (2026-10-10): left and right pages can differ.
					pageLimit = closesColumnOwner ? this.getPageOwnerLimit() : this.getPageLimit();
					// Retrieve the flow again after the page break (the split recreated it).
					// **Retrieve the box again too** (2026-08-19): the trailing box after splitting is
					// a continuation fragment (a different instance). The old reference (retained side)
					// already fits, so paintsBeyondPage returns false,
					// ending the check while the remainder still exceeds the sheet (observed in stripe-docs
					// with over 3,000 pt piled up at the end).
					flow = (Flow) this.flowStack.get(this.flowStack.size() - 1);
					flowBox = (FlowBlockBox) flow.box;
				}
			}

			// Check forced page break immediately after (AVOID already cleared interflowBreak
			// above).
			this.applyBreakAfter(flow.box, pos.pageBreakAfter);
		}
	}

	/**
	 * Hook immediately after closing a flow block and restoring {@link #breakDepth}.
	 * Does nothing by default. RootBuilder attempts to translate top floats on the current
	 * page before the inter-block overflow check.
	 *
	 * @param closed the flow of the block just closed (after any break, the fragment that closed)
	 */
	protected void afterFlowBlockClosed(final Flow closed) {
		// Do nothing for builders that do not own the whole page, such as ColumnBuilder.
	}

	protected void addStartFloat(IFloatBox box) {
		this.dropFloatsWaitingOnSlide();
		if (this.deferredByClear(box.getFloatPos().clear)) {
			this.commitFloatPlacement(this.deferByClear(box, FloatSide.START));
		} else {
			super.addStartFloat(box);
		}
	}

	protected void addEndFloat(IFloatBox box) {
		this.dropFloatsWaitingOnSlide();
		if (this.deferredByClear(box.getFloatPos().clear)) {
			this.commitFloatPlacement(this.deferByClear(box, FloatSide.END));
		} else {
			super.addEndFloat(box);
		}
	}

	/**
	 * Checks deferral due to clear (2026-07-23: unifies the
	 * switches duplicated in the old addStartFloat/addEndFloat). A float that clears
	 * an already deferred float is deferred to the next fragment without searching.
	 * No side effects.
	 */
	private boolean deferredByClear(final ClearMode clear) {
		switch (clear) {
		case ClearMode.NONE:
			return false;
		case ClearMode.START:
			return this.breakFloats.contains(FloatSide.START);
		case ClearMode.END:
			return this.breakFloats.contains(FloatSide.END);
		case ClearMode.BOTH:
			return !this.breakFloats.isEmpty();
		default:
			throw new IllegalStateException();
		}
	}

	/**
	 * Creates a placement plan for deferral due to clear (2026-07-23). Place at the fragment
	 * boundary (pageLimit) and send to the next fragment.
	 * No side effects; {@code commitFloatPlacement}'s {@code MOVE_BY_CLEAR} branch commits it.
	 */
	private FloatPlacementDelta deferByClear(final IFloatBox box, final FloatSide side) {
		final WritingMode progression = this.getRootBox().getBlockParams().flow;
		final double pageStart = this.getPageLimit();
		final double lineOffset = this.getFlow().lineAxis;
		return new FloatPlacementDelta(box, side,
				new AxisSpan(lineOffset, lineOffset + box.getLineExtent(progression)),
				new AxisSpan(pageStart, pageStart + box.getPageExtent(progression)), FloatCommitKind.MOVE_BY_CLEAR);
	}

	/**
	 * Returns whether this float is at the effective start of the current page/column.
	 *
	 * <p>
	 * Being at the start within its own owner is insufficient. Combine, from the outside inward,
	 * whether each open owner is the first flow of its parent fragment, matching the
	 * {@code FLAGS_FIRST && fragmentHead} condition used in splitting (2026-09-04).
	 * </p>
	 */
	final boolean isFloatAtFragmentStart(final double pageStart) {
		boolean ancestorsFirst = true;
		for (int i = 1; i < this.getFlowCount(); ++i) {
			final Flow parent = this.getFlow(i - 1);
			final Flow child = this.getFlow(i);
			// Boxes in flowStack are AbstractContainerBox, but those pushed as flows are
			// IFlowBox (FlowBlockBox); treat anything else as not at the start.
			ancestorsFirst = FloatMeasurement.isFragmentStart(ancestorsFirst,
					child.box instanceof net.zamasoft.foliojet.layout.box.IFlowBox childFlow
							&& parent.box.getContainer().isFirstFlow(childFlow));
			if (!ancestorsFirst) {
				return false;
			}
		}
		final Flow owner = this.getFlow();
		return FloatMeasurement.isFragmentStart(ancestorsFirst,
				LayoutUtils.compare(pageStart - owner.pageAxis, 0) <= 0);
	}

	/** How far the sheet reaches past the end of the page area: what overflows that far stays on the paper. */
	private double sheetPastPageArea() {
		final RootBuilder root = this.getPageContext();
		return root == null ? 0
				: root.getCurrentPageBox().getFrame().getFramePageEnd(this.getRootBox().getBlockParams().flow);
	}

	/** Effective end applied only to indivisible floats. Normally the fragment end itself. */
	protected double getUnsplittableFloatPageLimit() {
		return this.getPageLimit();
	}

	/**
	 * The element of a box as a message names it: its name, id and classes, like {@code div#main.note} (2026-12-24).
	 * The element itself printed its attributes by object identity, which names nothing and changes from run to run.
	 */
	private static String describeElement(final IBox box) {
		final net.zamasoft.foliojet.css.StructureElement element = box.getParams().element;
		if (element == null || element.lName() == null) {
			return "(anonymous box)";
		}
		final StringBuilder buff = new StringBuilder(element.lName());
		if (element.id() != null && !element.id().isEmpty()) {
			buff.append('#').append(element.id());
		}
		final String classes = element.atts() == null ? null : element.atts().getValue("class");
		if (classes != null) {
			for (final String name : classes.trim().split("\\s+")) {
				if (!name.isEmpty()) {
					buff.append('.').append(name);
				}
			}
		}
		return buff.toString();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * 2026-07-23: split the former
	 * {@code transferFloatToNextPage} (named as a predicate but with the side effect
	 * {@code breakFloats.add}) into this side-effect-free classification and
	 * {@link #recordBreakFloat}. Classification depends only on measured physical position
	 * (overflow beyond the fragment boundary and whether it is at page start).
	 * </p>
	 */
	@Override
	FloatCommitKind classifyFloatPlacement(final IFloatBox box, double pageStart) {
		if (this.mode == MODE_NO_BREAK || this.breakDepth != -1) {
			if (LOG.isLoggable(Level.FINE)) {
				LOG.fine("float placed unconditionally (no-break scope): " + box.getParams().element
						+ " mode=" + this.mode + " breakDepth=" + this.breakDepth + " builder=" + this.getClass().getSimpleName());
			}
			return FloatCommitKind.PLACED;
		}
		if (this.findColumnBreak() != null) {
			if (LOG.isLoggable(Level.FINE)) {
				LOG.fine("float placed unconditionally (column band): " + box.getParams().element + " builder="
						+ this.getClass().getSimpleName());
			}
			// Floats in multi-column layout (2026-07-26). The page axis here uses
			// **coordinates of the "band" before column splitting**, so comparison with the page limit
			// is meaningless: the band is supposed to be as long as the combined columns.
			//
			// The column’s {@link ColumnBuilder} classifies using its own limit (= column length).
			// If both record it, the root reservation remains even after the column handles it correctly,
			// causing the float splitting loop in {@link #endFlowBlock()} to
			// **create a page with nothing to draw**.
			//
			// Observed (2026-07-26, 6,000 seeds): trailing blank pages decreased from 47 cases to 32.
			// Measurements confirmed "band coordinates were compared with the page limit":
			// the same float was classified twice, at {@code pageStart=176.08}
			// (limit 190) on the root side and {@code pageStart=58.24} (limit 58.24)
			// on the column side.
			return FloatCommitKind.PLACED;
		}

		// 2026-07-28: this long checked only "box geometry" (getPageExtent).
		// **Even if the box fits on the page, its content can overflow the box and the sheet**.
		// This occurs for floats with explicit page-axis dimensions
		// (width in vertical writing, height in horizontal writing): content beyond the specified size
		// is still drawn with overflow:visible. Declaring it "fits" from geometry alone
		// does not reserve a split, so content extends off the sheet
		// **without a single page break** (local/shrink/strict-149858-min.html:
		// content of float:right;width:0pt reaches x=-145 on paper 120 pt wide).
		//
		// Only {@link #paintsNothingBeyondPage} is needed: "does the overflow contain anything
		// that remains on paper?" This is the correct measurement and can be smaller or larger than
		// geometry. The old geometry check merely duplicated cases where this measurement equaled
		// geometry (geometry>limit, measured<=limit uses the check below;
		// geometry<=limit, measured<=limit likewise returns PLACED).
		final WritingMode ownerFlow = this.getFlow().box.getBlockParams().flow;
		final double localStart = pageStart - this.getFlow().pageAxis;
		final boolean first = this.isFloatAtFragmentStart(pageStart);
		final BoxType boxType = box.getType();
		final PageBreakMode pageBreakInside = boxType == BoxType.BLOCK
				? ((AbstractContainerBox) box).getBlockParams().pageBreakInside
				: null;
		if (FloatMeasurement.isUnsplittable(boxType, FloatMeasurement.sameWritingAxis(ownerFlow, box),
				FloatMeasurement.clipsPageExtent(box), pageBreakInside, first)) {
			final double physicalPageLimit = this.getPageLimit();
			final double pageLimit = this.getUnsplittableFloatPageLimit();
			final double occupiedEnd = pageStart + FloatMeasurement.occupiedPageExtent(box, ownerFlow);
			if (LOG.isLoggable(Level.FINE)) {
				LOG.fine("unsplittable float: " + box.getParams().element + " pageStart=" + pageStart + " localStart="
						+ localStart + " first=" + first + " occupiedEnd=" + occupiedEnd + " pageLimit=" + pageLimit + " builder="
						+ this.getClass().getSimpleName());
			}
			if (LayoutUtils.compare(pageLimit, physicalPageLimit) < 0
					&& LayoutUtils.compare(occupiedEnd, pageLimit) > 0) {
				// Do not apply the painted-sliver tolerance to the actual placement band of a 2-D bottom float.
				// An atomic float cannot split in the middle; even a slight intrusion moves it intact.
				if (LOG.isLoggable(Level.FINE)) {
					LOG.fine("transfer unsplittable float before reserved bottom band: " + box.getParams().element);
				}
				return FloatCommitKind.MOVE_TO_NEXT;
			}
			if (first && (boxType != BoxType.BLOCK
					|| FloatMeasurement.fitsPageUnsplittable(occupiedEnd, pageLimit + this.sheetPastPageArea())
					|| !FloatMeasurement.fitsPageUnsplittable(occupiedEnd - pageStart, pageLimit))) {
				// Even if indivisible, retain it with overflow when at page start. Not a float of text that only the
				// frames before it keep from an empty page (triage §157): it goes on, or the head of its lines is lost
				// past the left edge of a vertical page.
				return FloatCommitKind.PLACED;
			}
			// Classify indivisible floats with the **same measure** as page-break-time {@code FloatSplitPlan.classify}:
			// occupied size = max(geometry, measured paint extent)
			// (2026-09-04). Looking only at painted extent marks an illustration whose margins alone
			// exceed the sheet (real cti.li document: orthogonal figure with `margin: 0 1.5em 1.2em`)
			// as PLACED here. After its exclusion area shortens lines, the page break
			// Moves it intact, leaving an empty footprint.
			if (FloatMeasurement.fitsPageUnsplittable(occupiedEnd, pageLimit)) {
				return FloatCommitKind.PLACED;
			}
			if (LOG.isLoggable(Level.FINE)) {
				LOG.fine("transfer unsplittable float: " + box.getParams().element);
			}
			return FloatCommitKind.MOVE_TO_NEXT;
		}
		if (this.paintsNothingBeyondPage(box, pageStart)) {
			return FloatCommitKind.PLACED;
		}
		final boolean record = !this.provisionalFloatClassification;
		if (first && this.getPageContext() != null
				&& !this.getPageContext().fragmentStartFloatSplitProgresses(box.getParams().element,
						FloatMeasurement.occupiedPageExtent(box, ownerFlow), record)) {
			// No shrinkage since the last page-start split means another split makes no progress.
			// Place it with overflow (RootBuilder.fragmentStartFloatSplitProgresses).
			if (!record) {
				return FloatCommitKind.PLACED;
			}
			LOG.warning("float does not shrink across pages; placed overflowing: " + describeElement(box));
			if (box instanceof net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBlock) {
				// Also inform page-break-time classification (FloatSplitPlan.classify). PLACED alone
				// allows another split at the actual page break, producing remainders of the same size.
				floatBlock.markSplitMakesNoProgress();
			}
			return FloatCommitKind.PLACED;
		}
		if (record && first && LayoutUtils.compare(pageStart, 0) > 0
				&& box instanceof net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBlock) {
			floatBlock.noteSheetOverrun(pageStart - this.sheetPastPageArea(), this.getPageLimit());
		}
		// Split only same-axis BLOCK floats (even avoid is splittable at page start).
		return FloatCommitKind.SPLIT_AT_BREAK;
	}

	/**
	 * Returns whether <b>the part of this float beyond the page contains nothing that
	 * remains on paper</b> (introduced 2026-07-26).
	 *
	 * <p>
	 * <b>The direct cause relevant to the absolute requirement "no unintended blank pages".</b>
	 * An overflowing float reserves a split, and the float splitting loop in
	 * {@link #endFlowBlock()} <b>always creates a page</b>. But when <b>only the box</b>
	 * overflows (content fits on this page, with no border/background), the fragment draws
	 * nothing and <b>merely adds one blank page</b>. Minimal example:
	 * </p>
	 *
	 * <pre>
	 * &lt;!-- 60x60 pt paper, writing-mode:vertical-rl --&gt;
	 * &lt;div style="float:left;width:79pt"&gt;T9&lt;/div&gt;
	 * </pre>
	 *
	 * <p>
	 * In vertical writing, {@code width} is on the page axis. Content "T9" fits on page 1,
	 * but the box overflows by 19 pt. Those 19 pt contain nothing.
	 * </p>
	 *
	 * <p>
	 * <b>Err on the conservative side</b>: treat any of the following as "paints" and
	 * split as before:
	 * </p>
	 * <ul>
	 * <li>Not a container (replaced elements, etc.; content cannot be queried)</li>
	 * <li>Visible border/background (the fragment has something to paint)</li>
	 * <li>Writing mode differs from page progression (page axes do not match, so cannot compare)</li>
	 * </ul>
	 *
	 * <p>
	 * <b>2026-07-27</b>: replaced {@code getContentSize()} with
	 * {@link Container#paintedPageEnd()} for measurement. {@code getContentSize()}
	 * <b>excludes nested floats</b>, so for boxes containing floats the check used to give up
	 * because it could not rule out something beyond the page. But generator documents
	 * commonly have <b>floats whose content is itself floats</b> (5 of 18 blank-page cases
	 * in a 20,000-document sweep). {@code paintedPageEnd()} correctly counts both nested
	 * floats and "space after content" in boxes without borders, so giving up is no longer needed.
	 * </p>
	 */
	private boolean paintsNothingBeyondPage(final IFloatBox box, final double pageStart) {
		final WritingMode progression = this.getRootBox().getBlockParams().flow;
		final double contentEnd = pageStart + box.paintedPageExtent(progression);
		// Treat overflow under 1 pt as "paints nothing" (2026-08-10).
		// Accumulated 0.75-step fractions from px→pt conversion could leave a visually meaningless sliver
		// (observed 0.5625 pt at pc.watch.impress.co.jp) beyond the page limit, triggering
		// a SPLIT reservation → forced page break from a later clear → relocation of the whole float
		// to the next page (when only an empty height box remained with no split point).
		// This moved the entire body down 1–2 pages. The check still measures painted extent
		// (paintedPageExtent), so small geometry with content extending off the sheet (the 2026-07-28
		// defect protected by OffPageFloatTest) still splits as before.
		return contentEnd - this.getPageLimit() < 1.0;
	}

	/**
	 * Returns whether the just-closed block <b>paints anything beyond the inner page end</b>
	 * (introduced 2026-07-27).
	 *
	 * <p>
	 * Inter-block automatic page breaks (interflow) in {@link #endFlowBlock()} previously checked
	 * only the <b>cursor position</b>, i.e. box geometry. Yet real cases have a box that extends
	 * beyond the page with nothing painted in the overflow. A typical example is multi-column
	 * height resolved larger than the available capacity, leaving 6 pt with neither content
	 * nor borders. A page break here produces a continuation fragment with <b>nothing to paint</b>,
	 * <b>merely adding one blank page</b> (violates css-break-3 §4.4:
	 * "each fragmentainer takes a nonzero amount of content").
	 * </p>
	 *
	 * <p>
	 * Uses the same principle and measurement as float {@link #paintsNothingBeyondPage}
	 * ({@link net.zamasoft.foliojet.layout.box.IBox#paintedPageExtent}).
	 * For boxes with borders/backgrounds or a different writing mode, keep using geometric
	 * dimensions (conservative: break the page).
	 * </p>
	 */
	/**
	 * Whether the content of a block inks past the page ({@code FlowContainer.inkedPageEnd}): the frames of its blocks
	 * left out, its absolutely positioned boxes counted only when their own content inks (2026-12-15; an empty white
	 * underlay of {@code height: 100%} made a blank page at boursobank). False for a block of another writing mode or
	 * whose content is not a flow (a flex or grid container breaks for itself).
	 */
	private boolean inksBeyondPage(final Flow flow, final FlowBlockBox flowBox, final double pageLimit) {
		final WritingMode progression = this.getRootBox().getBlockParams().flow;
		if (flowBox.getBlockParams().flow != progression
				|| !(flowBox.getContainer() instanceof FlowContainer content)) {
			return false;
		}
		final double end = content.inkedPageEnd();
		// Both the cursor saved on entry and the ink measurement start inside the frame.
		return LayoutUtils.compare(end, 0) > 0 && LayoutUtils.compare(flow.pageAxis + end, pageLimit) > 0;
	}

	private boolean paintsBeyondPage(final Flow flow, final FlowBlockBox flowBox, final double pageLimit) {
		final WritingMode progression = this.getRootBox().getBlockParams().flow;
		// A first block pulled over the preceding content belongs with it while its lines fit (2026-12-19,
		// bunny.net). A background on either block made the trailing padding trigger a cut back into the card.
		if (flowBox.getBlockParams().flow == progression && !flowBox.isSpecifiedPageSize()
				&& !(flowBox instanceof net.zamasoft.foliojet.layout.box.PageAtomicBox)
				&& flowBox.getContainer() instanceof FlowContainer content && content.firstBlockStartsBefore(0)
				&& LayoutUtils.compare(flow.pageAxis + flowBox.getInnerPageExtent(progression), pageLimit) <= 0
				// An inset can place an absolute descendant in the padding, past inkedPageEnd's inner extent.
				&& !content.hasAbsoluteDescendant()) {
			return this.inksBeyondPage(flow, flowBox, pageLimit);
		}
		final double painted = flowBox.paintedPageExtent(progression);
		if (LayoutUtils.compare(painted, 0) <= 0) {
			// A box that paints nothing cannot justify a page break, regardless of position.
			return false;
		}
		return LayoutUtils.compare(flow.pageAxis + painted, pageLimit) > 0;
	}

	@Override
	void recordBreakFloat(final FloatSide side) {
		this.breakFloats.add(side);
	}

	/**
	 * Lower bound on page-axis capacity from {@link #getPageLimit()} (made a constant on 2026-07-24).
	 */
	public static final double MIN_PAGE_LIMIT = 20;

	/** Capacity for content overflow, splits, and tables. At Root, includes reservations for the current column. */
	public double getPageLimit() {
		final AbstractContainerBox rootBox = this.getRootBox();
		final BlockParams params = rootBox.getBlockParams();
		double pageLimit = rootBox.getInnerPageExtent(params.flow);
		if (pageLimit < MIN_PAGE_LIMIT) {
			// Ignore page heights below 20 points.
			pageLimit = MIN_PAGE_LIMIT;
		}
		return pageLimit;
	}

	/** Basis for box dimensions and owner closure checks. A local ColumnBuilder uses its own capacity. */
	public double getPageOwnerLimit() {
		return this.getPageLimit();
	}

	public void forceBreak(PageBreakMode breakType) {
		this.forceBreak(new ForceBreakMode(this.getFlowBox(), breakType));
	}

	/**
	 * Forced page break
	 *  
	 * @param breakMode
	 */
	public void forceBreak(ForceBreakMode breakMode) {
		if (breakMode.breakType == PageBreakMode.COLUMN) {
			// Find a block that permits a column break.
			final ColumnBreakPoint columnBreak = this.findColumnBreak();
			if (columnBreak != null) {
				final double lastFrame = this.lastFrame(columnBreak.flow(), columnBreak.depth());
				// 2026-07-21: previously ignored the boolean returned by columnBreak()
				// and returned unconditionally. When newColumn() returned no-cut (null),
				// no column break occurred and, unlike autoBreak(), there was no PAGE fallback,
				// causing a silent no-op.
				// Use the same fallback rules as {@link #autoBreak()}.
				if (this.columnBreak(columnBreak.flow(), breakMode, IPageBreakableBox.FLAGS_FIRST, lastFrame,
						columnBreak.depth())) {
					return;
				}
				if (this.pageBreak(breakMode, IPageBreakableBox.FLAGS_FIRST)) {
					return;
				}
				throw new net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException(
						"forced column break produced no column and no page fallback");
			}
		}

		boolean breaked = this.pageBreak(breakMode, IPageBreakableBox.FLAGS_FIRST);
		assert breaked;
		this.requireNoOpenTextBuilder("(no context)");
	}

	/**
	 * Automatic page break
	 *  
	 * @return
	 */
	/** Boxes open at the break (flowStack boxes, outer → inner). */
	protected final java.util.List<net.zamasoft.foliojet.layout.box.IBox> openFlowBoxes() {
		final java.util.List<net.zamasoft.foliojet.layout.box.IBox> boxes = new java.util.ArrayList<>();
		if (this.flowStack != null) {
			for (final Flow flow : this.flowStack) {
				boxes.add(flow.box);
			}
		}
		return boxes;
	}

	private boolean autoBreak() {
		return this.autoBreak(false);
	}

	/** Whether the current automatic break comes from a first line that the page floats leave no room for. */
	private boolean firstLineBlockedByPageFloats;

	/**
	 * Breaks the column anyway when the automatic column break was refused, the page floats leave no room in it for
	 * the first line and the column paints nothing yet (2026-10-26: a float: top filling the upper column
	 * of a vertical two-column page sent the text to the next page and left the lower column empty; the empty column
	 * had nothing to cut, so the automatic break was refused). Only then: elsewhere a refused break falls back to the
	 * page as before (a column holding a float went on to the next page in fuzz-repro/first-line-break-reopens-closed-
	 * text.html, and breaking it moved the footnotes and a bottom float off their page).
	 */
	protected final boolean breakEmptyColumn(final Flow flow, final double lastFrame, final int depth) {
		// canColumnBreak() lets a multicol with a specified page-axis size add columns past column-count;
		// a column skipped only for the page floats must not.
		if (!this.firstLineBlockedByPageFloats || flow.box.getActualColumnCount() >= flow.box.getColumnCount()) {
			return false;
		}
		final net.zamasoft.foliojet.layout.box.content.Container owner = flow.box.getContainer();
		final net.zamasoft.foliojet.layout.box.content.Container column = owner instanceof net.zamasoft.foliojet.layout.box.content.ColumnsContainer columns
				? columns.getLastColumn()
				: owner;
		return !column.hasFloatings() && !column.paintsAnything() && this.columnBreak(flow,
				new ForceBreakMode(this.getFlowBox(), PageBreakMode.COLUMN), IPageBreakableBox.FLAGS_FIRST, lastFrame,
				depth);
	}

	/** @param firstLineBlocked whether the page floats leave no room for the first line here ({@link #breakEmptyColumn}) */
	private boolean autoBreak(final boolean firstLineBlocked) {
		final boolean saved = this.firstLineBlockedByPageFloats;
		this.firstLineBlockedByPageFloats = firstLineBlocked;
		try {
			return this.autoBreakContent();
		} finally {
			this.firstLineBlockedByPageFloats = saved;
		}
	}

	private boolean autoBreakContent() {
		if (DebugFlags.BREAK_TRACE) {
			System.err.println("[break] pageAxis=" + this.pageAxis + " flow="
					+ this.getFlowBox().getParams().element + " stack="
					+ (this.flowStack == null ? 0 : this.flowStack.size()));
		}
		byte flags = IPageBreakableBox.FLAGS_FIRST;
		// Find a block that permits a column break.
		final ColumnBreakPoint columnBreak = this.findColumnBreak();

		final BreakMode mode;
		if (this.flowStack == null || this.flowStack.size() <= 1) {
			mode = AutoBreakMode.withCapacity(this.getPageLimit()).withSheetOverrun(-this.sheetPastPageArea());
		} else {
			mode = new AutoBreakMode(this.getFlowBox(), this.getPageLimit()).withSheetOverrun(-this.sheetPastPageArea());
			flags |= IPageBreakableBox.FLAGS_LAST;
		}
		if (columnBreak != null) {
			final double lastFrame = this.lastFrame(columnBreak.flow(), columnBreak.depth());
			final boolean interflow = this.interflowBreak;
			final boolean canBreak = this.canBreakBefore;
			final PageBreakMode pendingAfter = this.breakAfter;
			if (this.columnBreak(columnBreak.flow(), mode, flags, lastFrame, columnBreak.depth())) {
				return true;
			}
			if (this.breakEmptyColumn(columnBreak.flow(), lastFrame, columnBreak.depth())) {
				return true;
			}
			if (!this.makesAutomaticPageBreaks()) {
				// A refused column break on a slide has no page break to fall back on: undo what its beginBreak() cleared,
				// as a refused page break leaves it (2026-10-24)
				this.interflowBreak = interflow;
				this.canBreakBefore = canBreak;
				this.breakAfter = pendingAfter;
				return false;
			}
		}
		return this.pageBreak(mode, flags);
	}

	protected abstract boolean pageBreak(BreakMode mode, byte flags);

	/** Whether {@link #pageBreak} makes automatic breaks: not on slides ({@link RootBuilder}, 2026-10-24). */
	protected boolean makesAutomaticPageBreaks() {
		return true;
	}

	/**
	 * On a slide, where content past the page area is not cut (no column break can take it), drops the floats waiting
	 * for a split, which never comes (2026-10-24). Asked between lines and before a first line, where the refused break
	 * used to drop them, and before a float is placed: kept, they deferred later clearing floats to the same place past
	 * the page limit (two {@code float:left; clear:both} spans in a paragraph, and two clearing floats right
	 * after a float taller than the slide, overlapped; the latter since 19147). Exhausted columns keep their behavior.
	 */
	private void dropFloatsWaitingOnSlide() {
		if (!this.makesAutomaticPageBreaks() && !this.canFragmentAutomatically()) {
			this.breakFloats.clear();
		}
	}

	/**
	 * Whether content past the fragment may be cut here automatically (2026-10-24): {@link #canFragmentFurther()}, but on
	 * slides only where a column break can take it ({@link RootBuilder}). Asked before a break between lines, before
	 * the first line and between float splits, which close the open text block or loop on the break; forced breaks and
	 * {@link #breaksPagesLive()} keep asking {@link #canFragmentFurther()}.
	 */
	protected boolean canFragmentAutomatically() {
		return this.canFragmentFurther();
	}

	/**
	 * Returns whether this builder <b>can still create a fragment (page/column)</b>
	 * (introduced 2026-07-28).
	 *
	 * <p>
	 * <b>"A requested page break always happens" is assumed throughout this file</b>,
	 * and violating it breaks something ({@code RootBuilder.pageBreak()} has long returned
	 * {@code false} for "no page break point"; the assumption itself was false).
	 * The inter-line page break in {@link #flush()} uses {@link #textBuilder} immediately
	 * afterward without checking, and the float splitting loop in {@link #endFlowBlock()}
	 * keeps running until {@code breakFloats} is empty. This hook <b>asks before jumping</b>,
	 * instead of checking {@code pageBreak()}'s result afterward and patching things up.
	 * </p>
	 *
	 * <p>
	 * Defaults to {@code true}: {@link RootBuilder} can create arbitrarily many sheets
	 * (if it cannot, {@code pageBreak()} returns {@code false}, handled by the caller as before).
	 * Only {@link ColumnBuilder} returns {@code false} when it exhausts {@code column-count}.
	 * </p>
	 */
	protected boolean canFragmentFurther() {
		return true;
	}

	/**
	 * Shared preparation for page/column breaks. Initializes pending split state that
	 * resets when crossing a fragment (page/column) boundary.
	 */
	protected final void beginBreak() {
		this.requireNoOpenTextBuilder("(no context)");
		this.breakFloats.clear();
		this.breakAfter = null;
		this.canBreakBefore = false;
		this.firstPage = false;
		this.interflowBreak = false;
		this.resumedOverflow = false;
	}

	/**
	 * Resets cursor state when advancing to the next fragment. Page and column breaks
	 * are the same operation: "the fragment container (fragmentainer) overflowed, so advance
	 * to the next fragment" (ARCHITECTURE.md §5). Centralize their reset here too.
	 *
	 * @param pageAxis page-axis cursor position in the new fragment
	 * @param lineAxis line-axis cursor position in the new fragment
	 */
	protected final void resetFragmentCursor(final double pageAxis, final double lineAxis) {
		this.pageAxis = pageAxis;
		this.lineAxis = lineAxis;
		this.poLastMargin = 0;
		this.neLastMargin = 0;
		this.widows = 0;
		this.floatings = null;
		this.noteFloatingsChanged();
	}

	/**
	 * Innermost flow allowing column breaks, and its depth.
	 */
	protected record ColumnBreakPoint(Flow flow, int depth) {
	}

	/**
	 * Finds the innermost flow on the stack that allows column breaks.
	 *
	 * @return null if no flow allows a column break
	 */
	protected final ColumnBreakPoint findColumnBreak() {
		if (this.flowStack == null) {
			return null;
		}
		for (int i = this.flowStack.size() - 1; i >= 0; --i) {
			final Flow flow = (Flow) this.flowStack.get(i);
			if (flow.box.canColumnBreak()) {
				return new ColumnBreakPoint(flow, this.flowStack.size() - i);
			}
		}
		return null;
	}

	/**
	 * Captures the relative open path for a COLUMN continuation (index 0 = owner)
	 * (introduced 2026-07-21; wired as of 2026-07-25).
	 * Handles both the normal path where the owner itself is in flowStack
	 * ({@link #findColumnBreak()}) and the path where {@code ColumnBuilder.contextFlow}
	 * is outside flowStack.
	 */
	private java.util.List<AbstractContainerBox> captureColumnOpenPath(final Flow breakFlow) {
		if (this.flowStack != null) {
			final int ownerIndex = this.flowStack.indexOf(breakFlow);
			if (ownerIndex >= 0) {
				final java.util.List<AbstractContainerBox> boxes = new java.util.ArrayList<>(
						this.flowStack.size() - ownerIndex);
				for (int i = ownerIndex; i < this.flowStack.size(); ++i) {
					boxes.add(((Flow) this.flowStack.get(i)).box);
				}
				return boxes;
			}
		}
		if (breakFlow == this.contextFlow) {
			final java.util.List<AbstractContainerBox> boxes = new java.util.ArrayList<>();
			boxes.add(breakFlow.box);
			if (this.flowStack != null) {
				for (final Object entry : this.flowStack) {
					boxes.add(((Flow) entry).box);
				}
			}
			return boxes;
		}
		throw new net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException(
				"column owner is neither in flowStack nor the contextFlow");
	}

	protected double lastFrame(Flow breakFlow, int depth) {
		// Calculate the bottom frame width.
		double lastFrame = 0;
		if (this.flowStack == null) {
			return lastFrame;
		}
		for (int i = this.flowStack.size() - depth; i >= 0; --i) {
			Flow flow = (Flow) this.flowStack.get(i);
			lastFrame += flow.box.getFrame().getFramePageEnd(breakFlow.box.getBlockParams().flow);
		}
		return lastFrame;
	}

	/**
	 * Performs a column break.
	 *  
	 * @param breakFlow
	 * @param mode
	 * @param flags
	 * @param depth
	 * @return
	 */
	protected boolean columnBreak(final Flow breakFlow, final BreakMode mode, byte flags, final double lastFrame,
			int depth) {
		// Builders without page context, such as table cell remeasurement, have no RootBuilder
		// to register/resume continuation fragments. There are multiple entry points, so use this
		// as the final shared barrier; return automatic column breaks as "no column break point".
		// Leave forced column breaks to the fail-closed check in forceBreak.
		if (this.getPageContext() == null) {
			this.beginBreak();
			return false;
		}
		// 2026-07-21: this COLUMN break path is independent of and bypasses
		// the BreakPlan mechanism in RootBuilder.pageBreak().
		// 2026-07-30: worklist unification retired the depth-64 exception guard;
		// only maximum-depth recording for observation remains.
		net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordOpenDepth(depth, true);
		net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordLastColumnOwnerColumnCount(breakFlow.box.getColumnCount());
		this.beginBreak();

		// 2026-07-21: capture the relative open path and verify that its depth
		// matches the depth parameter (it is also passed to the actual split, prepareColumnCut).
		final net.zamasoft.foliojet.layout.fragment.OpenPathScan columnScan;
		{
			final java.util.List<AbstractContainerBox> columnOpenPath = this.captureColumnOpenPath(breakFlow);
			if (columnOpenPath.size() != depth) {
				throw new net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException(
						"column open path size=" + columnOpenPath.size() + " does not match depth=" + depth);
			}
			columnScan = net.zamasoft.foliojet.layout.fragment.OpenPathScan.captureColumn(columnOpenPath, mode);
			columnScan.snapshot().firstBarrier()
					.ifPresent(barrier -> net.zamasoft.foliojet.layout.fragment.ContinuationStats
							.recordColumnCapabilityScanStop(barrier.reason()));
			// **Do not break columns if an open column cannot be restacked on resume** (2026-09-16).
			// Resume restacks only the approved prefix and columns supported by native multi-column descent.
			// `ContinuationCapability.MULTICOL` collectively means "not a plain FlowBlockBox",
			// including grid/flex boxes as well as real multi-column boxes. Pruning and continuing
			// while the former remain a barrier causes failures elsewhere later:
			// `endBreakableFlowBlock` accesses an empty stack, or a float loses its host
			// (wild sweep seeds 2375324 and 2678725).
			// Allow nested multi-column layout: native descent handles it (`MulticolWorklistScopeTest`).
			// Refusing the column break makes the caller fall back to a page break
			// (`autoBreak`/`forceBreak` receive false and call `pageBreak`).
			final java.util.Optional<net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot.CapabilityBarrier> barrier = columnScan
					.snapshot().firstBarrier();
			if (barrier.isPresent()) {
				final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot.OpenLevelDescriptor level = columnScan
						.snapshot().levels().get(barrier.get().openPathIndex());
				if (level.columnCount() <= 1) {
					if (LOG.isLoggable(Level.FINE)) {
						LOG.fine("column break declined: barrier at " + barrier.get().openPathIndex() + " is "
								+ level.boxClass().getSimpleName() + " (" + barrier.get().reason() + ")");
					}
					return false;
				}
			}
		}

		final double contentLimit = this.getPageLimit() - breakFlow.pageAxis - lastFrame;
		final double ownerExtent = this.getPageOwnerLimit() - breakFlow.pageAxis - lastFrame;

		// Determine whether this is at page start.
		if (LayoutUtils.compare(
				breakFlow.pageAxis - breakFlow.box.getFrame().getFramePageStart(breakFlow.box.getBlockParams().flow),
				0) > 0) {
			flags ^= IPageBreakableBox.FLAGS_FIRST;
		}

		final RootBuilder root = this.getPageContext();

		// 2026-07-21: split the collectable prefix of the relative open path
		// (PLAIN_FLOW only for automatic column breaks; always empty for forced breaks —
		// see ContinuationCapability.supportsColumnSplitThrough) as a typed
		// continuation. Forced column breaks always have an empty chain,
		// so this call is safe for any mode (same result as the old plan=null).
		final net.zamasoft.foliojet.layout.fragment.BreakPlan relativePlan = columnScan.toBreakPlan();
		final net.zamasoft.foliojet.layout.fragment.ColumnCutResult cutResult;
		// Snapshot open boxes during the split (do not rescue open boxes omitted from the plan either; OpenBoxes).
		try (var open = net.zamasoft.foliojet.layout.fragment.OpenBoxes.scope(this.openFlowBoxes())) {
			cutResult = breakFlow.box.prepareColumnCut(contentLimit, ownerExtent, mode, flags, relativePlan);
		}
		if (!(cutResult instanceof net.zamasoft.foliojet.layout.fragment.ColumnCutResult.Cut(
				final net.zamasoft.foliojet.layout.fragment.PreparedColumnCut prepared))) {
			// Keep/Move: no column break point (equivalent to null from the old newColumn()).
			return false;
		}

		// Preserve the order: validate → column commit → start executor
		// (validation failure can safely stop before committing to the owner).
		final net.zamasoft.foliojet.layout.fragment.ColumnContinuation continuation = root.prepareColumnContinuation(
				breakFlow.box.getBlockParams().flow, prepared, columnScan.snapshot());
		breakFlow.box.commitPreparedColumn(prepared);
		if (breakFlow.box.getActualColumnCount() > breakFlow.box.getColumnCount()) {
			ColumnBuilder.tellOverflow(root, breakFlow.box);
		}
		// Exclude local ColumnBuilders for balance/fixed-height multi-column layout from page column-break history.
		boolean pageColumn = true;
		for (LayoutStack stack = this; stack != null; stack = stack.getParentBuilder()) {
			if (stack instanceof ColumnBuilder) {
				pageColumn = false;
				break;
			}
		}
		if (pageColumn) root.columnCommitted(this, breakFlow, prepared);

		// Save the owner position before pruning for the post-resume depth check (below).
		final int ownerStackIndex = this.flowStack == null ? -1 : this.flowStack.indexOf(breakFlow);
		this.pruneFlowStackTo(breakFlow);
		this.resetFragmentCursor(breakFlow.pageAxis, breakFlow.lineAxis);
		// 2026-07-23: restack empty ledgers for retained
		// hidden flows (same as the rootless path).
		this.rebuildNoOverflowFloatingScopes();
		root.resumeColumn(this, continuation);
		// **Check relative open depth after resume** (2026-09-16). The PAGE path checks
		// "flowStack depth ≠ continuation depth" in `RootBuilder.pageBreak`, but column breaks
		// lacked the same check. Even when an open box became a closed remainder (rescue split)
		// and was not restacked, it returned true and continued. If the pre-break relative depth
		// is not restored, content ownership
		// and end-event correspondence are broken, so stop by failing closed.
		// Resume recreates the owner Flow, so identity lookup cannot find it
		// (calling `captureColumnOpenPath` again fails with "owner is in neither flowStack nor
		// contextFlow"). Count by index.
		final int resumedDepth = ownerStackIndex >= 0
				? (this.flowStack == null ? 0 : this.flowStack.size()) - ownerStackIndex
				: 1 + (this.flowStack == null ? 0 : this.flowStack.size());
		if (resumedDepth != depth) {
			throw new net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException(
					"column resume failed (relative open depth=" + resumedDepth + ", expected=" + depth
							+ ")\n  改段種別: " + mode + "\n  開き鎖の分類: "
							+ columnScan.snapshot().levels().stream()
									.map(l -> "[" + l.index() + "]" + l.boxClass().getSimpleName() + ":"
											+ (l.role() instanceof net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot.OpenLevelRole.Ancestor a
													? String.valueOf(a.capability())
													: "anchor"))
									.reduce((x, y) -> x + " / " + y).orElse("-"));
		}
		return true;
	}

	/** Prunes flowStack to {@code breakFlow} (discards flows inside the column break destination). */
	private void pruneFlowStackTo(final Flow breakFlow) {
		if (this.flowStack != null) {
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				final Flow flow = (Flow) this.flowStack.get(i);
				if (flow == breakFlow) {
					break;
				}
				this.flowStack.remove(i);
				// As endFlowBlock() does: resume's startFlowBlock() counts the flow again (2026-10-09)
				if (this.breakDepth != -1) {
					--this.breakDepth;
				}
			}
		}
	}
}
