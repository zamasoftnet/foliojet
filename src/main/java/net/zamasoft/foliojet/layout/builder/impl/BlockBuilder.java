package net.zamasoft.foliojet.layout.builder.impl;

import net.zamasoft.foliojet.layout.RetainedTextLimit;

import net.zamasoft.foliojet.layout.box.content.BreakToken;
import net.zamasoft.foliojet.layout.box.content.FloatMeasurement;
import net.zamasoft.foliojet.layout.box.content.FlowContainer;

import net.zamasoft.foliojet.layout.sizing.IntrinsicSizes;

import net.zamasoft.foliojet.layout.box.params.Fiducial;

import net.zamasoft.foliojet.layout.box.params.AutoPosition;

import net.zamasoft.foliojet.layout.box.params.Align;

import net.zamasoft.foliojet.layout.box.params.FloatSide;

import net.zamasoft.foliojet.layout.box.params.OverflowMode;

import net.zamasoft.foliojet.layout.box.params.ClearMode;

import net.zamasoft.foliojet.layout.box.params.WritingMode;

import net.zamasoft.foliojet.layout.constraint.AxisSpan;
import net.zamasoft.foliojet.layout.constraint.ExclusionSpace;
import net.zamasoft.foliojet.layout.constraint.FloatExclusion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.AbstractStaticBlockBox;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IFloatBox;
import net.zamasoft.foliojet.layout.box.IFlowBox;
import net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox;
import net.zamasoft.foliojet.layout.box.impl.FlexItemBox;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.impl.TableBox;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Columns;
import net.zamasoft.foliojet.layout.box.params.FloatPos;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.PosType;
import net.zamasoft.foliojet.layout.box.params.Insets;

import net.zamasoft.foliojet.layout.builder.Builder;
import net.zamasoft.foliojet.layout.builder.InlineQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineAbsoluteQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineReplacedQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineStartQuad;
import net.zamasoft.foliojet.layout.builder.LayoutContext;
import net.zamasoft.foliojet.layout.builder.LineClampState;
import net.zamasoft.foliojet.layout.builder.LayoutStack;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.foliojet.layout.part.AbsoluteRectFrame;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.pdfg2d.gc.font.FontMetrics;
import net.zamasoft.pdfg2d.gc.font.FontStyle;
import net.zamasoft.pdfg2d.gc.text.TextControl;
import net.zamasoft.foliojet.layout.util.DebugFlags;

public class BlockBuilder implements Builder, LayoutContext {
	private static final Logger LOG = Logger.getLogger(BlockBuilder.class.getName());

	protected LayoutStack layoutStack;

	protected Flow contextFlow;

	/**
	 * Stack of containing blocks.
	 */
	protected List<Flow> flowStack = null;

	protected TextBuilder textBuilder = null;

	private RetainedTextLimit.Scope retainedContext;
	private RetainedTextLimit.Scope retainedRoot;
	private java.util.Map<Integer, RetainedTextLimit.Scope> retainedFlows;

	/** Container-owned paragraph event queue, created only when enabled. */
	private net.zamasoft.foliojet.layout.text.bidi.BidiParagraphLayout.Session bidiParagraph;

	/** See {@link #lastClosedTextBlock()}. */
	private net.zamasoft.foliojet.layout.box.impl.TextBlockBox closedTextBlock;

	/**
	 * Text run currently open in the upstream {@code GlyphHandler}.
	 *
	 * <p>Fragmentation between lines may close {@link #textBuilder}, while the same run in the shaper
	 * can continue sending glyphs. In that case, the next glyph lazily reopens a new {@link TextBuilder}
	 * and run, so the run's font state is retained independently of the builder's lifetime.</p>
	 */
	private FontStyle openRunFontStyle = null;
	private FontMetrics openRunFontMetrics = null;

	/**
	 * Checks that <b>no text builder remains open</b> at a block boundary
	 * (2026-07-26, promoted from an assertion to fail-closed behavior).
	 *
	 * <p>
	 * Measurements confirmed that violating this invariant <b>silently loses content in production</b>:
	 * with assertions disabled, random-generation strict seed 890 converted successfully while losing
	 * three paragraphs (an entire {@code column-count:3} block) from the output.
	 * With assertions enabled, the same document fails explicitly.
	 * </p>
	 *
	 * <p>
	 * For securities reports and similar documents, incorrect output is far more dangerous than no output,
	 * so <b>throw an exception in both tests and production</b>. The check is a null comparison with
	 * zero cost. The depth check in {@code RootBuilder.pageBreak} was promoted for the same reason
	 * on 2026-07-21; this is the second such change.
	 * </p>
	 *
	 * @param context context to include in the exception message (element, etc.)
	 */
	protected final void requireNoOpenTextBuilder(final Object context) {
		if (this.textBuilder != null) {
			throw new net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException(
					"text builder still open at a block boundary: " + context);
		}
	}

	/**
	 * Accumulation session for Knuth-Plass line breaking ({@code text-wrap-style: pretty})
	 * (2026-07-23). Started by {@link #requireTextBlock()} only when opted in and the
	 * paragraph is eligible. During recording, accumulates text events instead of delivering them to
	 * {@link #textBuilder}. Always null in the default (legacy) mode, preserving behavior.
	 */
	TotalFitSession textSession = null;

	/**
	 * Continuation state of the next text block.
	 */
	protected BreakToken breakToken = BreakToken.NONE;

	/**
	 * Whether an in-flow block ended in the current flow since its last text block, so that the next text block begins
	 * a paragraph of its own (an anonymous block box) though {@link #breakToken} says it is in the middle of the flow:
	 * text-indent and ::first-line stay off it, text-wrap: balance and pretty lay it out as a paragraph (2026-12-15,
	 * cti.li: the title after a {@code display: block} label in a chapter heading kept a single character on its last
	 * line).
	 */
	private boolean paragraphAfterBlock = false;

	protected double poLastMargin = 0, neLastMargin = 0;

	/**
	 * Position of the normal-flow box being placed, relative to the context box.
	 */
	protected double lineAxis = 0, pageAxis = 0;

	/**
	 * Floating boxes to add at the start of the next line or flow.
	 */
	protected List<IFloatBox> toAddFloatings = null;

	/**
	 * Floating boxes already added.
	 */
	protected List<Floating> floatings = null;
	/** Independent float registries created by overflow:hidden or writing-mode changes. */
	private List<List<Floating>> noOverflowFloatings = null;
	/** Flow boxes owning those registries, in the same order as {@link #noOverflowFloatings}. */
	private List<AbstractContainerBox> independentFloatScopeOwners = null;

	/**
	 * Whether a multi-column box was opened in this builder (2026-10-27): its floats stay in the registry where they
	 * were before balancing, so they do not measure the root ({@link #floatContainingPageExtent}).
	 */
	private boolean multicolFlows = false;

	/**
	 * Generation counter for the {@link #floatings} registry (2026-07-24: eliminates the O(N)
	 * snapshot rebuild per query). Every registry mutation
	 * entry point calls {@link #noteFloatingsChanged()} to increment it:
	 * <ul>
	 * <li>{@link #addFloating(LayoutContext.Floating)}: adds an entry</li>
	 * <li>{@link #addFloating(IFloatBox)}: stable {@code FLOAT_COMP} sort (order affects
	 * {@code FloatExclusion.order} and snapshot content)</li>
	 * <li>{@link #endFlowBlock()}: {@code removeAll} when popping an overflow:hidden scope</li>
	 * <li>{@code BreakableBuilder.resetFragmentCursor()}: registry reset at a fragment boundary
	 * ({@code floatings = null})</li>
	 * </ul>
	 * Each {@link LayoutContext.Floating} entry is immutable, with all fields final. The snapshot's
	 * {@code box.getFloatPos().floating} also never changes after registry insertion
	 * ({@code StyleBuilder} and {@code FloatPosTemplate} write only during construction, before layout).
	 * Thus, counting only list additions, removals, and reordering in the generation is sufficient.
	 */
	private int floatingsGeneration = 0;

	/** Cache for {@link #snapshotExclusions()} (immutable, so it can be shared). */
	private ExclusionSpace cachedExclusions = null;

	/**
	 * Number of times {@link #startFlowBlock} narrowed a box around a page-float band (2026-10-05).
	 * RootBuilder uses this to distinguish whether a placed grid/flex narrowed to avoid the band or entered it.
	 */
	int pageFloatNarrowings = 0;

	/** Generation at which {@link #cachedExclusions} was built. */
	private int cachedExclusionsGeneration = -1;

	/**
	 * Records a change to the {@link #floatings} registry (generation-cache invalidation).
	 * Always call this when adding a mutation operation: a missed call creates a stale snapshot and
	 * an actual behavior bug. When in doubt, err on the safe side (an extra increment only causes
	 * more rebuilds; correctness is preserved).
	 */
	final void noteFloatingsChanged() {
		++this.floatingsGeneration;
		this.cachedExclusions = null;
	}

	/**
	 * Translates the normal float registry and the float registries shared by each independent BFC
	 * along the page axis. The same {@link Floating} can appear with identical identity in multiple
	 * registries, so creates the identity-based old → new mapping only once and replaces every reference
	 * with the same new instance. Preserves aliases across registries while also invalidating the
	 * exclusion-area snapshot cache.
	 *
	 * @param dy translation along the page axis
	 */
	public final void shiftFloatLedgers(final double dy) {
		final java.util.IdentityHashMap<Floating, Floating> shifted = new java.util.IdentityHashMap<>();
		if (this.floatings != null) {
			for (final Floating floating : this.floatings) {
				shifted.put(floating, floating.shiftedPageAxis(dy));
			}
		}
		if (this.noOverflowFloatings != null) {
			for (final List<Floating> ledger : this.noOverflowFloatings) {
				for (final Floating floating : ledger) {
					shifted.computeIfAbsent(floating, key -> key.shiftedPageAxis(dy));
				}
			}
		}
		if (this.floatings != null) {
			this.replaceShiftedFloatings(this.floatings, shifted);
		}
		if (this.noOverflowFloatings != null) {
			for (final List<Floating> ledger : this.noOverflowFloatings) {
				this.replaceShiftedFloatings(ledger, shifted);
			}
		}
		this.noteFloatingsChanged();
	}

	/**
	 * Returns the maximum page-axis end in the currently active normal float registry and the registries
	 * of open independent BFCs. Only the maximum is needed, so duplicate identities do not affect the
	 * result even if an entry appears in both.
	 *
	 * @return 0 if no floats are placed; otherwise, their maximum page-axis end
	 */
	protected final double maxActiveFloatingPageEnd() {
		double pageEnd = 0;
		if (this.floatings != null) {
			for (final Floating floating : this.floatings) {
				pageEnd = Math.max(pageEnd, floating.pageEnd);
			}
		}
		if (this.noOverflowFloatings != null) {
			for (final List<Floating> ledger : this.noOverflowFloatings) {
				for (final Floating floating : ledger) {
					pageEnd = Math.max(pageEnd, floating.pageEnd);
				}
			}
		}
		return pageEnd;
	}

	/**
	 * The inner page-axis size the root box takes to hold its floats when it establishes an independent formatting
	 * context (CSS 2.1 §10.6.7; 2026-10-27, for the flex and grid items bound at the root of their own builder): its
	 * floats' end where its size is not definite, within its max size if {@code withinMax} (not for a flex base size);
	 * its inner size otherwise or when larger. Not with multi-column boxes, whose floats keep their places before
	 * balancing.
	 */
	final double floatContainingPageExtent(final boolean withinMax) {
		final AbstractContainerBox box = (AbstractContainerBox) this.contextFlow.box;
		final BlockParams params = box.getBlockParams();
		final double inner = box.getInnerPageExtent(params.flow);
		if (box.isSpecifiedPageSize() || this.multicolFlows || box.getColumnCount() > 1 || params.columns.count >= 2) {
			return inner;
		}
		double end = this.maxActiveFloatingPageEnd();
		if (withinMax && params.maxSize.getPageType(params.flow) == LengthType.ABSOLUTE) {
			double max = params.maxSize.getPageLength(params.flow);
			if (params.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX) {
				max -= box.getFrame().getBorderPageExtent(params.flow);
			}
			end = Math.min(end, max);
		}
		return Math.max(inner, end);
	}

	private void replaceShiftedFloatings(final List<Floating> ledger,
			final java.util.IdentityHashMap<Floating, Floating> shifted) {
		for (int i = 0; i < ledger.size(); ++i) {
			final Floating replacement = shifted.get(ledger.get(i));
			if (replacement != null) {
				ledger.set(i, replacement);
			}
		}
	}

	/**
	 * Translates the page-axis positions of open normal flows and the current cursor by the same amount.
	 * Preserves each flow's box, line-axis position, frame amount, and {@code line-clamp} state.
	 * {@link #contextFlow} is the page's own {@code (0, 0)} reference outside flowStack and is not moved.
	 *
	 * @param dy translation along the page axis
	 */
	public final void shiftFlowStack(final double dy) {
		if (this.flowStack != null) {
			for (int i = 0; i < this.flowStack.size(); ++i) {
				this.flowStack.set(i, this.flowStack.get(i).shiftedPageAxis(dy));
			}
		}
		this.pageAxis += dy;
	}

	/**
	 * Sorts floating boxes by their page-direction bottom edge, starting nearest the page start.
	 */
	private static Comparator<Object> FLOAT_COMP = new Comparator<Object>() {
		public int compare(Object o1, Object o2) {
			double a, b;
			if (o1 instanceof LayoutContext.Floating) {
				LayoutContext.Floating c1 = (LayoutContext.Floating) o1;
				a = c1.pageEnd;
			} else {
				Double c1 = (Double) o1;
				a = c1.doubleValue();
			}
			if (o2 instanceof LayoutContext.Floating) {
				LayoutContext.Floating c2 = (LayoutContext.Floating) o2;
				b = c2.pageEnd;
			} else {
				Double c2 = (Double) o2;
				b = c2.doubleValue();
			}
			return (a > b) ? 1 : ((a == b) ? 0 : -1);
		}
	};

	public BlockBuilder(LayoutStack layoutStack, AbstractContainerBox contextBox) {
		this.layoutStack = layoutStack;
		if (contextBox != null) {
			this.contextFlow = new Flow(contextBox, 0, 0);
			if (!(this instanceof ColumnBuilder) && retainsFlowContent(contextBox)) {
				this.retainedRoot = this.enterRetained(contextBox);
			}
		}
	}

	private static boolean retainsFlowContent(final AbstractContainerBox box) {
		return box instanceof net.zamasoft.foliojet.layout.box.impl.GridBox
				|| box instanceof net.zamasoft.foliojet.layout.box.impl.FlexBox
				|| (box.getColumnCount() > 1 && box.getBlockParams().columns.fill == Columns.FILL_BALANCE);
	}

	private RetainedTextLimit.Scope enterRetained(final AbstractContainerBox box) {
		final RetainedTextLimit limit = RetainedTextLimit.get(this);
		return limit == null ? null : limit.enter(RetainedTextLimit.elementName(box.getParams(), "block"));
	}

	private void beginRetainedContext(final AbstractContainerBox box) {
		this.retainedContext = this.retainedRoot == null ? this.enterRetained(box) : this.retainedRoot;
		this.retainedRoot = null;
	}

	/** The caller closes fixed-width independent builders in finally after placing them in the parent. */
	public void finishRetainedContext() {
		if (this.retainedContext != null) {
			this.retainedContext.close();
			this.retainedContext = null;
		}
	}

	public Builder getParentBuilder() {
		return (Builder) this.layoutStack;
	}

	public AbstractContainerBox getFixedWidthContextBox() {
		AbstractContainerBox box = this.getRootBox();
		if (box.getBlockParams().size.getWidthType() != LengthType.AUTO) {
			if (!box.getBlockParams().size.getWidthType().needsReference() || !box.getType().isTableInternal()) {
				return box;
			}
		}
		// Absolute boxes sized on the page axis by both ends (2026-10-04): the reference for inner % sizes.
		if (box instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox absolute
				&& absolute.getBlockParams().flow.isVertical() && absolute.isPageAxisDefinite()) {
			return box;
		}
		if (this.layoutStack == null) {
			return null;
		}
		switch (box.getPos().getType()) {
		case FLOW:
		case FLOAT:
		case INLINE:
		case TABLE_CELL:
			return this.layoutStack.getFixedWidthFlowBox();

		case ABSOLUTE:
			return this.layoutStack.getFixedWidthContextBox();
		default:
			throw new IllegalStateException();
		}
	}

	/**
	 * A grid item whose height is a percentage: it resolves against the grid area, which the rows size only after the
	 * item is laid out, so its content sees the height as auto (2026-12-05). Taken as the reference, its height of 0
	 * so far made an image of height: 100% inside 0 by 0 (the figure thumbnails of frontiersin.org); Chrome gives the
	 * image its own size.
	 */
	private static boolean indefiniteGridItemHeight(final AbstractContainerBox box) {
		return box instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox
				&& !box.getBlockParams().flow.isVertical()
				&& box.getBlockParams().size.getHeightType().needsReference() && !box.isSpecifiedPageSize();
	}

	public AbstractContainerBox getFixedHeightContextBox() {
		AbstractContainerBox box = this.getRootBox();
		if (box.getBlockParams().size.getHeightType() != LengthType.AUTO) {
			if (!box.getBlockParams().size.getHeightType().needsReference() || !box.getType().isTableInternal()) {
				if (!indefiniteGridItemHeight(box)) {
					return box;
				}
			}
		}
		// Absolute boxes sized on the page axis by both ends (2026-10-04): the reference for inner % sizes.
		if (box instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox absolute
				&& !absolute.getBlockParams().flow.isVertical() && absolute.isPageAxisDefinite()) {
			return box;
		}
		if (this.layoutStack == null) {
			return null;
		}
		switch (box.getPos().getType()) {
		case FLOW:
		case FLOAT:
		case INLINE:
		case TABLE_CELL:
			return this.layoutStack.getFixedHeightFlowBox();

		case ABSOLUTE:
			return this.layoutStack.getFixedHeightContextBox();
		default:
			throw new IllegalStateException(String.valueOf(box.getClass()));
		}
	}

	public double getFixedWidth() {
		double frameWidth = 0;
		if (this.flowStack != null) {
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				Flow flow = (Flow) this.flowStack.get(i);
				BlockParams params = flow.box.getBlockParams();
				frameWidth += flow.box.getFrame().getFrameWidth();
				if (!params.flow.isVertical()) {
					// Horizontal writing
					return flow.box.getWidth() - frameWidth;
				}
				if (flow.box.isSpecifiedPageSize()) {
					// Width is specified.
					return flow.box.getWidth() - frameWidth;
				}
			}
		}
		// Use the context's inner size (2026-10-05). getWidth included page margins, so horizontal tables in vertical writing
		// used paper width and overflowed the type area. Height/TwoPassBlockBuilder already used inner sizes.
		AbstractContainerBox box = this.getFixedWidthContextBox();
		return box == null ? 0 : box.getInnerWidth() - frameWidth;
	}

	public AbstractContainerBox getFixedWidthFlowBox() {
		if (this.flowStack != null) {
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				Flow flow = (Flow) this.flowStack.get(i);
				BlockParams params = flow.box.getBlockParams();
				if (!params.flow.isVertical()) {
					// Horizontal writing
					return flow.box;
				}
				if (flow.box.isSpecifiedPageSize()) {
					// Width is specified.
					return flow.box;
				}
			}
		}
		return this.getFixedWidthContextBox();
	}

	public AbstractContainerBox getFixedHeightFlowBox() {
		if (this.flowStack != null) {
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				final Flow flow = (Flow) this.flowStack.get(i);
				final BlockParams params = flow.box.getBlockParams();
				if (params.flow.isVertical()) {
					// Vertical writing
					return flow.box;
				}
				if (flow.box.isSpecifiedPageSize()) {
					// Width is specified.
					return flow.box;
				}
			}
		}
		return this.getFixedHeightContextBox();
	}

	public double getFixedHeight() {
		double frameHeight = 0;
		if (this.flowStack != null) {
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				Flow flow = (Flow) this.flowStack.get(i);
				BlockParams params = flow.box.getBlockParams();
				frameHeight += flow.box.getFrame().getFrameHeight();
				if (params.flow.isVertical()) {
					// Vertical writing
					return flow.box.getHeight() - frameHeight;
				}
				if (flow.box.isSpecifiedPageSize()) {
					// Width is specified.
					return flow.box.getHeight() - frameHeight;
				}
			}
		}
		AbstractContainerBox box = this.getFixedHeightContextBox();
		return box == null ? 0 : box.getInnerHeight() - frameHeight;
	}

	/**
	 * Page context (root builder). <b>May be absent</b>: builders for table-cell relayout
	 * (created by {@code TableRowBox} via {@code new BlockBuilder(null, ...)}) are not tied to a type area.
	 * Callers already allow null (e.g., the "relayout builder without page context" branch of
	 * {@code optimizedTextEnabled}); only this method was not null-safe
	 * (2026-08-02, discovered by an NPE during the sweep).
	 */
	public RootBuilder getPageContext() {
		return this.layoutStack == null ? null : this.layoutStack.getPageContext();
	}

	final void noteBidiLine(final net.zamasoft.foliojet.layout.box.impl.TextBlockBox block,
			final net.zamasoft.foliojet.layout.box.AbstractLineBox line) {
		if (this.bidiParagraph == null) {
			this.bidiParagraph = new net.zamasoft.foliojet.layout.text.bidi.BidiParagraphLayout.Session();
		}
		this.bidiParagraph.line(block, line);
	}

	final void seedBidiReplayPrefix(
			final net.zamasoft.foliojet.layout.text.bidi.BidiReplayPrefix prefix) {
		if (prefix.isEmpty()) {
			return;
		}
		if (this.bidiParagraph == null) {
			this.bidiParagraph = new net.zamasoft.foliojet.layout.text.bidi.BidiParagraphLayout.Session();
		}
		this.bidiParagraph.replayPrefix(prefix);
	}

	final void resolveBidiParagraph(final BlockParams params) {
		if (this.bidiParagraph == null) {
			return;
		}
		this.bidiParagraph.resolve(params);
		this.bidiParagraph = null;
	}

	/** Does not end the paragraph at a page break; generates only the finalized page's drawing tree ahead of time. */
	final void previewBidiParagraph(final BlockParams params) {
		if (this.bidiParagraph != null) {
			this.bidiParagraph.preview(params);
		}
	}

	/**
	 * <b>Cooperative interruption point</b> (added 2026-07-27). Called at the start of long-running loops.
	 *
	 * <p>
	 * <b>Page boundaries alone are insufficient.</b> The only way to stop a conversion externally is
	 * {@code abort()}, which merely sets a flag; nothing happens unless the engine reads it.
	 * Previously, it was read only in {@code UserAgent.nextPage()}, at page boundaries, so
	 * <b>documents whose single-page processing never finished could never be stopped</b>.
	 * </p>
	 *
	 * <p>
	 * Checks only {@code ABORT_FORCE}. {@code ABORT_NORMAL} means "stop cleanly at the next page boundary",
	 * so it must not trigger in the middle of a page.
	 * </p>
	 */
	protected final void checkAbort() {
		// Builders without page context (for table-cell relayout) have no object from which
		// to read the abort flag. Loops requiring external interruption run on the type-area
		// side, so this can be a no-op (2026-08-02, sweep NPE).
		final RootBuilder root = this.getPageContext();
		if (root == null) {
			return;
		}
		root.getPageGenerator().getUserAgent().checkAbort(jp.cssj.cti2.CTISession.ABORT_FORCE);
	}

	private int getFloatingCount() {
		return this.floatings == null ? 0 : this.floatings.size();
	}

	private Floating getFloating(int index) {
		return (Floating) this.floatings.get(index);
	}

	public void setPageAxis(double pageAxis) {
		this.pageAxis = pageAxis;
	}

	public double getPageAxis() {
		return this.pageAxis;
	}

	public boolean isTwoPass() {
		return false;
	}

	public boolean isMain() {
		return false;
	}

	/**
	 * Returns the first box with position specified, starting at the current flow and searching ancestors.
	 */
	public AbstractContainerBox getContextBox() {
		return this.contextBoxFrom(this.flowStack == null ? -1 : this.flowStack.size() - 1);
	}

	/** {@link #getContextBox()} from the flow at {@code top} of the stack outward; below 0, from the context flow. */
	final AbstractContainerBox contextBoxFrom(final int top) {
		for (int i = top; i >= 0; --i) {
			Flow flow = (Flow) this.flowStack.get(i);
			AbstractContainerBox box = flow.box;
			if (box.isContextBox()) {
				return flow.box;
			}
		}
		AbstractContainerBox box = this.contextFlow.box;
		if (this.layoutStack == null) {
			return box;
		}
		if (!box.isContextBox()) {
			return this.layoutStack.getContextBox();
		}
		return box;
	}

	public AbstractContainerBox getMulticolumnBox() {
		if (this.flowStack != null) {
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				final Flow flow = (Flow) this.flowStack.get(i);
				if (flow.box.getColumnCount() > 1) {
					return flow.box;
				}
			}
		}
		return null;
	}

	/**
	 * The line length a page float with {@code column-span: all} takes for its containing block: that of the multicol
	 * it is in, not a column's (2026-11-15, reported in a book layout; {@code width: 100%} came out a column
	 * wide). {@link LayoutUtils#NONE} for any other box, or outside a multicol.
	 */
	public static double spanningPageFloatLine(final LayoutStack stack, final AbstractBlockBox box) {
		if (!(box.getPos() instanceof net.zamasoft.foliojet.layout.box.params.PageFloatPos pos) || !pos.spanColumns) {
			return LayoutUtils.NONE;
		}
		final AbstractContainerBox multicol = stack.getSpannedMulticolumnBox();
		return multicol == null ? LayoutUtils.NONE : LayoutUtils.getMaxAdvance(multicol);
	}

	public AbstractContainerBox getSpannedMulticolumnBox() {
		if (this.flowStack != null) {
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				final AbstractContainerBox box = ((Flow) this.flowStack.get(i)).box;
				if (box.getColumnCount() > 1) {
					return box;
				}
				if (box instanceof net.zamasoft.foliojet.layout.box.impl.FlexBox
						|| box instanceof net.zamasoft.foliojet.layout.box.impl.GridBox) {
					return null;
				}
			}
		}
		return null;
	}

	/**
	 * Returns the first box with position specified between the current flow and root.
	 *
	 * @return
	 */
	Flow getSubContextFlow() {
		if (this.flowStack != null) {
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				Flow flow = (Flow) this.flowStack.get(i);
				AbstractContainerBox box = flow.box;
				if (box.isContextBox()) {
					return flow;
				}
			}
		}
		return this.contextFlow;
	}

	public AbstractContainerBox getRootBox() {
		return this.contextFlow.box;
	}

	public AbstractContainerBox getFlowBox() {
		return this.getFlow().box;
	}

	public Flow getFlow() {
		if (this.flowStack == null || this.flowStack.isEmpty()) {
			return this.contextFlow;
		}
		return (Flow) this.flowStack.get(this.flowStack.size() - 1);
	}

	/**
	 * Returns whether any open flows remain inside contextFlow that need closing.
	 *
	 * <p>
	 * Even while restyling a closed subtree, content overflowing a column can cause nested COLUMN
	 * continuations. When the owner is {@link #contextFlow}, {@code pruneFlowStackTo(contextFlow)}
	 * consumes flows pushed by the restyle caller, and a COLUMN continuation may repush the same
	 * structural depth with different box identities. Each Java call frame of the closed restyle must
	 * close the new topmost flow one level at a time. Only if the continuation consumes all inner flows
	 * without repushing anything do the remaining old call frames have nothing to close
	 * (2026-08-25, extreme strict seed 4540).
	 * </p>
	 */
	public final boolean hasOpenFlow() {
		return this.flowStack != null && !this.flowStack.isEmpty();
	}

	public int getFlowCount() {
		return this.flowStack == null ? 1 : this.flowStack.size() + 1;
	}

	public Flow getFlow(int index) {
		if (index == 0) {
			return this.contextFlow;
		}
		return (Flow) this.flowStack.get(index - 1);
	}

	public void startFlowBlock(final FlowBlockBox flowBox) {
		this.startFlowBlock(flowBox, 0, 0);
	}

	/**
	 * Opens a normal-flow block with inward insets in the line direction.
	 *
	 * <p>
	 * Entry point dedicated to table captions. Per CSS 2.1 §17.4, the table element's {@code margin}
	 * belongs to the <b>wrapper box</b>, not the table itself, and the caption's containing block is the
	 * wrapper's content box, i.e., the <b>table's border box</b>. copper4 uses the table's margin box
	 * as the wrapper content width, so placing them as is makes the caption extend outward by the table
	 * margins (2026-08-30, the defect where Wikipedia thumbnail captions shifted left of the figure).
	 * Inset here to align with the table's border box.
	 * </p>
	 *
	 * @param insetStart inset width on the line-start side
	 * @param insetEnd   inset width on the line-end side
	 */
	public void startFlowBlock(final FlowBlockBox flowBox, final double insetStart, final double insetEnd) {
		this.requireNoOpenTextBuilder("(no context)");
		LineClampState.clipFollowingContent(this);
		AbstractContainerBox containerBox = this.getFlowBox();
		final BlockParams cParams = containerBox.getBlockParams();
		// An item of a column flex container laid out in normal flow. With an indefinite main size the free space
		// is zero, so the item's own flex-basis decides its main size; it seals its margins and floats (a flex item
		// establishes an independent formatting context).
		final boolean columnItem = isStreamedColumnFlex(containerBox)
				&& !(flowBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox);
		final boolean flexItem = columnItem
				|| flowBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox item && item.isStreamedInFlow();
		if (columnItem && flowBox.getBlockParams().flow.isVertical() == cParams.flow.isVertical()) {
			flowBox.applyStreamedFlexBasis(flowBox.getFlowPos().flexItem);
		}
		final AxisSpan containerBand = new AxisSpan(this.lineAxis, this.lineAxis + containerBox.getLineSize());
		// Line-direction band narrowed by ordinary floats (before insets).
		AxisSpan floatBand = containerBand;
		final boolean avoidsFloats = avoidsFloats(flowBox, cParams);
		// The line size a table asks for beside floats, on the wrapper its builder is opening (NaN otherwise)
		final double tableFit = flowBox.takeTableFit();
		if (avoidsFloats) {
			// Boxes with independent formatting contexts avoid floating boxes (CSS 2.1 §9.5: the border box must not
			// overlap a float's margin box. Exclusions are unified through ExclusionSpace queries; 2026-07-23).
			// Includes multi-column layout, flex/grid (2026-08-27: an adjacent flex list overlapped a float label in asahi.com's footer),
			// flow-root, and non-visible overflow boxes (2026-10-05: backgrounds and borders extended under floats;
			// Chrome narrows the whole box). The band is determined by the exclusion area at container start.
			floatBand = this.marginBoxBand(flowBox, cParams,
					this.snapshotExclusions().narrowLineBandForMulticol(this.pageAxis, containerBand), containerBand);
		}
		if (narrower(floatBand, containerBand) || flowBox.getColumnCount() > 1
				|| flowBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexBox
				|| flowBox instanceof net.zamasoft.foliojet.layout.box.impl.GridBox) {
			this.calculateSizeIn(flowBox, floatBand, insetStart, insetEnd);
		} else {
			// For boxes that were not narrowed, pass the container's line size unchanged. Subtracting band endpoints
			// shifted it by 1 ulp, changing flow-root/overflow box-width digests (multi-column/flex/grid already used band values).
			this.calculateSizeIn(flowBox, 0, containerBox.getLineSize(), insetStart, insetEnd);
		}
		if (avoidsFloats && narrower(floatBand, containerBand)) {
			// If it cannot fit beside floats, move down until it fits (CSS 2.1 §9.5, 2026-10-05; Chrome does the same).
			// Previously, specified-width boxes were placed beside floats and overflowed the type area; boxes after full-width
			// floats collapsed to width 0 (msn's weather box below the tabs). The lowered position is the frame start.
			final ExclusionSpace snapshot = this.snapshotExclusions();
			double at = Double.NaN;
			while (narrower(floatBand, containerBand) && !(Double.isNaN(tableFit)
					? this.fitsBeside(flowBox, cParams, floatBand)
					: LayoutUtils.compare(tableFit, floatBand.extent()) <= 0)) {
				final double next = snapshot.nextPageEndAfter(Double.isNaN(at) ? this.pageAxis : at);
				if (Double.isNaN(next)) {
					break;
				}
				at = next;
				floatBand = this.marginBoxBand(flowBox, cParams, snapshot.narrowLineBandForMulticol(at, containerBand),
						containerBand);
				this.calculateSizeIn(flowBox, floatBand, insetStart, insetEnd);
			}
			if (!Double.isNaN(at)) {
				this.poLastMargin = this.neLastMargin = 0;
				this.pageAxis = at - flowBox.getFrame().getMarginPageStart(cParams.flow);
			}
		}
		final FlowPos pos = flowBox.getFlowPos();
		if (flowBox.getColumnCount() > 1 || flowBox.getBlockParams().columns.count >= 2) {
			this.multicolFlows = true;
		}

		if (flexItem || establishesIndependentFloatScope(flowBox, cParams)) {
			// Both overflow:hidden and writing-mode changes establish independent BFCs
			// and prevent inner floats from leaking into the parent's exclusion area.
			if (this.noOverflowFloatings == null) {
				this.noOverflowFloatings = new ArrayList<List<Floating>>();
				this.independentFloatScopeOwners = new ArrayList<AbstractContainerBox>();
			}
			this.noOverflowFloatings.add(new ArrayList<Floating>());
			this.independentFloatScopeOwners.add(flowBox);
			if (isBoundItem(flowBox)) {
				this.noteFloatingsChanged();
			}
		}

		final AbsoluteRectFrame frame = flowBox.getFrame();

		if (pos.clear != ClearMode.NONE && this.getFloatingCount() > 0) {
			// If clear is specified
			final double marginStart = frame.getMarginPageStart(cParams.flow);
			final double pageStart = this.pageAxis - marginStart;
			final ExclusionSpace snapshot = this.snapshotExclusions();
			final FloatExclusion found = snapshot.findClearBoundary(pageStart, marginStart, pos.clear);
			if (found != null) {
				if (avoidsFloats && narrower(floatBand, containerBand)) {
					// Recompute from the containing band at the cleared border start (2026-12-07, round 19,
					// ja-newgrand-rooms: the card kept a narrow float-side width below the tabs, wrapping its
					// fixed-height title under the date). One-sided clear still avoids the remaining floats.
					floatBand = this.marginBoxBand(flowBox, cParams,
							snapshot.narrowLineBandForMulticol(found.pageSpan().end(), containerBand), containerBand);
					if (narrower(floatBand, containerBand)) {
						this.calculateSizeIn(flowBox, floatBand, insetStart, insetEnd);
					} else {
						this.calculateSizeIn(flowBox, 0, containerBox.getLineSize(), insetStart, insetEnd);
					}
				}
				// Place below floating boxes.
				this.poLastMargin = this.neLastMargin = 0;
				this.pageAxis = found.pageSpan().end() - frame.getMarginPageStart(cParams.flow);
			}
		}

		// Not the wrapper of a table (2026-12-24): RootBuilder keeps a table out of a page float's band as a whole (see
		// below), so narrowing its wrapper here as well put a table that opens the page over a narrow top float, and
		// sent a table that starts in a bottom float's band to the next page at the narrowed width.
		if (avoidsFloats && !isTableWrapper(flowBox)) {
			// Also avoid page-float bands (2026-10-05). Inner lines were laid out without page exclusions (e.g., grid),
			// or un-narrowed boxes' backgrounds/borders overlapped figures (flow-root; speech balloons/columns in vertical books).
			// Narrow using bands intersecting the minimum occupied extent: from the frame start after margin collapse
			// through block-direction borders, padding, and one line (boxes just after figures began slightly before
			// the band and escaped checks based only on their start). For tables/grid/flex entering the band farther on,
			// RootBuilder switches that page to a one-dimensional reservation and splits before the band.
			final double borderStart = this.collapsedBorderStart(frame, cParams);
			final double minExtent = frame.getBorderPageExtent(cParams.flow) + flowBox.getBlockParams().lineHeight;
			final AxisSpan pageBand = this.pageFloatExclusionsForLineLayout().narrowLineBandOver(borderStart,
					borderStart + minExtent, floatBand);
			if (pageBand.extent() > 0 && (LayoutUtils.compare(pageBand.start(), floatBand.start()) != 0
					|| LayoutUtils.compare(pageBand.end(), floatBand.end()) != 0)) {
				if (flowBox.getColumnCount() > 1 || flowBox.getBlockParams().columns.count >= 2) {
					// A multicol does not run beside a page float: it starts below the float's band (2026-11-15,
					// reported in a book layout). Narrowed beside it, a column-wide figure at the top of the
					// page put both columns in the half beside it, the column gap off the middle and half the page
					// empty below the figure, and a figure spanning the columns of a multicol narrower than the page
					// left a sliver one character wide.
					final ExclusionSpace pageSpace = this.pageFloatExclusionsForLineLayout();
					double at = borderStart;
					AxisSpan band = pageBand;
					while (band.extent() > 0 && (LayoutUtils.compare(band.start(), floatBand.start()) != 0
							|| LayoutUtils.compare(band.end(), floatBand.end()) != 0)) {
						final double next = pageSpace.nextPageEndAfter(at);
						if (Double.isNaN(next)) {
							break;
						}
						at = next;
						band = pageSpace.narrowLineBandOver(at, at + minExtent, floatBand);
					}
					if (LayoutUtils.compare(at, borderStart) > 0) {
						this.poLastMargin = this.neLastMargin = 0;
						this.pageAxis = at - frame.getMarginPageStart(cParams.flow);
					}
				} else {
					++this.pageFloatNarrowings;
					this.calculateSizeIn(flowBox, pageBand, insetStart, insetEnd);
				}
			}
		}

		// Collapse start-position margins.
		// SPEC CSS 2.1 8.3.1
		// For positive margins, use the larger one.
		// For a positive and a negative margin, add both.
		// For two negative margins, use the one with the larger absolute value.
		LayoutContext.Flow parentFlow = this.getFlow(this.getFlowCount() - 1);
		// The start side of the page axis: top, right in vertical-rl, left in vertical-lr (2026-10-26, see
		// AbsoluteRectFrame.getFramePageStart)
		final boolean bordered = frame.isBorderedPageStart(cParams.flow);
		final double frameHead = frame.getFrameLineStart(cParams.flow);
		if (flexItem) {
			// Flex items' margins do not collapse with each other (css-flexbox-1 §4.2), and the main-axis gap separates
			// them (2026-10-08; until then streamed columns ignored gap).
			this.poLastMargin = this.neLastMargin = 0;
			this.advanceStreamedFlexGap(parentFlow);
		}
		// Whether this box is the first thing in a parent whose top is still open: its margin then collapses through
		// the parent's top (and nothing has come in since the parent was opened: no line, no clearance, no box)
		final boolean throughParent = parentFlow.topOpen && this.poLastMargin == parentFlow.openPositiveMargin
				&& this.neLastMargin == parentFlow.openNegativeMargin && this.pageAxis == parentFlow.pageAxis;
		final double collapsedBefore = this.poLastMargin + this.neLastMargin;
		final boolean moved = this.placingMovedFlow(parentFlow);
		this.collapseStartMargin(frame, cParams.flow, moved);
		if (throughParent) {
			// The margin grew past what the parent took. In CSS 2.1 §8.3.1 and Chrome the parent goes down with it; here
			// the parent keeps its place and holds the margin inside, which comes to the same for a parent of an auto size.
			// A parent of a set size ends that much later (endFlowBlock): it ended early and the next box ran over its
			// content (2026-11-28, usa.gov's breadcrumb under the heading). Moving the parent itself in its container made
			// the page breaker cycle (seed 44749), so it is not moved.
			final double delta = this.poLastMargin + this.neLastMargin - collapsedBefore;
			if (delta != 0) {
				for (int i = this.flowStack.size() - 1; i >= 0; --i) {
					final Flow open = this.flowStack.get(i);
					open.collapsedThrough += delta;
					if (!open.throughParent) {
						break;
					}
				}
			}
		}
		final boolean seals = bordered || flexItem || sealsMargins(flowBox);
		if (seals) {
			this.poLastMargin = this.neLastMargin = 0;
		}

		final double drawnShift = parentFlow.drawnShift + (parentFlow.columns ? 0
				: LayoutUtils.drawnPageShift(flowBox, cParams.flow));
		if (flowBox.isRestOfSplit()) {
			final double space = this.spaceForRaisedContinuation(drawnShift);
			flowBox.setRaisedSpace(space);
			this.pageAxis += space;
		}
		this.lineAxis += frameHead;
		parentFlow.box.addFlow(flowBox, this.pageAxis - parentFlow.pageAxis);
		this.pageAxis += frame.getFramePageStart(cParams.flow);

		if (this.flowStack == null) {
			this.flowStack = new ArrayList<Flow>();
		}
		final Flow flow = new Flow(flowBox, this.lineAxis, this.pageAxis, frameHead);
		if (isTableWrapper(flowBox) && narrower(floatBand, containerBand)) {
			flow.bandOffset = floatBand.start() - containerBand.start();
			flow.bandExtent = floatBand.extent();
		}
		// Inspect the retained subtree before restyle detaches its children. Changing the first overlap would
		// resize the padding box used by its absolutely positioned descendants, moving a bottom inset too.
		flow.firstOnResumedPage = moved && !(flowBox.getContainer() instanceof FlowContainer content
				&& content.firstBlockStartsBefore(0) && content.hasAbsoluteDescendant());
		flow.flexItem = flexItem;
		flow.topOpen = !seals;
		flow.openPositiveMargin = this.poLastMargin;
		flow.openNegativeMargin = this.neLastMargin;
		flow.throughParent = throughParent;
		flow.drawnShift = drawnShift;
		flow.columns = parentFlow.columns || flowBox.getColumnCount() > 1;
		this.flowStack.add(flow);
		if (retainsFlowContent(flowBox)) {
			if (this.retainedFlows == null) this.retainedFlows = new java.util.HashMap<>();
			if (!this.retainedFlows.containsKey(this.flowStack.size())) {
				this.retainedFlows.put(this.flowStack.size(), this.enterRetained(flowBox));
			}
		}
		this.breakToken = BreakToken.NONE;
		this.paragraphAfterBlock = false;
	}

	/**
	 * The space before the rest of a box that is drawn {@code -drawnShift} higher than it is laid out, after a page
	 * break. Only the root builder has pages.
	 */
	protected double spaceForRaisedContinuation(final double drawnShift) {
		return 0;
	}

	/**
	 * Returns a snapshot converting the current {@link #floatings} to {@link ExclusionSpace}
	 * (added 2026-07-23; used for actual layout, and shared by {@code TextBuilder}).
	 * {@code this.floatings} is already sorted by {@code FLOAT_COMP} (ascending pageEnd, insertion order
	 * for ties), so O(N) batch construction suffices by passing the order unchanged to
	 * {@link ExclusionSpace#copyOfSorted} (2026-07-23, removed an O(N²) cost).
	 *
	 * <p>
	 * If the registry has not changed since construction (matching {@link #floatingsGeneration}),
	 * returns the cached immutable snapshot without rebuilding
	 * (2026-07-24: eliminates O(N) rebuilding per query).
	 * </p>
	 */
	ExclusionSpace snapshotExclusions() {
		final int count = this.getFloatingCount();
		if (count == 0) {
			return ExclusionSpace.EMPTY;
		}
		if (this.cachedExclusions != null && this.cachedExclusionsGeneration == this.floatingsGeneration) {
			return this.cachedExclusions;
		}
		final List<FloatExclusion> exclusions = new ArrayList<>(count);
		// Context needed to resolve shape-outside (2026-08-29). Writing mode comes from the root box;
		// the shape-margin percentage reference is the containing block's line-direction width. Cached
		// while the registry is unchanged, so shapes are not rebuilt for every line.
		final BlockParams rootParams = this.getRootBox().getBlockParams();
		final WritingMode progression = rootParams.flow;
		final double containingLineSize = this.getFlowBox().getLineSize();
		final java.util.Set<Floating> itemFloatings = this.openItemFloatings();
		for (int i = 0; i < count; ++i) {
			final LayoutContext.Floating floating = this.getFloating(i);
			if (itemFloatings != null && !itemFloatings.contains(floating)) {
				continue;
			}
			final FloatPos floatingPos = floating.box.getFloatPos();
			final net.zamasoft.foliojet.layout.constraint.ExclusionShape shape = floatingPos.shapeOutside == null
					? null
					: FloatShapeResolver.resolve(floating.box, floating.lineStart, floating.pageStart, rootParams,
							containingLineSize);
			exclusions.add(new FloatExclusion(i, floatingPos.floating,
					new AxisSpan(floating.pageStart, floating.pageEnd),
					new AxisSpan(floating.lineStart, floating.lineEnd), shape));
		}
		final ExclusionSpace snapshot = exclusions.isEmpty() ? ExclusionSpace.EMPTY
				: ExclusionSpace.copyOfSorted(exclusions);
		this.cachedExclusions = snapshot;
		this.cachedExclusionsGeneration = this.floatingsGeneration;
		return snapshot;
	}

	/**
	 * The floats an open flex or grid item sees, or null outside one: those in the registries of the innermost open
	 * item and of the scopes opened in it. An item is bound at the root of a builder of its own, where the floats
	 * outside it do not exist; laid out again (balanced columns, a move to the next page) it is stacked here, and the
	 * floats beside its container were in the snapshot. Its lines went round them: a grid placed between two floats
	 * whose column was 0.85pt wider than the gap sent its text past the end of the float on the right, and the item
	 * took that end for its size (fit seed 78451409, triage §190).
	 */
	private java.util.Set<Floating> openItemFloatings() {
		if (this.independentFloatScopeOwners == null) {
			return null;
		}
		int from = -1;
		for (int i = this.independentFloatScopeOwners.size() - 1; i >= 0; --i) {
			if (this.independentFloatScopeOwners.get(i) instanceof FlowBlockBox owner && isBoundItem(owner)) {
				from = i;
				break;
			}
		}
		if (from == -1) {
			return null;
		}
		final java.util.Set<Floating> floatings = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		for (int i = from; i < this.noOverflowFloatings.size(); ++i) {
			floatings.addAll(this.noOverflowFloatings.get(i));
		}
		return floatings;
	}

	/**
	 * Whether the box is a flex or grid item bound in a builder of its own when it is first laid out: not a streamed
	 * flex item, which is laid out here in normal flow both times.
	 */
	private static boolean isBoundItem(final FlowBlockBox flowBox) {
		return isContainerItem(flowBox) && !(flowBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox item
				&& item.isStreamedInFlow());
	}

	/**
	 * Scans normal floats and page floats separately for line layout and combines them into one
	 * available band.
	 *
	 * <p>
	 * Bottom page floats start beyond the current position, so do not mix them into the normal-float
	 * snapshot, whose scan stops at the first future start. The normal set uses the existing
	 * {@link ExclusionSpace#scanLineBand}; only the page set is fully scanned, taking the maximum
	 * lineStart and minimum lineEnd/maxPageSize. clear, BFC avoidance, and normal-float placement
	 * continue to consult only {@link #snapshotExclusions()}.
	 * </p>
	 */
	final ExclusionSpace.LineScan scanLineBandForLineLayout(final double pageStart, final double lineHeight,
			final double lineStart0, final double lineEnd0) {
		final ExclusionSpace ordinarySpace = this.snapshotExclusions();
		final ExclusionSpace.LineScan ordinary = ordinarySpace.scanLineBand(pageStart, lineHeight, lineStart0,
				lineEnd0);
		final ExclusionSpace pageSpace = this.pageFloatExclusionsForLineLayout();
		if (pageSpace.isEmpty()) {
			// For documents with only normal floats, return the existing path unchanged, including its result object.
			return ordinary;
		}
		final ExclusionSpace.LineScan page = pageSpace.scanLineBandFully(pageStart, lineHeight, lineStart0, lineEnd0);
		final int startOrder = LayoutUtils.compare(page.lineStart(), ordinary.lineStart());
		final int endOrder = LayoutUtils.compare(page.lineEnd(), ordinary.lineEnd());
		final boolean maxPageSizeSet = ordinary.maxPageSizeSet() || page.maxPageSizeSet();
		final double maxPageSize;
		if (!ordinary.maxPageSizeSet()) {
			maxPageSize = page.maxPageSize();
		} else if (!page.maxPageSizeSet()) {
			maxPageSize = ordinary.maxPageSize();
		} else {
			maxPageSize = Math.min(ordinary.maxPageSize(), page.maxPageSize());
		}
		return new ExclusionSpace.LineScan(
				startOrder > 0 ? page.startExclusion()
						: startOrder < 0 ? ordinary.startExclusion()
								: laterEnding(ordinary.startExclusion(), page.startExclusion()),
				endOrder < 0 ? page.endExclusion()
						: endOrder > 0 ? ordinary.endExclusion()
								: laterEnding(ordinary.endExclusion(), page.endExclusion()),
				Math.max(ordinary.lineStart(), page.lineStart()), Math.min(ordinary.lineEnd(), page.lineEnd()),
				maxPageSizeSet, maxPageSize);
	}

	/** Of exclusion areas producing the same line boundary, returns the one whose boundary persists longest. */
	private static FloatExclusion laterEnding(final FloatExclusion a, final FloatExclusion b) {
		if (a == null) {
			return b;
		}
		if (b == null) {
			return a;
		}
		final int endOrder = Double.compare(a.pageSpan().end(), b.pageSpan().end());
		if (endOrder != 0) {
			return endOrder > 0 ? a : b;
		}
		return a.order() >= b.order() ? a : b;
	}

	final boolean hasLineExclusions() {
		return !this.snapshotExclusions().isEmpty() || !this.pageFloatExclusionsForLineLayout().isEmpty();
	}

	/** Page-float exclusion areas scanned separately only for line layout in Root coordinates. */
	protected ExclusionSpace pageFloatExclusionsForLineLayout() {
		return ExclusionSpace.EMPTY;
	}

	/** Line-axis offset of the active columns of the open multi-column boxes from where their lines are laid out. */
	protected final double activeColumnLineOffset() {
		double offset = 0;
		for (int i = 0; i < this.getFlowCount(); ++i) {
			offset += this.getFlow(i).box.getActiveColumnLineStart();
		}
		return offset;
	}

	protected final RetainedTextLimit.Scope takeRetainedFlow() {
		return this.retainedFlows == null ? null
				: this.retainedFlows.remove(this.flowStack == null ? 0 : this.flowStack.size());
	}

	/**
	 * Forgets the retained text of the active flow (2026-10-09): a flex container whose single item is laid out in
	 * this flow no longer holds its content back, and measuring the item already counted it once.
	 */
	final void releaseRetainedFlow() {
		final var retained = this.takeRetainedFlow();
		if (retained != null) {
			retained.close();
		}
	}

	/**
	 * Restarts the retained-text count of a balanced multicol open across a page break (2026-10-11). The break emits
	 * what it held before it, and balancing at its end lays out only its last fragment again, yet it counted all its
	 * text until it closed: a multicol of seven pages failed a limit of about four pages' text, and
	 * {@code body { column-count: 2 }} failed the default 16 MiB at about 8 million characters. Its scope stays open, so
	 * what its last fragment holds still counts (with the scope dropped, paragraphs of no height could pile
	 * up uncounted on the last page). Only an outermost retaining element restarts (Scope#restartCount).
	 */
	final void restartRetainedMulticols() {
		if (this.retainedFlows == null || this.flowStack == null) {
			return;
		}
		for (int i = 0; i < this.flowStack.size(); ++i) {
			final AbstractContainerBox box = ((Flow) this.flowStack.get(i)).box;
			if (box.getColumnCount() > 1 && box.getBlockParams().columns.fill == Columns.FILL_BALANCE) {
				final RetainedTextLimit.Scope scope = this.retainedFlows.get(i + 1);
				if (scope != null) {
					scope.restartCount();
				}
			}
		}
	}

	public void endFlowBlock() {
		final var retained = this.takeRetainedFlow();
		try (retained) {
			this.endFlowBlockContent();
		}
	}

	/**
	 * What a percentage that was treated as auto all the way to html resolves to, each percentage of the one outside
	 * it and html of the page area, within each box's min and max sizes and the room left on this page. In standards
	 * mode an html of auto height makes the body's percentage auto; quirks mode lets the body take the page. The
	 * closing flow has already been popped. Its start includes the leading frame, but its trailing frame and those of
	 * the still open boxes must fit on this page too. Use the box parameters shared by live layout and replay.
	 * (2026-12-20, codex review: {@code height: 50%} filled the rest of the page as 100% did, an ancestor's
	 * max-height clipped the content away, and an html of 50% or auto height was not looked at.)
	 */
	private double remainingPercentPageSize(final Flow flow) {
		if (!(this instanceof RootBuilder root)) {
			return 0;
		}
		final AbstractContainerBox page = this.getRootBox();
		final WritingMode axis = page.getBlockParams().flow;
		if (page.getBlockParams().size.getPageType(axis) == LengthType.AUTO) {
			return 0;
		}
		double remaining = Math.min(root.getPageLimit(), page.getInnerPageExtent(axis)) - flow.pageAxis;
		final int depth = this.getFlowCount();
		// The outermost flow of the percentage chain: html, or body in quirks mode
		int rootLevel = 0;
		boolean body = false;
		for (int i = depth; i > 0; --i) {
			final AbstractContainerBox box = i == depth ? flow.box : this.getFlow(i).box;
			final BlockParams params = box.getBlockParams();
			if (params.flow.isVertical() != axis.isVertical()) {
				return 0;
			}
			if (rootLevel == 0) {
				final String name = params.element == null ? null : params.element.lName();
				final boolean html = "html".equalsIgnoreCase(name);
				if (body && !html) {
					// Nothing but html can hold body
					return 0;
				}
				if (params.size.getPageType(axis) == LengthType.RELATIVE && params.size.getPageLength(axis) > 0
						&& !box.isSpecifiedPageSize()) {
					if (html) {
						rootLevel = i;
					} else {
						body = "body".equalsIgnoreCase(name);
					}
				} else if (body && html && params.size.getPageType(axis) == LengthType.AUTO
						&& root.getPageGenerator().getUserAgent().getDocumentContext().isQuirks()) {
					rootLevel = i + 1;
				} else {
					return 0;
				}
			}
			// A negative margin must not extend the containing block past the page.
			final AbsoluteRectFrame frame = box.getFrame();
			remaining -= frame.getFramePageEnd(axis) - Math.min(0, frame.getMarginPageEnd(axis));
		}
		if (rootLevel == 0) {
			return 0;
		}
		double size = page.getInnerPageExtent(axis);
		for (int i = rootLevel; i <= depth; ++i) {
			final AbstractContainerBox box = i == depth ? flow.box : this.getFlow(i).box;
			final BlockParams params = box.getBlockParams();
			final double base = size;
			size *= params.size.getPageLength(axis);
			size = Math.min(size, LayoutUtils.pageLimit(params.maxSize, axis, base, Double.MAX_VALUE));
			size = Math.max(size, LayoutUtils.pageLimit(params.minSize, axis, base, 0));
			if (params.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX) {
				size -= box.getFrame().getBorderPageExtent(axis);
			}
		}
		return Math.max(0, Math.min(remaining, size));
	}

	private void endFlowBlockContent() {
		this.requireNoOpenTextBuilder("(no context)");
		final Flow flow = (Flow) this.flowStack.remove(this.flowStack.size() - 1);
		final FlowBlockBox flowBox = (FlowBlockBox) flow.box;
		final BlockParams params = flowBox.getBlockParams();
		// Fall back to line height when a separate builder counted all the lines in a cntraveler.com excerpt (2026-12-20).
		if (params.lineClamp > 0 && (flow.lineClamp == null || !flow.lineClamp.hasCountedLine())) {
			flowBox.clampPageAxis(params.lineClamp * params.lineHeight);
		}
		final Flow parentFlow = this.getFlow();
		final BlockParams parentParams = parentFlow.box.getBlockParams();

		if (flowBox.getColumnCount() > 1 && params.columns.fill == Columns.FILL_BALANCE) {
			// Column balancing
			this.pageAxis = flow.pageAxis;
			flowBox.balance(this, flow.lineAxis, flow.pageAxis, parentFlow.box.getMaxPageExtent());
		}
		if (flow.flexItem || establishesIndependentFloatScope(flowBox, parentParams)) {
			// Remove floats inside independent BFCs from the parent's exclusion area.
			assert this.independentFloatScopeOwners.get(this.independentFloatScopeOwners.size() - 1) == flowBox;
			this.independentFloatScopeOwners.remove(this.independentFloatScopeOwners.size() - 1);
			final List<Floating> floatings = this.noOverflowFloatings.remove(this.noOverflowFloatings.size() - 1);
			// CSS 2.1 §10.6.7: An auto-height BFC includes the bottom margin-box edge of floats belonging
			// to that BFC. Using only the normal-flow cursor to determine height uses the short body text
			// after a page break (55.2 pt) as the height, clipping an image float moved to the start
			// (150 pt) via overflow:hidden (a real Yahoo! News example).
			// The placement registry's pageEnd uses this builder's page-axis coordinates, so before
			// removing the scope, extend the auto box's cursor and dimensions to the float bottom.
			// A streamed flex item only needs this when it holds floats: setPageAxis with the cursor would undo the
			// remaining min-height of its continuation fragment (everylayout's Cover in a column flex, 2026-10-08).
			if (!flowBox.isSpecifiedPageSize() && (!flow.flexItem && !isContainerItem(flowBox) || !floatings.isEmpty())) {
				for (int i = 0; i < floatings.size(); ++i) {
					this.pageAxis = Math.max(this.pageAxis, floatings.get(i).pageEnd);
				}
				flowBox.setPageAxis(this.pageAxis - flow.pageAxis);
			}
			if (this.floatings != null) {
				this.floatings.removeAll(floatings);
				this.noteFloatingsChanged();
			} else if (isBoundItem(flowBox)) {
				this.noteFloatingsChanged();
			}
		}

		// Only now do we know that no in-flow content sized the containing block. Absolute insets will use
		// its padding box at finishLayout, even through a static wrapper (rmlsweb.com's login form).
		// A min-height smaller than that does not keep it (codex review, 2026-12-20).
		if (flowBox.isContextBox() && params.size.getPageType(params.flow) == LengthType.RELATIVE
				&& flowBox.getContentSize() == 0) {
			final double fill = this.remainingPercentPageSize(flow);
			if (fill > flowBox.getInnerPageExtent(params.flow)) {
				flowBox.fillEmptyPageAxis(fill);
			}
		}

		final AbsoluteRectFrame frame = flowBox.getFrame();
		// The rest of a fixed-size box cut by the page keeps what remains of its size, which an atomic child moved to
		// the next page can outgrow: what follows goes past that child (2026-12-08, real-site round 23,
		// gemselect.com: a 509px scroll box moved out of a 625px wrapper, and the buttons and heading after the
		// wrapper ran over the table). The box's own size and clip stay as they are.
		final boolean pastContent = flowBox.isContinuation() && flowBox.isSpecifiedPageSize()
				&& params.overflow == OverflowMode.VISIBLE && flowBox.getColumnCount() <= 1
				&& params.maxSize.getPageType(params.flow) == LengthType.AUTO;
		final double marginEnd, frameEnd;
		boolean bordered;
		if (parentParams.flow.isVertical()) {
			// Vertical writing: the end is the left in vertical-rl, the right in vertical-lr (2026-10-26)
			marginEnd = frame.getMarginPageEnd(parentParams.flow);
			bordered = frame.isBorderedPageEnd(parentParams.flow) || flow.flexItem || sealsMargins(flowBox);
			double width = flowBox.getInnerWidth();
			if (pastContent) {
				width = Math.max(width, flowBox.getContentSize());
			}
			if (pastContent || flowBox.getContentSize() != width || bordered) {
				this.pageAxis = flow.pageAxis + width;
				if (params.size.getWidthType() == LengthType.ABSOLUTE && width > 0) {
					bordered = true;
				}
			}
			if (flowBox.isSpecifiedPageSize() && flow.collapsedThrough != 0) {
				// the margin that collapsed through its top: in Chrome the box itself starts that much later
				this.pageAxis = flow.pageAxis + width + flow.collapsedThrough;
			}
			frameEnd = frame.getFramePageEnd(parentParams.flow);
		} else {
			// Horizontal writing
			marginEnd = frame.margin.bottom;
			bordered = frame.padding.bottom > 0 || !frame.frame.border.getBottom().isNull()
					|| flow.flexItem || sealsMargins(flowBox);
			double height = flowBox.getInnerHeight();
			if (pastContent) {
				height = Math.max(height, flowBox.getContentSize());
			}
			if (pastContent || flowBox.getContentSize() != height || bordered) {
				this.pageAxis = flow.pageAxis + height;
				if (params.size.getHeightType() == LengthType.ABSOLUTE && height > 0) {
					bordered = true;
				}
			}
			if (flowBox.isSpecifiedPageSize() && flow.collapsedThrough != 0) {
				// the margin that collapsed through its top: in Chrome the box itself starts that much later
				this.pageAxis = flow.pageAxis + height + flow.collapsedThrough;
			}
			frameEnd = frame.getFrameBottom();
		}
		if (bordered) {
			if (marginEnd >= 0) {
				this.poLastMargin = marginEnd;
				this.neLastMargin = 0;
			} else {
				this.poLastMargin = 0;
				this.neLastMargin = marginEnd;
			}
		} else {
			if (marginEnd >= 0) {
				if (marginEnd > this.poLastMargin) {
					this.pageAxis -= this.poLastMargin;
					this.poLastMargin = marginEnd;
				} else {
					this.pageAxis -= marginEnd;
				}
			} else {
				if (marginEnd < this.neLastMargin) {
					this.pageAxis -= this.neLastMargin;
					this.neLastMargin = marginEnd;
				} else {
					this.pageAxis -= marginEnd;
				}
			}
		}
		this.pageAxis += frameEnd;

		// The negative end margin of a box split across pages does not take the cursor above the start of its
		// continuation, so the boxes after it stay on the page (2026-12-07, round 18, shinchosha-book: the split
		// gallery's margin-bottom: -585px put the price and the description above the second sheet, where they were
		// clipped away). The pending margin is kept, so a smaller negative margin of the next box does not either.
		if (flowBox.isContinuation() && this.pageAxis < flow.pageAxis) {
			this.pageAxis = flow.pageAxis;
		}
		this.limitReplayedEndMargin(marginEnd, !flowBox.isContinuation() && this.placingMovedFlow(flow));

		parentFlow.box.setPageAxisAtChildEnd(this.pageAxis - parentFlow.pageAxis);
		// **Undo exactly the amount pushed.** Do not reread it from frame:
		// margin:auto is resolved inside the flow, so the values can differ, such as
		// subtracting 106.75 after pushing 0 (see the description of Flow.frameHead).
		this.lineAxis -= flow.frameHead;
		final PosType posType = flowBox.getPos().getType();
		this.paragraphAfterBlock = posType != PosType.FLOAT && posType != PosType.ABSOLUTE;
	}

	/**
	 * Resolves normal-flow box auto margins and table alignment (align) into physical margins
	 * (pure calculation extracted from addBound, 2026-07-30; preserves the former operation order).
	 * Writes to {@code amargin}.
	 *
	 * <p>
	 * Note: As in the old code, the distribution formula uses the supplied {@code lineSize} minus
	 * frameSize. The caller's {@code lineSize} is unchanged; the old implementation also never read
	 * {@code lineSize} after this calculation.
	 * </p>
	 */
	private static void resolveAutoMargins(final boolean vertical, final boolean rtl, final AbsoluteRectFrame frame,
			final Insets margin, final AbsoluteInsets amargin, final double cLineSize, double lineSize,
			final double xMarginStart, final double xMarginEnd, final Align align) {
		double frameSize, marginStart, marginEnd;
		if (vertical) {
			frameSize = frame.getFrameHeight();
			marginStart = margin.getTopType() == LengthType.AUTO ? LayoutUtils.NONE : amargin.top;
			marginEnd = margin.getBottomType() == LengthType.AUTO ? LayoutUtils.NONE : amargin.bottom;
		} else {
			frameSize = frame.getFrameWidth();
			marginStart = margin.getLeftType() == LengthType.AUTO ? LayoutUtils.NONE : amargin.left;
			marginEnd = margin.getRightType() == LengthType.AUTO ? LayoutUtils.NONE : amargin.right;
		}
		lineSize -= frameSize;
		// **Set auto margins to 0 for boxes wider than their containing block** (2026-08-03).
		//
		// CSS 2.1 §10.3.3: If width is specified and the total exceeds the containing block,
		// {@code direction: ltr} ignores the specified {@code margin-right}.
		// Thus, <b>the box aligns to the start and overflows at the end</b>. Previously, the remainder
		// was mechanically divided by 2, so a negative remainder created a <b>negative start margin</b>,
		// pushing the left half of the content off the sheet and clipping it.
		//
		// Centering a fixed-width type area with {@code margin: 0 auto} is extremely common in practice
		// (found in the third wave, using Statistics Bureau of Japan pages; PLAN §3).
		// A type area wider than the paper overflows anyway, but <b>preserving the start side keeps it readable</b>.
		final double autoRemainder = cLineSize - lineSize - frameSize - xMarginStart - xMarginEnd;
		if (autoRemainder < 0 && (LayoutUtils.isNone(marginStart) || LayoutUtils.isNone(marginEnd))) {
			marginStart = LayoutUtils.isNone(marginStart) ? 0 : marginStart;
			marginEnd = LayoutUtils.isNone(marginEnd) ? 0 : marginEnd;
			if (rtl) {
				// The start of a horizontal rtl line is its right (2026-12-05): the box overflows at the left
				marginStart += autoRemainder;
			}
		} else if (LayoutUtils.isNone(marginStart) && LayoutUtils.isNone(marginEnd)) {
			// Make left and right margins equal.
			marginStart = marginEnd = autoRemainder / 2.0;
		} else if (LayoutUtils.isNone(marginStart)) {
			// Left is undetermined.
			marginStart = autoRemainder;
		} else if (LayoutUtils.isNone(marginEnd)) {
			// Right is undetermined.
			marginEnd = autoRemainder;
		} else {
			// Over-constrained
			switch (align) {
			case Align.START:
				// Align left
				marginEnd = 0;
				break;
			case Align.END:
				// Align right
				marginStart += cLineSize - lineSize - frameSize - xMarginStart - xMarginEnd;
				break;
			case Align.CENTER:
				// Center
				double remainder = cLineSize - lineSize - frameSize - xMarginStart - xMarginEnd;
				remainder /= 2.0;
				marginStart += remainder;
				marginEnd += remainder;
				break;
			default:
				throw new IllegalStateException();
			}
		}
		if (vertical) {
			amargin.top = marginStart + xMarginStart;
			amargin.bottom = marginEnd + xMarginEnd;
		} else {
			amargin.left = marginStart + xMarginStart;
			amargin.right = marginEnd + xMarginEnd;
		}
	}

	/** Characters pending shaping/hyphenation. Deliver for measurement only when reading the static position. */
	java.util.function.Consumer<net.zamasoft.pdfg2d.gc.text.GlyphHandler> pendingText = measurement -> { };

	public void addBound(IBox box) {
		// Floats and absolute positioning read TextBuilder's live state (lineAxis/pageAxis),
		// so finalize into legacy mode first if K-P accumulation is active.
		if (this.textSession != null) {
			this.textSession.abortToLegacy();
		}
		if (box.getPos().getType() != PosType.ABSOLUTE) {
			LineClampState.clipFollowingContent(this);
		}
		switch (box.getPos().getType()) {
		case FLOW, TABLE -> this.addFlowBound(box);
		case FLOAT -> this.addFloatBound(box);
		case ABSOLUTE -> this.addAbsoluteBound(box);
		default -> throw new IllegalStateException();
		}
	}

	/** Adds normal flow (blocks, replaced elements, tables) at the current position; also collapses margins and avoids floats. */
	private void addFlowBound(final IBox box) {
		this.requireNoOpenTextBuilder("(no context)");
		IFlowBox flowBox = (IFlowBox) box;

		Flow flow = this.getFlow();
		BlockParams params = flow.box.getBlockParams();
		boolean vertical = params.flow.isVertical();
		AbsoluteInsets amargin;
		AbsoluteRectFrame frame;
		ClearMode clear;
		Align align;
		switch (box.getType()) {
		case REPLACED: {
			AbstractReplacedBox replacedBox = (AbstractReplacedBox) flowBox;
			LayoutUtils.calculateReplacedSize(this, replacedBox);
			frame = replacedBox.getFrame();
			FlowPos pos = (FlowPos) flowBox.getPos();
			clear = pos.clear;
			// An image in a streamed column follows the column's alignment (2026-10-09)
			final net.zamasoft.foliojet.layout.box.params.Align flexAlign = streamedColumnAlign(flow.box,
					pos.flexItem);
			align = flexAlign != null ? flexAlign : pos.align;
			if (flexAlign == null && isStreamedColumnFlex(flow.box)
					&& replacedBox.getReplacedParams().size.getLineType(params.flow) == LengthType.AUTO
					&& !lineAutoMargin(frame.frame.margin, vertical)) {
				// ... and is stretched across it (2026-10-10): Chrome makes an image of width auto as wide as the
				// column, its height following the ratio; in normal flow it kept its natural width
				replacedBox.stretchLine(vertical, flow.box.getLineSize());
			}
		}
			break;
		case BLOCK: {
			AbstractBlockBox blockBox = (AbstractBlockBox) flowBox;
			frame = blockBox.getFrame();
			FlowPos pos = (FlowPos) flowBox.getPos();
			clear = pos.clear;
			// Table-alignment resolution is box-local (shared pos is immutable after recording).
			align = blockBox instanceof FlowBlockBox fb ? fb.getResolvedAlign() : pos.align;
		}
			break;
		case TABLE: {
			TableBox tableBox = (TableBox) flowBox;
			frame = tableBox.getFrame();
			clear = ClearMode.NONE;
			align = null;
		}
			break;
		default:
			throw new IllegalStateException();
		}
		Insets margin = frame.frame.margin;
		amargin = frame.margin;
		double lineSize = box.getLineExtent(params.flow);
		final double cLineSize = flow.box.getLineSize();
		final double lineStop = this.lineAxis + cLineSize;
		// Floats push the border box, and a margin may lie under them (CSS 2.1 §9.5, as Chrome; 2026-12-24): the room is
		// asked for the border box, and what comes back is added to the margins. The margin box was asked for, from the
		// line's start whatever the container's own start, so a block image beside a left float in a container 50px in
		// stood 50px further right, and a margin counted again after the float.
		final double fixedStart = (vertical ? margin.getTopType() : margin.getLeftType()) == LengthType.AUTO ? 0
				: vertical ? amargin.top : amargin.left;
		final double fixedEnd = (vertical ? margin.getBottomType() : margin.getRightType()) == LengthType.AUTO ? 0
				: vertical ? amargin.bottom : amargin.right;
		final double boxStart = this.lineAxis + fixedStart, boxStop = lineStop - fixedEnd;
		final double boxSize = lineSize - fixedStart - fixedEnd;
		double xMarginStart = 0, lineEnd = boxStop, xMarginEnd = 0;
		if (this.getFloatingCount() > 0) {
			// Check clear and prevent replaced boxes and tables from overlapping floating boxes.
			// *** Note that CLEAR_NONE is also checked. ***
			final double pageStart;
			final double marginAdjust = frame.getMarginPageStart(params.flow);
			pageStart = this.pageAxis - marginAdjust;
			final ExclusionSpace snapshot = this.snapshotExclusions();
			final ExclusionSpace.BoundAvoidance found = snapshot.findBoundAvoidance(pageStart, boxStart, boxSize,
					boxStop, marginAdjust, clear);
			xMarginStart = found.xMarginStart();
			lineEnd = found.lineEnd();
			if (found.clearingExclusion() != null) {
				this.poLastMargin = this.neLastMargin = 0;
				this.pageAxis = found.clearPageEnd();
			}
		}
		final ExclusionSpace pageSpace = this.pageFloatExclusionsForLineLayout();
		if (!pageSpace.isEmpty()) {
			// Also avoid page-float bands (2026-10-05). Tables/replaced elements do not lay out their contents with page
			// exclusions, so starting in a bottom-figure band caused overlap (in a vertical book). Place beside
			// the figure if it fits; otherwise, move to the band end (page edge) and carry over to the next page.
			// The cursor is where the margin box starts once the preceding margin collapses with this one, so the border
			// box starts one collapsed margin further on. Until 2026-10-17 the margin was subtracted instead: a table with
			// a top margin right after a full-width figure escaped the check and overlapped it, and one moved below a band
			// got its margin twice.
			final double marginAdjust = frame.getMarginPageStart(params.flow);
			double pageStart = this.pageAxis
					+ (marginAdjust >= 0 ? Math.max(0, marginAdjust - this.poLastMargin) : marginAdjust);
			final AxisSpan floatRoom = new AxisSpan(boxStart + xMarginStart, lineEnd);
			for (;;) {
				final double bandEnd = pageSpace.bandEndAt(pageStart);
				if (Double.isNaN(bandEnd)) {
					break;
				}
				final AxisSpan room = pageSpace.narrowLineBandAt(pageStart, floatRoom);
				if (LayoutUtils.compare(room.extent(), boxSize) >= 0) {
					xMarginStart = room.start() - boxStart;
					lineEnd = room.end();
					break;
				}
				// Below the band, keeping the box's own margin from the figure; the margin may reach the next band of
				// figures stacked there, so look again from the new start
				this.poLastMargin = this.neLastMargin = 0;
				this.pageAxis = bandEnd;
				final double next = bandEnd + marginAdjust;
				if (LayoutUtils.compare(next, pageStart) <= 0) {
					break;
				}
				pageStart = next;
			}
		}
		xMarginEnd = boxStop - lineEnd;

		//
		// ■ Calculate normal-flow margins (pure calculation in resolveAutoMargins; 2026-07-30).
		// Do not resolve flex-item auto margins again: FlexBuilder has already resolved them
		// (see the description of FlowBlockBox.coordinatorOwnsAutoMargins).
		//
		if (align != null
				&& !(flowBox instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox fb
						&& fb.coordinatorOwnsAutoMargins())) {
			resolveAutoMargins(vertical,
					!vertical && params.direction == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL,
					frame, margin, amargin, cLineSize, lineSize, xMarginStart, xMarginEnd, align);
		}
		if (isStreamedColumnFlex(flow.box)) {
			// A table or replaced flex item does not collapse its margin with the preceding item's.
			this.poLastMargin = this.neLastMargin = 0;
			this.advanceStreamedFlexGap(flow);
		}
		// Collapse the block-start margin with the preceding one (2026-10-27: the top margin was taken in vertical writing
		// too, so a table or block image added its margin-block-start to the paragraph's, and a margin: 10pt 0 written for
		// horizontal writing took the paragraph's away; seen by the sweep's writing-mode mirror check)
		final boolean moved = this.placingMovedFlow(flow);
		this.collapseStartMargin(frame, params.flow, moved);
		// The end margin goes to the side of its sign (2026-12-09, real-site A/B, arstechnica.com: the 16px end margin of
		// the photo credit's inline-flex was also kept as the last negative margin, and the -16px top of the text settings
		// bar after it took 16px more, so the bar covered the credit)
		final double marginEnd = frame.getMarginPageEnd(params.flow);
		this.poLastMargin = Math.max(0, marginEnd);
		this.neLastMargin = Math.min(0, marginEnd);
		flow.box.addFlow(flowBox, this.pageAxis - flow.pageAxis);

		this.pageAxis += flowBox.getPageExtent(params.flow);
		this.limitReplayedEndMargin(marginEnd, moved);
		flow.box.setPageAxis(this.pageAxis - flow.pageAxis);
	}

	private boolean placingMovedFlow(final Flow parent) {
		return this instanceof RootBuilder root && root.atResumedPageStart(parent);
	}

	private void collapseStartMargin(final AbsoluteRectFrame frame, final WritingMode flow, final boolean moved) {
		double marginStart = frame.getMarginPageStart(flow);
		// During page replay even a box moved whole may contain a child reaching back onto the previous page
		// (2026-12-19, bunny.net: -286px inside a section with 60px padding lost the price). Trim only the excess
		// in the used frame. The pending negative margin is already in the cursor and collapses with this one.
		if (moved && marginStart < this.neLastMargin && marginStart < this.neLastMargin - this.pageAxis) {
			marginStart = this.neLastMargin - this.pageAxis;
			switch (flow) {
			case TB -> frame.margin.top = marginStart;
			case RL -> frame.margin.right = marginStart;
			case LR -> frame.margin.left = marginStart;
			}
		}
		if (marginStart >= 0) {
			if (marginStart > this.poLastMargin) {
				this.pageAxis -= this.poLastMargin;
				this.poLastMargin = marginStart;
			} else {
				this.pageAxis -= marginStart;
			}
		} else {
			if (marginStart < this.neLastMargin) {
				this.pageAxis -= this.neLastMargin;
				this.neLastMargin = marginStart;
			} else {
				this.pageAxis -= marginStart;
			}
		}
	}

	private void limitReplayedEndMargin(final double marginEnd, final boolean moved) {
		if (moved && marginEnd < 0 && this.pageAxis < 0) {
			this.pageAxis = 0;
		}
	}

	/** Receives a float. Mid-line, either places it on the current line or defers it until line end. */
	private void addFloatBound(final IBox box) {
		if (box.getType() == BoxType.REPLACED) {
			AbstractReplacedBox replacedBox = (AbstractReplacedBox) box;
			LayoutUtils.calculateReplacedSize(this, replacedBox);
		}

		// Float
		final IFloatBox floatBox = (IFloatBox) box;
		if (DebugFlags.FLOAT_TRACE) {
			final StringBuilder where = new StringBuilder();
			final StackTraceElement[] st = new Throwable().getStackTrace();
			for (int k = 1; k < Math.min(st.length, 7); ++k) {
				where.append(' ').append(st[k].getMethodName()).append(':').append(st[k].getLineNumber());
			}
			System.err.println("[float] 受理 side=" + floatBox.getFloatPos().floating + " box="
					+ System.identityHashCode(floatBox) + " 経路" + where);
		}
		if (this.textBuilder != null && this.textBuilder.getLineAxis() > 0) {
			// A float appearing mid-line. If on the line-end side and it fits in the current line's
			// remaining width, place it at the current line's top and narrow the line immediately
			// (CSS 2.1 §9.5, as in browsers; kabutan 2026-08-08).
			// If it does not fit, is on the line-start side, or has clear, defer to line end
			// and place in the next band as before.
			if (!this.tryFloatOnCurrentLine(floatBox)) {
				this.toAddFloating(floatBox);
			}
		} else {
			this.addFloating(floatBox);
		}
	}

	/**
	 * Called by {@link TextBuilder} for an absolutely positioned box it puts in a line, which comes in neither through
	 * {@link #addBound} nor as room the line takes (2026-10-24, BreakableBuilder counts it as placed on the page).
	 */
	void inlineAbsoluteAdded() {
	}

	/** Registers an absolutely positioned box and its static position with the flow owner. */
	private void addAbsoluteBound(final IBox box) {
		// Ordinary absolute/fixed positioning
		final IAbsoluteBox absoluteBox = (IAbsoluteBox) box;
		final AbsolutePos pos = absoluteBox.getAbsolutePos();
		final Flow flow = this.getFlow();
		final AbstractContainerBox contextBox = flow.box;
		if (absoluteBox.getTableBlock() != null) {
			if (box.getType() == BoxType.REPLACED) {
				((AbstractReplacedBox) box).calculateFrame(contextBox.getLineSize());
			}
			absoluteBox.getTableBlock().addTableAbsolute(absoluteBox);
			return;
		}
		double staticX = this.lineAxis - flow.lineAxis;
		double staticY = this.pageAxis - flow.pageAxis;
		if (pos.usesStaticPageAxis(flow.box.getBlockParams().flow)) {
			assert pos.autoPosition == AutoPosition.BLOCK : box.getParams();
			if (this.textBuilder != null) {
				staticY += this.textBuilder.getVirtualClosedPageAxis(this.pendingText);
			} else {
				staticY += new TextBuilder(this, this.breakToken).getVirtualClosedPageAxis(this.pendingText);
			}
		}
		if (box.getType() == BoxType.REPLACED) {
			// Converting the static position in RL vertical writing to physical coordinates requires
			// the box's page-direction size, so finalize it before passing it to the absolute registry.
			((AbstractReplacedBox) box).calculateFrame(contextBox.getLineSize());
		}
		contextBox.addAbsolute(absoluteBox, staticX, staticY);
	}

	/**
	 * Adds a visual rescue split remainder fragment to the flow
	 * (added 2026-07-25).
	 *
	 * <p>
	 * Does <b>not</b> disguise the BoxType and send it through ordinary
	 * {@link #addBound(net.zamasoft.foliojet.layout.box.IBox)}. Fragments are short-lived drawing decorators
	 * with neither {@code ReplacedParams} nor {@code AbsoluteRectFrame}, so that path always fails on a cast.
	 * </p>
	 *
	 * <p>
	 * Since a fragment is a geometric slice of an already laid-out original box, this only adds its
	 * occupied extent at the current page-direction cursor. Performs <b>no</b> margin recalculation,
	 * alignment recalculation, or exclusion-area avoidance:
	 * </p>
	 *
	 * <ul>
	 * <li>The original box determines its line-direction position from its own margins, so it always
	 * matches the first fragment.</li>
	 * <li>The top margin is part of the original box's geometry within the first fragment and is absent
	 * from continuation fragments (cut surfaces receive no decorations). Adding a margin here would
	 * therefore count it twice.</li>
	 * <li>The bottom margin is likewise part of the final fragment's geometry. Margin collapsing
	 * immediately after the fragment resumes from that internal bottom margin.</li>
	 * </ul>
	 *
	 * @param box remainder fragment
	 */
	public void addRescueBound(final net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox box) {
		if (this.textSession != null) {
			this.textSession.abortToLegacy();
		}
		this.requireNoOpenTextBuilder("(no context)");
		final Flow flow = this.getFlow();
		final BlockParams params = flow.box.getBlockParams();
		// Do not collapse margins before the fragment (the cut surface has no decorations).
		this.poLastMargin = this.neLastMargin = 0;
		flow.box.addFlow(box, this.pageAxis - flow.pageAxis);
		this.pageAxis += box.getPageExtent(params.flow);
		flow.box.setPageAxis(this.pageAxis - flow.pageAxis);
		// After the fragment, resume collapsing from the original box's bottom margin
		// (included in the final fragment's geometry).
		final double bottomMargin = box.isLastFragment() ? box.sourceCollapsibleEndMargin(params.flow) : 0;
		this.poLastMargin = this.neLastMargin = bottomMargin;
	}

	/**
	 * Sets the position of a left float.
	 *
	 * @param box
	 */
	protected void addStartFloat(IFloatBox box) {
		// 1. The reference left/right edge of a floating box does not extend outside the containing box.
		// 2. A floating box following another floating box is placed either beside or below it.
		// 3. Left and right floating boxes do not overlap.
		// 4. A floating box's top edge does not extend outside the containing box.
		// 5. A floating box's top edge is no higher than the top edge of any preceding block box.
		// 6. A floating box's top edge is no higher than the top edge of a line box containing a preceding box.
		// 7. A floating box must not extend beyond the containing box's left/right edges unless it is outermost.
		// 8. A floating box must be as high as possible first, and as close to the edge as possible second.
		this.commitFloatPlacement(this.tryFloatPlacement(box, this.snapshotExclusions(), FloatSide.START));
	}

	/**
	 * Sets the position of a right float.
	 *
	 * @param box
	 */
	protected void addEndFloat(IFloatBox box) {
		this.commitFloatPlacement(this.tryFloatPlacement(box, this.snapshotExclusions(), FloatSide.END));
	}

	/**
	 * Searches for a new float's placement without side effects and returns a placement plan
	 * (2026-07-23: unifies the search loops duplicated in
	 * addStartFloat/addEndFloat; behavior unchanged). All inputs are measured physical values
	 * (the {@code exclusions} snapshot and current cursor). Changes no builder state;
	 * discarding the plan rolls back the attempt.
	 *
	 * <p>
	 * The "float cannot be higher than this" constraint (the top of the last placed float) comes
	 * from the final {@code exclusions} entry (the same value as the old code's final
	 * {@code floatings} entry; the snapshot preserves order).
	 * </p>
	 */
	final FloatPlacementDelta tryFloatPlacement(final IFloatBox box, final ExclusionSpace exclusions,
			final FloatSide side) {
		final WritingMode progression = this.getRootBox().getBlockParams().flow;
		final double lineWidth = box.getLineExtent(progression);
		final double pageWidth = box.getPageExtent(progression);
		double pageStart = this.pageAxis;
		if (this.textBuilder != null) {
			pageStart += this.textBuilder.getActualPageAxis();
		}
		final double lineStart0 = this.lineAxis;
		final double lineEnd0 = this.lineAxis + this.getFlowBox().getLineSize();
		double lineStart = lineStart0;
		double lineEnd = lineEnd0;
		if (!exclusions.isEmpty()) {
			final List<FloatExclusion> ascending = exclusions.ascendingByPageEnd();
			pageStart = Math.max(pageStart, ascending.get(ascending.size() - 1).pageSpan().start());

			final FloatPos pos = box.getFloatPos();
			for (;;) {
				final ExclusionSpace.FloatPlacementScan found = exclusions.scanFloatPlacementBand(pageStart,
						lineStart0, lineEnd0, pos.clear);
				pageStart = found.pageStart();
				lineStart = found.lineStart();
				lineEnd = found.lineEnd();
				final double width = lineEnd - lineStart;
				if (LayoutUtils.compare(width, lineWidth) >= 0) {
					// Enough width is available.
					break;
				}
				// If there is not enough space, move down one step and search again.
				if (found.startExclusion() == null && found.endExclusion() == null) {
					break;
				}
				if (found.endExclusion() == null) {
					pageStart = found.startExclusion().pageSpan().end();
				} else if (found.startExclusion() == null) {
					pageStart = found.endExclusion().pageSpan().end();
				} else {
					final double startPageEnd = found.startExclusion().pageSpan().end();
					final double endPageEnd = found.endExclusion().pageSpan().end();
					if (startPageEnd > endPageEnd) {
						pageStart = endPageEnd;
					} else {
						pageStart = startPageEnd;
					}
				}
			}
		}
		// Align END-side floats to the line end, but **never place them before line start (= outside the page)**
		// (2026-08-21, sweep seed 615921). CSS 2.2 §9.5.1 requires START-side floats not to extend
		// before the containing block's line-start edge. Apply the same lower bound to END-side
		// floats wider than the band. Screen browsers allow overflow toward line start
		// (accessible by scrolling), but content placed outside the paper has nowhere else
		// to appear. This is the same print-first decision as the columnInflated clamp
		// (AbstractStaticBlockBox). Applies only to floats wider than the band. Where the builder knows the page area
		// (pageAreaLineStart), the float keeps to the line end and goes no further than the page area's line start and the
		// START floats beside the part out of the band (2026-11-05, triage §174).
		// Move overflow painting of orthogonal vertical-writing floats toward the paper (2026-08-22, sweep seed
		// 1353935): A vertical-writing float in a horizontal-writing containing block can paint beyond its box width
		// with overflow:visible along the inner page axis (= outer line axis). RL overflows physically left,
		// LR physically right. Shift the float inward only by the excess that would fall outside the paper
		// (the same print-first decision as the END-side clamp).
		final double paintedOverflow;
		final WritingMode innerFlow;
		if (progression == WritingMode.TB && box instanceof AbstractContainerBox innerBox
				&& innerBox.getBlockParams().flow.isVertical()) {
			innerFlow = innerBox.getBlockParams().flow;
			paintedOverflow = Math.max(0,
					box.paintedPageExtent(innerFlow) - box.getPageExtent(innerFlow));
		} else {
			innerFlow = progression;
			paintedOverflow = 0;
		}
		final double lineOffset;
		if (side == FloatSide.START) {
			if (innerFlow == WritingMode.RL && paintedOverflow > 0) {
				lineOffset = Math.min(lineStart + paintedOverflow,
						Math.max(lineStart, lineEnd - lineWidth));
			} else {
				lineOffset = lineStart;
			}
		} else if (innerFlow == WritingMode.LR && paintedOverflow > 0) {
			lineOffset = Math.max(lineStart, lineEnd - lineWidth - paintedOverflow);
		} else {
			double floor = lineStart;
			final double areaStart = paintedOverflow > 0 ? Double.NaN : this.pageAreaLineStart(box);
			if (!Double.isNaN(areaStart) && areaStart < lineStart && lineEnd - lineWidth < lineStart) {
				// The band search saw only the floats over the band: a START float beside the box is outside it, and
				// the page floats are in a set of their own
				floor = Math.min(lineStart,
						exclusions.mergedWith(this.pageFloatExclusionsForLineLayout())
								.narrowLineBandOver(pageStart, pageStart + pageWidth, new AxisSpan(areaStart, lineEnd))
								.start());
			}
			lineOffset = Math.max(floor, lineEnd - lineWidth);
		}
		final FloatCommitKind kind = this.classifyFloatPlacement(box, pageStart);
		return new FloatPlacementDelta(box, side, new AxisSpan(lineOffset, lineOffset + lineWidth),
				new AxisSpan(pageStart, pageStart + pageWidth), kind);
	}

	/**
	 * The page area's line start in this builder's line coordinates for placing {@code box}, or NaN where they are not
	 * where it is drawn on the page (2026-11-05, triage §174). A float's content is laid out before the float is placed,
	 * so most builders do not know where their boxes will be on the paper; {@link RootBuilder} does.
	 */
	protected double pageAreaLineStart(final IFloatBox box) {
		return Double.NaN;
	}

	/**
	 * Applies a placement plan to layout state (2026-07-23).
	 * Side effects retain the old code's order: record breakFloats → add to container (update serial) →
	 * exclusion registry (+hidden registry, stable FLOAT_COMP sort) → extend the parent box's page extent.
	 */
	final void commitFloatPlacement(final FloatPlacementDelta delta) {
		if (DebugFlags.BREAK_TRACE) {
			System.err.println("[float-commit] kind=" + delta.kind() + " el=" + delta.box().getParams().element
					+ " pageSpan=" + delta.pageSpan().start() + ".." + delta.pageSpan().end() + " limit="
					+ (this instanceof BreakableBuilder bb ? bb.getPageLimit() : Double.NaN));
		}
		if (delta.kind() != FloatCommitKind.PLACED) {
			this.recordBreakFloat(delta.side());
			if (this instanceof BreakableBuilder breakable && this.getPageContext() != null
					&& !Double.isNaN(breakable.getPageLimit())) {
				// What the float takes past this page, for the livelock guard (RootBuilder.noteFloatCarry)
				this.getPageContext().noteFloatCarry(Math.max(0, delta.pageSpan().end()
						- Math.max(delta.pageSpan().start(), breakable.getPageLimit())));
			}
		}
		// Placement
		final double lineOffset = delta.lineSpan().start();
		final double pageStart = delta.pageSpan().start();
		final Flow flow = this.getFlow();
		// At the fragment start the break would keep it (FloatSplitPlan): the float that goes on past the frames before it
		final boolean forceMoveFromBottomBand = delta.kind() == FloatCommitKind.MOVE_TO_NEXT
				&& this instanceof RootBuilder root
				&& (root.hasTwoDimensionalBottomFloatLimit() || root.isFloatAtFragmentStart(pageStart));
		if (forceMoveFromBottomBand
				&& flow.box.getContainer() instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer container) {
			container.addFloating(delta.box(), lineOffset - flow.lineAxis, pageStart - flow.pageAxis, true);
		} else {
			flow.box.addFloating(delta.box(), lineOffset - flow.lineAxis, pageStart - flow.pageAxis);
		}
		if (delta.kind() == FloatCommitKind.MOVE_BY_CLEAR) {
			// Deferring clear preserves the current root-only extent rule (unlike ordinary extendParents,
			// it does not update parent extents while nested).
			// Do not silently normalize this asymmetry.
			if (this.flowStack == null || this.flowStack.isEmpty()) {
				this.getRootBox().setPageAxis(delta.pageSpan().end());
			}
			return;
		}
		if (delta.kind() != FloatCommitKind.MOVE_TO_NEXT) {
			final WritingMode progression = this.getRootBox().getBlockParams().flow;
			this.addFloating(new LayoutContext.Floating(delta.box(), lineOffset, pageStart, progression));
		}
		// 2026-09-04: Report the atomic floor only from this single point where placement is finalized.
		if ((delta.kind() == FloatCommitKind.PLACED || delta.kind() == FloatCommitKind.SPLIT_AT_BREAK)
				&& this instanceof RootBuilder root) {
			final WritingMode ownerFlow = flow.box.getBlockParams().flow;
			final boolean first = root.isFloatAtFragmentStart(pageStart);
			final BoxType boxType = delta.box().getType();
			final net.zamasoft.foliojet.layout.box.params.PageBreakMode pageBreakInside = boxType == BoxType.BLOCK
					? ((AbstractContainerBox) delta.box()).getBlockParams().pageBreakInside
					: null;
			if (FloatMeasurement.isUnsplittable(boxType, FloatMeasurement.sameWritingAxis(ownerFlow, delta.box()),
					FloatMeasurement.clipsPageExtent(delta.box()), pageBreakInside, first)) {
				root.reportAtomicFloatPlacement(delta.box(), ownerFlow, pageStart);
			}
		}
		// Extend ancestor box widths.
		this.extendParents(pageStart, delta.pageSpan().extent());
	}

	private void extendParents(final double pageStart, final double pageWidth) {
		// Extend ancestor box widths for floating boxes.
		Flow contextFlow = this.getSubContextFlow();
		double pageAxis = pageStart + pageWidth;
		// A float in columns has its place only after they are balanced: its end is not a floor for the boxes outside
		// (setPageAxisAtChildEnd; mirror seed 45251085)
		boolean inColumns = false;
		int i;
		if (this.flowStack != null) {
			i = this.flowStack.size() - 1;
			for (; i >= 0; --i) {
				contextFlow = (Flow) this.flowStack.get(i);
				final BlockParams params = contextFlow.box.getBlockParams();
				inColumns |= contextFlow.box.getColumnCount() > 1 || params.columns.count >= 2;
				if (this.independentFloatScopeOwners != null
						&& this.independentFloatScopeOwners.contains(contextFlow.box)) {
					contextFlow.box.setPageAxis(pageAxis - contextFlow.pageAxis);
					if (!inColumns) {
						contextFlow.box.noteFloatPageEnd(pageAxis - contextFlow.pageAxis);
					}
					// Propagate only the specified dimensions of overflow:hidden or the finalized inner
					// extent of a BFC created by a writing-mode change to ancestors.
					pageAxis = contextFlow.box.getInnerPageExtent(params.flow) + contextFlow.pageAxis;
				}
			}
		} else {
			i = -1;
		}
		if (i == -1) {
			AbstractContainerBox rootBox = this.getRootBox();
			rootBox.setPageAxis(pageAxis);
			// A root that holds its floats (isOwnContextRoot) holds those in its columns too (triage §135, seed
			// 46544470): the balanced columns do not count a float in them, so a vertical-rl box around two columns
			// holding only a float shrank to 0pt after them and left the float off the paper.
			if (!inColumns || rootBox instanceof FlowBlockBox root && root.isOwnContextRoot()) {
				rootBox.noteFloatPageEnd(pageAxis);
			}
		}
	}

	/**
	 * Attempts to place a line-end float encountered mid-line on the current line (2026-08-08).
	 * Of CSS 2.1 §9.5's rule to place a mid-line float at the current line box's top and narrow the line
	 * if it fits, implements only the line-end side, which does not require moving already placed content.
	 * The line-start side requires relaying out existing content, so it remains deferred until line end.
	 *
	 * @return true if placed; if false, the caller uses the existing deferral path
	 */
	private boolean tryFloatOnCurrentLine(final IFloatBox box) {
		final FloatPos pos = box.getFloatPos();
		if (pos.floating != FloatSide.END) {
			return false;
		}
		// The exclusion-band scan (scanFloatPlacementBand) resolves clear as is.
		// If clear requires a position below the current line's top, the pageStart check
		// falls back to deferral (clear:left in 021-RIGHT_clear, matching Chrome observations).
		final WritingMode progression = this.getRootBox().getBlockParams().flow;
		final double lineWidth = box.getLineExtent(progression);
		final double pageWidth = box.getPageExtent(progression);
		// Top of the current line (excludes the open line's height).
		final double lineTop = this.pageAxis + this.textBuilder.getPageAxis();
		final double lineStart0 = this.lineAxis;
		final double lineEnd0 = this.lineAxis + this.getFlowBox().getLineSize();
		double lineEnd = lineEnd0;
		final ExclusionSpace exclusions = this.snapshotExclusions();
		if (!exclusions.isEmpty()) {
			// If the current line's top violates the constraint not to place above the top
			// of preceding floats, same-line placement is impossible.
			final List<FloatExclusion> ascending = exclusions.ascendingByPageEnd();
			if (LayoutUtils.compare(ascending.get(ascending.size() - 1).pageSpan().start(), lineTop) > 0) {
				return false;
			}
			final ExclusionSpace.FloatPlacementScan found = exclusions.scanFloatPlacementBand(lineTop, lineStart0,
					lineEnd0, pos.clear);
			if (LayoutUtils.compare(found.pageStart(), lineTop) != 0) {
				return false;
			}
			lineEnd = found.lineEnd();
		}
		final double lineOffset = lineEnd - lineWidth;
		// 2026-09-04: Classify first to avoid narrowing a MOVE_TO_NEXT line and leaving unused space behind.
		// Provisionally, as the line may still refuse the float, which then goes below the line: a classification at
		// the line's top recorded the split progress of a float at the head of a page there, and the real page start
		// on the next page compared its remainder with that record, found no progress and placed it whole,
		// overflowing (2026-12-22, measured round 114 of COPPER 4, virtualbrest.ru: a right float as wide as the
		// line, after an inline-block header, lost its last two pages).
		FloatCommitKind kind;
		this.provisionalFloatClassification = true;
		try {
			kind = this.classifyFloatPlacement(box, lineTop);
		} finally {
			this.provisionalFloatClassification = false;
		}
		if (kind == FloatCommitKind.PLACED || kind == FloatCommitKind.SPLIT_AT_BREAK) {
			// Only when actually retaining it in the current fragment, narrow the line up to
			// its existing content (textIndent + finalized and pending advances).
			if (!this.textBuilder.narrowCurrentLine(lineOffset)) {
				return false;
			}
		}
		// The float is held here: classify again, keeping the records (the same answer)
		kind = this.classifyFloatPlacement(box, lineTop);
		this.commitFloatPlacement(new FloatPlacementDelta(box, FloatSide.END,
				new AxisSpan(lineOffset, lineOffset + lineWidth), new AxisSpan(lineTop, lineTop + pageWidth),
				kind));
		if (this.floatings != null) {
			// Restore ascending bottom-edge order in the registry (as in addFloating(IFloatBox);
			// the current line's top can be above existing floats' bottom edges).
			Collections.sort(this.floatings, FLOAT_COMP);
		}
		return true;
	}

	/**
	 * Schedules a float for addition.
	 *
	 * @param box
	 */
	private void toAddFloating(IFloatBox box) {
		if (this.toAddFloatings == null) {
			this.toAddFloatings = new ArrayList<IFloatBox>();
		}
		this.toAddFloatings.add(box);
		if (this.textBuilder == null) {
			this.checkFloatings();
		}
	}

	/**
	 * Adds any scheduled floats.
	 */
	void checkFloatings() {
		if (this.toAddFloatings == null || this.toAddFloatings.isEmpty()) {
			return;
		}
		for (Iterator<IFloatBox> i = this.toAddFloatings.iterator(); i.hasNext();) {
			IFloatBox box = (IFloatBox) i.next();
			i.remove();
			this.addFloating(box);
		}
	}

	private void addFloating(IFloatBox box) {
		if (DebugFlags.FLOAT_TRACE) {
			System.err.println("[float] 配置 side=" + box.getFloatPos().floating + " box="
					+ System.identityHashCode(box) + " builder=" + System.identityHashCode(this));
		}
		if (LOG.isLoggable(Level.FINE)) {
			LOG.fine("Add float: " + box.getParams().element + "/" + this.getFlow().box.getParams().element);
		}
		FloatPos pos = box.getFloatPos();
		switch (pos.floating) {
		case FloatSide.START:
			this.addStartFloat(box);
			break;
		case FloatSide.END:
			this.addEndFloat(box);
			break;
		default:
			throw new IllegalStateException();
		}
		if (this.floatings != null) {
			// Sort bottom edges starting from the bottom.
			// This sort must be stable.
			Collections.sort(this.floatings, FLOAT_COMP);
			this.noteFloatingsChanged();
		}
	}

	private void addFloating(LayoutContext.Floating floating) {
		if (this.floatings == null) {
			this.floatings = new ArrayList<Floating>();
		}
		this.floatings.add(floating);
		this.noteFloatingsChanged();
		if (this.noOverflowFloatings != null && !this.noOverflowFloatings.isEmpty()) {
			List<Floating> floatings = (List<Floating>) this.noOverflowFloatings
					.get(this.noOverflowFloatings.size() - 1);
			floatings.add(floating);
		}
	}

	/**
	 * Rebuilds the overflow:hidden float registries ({@link #noOverflowFloatings}) from active hidden
	 * flows on the current flowStack after crossing a fragment boundary (page/column break)
	 * (2026-07-23).
	 *
	 * <p>
	 * Previously, {@code resetFragmentCursor()} reset only {@code floatings} to null without touching
	 * these registries. Thus, on PAGE breaks (flowStack.clear() followed by resumed execution that
	 * pushes registries again for hidden flows), the old fragment's scope entries remained without
	 * being popped. This did not affect layout results (pop always took the newest last entry,
	 * and removeAll did nothing), but old Floating/IFloatBox references could not be garbage-collected
	 * until document end, at a cost of page count × hidden depth × float count.
	 * </p>
	 *
	 * <p>
	 * For PAGE (called immediately after {@code flowStack.clear()}), the result is null: resumed hidden
	 * flows push new registries in {@code startFlowBlock()}. For COLUMN (called immediately after
	 * {@code pruneFlowStackTo()} + {@code resetFragmentCursor()}), pushes an empty registry for each
	 * retained hidden flow. Those flows do not reenter {@code startFlowBlock()}, so failing to repush
	 * would break the pop at completion. In both cases, {@code floatings} itself is already reset
	 * (checked by an assertion), so old floats need not be inherited; empty registries suffice
	 * (no owner assignment needed).
	 * </p>
	 */
	protected final void rebuildNoOverflowFloatingScopes() {
		assert this.floatings == null;
		this.noOverflowFloatings = null;
		this.independentFloatScopeOwners = null;
		if (this.flowStack == null) {
			return;
		}
		BlockParams parentParams = this.contextFlow.box.getBlockParams();
		for (int i = 0; i < this.flowStack.size(); ++i) {
			final Flow flow = (Flow) this.flowStack.get(i);
			final FlowBlockBox flowBox = (FlowBlockBox) flow.box;
			if (flow.flexItem || establishesIndependentFloatScope(flowBox, parentParams)) {
				if (this.noOverflowFloatings == null) {
					this.noOverflowFloatings = new ArrayList<List<Floating>>();
					this.independentFloatScopeOwners = new ArrayList<AbstractContainerBox>();
				}
				this.noOverflowFloatings.add(new ArrayList<Floating>());
				this.independentFloatScopeOwners.add(flowBox);
			}
			parentParams = flowBox.getBlockParams();
		}
		this.noteFloatingsChanged();
	}

	/**
	 * Whether {@code box} is a column flex container whose items are laid out here in normal flow (2026-10-08).
	 * Eligible flex containers place {@code FlexItemBox}es through {@code FlexBuilder} and never open their items with
	 * {@link #startFlowBlock}, so a flex container reaching this builder as a flow parent is one that
	 * {@code FlexBuilderLifecycle.eligible} turned down: in the column direction, one whose main size is not a definite
	 * length. Its free space is zero, so grow and shrink do nothing and each item's main size follows from its own
	 * flex-basis ({@link FlowBlockBox#applyStreamedFlexBasis}); items do not collapse margins. Everything that needs all
	 * items (reverse, order, free-space distribution, alignment other than stretch) stays out of this streamed path
	 * (design: copperpdf4/docs/design/column-flex-indefinite-main-design.md).
	 */
	/**
	 * Advances past the main-axis gap ({@code row-gap}) before an item of a streamed column flex container, unless it is
	 * the first item of this fragment (2026-10-08). Text directly in the container is an item too
	 * ({@link #requireTextBlock}).
	 */
	private void advanceStreamedFlexGap(final Flow containerFlow) {
		containerFlow.flexTextPlaced = false;
		if (containerFlow.flexItemPlaced) {
			this.pageAxis += ((net.zamasoft.foliojet.layout.box.impl.FlexBox) containerFlow.box).getFlexParams().rowGap;
		}
		containerFlow.flexItemPlaced = true;
	}

	/**
	 * Where an item of a column flex laid out in normal flow goes across the column (2026-10-09): its
	 * {@code align-self}, else the container's {@code align-items}. Null for stretch, or when {@code container} is not
	 * such a column. Physical start/end of the line axis (left/right in horizontal writing): flex-start is the right
	 * in horizontal {@code direction: rtl} (2026-11-30, as {@code FlexBuilder.lineAxisRtl} places the items of the
	 * columns it lays out).
	 */
	public static net.zamasoft.foliojet.layout.box.params.Align streamedColumnAlign(final IBox container,
			final net.zamasoft.foliojet.layout.box.params.FlexItemSpec spec) {
		if (!isStreamedColumnFlex(container)) {
			return null;
		}
		final net.zamasoft.foliojet.layout.box.params.BoxAlignment align = net.zamasoft.foliojet.layout.box.params.BoxAlignment
				.resolve(spec == null ? net.zamasoft.foliojet.layout.box.params.BoxAlignment.AUTO : spec.alignSelf(),
						((net.zamasoft.foliojet.layout.box.impl.FlexBox) container).getFlexParams().alignItems);
		final net.zamasoft.foliojet.layout.box.params.FlexParams params = ((net.zamasoft.foliojet.layout.box.impl.FlexBox) container)
				.getFlexParams();
		final boolean rtl = !params.flow.isVertical()
				&& params.direction == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL;
		return switch (align) {
		case CENTER, SAFE_CENTER -> net.zamasoft.foliojet.layout.box.params.Align.CENTER;
		case END, SAFE_END -> rtl ? net.zamasoft.foliojet.layout.box.params.Align.START
				: net.zamasoft.foliojet.layout.box.params.Align.END;
		case START -> rtl ? net.zamasoft.foliojet.layout.box.params.Align.END
				: net.zamasoft.foliojet.layout.box.params.Align.START;
		default -> null;
		};
	}

	/** Whether either margin along the line axis is auto (such an item is not stretched, css-flexbox-1 §9.4 step 11). */
	private static boolean lineAutoMargin(final net.zamasoft.foliojet.layout.box.params.Insets margin,
			final boolean vertical) {
		return vertical ? margin.getTopType() == LengthType.AUTO || margin.getBottomType() == LengthType.AUTO
				: margin.getLeftType() == LengthType.AUTO || margin.getRightType() == LengthType.AUTO;
	}

	public static boolean isStreamedColumnFlex(final IBox box) {
		// isPageAtomicNow: true once FlexBuilder placed the items (its continuation fragments are restyled through
		// this builder too, item by item, and must keep FlexBuilder's sizes).
		return box instanceof net.zamasoft.foliojet.layout.box.impl.FlexBox flex
				&& !flex.getFlexParams().flexDirection.isRow() && !flex.isPageAtomicNow();
	}

	/**
	 * Margins of boxes establishing independent formatting contexts do not collapse with their content's
	 * margins (CSS 2.1 §8.3.1, css-flexbox-1 §3, css-grid-1 §3).
	 *
	 * <ul>
	 * <li>flex/grid (2026-10-04): FlexBuilder/GridBuilder place their content directly.
	 * Leaving the top margin pending for collapse with children at opening caused it to be mistaken for
	 * the last child's margin at closing and collapsed with the bottom margin, reducing the bottom
	 * margin to "bottom − top" (0 if both were equal).</li>
	 * <li>Non-visible overflow, flow-root, and multi-column layout (2026-10-04, user decision):
	 * top margins previously collapsed with the first child's margin (Chrome does not collapse them).
	 * Bottom margins already did not collapse (except for flow-root).</li>
	 * </ul>
	 */
	private static boolean sealsMargins(final FlowBlockBox flowBox) {
		final BlockParams params = flowBox.getBlockParams();
		return flowBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexBox
				|| flowBox instanceof net.zamasoft.foliojet.layout.box.impl.GridBox
				|| params.overflow != OverflowMode.VISIBLE || params.flowRoot || flowBox.getColumnCount() > 1;
	}

	/**
	 * Whether the box is an item of a flex or grid container. An item opened here is laid out again, stacked on the
	 * items before it (balanced columns, a move to the next page), and it holds its floats as it did when it was
	 * bound: at the stacked places they ran over the next items and the text after the container, and a container of
	 * the opposite block direction took their end for its size (fit seed 56147995, 2026-11-01).
	 */
	private static boolean isContainerItem(final FlowBlockBox flowBox) {
		return flowBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox
				|| flowBox instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox;
	}

	/**
	 * Whether the box narrows to avoid floats (CSS 2.1 §9.5: the border box of a box establishing an
	 * independent formatting context does not overlap a float's margin box). Avoids both normal floats
	 * and page floats (flow-root and non-visible overflow boxes added 2026-10-05). A box whose block direction runs
	 * against its parent's too (2026-11-19, triage §246): it seals its floats ({@link #establishesIndependentFloatScope})
	 * but was laid over the outer ones, so a vertical-lr box after a float in vertical-rl pushed its lines past the
	 * float the way its own blocks run, off the paper (Chrome narrows it beside the float).
	 */
	private static boolean avoidsFloats(final FlowBlockBox flowBox, final BlockParams parentParams) {
		final BlockParams params = flowBox.getBlockParams();
		return flowBox.getColumnCount() > 1 || flowBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexBox
				|| flowBox instanceof net.zamasoft.foliojet.layout.box.impl.GridBox || params.flowRoot
				|| params.overflow != OverflowMode.VISIBLE || reversesBlockDirection(params, parentParams)
				|| isTableWrapper(flowBox);
	}

	/**
	 * Whether the box is the wrapper of a table in normal flow: it carries the table's params, and holds the table
	 * and its captions. It establishes a block formatting context (CSS 2.1 §17.4), so it stands beside floats in the
	 * room they leave, and an auto-width table takes that room for its available width (2026-12-24: the wrapper had
	 * the whole line, so a table beside a left float always fell below it, and one of auto width with more content
	 * than fits beside a float fell below a right float too; Bootstrap 3's media object, whose body is a table cell
	 * of width: 10000px, put every text under its icon). Page floats are left to {@link #addFlowBound}.
	 */
	private static boolean isTableWrapper(final FlowBlockBox flowBox) {
		return flowBox.getBlockParams().getType() == net.zamasoft.foliojet.layout.box.params.ParamsType.TABLE;
	}

	/**
	 * Whether a box's block direction runs against its parent's on the same axis (vertical-lr in vertical-rl and the
	 * other way): CSS Writing Modes 3 §3.2 makes it an independent formatting context. An orthogonal box is laid out
	 * apart already.
	 */
	private static boolean reversesBlockDirection(final BlockParams params, final BlockParams parentParams) {
		return params.flow.isVertical() == parentParams.flow.isVertical() && params.flow != parentParams.flow;
	}

	/**
	 * The room for the margin box of a box that avoids floats, from the room {@code band} the floats leave in the
	 * container's line {@code full}: floats push the border box, and a margin may lie under them (CSS 2.1 §9.5, as
	 * Chrome; 2026-12-24). The margin box was kept clear of the floats, so a margin counted again after a float:
	 * overflow: hidden with margin-left: 60px beside a float 40px wide started 100px in (Chrome 60px), and one of
	 * width: 300px with margin-left: 30px fell below the float in a line of 360px. A negative margin does not pull the
	 * border box under the float either. A side without floats keeps its margin as it is.
	 */
	private AxisSpan marginBoxBand(final FlowBlockBox flowBox, final BlockParams cParams, final AxisSpan band,
			final AxisSpan full) {
		final double insetStart = band.start() - full.start();
		final double insetEnd = full.end() - band.end();
		if (LayoutUtils.compare(insetStart, 0) <= 0 && LayoutUtils.compare(insetEnd, 0) <= 0) {
			return band;
		}
		// The margins of a table are in its params: its wrapper has no frame of its own
		final Insets margin = isTableWrapper(flowBox) ? flowBox.getBlockParams().frame.margin
				: flowBox.getFrame().frame.margin;
		final double base = FlexItemBox.elementInsetBase(this.getFlowBox(), full.extent());
		final boolean vertical = cParams.flow.isVertical();
		final double start = vertical ? LayoutUtils.computeInsetsTop(margin, base)
				: LayoutUtils.computeInsetsLeft(margin, base);
		final double end = vertical ? LayoutUtils.computeInsetsBottom(margin, base)
				: LayoutUtils.computeInsetsRight(margin, base);
		return new AxisSpan(
				LayoutUtils.compare(insetStart, 0) > 0
						? full.start() + Math.max(0, insetStart - (LayoutUtils.isNone(start) ? 0 : start))
						: band.start(),
				LayoutUtils.compare(insetEnd, 0) > 0
						? full.end() - Math.max(0, insetEnd - (LayoutUtils.isNone(end) ? 0 : end))
						: band.end());
	}

	/** Sizes the box in line-direction {@code band}, subtracting insets (the band start is the box's line-direction position). */
	private void calculateSizeIn(final FlowBlockBox flowBox, final AxisSpan band, final double insetStart,
			final double insetEnd) {
		this.calculateSizeIn(flowBox, band.start() - this.lineAxis, band.extent(), insetStart, insetEnd);
	}

	/**
	 * Sizes the box at line-direction position {@code xmargin} and length {@code lineSize}, subtracting insets. Its
	 * percentages refer to the container's line, whatever room floats leave of it.
	 */
	private void calculateSizeIn(final FlowBlockBox flowBox, double xmargin, double lineSize, final double insetStart,
			final double insetEnd) {
		double percentBase = this.getFlowBox().getLineSize();
		if (insetStart != 0 || insetEnd != 0) {
			final double inset = insetStart + insetEnd;
			if (inset < lineSize) {
				xmargin += insetStart;
				lineSize -= inset;
				percentBase -= inset;
			}
		}
		flowBox.calculateSize(this, xmargin, lineSize, percentBase);
	}

	/** Whether {@code band} is narrower than {@code full} (narrowed by floats). */
	private static boolean narrower(final AxisSpan band, final AxisSpan full) {
		return LayoutUtils.compare(band.start(), full.start()) != 0 || LayoutUtils.compare(band.end(), full.end()) != 0;
	}

	/**
	 * Whether a box placed in {@code band} fits beside floats. A box with a specified line-direction size
	 * fits if that size plus frame and margins fits the band; a percentage is of the containing block, as the box was
	 * sized (2026-12-07, round 18, ltn-tw: width:100% footer links resolved to 0 beside a full-width float, "fitted",
	 * and became a clipped one-character column). An auto-sized box fills the band, so assume it fits if its content
	 * width can accommodate one character (Chrome uses the content's min-content size, but this is unknown before
	 * content flows in).
	 */
	private boolean fitsBeside(final FlowBlockBox flowBox, final BlockParams cParams, final AxisSpan band) {
		final LengthType type = flowBox.getBlockParams().size.getLineType(cParams.flow);
		if (type == LengthType.AUTO) {
			return LayoutUtils.compare(flowBox.getInnerLineExtent(cParams.flow),
					flowBox.getBlockParams().fontStyle.getSize()) >= 0;
		}
		return LayoutUtils.compare(this.placedLineExtent(flowBox, cParams, band), band.extent()) <= 0;
	}

	/**
	 * Line-direction space needed by a box placed in {@code band} (border box plus positive line-direction
	 * margins). {@code calculateSize} has added the band's position to the start margin, so exclude it.
	 */
	private double placedLineExtent(final FlowBlockBox flowBox, final BlockParams cParams, final AxisSpan band) {
		final AbsoluteRectFrame frame = flowBox.getFrame();
		final boolean vertical = cParams.flow.isVertical();
		final double offset = band.start() - this.lineAxis;
		return flowBox.getInnerLineExtent(cParams.flow) + frame.getBorderLineExtent(cParams.flow)
				+ Math.max(0, (vertical ? frame.margin.top : frame.margin.left) - offset)
				+ Math.max(0, vertical ? frame.margin.bottom : frame.margin.right);
	}

	/** Frame start of the box about to open, after collapsing with the preceding margin (same calculation as below). */
	private double collapsedBorderStart(final AbsoluteRectFrame frame, final BlockParams cParams) {
		final double marginStart = frame.getMarginPageStart(cParams.flow);
		double start = this.pageAxis;
		if (marginStart >= 0) {
			start -= marginStart > this.poLastMargin ? this.poLastMargin : marginStart;
		} else {
			start -= marginStart < this.neLastMargin ? this.neLastMargin : marginStart;
		}
		return start + marginStart;
	}

	/**
	 * Float boundary of an independent BFC under CSS Writing Modes 3 §3.2 and overflow. Any overflow other than visible
	 * establishes one (CSS 2.1 §9.4.1), auto and scroll as well as hidden (2026-10-09): limited to hidden, an
	 * {@code overflow: auto} box holding only floats stayed 0pt tall and clipped them all, and one with a line of text
	 * clipped what its floats reached below it, while the floats leaked out and pushed the next boxes aside (the
	 * {@code overflow: auto} clearfix and media object, Docusaurus's code blocks). Such a box already avoided outer
	 * floats and kept its margins apart from its children ({@link #avoidsFloats}, {@link #sealsMargins}).
	 */
	private static boolean establishesIndependentFloatScope(final FlowBlockBox flowBox,
			final BlockParams parentParams) {
		final BlockParams params = flowBox.getBlockParams();
		// display:flow-root creates an independent BFC (2026-08-29). Treat like overflow:hidden.
		return isContainerItem(flowBox) || params.overflow != OverflowMode.VISIBLE || params.flowRoot
				|| reversesBlockDirection(params, parentParams);
	}

	public void addTable(final net.zamasoft.foliojet.layout.builder.RetainedTable tableBuilder) {
		tableBuilder.prepareLayout();
		tableBuilder.bind(this);
	}

	public void addGrid(final net.zamasoft.foliojet.layout.builder.RetainedGrid gridBuilder) {
		// Bind immediately in normal flow (track resolution → item bind → placement).
		gridBuilder.bind(this);
	}

	public void addFlex(final net.zamasoft.foliojet.layout.builder.RetainedFlex flexBuilder) {
		// Bind immediately in normal flow (§9.7 resolution → item bind → row placement).
		flexBuilder.bind(this);
	}

	public Builder newBuilder(AbstractBlockBox blockBox) {
		final Builder builder;
		AbstractContainerBox containerBox;
		switch (blockBox.getPos().getType()) {
		case FLOW:
		case TABLE_CAPTION:
			if (blockBox.isFixedMulticolumn()) {
				final FlowBlockBox flowBox = (FlowBlockBox) blockBox;
				containerBox = this.getFlowBox();
				flowBox.calculateSize(this, 0, containerBox.getLineSize());
				final BlockBuilder columns = new ColumnBuilder(this, blockBox);
				if (retainsFlowContent(blockBox)) columns.beginRetainedContext(blockBox);
				return columns;
			}
			// Flow (when page progression directions differ)
		case FLOAT:
		case INLINE: {
			// Float
			// Inline placement
			final AbstractStaticBlockBox staticBlockBox = (AbstractStaticBlockBox) blockBox;
			containerBox = this.getFlowBox();
			if (!LayoutUtils.needsIntrinsicSizing(blockBox)) {
				// Fixed width
				final double spanning = spanningPageFloatLine(this, blockBox);
				if (LayoutUtils.isNone(spanning)) {
					staticBlockBox.shrinkToFit(this, IntrinsicSizes.ZERO, false);
				} else {
					staticBlockBox.shrinkToFit(this, IntrinsicSizes.ZERO, false, spanning, false);
				}
				if (blockBox.isFixedMulticolumn()) {
					// Multi-column layout with a fixed page-direction size
					builder = new ColumnBuilder(this, blockBox);
				} else {
					builder = new BlockBuilder(this, blockBox);
				}
			} else {
				// STF
				blockBox.firstPassLayout(containerBox);
				builder = new TwoPassBlockBuilder(this, blockBox);
			}
		}
			break;

		case ABSOLUTE: {
			final AbsoluteBlockBox absoluteBox = (AbsoluteBlockBox) blockBox;
			if (absoluteBox.getAbsolutePos().fiducial != Fiducial.CONTEXT) {
				// Fixed positioning
				containerBox = this.getPageContext().getRootBox();
			} else {
				// Absolute positioning
				containerBox = this.getContextBox();
			}
			if (!LayoutUtils.needsIntrinsicSizing(blockBox)) {
				// Fixed width
				absoluteBox.shrinkToFit(containerBox, IntrinsicSizes.ZERO);

				// Height is finalized at the end, so reflow even when multi-column height is explicitly specified.
				builder = new BlockBuilder(this, blockBox);
			} else {
				// STF
				absoluteBox.firstPassLayout(containerBox);
				builder = new TwoPassBlockBuilder(this, blockBox);
			}
		}
			break;

		default:
			throw new IllegalStateException();
		}
		if (builder instanceof BlockBuilder retained) {
			retained.beginRetainedContext(blockBox);
		}
		return builder;
	}

	public void finish() {
		try (var retained = this.retainedRoot) {
			this.finishContent();
		} finally {
			this.retainedRoot = null;
		}
	}

	private void finishContent() {
		assert this.flowStack == null || this.flowStack.isEmpty();
		this.requireNoOpenTextBuilder("(no context)");

		final AbstractContainerBox flowBox = (AbstractContainerBox) this.contextFlow.box;
		final BlockParams params = flowBox.getBlockParams();
		if (flowBox.getColumnCount() > 1 && params.columns.fill == Columns.FILL_BALANCE) {
			// Column balancing
			this.pageAxis = this.contextFlow.pageAxis;
			flowBox.balance(this);
		}
		// A box laid out at the root of its own builder that establishes an independent formatting context (an
		// orthogonal flow, or an intrinsic line size with overflow or flow-root) holds its floats in its auto size
		// (CSS 2.1 §10.6.7; 2026-10-28, mirror seeds 45250977 and 45250912). In horizontal writing the end of its last
		// line set it back to the line: a horizontal-tb box in vertical-lr writing was 59.68pt with its float reaching
		// 81.36pt, while the vertical-lr box in horizontal writing, whose page-axis size only grows, held it, and a
		// width: max-content box of overflow: hidden clipped its float to the line.
		if (flowBox instanceof FlowBlockBox root && root.isOwnContextRoot()) {
			final double contained = this.floatContainingPageExtent(true);
			if (contained > flowBox.getInnerPageExtent(params.flow)) {
				flowBox.setPageAxis(contained);
			}
		}
	}

	public void close() {
		this.finish();
	}

	public void setBreakToken(BreakToken breakToken) {
		this.breakToken = this.breakToken.combine(breakToken);
		if (breakToken != BreakToken.MidFlow.UNKNOWN && breakToken.midFlow()) {
			// the rest of a paragraph split by a page or a column
			this.paragraphAfterBlock = false;
		}
	}

	/**
	 * The breaks of a balanced or pretty paragraph whose rest the next text block lays out, and the line size they were
	 * made at ({@link net.zamasoft.foliojet.layout.box.impl.TextBlockBox#restyle}, 2026-12-16), null for none.
	 */
	private int[] keptBreaks = null;

	private int keptBefore = 0;

	private double keptLineSize = Double.NaN;

	/**
	 * Has the next text block, a paragraph laid out again (the rest of one that a page break split), break its lines
	 * after the given counts of glyphs from the paragraph's start, {@code before} of them before the block, where the
	 * line size is the same; null for none.
	 */
	public final void keepBreaks(final int[] breaks, final int before, final double lineSize) {
		this.keptBreaks = breaks;
		this.keptBefore = before;
		this.keptLineSize = lineSize;
	}

	/**
	 * Whether the next text block begins a paragraph: at the start of a flow, or after an in-flow block in it (see
	 * {@link #paragraphAfterBlock}).
	 */
	final boolean beginsParagraph() {
		return !this.breakToken.midFlow() || this.paragraphAfterBlock && this.breakToken == BreakToken.MidFlow.UNKNOWN;
	}

	protected void requireTextBlock() {
		// New text block
		this.requireNoOpenTextBuilder("(no context)");
		// textSession remains while page-break handling during replay creates a new TextBuilder
		// (to clamp the delivery boundary), so check only that it is not recording.
		assert this.textSession == null || !this.textSession.recording();
		final BreakToken breakToken = this.breakToken;
		final boolean beginsParagraph = this.beginsParagraph();
		this.paragraphAfterBlock = false;
		final Flow flow = this.getFlow();
		if (isStreamedColumnFlex(flow.box) && !flow.flexTextPlaced) {
			// Text directly in a streamed column is an anonymous item: the gap separates it from the item before it
			// (2026-10-08). A later text block of the same run continues it.
			this.advanceStreamedFlexGap(flow);
			flow.flexTextPlaced = true;
		}
		this.textBuilder = new TextBuilder(this, breakToken);
		this.breakToken = BreakToken.MidFlow.UNKNOWN;

		double localPageAxis = this.pageAxis - flow.pageAxis;
		flow.box.addFlow(this.textBuilder.textBlockBox, localPageAxis);

		// Start a K-P accumulation session for an eligible paragraph
		// only when opted in (text-wrap-style: pretty).
		if (this.textSession == null && this.optimizedTextEnabled()) {
			this.textSession = TotalFitSession.tryBegin(this, this.textBuilder, breakToken, beginsParagraph);
		}
		if (this.keptBreaks != null && LayoutUtils.compare(flow.box.getLineSize(), this.keptLineSize) == 0) {
			// A balanced or pretty paragraph laid out again keeps its lines on a page as wide as the one it left (a
			// session that begins again breaks them itself)
			this.textBuilder.keepBreaks(this.keptBreaks, this.keptBefore, this.keptLineSize);
		}
		this.keptBreaks = null;
	}

	/**
	 * Returns the delivery boundary of source characters that have physically reached TextBuilder.
	 * When a K-P session is accumulating or replaying, clamps to the first undelivered event's source
	 * position to prevent duplicate delivery from split-paragraph tail replay and the session's remaining
	 * events. Returns unchanged if no session exists.
	 */
	final int clampDeliveredCharEnd(final int deliveredCharEnd) {
		final TotalFitSession session = this.textSession;
		if (session == null) {
			return deliveredCharEnd;
		}
		return session.clampDeliveredCharEnd(deliveredCharEnd);
	}

	/**
	 * Returns whether this context can start a Knuth-Plass line-breaking accumulation session.
	 * Opt-in itself depends on the paragraph's computed value ({@code text-wrap-style: pretty}) and is
	 * checked by {@link TotalFitSession#tryBegin} (2026-07-25, unified under CSS instead of the proprietary
	 * {@code text.line-breaker} property). This checks only context conditions. A paragraph laid out again in the
	 * rest of a page after a break (restyle) gets a session as well (2026-12-15): it was disabled there for the
	 * split-paragraph tail replay, removed on 2026-10-07, and a heading moved whole to the next page came out greedy
	 * (cti.li's chapter titles). The rest of a split paragraph does not begin one ({@link #beginsParagraph}).
	 */
	private boolean optimizedTextEnabled() {
		final RootBuilder root;
		if (this instanceof RootBuilder r) {
			root = r;
		} else if (this.layoutStack != null) {
			root = this.getPageContext();
		} else {
			// Relayout builder without page context
			return false;
		}
		return root != null;
	}

	/**
	 * Returns the open text run's font ({@code null} if absent). Used to restore the font when a
	 * {@link TextBuilder} recreated mid-stream could not inherit it (2026-08-17; the same value
	 * {@link #glyph} uses for lazy creation).
	 */
	FontStyle getOpenRunFontStyle() {
		return this.openRunFontStyle;
	}

	/** @see #getOpenRunFontStyle() */
	FontMetrics getOpenRunFontMetrics() {
		return this.openRunFontMetrics;
	}

	/** The text run the shaper has open ({@link #startTextRun} to {@link #endTextRun}), null fields when none. */
	record OpenRun(FontStyle fontStyle, FontMetrics fontMetrics) {
	}

	/** The run the shaper has open now, for {@link #reopenRun} to give back. */
	final OpenRun openRun() {
		return new OpenRun(this.openRunFontStyle, this.openRunFontMetrics);
	}

	/** Gives back the run {@link #openRun} took, after something that is not the shaper ended it. */
	final void reopenRun(final OpenRun run) {
		this.openRunFontStyle = run.fontStyle();
		this.openRunFontMetrics = run.fontMetrics();
	}

	public void startTextRun(int charOffset, FontStyle fontStyle, FontMetrics fontMetrics) {
		this.openRunFontStyle = fontStyle;
		this.openRunFontMetrics = fontMetrics;
		if (this.textBuilder == null) {
			this.requireTextBlock();
		}
		if (this.textSession != null && this.textSession.recordRun(fontStyle, fontMetrics)) {
			return;
		}
		if (this.textBuilder == null) {
			// The session aborted to legacy and its replay ended on a break between lines that closed the block
			this.requireTextBlock();
		}
		this.textBuilder.startTextRun(fontStyle, fontMetrics);
	}

	public void glyph(int charOffset, char[] ch, int coff, byte clen, int gid) {
		if (this.textSession != null && this.textSession.recordGlyph(charOffset, ch, coff, clen, gid)) {
			return;
		}
		if (this.textBuilder == null) {
			// Fragmentation between lines during flush() may close only TextBuilder while
			// the shaper's text run continues. Create a continuation block only when
			// the next glyph actually arrives (do not synthesize an empty
			// TextBuilder at the end).
			if (this.openRunFontStyle == null || this.openRunFontMetrics == null) {
				throw new IllegalStateException("glyph outside a text run");
			}
			this.requireTextBlock();
			this.textBuilder.startTextRun(this.openRunFontStyle, this.openRunFontMetrics);
		}
		// The source text placed is progress for the page-break guard, where the input stands still while a recorded
		// item streams into the page (2026-12-10, real-site round 38, cortexmetrics.io: a long pre in a full-width
		// flex item ended the document after 57 pages of 166)
		final RootBuilder root = this.getPageContext();
		if (root != null && charOffset >= 0
				&& net.zamasoft.foliojet.layout.fragment.ReplayIntent.current()
						== net.zamasoft.foliojet.layout.fragment.ReplayIntent.MAIN) {
			root.notePlacedSourceCharacters(charOffset + clen);
		}
		this.textBuilder.glyph(charOffset, ch, coff, clen, gid);
	}

	public void endTextRun() {
		try {
			if (this.textSession != null && this.textSession.recordRunEnd()) {
				return;
			}
			// If fragmentation occurs just before run end and no glyph follows,
			// there is no need to recreate TextBuilder.
			if (this.textBuilder != null) {
				this.textBuilder.endTextRun();
			}
		} finally {
			this.openRunFontStyle = null;
			this.openRunFontMetrics = null;
		}
	}

	public void control(final TextControl quad) {
		if (quad instanceof InlineQuad) {
			// Inline box
			final InlineQuad inlineQuad = (InlineQuad) quad;
			switch (inlineQuad.getType()) {
			case InlineQuad.INLINE_START: {
				// Inline start
				final InlineStartQuad inlineStartQuad = (InlineStartQuad) inlineQuad;
				inlineStartQuad.box.fixLineAxis(this.getFlowBox());
			}
				break;

			case InlineQuad.INLINE_END:
			case InlineQuad.INLINE_BLOCK:
				break;

			case InlineQuad.INLINE_ABSOLUTE:
				final InlineAbsoluteQuad inlineAbsoluteQuad = (InlineAbsoluteQuad) inlineQuad;
				if (inlineAbsoluteQuad.box.getType() == BoxType.REPLACED) {
					LayoutUtils.calculateReplacedSize(this, (AbstractReplacedBox) inlineAbsoluteQuad.box);
				}
				break;

			case InlineQuad.INLINE_REPLACED: {
				// Replaced inline
				final InlineReplacedQuad inlineReplacedQuad = (InlineReplacedQuad) inlineQuad;
				LayoutUtils.calculateReplacedSize(this, inlineReplacedQuad.box);
			}
				break;

			default:
				throw new IllegalStateException();
			}
		}
		if (this.textBuilder == null) {
			this.requireTextBlock();
		}
		if (this.textSession != null && this.textSession.recordControl(quad)) {
			return;
		}
		if (this.textBuilder == null) {
			// The session aborted to legacy and its replay ended on a break between lines that closed the block
			this.requireTextBlock();
		}
		this.textBuilder.control(quad);
	}

	public void flush() {
		if (this.textSession != null && this.textSession.recordFlush()) {
			return;
		}
		// flush does nothing for an empty text block (textBuilder was never created).
		// The same null guard as endTextBlock(); this actually occurs during
		// cell-range bind:
		// when a cell contains only a soft hyphen (U+00AD), StyledTextUnitizer creates
		// a textShaper, but WordHyphenator silently drops the Marker
		// (fontMetrics is unset with hyphens:manual). Neither glyph nor control reaches
		// the builder, and the shaper's close chain calls only flush()
		// (2026-07-24, NullPointerException in 040-8BITS_ASCII.html).
		// Live-path cells are recorded by TwoPassBlockBuilder (independent of textBuilder),
		// so this empty flush is reached only during range replay at bind time.
		if (this.textBuilder == null) {
			return;
		}
		while (this.textBuilder.flush())
			;
	}

	public void endTextBlock() {
		this.endTextBlock(false);
	}

	/**
	 * Closes the text block.
	 *
	 * @param fragmentBreak {@code true} when text continues into a subsequent fragment because the
	 *                      fragment's capacity was exceeded, rather than because body content ended
	 */
	protected final void endTextBlock(final boolean fragmentBreak) {
		// End the text block. If content is empty (control() was never called and
		// requireTextBlock() did not create textBuilder), it may still be null
		// when reaching here (2026-07-18, an actual NullPointerException
		// in an empty table cell). Handle this with a null guard
		// as in flush().
		this.closedTextBlock = null;
		if (this.textBuilder != null) {
			if (this.textSession != null) {
				// Choose breakpoints for the accumulated content and replay it (verbatim replay
				// identical to legacy if ineligible). Do nothing on reentry during replay.
				this.textSession.finishSession();
			}
			// A break between lines at the end of the replay may have closed the block already (2026-10-24)
			if (this.textBuilder != null) {
				this.textBuilder.finish(fragmentBreak);
				this.pageAxis += this.textBuilder.getFlowPageAdvance();
				this.closedTextBlock = this.textBuilder.textBlockBox;
				this.textBuilder = null;
			}
		}
		final Flow flow = this.getFlow();
		flow.box.setPageAxis(this.pageAxis - flow.pageAxis);
	}

	/**
	 * Whether this builder lays out a box of its own (a table cell, a float, an item of a flex or grid being stacked
	 * again) with nothing around the text that a line depends on besides its line size: no floats, no line clamp, no
	 * column of a flex container and no text open. Such a layout repeats itself when given its own lines again, which
	 * {@link net.zamasoft.foliojet.layout.box.impl.TextBlockBox#keepLines} relies on (2026-10-31).
	 */
	public final boolean relaysTextAlone() {
		return (this.getClass() == BlockBuilder.class || this.restylesRowSplitItem()) && this.textBuilder == null
				&& this.textSession == null && !this.hasLineExclusions() && !isStreamedColumnFlex(this.getFlow().box)
				&& LineClampState.find(this) == null;
	}

	/** Whether this builder is a page stacking the items of a flex or grid again ({@code RootBuilder}). */
	boolean restylesRowSplitItem() {
		return false;
	}

	/** The block the last {@link #endTextBlock()} closed, null when it closed none. */
	public final net.zamasoft.foliojet.layout.box.impl.TextBlockBox lastClosedTextBlock() {
		return this.closedTextBlock;
	}

	/**
	 * Puts a block with its lines at the cursor, as laying its text out again here would (2026-10-31): the flow takes
	 * it as {@link #requireTextBlock()} does, the cursor advances as {@link #endTextBlock(boolean)} does, and a line that
	 * takes room ends the pending margins as {@link TextBuilder} does.
	 *
	 * @param block       the block
	 * @param token       the token its first line was laid out with
	 * @param pageAdvance how far its lines advance the cursor
	 * @param endsMargins whether a line of it takes room
	 * @return false, with nothing done, when its first line would come out differently here: it was laid out at the
	 *         start of a flow, and this cursor is in the middle of one
	 */
	public final boolean placeTextBlock(final net.zamasoft.foliojet.layout.box.impl.TextBlockBox block,
			final BreakToken token, final double pageAdvance, final boolean endsMargins) {
		if (this.breakToken.midFlow() && !token.midFlow() || this.breakToken.midLine() && !token.midLine()) {
			return false;
		}
		final Flow flow = this.getFlow();
		final double start = this.pageAxis;
		this.breakToken = BreakToken.MidFlow.UNKNOWN;
		this.paragraphAfterBlock = false;
		flow.box.addFlow(block, this.pageAxis - flow.pageAxis);
		this.pageAxis += pageAdvance;
		if (endsMargins) {
			this.poLastMargin = this.neLastMargin = 0;
		}
		flow.box.setPageAxis(this.pageAxis - flow.pageAxis);
		this.textBlockEnded(start);
		return true;
	}

	/**
	 * Called when a text block has ended, closed or {@linkplain #placeTextBlock placed}.
	 *
	 * @param start the cursor before it
	 */
	void textBlockEnded(final double start) {
	}

	/**
	 * Classifies a new float's placement commit without side effects (2026-07-23: splits the
	 * former {@code transferFloatToNextPage} into pure classification and
	 * {@link #recordBreakFloat}). The base implementation always returns {@link FloatCommitKind#PLACED}
	 * (builders without page-break context do not defer floats).
	 */
	FloatCommitKind classifyFloatPlacement(IFloatBox box, double pageStart) {
		return FloatCommitKind.PLACED;
	}

	/**
	 * While set, {@link #classifyFloatPlacement} only answers: it keeps none of its records (a float's split progress
	 * at a fragment start, its no-progress mark, its sheet overrun), for a placement that may not be kept.
	 */
	boolean provisionalFloatClassification = false;

	/**
	 * Hook for recording a float crossing a fragment boundary (2026-07-23).
	 * The base implementation does nothing. {@code BreakableBuilder} implements this by adding to
	 * {@code breakFloats}.
	 */
	void recordBreakFloat(FloatSide side) {
	}
}
