package net.zamasoft.foliojet.layout.builder.impl;

import net.zamasoft.foliojet.layout.fragment.SplitResult;

import net.zamasoft.foliojet.layout.box.params.PageBreakMode;

import java.util.logging.Level;
import java.util.logging.Logger;

import net.zamasoft.foliojet.layout.box.content.BreakMode;
import net.zamasoft.foliojet.layout.box.content.BreakMode.ForceBreakMode;
import net.zamasoft.foliojet.layout.box.content.FloatMeasurement;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.impl.PageBox;
import net.zamasoft.foliojet.layout.box.params.FloatSide;
import net.zamasoft.foliojet.layout.box.params.WritingMode;

import net.zamasoft.foliojet.layout.builder.PageGenerator;
import net.zamasoft.foliojet.layout.constraint.AxisSpan;
import net.zamasoft.foliojet.layout.constraint.ExclusionSpace;
import net.zamasoft.foliojet.layout.constraint.FloatExclusion;
import net.zamasoft.foliojet.layout.util.DebugFlags;

/**
 * Builds the entire document.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: RootBuilder.java 1555 2018-04-26 04:15:29Z miyabe $
 */
public class RootBuilder extends BreakableBuilder {
	private static final Logger LOG = Logger.getLogger(RootBuilder.class.getName());

	/**
	 * State for detecting automatic page breaks without progress (livelock; added 2026-07-27).
	 * Stores the state fingerprints seen within a single resume chain and the occurrence count of each.
	 * Comparing only the immediately preceding state cannot detect livelocks with periods of two or more,
	 * such as A/B/A/B. For details, see
	 * {@link net.zamasoft.foliojet.layout.fragment.ContinuationStats#STALLED_AUTO_BREAK_LIMIT}.
	 */
	private record BreakFingerprint(long ingest, int depth, long pageAxisBits, int target) {
	}

	/** FIFO-prefix placement plan for top page floats. */
	static final class TopFloatPlan {
		final java.util.List<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> boxes;
		final double dy;

		TopFloatPlan(final java.util.List<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> boxes,
				final double dy) {
			this.boxes = java.util.List.copyOf(boxes);
			this.dy = dy;
		}
	}

	/**
	 * Counts the break fingerprints without the flow depth (2026-08-23). In a livelock that repeatedly reenters the same
	 * page break during resumption (wild seed 1490848), each iteration adds an unfinished ResumeSession and an
	 * open-tail flow, changing the physical depth, so a fingerprint with the depth sees every iteration as a different
	 * state and never fires. Nesting 33 page breaks with no input progress and the same cursor and target element is
	 * not progress, even if their depths differ. A second count with the depth was kept beside this one until
	 * 2026-10-11; it grew with the same breaks and was cleared at the same points, so it never reached the threshold
	 * first (the period-two livelock of seed 44749 has a stable depth and is caught here as well).
	 */
	private final java.util.Map<BreakFingerprint, Integer> depthFreeBreakCounts = new java.util.HashMap<>();
	/**
	 * Detects page breaks that keep growing through nesting (2026-10-07, sweep strict seed 12453214). Within
	 * resumption of the previous page break (one level deeper in the resume nesting), a page break with the same
	 * input, target, and depth occurs with the cursor farther ahead each time. The remainder sent to the next page
	 * does not shrink; each iteration lays out more than that remainder and breaks again (continuation fragments of
	 * floats in vertical multi-column layout were rebuilt at the same size, and moved fragments accumulated).
	 * Because the cursor differs each time, the fingerprints do not identify the same state; nesting reached 53,000
	 * levels and overflowed the stack. In ordinary nested page breaks, the cursor stops near the page limit and does
	 * not keep advancing.
	 * <p>
	 * The cursor may also go up and down by turns while growing: a float split at a column's last 4pt into an empty
	 * head and a remainder of its full size, in a four-column multicol on 60pt vertical-lr paper, broke at +43.5pt and
	 * -30pt by turns, 13.5pt farther every two breaks (wild seed 27364217, 2026-10-18; 19124 loops on the cut-down
	 * form too). Or in longer waves: a float with a min-size larger than the page, holding a multicol with a column flex
	 * wider than the page and a float in it, on the same paper, broke 10 to 20 times lower and lower, then higher again,
	 * so a count over the lower of the last two breaks (4777e01c) went back to 0 at every wave; nesting went on to about
	 * 500 levels in 85 s (sweep strict seed 37576227, 2026-10-25, since 8abc2bb0 brought back the float continuation's
	 * floor). Growth over the least cursor of the run counts: a break whose cursor is not more than the comparison's
	 * 0.5pt above the least of the run sets the count back to 0, so 32 nested breaks in a row that stay above the least
	 * are caught. A cursor near the page limit that stays above its least (500, 560, 559, ..., 529) counts too, but only
	 * while the input does not move on and each break nests one level deeper: in the real-world corpus (2026-10-19,
	 * measured again on 2026-10-25), 66 of 235 documents nest breaks with no input progress, up to 172 in a row, and the
	 * cursor never goes above the least of its run.
	 * </p>
	 */
	private BreakFingerprint nestedBreakKey = null;
	private int nestedBreakSessions = -1;
	/** The least cursor of the nested breaks in the current run; NaN when none. */
	private double nestedLeastPageAxis = Double.NaN;
	private int nestedGrowthRun = 0;
	private long breakHistoryIngest = Long.MIN_VALUE;

	// How far the source text placed in the main pass has come, progress for the page-break guard where the input
	// stands still while a recorded item streams into the page (2026-12-10, real-site round 38, cortexmetrics.io: a
	// long pre in a full-width flex item was taken for a livelock). Laying out the same text again does not advance it.
	private int placedSourceCharEnd = -1;
	private int breakHistoryCharEnd = -1;

	/**
	 * The least extent the page's content paints at an automatic page break since the input, the placed text or the
	 * floats last moved on (2026-12-13, page-break sweep, patternfly.org). A grid or flex container of a definite
	 * height lays its items out whole before the page takes any of them: all their text is placed at the first break,
	 * and the later pages take the rest page by page with the input position, the placed text, the cursor and the
	 * target all unchanged. The guard took 32 such pages for a livelock and the tables after page 34 of a
	 * {@code height: 100vh} flex container went off the page. Content that paints less far than ever before since
	 * then (by more than 1pt, as with {@link #leastFloatCarry}) is being taken; content that paints as far or farther
	 * is not, so the stalls the guard is for are still caught. NaN when none.
	 */
	private double leastPaintedExtent = Double.NaN;

	final void notePlacedSourceCharacters(final int end) {
		this.placedSourceCharEnd = Math.max(this.placedSourceCharEnd, end);
	}

	/**
	 * What the floats committed since the last automatic page break carry past their page (2026-10-09). Floats broken
	 * page by page after the end of the input consume their content with the input position, the cursor and the target
	 * all unchanged: rubydoc-api's 47000pt {@code main} float went down by about 766pt a page, yet the guard counted 32
	 * identical breaks and let the remaining 14000 words overflow. A carry below {@link #leastFloatCarry} by more than
	 * 1pt (and the comparison's 0.5pt tolerance) is progress, as are new input events; a carry that stays or grows is
	 * not, so the stalls the guard is for are still caught.
	 */
	private double floatCarry = 0;
	/**
	 * The least {@link #floatCarry} at an automatic page break since the input last advanced or the history was last
	 * cleared (2026-10-16). Compared with the last carry instead, a carry that went down and back up again was progress
	 * at every other break and cleared the history each time, so a page was laid out again without end (seed 20581114
	 * cut down: a 3-column multicol on vertical-rl paper laid page 6 out 24,000 times in 30 s; since 7181a2e6). A carry
	 * that has to go below its least by 1.5pt each time runs out. The cost: when a second long float starts after a
	 * first one ended at the same input position, its carry starts above the least and does not count as progress (an
	 * unmeasured case, not seen in the corpus or the sweep).
	 */
	private double leastFloatCarry = Double.NaN;
	private int stalledBreakRun = 0;
	/** The resume depth ({@code sessions}) at the last automatic page break the guard saw (2026-10-10). */
	private int lastGuardSessions = Integer.MAX_VALUE;
	/** Automatic page-break termination state for scratch builders without a LayoutSource. */
	private boolean autoBreaksAbandoned = false;
	/**
	 * Whether content past the page area starts a new page (2026-10-23). Slides turn it off: a page ends only at a
	 * forced break or a named-page change, and the page box, whose block size is then auto, grows to hold its content
	 * ({@link #RootBuilder(PageGenerator, byte, boolean)}).
	 */
	private boolean autoPageBreaks = true;

	/** Adds what a float committed at a page break carries past its page ({@link #floatCarry}). */
	final void noteFloatCarry(final double extent) {
		this.floatCarry += extent;
	}

	/** Discards automatic page-break stall history after a forced page break or confirmed actual progress. */
	private void clearBreakProgressHistory() {
		this.stalledBreakRun = 0;
		this.floatCarry = 0;
		this.leastFloatCarry = Double.NaN;
		this.leastPaintedExtent = Double.NaN;
		this.lastGuardSessions = Integer.MAX_VALUE;
		this.depthFreeBreakCounts.clear();
		this.clearNestedGrowth();
		this.breakHistoryIngest = Long.MIN_VALUE;
	}

	private void clearNestedGrowth() {
		this.nestedBreakKey = null;
		this.nestedBreakSessions = -1;
		this.nestedLeastPageAxis = Double.NaN;
		this.nestedGrowthRun = 0;
	}

	/** Puts back the page-axis sizes of the open boxes that a page break grew to the cut line and did not use. */
	private void restoreOpenPageAxes(final double[][] marks) {
		for (int i = 0; i < marks.length && i < this.flowStack.size(); ++i) {
			((Flow) this.flowStack.get(i)).box.restorePageAxis(marks[i]);
		}
	}

	/** How far the content of the page paints on the page axis ({@link #leastPaintedExtent}); NaN when unknown. */
	private double paintedPageExtent() {
		if (this.flowStack.isEmpty()) {
			return Double.NaN;
		}
		final net.zamasoft.foliojet.layout.box.AbstractContainerBox box = ((Flow) this.flowStack.get(0)).box;
		return box.paintedPageExtent(box.getBlockParams().flow);
	}

	/**
	 * Checks whether a full automatic page-break cycle leaves the state completely unchanged.
	 *
	 * <p>
	 * <b>Forced page breaks are excluded</b>: page breaks whose count the author specifies are valid even without
	 * consuming content (97 consecutive breaks were observed in practice).
	 * </p>
	 *
	 * @param mode the mode of this page break
	 * @return true if a confirmed livelock requires abandoning the page break
	 */
	private boolean guardBreakProgress(final BreakMode mode) {
		if (!(mode instanceof BreakMode.AutoBreakMode auto)) {
			// Do not measure forced page breaks by progress. Do not carry fingerprints
			// over to the next resume chain either.
			this.clearBreakProgressHistory();
			return false;
		}
		final net.zamasoft.foliojet.layout.fragment.LayoutSource source = this.pageGenerator.getLayoutSource();
		// Input advances while C consumes the queue, too. Fingerprinting the log tail appended by B
		// would misidentify bulk delivery at EOF as a stall.
		final long ingest = (source == null) ? -1L : Math.min(source.nextId(), this.pageGenerator.getDeliveredEventEnd());
		final int depth = this.flowStack.size();
		// Both box and params.element become new instances on every continuation rebuild.
		// identityHashCode treated the logically identical tbody as different on each page,
		// so it failed to detect empty page breaks with the same input position, depth, and cursor
		// (wild seed 7662 produced 1,475 pages). Use an invariant element description as the fingerprint.
		final Object element = auto.box == null || auto.box.getParams() == null ? null
				: auto.box.getParams().element;
		final int target;
		if (element instanceof net.zamasoft.foliojet.css.StructureElement structure) {
			// Use document-order elementKey for real elements and element names for anonymous/pseudo-elements.
			// CSSElement.toString() is unsuitable because it starts with Object.toString().
			target = 31 * Long.hashCode(structure.elementKey())
					+ java.util.Objects.hashCode(structure.lName());
		} else {
			target = element == null ? 0 : element.getClass().getName().hashCode();
		}
		// Continuation rebuilding can alternately cut tbody and its ancestors to reach a new input
		// position, then start the same cycle again. Once any livelock is confirmed in a document,
		// stop all remaining automatic page breaks and let content overflow
		// the current page. Forced page breaks are already excluded at the start of this method.
		if (source != null ? source.areAutoBreaksAbandoned() : this.autoBreaksAbandoned) {
			return true;
		}
		// Discard earlier iterations when input events advance (2026-10-11: the table rows and fragments the row
		// emission consumed counted too; they went with it).
		// Keep the history even when sessions temporarily becomes empty. The period-one loop of seed 7662
		// finishes each page's resumption before proceeding to the next identical page break;
		// resetting there would miss a livelock that the previous detection caught.
		final double carry = this.floatCarry;
		// Not when this break is nested deeper in resumes than the last one (2026-10-10, 19127): such a break recurses,
		// and counting its float carry as progress let it recurse until the stack overflowed (seed 11535244). A break at
		// the same depth, as in the resume of a column break, still counts.
		final boolean floatsConsumed = this.sessions.size() <= this.lastGuardSessions
				&& !Double.isNaN(this.leastFloatCarry)
				&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(carry, this.leastFloatCarry - 1) < 0;
		this.lastGuardSessions = this.sessions.size();
		this.floatCarry = 0;
		final boolean charactersConsumed = this.placedSourceCharEnd > this.breakHistoryCharEnd;
		this.breakHistoryCharEnd = this.placedSourceCharEnd;
		// Measured only when nothing else moved on, as it walks the boxes of the page
		final boolean contentTaken;
		if (ingest == this.breakHistoryIngest && !floatsConsumed && !charactersConsumed) {
			final double painted = this.paintedPageExtent();
			contentTaken = !Double.isNaN(painted) && !Double.isNaN(this.leastPaintedExtent)
					&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(painted, this.leastPaintedExtent - 1) < 0;
			if (!Double.isNaN(painted)) {
				this.leastPaintedExtent = Double.isNaN(this.leastPaintedExtent) ? painted
						: Math.min(this.leastPaintedExtent, painted);
			}
		} else {
			contentTaken = false;
			this.leastPaintedExtent = Double.NaN;
		}
		this.leastFloatCarry = ingest != this.breakHistoryIngest || charactersConsumed
				|| Double.isNaN(this.leastFloatCarry) ? carry : Math.min(this.leastFloatCarry, carry);
		if (ingest != this.breakHistoryIngest || floatsConsumed || charactersConsumed || contentTaken) {
			this.depthFreeBreakCounts.clear();
			this.clearNestedGrowth();
			this.breakHistoryIngest = ingest;
		}
		// The fingerprint without the depth (fixed at -1; see the field comment).
		final BreakFingerprint depthFree = new BreakFingerprint(ingest, -1,
				Double.doubleToLongBits(this.pageAxis), target);
		final int depthFreeOccurrences = this.depthFreeBreakCounts.merge(depthFree, 1, Integer::sum);
		// Second detection: the same page break occurs farther along the cursor while resuming the previous break
		// (see the nestedBreakKey comment). Compare fingerprints with the cursor excluded.
		final BreakFingerprint nestedKey = new BreakFingerprint(ingest, depth, 0L, target);
		final int sessionDepth = this.sessions.size();
		final boolean nested = nestedKey.equals(this.nestedBreakKey) && sessionDepth == this.nestedBreakSessions + 1;
		// Growth over the least cursor of the run, so a cursor going up and down while it grows counts too
		if (nested && net.zamasoft.foliojet.layout.util.LayoutUtils.compare(this.pageAxis, this.nestedLeastPageAxis) > 0) {
			++this.nestedGrowthRun;
		} else {
			this.nestedGrowthRun = 0;
		}
		this.nestedLeastPageAxis = nested ? Math.min(this.nestedLeastPageAxis, this.pageAxis) : this.pageAxis;
		this.nestedBreakKey = nestedKey;
		this.nestedBreakSessions = sessionDepth;
		this.stalledBreakRun = Math.max(depthFreeOccurrences - 1, this.nestedGrowthRun);
		if (DebugFlags.BREAK_FINGERPRINT) {
			System.out.println("[fp] ingest=" + ingest + " depth=" + depth + " pageAxis=" + this.pageAxis
					+ " target=" + target + " resumeDepth=" + this.sessions.size() + " stalled="
					+ this.stalledBreakRun);
		}
		if (net.zamasoft.foliojet.layout.fragment.ContinuationStats.guardBreakProgress(this.stalledBreakRun)) {
			// Repeating the same split here would only duplicate the same fragment
			// onto the next page. On false, the caller exits the loop and
			// places the content with overflow in the current fragment (seed 7662).
			// All iteration sites, including breakByClear, exit on false.
			this.stalledBreakRun = 0;
			this.depthFreeBreakCounts.clear();
			this.clearNestedGrowth();
			this.breakHistoryIngest = Long.MIN_VALUE;
			if (source != null) {
				source.abandonAutoBreaks();
			} else {
				this.autoBreaksAbandoned = true;
			}
			return true;
		}
		return false;
	}

	/**
	 * Stack of scopes for rebuilding the remainder after a break (page or column).
	 * Each entry holds replay ranges of closed subtrees recorded together at the break.
	 * Breaks always occur at the construction head, so the resume context is "head = ancestor chain".
	 * If replayed content overflows the new page, page breaks nest within resumption. A single field would let an
	 * inner break destroy the outer resume context; the top is the current context.
	 */
	private final java.util.ArrayDeque<java.util.Map<net.zamasoft.foliojet.layout.box.IBox, net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange>> resumeScopes = new java.util.ArrayDeque<>();

	/**
	 * The retained-text count stopped for each scope of {@link #resumeScopes} (empty without accounting): the remainder
	 * relaid after a break was counted when it was first laid out (2026-10-09). A retained flex or grid holds all of
	 * its remaining content in its continuation, and every page relaid all of it inside the still-open container scope,
	 * so the count grew with pages times content (a row flex of 1800 paragraphs, a centered column of 2000, both over the
	 * default 16 MiB). Content arriving after the resume is counted as before.
	 */
	private final java.util.ArrayDeque<java.util.Optional<net.zamasoft.foliojet.layout.RetainedTextLimit.Suspension>> resumeSuspensions = new java.util.ArrayDeque<>();

	/**
	 * Starts a scope for rebuilding the remainder after a break, with the recorded replay ranges.
	 */
	public final void beginBreakRestyle(
			final java.util.Map<net.zamasoft.foliojet.layout.box.IBox, net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> ranges) {
		this.resumeScopes.push(ranges);
		final net.zamasoft.foliojet.layout.RetainedTextLimit limit = net.zamasoft.foliojet.layout.RetainedTextLimit
				.get(this);
		this.resumeSuspensions.push(java.util.Optional.ofNullable(limit == null ? null : limit.suspend()));
	}

	/**
	 * Ends the scope for rebuilding the remainder after a break.
	 */
	public final void endBreakRestyle() {
		if (this.resumeScopes.isEmpty()) {
			throw new IllegalStateException("再開スコープの対応が壊れています");
		}
		this.resumeScopes.pop();
		this.resumeSuspensions.pop().ifPresent(net.zamasoft.foliojet.layout.RetainedTextLimit.Suspension::close);
	}

	/**
	 * A session for consuming a continuation exactly once.
	 *
	 * <p>
	 * Owns the resume scope and leases for absorbed replay ranges, and cleans them up symmetrically, including on
	 * exceptions. Lease ownership is per occurrence (SourceRange instance), so nested continuations independently
	 * holding the same fromId do not interfere. Enforces NEW → RESUMING → CONSUMED / FAILED → CLOSED transitions,
	 * making consume-once explicit through types and runtime checks. A future extension for iterative probes will
	 * create fresh sessions from a ContinuationTemplate (reusing a session is forbidden).
	 * </p>
	 */
	final class ResumeSession implements AutoCloseable, net.zamasoft.foliojet.layout.fragment.ReplayLeaseSession {
		enum State {
			NEW, RESUMING, CONSUMED, FAILED, CLOSED
		}

		private final net.zamasoft.foliojet.layout.fragment.Continuation continuation;

		/**
		 * Snapshot at the break (used for direct comparison of actual fragment signatures).
		 */
		private final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot snapshot;

		/**
		 * Leases for absorbed replay ranges ({@link net.zamasoft.foliojet.layout.fragment.ReplayLeases}). Replay through
		 * the map (resumeScopes) retains boxes and can fall back to box-restyle, so it needs no lease.
		 */
		private final net.zamasoft.foliojet.layout.fragment.ReplayLeases leases = new net.zamasoft.foliojet.layout.fragment.ReplayLeases();

		private State state = State.NEW;

		ResumeSession(final net.zamasoft.foliojet.layout.fragment.Continuation continuation,
				final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot snapshot) {
			this.continuation = continuation;
			this.snapshot = snapshot;
			// 2026-07-30 (legacy recursion removal): retired the tail policy
			// (WorklistTailGate). The worklist executor became the sole driver,
			// so the routing decision itself disappeared.
			final net.zamasoft.foliojet.layout.fragment.LayoutSource log = RootBuilder.this.pageGenerator
					.getLayoutSource();
			if (log != null) {
				this.leases.retainChain(log, continuation.root());
			}
		}

		/**
		 * Consumes the continuation and resumes builder state and content on the next page (§5.7).
		 * Reconstructs root frames from outside in (fragment boxes are first created here). May be called only once.
		 */
		void resume() {
			if (this.state != State.NEW) {
				throw new IllegalStateException("継続は一度だけ消費できる: " + this.state);
			}
			this.state = State.RESUMING;
			RootBuilder.this.sessions.push(this);
			RootBuilder.this.enterTranslateBlockScope();
			try {
				net.zamasoft.foliojet.layout.fragment.ResumeTrace.begin("PAGE");
				net.zamasoft.foliojet.layout.fragment.ContinuationStats.beginContinuationPath(false);
				RootBuilder.this.beginBreakRestyle(this.continuation.ranges());
				try {
					net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(0, "root-fragment",
							"depth=" + this.continuation.depth());
					RootBuilder.this.resumeFrame(this.continuation.root(), 0, this.continuation.depth(), this.snapshot);
					this.state = State.CONSUMED;
				} catch (RuntimeException | Error e) {
					this.state = State.FAILED;
					throw e;
				} finally {
					RootBuilder.this.endBreakRestyle();
					net.zamasoft.foliojet.layout.fragment.ContinuationStats.endContinuationPath();
					net.zamasoft.foliojet.layout.fragment.ResumeTrace.end();
					RootBuilder.this.sessions.pop();
				}
			} finally {
				RootBuilder.this.exitTranslateBlockScope();
			}
		}

		/**
		 * Marks consumption of an absorbed range as complete (from replaySubtree's finally block).
		 */
		public void releaseLease(final net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange occurrence) {
			this.leases.release(occurrence);
		}

		public boolean hasUnconsumedLeases() {
			return !this.leases.isEmpty();
		}

		@Override
		public void close() {
			if (this.state == State.CLOSED) {
				return;
			}
			// Normal consumption has already released all leases; after an exception, release what is left.
			this.leases.releaseAll();
			this.state = State.CLOSED;
		}
	}

	/**
	 * Builds and validates the canonical COLUMN continuation token ({@link
	 * net.zamasoft.foliojet.layout.fragment.ColumnContinuation}) from the {@link
	 * net.zamasoft.foliojet.layout.fragment.PreparedColumnCut} returned by {@code
	 * AbstractContainerBox.prepareColumnCut()} (added 2026-07-21; on 2026-07-24 canonical token construction replaced
	 * program (ColumnResumeProgram) generation).
	 * Does not yet commit to the owner or execute a session, allowing the caller to preserve the order "validate →
	 * column commit → start executor".
	 * Duplicates PAGE's {@code pageBreak()} prefix absorption logic (stampRanges+extractReplayable) for COLUMN. The
	 * implementations are deliberately parallel rather than shared to leave the existing PAGE path entirely untouched.
	 * {@code ranges} travels in {@code ColumnContinuation} as a mutable map for consume-once ({@code
	 * replayFromSource()} directly calls remove() during consumption, so it must not be read-only; this contract was
	 * discovered and corrected through observation).
	 */
	final net.zamasoft.foliojet.layout.fragment.ColumnContinuation prepareColumnContinuation(
			final net.zamasoft.foliojet.layout.box.params.WritingMode ownerFlow,
			final net.zamasoft.foliojet.layout.fragment.PreparedColumnCut prepared,
			final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot snapshot) {
		final net.zamasoft.foliojet.layout.box.content.Container ownerRemainder = prepared.ownerRemainder();

		final java.util.List<net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame> innerFrames = new java.util.ArrayList<>();
		for (net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f = prepared.childFrame(); f != null;) {
			innerFrames.add(f);
			f = f.tail() instanceof net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child(
					final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame child) ? child : null;
		}

		final java.util.Map<net.zamasoft.foliojet.layout.box.IBox, net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> ranges = this
				.stampRanges(ownerRemainder, ownerFlow);
		for (final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f : innerFrames) {
			ranges.putAll(this.stampRanges(f.container(), ownerFlow));
		}

		final boolean vertical = ownerFlow.isVertical();
		java.util.List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> anchorPrefix = java.util.List
				.of();
		final java.util.List<java.util.List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange>> framePrefixes = new java.util.ArrayList<>(
				innerFrames.size());
		if (!innerFrames.isEmpty()) {
			if (ownerRemainder instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer fc) {
				anchorPrefix = fc.extractReplayable(ranges, vertical, 0);
			}
			for (final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f : innerFrames) {
				// Walk depth is Child=0 (this frame continues inward),
				// OpenTailShape=actual remaining depth (using 0 could absorb the trailing moved flow
				// into the prefix as a closed subtree, leading to duplicate replay
				// or lost content).
				final int walkDepth = switch (f.tail()) {
				case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child child -> 0;
				case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.OpenTailShape(
						final net.zamasoft.foliojet.layout.fragment.OpenShape shape) -> shape.depth();
				};
				framePrefixes
						.add(f.container() instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer fc
								? fc.extractReplayable(ranges, vertical, walkDepth)
								: java.util.List.of());
			}
		}

		net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail tail = null;
		for (int i = innerFrames.size() - 1; i >= 0; --i) {
			final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f = innerFrames.get(i);
			tail = new net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child(
					new net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame(f.recipe(), f.state(),
							f.container(), f.crossExtent(), framePrefixes.get(i), tail == null ? f.tail() : tail));
		}
		final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame childFrame = tail instanceof net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child(
				final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame child) ? child : null;

		final net.zamasoft.foliojet.layout.fragment.ColumnAnchor anchor = new net.zamasoft.foliojet.layout.fragment.ColumnAnchor(
				ownerRemainder, anchorPrefix);
		// 2026-07-24: validate the canonical COLUMN input directly
		// (the old compiler/verifier invariants were ported to ContinuationValidator).
		// This precedes commitPreparedColumn in the caller (BreakableBuilder.columnBreak),
		// so validation failure stops safely without committing to the owner.
		final net.zamasoft.foliojet.layout.fragment.ContinuationValidator.PathShape pathShape = net.zamasoft.foliojet.layout.fragment.ContinuationValidator
				.validateColumn(anchor, snapshot, childFrame);
		return new net.zamasoft.foliojet.layout.fragment.ColumnContinuation(snapshot, anchor, childFrame, ranges,
				pathShape);
	}

	/**
	 * Consumes a validated {@link net.zamasoft.foliojet.layout.fragment.ColumnContinuation} and resumes builder state
	 * and content in the new column (added 2026-07-21). After {@link #prepareColumnContinuation},
	 * the caller must already have executed {@code owner.commitPreparedColumn()}.
	 *
	 * @param target builder to receive state mutations (the actual BreakableBuilder driving the column break,
	 *               possibly a nested {@code ColumnBuilder})
	 */
	final void resumeColumn(final BreakableBuilder target,
			final net.zamasoft.foliojet.layout.fragment.ColumnContinuation continuation) {
		try (ColumnResumeSession session = new ColumnResumeSession(target, continuation)) {
			session.resume();
			assert !session.hasUnconsumedLeases() : "未消費の吸収済み再生範囲が残っています";
		}
	}

	/**
	 * A session for consuming a COLUMN continuation exactly once (added 2026-07-21).
	 * The COLUMN counterpart of {@link ResumeSession}, with the same design (state transitions, lease ownership, and
	 * symmetric exception cleanup).
	 */
	final class ColumnResumeSession implements AutoCloseable, net.zamasoft.foliojet.layout.fragment.ReplayLeaseSession {
		enum State {
			NEW, RESUMING, CONSUMED, FAILED, CLOSED
		}

		private final BreakableBuilder target;
		/** Canonical COLUMN continuation token (replaced the program on 2026-07-24). */
		private final net.zamasoft.foliojet.layout.fragment.ColumnContinuation continuation;
		/**
		 * Leases for absorbed replay ranges ({@link net.zamasoft.foliojet.layout.fragment.ReplayLeases}). Replay through
		 * the map (resumeScopes) retains boxes and can fall back to box-restyle, so it needs no lease.
		 */
		private final net.zamasoft.foliojet.layout.fragment.ReplayLeases leases = new net.zamasoft.foliojet.layout.fragment.ReplayLeases();
		private State state = State.NEW;

		ColumnResumeSession(final BreakableBuilder target,
				final net.zamasoft.foliojet.layout.fragment.ColumnContinuation continuation) {
			this.target = target;
			this.continuation = continuation;
			final net.zamasoft.foliojet.layout.fragment.LayoutSource log = RootBuilder.this.pageGenerator
					.getLayoutSource();
			if (log != null) {
				this.leases.retain(log, continuation.anchor().prefixItems());
				this.leases.retainChain(log, continuation.childFrame());
			}
		}

		void resume() {
			if (this.state != State.NEW) {
				throw new IllegalStateException("継続は一度だけ消費できる: " + this.state);
			}
			this.state = State.RESUMING;
			RootBuilder.this.sessions.push(this);
			RootBuilder.this.enterTranslateBlockScope();
			try {
				net.zamasoft.foliojet.layout.fragment.ResumeTrace.begin("COLUMN");
				net.zamasoft.foliojet.layout.fragment.ContinuationStats.beginContinuationPath(true);
				this.target.beginRestyling();
				RootBuilder.this.beginBreakRestyle(this.continuation.ranges());
				try {
					if (this.continuation.childFrame() != null) {
						RootBuilder.this.restyleFrame(this.target, this.continuation.anchor().remainder(),
								this.continuation.anchor().prefixItems(),
								net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED);
						RootBuilder.this.resumeFragmentChain(this.continuation.childFrame(), 1,
								this.continuation.snapshot().depth(), this.continuation.snapshot(), this.target);
					} else {
						assert this.continuation.anchor().prefixItems().isEmpty();
						// pathShape.terminalShape() is the canonical terminal open shape
						// (equivalent to the old program.tail().openDepth():
						// when childFrame==null, validateColumn returns
						// OpenShape.of(snapshot.depth()), matching the old compiler's
						// OpenText(1)/LegacyOpen(1, snapshotDepth)).
						// 2026-07-30: retired worklist eligibility checks and overrides.
						// restyle() itself is now unconditionally driven by the worklist executor.
						this.continuation.anchor().remainder().restyle(this.target,
								this.continuation.pathShape().terminalShape(), false);
					}
					this.state = State.CONSUMED;
				} catch (RuntimeException | Error e) {
					this.state = State.FAILED;
					throw e;
				} finally {
					RootBuilder.this.endBreakRestyle();
					this.target.endRestyling();
					net.zamasoft.foliojet.layout.fragment.ContinuationStats.endContinuationPath();
					net.zamasoft.foliojet.layout.fragment.ResumeTrace.end();
					RootBuilder.this.sessions.pop();
				}
			} finally {
				RootBuilder.this.exitTranslateBlockScope();
			}
		}

		public void releaseLease(final net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange occurrence) {
			this.leases.release(occurrence);
		}

		public boolean hasUnconsumedLeases() {
			return !this.leases.isEmpty();
		}

		@Override
		public void close() {
			if (this.state == State.CLOSED) {
				return;
			}
			this.leases.releaseAll();
			this.state = State.CLOSED;
		}
	}

	/**
	 * Stack of active resume sessions (nested by page/column breaks caused by replay overflow; the top is the current
	 * session).
	 * 2026-07-21: generalized the PAGE-only {@code ResumeSession} to {@link
	 * net.zamasoft.foliojet.layout.fragment.ReplayLeaseSession}. Managing COLUMN's {@link ColumnResumeSession} on the
	 * same stack lets {@link #replaySubtree} inspect only the current top session, even when a PAGE break nests within
	 * COLUMN resumption or vice versa.
	 */
	private final java.util.ArrayDeque<net.zamasoft.foliojet.layout.fragment.ReplayLeaseSession> sessions = new java.util.ArrayDeque<>();

	/** Only the first in-flow child at each level can carry the page-start margin limit farther down. */
	final boolean atResumedPageStart(final Flow parent) {
		if (parent != this.contextFlow && !parent.firstOnResumedPage) {
			return false;
		}
		// Continued ancestors pass the limit through during replay. Only a block moved whole can still need
		// it for its first child read from the stream after replay ends.
		final boolean replaying = this.sessions.peek() instanceof ResumeSession;
		final boolean movedWhole = parent.box instanceof FlowBlockBox block && !block.isContinuation();
		return (replaying || movedWhole) && !parent.box.getContainer().hasFlows();
	}

	/**
	 * Determines replay eligibility and ranges for all closed subtrees in the remainder at the break (decision at
	 * recording time). The restyle traversal only consumes these records; it does not recompute the gates. The
	 * decisions are identical to those replayFromSource previously made during resumption (valid anchor, closed within
	 * the window, no Opaque/multi-column/mixed writing directions).
	 *
	 * @param container the remainder container
	 * @param rootFlow  the root writing direction
	 * @return box → replay range (only for replayable boxes)
	 */
	final java.util.Map<net.zamasoft.foliojet.layout.box.IBox, net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> stampRanges(
			final net.zamasoft.foliojet.layout.box.content.Container container,
			final net.zamasoft.foliojet.layout.box.params.WritingMode rootFlow) {
		final java.util.Map<net.zamasoft.foliojet.layout.box.IBox, net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> ranges = new java.util.IdentityHashMap<>();
		final net.zamasoft.foliojet.layout.fragment.LayoutSource log = this.pageGenerator.getLayoutSource();
		if (log == null) {
			return ranges;
		}
		this.stampRanges(container, rootFlow, log, ranges);
		return ranges;
	}

	private void stampRanges(final net.zamasoft.foliojet.layout.box.content.Container container,
			final net.zamasoft.foliojet.layout.box.params.WritingMode rootFlow,
			final net.zamasoft.foliojet.layout.fragment.LayoutSource log,
			final java.util.Map<net.zamasoft.foliojet.layout.box.IBox, net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> ranges) {
		container.eachFlowBox(box -> {
			// A subgrid is not replayed from its source: alone, outside its parent grid's builder, it lost the parent's
			// columns and was laid out in one column over what followed (2026-12-10, real-site round 38, alphapolis.co.jp's
			// terms). Its placed boxes are carried as they are.
			if (box instanceof net.zamasoft.foliojet.layout.box.impl.GridBox grid
					&& (grid.getGridParams().columnsSubgrid || grid.getGridParams().rowsSubgrid)) {
				return;
			}
			// isSourceReplayable (2026-07-28): a preceding fragment already cut off retains its anchor,
			// but that range also includes the remainder held by the continuation fragment.
			// Stamping it replays the entire element on resumption, duplicating the continuation
			// fragment's resumption (observed in nested column balancing). Fall back to box replay.
			final long startId = box.isSourceReplayable() ? box.getSourceAnchor() : -1;
			if (startId >= 0) {
				final long endId = log.endOf(startId);
				// containsAbsolute: formerly, absolute positioning used
				// Opaque records and containsOpaque caught it. Even after switching to recipe recording,
				// substituting source replay for a subtree containing absolute positioning duplicates
				// anchoring and deferred bind, so retain the box-restyle fallback
				// (see the Javadoc for LayoutSource.containsAbsolute).
				// isIntact (2026-07-27): compact retains only open Start events from before the watermark,
				// so an element still open at the break may retain only its Start
				// while its contents disappear. When the element later closes,
				// endOf() returns its end over the sparse retained sequence,
				// incorrectly stamping a range with gaps as replayable. Absorbed ranges
				// (prefixItems) carry no boxes, so fallback is impossible.
				// Check density when stamping; otherwise
				// replaySubtree stops the entire conversion with "Absorbed replay range was lost"
				// (observed in 15 of 100,000 sweep cases).
				// containsFloat (2026-07-28): the assumption that floats in a subtree
				// are anchored to the nearest block ancestor's container and thus move
				// with the subtree breaks in multi-column layout. Aggregation
				// ({@code aggregateFloatings}) **lifts** floats into the column container,
				// so even if the entire subtree moves, <b>the floats stay in the
				// original column</b>. Replaying the subtree from source lays them out
				// <b>twice</b>, including the lifted copies (observed in
				// local/shrink/strict-29708-min.html and others:
				// "T3 T4" inside the float is drawn twice on the same page).
				// {@code SourceReplayer.canReplayChildren} has had this gate from the start,
				// avoiding the risk of repeated (duplicate) anchoring for the same reason.
				// Only this site lacked it. Fall back to box replay.
				// containsTable (table set, 2026-07-30): recipe recording made tables
				// non-Opaque. Allow stamping <b>only ranges rooted at TABLE itself</b>
				// (consumed by direct replay in restyleItem case TABLE).
				// Table rebuilding by replaySubtree of a BLOCK subtree containing a table
				// is unverified, so retain box-restyle (enabling it is still to be considered).
				// For a table root, its own Start (startId) naturally belongs to the range,
				// so inspect only the contents (startId+1 onward),
				// and continue rejecting nested tables within cells on a fail-closed basis.
				final long tableCheckFrom = box instanceof net.zamasoft.foliojet.layout.box.impl.TableBox
						? startId + 1
						: startId;
				// containsCaption (caption recipe conversion, 2026-08-01): captions moved
				// from Opaque to recipe records, but their kind depends on context
				// (requires an enclosing TableBuilder), so containing ranges still use box-restyle.
				// Even ranges rooted at a table (tableCheckFrom=startId+1) reject
				// captions in their contents. Routing stays unchanged until a
				// context-complete validation enables them.
				if (endId >= 0 && endId < this.pageGenerator.getDeliveredEventEnd()
						&& log.isIntact(startId, endId) && !log.containsOpaque(startId, endId)
						&& !log.containsCaption(startId, endId)
						&& !log.containsTable(tableCheckFrom, endId)
						&& !log.containsAbsolute(startId, endId)
						&& !log.containsFloat(startId, endId)
						&& !log.containsMulticol(startId, endId)
						&& !log.containsMixedFlow(startId, endId, rootFlow)) {
					ranges.put(box,
							new net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange(-1, startId, endId));
					// Do not traverse inside a replayed subtree (replay it as a whole).
					return;
				}
			}
			if (box instanceof net.zamasoft.foliojet.layout.box.AbstractContainerBox containerBox) {
				this.stampRanges(containerBox.getContainer(), rootFlow, log, ranges);
			}
		});
	}

	private final PageGenerator pageGenerator;

	private PageBox pageBox;

	/** Depth of child builder, replay, and continuation processing scopes open outside Root. */
	private int translateBlockDepth = 0;

	/** True after the current PageBox enters finalization before drawing. */
	private boolean pageFinished = false;

	/**
	 * Enters a child scope that prohibits translation of the current page. Shared by nested DocumentBuilder, TwoPass
	 * bind, source replay, and continuation resumption.
	 */
	public final void enterTranslateBlockScope() {
		++this.translateBlockDepth;
	}

	/** Exits a child scope that prohibits translation of the current page. */
	public final void exitTranslateBlockScope() {
		assert this.translateBlockDepth > 0 : "translate block scope depth became negative";
		--this.translateBlockDepth;
	}

	/** Top-float exclusion space for this page, recreated for each new PageBox. */
	private java.util.List<FloatExclusion> topPageFloatExclusions;

	/** Page-axis end of the top prefix placed on this page in FIFO order. */
	private double topPageFloatStackEnd = 0;

	/** Where the body of this page starts below full-width top floats ({@link #fullWidthTopFloatEnd()}). */
	private double topFloatBodyStart = 0;

	/** Immutable snapshot containing only top floats. */
	private ExclusionSpace topPageFloatExclusionSnapshot = ExclusionSpace.EMPTY;

	/** Immutable snapshot containing only bottom floats, including future pageSpan values. */
	private ExclusionSpace bottomPageFloatExclusionSnapshot = ExclusionSpace.EMPTY;

	/** Immutable snapshot combining top/bottom page floats for line scanning. */
	private ExclusionSpace pageFloatExclusionSnapshot = ExclusionSpace.EMPTY;

	/** Generation per PageBox creation; also gives page floats a separate order namespace from ordinary floats. */
	private long pageGeneration = 0;
	/** Column-break commit history for this page; retained until page end even after the multi-column owner closes. */
	private int committedColumnsOnPage;
	/**
	 * Maximum position reached by body text in columns that broke on this page (page block axis). Used to check
	 * whether the placement area for a bottom float registered in a later column overlaps lines already laid out in an
	 * earlier column (2026-10-05, reported in a book layout).
	 */
	private double committedColumnsEndOnPage;
	private final boolean debugFootnote = Boolean.getBoolean("net.zamasoft.foliojet.debug.footnote");

	/** Called only after a successful BreakableBuilder column-break commit, not during local balancing replay. */
	final void columnCommitted(final BreakableBuilder builder, final Flow flow,
			final net.zamasoft.foliojet.layout.fragment.PreparedColumnCut prepared) {
		++this.committedColumnsOnPage;
		// Column page coordinates match this builder's cursor, so the position before the break is the column end.
		// For another builder's column break, coordinates cannot be verified; assume layout reached the type area edge.
		this.committedColumnsEndOnPage = Math.max(this.committedColumnsEndOnPage,
				builder == this ? this.currentPagePosition() : super.getPageLimit());
		this.traceFootnote("column-commit", null, 0, java.util.Set.of());
		final FootnoteHost previous = this.columnFootnoteHost;
		if (previous == null || previous.owner != prepared.owner()
				|| previous.container.get() != prepared.expectedActiveColumn()) return;
		if (!previous.pendingFootnotes.isEmpty()) {
			this.attachColumnFootnotes(previous, prepared.newPageExtent());
		}
		this.columnFootnoteHost = null;
		this.openFootnoteColumn(builder, flow);
		if (this.columnFootnoteHost != null) {
			this.columnFootnoteHost.pendingFootnotes.addAll(previous.pendingFootnotes);
			previous.pendingFootnotes.clear();
			this.reserveColumnFootnotes(this.columnFootnoteHost);
		} else {
			this.transferColumnFootnotes(previous);
		}
	}

	public long getPageGeneration() {
		return this.pageGeneration;
	}

	/** Stable sequence number for page floats within the same page. */
	private int pageFloatSequence = 0;

	/** Box registered in pending and the page generation when it was registered. */
	private final java.util.IdentityHashMap<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox, Long> pendingTopFloatGenerations =
			new java.util.IdentityHashMap<>();

	/** A top float registered on this page that is still eligible for placement at its top. */
	private record CurrentTopFloat(net.zamasoft.foliojet.layout.box.impl.FloatBlockBox box, long generation) {
	}

	/** Generation-tagged ledger of top floats for this page, preserving box registration order. */
	private final java.util.List<CurrentTopFloat> pendingCurrentTopFloats = new java.util.ArrayList<>();

	/**
	 * Boxes already placed on this page and their generations; prevents addPageFloat replay duplicates and
	 * re-placement.
	 */
	private final java.util.IdentityHashMap<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox, Long> placedTopFloatGenerations =
			new java.util.IdentityHashMap<>();

	/** Pending/placed generations of bottom floats; prevents duplicate registration during TwoPass replay. */
	private final java.util.IdentityHashMap<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox, Long> pendingBottomFloatGenerations =
			new java.util.IdentityHashMap<>();
	private final java.util.IdentityHashMap<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox, Long> placedBottomFloatGenerations =
			new java.util.IdentityHashMap<>();

	/** Stable order of bottom floats within this page, unchanged even when footnotes move. */
	private final java.util.IdentityHashMap<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox, Long> bottomFloatOrders =
			new java.util.IdentityHashMap<>();

	/**
	 * Maximum root page-axis end occupied by unsplittable floats placed in the current PageBox (2026-09-04).
	 *
	 * <p>
	 * The first version covers only normal flows placed by RootBuilder itself, with the same WritingMode in every flow
	 * up to the root. Excludes child context builders with local coordinates (nested BFC, relative/absolute, TwoPass),
	 * multi-column layout, and orthogonal flows. Converting offsets from child contexts to parents and propagating
	 * them is left for a later version.
	 * </p>
	 */
	private double atomicFloatFloor = 0;

	/**
	 * Maximum root page-axis end of content painting past the block that holds it, among blocks closed in the current
	 * PageBox (2026-10-10): a box of definite height or max-height whose content is taller. The cursor stops at the box's
	 * end, and a top float translated in by the cursor alone pushed that content off the paper (a 20pt flex holding a
	 * 40pt item lost its last line). Covers, like {@link #atomicFloatFloor}, only blocks RootBuilder closes itself in the
	 * root writing mode ({@link #noteOverflowPastBox}).
	 */
	private double overflowFloor = 0;

	public RootBuilder(PageGenerator pageGenerator, byte mode) {
		this(pageGenerator, mode, false);
	}

	/**
	 * @param slides slides (2026-10-23): no automatic page breaks. Content past the page area stays on the page as if
	 *               nothing could be cut there, the way {@link #guardBreakProgress} leaves it once it abandons automatic
	 *               breaks; forced breaks and column breaks are untouched. Set before the first page opens, whose
	 *               footnote and bottom-float reservations depend on it.
	 */
	public RootBuilder(PageGenerator pageGenerator, byte mode, boolean slides) {
		super(null, null, mode);
		this.pageGenerator = pageGenerator;
		this.autoPageBreaks = !slides;
		this.pageBox = this.nextPage();
		this.beginPage();
		// No forced break before anything is placed, as at the start of every later page (beginBreak): there is no
		// break point at the start of a document (css-break-3 §3.1). drawPage drops the page such a break closes only
		// when it paints nothing, so an @page background kept it as a blank first page (2026-10-24).
		this.canBreakBefore = false;
		this.firstPage = true;

		this.pageSide = this.pageGenerator.getPageSide();
		this.contextFlow = new Flow(this.pageBox, 0, 0);
	}

	/**
	 * Whether content past the page area may be cut automatically here (2026-10-23): not on slides, unless a multi-column
	 * box can take it to its next column. A fixed table (IncrementalTableBuilder) cuts itself before it asks for the
	 * break, as a column break that falls back to a page, so it asks this first.
	 */
	boolean canBreakAutomatically() {
		return this.autoPageBreaks || this.findColumnBreak() != null;
	}

	/**
	 * On slides content past the page area goes on in place unless a column break can take it (2026-10-24).
	 * Each overflowing line of a slide closed its text block for a page break that was refused,
	 * which broke the line short, and the replay of a {@code text-wrap-style: pretty} paragraph met the closed block.
	 * Forced breaks still come, so {@link #canFragmentFurther()} stays true (a single-item flex streams in this flow).
	 */
	@Override
	protected boolean canFragmentAutomatically() {
		return this.canBreakAutomatically();
	}

	@Override
	protected boolean makesAutomaticPageBreaks() {
		return this.autoPageBreaks;
	}

	/**
	 * Slides: before the page is drawn, its auto block size takes in the content and the bands reserved at its end for
	 * footnotes and bottom floats ({@link #pageOwnedReservation}), which are placed from the page's end. Content does
	 * not stop at the reserved bands here, so without them the notes would sit on the last lines.
	 */
	private void growSlide() {
		if (this.autoPageBreaks) {
			return;
		}
		// Top page floats, unsplittable floats, content painted past a box of definite size and margin notes can end
		// after the flow.
		final net.zamasoft.foliojet.layout.box.content.FlowContainer container =
				(net.zamasoft.foliojet.layout.box.content.FlowContainer) this.pageBox.getContainer();
		final double contentEnd = Math.max(Math.max(this.maxNormalFlowPageEnd(container), this.topPageFloatStackEnd),
				Math.max(Math.max(this.atomicFloatFloor, this.overflowFloor),
						container.maxPageMarginNotePageEnd(this.pageBox.getBlockParams().flow)));
		this.pageBox.setPageAxis(contentEnd + this.pageOwnedReservation());
	}

	/** Creates a PageBox and its page-float exclusion space together. */
	private PageBox nextPage() {
		if (this.pageGeneration == 0x7fff_ffffL) {
			throw new IllegalStateException("page float generation exhausted");
		}
		final PageBox next = this.pageGenerator.nextPage();
		++this.pageGeneration;
		this.committedColumnsOnPage = 0;
		this.committedColumnsEndOnPage = 0;
		this.pendingCurrentTopFloats.removeIf(entry -> entry.generation() != this.pageGeneration);
		this.pageFinished = false;
		this.pageFloatSequence = 0;
		this.topPageFloatExclusions = new java.util.ArrayList<>();
		this.topPageFloatStackEnd = 0;
		this.topFloatBodyStart = 0;
		this.topPageFloatExclusionSnapshot = ExclusionSpace.EMPTY;
		this.bottomPageFloatExclusionSnapshot = ExclusionSpace.EMPTY;
		this.pageFloatExclusionSnapshot = ExclusionSpace.EMPTY;
		this.placedTopFloatGenerations.clear();
		this.placedBottomFloatGenerations.clear();
		this.bottomFloatOrders.clear();
		// Slides reserve bottom floats one-dimensionally: lines cannot avoid a page end that is not known yet.
		this.bottomFloatOneDimensionalFallback = !this.autoPageBreaks;
		this.bottomFloatsDeferredOnPage = false;
		this.atomicFloatFloor = 0;
		this.overflowFloor = 0;
		this.narrowTopPlacedWithTextBeside = false;
		return next;
	}

	/**
	 * Where the content of the block being laid out starts on the page's line axis, for a page float written in it
	 * (2026-12-04, a reported book layout: figures stood out 6pt left of the text by the body's default margin). NaN
	 * when a flow on the path has another writing mode or a column is open: the float keeps the edge of the page area.
	 */
	public double pageFloatLineStart() {
		return this.hasRootWritingModePath() && this.findColumnBreak() == null ? this.getFlow().lineAxis : Double.NaN;
	}

	/** True if all open flows up to the root have exactly the same WritingMode. */
	private boolean hasRootWritingModePath() {
		final WritingMode rootFlow = this.pageBox.getBlockParams().flow;
		for (int i = 0; i < this.getFlowCount(); ++i) {
			if (this.getFlow(i).box.getBlockParams().flow != rootFlow) {
				return false;
			}
		}
		return true;
	}

	private void refreshPageFloatExclusionSnapshot() {
		this.pageFloatExclusionSnapshot = this.topPageFloatExclusionSnapshot
				.mergedWith(this.bottomPageFloatExclusionSnapshot);
	}

	@Override
	protected ExclusionSpace pageFloatExclusionsForLineLayout() {
		if (this.pageFloatExclusionSnapshot.isEmpty()) {
			// The usual page has no page float. Asked for every line: answer before walking the open flows.
			return ExclusionSpace.EMPTY;
		}
		if (!this.hasRootWritingModePath()) {
			// Orthogonal flows share the same flowStack even inside RootBuilder. If any ancestor
			// transforms axes, leave placement to the outer frame instead of passing page coordinates inside.
			return ExclusionSpace.EMPTY;
		}
		// Columns after the first lay out their lines at the same line-axis positions as the first and are moved by
		// i×(column width + gap) only when drawn (ColumnsContainer), so move the page bands back by the active columns'
		// offsets (2026-10-26: a float: top over the upper column of a vertical two-column page left the
		// same gap at the head of the lower column, and when it filled the upper column the text went to the next page).
		return this.pageFloatExclusionSnapshot.shifted(-this.activeColumnLineOffset(), 0);
	}

	/**
	 * Line offsets here are on the page while every open flow is a block of the page's writing mode (2026-11-05, triage
	 * §174): an END-side float wider than its band then keeps to the band's line end, as CSS and Chrome have it, and goes
	 * no further than the page area. Stopped at the band's line start, it went off the paper when its box was at the line
	 * end of the page (a 105pt float in a 48pt box at the right of 120pt paper drew its text at x = 170). Columns move the
	 * later columns only when drawn, an orthogonal flow has its own axes, the items of a flex or grid resumed here are
	 * moved to their tracks when drawn (their first fragments were laid out by builders of their own), and a relative
	 * offset, a transform or a zoom of the float or of an open box moves it when drawn too: those keep the band's line
	 * start, which kept the float on the paper before. So does an open box that clips: moved out of it, the start of the
	 * float would be cut off.
	 */
	@Override
	protected double pageAreaLineStart(final net.zamasoft.foliojet.layout.box.IFloatBox box) {
		if (this.getMulticolumnBox() != null || !this.hasRootWritingModePath() || movedWhenDrawn(box)) {
			return Double.NaN;
		}
		for (int i = 0; i < this.getFlowCount(); ++i) {
			final var open = this.getFlow(i).box;
			if (isFlexOrGrid(open) || open instanceof net.zamasoft.foliojet.layout.box.RowSplitBox || movedWhenDrawn(open)
					|| open.getBlockParams().clipsAnyOverflowPaint()) {
				return Double.NaN;
			}
		}
		return 0;
	}

	/** A relative offset, a transform or a zoom of the box, applied when it is drawn. */
	private static boolean movedWhenDrawn(final net.zamasoft.foliojet.layout.box.IBox box) {
		if (box.getPos() instanceof net.zamasoft.foliojet.layout.box.params.AbstractStaticPos pos && pos.offset != null
				&& (net.zamasoft.foliojet.layout.util.LayoutUtils.computeOffsetX(pos) != 0
						|| net.zamasoft.foliojet.layout.util.LayoutUtils.computeOffsetY(pos) != 0)) {
			return true;
		}
		final var params = box.getParams();
		return !params.transform.isIdentity() || params.transformTxRatio != 0 || params.transformTyRatio != 0
				|| params.transformTxRatioH != 0 || params.transformTyRatioW != 0 || params.zoom != 1;
	}

	/**
	 * Reports the occupied end of an unsplittable float committed by {@link
	 * BlockBuilder#commitFloatPlacement(FloatPlacementDelta)} (2026-09-04). Restricting callers to commit and updating
	 * by max makes TwoPass renotification idempotent.
	 */
	final void reportAtomicFloatPlacement(final net.zamasoft.foliojet.layout.box.IFloatBox box,
			final WritingMode ownerFlow, final double pageStart) {
		if (this.columnFootnoteHost != null && ownerFlow == this.columnFootnoteHost.owner.getBlockParams().flow
				&& this.isEligibleFootnoteColumnOwner(this, this.columnFootnoteHost.owner)) {
			final FootnoteHost host = this.columnFootnoteHost;
			host.atomicFloatFloor = Math.max(host.atomicFloatFloor,
					pageStart - host.pageOrigin + FloatMeasurement.occupiedPageExtent(box, ownerFlow));
			return;
		}
		if (this.getMulticolumnBox() != null || ownerFlow != this.pageBox.getBlockParams().flow
				|| !this.hasRootWritingModePath()) {
			return;
		}
		final double floor = pageStart + FloatMeasurement.occupiedPageExtent(box, ownerFlow);
		if (net.zamasoft.foliojet.layout.util.LayoutUtils.compare(floor, this.atomicFloatFloor) <= 0) {
			return;
		}
		this.atomicFloatFloor = floor;
		// Existing bottom reservations are committed to this page. The floor blocks only additional reservations.
		this.reserveBottomFloats();
		this.updateBottomFloatFallbackForCurrentPosition();
	}

	/** Returns page generation + stable sequence with the sign bit set, avoiding ordinary floats' nonnegative order. */
	private long nextPageFloatOrder() {
		if (this.pageFloatSequence == Integer.MAX_VALUE) {
			throw new IllegalStateException("too many page floats on one page");
		}
		return Long.MIN_VALUE | (this.pageGeneration << 32) | Integer.toUnsignedLong(this.pageFloatSequence++);
	}

	public final boolean isMain() {
		return true;
	}

	@Override
	protected final boolean supportsNamedPages() {
		return true;
	}

	@Override
	protected final String currentPageName() {
		return this.pageGenerator.getPageName();
	}

	@Override
	protected final void setNextPageName(final String pageName) {
		this.pageGenerator.setPageName(pageName);
		final var observer = pageNameObserver;
		if (observer != null) observer.accept(this, pageName);
	}

	/** Test hook to observe name-transition arbitration counts separately for C/B. Normally null. */
	static volatile java.util.function.BiConsumer<RootBuilder, String> pageNameObserver;

	public final RootBuilder getPageContext() {
		return this;
	}

	/** Page currently being laid out; used before drawing, such as for local glyph-outline measurements. */
	public final PageBox getCurrentPageBox() {
		return this.pageBox;
	}

	/**
	 * Returns the page generator (source replay for column balancing).
	 */
	public final PageGenerator getPageGenerator() {
		return this.pageGenerator;
	}

	/**
	 * Executes a page break.
	 *
	 * @param mode
	 * @param flags
	 */
	protected boolean pageBreak(BreakMode mode, byte flags) {
		// Refuse before beginBreak() (2026-10-24): it clears whether a break may come before the next
		// block and the pending page-break-after, as a break would. A slide whose paragraph ran past the page area asked
		// for a break at its end, and the next slide's break-before: page then found nothing to break before: every later
		// slide went onto that page, past its end.
		if (!this.autoPageBreaks && mode instanceof BreakMode.AutoBreakMode) {
			// Floats waiting for a split never get one here: clear them as beginBreak() did, so later clearing floats are
			// placed as usual instead of being deferred to a next fragment (two of them overlapped)
			this.breakFloats.clear();
			return false;
		}
		this.beginBreak();
		if (this.flowStack.isEmpty()) {
			return false;
		}
		// Only automatic breaks set the record: a later forced break of the same page keeps what this page's automatic
		// break kept (page 94 of a book: the figure line was kept, then the end of the spine item closed the page)
		if (mode instanceof net.zamasoft.foliojet.layout.box.content.BreakMode.AutoBreakMode auto
				&& !(mode instanceof net.zamasoft.foliojet.layout.box.content.BreakMode.ColumnBreakMode)
				&& this.pageFootnoteHost.footnoteReservation > 0 && !this.isPageBandFootnoteArea()) {
			final net.zamasoft.foliojet.layout.box.content.BreakMode.PageEndUse use = new net.zamasoft.foliojet.layout.box.content.BreakMode.PageEndUse();
			this.pageBox.setPageEndUse(use);
			mode = auto.withPageEnd(this.uncommittedFootnoteReservation(), use);
		}
		if (this.guardBreakProgress(mode)) {
			return false;
		}

		// Calculate the box height. Where no break is made, the boxes are put back (2026-10-28): the growth stayed, and a
		// box in vertical writing, whose page-axis size only grows, kept the extent of columns balanced afterwards
		// (mirror seed 45250557: a body 170pt wide around columns of 65.5pt). Horizontal writing set it again at the end.
		final double[][] marks = new double[this.flowStack.size()][];
		for (int i = 0; i < this.flowStack.size(); ++i) {
			final Flow flow = (Flow) this.flowStack.get(i);
			marks[i] = flow.box.pageAxisMark();
			flow.box.setPageAxis(this.pageAxis - flow.pageAxis);
		}

		// Preflight: create a read-only plan containing only the collectable prefix
		// of consecutive plain FlowBlockBox entries (no multi-column/table/mixed writing directions)
		// from the start of the ancestor chain (flowStack[1..]). Convert fragments at levels
		// traversed by the cut into continuations without constructing boxes. Stop scanning
		// at the first ineligible level (2026-07-20). Previously, one ineligible level sent
		// the entire chain to the old path on an all-or-nothing basis, so a single multicol
		// or similar outside many plain wrappers sent the entire ancestor chain to
		// OpenChain recursion that had not been made iterative; depth 74 was observed.
		// Always pass flowStack.size() unchanged as BreakPlan.depth,
		// not the prefix length. Keep BreakPlan.openTailDepth()
		// = depth - index - 1 available from this depth without traversal,
		// so only the remainder outside the prefix (the ineligible level and its interior)
		// becomes the actual OpenChain depth. Shortening depth itself would make
		// OpenShape nesting disagree with the actual box tree's open structure
		// and could incorrectly process still-open boxes as closed.
		// Never change it.
		// Fragments propagate outward in the split return value (SplitResult.Frame → ContainerCut.WithFrame),
		// with no side channel.
		//
		// 2026-07-21: delegated the scan itself to OpenPathScan.capture()
		// (behavior unchanged; uses the ContinuationCapability classification as is).
		// The snapshot is also used later for ContinuationValidator validation
		// (no reclassification).
		//
		// 2026-07-21: made MULTICOL collectable only for automatic PAGE breaks
		// (excluding ForceBreakMode). For forced page breaks,
		// FlowContainer.splitPageAxis has a path that unconditionally turns KEEP/MOVE
		// into AssertionError("force break failed"),
		// so safety is not yet confirmed (forced breaks stay excluded).
		final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot snapshot;
		final net.zamasoft.foliojet.layout.fragment.BreakPlan plan;
		{
			final java.util.List<net.zamasoft.foliojet.layout.box.AbstractContainerBox> openBoxes = new java.util.ArrayList<>(
					this.flowStack.size());
			for (int i = 0; i < this.flowStack.size(); ++i) {
				openBoxes.add(((Flow) this.flowStack.get(i)).box);
			}
			final net.zamasoft.foliojet.layout.fragment.OpenPathScan scan = net.zamasoft.foliojet.layout.fragment.OpenPathScan
					.capture(openBoxes, mode);
			scan.snapshot().firstBarrier().ifPresent(barrier -> net.zamasoft.foliojet.layout.fragment.ContinuationStats
					.recordCapabilityScanStop(barrier.reason()));
			snapshot = scan.snapshot();
			plan = this.columnFootnoteHost == null || this.columnFootnoteHost.footnoteReservation == 0 ? scan.toBreakPlan()
					: scan.toBreakPlan().withColumnLimit(new net.zamasoft.foliojet.layout.fragment.BreakPlan.ColumnLimit(
							this.columnFootnoteHost.owner, this.columnFootnoteHost.footnoteReservation));
			// Cutting truncates the root's inner size and changes
			// `getPageOwnerLimit()`, so fix the last column's capacity before the cut.
			this.columnFootnoteCutCapacity = this.columnFootnoteHost == null ? Double.NaN
					: this.columnFootnoteHost.capacityBase.getAsDouble();
			this.columnFootnoteCarryChainIndex = -1;
			if (this.columnFootnoteHost != null) {
				for (int i = 0; i < this.flowStack.size(); ++i) {
					if (((Flow) this.flowStack.get(i)).box == this.columnFootnoteHost.owner) {
						this.columnFootnoteCarryChainIndex = i;
						break;
					}
				}
			}
		}

		// Split the root block (split does not construct fragment boxes.
		// Continuation carries the container cut and fragment state; resume reconstructs them.
		// Construct the root frame after watermark calculation and prefix absorption).
		final FlowBlockBox prevRootBox;
		final net.zamasoft.foliojet.layout.box.content.Container nextRootContainer;
		final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame rootChildFrame;
		final net.zamasoft.foliojet.layout.fragment.FragmentRecipe rootRecipe;
		final net.zamasoft.foliojet.layout.fragment.FragmentState rootState;
		final double rootCrossExtent;
		{
			final Flow root = (Flow) this.flowStack.get(0);

			// Calculate the frame for multi-column layout.
			double lastFrame = 0;
			for (int i = this.flowStack.size() - 1; i >= 0; --i) {
				final Flow flow = (Flow) this.flowStack.get(i);
				if (flow.box.getColumnCount() > 1) {
					lastFrame = this.lastFrame(root, this.flowStack.size() - i);
					mode = net.zamasoft.foliojet.layout.box.content.BreakMode.column(mode);
					break;
				}
			}

			prevRootBox = (FlowBlockBox) root.box;
			final double pageAxis = this.getPageOwnerLimit() - root.pageAxis - lastFrame;
			// Same preprocessing as the old AbstractContainerBox.split (inner-edge basis and column-break absorption).
			final double innerLimit = pageAxis
					- prevRootBox.getFrame().getFramePageStart(prevRootBox.getBlockParams().flow);
			final net.zamasoft.foliojet.layout.box.content.BreakMode xmode = net.zamasoft.foliojet.layout.box.content.BreakMode
					.absorbColumn(mode, prevRootBox.getColumnCount());
			final net.zamasoft.foliojet.layout.fragment.ContainerCut cut;
			// Capture open boxes during the cut (do not rescue open boxes absent from the plan either; OpenBoxes).
			try (var open = net.zamasoft.foliojet.layout.fragment.OpenBoxes.scope(this.openFlowBoxes())) {
				cut = prevRootBox.getContainer().splitPageAxis(innerLimit, xmode, flags, plan);
			}
			if (cut instanceof net.zamasoft.foliojet.layout.fragment.ContainerCut.PlainWithChainStop(
					final net.zamasoft.foliojet.layout.box.content.Container chainStopContainer,
					final net.zamasoft.foliojet.layout.fragment.ChainStopReason reason)) {
				// Same reason as AbstractBlockBox.splitForContinuation
				// (risk of content loss). Return false for "no page-break point"
				// only when the container is empty. When actual content exists,
				// join the common root-frame construction logic below
				// (the dedicated MovedOpen type was removed on 2026-07-22). For details, see
				// history/2026-07-22-chainstop-content-loss-safety-net.md.
				final boolean hasContent = chainStopContainer instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer fc
						&& (fc.hasFlows() || fc.hasFloatings());
				if (!hasContent) {
					// KEEP/MOVE: no page-break point.
					this.restoreOpenPageAxes(marks);
					return false;
				}
				nextRootContainer = chainStopContainer;
				rootChildFrame = null;
			} else if (cut instanceof net.zamasoft.foliojet.layout.fragment.ContainerCut.WithFrame(
					final net.zamasoft.foliojet.layout.box.content.Container c,
					final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f)) {
				nextRootContainer = c;
				rootChildFrame = f;
			} else {
				nextRootContainer = ((net.zamasoft.foliojet.layout.fragment.ContainerCut.Plain) cut).container();
				rootChildFrame = null;
			}
			if (nextRootContainer == null || nextRootContainer == prevRootBox.getContainer()) {
				// KEEP/MOVE: no page-break point.
				this.restoreOpenPageAxes(marks);
				return false;
			}
			final boolean vertical = prevRootBox.getBlockParams().flow.isVertical();
			rootCrossExtent = vertical ? prevRootBox.getInnerHeight() : prevRootBox.getInnerWidth();
			// Obtain the recipe before splitPageState invalidates anchors.
			rootRecipe = prevRootBox.fragmentRecipe();
			rootState = prevRootBox.splitPageState(plan.contentLimit(prevRootBox, innerLimit), innerLimit,
					mode instanceof net.zamasoft.foliojet.layout.box.content.BreakMode.ColumnBreakMode);
		}

		// Frames traversed by the cut (outside in). Each level's container
		// is detached from the root frame's container, so watermark and replay-range
		// decisions must also traverse the frame containers.
		final java.util.List<net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame> innerFrames = new java.util.ArrayList<>();
		for (net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f = rootChildFrame; f != null;) {
			innerFrames.add(f);
			f = f.tail() instanceof net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child(
					final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame child) ? child : null;
		}

		// 2026-07-21: the terminal OpenTailShape depth is already fixed here
		// (splitForContinuation computed it at the break). 2026-07-30:
		// unifying on the worklist made OpenChain descent nonrecursive, so the typed
		// exception guard at depth 64 was retired; only maximum-depth observation remains.
		{
			final int terminalOpenDepth;
			if (rootChildFrame == null) {
				terminalOpenDepth = this.flowStack.size();
			} else {
				final net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail lastTail = innerFrames
						.get(innerFrames.size() - 1).tail();
				// The innerFrames traversal contract makes it structurally impossible
				// for lastTail to be Child.
				terminalOpenDepth = switch (lastTail) {
				case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.OpenTailShape(
						final net.zamasoft.foliojet.layout.fragment.OpenShape shape) -> shape.depth();
				case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child child ->
					throw new IllegalStateException("innerFrames walk must terminate on a non-Child tail");
				};
			}
			net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordOpenDepth(terminalOpenDepth, false);
		}

		// Source-log watermark = minimum EventId of closed items in the remainder.
		// Earlier events have been consumed by finalized pages and can be discarded.
		// Compaction always retains StartBlock events of the open chain.
		// Prefix absorption removes items from containers, so measure the watermark
		// before absorption.
		long watermark = this.sourceWatermark(nextRootContainer);
		for (final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f : innerFrames) {
			watermark = Math.min(watermark, this.sourceWatermark(f.container()));
		}

		final PageBox pageBox = this.turnPage(mode);
		this.beginRestyling();

		// Continuation description (§5.7). Reconstruct the root fragment on resumption,
		// and determine and record all closed-subtree replay ranges at the break
		// (including containers of frames traversed by the cut).
		final net.zamasoft.foliojet.layout.box.params.WritingMode rootFlow = prevRootBox.getBlockParams().flow;
		final java.util.Map<net.zamasoft.foliojet.layout.box.IBox, net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> ranges = this
				.stampRanges(nextRootContainer, rootFlow);
		for (final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f : innerFrames) {
			ranges.putAll(this.stampRanges(f.container(), rootFlow));
		}

		// The continuation path absorbs top-level replayable closed subtrees in each frame container,
		// including their boxes, and carries them as replay ranges with serials (prefixItems).
		// resume merges them with the remaining items in serial order and drives them again.
		// Derive walk depth from the frame tail (Child=0, OpenTailShape=d).
		final int depth = this.flowStack.size();
		// Record what was stacked at the break (used only when an invariant fails).
		final String flowsAtBreak = this.describeFlowStack();
		java.util.List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> rootPrefix = java.util.List
				.of();
		final java.util.List<java.util.List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange>> framePrefixes = new java.util.ArrayList<>(
				innerFrames.size());
		if (rootChildFrame != null) {
			final boolean rootVertical = rootFlow.isVertical();
			if (nextRootContainer instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer fc) {
				// Traverse the root container with depth=0 when creating the continuation.
				rootPrefix = fc.extractReplayable(ranges, rootVertical, 0);
			}
			for (final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f : innerFrames) {
				// Walk depth is Child=0, OpenTailShape=actual remaining depth
				// (same reason as in prepareColumnContinuation above).
				final int walkDepth = switch (f.tail()) {
				case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child child -> 0;
				case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.OpenTailShape(
						final net.zamasoft.foliojet.layout.fragment.OpenShape shape) -> shape.depth();
				};
				framePrefixes.add(f.container() instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer fc
						? fc.extractReplayable(ranges, rootVertical, walkDepth)
						: java.util.List.of());
			}
		}

		// Reconstruct the frame tree with embedded prefixes from inside out.
		// The innermost frame retains the OpenTailShape determined by the cascade.
		net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail tail = null;
		for (int i = innerFrames.size() - 1; i >= 0; --i) {
			final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f = innerFrames.get(i);
			tail = new net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child(
					new net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame(f.recipe(), f.state(),
							f.container(), f.crossExtent(), framePrefixes.get(i), tail == null ? f.tail() : tail));
		}
		final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame rootFrame = new net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame(
				rootRecipe, rootState, nextRootContainer, rootCrossExtent, rootPrefix,
				tail == null ? new net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.OpenTailShape(
						net.zamasoft.foliojet.layout.fragment.OpenShape.of(depth)) : tail);
		final net.zamasoft.foliojet.layout.fragment.Continuation continuation = new net.zamasoft.foliojet.layout.fragment.Continuation(
				depth, rootFrame, ranges);

		// 2026-07-24: validate the canonical Continuation directly
		// (the old ResumeProgramCompiler/ContinuationVerifier invariants were ported
		// to ContinuationValidator; no program is generated anymore).
		// A malformed continuation throws here, before flowStack.clear() or resume-side
		// state mutations, and stops safely. 2026-07-30:
		// the returned PathShape was used only to derive tail policy (WorklistTailGate),
		// so with the gate retired, discard it and retain only structural validation.
		net.zamasoft.foliojet.layout.fragment.ContinuationValidator.validatePage(snapshot, continuation);

		this.restartRetainedMulticols();
		this.flowStack.clear();
		// The barrier depth counts the flows open inside a page-atomic or orthogonal box, and resume's startFlowBlock()
		// counts them again (2026-10-09). A break inside the barrier (a table row of a flex item split across pages
		// bypasses it) kept the old count: the barrier never closed, and nothing after the box broke again
		// (stripe-docs ran 3300pt past the bottom of its last page).
		this.breakDepth = -1;
		// 2026-07-23: discard the old fragment's hidden-scope ledger
		// (resume's startFlowBlock() re-registers resumed hidden flows).
		this.rebuildNoOverflowFloatingScopes();
		pageBox.restyle(this, net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED);
		// The session owns leases (per occurrence) and scopes,
		// symmetrically guaranteeing consume-once and exception cleanup.
		try (ResumeSession session = new ResumeSession(continuation, snapshot)) {
			session.resume();
			assert !session.hasUnconsumedLeases() : "未消費の吸収済み再生範囲が残っています";
		}
		assert this.breakDepth < this.flowStack.size() : "改ページ禁止の深さ " + this.breakDepth + " が開いた箱の数 "
				+ this.flowStack.size() + " を越えています";
		this.pageGenerator.compactLayoutSource(watermark);
		// 2026-07-21: previously only an assert checked this (unchecked in production). Tables
		// with orthogonal writing-mode (page breaks through
		// IncrementalTableBuilder, with BreakableBuilder.forceBreak() bypassing the breakDepth barrier)
		// are an existing reachable path that violates this invariant, as observation confirmed
		// (an existing bug unrelated to this change). Disabling this check in production
		// could let processing continue with flowStack inconsistent across the break,
		// leading to undetected content corruption,
		// so throw an exception in both tests and production.
		if (this.flowStack.size() != continuation.depth()) {
			// **Include what was stacked and restacked.** Depth numbers alone do not reveal which flow was lost,
			// and diagnosis took hours (2026-08-03).
			// **Also include the level where capability scanning stopped** (2026-09-16). The depth difference
			// is a mismatch between continuation.depth() = flowStack at the break and the frame chain =
			// BreakPlan's approvedBoxes. firstBarrier marks their divergence;
			// without it, the reason for the shallow chain (which box and capability stopped it) is unknown.
			throw new net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException(
					"break flow failed (flowStack.size()=" + this.flowStack.size() + ", continuation.depth()="
							+ continuation.depth() + ")\n  破断時: " + flowsAtBreak + "\n  再開後: "
							+ this.describeFlowStack() + "\n  改ページ種別: " + mode + "\n  能力スキャン: 承認 "
							+ plan.chain().size() + " 段 / 開き " + snapshot.levels().size() + " 段, 障壁 "
							+ snapshot.firstBarrier()
									.map(b -> "index=" + b.openPathIndex() + " reason=" + b.reason())
									.orElse("なし")
							+ "\n  開き鎖の分類: " + this.describeOpenPathCapabilities(snapshot)
							+ "\n  継続の構造: " + describeContinuationShape(continuation));
		}

		if (LOG.isLoggable(Level.FINE)) {
			LOG.fine("restyled");
		}

		// Left/right page breaks.
		if (mode instanceof BreakMode.ForceBreakMode) {
			ForceBreakMode force = (ForceBreakMode) mode;
			if ((force.breakType == PageBreakMode.VERSO || force.breakType == PageBreakMode.RECTO)
					&& (this.pageSide == PageBreakMode.VERSO || this.pageSide == PageBreakMode.RECTO)) {
				if (force.breakType != this.pageSide) {
					if (LOG.isLoggable(Level.FINE)) {
						LOG.fine("white page: " + force);
					}
					this.forceBreak(force.breakType);
				}
			}
		}
		this.endRestyling();
		// A closed box carried here by the break (or its continuation) can overflow this page again, a float of an
		// opposite-progression region that the region keeps in its own extent (2026-10-09, fit seed 12555259). When the
		// resume also left the breaks off, no closing box would check that overflow: turn them on, and mark the page so
		// that the closing box that breaks for it keeps breaking until the page fits. With the breaks on, the usual
		// checks already break the rest. The next break clears the mark (beginBreak); a break nested in this resume
		// may have set it already, for this same page, and it stays.
		if (!(this.canBreakBefore && this.interflowBreak)
				&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(this.pageAxis, this.getPageLimit()) > 0) {
			this.resumedOverflow = true;
			this.canBreakBefore = true;
			this.interflowBreak = true;
		}
		// If the owner's continuation did not receive the carry-over during replay (multi-column
		// layout does not continue, another multi-column layout opened elsewhere, or nested continuation became
		// ineligible), return it to the page host before laying out body text (2026-09-08).
		this.flushColumnFootnoteCarry();

		return true;
	}

	/**
	 * Describes the continuation frame-chain depth and terminal open shape (2026-09-16, for diagnostics).
	 *
	 * <p>
	 * {@code continuation.depth()} comes from {@code flowStack} at the break, whereas this frame chain determines the
	 * number of levels restacked during resumption. Diagnosing a mismatch requires both.
	 * </p>
	 */
	private static String describeContinuationShape(
			final net.zamasoft.foliojet.layout.fragment.Continuation continuation) {
		int frames = 0;
		net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame frame = continuation.root();
		net.zamasoft.foliojet.layout.fragment.OpenShape terminal = null;
		while (frame != null) {
			++frames;
			switch (frame.tail()) {
			case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child(final var child) -> frame = child;
			case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.OpenTailShape(final var shape) -> {
				terminal = shape;
				frame = null;
			}
			}
		}
		return "フレーム " + frames + " 段, 終端の開き形 " + (terminal == null ? "なし" : terminal + " (depth=" + terminal.depth() + ")")
				+ ", depth フィールド " + continuation.depth();
	}

	/**
	 * Describes each open-chain level's box and continuation capability on one line (2026-09-16, for diagnostics).
	 *
	 * <p>
	 * When continuation depth differs from depth after resumption, the divergence is the level where {@link
	 * net.zamasoft.foliojet.layout.fragment.ContinuationCapability} was not approved. List the box type and
	 * classification at each level.
	 * </p>
	 */
	private String describeOpenPathCapabilities(
			final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot snapshot) {
		final StringBuilder out = new StringBuilder();
		for (final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot.OpenLevelDescriptor level : snapshot
				.levels()) {
			if (level.index() > 0) {
				out.append(" / ");
			}
			out.append('[').append(level.index()).append(']').append(level.boxClass().getSimpleName()).append(':');
			switch (level.role()) {
			case net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot.OpenLevelRole.Anchor(final var kind) ->
				out.append("anchor(").append(kind).append(')');
			case net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot.OpenLevelRole.Ancestor(
					final var capability) ->
				out.append(capability);
			}
		}
		return out.toString();
	}

	/**
	 * Executes a page break: finalizes and outputs the current page, opens the next page, places carried-over
	 * footnotes and page floats again, and resets the flow position to the page start (extracted from {@link
	 * #pageBreak} on 2026-10-05; the body was merely moved). Footnotes must be re-reserved before rebuilding the
	 * continuing body text.
	 *
	 * @param mode the mode of this page break
	 * @return the closed page
	 */
	private PageBox turnPage(final BreakMode mode) {
		// Slides: the root element is still open here, so no closing box has passed its extent to the page as at the
		// end of the document.
		this.growSlide();
		this.finishLayout();
		// Pages with nothing drawn are not output (css-break-3 §4.4). A dropped page
		// does not consume a side (recto/verso), so do not advance our side tracking
		// either; doing so would invert every subsequent left/right page break.
		if (mode instanceof ForceBreakMode force && force.namedTransition) {
			// Drop pages closed by a name transition if blank (drawPage decides).
			this.pageBox.markNamedTransitionClosed(this.placedOnPage);
		}
		final boolean emitted = this.pageGenerator.drawPage(this.pageBox, false,
				mode instanceof BreakMode.ForceBreakMode);
		final PageBox pageBox = this.pageBox;
		this.pageBox = this.nextPage();
		this.beginPage();
		this.placedOnPage = false;
		this.resetPageMarginNoteCursors();
		if (mode instanceof BreakMode.ForceBreakMode) {
			// Keep pages started by a forced page break even if blank, as the author's intent.
			this.pageBox.markForcedBreakOrigin();
		}
		// Footnotes: re-reserve carried-over footnotes (carry-in) against the new page's
		// capacity first, before restyling or constructing the continuing body text;
		// otherwise, it would be laid out using capacity without reservations.
		this.reserveFootnotes();
		if (emitted && this.pageSide != PageBreakMode.AUTO) {
			this.pageSide = (this.pageSide == PageBreakMode.VERSO) ? PageBreakMode.RECTO : PageBreakMode.VERSO;
		}

		if (LOG.isLoggable(Level.FINE)) {
			LOG.fine("breaked: " + mode + "/pageSide=" + this.pageSide);
		}

		// Resume the context. Place top page floats at the new page start,
		// and apply two-dimensional exclusion to body text from the page start.
		this.contextFlow = new Flow(this.pageBox, 0, 0);
		this.placeCarriedPageFloats();
		this.topFloatBodyStart = this.fullWidthTopFloatEnd();
		this.resetFragmentCursor(this.topFloatBodyStart, 0);
		return pageBox;
	}

	/**
	 * Places the page floats carried to a new page in document order (2026-10-18). Only the first
	 * of them is placed whether it fits or not (the page-start progress rule); the others are placed only where they fit,
	 * and a top float that comes after a bottom float left for the next page waits too. Reserving the bottom floats first
	 * and then placing the top floats in what remained forced both onto the page when they did not fit together: a
	 * 130 mm figure carried with float: top and a 70 mm illustration carried with float: bottom after it overlapped on an
	 * A5 page that had no room left for body text. Floats whose order is unknown (pseudo-elements) keep the old order,
	 * bottom first.
	 */
	private void placeCarriedPageFloats() {
		final double area = super.getPageLimit() - this.pageFootnoteHost.footnoteReservation;
		if (!this.pendingBottomFloats.isEmpty() && documentOrder(this.pendingBottomFloats.peekFirst()) >= 0) {
			this.placeTopPageFloats(planTopFloats(this.topFloatsBefore(this.pendingBottomFloats.peekFirst()),
					this::footnoteExtent, this.topPageFloatStackEnd, area, true));
		}
		this.reserveBottomFloats();
		net.zamasoft.foliojet.layout.box.impl.FloatBlockBox unreserved = null;
		int i = 0;
		for (final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox : this.pendingBottomFloats) {
			if (i++ == this.bottomFloatReservedCount) {
				unreserved = floatBox;
				break;
			}
		}
		this.placeTopPageFloats(planTopFloats(unreserved == null ? this.pendingTopFloats : this.topFloatsBefore(unreserved),
				this::footnoteExtent, this.topPageFloatStackEnd, area - this.bottomFloatReservation,
				this.bottomFloatReservedCount == 0));
	}

	/**
	 * The leading pending top floats that come before this bottom float in the document; all of them when its order is
	 * unknown.
	 */
	private java.util.List<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> topFloatsBefore(
			final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox bottom) {
		final long limit = documentOrder(bottom);
		final java.util.List<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> before = new java.util.ArrayList<>();
		for (final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox top : this.pendingTopFloats) {
			final long order = documentOrder(top);
			if (limit >= 0 && (order < 0 || order >= limit)) {
				break;
			}
			before.add(top);
		}
		return before;
	}

	/** The element's document-order key, or -1 for a pseudo-element or an anonymous box. */
	private static long documentOrder(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox) {
		return floatBox.getParams() != null
				&& floatBox.getParams().element instanceof net.zamasoft.foliojet.css.StructureElement structure
						? structure.elementKey()
						: -1;
	}

	/** Formats the flow stack contents for humans (for invariant diagnostics). */
	private String describeFlowStack() {
		final StringBuilder out = new StringBuilder();
		for (int i = 0; i < this.flowStack.size(); ++i) {
			final Flow flow = (Flow) this.flowStack.get(i);
			if (i > 0) {
				out.append(" / ");
			}
			out.append(flow.box.getClass().getSimpleName());
			if (flow.box.getParams() != null && flow.box.getParams().element != null) {
				out.append('<').append(flow.box.getParams().element).append('>');
			}
		}
		return out.toString();
	}

	/**
	 * Consumes continuation frames from outside in. Constructs each frame's fragment box for the first time
	 * here, then traverses its container merged with the absorbed prefix. For a Child tail, depth=0 (the chain child
	 * is not in the container); for OpenTailShape, use the existing depth convention (continuation of the innermost
	 * moved-open box or open text).
	 *
	 * <p>
	 * 2026-07-20: converted self-recursion in the {@code Child} branch (once per chain-fragment level) into an
	 * explicit loop (ARCHITECTURE.md invariant 6). {@code DeepNestingRestyleTest} (depth 200) confirmed over 1000
	 * actual {@code ContinuationStats.CHILD_FRAMES} hits; leaving recursion could cause StackOverflowError in deeply
	 * nested documents. The recursive call was the sole, final statement in the switch branch (tail recursion with no
	 * work afterward), so updating `frame`/`index` and returning to the loop start makes it iterative without changing
	 * behavior.
	 * </p>
	 *
	 * @param frame starting frame
	 * @param index position from outside (0=root; chain-fragment number in the trace)
	 * @param depth depth of the entire continuation (for trace output)
	 * @param snapshot snapshot at the break (direct comparison of actual fragment signatures)
	 */
	private void resumeFrame(net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame frame, int index,
			final int depth, final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot snapshot) {
		this.resumeFragmentChain(frame, index, depth, snapshot, this);
	}

	/**
	 * Fragment chain executor shared by PAGE/COLUMN (2026-07-21; renamed from the PAGE-only {@code resumeFrame} and
	 * explicitly extracted as a shared method). The {@code index==0} branch for
	 * whole-box restyle (uncollectable break, no chain) appears PAGE-root-specific, but this method is the entry for
	 * both PAGE and COLUMN. COLUMN (execution of the fragment chain inside the owner) always calls with {@code
	 * index=1}, making this branch structurally unreachable from COLUMN (index increases monotonically, so once
	 * index&gt;0 it never returns to index==0). Splitting it into a wholly separate method risks duplicating fragment
	 * reconstruction by {@code continueFragment}, so retain the conditional within a single loop.
	 *
	 * @param target builder to receive state mutations (startFlowBlock/restyle; added 2026-07-21).
	 *               PAGE always uses {@code RootBuilder.this}, as before.
	 *               COLUMN passes the actual {@code BreakableBuilder} driving the column break,
	 *               possibly a nested {@code ColumnBuilder} when the contents of a column-balancing
	 *               probe themselves require another column break.
	 */
	private void resumeFragmentChain(net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame frame, int index,
			final int depth, final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot snapshot,
			final BlockBuilder target) {
		while (true) {
			this.checkAbort();
			assert !this.resumeScopes.isEmpty();
			final net.zamasoft.foliojet.layout.box.AbstractBlockBox block = net.zamasoft.foliojet.layout.box.AbstractBlockBox
					.continueFragment(frame.recipe(), frame.state(), frame.container(), frame.crossExtent());
			// Consumption with type checking (explicitly add new kinds such as table frames;
			// groundwork for the FrameRemainder sum type, avoiding failures from blind casts).
			if (!(block instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox box)) {
				throw new IllegalStateException("未対応のフレーム種別: " + block.getClass().getName());
			}
			// 2026-07-24: directly compare the actual fragment signature
			// against the snapshot at the break immediately after instantiate, before builder
			// state mutations (startFlowBlock/restyle). This directly implements the sole
			// independent value of the shadow Instantiate comparison. A mismatch stops with
			// a typed exception; do not retry through legacy.
			final net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot.FragmentSignature signature = net.zamasoft.foliojet.layout.fragment.OpenPathSnapshot.FragmentSignature
					.from(box);
			net.zamasoft.foliojet.layout.fragment.ContinuationValidator.checkFragmentSignature(snapshot, index,
					signature);
			switch (frame.tail()) {
			case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.Child(
					final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame child) -> {
				net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordChildFrame();
				target.startFlowBlock(box);
				this.restyleFrame(target, box.getContainer(), frame.prefixItems(),
						net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED);
				net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(index + 1, "chain-fragment",
						"depth=" + (depth - (index + 1)));
				frame = child;
				++index;
			}
			case net.zamasoft.foliojet.layout.fragment.Continuation.OpenTail.OpenTailShape(
					final net.zamasoft.foliojet.layout.fragment.OpenShape shape) -> {
				// 2026-07-30: retired duplicate depth-guard checks and the
				// worklist eligibility check + override (previously drove terminal restyle
				// with the worklist only for WORKLIST_ELIGIBLE). restyle() itself
				// is now unconditionally driven by the worklist executor.
				if (index == 0) {
					// Uncollectable break (no chain): the existing whole-box restyle.
					// No prefix absorption has occurred on this path.
					net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordUnchainedRestyle();
					assert frame.prefixItems().isEmpty();
					box.restyle(target, shape);
				} else {
					net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordOpenTail();
					target.startFlowBlock(box);
					this.restyleFrame(target, box.getContainer(), frame.prefixItems(), shape);
				}
				return;
			}
			}
		}
	}

	/**
	 * Resumes a frame container. Merges absorbed replay ranges (prefix) with remaining items in serial order.
	 *
	 * @param target builder to receive state mutations (generalized from fixed {@code this}
	 *               on 2026-07-21).
	 */
	private void restyleFrame(final BlockBuilder target, final net.zamasoft.foliojet.layout.box.content.Container container,
			final java.util.List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> prefix,
			final net.zamasoft.foliojet.layout.fragment.OpenShape shape) {
		if (container instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer fc) {
			fc.restyle(target, shape, false, prefix);
		} else {
			assert prefix.isEmpty();
			container.restyle(target, shape, false);
		}
	}

	/**
	 * Redrives an absorbed closed subtree from source. Unconditional because replay eligibility was determined
	 * at the break (stampRanges).
	 */
	public void replaySubtree(final net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange range,
			final BlockBuilder target) {
		final net.zamasoft.foliojet.layout.fragment.ReplayLeaseSession session = this.sessions.peek();
		try {
			if (!net.zamasoft.foliojet.layout.SourceReplayer.replay(this.pageGenerator.getLayoutSource(),
					range.fromId(), range.toId(), target, this.pageGenerator)) {
				// Absorbed ranges carry no boxes (no fallback).
				// Missing events that the lease should protect are an implementation bug; fail.
				throw new IllegalStateException("吸収済み再生範囲が失われました: [" + range.fromId() + ", " + range.toId() + "]");
			}
			net.zamasoft.foliojet.layout.SourceReplayer.PREFIX_REPLAYS.incrementAndGet();
		} finally {
			// Consumption complete. Even if a nested page break occurs during replay,
			// the lease survives until finally, so remaining events are not compacted.
			if (session != null) {
				session.releaseLease(range);
			}
		}
	}

	/**
	 * Attempts to redrive a moved closed subtree from source. Redrives only while rebuilding the remainder after
	 * a page break, when the anchor belongs to the current generation and is closed within the window. On false, fall
	 * back to box replay.
	 */
	public boolean replayFromSource(final net.zamasoft.foliojet.layout.box.IBox box, final BlockBuilder target) {
		if (this.resumeScopes.isEmpty()) {
			return false;
		}
		// The decisions were recorded at the break (stampRanges) and are consumed here
		// (records of the current, innermost resume scope); only a cut made since is checked again below.
		// Consume-once: never replay the same range twice.
		final net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange range = this.resumeScopes.peek()
				.remove(box);
		if (range == null) {
			return false;
		}
		if (!box.isSourceReplayable()) {
			// Cut after its range was stamped (2026-11-03): a column break inside this resume split it, and its range holds
			// what went on with the continuation as well. Replayed, the kept side laid all of it out again, so a flex item's
			// paragraph moved to the next column was drawn in both (sweep seed 65660213). The box keeps its own part.
			return false;
		}
		// If a range has gaps (e.g. due to nested compaction), return false before execution
		// and fall back to box-restyle, since the boxes remain.
		return net.zamasoft.foliojet.layout.SourceReplayer.replay(this.pageGenerator.getLayoutSource(), range.fromId(),
				range.toId(), target, this.pageGenerator);
	}

	/**
	 * Returns the minimum EventId of remainder items closed within the window (compaction watermark), or
	 * Long.MAX_VALUE if none.
	 */
	private long sourceWatermark(final net.zamasoft.foliojet.layout.box.content.Container container) {
		final net.zamasoft.foliojet.layout.fragment.LayoutSource log = this.pageGenerator.getLayoutSource();
		if (log == null) {
			return Long.MAX_VALUE;
		}
		final long[] min = { Long.MAX_VALUE };
		container.eachFlowBox(box -> {
			final long id = box.getSourceAnchor();
			if (id >= 0 && log.endOf(id) >= 0) {
				min[0] = Math.min(min[0], id);
			}
		});
		return min[0];
	}

	protected void finishLayout() {
		// For the last column closed by a page split (after a successful cut), scan
		// the container left on the old page, attach notes at column block-end, and carry unplaced notes forward.
		// Return remaining carry-over to the page host even if no column is open.
		if (this.recoveredColumnFootnotes != null) this.settleRecoveredFootnotes(this.pageAxis);
		if (this.columnFootnoteHost != null) {
			final FootnoteHost host = this.columnFootnoteHost;
			this.columnFootnoteHost = null;
			if (!host.pendingFootnotes.isEmpty()) {
				final double capacity = Double.isNaN(this.columnFootnoteCutCapacity) ? host.capacityBase.getAsDouble()
						: this.columnFootnoteCutCapacity;
				this.attachColumnFootnotes(host, capacity);
				this.columnFootnoteCarry.addAll(host.pendingFootnotes);
				host.pendingFootnotes.clear();
			}
		} else {
			this.flushColumnFootnoteCarry();
		}
		this.columnFootnoteCutCapacity = Double.NaN;
		this.pageFinished = true;
		// **Footnotes that remain reserved but unplaced generate pages indefinitely**
		// (2026-08-21, sweep seed 439857 and others). Footnotes go on the page where their call is finalized,
		// but if the call is in content repeatedly sent to the next page within nested multi-column layout,
		// only the reservation (which narrows the type area) remains. The narrowed area sends the content
		// forward again, accumulating identically shaped pages up to the limit.
		// After two consecutive pages with no content but retained reservations, remove the first
		// note's reservation (deferred) and wait for the page where its call is finalized.
		//
		// **Changed on 2026-09-03** (cti.li report, [[2026-09-02-cti-li-footnote-
		// numbering.md]]). Previously, this switched to the same forced placement
		// (forceFootnoteAttach) as EOF draining, but ① the flag never reset,
		// so all later notes went on their registration pages without calls, falling back to document-wide numbering.
		// ② It also fired while accumulated large figures that avoided page breaks were split across several
		// pages (each with content), placing a note two pages before its call.
		// The "page without content" condition retains the sweep seed 439857 case (accumulating
		// pages containing only empty multi-column frames) and excludes sequential figure placement.
		// Removing the reservation lets content fit and finalizes the call; carry-in places
		// the note first on the next page (with the number from the call's page).
		final boolean hadReservation = this.pageFootnoteHost.footnoteReservedCount > 0 || !this.footnotePlan.isEmpty();
		this.pageFootnoteHost.footnoteProgressed = false;
		this.pageHadContent = false;
		final double notesExtent = this.attachFootnotes();
		this.columnPageEntries.clear();
		this.columnPageLabels.clear();
		if (hadReservation && !this.pageFootnoteHost.footnoteProgressed && !this.pageHadContent) {
			if (++this.footnoteStallPages >= 2) {
				final FootnoteEntry head = this.pageFootnoteHost.pendingFootnotes.peekFirst();
				if (head != null && !head.committed) {
					head.deferred = true;
				}
				this.footnoteStallPages = 0;
			}
		} else {
			this.footnoteStallPages = 0;
		}
		this.attachBottomPageFloats(notesExtent);
		this.pageBox.finishLayout(this.pageBox);
	}

	/** Consecutive pages with retained reservations but no progress in footnote placement. */
	private int footnoteStallPages = 0;

	/** Whether the most recent scan found lines or replaced elements on the page (input to the stall safety guard). */
	private boolean pageHadContent = false;

	public void finish() {
		// Every box is closed, so is every barrier: a leftover depth stopped page breaking until here (2026-10-09)
		assert this.breakDepth == -1 : "文書の終わりで改ページ禁止の深さが " + this.breakDepth + " のままです";
		// Slides: before finishLayout places the bottom floats and footnotes from the page's end.
		this.growSlide();
		this.finishLayout();
		// Footnotes: if footnotes deferred for capacity remain, generate note-only pages
		// until pending is empty. An iteration with no progress (no note placed)
		// is a typed invariant failure for a lost call or missed scan
		// (do not keep forwarding and generating infinite pages).
		while (!this.pageFootnoteHost.pendingFootnotes.isEmpty() || !this.columnFootnoteCarry.isEmpty()
				|| this.hasPendingPageFloats()) {
			this.pageFootnoteHost.footnoteProgressed = false;
			this.pageFloatProgressed = false;
			this.pageGenerator.drawPage(this.pageBox, false, false);
			this.pageBox = this.nextPage();
			this.beginPage();
			this.pendingCurrentTopFloats.removeIf(entry -> entry.generation() != this.pageGeneration);
			this.resetPageMarginNoteCursors();
			this.contextFlow = new Flow(this.pageBox, 0, 0);
			this.reserveFootnotes();
			this.placeCarriedPageFloats();
			this.topFloatBodyStart = this.fullWidthTopFloatEnd();
			this.resetFragmentCursor(this.topFloatBodyStart, 0);
			// Slides: the carried notes and floats are reserved without a capacity limit.
			this.growSlide();
			this.finishLayout();
			// An iteration without progress means a footnote's call remained on no page
			// (calls inside table cells or absolute positioning are outside the scan).
			// **Do not fail conversion** (ARCHITECTURE.md §5.13). On the next iteration,
			// place notes from the front regardless of calls; if that still makes no progress,
			// discard the remainder and warn (to avoid generating infinite pages).
			if (!this.pageFootnoteHost.footnoteProgressed && !this.pageFloatProgressed) {
				if (this.forceFootnoteAttach) {
					LOG.warning("giving up on footnotes whose calls were never found: "
							+ this.pageFootnoteHost.pendingFootnotes.size() + " pending at EOF");
					this.pageFootnoteHost.pendingFootnotes.clear();
					this.pendingTopFloats.clear();
					this.pendingBottomFloats.clear();
					break;
				}
				this.forceFootnoteAttach = true;
			}
		}
		this.pageGenerator.drawPage(this.pageBox, true, false);
		this.traceFootnote("finish", null, 0, java.util.Set.of());
	}

	// ------------------------------------------------------------------
	// Footnotes (2026-07-31). The first version had document-wide numbering, conservative reservation
	// and typed errors for oversized notes that cannot fit even on an empty page; vertical writing,
	// multi-column layout and @footnote came later.

	/**
	 * One unplaced footnote. {@code committed} means its call remained on a previously finalized page. A footnote
	 * carried forward for capacity (carry-in) must be placed first on the next page even with zero calls (the key
	 * point of carrying notes over).
	 */
	private static final class FootnoteEntry {
		final long id;

		net.zamasoft.foliojet.layout.box.impl.FloatBlockBox noteBox;
		/** Can retain B's measured height and the call-page number even before the body arrives. */
		double measuredHeight = Double.NaN;

		boolean committed = false;
		/** The call remains in a finalized column on this page. Wait until page finalization to number and commit it. */
		boolean columnCallRetained = false;
		/** Host where the note was finally attached at column end (used for collection before balancing). */
		FootnoteHost attachedColumnHost;
		/**
		 * Do not reserve in this page generation (collected note that cannot fit after balancing; carry into the next
		 * page).
		 */
		long holdReservationUntil = -1;

		/**
		 * Page-local footnote number (starting at 1; -1 if unnumbered). The scope is <b>the page retaining the
		 * call</b>, not the page where the note is placed. A carried-in note retains its call-page number on later pages.
		 */
		int assignedNumber = -1;

		/**
		 * A note whose reservation is removed while waiting for its call's page (2026-09-03). Set on a stall where
		 * reservation keeps pushing content out and prevents the call from being finalized. No reservation exists on the
		 * page that finalizes the call, so the note cannot be placed there; carry-in (committed) places it first on the
		 * next page.
		 */
		boolean deferred = false;

		FootnoteEntry(final long id, final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox noteBox) {
			this.id = id;
			this.noteBox = noteBox;
		}
	}

	/**
	 * State belonging to a footnote host. Reservation, numbering, and rescue decisions stay in Root.
	 * Look up the page container and capacity base when used; do not freeze values from before a page break or cut.
	 */
	private static final class FootnoteHost {
		/** Unplaced footnotes (document order is canonical; bidi and similar processing can disrupt box-tree scan order). */
		final java.util.ArrayDeque<FootnoteEntry> pendingFootnotes = new java.util.ArrayDeque<>();

		/**
		 * Count of the leading pending prefix reserved on this page and its reserved extent (including gap, in the page
		 * direction). Reservations never decrease within a page: conservative reservation does not return space even when
		 * a call moves to the next page (may leave space at the previous page's bottom; an explicit specification
		 * deviation).
		 */
		int footnoteReservedCount = 0;
		double footnoteReservation = 0;
		/** Distinguishes explicitly reserved minimum space from the extent actually used by notes. */
		double footnoteUsed = 0;
		/** Whether placement advanced in the most recent attach (finish() progress guard). */
		boolean footnoteProgressed = false;
		double atomicFloatFloor = 0;

		final java.util.function.Supplier<net.zamasoft.foliojet.layout.box.content.Container> container;
		final java.util.function.DoubleSupplier capacityBase;
		final java.util.function.DoubleSupplier lineSize;
		final net.zamasoft.foliojet.layout.box.AbstractContainerBox owner;
		/**
		 * The containing block of absolutely positioned boxes in the column: the owner need not be one, and boxes inside
		 * the column stay open as a column break opens the next one.
		 */
		final net.zamasoft.foliojet.layout.box.AbstractContainerBox context;
		final double lineOrigin;
		final double pageOrigin;

		FootnoteHost(final java.util.function.Supplier<net.zamasoft.foliojet.layout.box.content.Container> container,
				final java.util.function.DoubleSupplier capacityBase, final java.util.function.DoubleSupplier lineSize,
				final net.zamasoft.foliojet.layout.box.AbstractContainerBox owner,
				final net.zamasoft.foliojet.layout.box.AbstractContainerBox context,
				final double lineOrigin, final double pageOrigin) {
			this.container = container;
			this.capacityBase = capacityBase;
			this.lineSize = lineSize;
			this.owner = owner;
			this.context = context;
			this.lineOrigin = lineOrigin;
			this.pageOrigin = pageOrigin;
		}

		void addFloating(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox noteBox, final double pageAxis) {
			// For the page host (origin 0), pass the existing coordinates unchanged, without an extra addition.
			this.container.get().addFloating(noteBox, 0, pageAxis);
		}
	}

	/** One page host per document. Bottom floats and fixed bands share only state and use the existing paths. */
	private final FootnoteHost pageFootnoteHost = new FootnoteHost(
			() -> this.pageBox.getContainer(), super::getPageLimit, () -> this.pageBox.getLineSize(), null, null, 0, 0);
	/** Current column. Do not reserve space or perform additional scans until a relevant note arrives. */
	private FootnoteHost columnFootnoteHost;
	/**
	 * Notes unplaced in the old page's last column when a page split closes it (call moved to the next page, or note
	 * did not fit). Pass them to the first column host opened on the next page; return them to the page host if a note
	 * arrives or the page ends without a column opening.
	 */
	private final java.util.ArrayDeque<FootnoteEntry> columnFootnoteCarry = new java.util.ArrayDeque<>();
	/** Last column's capacity fixed before the page split (independent of the root's inner size after cutting). */
	private double columnFootnoteCutCapacity = Double.NaN;
	/**
	 * Identifies the continuing owner that receives carry-over by its position in the open chain (flowStack) at the
	 * cut. Continuation replay rebuilds boxes in the same order, so only multi-column layout opened at that position
	 * during replay counts as the owner's continuation (2026-09-07).
	 */
	private int columnFootnoteCarryChainIndex = -1;
	/** Column notes collected before balancing; check fit afterward before moving them to the page host. */
	private FootnoteHost recoveredColumnFootnotes;
	/** Retain entries removed from FIFO by column attachment until document-order numbering for the page finishes. */
	private final java.util.SortedMap<Long, FootnoteEntry> columnPageEntries = new java.util.TreeMap<>();
	private final java.util.List<net.zamasoft.foliojet.layout.box.impl.FootnoteLabelImage> columnPageLabels = new java.util.ArrayList<>();

	/** Observe only values of cut columns. Do not retain trees or entries in tests. */
	public record ColumnFootnotePlacement(long generation, double lineOrigin, double pageOrigin,
			double capacity, double lineSize, double reservation, double attachedExtent,
			java.util.List<Long> attachedIds, java.util.Set<Long> retainedIds) { }
	static volatile java.util.function.Consumer<ColumnFootnotePlacement> columnFootnoteObserver;

	final void openFootnoteColumn(final BreakableBuilder builder, final Flow flow) {
		if (this.isPageBandFootnoteArea() || this.footnoteArea().isHeightFixed()
				|| !this.isEligibleFootnoteColumnOwner(builder, flow.box)) return;
		final var owner = flow.box;
		final var column = owner.getContainer() instanceof net.zamasoft.foliojet.layout.box.content.ColumnsContainer columns
				? columns.getLastColumn() : owner.getContainer();
		if (!(column instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer)) return;
		if (this.columnFootnoteHost != null && this.columnFootnoteHost.owner == owner
				&& this.columnFootnoteHost.container.get() == column) return;
		int depth = 1;
		for (int i = builder.getFlowCount() - 1; i >= 0 && builder.getFlow(i) != flow; --i) ++depth;
		final double lastFrame = builder.lastFrame(flow, depth);
		final double lineOrigin = flow.lineAxis + owner.getActiveColumnLineStart();
		this.columnFootnoteHost = new FootnoteHost(() -> column,
				() -> this.getPageOwnerLimit() - flow.pageAxis - lastFrame, owner::getLineSize,
				owner, builder.contextBoxFrom(builder.getFlowCount() - depth - 1), lineOrigin, flow.pageAxis);
		if (!this.columnFootnoteCarry.isEmpty() && builder == this && this.isRestyling()
				&& this.flowStack.size() - 1 == this.columnFootnoteCarryChainIndex) {
			// Notes carried from the previous page's last column go to the first column of the owner's
			// continuation opened at the same position during replay (before replaying continuing body text,
			// so the column uses reserved capacity). If not a continuation, return them to the page host at replay end.
			for (final FootnoteEntry entry : this.columnFootnoteCarry) {
				this.columnPageEntries.put(entry.id, entry);
				this.traceFootnote("column-carry", entry, 0, java.util.Set.of());
			}
			this.columnFootnoteHost.pendingFootnotes.addAll(this.columnFootnoteCarry);
			this.columnFootnoteCarry.clear();
			this.reserveColumnFootnotes(this.columnFootnoteHost);
		}
	}

	/** Returns carry-over to the page host when a note arrives or the page ends without a column opening. */
	private void flushColumnFootnoteCarry() {
		if (this.columnFootnoteCarry.isEmpty()) return;
		final FootnoteHost carrier = new FootnoteHost(() -> null, () -> 0, () -> 0, null, null, 0, 0);
		carrier.pendingFootnotes.addAll(this.columnFootnoteCarry);
		this.columnFootnoteCarry.clear();
		this.transferColumnFootnotes(carrier);
	}

	/** endFlowBlock also handles span-all boundaries and auto endings, and calls this before balancing. */
	final void closeFootnoteColumn(final net.zamasoft.foliojet.layout.box.AbstractContainerBox owner) {
		final FootnoteHost host = this.columnFootnoteHost;
		if (host == null || host.owner != owner) return;
		this.columnFootnoteHost = null;
		if (owner.getBlockParams().columns.fill == net.zamasoft.foliojet.layout.box.params.Columns.FILL_BALANCE) {
			// Balancing replays column containers and does not retain notes finally attached
			// at column ends (absent in source replay; ordinary floats in box replay).
			// Before replay, detach attached notes from every column and move them to the page host in document order.
			for (final FootnoteEntry entry : this.columnPageEntries.values()) {
				final FootnoteHost attached = entry.attachedColumnHost;
				if (attached == null || attached.owner != owner) continue;
				if (attached.container.get() instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer column) {
					column.removeFloating(entry.noteBox);
				}
				entry.attachedColumnHost = null;
				host.pendingFootnotes.addLast(entry);
				this.traceFootnote("column-recover", entry, 0, java.util.Set.of());
			}
			this.pageBox.removeColumnFootnoteSeparators(owner);
			// The page's remaining capacity depends on the post-balance multi-column height, so transfer afterward.
			this.recoveredColumnFootnotes = host;
			return;
		}
		this.transferColumnFootnotes(host);
	}

	/**
	 * After balancing (once the multi-column height is fixed), checks whether collected notes fit the remaining
	 * capacity after the columns, then moves them to the page host. If they do not fit, do not reserve on this page;
	 * retain the call-page number and carry them into the next page. Closed multi-column layout can be cut only
	 * in the last column, so pushing body text out with a reservation would overlap earlier columns with notes.
	 */
	final void settleRecoveredFootnotes(final double pageAxisAfterOwner) {
		final FootnoteHost host = this.recoveredColumnFootnotes;
		if (host == null) return;
		this.recoveredColumnFootnotes = null;
		double needed = this.footnoteGap();
		for (final FootnoteEntry entry : host.pendingFootnotes) needed += this.footnoteExtent(entry.noteBox);
		final double available = this.getPageLimit() - pageAxisAfterOwner;
		// Slides place the notes after the columns and grow the page by them (growSlide).
		if (this.autoPageBreaks && needed > available) {
			for (final FootnoteEntry entry : host.pendingFootnotes) {
				entry.holdReservationUntil = this.pageGeneration;
				this.traceFootnote("column-hold", entry, needed - available, java.util.Set.of());
			}
		}
		this.transferColumnFootnotes(host);
	}

	private void transferColumnFootnotes(final FootnoteHost host) {
		if (host.pendingFootnotes.isEmpty()) return;
		final java.util.SortedMap<Long, FootnoteEntry> entries = new java.util.TreeMap<>();
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) entries.put(entry.id, entry);
		for (final FootnoteEntry entry : host.pendingFootnotes) entries.put(entry.id, entry);
		this.pageFootnoteHost.pendingFootnotes.clear();
		this.pageFootnoteHost.pendingFootnotes.addAll(entries.values());
		host.pendingFootnotes.clear();
		// Re-reserve in document order even when inserting into the prefix. Do not return existing conservative reservations.
		final double reserved = this.pageFootnoteHost.footnoteReservation;
		this.pageFootnoteHost.footnoteReservedCount = 0;
		this.pageFootnoteHost.footnoteReservation = 0;
		this.pageFootnoteHost.footnoteUsed = 0;
		this.reserveFootnotes();
		this.pageFootnoteHost.footnoteReservation = Math.max(reserved, this.pageFootnoteHost.footnoteReservation);
	}

	private double columnFootnoteExtent(final FootnoteHost host, final FootnoteEntry entry) {
		return entry.noteBox.getPageExtent(host.owner.getBlockParams().flow);
	}

	private void reserveColumnFootnotes(final FootnoteHost host) {
		if (host.pendingFootnotes.isEmpty()) return;
		final double maxArea = host.capacityBase.getAsDouble() - Math.max(MIN_PAGE_LIMIT, host.atomicFloatFloor);
		int i = 0;
		for (final FootnoteEntry entry : host.pendingFootnotes) {
			if (i++ < host.footnoteReservedCount) continue;
			if (entry.deferred && !entry.committed && !this.forceFootnoteAttach) break;
			final double cost = (host.footnoteUsed == 0 ? this.footnoteGap() : 0) + this.columnFootnoteExtent(host, entry);
			if (host.footnoteUsed + cost > maxArea) {
				if (host.footnoteReservedCount == 0 && (entry.committed || this.forceFootnoteAttach)) {
					host.footnoteReservation = maxArea;
					host.footnoteUsed = maxArea;
					host.footnoteReservedCount = 1;
				}
				break;
			}
			host.footnoteUsed += cost;
			host.footnoteReservation = Math.max(host.footnoteUsed, Math.min(maxArea, this.footnoteArea().minHeight));
			++host.footnoteReservedCount;
		}
	}

	/** Scans and finally attaches only in the committed old column. Does not resolve numbers here. */
	private void attachColumnFootnotes(final FootnoteHost host, final double capacity) {
		final FootnoteCallScan scan = scanFootnoteCalls(host.container.get(), host.context, true);
		this.columnPageLabels.addAll(scan.labels());
		int count = 0;
		double extent = 0;
		for (final FootnoteEntry entry : host.pendingFootnotes) {
			if (scan.ids().contains(entry.id)) entry.columnCallRetained = true;
		}
		for (final FootnoteEntry entry : host.pendingFootnotes) {
			if (count >= host.footnoteReservedCount || (!entry.committed && !entry.columnCallRetained)) break;
			final double nextExtent = extent + this.columnFootnoteExtent(host, entry);
			if (this.footnoteGap() + nextExtent > capacity - MIN_PAGE_LIMIT && !entry.committed) break;
			extent = nextExtent;
			++count;
		}
		double pageAxis = capacity - extent;
		final var observer = columnFootnoteObserver;
		final java.util.List<Long> attachedIds = observer == null ? null : new java.util.ArrayList<>();
		for (int i = 0; i < count; ++i) {
			final FootnoteEntry entry = host.pendingFootnotes.removeFirst();
			if (attachedIds != null) attachedIds.add(entry.id);
			host.addFloating(entry.noteBox, pageAxis);
			entry.attachedColumnHost = host;
			pageAxis += this.columnFootnoteExtent(host, entry);
			this.columnPageLabels.addAll(this.scanFootnoteCalls(entry.noteBox).labels());
			host.footnoteProgressed = true;
		}
		if (count > 0) {
			this.pageBox.addColumnFootnoteSeparator(host.owner, host.owner.getBlockParams().flow, host.lineOrigin,
					host.pageOrigin, host.lineSize.getAsDouble(), capacity - extent - this.footnoteArea().ruleFromNotes());
		}
		if (observer != null) observer.accept(new ColumnFootnotePlacement(this.pageGeneration, host.lineOrigin,
				host.pageOrigin, capacity, host.lineSize.getAsDouble(), host.footnoteReservation, extent,
				java.util.List.copyOf(attachedIds), java.util.Set.copyOf(scan.ids())));
	}

	/**
	 * Finds the nearest multi-column owner from the arrival source, preferring the inner one across local builders
	 * too.
	 */
	public static net.zamasoft.foliojet.layout.box.AbstractContainerBox footnoteColumnOwner(
			final net.zamasoft.foliojet.layout.builder.LayoutStack parent) {
		for (net.zamasoft.foliojet.layout.builder.LayoutStack stack = parent; stack != null;
				stack = stack.getParentBuilder()) {
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox owner = stack.getMulticolumnBox();
			if (owner != null) return owner;
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox context = stack.getRootBox();
			if (context != null && context.getColumnCount() > 1) return context;
		}
		return null;
	}

	/** Accepts only variable-height owners in Root's normal flow with no outer multi-column layout. */
	public boolean isEligibleFootnoteColumnOwner(final net.zamasoft.foliojet.layout.builder.LayoutStack parent,
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox owner) {
		if (owner == null || owner.getColumnCount() <= 1 || owner.isFixedMulticolumn()
				|| footnoteColumnOwner(parent) != owner) return false;
		boolean reachesRoot = false;
		for (net.zamasoft.foliojet.layout.builder.LayoutStack stack = parent; stack != null;
				stack = stack.getParentBuilder()) {
			if (stack instanceof ColumnBuilder) return false;
			if (stack == this) {
				reachesRoot = true;
				break;
			}
			if (stack.getMulticolumnBox() != null || stack.getRootBox().getColumnCount() > 1) return false;
		}
		if (!reachesRoot) return false;
		for (int i = 0; i < this.getFlowCount(); ++i) {
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox box = this.getFlow(i).box;
			if (box.getColumnCount() <= 1) continue;
			return box == owner;
		}
		return false;
	}

	private FootnoteHost selectFootnoteHost(final net.zamasoft.foliojet.layout.builder.LayoutStack parent,
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox owner) {
		if (this.isPageBandFootnoteArea() || this.footnoteArea().isHeightFixed()) return this.pageFootnoteHost;
		return this.columnFootnoteHost != null && this.columnFootnoteHost.owner == owner
				&& this.isEligibleFootnoteColumnOwner(parent, owner) ? this.columnFootnoteHost : this.pageFootnoteHost;
	}

	/**
	 * The line length a note is laid out at: its area's, whatever box holds the call. Column notes take the column's;
	 * page notes the page's (2026-10-15: before, they used the existing measurement, so a note
	 * called from a paragraph inside a grid item, a table cell or any narrow block wrapped at that block's width).
	 * NONE (the existing measurement) is left for a page note orthogonal to the page and for the bands of a vertical
	 * page, whose line length {@code StyleEventMachine.footnote} fixes.
	 */
	public double getFootnoteLineSize(final net.zamasoft.foliojet.layout.builder.LayoutStack parent,
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox owner, final WritingMode noteFlow) {
		final FootnoteHost host = this.selectFootnoteHost(parent, owner);
		if (host != this.pageFootnoteHost) {
			return host.lineSize.getAsDouble();
		}
		final WritingMode pageFlow = this.pageBox.getBlockParams().flow;
		if (noteFlow.isVertical() != pageFlow.isVertical() || (this.isPageBandFootnoteArea() && pageFlow.isVertical())) {
			return net.zamasoft.foliojet.layout.util.LayoutUtils.NONE;
		}
		return host.lineSize.getAsDouble();
	}
	/** Existing observation hook for FootnoteSamePageTest. Only the page host owns and updates the actual FIFO. */
	private final java.util.ArrayDeque<FootnoteEntry> pendingFootnotes = this.pageFootnoteHost.pendingFootnotes;

	/** Passes only values to debugging and tests. Conversion runs on another thread in DirectSession. */
	public record FootnoteTrace(String event, long generation, int committedColumns, long id,
			double delta, double reservation,
			double pageLimit, int reservedCount, int pendingCount, boolean committed, boolean deferred,
			int number, java.util.Set<Long> retainedIds) { }
	static volatile java.util.function.Consumer<FootnoteTrace> footnoteTraceObserver;

	private void traceFootnote(final String event, final FootnoteEntry entry, final double delta,
			final java.util.Set<Long> retained) {
		final var observer = footnoteTraceObserver;
		if (!this.debugFootnote && observer == null) return;
		final FootnoteTrace trace = new FootnoteTrace(event, this.pageGeneration, this.committedColumnsOnPage,
				entry == null ? -1 : entry.id, delta, this.pageFootnoteHost.footnoteReservation,
				this.getPageOwnerLimit(), this.pageFootnoteHost.footnoteReservedCount, this.pageFootnoteHost.pendingFootnotes.size(),
				entry != null && entry.committed, entry != null && entry.deferred,
				entry == null ? -1 : entry.assignedNumber, java.util.Set.copyOf(retained));
		if (this.debugFootnote) System.err.println("[footnote] " + trace);
		if (observer != null) observer.accept(trace);
	}

	/** Logical IDs of footnotes received by the ledger, to avoid receiving the same note twice (2026-09-02). */
	private final java.util.Set<Long> registeredFootnotes = new java.util.HashSet<>();
	/** B-only numbering of late-arriving bodies and lifetime of replayable registrations. Not shared with MAIN. */
	private java.util.Map<Long, Integer> probeCallNumbers;
	private java.util.Map<Long, Long> probeFootnoteAnchors;
	/** C's ledger of unplaced IDs. FIFO includes reservation-only IDs and those awaiting late-arriving bodies. */
	private final java.util.Map<Long, FootnoteEntry> bottomFootnotes = new java.util.HashMap<>();
	private record FootnoteReservation(double height, boolean oversized) { }
	/** Reservation eligibility per ID, independent of the leading pending-prefix count. */
	private final java.util.Map<Long, FootnoteReservation> footnotePlan = new java.util.HashMap<>();
	private boolean initialFootnotePagePending;

	private boolean hasFootnotePlan() {
		return this.isPageBandFootnoteArea() && this.pageGenerator.isFootnotePageProbeEnabled();
	}

	private FootnoteEntry bottomFootnote(final long id) {
		FootnoteEntry entry = this.bottomFootnotes.get(id);
		if (entry == null) {
			entry = new FootnoteEntry(id, null);
			this.bottomFootnotes.put(id, entry);
			this.pageFootnoteHost.pendingFootnotes.addLast(entry);
			// TwoPass body completion order differs from document order. Merge ID-only advance registrations into the same FIFO.
			final java.util.List<FootnoteEntry> sorted = new java.util.ArrayList<>(this.pageFootnoteHost.pendingFootnotes);
			sorted.sort(java.util.Comparator.comparingLong(value -> value.id));
			this.pageFootnoteHost.pendingFootnotes.clear();
			this.pageFootnoteHost.pendingFootnotes.addAll(sorted);
		}
		return entry;
	}

	private boolean isFootnoteProbe() {
		return this.pageGenerator instanceof net.zamasoft.foliojet.layout.MeasurePageGenerator measure
				&& measure.isFootnoteProbe();
	}

	/** Releases registrations and measured heights already placed and before B's replay watermark. */
	public void reclaimProbeFootnotes(final long fromId) {
		if (this.probeFootnoteAnchors == null) return;
		final java.util.Set<Long> pending = new java.util.HashSet<>();
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) pending.add(entry.id);
		// Continuing tables reuse calls in already placed headers. Retain registrations until they disappear
		// from the current tree, preventing re-registration of late-body numbers on the next finalized page.
		final java.util.Set<Long> retained = collectFootnoteCalls(this.pageBox);
		final var iterator = this.probeFootnoteAnchors.entrySet().iterator();
		while (iterator.hasNext()) {
			final var entry = iterator.next();
			if (entry.getValue() < fromId && !pending.contains(entry.getKey()) && !retained.contains(entry.getKey())) {
				this.registeredFootnotes.remove(entry.getKey());
				if (this.probeCallNumbers != null) this.probeCallNumbers.remove(entry.getKey());
				((net.zamasoft.foliojet.layout.MeasurePageGenerator) this.pageGenerator).forgetFootnote(entry.getKey());
				iterator.remove();
			}
		}
	}

	/** For B's long-document tests: counts after collecting late-arrival numbers and replayable registrations. */
	public int probeFootnoteLedgerSize() {
		return (this.probeCallNumbers == null ? 0 : this.probeCallNumbers.size())
				+ (this.probeFootnoteAnchors == null ? 0 : this.probeFootnoteAnchors.size());
	}

	private boolean warnedFootnoteAreaLimit;

	private net.zamasoft.foliojet.ua.FootnoteArea footnoteArea() {
		// Do not reserve document bands on mini-pages measuring headers, running elements, or partial ranges.
		if (this.pageGenerator instanceof net.zamasoft.foliojet.layout.MeasurePageGenerator measure
				&& !measure.isFootnoteProbe()) return net.zamasoft.foliojet.ua.FootnoteArea.DEFAULT;
		final net.zamasoft.foliojet.ua.FootnoteArea area = this.pageBox.getUserAgent().getUAContext().getFootnoteArea();
		// Slides grow along the block axis, so there a fixed height is a least height: the notes that do not fit stay on
		// their slide instead of making note-only slides (2026-10-23). A page band on vertical pages lies along the axis
		// that does not grow and keeps its height.
		if (this.autoPageBreaks || !area.isHeightFixed()
				|| (area.isPageBand() && this.pageBox.getBlockParams().flow.isVertical())) {
			return area;
		}
		return area.withMinHeight(Math.max(area.minHeight, area.height)).withHeight(null);
	}

	private double requestedFootnoteArea(final double maxArea) {
		final var area = this.footnoteArea();
		final double requested = Math.max(area.minHeight, area.height == null ? 0 : area.height);
		// Warn only in production (C). Trial layout (B) uses a separate RootBuilder and would warn twice per document.
		if (requested > maxArea && !this.warnedFootnoteAreaLimit && !this.isFootnoteProbe()) {
			this.warnedFootnoteAreaLimit = true;
			LOG.warning("footnote area limited to " + maxArea + "pt (requested " + requested + "pt)");
		}
		return Math.min(requested, maxArea);
	}

	private double blockFootnoteMaxArea() {
		if (!this.autoPageBreaks) {
			// Slides: every note stays with its call, and the page grows by them (growSlide, 2026-10-23).
			return Double.POSITIVE_INFINITY;
		}
		return Math.max(0, this.pageBox.getInnerPageExtent(this.pageBox.getBlockParams().flow) - MIN_PAGE_LIMIT);
	}

	/**
	 * Gap between body text and footnote area: 6 pt with the separator rule at its center, or what @footnote's
	 * margin-top and padding-top make it (2026-10-15).
	 */
	private double footnoteGap() {
		return this.footnoteArea().gap();
	}

	/**
	 * The part of the page's footnote reservation that belongs to calls not yet committed to a page (2026-10-08,
	 * {@code AutoBreakMode.footnoteSlack}). A note is reserved as soon as its call is laid out, which can shorten the page
	 * below content already on it; if the break then moves the call, the note goes with it. Fixed, minimum-height and
	 * page-band footnote areas reserve space of their own and are left out.
	 */
	private double uncommittedFootnoteReservation() {
		final double reservation = this.pageFootnoteHost.footnoteReservation;
		if (reservation <= 0 || this.footnoteArea().isHeightFixed() || this.footnoteArea().minHeight > 0
				|| this.isPageBandFootnoteArea()) {
			return 0;
		}
		double committed = 0;
		int i = 0;
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
			if (i++ >= this.pageFootnoteHost.footnoteReservedCount) {
				break;
			}
			if (entry.committed || entry.noteBox == null) {
				committed += (committed == 0 ? this.footnoteGap() : 0)
						+ (entry.noteBox == null ? 0 : this.footnoteExtent(entry.noteBox));
			}
		}
		return Math.max(0, reservation - committed);
	}

	/**
	 * Footnote extent in the page direction (axis-neutral). The larger of box geometry and
	 * measured drawing extent (same as the existing float occupied-page-extent rule).
	 */
	private double footnoteExtent(final net.zamasoft.foliojet.layout.box.IBox box) {
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.pageBox.getBlockParams().flow;
		return Math.max(box.getPageExtent(flow), box.paintedPageExtent(flow));
	}

	/**
	 * Whether placement reserves a band at a paper edge (top or bottom).
	 *
	 * <p>
	 * A band reduces the type area in the <b>line direction</b> (the paper's vertical direction for a vertical-writing
	 * page), so it works only on vertical-writing pages. On horizontal-writing pages, {@code bottom} is the same as
	 * block-end and passes through the existing path. There is no {@code top} path yet for horizontal-writing pages (a
	 * band at block-start), so it too falls back to block-end, with a single warning.
	 * </p>
	 */
	private boolean isPageBandFootnoteArea() {
		final net.zamasoft.foliojet.ua.FootnoteArea area = this.footnoteArea();
		if (!area.isPageBand()) {
			return false;
		}
		if (this.pageBox.getBlockParams().flow.isVertical()) {
			return true;
		}
		if (area.isHeadBand() && !this.warnedHeadBandHorizontal) {
			this.warnedHeadBandHorizontal = true;
			LOG.warning("@footnote { float: top } works on vertical pages only; falling back to block-end");
		}
		return false;
	}

	private boolean warnedHeadBandHorizontal;

	/**
	 * The footnote band's extent in the paper's vertical direction. Uses the TB axis, which returns physical height,
	 * to measure the block direction for horizontal-writing areas and the inline direction for vertical-writing areas.
	 * Separate from the measure for top/bottom floats.
	 */
	public static double footnoteBandExtent(final net.zamasoft.foliojet.layout.box.IBox box) {
		return Math.max(box.getPageExtent(WritingMode.TB), box.paintedPageExtent(WritingMode.TB));
	}

	/**
	 * Whether the bottom band itself also uses vertical writing (2026-09-11).
	 *
	 * <p>
	 * In a vertical-writing book, reserves a bottom band and flows notes into it **in vertical writing as well**. All
	 * axes swap relative to a horizontal band ({@code writing-mode: horizontal-tb}).
	 * </p>
	 *
	 * <table>
	 * <caption>Band axes</caption>
	 * <tr><th></th><th>Horizontal band</th><th>Vertical band</th></tr>
	 * <tr><td>Note line length</td><td>Paper inner width</td><td>Band height (descriptor)</td></tr>
	 * <tr><td>Note stacking direction</td><td>Paper vertical direction (top to bottom)</td><td>Paper horizontal
	 * direction (right to left)</td></tr>
	 * <tr><td>Band capacity</td><td>Band height</td><td>Paper inner width</td></tr>
	 * </table>
	 *
	 * <p>
	 * Line length comes from band height, so a vertical band requires an explicit {@code height} (otherwise, line
	 * length comes from the host or type area and notes overflow below the type area). Without it, fall back to the
	 * existing horizontal-band calculation and warn once.
	 * </p>
	 */
	private boolean isVerticalFootnoteBand() {
		if (!this.isPageBandFootnoteArea()) {
			return false;
		}
		final net.zamasoft.foliojet.ua.FootnoteArea area = this.footnoteArea();
		final WritingMode band = area.flow == null ? this.pageBox.getBlockParams().flow : area.flow;
		if (!band.isVertical()) {
			return false;
		}
		if (!area.isHeightFixed()) {
			if (!this.warnedVerticalBandHeight) {
				this.warnedVerticalBandHeight = true;
				LOG.warning("@footnote { float: bottom } with a vertical writing-mode needs an explicit height;"
						+ " the note line length is the band height");
			}
			return false;
		}
		return true;
	}

	private boolean warnedVerticalBandHeight;

	/**
	 * Extent occupied by notes within the band: paper vertical direction for horizontal bands, paper horizontal
	 * direction for vertical bands. Measures the note stacking direction, on the same axis as band capacity.
	 */
	private double footnoteBandCost(final net.zamasoft.foliojet.layout.box.IBox box) {
		if (!this.isVerticalFootnoteBand()) {
			return footnoteBandExtent(box);
		}
		final WritingMode pageFlow = this.pageBox.getBlockParams().flow;
		return Math.max(box.getPageExtent(pageFlow), box.paintedPageExtent(pageFlow));
	}

	/** Band capacity: band height for horizontal bands, paper inner width for vertical bands. */
	private double footnoteBandCapacity() {
		return this.isVerticalFootnoteBand()
				? this.pageBox.getInnerPageExtent(this.pageBox.getBlockParams().flow)
				: this.pageBandInset();
	}

	private static final double MAX_FOOT_AREA_RATIO = 0.6;

	/**
	 * B reserves only carry-over; C also includes measured IDs from the corresponding B report, reserving once. Fixed
	 * height reserves every page without B; min-height is the reservation floor. Unreserved notes or notes exceeding
	 * actual height keep the line length unchanged, finalize their calls, and move to the next band. Block-axis
	 * footnoteReservation stays 0, so top/bottom float capacity also stays unchanged.
	 */
	private void beginPage() {
		if (!this.isPageBandFootnoteArea()) {
			if (this.footnoteArea().isHeightFixed() || this.footnoteArea().minHeight > 0) {
				this.pageFootnoteHost.footnoteUsed = 0;
				this.pageFootnoteHost.footnoteReservation = this.requestedFootnoteArea(this.blockFootnoteMaxArea());
				if (this.footnoteArea().isHeightFixed()) this.reserveFixedFootnotes();
			}
			return;
		}
		final double innerWidth = this.pageBox.getInnerWidth();
		final double innerHeight = this.pageBox.getInnerHeight();
		if (this.pageGeneration == 1 && this.hasFootnotePlan()) {
			// Only initially, pass geometry first to start B and wait for C's first raw input before reserving.
			this.initialFootnotePagePending = true;
			this.pageGenerator.pageStarted(this.pageBox, innerWidth, innerHeight);
			return;
		}
		this.reserveBottomFootnotes();
		this.pageGenerator.pageStarted(this.pageBox, innerWidth, innerHeight);
	}

	public void startFootnoteInput() {
		if (!this.initialFootnotePagePending) return;
		this.initialFootnotePagePending = false;
		this.reserveBottomFootnotes();
	}

	private void reserveBottomFootnotes() {
		if (this.footnoteArea().isHeightFixed()) {
			final double maxArea = Math.max(0, this.pageBox.getInnerHeight()) * MAX_FOOT_AREA_RATIO;
			this.reservePageBand(this.requestedFootnoteArea(maxArea));
			this.reserveFixedFootnotes();
			return;
		}
		this.footnotePlan.clear();
		this.pageFootnoteHost.footnoteReservedCount = 0;
		final boolean planned = this.hasFootnotePlan();
		final double maxArea = Math.max(0, this.pageBox.getInnerLineExtent(this.pageBox.getBlockParams().flow))
				* MAX_FOOT_AREA_RATIO;
		double inset = 0;
		boolean blocked = false;
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
			if (entry.deferred && !entry.committed && !this.forceFootnoteAttach) {
				blocked = true;
				break;
			}
			final double height = entry.noteBox == null ? entry.measuredHeight : footnoteBandExtent(entry.noteBox);
			if (!Double.isFinite(height)) {
				blocked = true;
				break;
			}
			final double cost = (this.pageFootnoteHost.footnoteReservedCount == 0 ? this.footnoteGap() : 0) + height;
			if (inset + cost > maxArea) {
				// Oversized notes wait for call finalization; at the carry-over head, reserve up to the limit and allow overflow.
				if (this.pageFootnoteHost.footnoteReservedCount == 0 && (entry.committed || this.forceFootnoteAttach)) {
					inset = maxArea;
					this.pageFootnoteHost.footnoteReservedCount = 1;
					if (planned) this.footnotePlan.put(entry.id, new FootnoteReservation(height, true));
				}
				blocked = true;
				break;
			}
			inset += cost;
			++this.pageFootnoteHost.footnoteReservedCount;
			if (planned) this.footnotePlan.put(entry.id, new FootnoteReservation(height, false));
		}
		final double minimum = this.requestedFootnoteArea(maxArea);
		if (planned) {
			final var report = this.pageGenerator.getFootnotePageProbeReport(this.pageGeneration);
			// Fix using only carry-over both before finalization and after B ends normally. Late reports do not update H.
			final boolean finished = this.pageGenerator.isFootnotePageProbeFinished();
			final boolean usable = report != null && report.generation() == this.pageGeneration && report.emitted()
					&& java.util.Objects.equals(report.pageName(), this.pageGenerator.getPageName())
					&& report.flow() == this.pageBox.getBlockParams().flow
					&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(report.innerWidth(), this.pageBox.getInnerWidth()) == 0
					&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(report.innerHeight(), this.pageBox.getInnerHeight()) == 0;
			if (!blocked && usable) {
				for (final long id : new java.util.TreeSet<>(report.callIds())) {
					if (this.registeredFootnotes.contains(id) || this.bottomFootnotes.containsKey(id)
							|| this.footnotePlan.containsKey(id)) continue;
					final Double height = report.measuredHeights().get(id);
					if (height == null || report.unmeasuredIds().contains(id) || !Double.isFinite(height) || height < 0) continue;
					final double cost = (this.footnotePlan.isEmpty() ? this.footnoteGap() : 0) + height;
					if (inset + cost > maxArea) break;
					inset += cost;
					this.bottomFootnote(id).measuredHeight = height;
					this.footnotePlan.put(id, new FootnoteReservation(height, false));
				}
			}
			if (minimum > 0) inset = Math.max(minimum, inset);
			this.updateFootnotePrefix();
			final var observer = footnotePlanObserver;
			if (observer != null) observer.accept(new FootnotePlanSnapshot(this.pageGeneration, report != null, usable, finished,
					inset, java.util.Set.copyOf(this.footnotePlan.keySet())));
		}
		this.reservePageBand(minimum > 0 ? Math.max(minimum, inset) : inset);
	}

	/**
	 * Reserves a band at a paper edge. Bottom bands only reduce type-area height; top bands also lower the body
	 * content origin by the band extent ({@code PageBox.reserveHeadArea}).
	 */
	private void reservePageBand(final double inset) {
		if (this.footnoteArea().isHeadBand()) {
			this.pageBox.reserveHeadArea(inset);
		} else {
			this.pageBox.reserveFootArea(inset);
		}
	}

	/** Band reservation extent, abstracting whether the space is taken at the top or bottom. */
	private double pageBandInset() {
		return this.footnoteArea().isHeadBand() ? this.pageBox.getHeadInset() : this.pageBox.getFootInset();
	}

	/** Keeps the fixed band size and grants reservation eligibility only to completed notes, in FIFO order. */
	private void reserveFixedFootnotes() {
		this.footnotePlan.clear();
		this.pageFootnoteHost.footnoteReservedCount = 0;
		// Notes in a vertical band stack horizontally across the paper; use that axis for capacity and measurement.
		// The gap from body text lies in the paper's vertical direction; do not subtract it from horizontal capacity.
		final boolean verticalBand = this.isVerticalFootnoteBand();
		final double capacity = this.isPageBandFootnoteArea() ? this.footnoteBandCapacity() : this.pageFootnoteHost.footnoteReservation;
		double used = 0;
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
			if (entry.noteBox == null || (entry.deferred && !entry.committed && !this.forceFootnoteAttach)) break;
			final double extent = this.isPageBandFootnoteArea() ? this.footnoteBandCost(entry.noteBox) : this.footnoteExtent(entry.noteBox);
			final double cost = (!verticalBand && this.pageFootnoteHost.footnoteReservedCount == 0 ? this.footnoteGap() : 0) + extent;
			if (used + cost > capacity) {
				// For notes that cannot fit even alone, finalize the call first, then allow overflow on the next page.
				if (this.pageFootnoteHost.footnoteReservedCount == 0 && (entry.committed || this.forceFootnoteAttach)) {
					this.footnotePlan.put(entry.id, new FootnoteReservation(extent, true));
					this.pageFootnoteHost.footnoteReservedCount = 1;
					if (!this.warnedOversizedFootnote) {
						this.warnedOversizedFootnote = true;
						LOG.warning("footnote larger than the fixed band; placing it anyway: " + extent + "pt");
					}
				}
				break;
			}
			used += cost;
			this.footnotePlan.put(entry.id, new FootnoteReservation(extent, false));
			++this.pageFootnoteHost.footnoteReservedCount;
		}
	}

	/** Passes tests only the plan fixed at the start, never a mutable ledger or page tree. */
	public record FootnotePlanSnapshot(long generation, boolean reported, boolean usable, boolean inputFinished,
			double inset, java.util.Set<Long> reservedIds) { }
	static volatile java.util.function.Consumer<FootnotePlanSnapshot> footnotePlanObserver;

	private void updateFootnotePrefix() {
		this.pageFootnoteHost.footnoteReservedCount = 0;
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
			if (entry.noteBox == null || !this.footnotePlan.containsKey(entry.id)) break;
			++this.pageFootnoteHost.footnoteReservedCount;
		}
	}

	/**
	 * Adds a completed footnote body to the ledger (from the FLOAT branch of {@code DocumentBuilder.endBox}).
	 * Reservations grow only as far as the current page's capacity permits, reducing body capacity ({@link
	 * #getPageLimit()}) so subsequent overflow checks and page breaks use the new capacity. Excess is not reserved and
	 * moves to the next page.
	 */
	public void addFootnote(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox noteBox) {
		this.addFootnote(noteBox, this, footnoteColumnOwner(this));
	}

	public void addFootnote(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox noteBox,
			final net.zamasoft.foliojet.layout.builder.LayoutStack parent,
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox owner) {
		if (!this.registeredFootnotes.add(noteBox.getParams().footnoteId)) {
			// The same note arrived twice (from both two-pass recording and source replay).
			// Keep only one ledger entry.
			return;
		}
		if (this.isFootnoteProbe()) {
			if (this.probeFootnoteAnchors == null) this.probeFootnoteAnchors = new java.util.HashMap<>();
			this.probeFootnoteAnchors.put(noteBox.getParams().footnoteId, noteBox.getSourceAnchor());
		}
		if (this.footnoteArea().isHeightFixed()) {
			// Retain the call-page number even if the call crossed a page break before its body.
			this.bottomFootnote(noteBox.getParams().footnoteId).noteBox = noteBox;
			this.reserveFixedFootnotes();
			return;
		}
		if (this.isPageBandFootnoteArea()) {
			final double noteExtent = this.footnoteBandExtent(noteBox);
			final double maxArea = Math.max(0, this.pageBox.getInnerHeight() + this.pageBandInset())
					* MAX_FOOT_AREA_RATIO;
			if (this.footnoteGap() + noteExtent > maxArea && !this.warnedOversizedFootnote) {
				this.warnedOversizedFootnote = true;
				LOG.warning("footnote larger than the bottom band; placing it anyway: " + noteExtent
						+ "pt (max footnote area " + maxArea + "pt)");
			}
			if (this.hasFootnotePlan()) {
				final FootnoteEntry entry = this.bottomFootnote(noteBox.getParams().footnoteId);
				entry.noteBox = noteBox;
				entry.measuredHeight = noteExtent;
				final FootnoteReservation reservation = this.footnotePlan.get(entry.id);
				if (reservation != null && !reservation.oversized() && net.zamasoft.foliojet.layout.util.LayoutUtils.compare(noteExtent, reservation.height()) > 0) {
					// Do not change H. Actual-height overflow only removes reservation eligibility; the note is carried over.
					this.footnotePlan.remove(entry.id);
				}
				this.updateFootnotePrefix();
				return;
			}
			final FootnoteEntry entry = new FootnoteEntry(noteBox.getParams().footnoteId, noteBox);
			if (this.probeCallNumbers != null) {
				final Integer number = this.probeCallNumbers.remove(entry.id);
				if (number != null) {
					entry.committed = true;
					entry.assignedNumber = number;
				}
			}
			this.pageFootnoteHost.pendingFootnotes.addLast(entry);
			return;
		}
		if (this.columnFootnoteHost == null) this.flushColumnFootnoteCarry();
		final FootnoteHost host = this.selectFootnoteHost(parent, owner);
		final double noteExtent = this.footnoteExtent(noteBox);
		final double maxArea = host.capacityBase.getAsDouble() - MIN_PAGE_LIMIT;
		if (this.footnoteGap() + noteExtent > maxArea && !this.warnedOversizedFootnote) {
			// A footnote that cannot fit even in an empty page's maximum footnote area
			// (one note occupying over 90% of the type area). **Do not fail conversion**:
			// ARCHITECTURE.md §5.13 (2026-07-26/27) states that conversion failure
			// is always an engine defect, and excluding documents with broken layout
			// does not apply to conversion failures. Place with overflow and warn
			// (2026-08-02; previously threw FootnoteOverflowException).
			this.warnedOversizedFootnote = true;
			LOG.warning("footnote larger than the page area; placing it anyway: " + noteExtent
					+ "pt (max footnote area " + maxArea + "pt)");
		}
		final FootnoteEntry entry = new FootnoteEntry(noteBox.getParams().footnoteId, noteBox);
		host.pendingFootnotes.addLast(entry);
		this.traceFootnote("arrival", entry, 0, java.util.Set.of());
		if (host == this.pageFootnoteHost) {
			this.reserveFootnotes();
		} else {
			this.columnPageEntries.put(entry.id, entry);
			this.reserveColumnFootnotes(host);
		}
	}

	/**
	 * Extends reservations through the leading pending prefix that fits the current page's maximum footnote area
	 * (FIFO; never skip entries). New reservations use only space after the end of placed atomic floats; existing
	 * reservations never shrink later (2026-09-04).
	 */
	private void reserveFootnotes() {
		if (this.footnoteArea().isHeightFixed()) {
			this.reserveFixedFootnotes();
			return;
		}
		if (this.isPageBandFootnoteArea()) {
			// The bottom band is fixed in beginPage. Do not reserve notes arriving midway through a page.
			return;
		}
		if (this.footnoteArea().minHeight > 0) {
			this.reserveMinimumFootnotes();
			return;
		}
		final double previousReservation = this.pageFootnoteHost.footnoteReservation;
		// Slides keep every note with its call; the page grows by them (growSlide, 2026-10-23).
		final double maxArea = !this.autoPageBreaks ? Double.POSITIVE_INFINITY
				: this.pageFootnoteHost.capacityBase.getAsDouble() - Math.max(MIN_PAGE_LIMIT, this.atomicFloatFloor);
		int i = 0;
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
			if (i >= this.pageFootnoteHost.footnoteReservedCount) {
				if (entry.holdReservationUntil >= this.pageGeneration) break;
				if (entry.deferred && !entry.committed && !this.forceFootnoteAttach) {
					// Note awaiting its call with its reservation removed (FIFO makes later notes wait too).
					this.traceFootnote("reserve-stop-deferred", entry, 0, java.util.Set.of());
					break;
				}
				final double cost = (this.pageFootnoteHost.footnoteReservation == 0 ? this.footnoteGap() : 0)
						+ this.footnoteExtent(entry.noteBox);
				if (this.pageFootnoteHost.footnoteReservation + cost > maxArea) {
					// For a footnote that cannot fit even alone on its call page, do not
					// reserve the maximum extent there. That would shrink body capacity to MIN_PAGE_LIMIT
					// and repeatedly send pre-call content (especially empty multi-column frames)
					// forward unchanged across hundreds of pages (seed 7676). First finalize the call
					// on the current page and mark committed, then place the note with overflow
					// on the next note-only page. Already carried-in notes always reserve via the existing path below.
					if (this.pageFootnoteHost.footnoteReservedCount == 0 && i == 0 && !entry.committed
							&& !this.forceFootnoteAttach) {
						this.traceFootnote("reserve-stop-capacity", entry, 0, java.util.Set.of());
						break;
					}
					// **Always reserve at least the first entry** (2026-08-02).
					// A footnote larger than the type area never fits, however many pages it is sent forward,
					// so giving up here prevents progress and fails conversion (violating §5.13).
					// Cap the reservation at the type area limit and place the actual note with overflow.
					if (this.pageFootnoteHost.footnoteReservedCount == 0 && i == 0) {
						final double before = this.pageFootnoteHost.footnoteReservation;
						this.pageFootnoteHost.footnoteReservation = maxArea;
						this.pageFootnoteHost.footnoteReservedCount = 1;
						this.traceFootnote("reserve-oversized", entry, this.pageFootnoteHost.footnoteReservation - before, java.util.Set.of());
					}
					// Send the excess forward in FIFO order (re-reserve on the next page).
					this.traceFootnote("reserve-stop-capacity", entry, 0, java.util.Set.of());
					break;
				}
				this.pageFootnoteHost.footnoteReservation += cost;
				++this.pageFootnoteHost.footnoteReservedCount;
				this.traceFootnote("reserve", entry, cost, java.util.Set.of());
			}
			++i;
		}
		if (this.pageFootnoteHost.footnoteReservation != previousReservation) {
			this.footnoteReservationChangedAfterBottomRegistration();
		}
	}

	/** Uses the minimum reservation first, extending to the existing capacity only when needed. */
	private void reserveMinimumFootnotes() {
		final double previousReservation = this.pageFootnoteHost.footnoteReservation;
		final double maxArea = Math.max(0, this.blockFootnoteMaxArea()
				- Math.max(0, this.atomicFloatFloor - MIN_PAGE_LIMIT));
		int i = 0;
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
			if (i++ < this.pageFootnoteHost.footnoteReservedCount) continue;
			if (entry.holdReservationUntil >= this.pageGeneration) break;
			if (entry.deferred && !entry.committed && !this.forceFootnoteAttach) {
				this.traceFootnote("reserve-stop-deferred", entry, 0, java.util.Set.of());
				break;
			}
			final double before = this.pageFootnoteHost.footnoteReservation;
			final double cost = (this.pageFootnoteHost.footnoteReservedCount == 0 ? this.footnoteGap() : 0) + this.footnoteExtent(entry.noteBox);
			if (this.pageFootnoteHost.footnoteUsed + cost > maxArea) {
				if (this.pageFootnoteHost.footnoteReservedCount == 0 && (entry.committed || this.forceFootnoteAttach)) {
					this.pageFootnoteHost.footnoteReservation = Math.max(this.pageFootnoteHost.footnoteReservation, maxArea);
					this.pageFootnoteHost.footnoteUsed = maxArea;
					this.pageFootnoteHost.footnoteReservedCount = 1;
					this.traceFootnote("reserve-oversized", entry, this.pageFootnoteHost.footnoteReservation - before, java.util.Set.of());
				}
				this.traceFootnote("reserve-stop-capacity", entry, 0, java.util.Set.of());
				break;
			}
			this.pageFootnoteHost.footnoteUsed += cost;
			this.pageFootnoteHost.footnoteReservation = Math.max(this.pageFootnoteHost.footnoteReservation, this.pageFootnoteHost.footnoteUsed);
			++this.pageFootnoteHost.footnoteReservedCount;
			this.traceFootnote("reserve", entry, this.pageFootnoteHost.footnoteReservation - before, java.util.Set.of());
		}
		if (this.pageFootnoteHost.footnoteReservation != previousReservation) this.footnoteReservationChangedAfterBottomRegistration();
	}

	/**
	 * A relative offset or a translation is applied when the box is drawn, on each page the box is broken over. What it moves past the
	 * edge of the page was lost (2026-12-25, measured round 117 of COPPER 4: onamae.com's main column, raised over the
	 * header by {@code position: relative; top: -80px; margin-bottom: -80px}, lost 80px of its text at the head of each
	 * page after the first). Chrome breaks the box where it is seen. Here the rest of a raised box starts lower by what
	 * is raised past the page's start, and a lowered box ends its page earlier by the offset
	 * ({@link #getPageLimit}). An offset of half a page or more is left alone, so that each page takes content.
	 */
	@Override
	protected double spaceForRaisedContinuation(final double drawnShift) {
		final double space = -(this.pageAxis + drawnShift);
		return drawnShift < 0 && space > 0 && space < super.getPageLimit() / 2 ? space : 0;
	}

	@Override
	public double getPageLimit() {
		final double pageLimit = this.getPageOwnerLimit() - this.loweredBy();
		return this.columnFootnoteHost == null || this.columnFootnoteHost.footnoteReservation == 0 ? pageLimit
				: pageLimit - this.columnFootnoteHost.footnoteReservation;
	}

	/** How far relative offsets and translations lower the content being laid out ({@link #spaceForRaisedContinuation}), or 0. */
	private double loweredBy() {
		final Flow flow = this.getFlow();
		return flow != null && flow.drawnShift > 0 && flow.drawnShift < super.getPageLimit() / 2
				? flow.drawnShift
				: 0;
	}

	/**
	 * Includes only page-owned reservations. Bottom one-dimensional reservation, lower bounds, and operation order
	 * remain unchanged.
	 *
	 * <p>
	 * Reserve bottom floats one-dimensionally inside multi-column layout (2026-10-05, reported in a book layout). This cuts
	 * column fragments before the placement area, preventing column rules and equalized heights from extending over
	 * figures. Lines already avoided the area with two-dimensional exclusion, but fragments extended to the page
	 * bottom (the band for unsplittable floats is also unused in multi-column layout; {@link
	 * #hasTwoDimensionalBottomFloatLimit}).
	 * </p>
	 */
	@Override
	public double getPageOwnerLimit() {
		final double base = super.getPageLimit();
		final double reserved = this.pageOwnedReservation();
		if (reserved == 0) {
			return base;
		}
		return Math.max(MIN_PAGE_LIMIT, base - reserved);
	}

	/** The bands reserved at the page's end that body text does not enter ({@link #getPageOwnerLimit}). */
	private double pageOwnedReservation() {
		// Scan multi-column layout only on pages with reserved bottom floats (avoid tracing deeply nested stacks every time).
		return this.pageFootnoteHost.footnoteReservation + (this.bottomFloatReservation != 0
				&& (this.bottomFloatOneDimensionalFallback || this.getMulticolumnBox() != null)
						? this.bottomFloatReservation
						: 0);
	}

	@Override
	protected double getUnsplittableFloatPageLimit() {
		final double pageLimit = this.getPageLimit();
		if (!this.hasTwoDimensionalBottomFloatLimit()) {
			return pageLimit;
		}
		// Two-dimensional bottom floats do not reduce body capacity, but atomic floats cannot split midway.
		// If they enter the reserved band at all, use the first bottom float's actual placement start as the end.
		return Math.min(pageLimit, this.firstReservedBottomPlacedStart());
	}

	/** True when the 2-D bottom band serves as the effective end for unsplittable floats. */
	final boolean hasTwoDimensionalBottomFloatLimit() {
		return !this.bottomFloatOneDimensionalFallback && this.bottomFloatReservedCount > 0
				&& this.getMulticolumnBox() == null && this.hasRootWritingModePath();
	}

	// ------------------------------------------------------------------
	// Page floats (float: top / float: bottom, 2026-08-02; priority 1 in PLAN §2).
	// Move figures and tables to page edges in book typesetting. Reuse the footnote
	// reservation and settlement mechanism unchanged.

	/**
	 * Queue for placement at the top. If the page has no body text or placed objects yet, place immediately in the
	 * current PageBox; otherwise, place at <b>the start of the next page</b> (2026-09-04). Do not rebuild already
	 * laid-out content on the current page.
	 */
	private final java.util.ArrayDeque<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> pendingTopFloats =
			new java.util.ArrayDeque<>();

	/** Queue for placement at the type area bottom (above footnotes, if any). */
	private final java.util.ArrayDeque<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> pendingBottomFloats =
			new java.util.ArrayDeque<>();

	/** Extent reserved for bottom floats on the current page. */
	private double bottomFloatReservation = 0;

	/** Number of bottom floats reserved on the current page (FIFO prefix length). */
	private int bottomFloatReservedCount = 0;

	/**
	 * True when bottom floats on this page use the existing one-dimensional reservation.
	 *
	 * <p>
	 * Bottom floats are actually placed at page block-end, so overlap with already placed lines cannot be resolved
	 * retroactively only when the current position at registration has passed the first bottom float's actual
	 * placement start, {@code placedStart}. Only then revert the rest of this page to shrinking {@link
	 * #getPageLimit()}. If the current position is at or before {@code placedStart}, use two-dimensional exclusion
	 * even with existing body text. If footnote reservations grow after two-dimensional registration, apply the same
	 * check to the new, shifted {@code placedStart}. Reset on the next PageBox; carried-in bottom floats register
	 * two-dimensionally before body text. At page start there is no placed range yet, so exclude the whole area
	 * two-dimensionally even when an oversized bottom float's {@code placedStart} is negative.
	 * </p>
	 */
	private boolean bottomFloatOneDimensionalFallback = false;

	/**
	 * True once a bottom float has been sent to the next page from this page (2026-10-04).
	 * FIFO means later bottom floats also receive no reservation on this page.
	 */
	private boolean bottomFloatsDeferredOnPage = false;

	// ------------------------------------------------------------------
	// JLREQ 4.2.7 parallel notes (sidenotes in horizontal writing; headnotes/footnotes in vertical writing).
	// Standard CSS has no corresponding declaration, so float:-cssj-note-start/end places them outside
	// the type area in the logical line direction. The author reserves body space with @page margin.

	/** Default gap between the type area and parallel notes. */
	private static final double PAGE_MARGIN_NOTE_GAP = 6.0;

	/** Page-axis position for the next note in each note area on this page. */
	private double pageMarginNoteStartCursor = 0, pageMarginNoteEndCursor = 0;

	/** Depth of body binding before deferred placement of a row subgrid. */
	private int rowSubgridBindDepth = 0;

	void beginRowSubgridBind() {
		++this.rowSubgridBindDepth;
	}

	void endRowSubgridBind() {
		if (this.rowSubgridBindDepth <= 0) {
			throw new IllegalStateException("row subgrid bind scopeの不整合");
		}
		--this.rowSubgridBindDepth;
	}

	private void resetPageMarginNoteCursors() {
		this.pageMarginNoteStartCursor = 0;
		this.pageMarginNoteEndCursor = 0;
	}

	/**
	 * Places parallel notes outside the type area near the current body position. Notes on the same side follow FIFO
	 * without overlap; shift them upward to keep them on the same page if they fit at the page end.
	 */
	public void addPageMarginNote(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox noteBox,
			final boolean start) {
		// Placed on this page, as a page float (addPageFloat)
		this.notePlaced();
		if (this.rowSubgridBindDepth > 0) {
			final String detailKey = "2823.subgrid-rows-margin-note";
			final net.zamasoft.foliojet.ua.UserAgent ua = this.pageGenerator.getUserAgent();
			if (ua.getUAContext().getReportedIneffectiveCombinationDetails().add(detailKey)) {
				ua.message(net.zamasoft.foliojet.message.MessageCodes.WARN_INEFFECTIVE_CSS_COMBINATION,
						"float", net.zamasoft.foliojet.message.MessageCodeUtils.detail(detailKey));
			}
		}
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.pageBox.getBlockParams().flow;
		final double pageLimit = super.getPageLimit();
		final double extent = this.footnoteExtent(noteBox);
		final double cursor = start ? this.pageMarginNoteStartCursor : this.pageMarginNoteEndCursor;
		// Slides: the page grows to hold the note beside its call (growSlide).
		double pageAxis = Math.max(cursor,
				Math.max(0, this.autoPageBreaks ? Math.min(this.pageAxis, pageLimit) : this.pageAxis));
		if (this.autoPageBreaks && extent <= pageLimit && pageAxis + extent > pageLimit) {
			// Move back inside the page without straying farther than necessary from the corresponding body position.
			pageAxis = Math.max(cursor, pageLimit - extent);
		}
		final double lineAxis = start
				? -PAGE_MARGIN_NOTE_GAP - noteBox.getLineExtent(flow)
				: this.pageBox.getLineSize() + PAGE_MARGIN_NOTE_GAP;
		this.pageBox.getContainer().addFloating(noteBox, lineAxis, pageAxis);
		final double next = pageAxis + extent + PAGE_MARGIN_NOTE_GAP;
		if (start) {
			this.pageMarginNoteStartCursor = next;
		} else {
			this.pageMarginNoteEndCursor = next;
		}
	}

	/**
	 * Adds a page float to the ledger (from the end of FLOAT in {@code DocumentBuilder}).
	 */
	public void addPageFloat(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox,
			final boolean top) {
		// A page float counts as placed, as a float through addBound does: a figure before the first section's
		// break-before keeps its page (2026-10-24)
		this.notePlaced();
		if (top) {
			// TwoPass/continuation replay passes here again. Do not enqueue the same box twice
			// if it is pending or already placed on this page.
			final Long placedGeneration = this.placedTopFloatGenerations.get(floatBox);
			if (this.pendingTopFloatGenerations.containsKey(floatBox)
					|| (placedGeneration != null && placedGeneration.longValue() == this.pageGeneration)) {
				return;
			}
			final boolean placeOnCurrentPage = this.isCurrentPageEmptyForTopFloat();
			this.pendingTopFloats.addLast(floatBox);
			this.pendingTopFloatGenerations.put(floatBox, this.pageGeneration);
			if (placeOnCurrentPage) {
				// Beside bottom floats already on the page (they came first) only where it fits (2026-10-18)
				// Slides take every top float: the page grows to hold them (growSlide, 2026-10-23).
				this.placeTopPageFloats(this.planTopFloats(this.pendingTopFloats, this.topPageFloatStackEnd,
						!this.autoPageBreaks ? Double.POSITIVE_INFINITY
								: super.getPageLimit() - this.pageFootnoteHost.footnoteReservation - this.bottomFloatReservation,
						this.bottomFloatReservedCount == 0));
				// The page is still empty, so start its body below a full-width figure here too (a table written right
				// after a figure that opens the page overlapped it). Only in the page's own coordinates: columns and
				// other writing modes on the path keep the exclusion.
				final double bodyStart = this.fullWidthTopFloatEnd();
				if (bodyStart > this.topFloatBodyStart && this.hasRootWritingModePath() && this.findColumnBreak() == null) {
					this.topFloatBodyStart = bodyStart;
					this.pageAxis = bodyStart;
					this.poLastMargin = this.neLastMargin = 0;
				}
			} else {
				this.pendingCurrentTopFloats.add(new CurrentTopFloat(floatBox, this.pageGeneration));
				this.tryTranslateForTopFloats();
			}
		} else {
			final Long placedGeneration = this.placedBottomFloatGenerations.get(floatBox);
			if (this.pendingBottomFloatGenerations.containsKey(floatBox)
					|| (placedGeneration != null && placedGeneration.longValue() == this.pageGeneration)) {
				return;
			}
			this.pendingBottomFloats.addLast(floatBox);
			this.pendingBottomFloatGenerations.put(floatBox, this.pageGeneration);
			final int reservedBefore = this.bottomFloatReservedCount;
			final double reservationBefore = this.bottomFloatReservation;
			this.reserveBottomFloats();
			// Not on slides: their band moves to the end of the content when the page grows (growSlide).
			if (this.autoPageBreaks && this.bottomFloatReservedCount > reservedBefore
					&& (this.currentPositionPastFirstReservedBottom() || this.earlierColumnPastFirstReservedBottom())) {
				// Body text has already reached the placement band. Reserving here would shrink the remaining page
				// one-dimensionally, pushing body text below the placement area (including lines before the anchor)
				// onto the next page and leaving only the float at the bottom of the page before its anchor
				// (in a book layout, an illustration appeared on the page before its section heading).
				// Do not reserve on this page; send it to the next page's bottom (carry-in reserves before body text).
				// When registered in a later column, earlier columns' lines are already laid out (in the same book's
				// two-column layout, an illustration overlapped the bottom few lines of the left column).
				this.bottomFloatReservedCount = reservedBefore;
				this.bottomFloatReservation = reservationBefore;
				this.bottomFloatsDeferredOnPage = true;
				this.rebuildBottomPageFloatExclusions();
			}
			this.updateBottomFloatFallbackForCurrentPosition();
		}
	}

	/** Whether page floats remain unplaced in the type area (condition driving finish()). */
	private boolean hasPendingPageFloats() {
		return !this.pendingTopFloats.isEmpty() || !this.pendingBottomFloats.isEmpty();
	}

	/** Whether a top float registered on this page is still eligible for placement at its top. */
	public final boolean hasCurrentTopFloats() {
		for (final CurrentTopFloat entry : this.pendingCurrentTopFloats) {
			if (entry.generation() == this.pageGeneration) {
				return true;
			}
		}
		return false;
	}

	/**
	 * At flow-block end, after child scopes and break-prohibition depth unwind, attempts translation to the current
	 * page top before interflow overflow checks.
	 */
	@Override
	protected void afterFlowBlockClosed(final Flow closed) {
		this.noteOverflowPastBox(closed);
		this.tryTranslateForTopFloats();
	}

	/**
	 * Raises {@link #overflowFloor} to where the content of the block just closed paints, when that runs past the block's
	 * content box ({@link net.zamasoft.foliojet.layout.box.content.Container#paintedPageEnd}, which also reaches into the
	 * items of a flex or grid container laid out by their own builders). Measured only where content can run past: a box
	 * whose content is larger than its size, and flex and grid containers. Skipped where the position is not final or the
	 * overflow is not painted: inside an open flex or grid container (a restyle stacks its items before it puts them
	 * back), in a box that clips its overflow or inside one, in columns, and off the root writing mode. A container with
	 * absolutely positioned children answers its own size (paintedPageEnd), and its overflow is not seen. The painted
	 * extent of a framed descendant includes its end margin, so such a margin running past the box can keep out a float
	 * that would fit: it goes to the next page, and nothing is lost.
	 */
	private void noteOverflowPastBox(final Flow closed) {
		if (!(closed.box instanceof FlowBlockBox box) || box.getColumnCount() > 1) {
			return;
		}
		final WritingMode flow = box.getBlockParams().flow;
		if (flow != this.pageBox.getBlockParams().flow || box.getBlockParams().clipsOverflowPaint()) {
			return;
		}
		final double inner = box.getInnerPageExtent(flow);
		if (!isFlexOrGrid(box)
				&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(box.getContentSize(), inner) <= 0) {
			return;
		}
		// The walks over the open flows only for a box whose content can run past it: every block closes here.
		if (this.getMulticolumnBox() != null || !this.hasRootWritingModePath()) {
			return;
		}
		for (int i = 0; i < this.getFlowCount(); ++i) {
			final var open = this.getFlow(i).box;
			if (open.getBlockParams().clipsOverflowPaint() || isFlexOrGrid(open)) {
				return;
			}
		}
		final double content = box.getContainer().paintedPageEnd();
		if (net.zamasoft.foliojet.layout.util.LayoutUtils.compare(content, inner) <= 0) {
			return;
		}
		// The flow's page axis is the box's inner edge, where its content starts.
		this.overflowFloor = Math.max(this.overflowFloor, closed.pageAxis + content);
	}

	/**
	 * The items of a flex or grid resumed on a page are stacked again with the breaks off (2026-11-01): a line goes by the
	 * line size of its block alone, as in a table cell. Once a break during the resume drops the barrier (a table in an
	 * item, {@code breakDepth} is -1 again), what follows is laid out with the breaks on, and goes the usual way.
	 */
	@Override
	boolean restylesRowSplitItem() {
		if (!this.isRestyling() || this.breakDepth == -1) {
			return false;
		}
		for (int i = this.getFlowCount() - 2; i >= 0; --i) {
			if (this.getFlow(i).box instanceof net.zamasoft.foliojet.layout.box.RowSplitBox rowSplit
					&& rowSplit.hasRowSplitLines()) {
				return true;
			}
		}
		return false;
	}

	private static boolean isFlexOrGrid(final net.zamasoft.foliojet.layout.box.IBox box) {
		return box instanceof net.zamasoft.foliojet.layout.box.impl.FlexBox
				|| box instanceof net.zamasoft.foliojet.layout.box.impl.GridBox;
	}

	/**
	 * Places full-line-width top floats registered on this page at its top, as far as they fit together with placed
	 * content. Completes all checks before mutation; if conditions fail, carries the queue unchanged to the next page.
	 */
	public final void tryTranslateForTopFloats() {
		if (!this.hasCurrentTopFloats() || !this.canTranslateNow()) {
			return;
		}

		final double used = this.currentTranslateUsedPageEnd();
		final double limit = this.getUnsplittableFloatPageLimit();
		final double maxArea = !this.autoPageBreaks ? Double.POSITIVE_INFINITY : limit - (used - this.topPageFloatStackEnd);
		final TopFloatPlan plan = this.planTopFloats(this.pendingTopFloats, this.topPageFloatStackEnd,
				maxArea, false);
		if (plan.boxes.isEmpty()) {
			this.logTranslateSkip("capacity: used=" + used + " limit=" + limit);
			return;
		}
		if (!this.hasFullWidthTopFloatPlan(plan)) {
			return;
		}
		this.translateForTopFloats(plan);
	}

	/** Determines, without mutation, whether Root is at a quiescent point where translation is safe. */
	private boolean canTranslateNow() {
		if (this.textBuilder != null) {
			return this.logTranslateSkip("text builder is open");
		}
		if (this.mode == MODE_NO_BREAK || this.breakDepth != -1) {
			return this.logTranslateSkip("no-break scope: mode=" + this.mode + " breakDepth=" + this.breakDepth);
		}
		if (this.breakAfter != null) {
			// The preceding block's page-break-after is pending: this float belongs to the next page.
			return this.logTranslateSkip("forced break pending: " + this.breakAfter);
		}
		if (this.isRestyling()) {
			return this.logTranslateSkip("restyling");
		}
		if (!this.sessions.isEmpty()) {
			return this.logTranslateSkip("resume session");
		}
		if (!this.resumeScopes.isEmpty()) {
			return this.logTranslateSkip("resume scope");
		}
		if (this.rowSubgridBindDepth != 0) {
			return this.logTranslateSkip("row subgrid bind");
		}
		if (this.translateBlockDepth != 0) {
			return this.logTranslateSkip("child builder/replay scope depth=" + this.translateBlockDepth);
		}
		if (this.findColumnBreak() != null) {
			return this.logTranslateSkip("column break path");
		}
		if (this.getMulticolumnBox() != null) {
			return this.logTranslateSkip("multicolumn flow");
		}
		if (!this.hasRootWritingModePath()) {
			return this.logTranslateSkip("mixed writing-mode path");
		}
		if (this.pageFinished) {
			return this.logTranslateSkip("page already finished");
		}
		return true;
	}

	/** Logs the fallback reason at FINE and returns false for direct use in a condition. */
	private boolean logTranslateSkip(final String reason) {
		if (LOG.isLoggable(Level.FINE)) {
			LOG.fine("top float translate skipped: " + reason);
		}
		return false;
	}

	/**
	 * Page-axis end that must be occupied after adding top floats. Includes end frames of open flows,
	 * ordinary/independent-BFC floats, unsplittable floats, and placed parallel notes.
	 */
	private double currentTranslateUsedPageEnd() {
		final double normalEnd = this.pageAxis - (this.poLastMargin + this.neLastMargin);
		double used = Math.max(normalEnd, this.maxActiveFloatingPageEnd());
		if (this.atomicFloatFloor > 0) {
			used = Math.max(used, this.atomicFloatFloor);
		}
		used = Math.max(used, this.overflowFloor);
		final net.zamasoft.foliojet.layout.box.content.FlowContainer pageContainer =
				(net.zamasoft.foliojet.layout.box.content.FlowContainer) this.pageBox.getContainer();
		used = Math.max(used,
				pageContainer.maxPageMarginNotePageEnd(this.pageBox.getBlockParams().flow));
		if (this.hasOpenFlow()) {
			used = Math.max(used, normalEnd + this.lastFrame(this.getFlow(), 1));
		}
		return used;
	}

	/**
	 * True if already placed top floats all span the full line width and have no shape.
	 *
	 * <p>
	 * New top floats may have any width: translation shifts existing content by the figure's block size, so narrow
	 * figures occupy a band with no text wrapping beside them (css-page-floats §3: content flows toward block-end).
	 * This is an intentional approximation distinct from two-dimensional exclusion at page start. Most real cases,
	 * such as vertical-writing photos on cti.li, contain figures shorter than the page height; restricting to full
	 * line width would not address the motivating examples (2026-09-05). Existing top floats may have text beside
	 * them, so allow only full-line-width ones (otherwise shifted lines overlap the new band).
	 * </p>
	 */
	private boolean hasFullWidthTopFloatPlan(final TopFloatPlan plan) {
		for (final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox box : plan.boxes) {
			if (box.getFloatPos().shapeOutside != null) {
				return this.logTranslateSkip("shape-outside top float");
			}
		}
		if (this.narrowTopPlacedWithTextBeside) {
			return this.logTranslateSkip("partial-width top placed at page start (text may sit beside it)");
		}
		return true;
	}

	/** Places planned top floats and translates existing page-local state by the same extent. */
	private void translateForTopFloats(final TopFloatPlan plan) {
		final int flowDepth = this.flowStack == null ? 0 : this.flowStack.size();
		this.placingTopByTranslate = true;
		try {
			this.placeTopPageFloats(plan);
		} finally {
			this.placingTopByTranslate = false;
		}
		final double dy = plan.dy;
		final java.util.Set<net.zamasoft.foliojet.layout.box.IBox> keep = java.util.Collections
				.newSetFromMap(new java.util.IdentityHashMap<>());
		keep.addAll(this.placedTopFloatGenerations.keySet());
		final net.zamasoft.foliojet.layout.box.content.FlowContainer pageContainer =
				(net.zamasoft.foliojet.layout.box.content.FlowContainer) this.pageBox.getContainer();
		pageContainer.shiftPageAxis(dy, keep);
		this.shiftFlowStack(dy);
		this.shiftFloatLedgers(dy);
		if (this.atomicFloatFloor > 0) {
			this.atomicFloatFloor += dy;
		}
		if (this.overflowFloor > 0) {
			this.overflowFloor += dy;
		}
		if (this.pageMarginNoteStartCursor > 0) {
			this.pageMarginNoteStartCursor += dy;
		}
		if (this.pageMarginNoteEndCursor > 0) {
			this.pageMarginNoteEndCursor += dy;
		}
		this.pageBox.setPageAxis(this.maxNormalFlowPageEnd(pageContainer));
		this.clearBreakProgressHistory();

		final java.util.Set<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> placed = java.util.Collections
				.newSetFromMap(new java.util.IdentityHashMap<>());
		placed.addAll(plan.boxes);
		this.pendingCurrentTopFloats.removeIf(entry -> placed.contains(entry.box()));
		assert flowDepth == (this.flowStack == null ? 0 : this.flowStack.size())
				: "top float translate changed flowStack depth";
	}

	/** Normal-flow end indicated by the shifted cursor, end frames, and flows directly under PageBox. */
	private double maxNormalFlowPageEnd(
			final net.zamasoft.foliojet.layout.box.content.FlowContainer pageContainer) {
		double pageEnd = this.pageAxis - (this.poLastMargin + this.neLastMargin);
		if (this.hasOpenFlow()) {
			pageEnd += this.lastFrame(this.getFlow(), 1);
		}
		return Math.max(pageEnd, pageContainer.maxNormalFlowPageEnd(this.pageBox.getBlockParams().flow));
	}

	/**
	 * Extends bottom-float reservations through the leading pending prefix that fits this page (same FIFO as
	 * footnotes; never skip entries). On pages supporting two-dimensional exclusion, use reserved extent only for the
	 * placement plan, without shrinking body capacity. Normally reserve the first entry even if larger than the type
	 * area, so EOF draining advances. On pages with an atomic floor, however, send even the first entry to the next
	 * page if it violates that floor (2026-09-04). Progress is preserved because the next page reserves it before
	 * registering the floor. The top floats placed on this page bound the area like the floor, and with any of them in
	 * its line range the first entry is not forced either (2026-10-18, {@link #placeCarriedPageFloats}): it waits for a
	 * page where it comes first.
	 */
	private void reserveBottomFloats() {
		final double area = super.getPageLimit() - this.pageFootnoteHost.footnoteReservation;
		int i = 0;
		for (final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox : this.pendingBottomFloats) {
			if (i++ < this.bottomFloatReservedCount) {
				// Do not remove the FIFO prefix already reserved on this page, even for later floors or footnotes.
				continue;
			}
			if (this.bottomFloatsDeferredOnPage) {
				// Do not reserve anything after a bottom float sent to the next page on this page (FIFO).
				break;
			}
			final double cost = this.footnoteExtent(floatBox);
			final double topReach = this.topFloatReach(floatBox);
			// Slides take every bottom float: the page grows by the reservation (growSlide).
			if (this.autoPageBreaks && this.bottomFloatReservation + cost
					> area - Math.max(Math.max(MIN_PAGE_LIMIT, this.atomicFloatFloor), topReach)) {
				if (this.bottomFloatReservedCount == 0 && i == 1 && this.atomicFloatFloor <= 0 && topReach <= 0) {
					this.bottomFloatReservation = cost;
					this.bottomFloatReservedCount = 1;
					LOG.warning("bottom page float too large for the remaining page area: " + cost + "pt");
				}
				break;
			}
			this.bottomFloatReservation += cost;
			++this.bottomFloatReservedCount;
		}
		this.rebuildBottomPageFloatExclusions();
	}

	/**
	 * How far down the page the top floats placed on this page reach in the line range this bottom float takes
	 * (2026-10-18). In horizontal writing both start at the line start, so it is the end of the top stack; a physical
	 * bottom float in vertical writing goes to the line end and is clear of narrow top floats at the line start.
	 */
	private double topFloatReach(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox) {
		if (!this.bottomAtLineEnd(floatBox)) {
			return this.topPageFloatStackEnd;
		}
		final double lineStart = this.pageFloatLineAxis(floatBox, true);
		double reach = 0;
		for (final FloatExclusion exclusion : this.topPageFloatExclusions) {
			if (net.zamasoft.foliojet.layout.util.LayoutUtils.compare(exclusion.lineSpan().end(), lineStart) > 0) {
				reach = Math.max(reach, exclusion.pageSpan().end());
			}
		}
		return reach;
	}

	/** Current position farther toward block-end of the body cursor and the open line's actual extent. */
	private double currentPagePosition() {
		return this.textBuilder == null ? this.pageAxis
				: Math.max(this.pageAxis, this.textBuilder.getActualPageAxis());
	}

	/**
	 * Whether there is no body text or placed object, allowing top floats to be placed directly in this PageBox
	 * (2026-09-04).
	 */
	private boolean isCurrentPageEmptyForTopFloat() {
		return this.textBuilder == null
				&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(this.currentPagePosition(),
						this.topFloatBodyStart) == 0
				// Exclude top floats already placed immediately from the empty check. Exclude only box identities
				// in the typed placement-generation ledger, never ordinary floats or body text.
				&& !this.pageBox.getContainer().hasNonDecorationContentExcludingFloatings(
						this.placedTopFloatGenerations.keySet());
	}

	/** Actual block-axis start of the first currently reserved bottom float. */
	private double firstReservedBottomPlacedStart() {
		return super.getPageLimit() - this.pageFootnoteHost.footnoteReservation - this.bottomFloatReservation;
	}

	/** Whether placed content reaches the actual placement band of the first currently reserved bottom float. */
	private boolean currentPositionPastFirstReservedBottom() {
		if (this.bottomFloatReservedCount == 0) {
			return false;
		}
		final double currentPosition = this.currentPagePosition();
		// An oversized bottom float can have a negative placedStart, but page start has no
		// already placed range to roll back, so two-dimensional exclusion is available.
		return net.zamasoft.foliojet.layout.util.LayoutUtils.compare(currentPosition, 0) > 0
				&& net.zamasoft.foliojet.layout.util.LayoutUtils
						.compare(currentPosition, this.firstReservedBottomPlacedStart()) > 0;
	}

	/**
	 * Whether body text in earlier columns on this page reaches the first reserved bottom float's actual placement
	 * band.
	 */
	private boolean earlierColumnPastFirstReservedBottom() {
		return this.bottomFloatReservedCount > 0 && net.zamasoft.foliojet.layout.util.LayoutUtils
				.compare(this.committedColumnsEndOnPage, this.firstReservedBottomPlacedStart()) > 0;
	}

	@Override
	public void addTable(final net.zamasoft.foliojet.layout.builder.RetainedTable tableBuilder) {
		final double start = this.pageAxis;
		super.addTable(tableBuilder);
		this.exclusionBlindBoxPlaced(start);
	}

	@Override
	public void addGrid(final net.zamasoft.foliojet.layout.builder.RetainedGrid gridBuilder) {
		final double start = this.getFlow().pageAxis;
		final int narrowings = this.pageFloatNarrowings;
		super.addGrid(gridBuilder);
		if (this.pageFloatNarrowings == narrowings) {
			this.exclusionBlindBoxPlaced(start);
		}
	}

	@Override
	public void addFlex(final net.zamasoft.foliojet.layout.builder.RetainedFlex flexBuilder) {
		final double start = this.getFlow().pageAxis;
		final int narrowings = this.pageFloatNarrowings;
		super.addFlex(flexBuilder);
		// An item laid out in this flow saw the page exclusions itself, and the page may have turned since start
		if (!flexBuilder.streamedInFlow() && this.pageFloatNarrowings == narrowings) {
			this.exclusionBlindBoxPlaced(start);
		}
	}

	/**
	 * Called immediately after placing a table, grid, or flex (2026-10-05). Lines in their cells/items use another
	 * builder and do not see page exclusions, so text overlapped figures when a box entered a bottom float's placement
	 * area (the speech-balloon grid after a figure in a vertical-writing book). If a box starts before the
	 * placement area and reaches it, switch this page to one-dimensional reservation and split before the area
	 * (remainder on the next page). Content preceding the box ends before its start and is not pushed out. A grid/flex
	 * starting inside the placement area already has its width reduced by the figure at its start ({@code
	 * BlockBuilder.startFlowBlock}).
	 *
	 * @param start box start (page block axis)
	 */
	private void exclusionBlindBoxPlaced(final double start) {
		if (!this.bottomFloatOneDimensionalFallback && this.hasRootWritingModePath()
				&& this.currentPositionPastFirstReservedBottom() && net.zamasoft.foliojet.layout.util.LayoutUtils
						.compare(start, this.firstReservedBottomPlacedStart()) < 0) {
			this.bottomFloatOneDimensionalFallback = true;
			this.rebuildBottomPageFloatExclusions();
		}
	}

	/** Reselects this page's path from the current placed range and the first bottom float's placedStart. */
	private void updateBottomFloatFallbackForCurrentPosition() {
		final boolean fallback = !this.autoPageBreaks || this.currentPositionPastFirstReservedBottom();
		if (this.bottomFloatOneDimensionalFallback != fallback) {
			this.bottomFloatOneDimensionalFallback = fallback;
			this.rebuildBottomPageFloatExclusions();
		}
	}

	/**
	 * Updates actual placement rectangles when footnote reservations grow after bottom-float registration. Reverts to
	 * one-dimensional handling only if the current position reaches the new first rectangle after movement; otherwise,
	 * rebuilds two-dimensional exclusion with the new rectangles.
	 */
	private void footnoteReservationChangedAfterBottomRegistration() {
		if (this.bottomFloatReservedCount == 0) {
			return;
		}
		this.reserveBottomFloats();
		this.updateBottomFloatFallbackForCurrentPosition();
	}

	/**
	 * Reregisters the currently reserved bottom prefix at its actual placement {@code [placedStart, placedEnd]}, using
	 * the current footnote reservation.
	 *
	 * <p>
	 * Drawing uses the logical line start, moved to where the content of the block the float is written in starts
	 * ({@link #pageFloatLineAxis}, 2026-12-04): bottom left in horizontal-tb, top left in vertical-rl (right of
	 * footnotes, if any), and top right in vertical-lr (left of footnotes, if any). Thus the logical exclusion is
	 * {@code [lineAxis, lineAxis + inlineExtent]} on {@link FloatSide#START}. Changing it to the draft design's END-side rectangle would
	 * intersect current drawing, so actual drawing coordinates are authoritative. However, physical {@code bottom} in
	 * vertical writing goes at line end (paper bottom), with exclusion on {@link FloatSide#END} as well ({@link
	 * #bottomAtLineEnd}, 2026-10-05).
	 * </p>
	 */
	private void rebuildBottomPageFloatExclusions() {
		if (this.bottomFloatOneDimensionalFallback || this.bottomFloatReservedCount == 0) {
			this.bottomPageFloatExclusionSnapshot = ExclusionSpace.EMPTY;
			this.refreshPageFloatExclusionSnapshot();
			return;
		}
		final java.util.List<FloatExclusion> exclusions = new java.util.ArrayList<>(
				this.bottomFloatReservedCount);
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.pageBox.getBlockParams().flow;
		final double fragmentLimit = Math.max(0, super.getPageLimit() - this.pageFootnoteHost.footnoteReservation);
		double pageAxis = this.firstReservedBottomPlacedStart();
		int i = 0;
		for (final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox : this.pendingBottomFloats) {
			if (i++ >= this.bottomFloatReservedCount) {
				break;
			}
			final double placedStart = pageAxis;
			final double placedEnd = placedStart + this.footnoteExtent(floatBox);
			final double exclusionStart = Math.max(0, placedStart);
			final double exclusionEnd = Math.min(fragmentLimit, placedEnd);
			if (exclusionEnd > exclusionStart) {
				Long order = this.bottomFloatOrders.get(floatBox);
				if (order == null) {
					order = Long.valueOf(this.nextPageFloatOrder());
					this.bottomFloatOrders.put(floatBox, order);
				}
				final double lineExtent = floatBox.getLineExtent(flow);
				final boolean lineEnd = this.bottomAtLineEnd(floatBox);
				final double lineAxis = this.pageFloatLineAxis(floatBox, lineEnd);
				exclusions.add(new FloatExclusion(order.longValue(), lineEnd ? FloatSide.END : FloatSide.START,
						new AxisSpan(exclusionStart, exclusionEnd), new AxisSpan(lineAxis, lineAxis + lineExtent)));
			}
			pageAxis = placedEnd;
		}
		this.bottomPageFloatExclusionSnapshot = ExclusionSpace.copyOfSorted(exclusions);
		this.refreshPageFloatExclusionSnapshot();
	}

	/**
	 * Whether bottom floats go at line end (2026-10-05). Only for physical {@code bottom} in vertical writing when
	 * lines run top to bottom, placing them at the paper bottom (css-page-floats bottom means block-end or inline-end
	 * depending on writing direction). {@code block-end} and horizontal writing use line start, as before.
	 */
	private boolean bottomAtLineEnd(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox) {
		return floatBox.getPos() instanceof net.zamasoft.foliojet.layout.box.params.PageFloatPos pos && pos.physical
				&& this.pageBox.getBlockParams()
						.getInlineProgression() == net.zamasoft.foliojet.layout.box.params.TypesettingMode.InlineProgression.TOP_TO_BOTTOM;
	}

	/**
	 * Settles bottom floats when finalizing the page (from finishLayout). Stacks them above footnotes if present,
	 * otherwise at the type area bottom.
	 *
	 * @param notesExtent actual extent occupied by footnotes (including separator spacing)
	 */
	private void attachBottomPageFloats(final double notesExtent) {
		if (this.pendingBottomFloats.isEmpty()) {
			this.bottomFloatReservedCount = 0;
			this.bottomFloatReservation = 0;
			this.bottomPageFloatExclusionSnapshot = ExclusionSpace.EMPTY;
			this.refreshPageFloatExclusionSnapshot();
			return;
		}
		double attachedExtent = 0;
		{
			int i = 0;
			for (final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox : this.pendingBottomFloats) {
				if (i >= this.bottomFloatReservedCount) {
					break;
				}
				attachedExtent += this.footnoteExtent(floatBox);
				++i;
			}
		}
		double pageAxis = super.getPageLimit() - notesExtent - attachedExtent;
		for (int i = 0; i < this.bottomFloatReservedCount; ++i) {
			final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox = this.pendingBottomFloats
					.removeFirst();
			this.pendingBottomFloatGenerations.remove(floatBox);
			final Long previous = this.placedBottomFloatGenerations.put(floatBox, this.pageGeneration);
			if (previous != null && previous.longValue() == this.pageGeneration) {
				throw new IllegalStateException(
						"bottom page float repeated on page generation " + this.pageGeneration);
			}
			final double lineAxis = this.pageFloatLineAxis(floatBox, this.bottomAtLineEnd(floatBox));
			this.pageBox.getContainer().addFloating(floatBox, lineAxis, pageAxis);
			pageAxis += this.footnoteExtent(floatBox);
			this.pageFloatProgressed = true;
		}
		this.bottomFloatReservedCount = 0;
		this.bottomFloatReservation = 0;
		this.bottomPageFloatExclusionSnapshot = ExclusionSpace.EMPTY;
		this.refreshPageFloatExclusionSnapshot();
	}

	/**
	 * Plans the continuous prefix placeable from the front without changing the top-float queue. Never skips entries;
	 * when {@code atPageStart == false}, returns an empty plan if the first entry does not fit. At page start, retains
	 * the existing rule: take the first entry with {@code stackEnd == 0} regardless of capacity, then take subsequent
	 * entries only while they fit.
	 *
	 * @param queue       FIFO queue of top floats (read-only)
	 * @param stackEnd    end of the placed top prefix
	 * @param maxArea     page-axis end up to which top floats can stack
	 * @param atPageStart true to apply the page-start progress guarantee
	 * @return accepted prefix and its total occupied extent
	 */
	final TopFloatPlan planTopFloats(
			final java.util.Deque<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> queue,
			final double stackEnd, final double maxArea, final boolean atPageStart) {
		return planTopFloats(queue, this::footnoteExtent, stackEnd, maxArea, atPageStart);
	}

	/**
	 * Pure core of {@link #planTopFloats(java.util.Deque, double, double, boolean)}. Accepts an injected
	 * occupied-extent measure, allowing standalone checks without constructing a builder.
	 */
	static TopFloatPlan planTopFloats(
			final Iterable<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> queue,
			final java.util.function.ToDoubleFunction<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> extentOf,
			final double stackEnd, final double maxArea, final boolean atPageStart) {
		final java.util.List<net.zamasoft.foliojet.layout.box.impl.FloatBlockBox> boxes = new java.util.ArrayList<>();
		double pageAxis = stackEnd;
		double dy = 0;
		for (final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox : queue) {
			final double extent = extentOf.applyAsDouble(floatBox);
			if ((!atPageStart || pageAxis > 0) && pageAxis + extent > maxArea) {
				break;
			}
			boxes.add(floatBox);
			pageAxis += extent;
			dy += extent;
			if (atPageStart && pageAxis > maxArea) {
				break;
			}
		}
		return new TopFloatPlan(boxes, dy);
	}

	/**
	 * Places only planned top floats in FIFO order and registers their actual rectangles in this page's exclusion
	 * space for line scanning. Does not advance the body cursor.
	 *
	 * @param plan placement plan returned by {@link #planTopFloats}
	 */
	private void placeTopPageFloats(final TopFloatPlan plan) {
		if (plan.boxes.isEmpty() && this.pendingTopFloats.isEmpty()) {
			return;
		}
		// Keep MIN_PAGE_LIMIT for base page breaks and footnote reservations. Top placement does not
		// push body text down, so it can stack up to the actual free end of the page.
		final double maxArea = super.getPageLimit() - this.pageFootnoteHost.footnoteReservation - this.bottomFloatReservation;
		final double fragmentLimit = this.getPageOwnerLimit();
		double pageAxis = this.topPageFloatStackEnd;
		for (final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox : plan.boxes) {
			assert this.pendingTopFloats.peekFirst() == floatBox : "top float plan/queue order mismatch";
			final double extent = this.footnoteExtent(floatBox);
			this.pendingTopFloats.removeFirst();
			this.pendingTopFloatGenerations.remove(floatBox);
			final Long previous = this.placedTopFloatGenerations.put(floatBox, this.pageGeneration);
			// Always consume the queue during placement. Replacing the same float on the same page
			// breaks the progress guarantee for float-only pages, so never duplicate silently.
			if (previous != null && previous.longValue() == this.pageGeneration) {
				throw new IllegalStateException("top page float repeated on page generation " + this.pageGeneration);
			}
			final double placedStart = pageAxis;
			final double placedEnd = placedStart + extent;
			// Limit exclusions to this PageBox's fragmentainer. Using the full actual extent
			// of visually overflowing floats moves lines many pages ahead, then ordinary
			// page breaks bring them back gradually. Replacing the set on the next page
			// would still leave many blank pages.
			// **The end must not precede the start** (2026-09-17). fragmentLimit can shrink within
			// one page generation (footnote reservations arrive later). A zero-height float stacked
			// after shrinking had start=139.68 but min(end, limit)=139.42, creating a negative interval
			// and violating the ascending pageSpan.end contract (ExclusionSpace.copyOfSorted)
			// (AssertionError in the wild sweep; production disables asserts, so it used
			// the out-of-order exclusions unchanged).
			// Slides: lines beside the float go on past the page's least size, which only grows (2026-10-23).
			final double exclusionEnd = !this.autoPageBreaks ? placedEnd
					: Math.max(placedStart, Math.min(placedEnd, fragmentLimit));
			if (DebugFlags.TOP_FLOAT) {
				System.err.println("[topFloat] gen=" + this.pageGeneration + " start=" + placedStart + " extent=" + extent
						+ " end=" + placedEnd + " fragmentLimit=" + fragmentLimit + " exclusionEnd=" + exclusionEnd
						+ " stackEnd=" + this.topPageFloatStackEnd + " existing=" + this.topPageFloatExclusions.size()
						+ " translate=" + this.placingTopByTranslate + " element="
						+ (floatBox.getParams() == null ? "-" : String.valueOf(floatBox.getParams().element)));
			}
			final double lineAxis = this.pageFloatLineAxis(floatBox, false);
			this.pageBox.getContainer().addFloating(floatBox, lineAxis, pageAxis);
			final AxisSpan lineSpan = this.excludedLineSpan(floatBox, lineAxis);
			if (!this.placingTopByTranslate && net.zamasoft.foliojet.layout.util.LayoutUtils.compare(lineSpan.extent(),
					this.pageBox.getLineSize()) != 0) {
				this.narrowTopPlacedWithTextBeside = true;
			}
			this.topPageFloatExclusions.add(new FloatExclusion(this.nextPageFloatOrder(), FloatSide.START,
					new AxisSpan(placedStart, exclusionEnd), lineSpan));
			pageAxis = placedEnd;
			this.topPageFloatStackEnd = pageAxis;
			this.pageFloatProgressed = true;
			if (pageAxis > maxArea) {
				// Place floats that cannot fit even alone on a page with overflow
				// (crash-elimination policy: warn and continue).
				LOG.warning("page float too large for the page: " + extent + "pt");
			}
		}
		this.topPageFloatExclusionSnapshot = ExclusionSpace.copyOfSorted(this.topPageFloatExclusions);
		this.refreshPageFloatExclusionSnapshot();
	}

	/**
	 * Line range a top float placed at {@code lineAxis} excludes from the body: its own, or the whole line when it fills
	 * the containing block its width resolved against (2026-12-04, a reported book layout). The rest of the page's line
	 * is then that block's margins, where none of its text goes. A {@code width: 100%} figure in a body with the default
	 * 8px margins was 12pt narrower than the page, so it counted as text going beside it: the continuation of a bordered
	 * box drew its background and borders from the page top under the figure.
	 */
	private AxisSpan excludedLineSpan(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox,
			final double lineAxis) {
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.pageBox.getBlockParams().flow;
		final double lineExtent = floatBox.getLineExtent(flow);
		final double containing = floatBox.containingLineSize();
		if (Double.isNaN(containing) || containing <= 0
				|| floatBox.getBlockParams().flow.isVertical() != flow.isVertical()
				|| net.zamasoft.foliojet.layout.util.LayoutUtils.compare(lineExtent, containing) < 0) {
			return new AxisSpan(lineAxis, lineAxis + lineExtent);
		}
		return new AxisSpan(0, Math.max(lineAxis + lineExtent, this.pageBox.getLineSize()));
	}

	/**
	 * Line-axis position of a page float on the page: at the start of the content of the block it is written in, or at
	 * the end for a physical bottom float in vertical writing, kept inside the page area (2026-12-04, a reported book
	 * layout). Figures in a body with the default 8px margins stood 6pt outside the text column, their captions
	 * starting left of the paragraphs. The edge of the page area, as before, when that block is unknown
	 * ({@link net.zamasoft.foliojet.layout.box.impl.FloatBlockBox#containingLineStart}) or the float is as wide as the
	 * page.
	 */
	private double pageFloatLineAxis(final net.zamasoft.foliojet.layout.box.impl.FloatBlockBox floatBox,
			final boolean atLineEnd) {
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.pageBox.getBlockParams().flow;
		final double lineSize = this.pageBox.getLineSize();
		final double lineExtent = floatBox.getLineExtent(flow);
		final double edge = atLineEnd ? lineSize - lineExtent : 0;
		final double start = floatBox.containingLineStart();
		if (Double.isNaN(start) || floatBox.getBlockParams().flow.isVertical() != flow.isVertical()
				|| net.zamasoft.foliojet.layout.util.LayoutUtils.compare(lineExtent, lineSize) >= 0) {
			return edge;
		}
		final double containing = floatBox.containingLineSize();
		final double at = !atLineEnd ? start : Double.isNaN(containing) ? edge : start + containing - lineExtent;
		return Math.max(0, Math.min(at, lineSize - lineExtent));
	}

	/**
	 * End of the full-width top floats stacked from the page start, where the body of the page begins (2026-10-17).
	 * Top floats are exclusions for line scanning only, so a table, a grid or the continuation of a
	 * bordered box at the page start ignored them: a figure carried to the next page sat on the table that followed it
	 * (reported in a book layout). No text can go beside a float spanning the whole line, so the body starts
	 * below it, as it did before the two-dimensional exclusion of 2026-09-04. Returns 0 when the first float is narrower
	 * (text goes beside it) or when the stack leaves less than {@link #MIN_PAGE_LIMIT} for the body (the exclusion keeps
	 * handling those).
	 *
	 * @return page-axis start of the body on this page
	 */
	private double fullWidthTopFloatEnd() {
		double end = 0;
		for (final FloatExclusion exclusion : this.topPageFloatExclusions) {
			if (net.zamasoft.foliojet.layout.util.LayoutUtils.compare(exclusion.pageSpan().start(), end) != 0
					|| net.zamasoft.foliojet.layout.util.LayoutUtils.compare(exclusion.lineSpan().extent(),
							this.pageBox.getLineSize()) < 0) {
				break;
			}
			end = exclusion.pageSpan().end();
		}
		final double maxArea = super.getPageLimit() - this.pageFootnoteHost.footnoteReservation
				- this.bottomFloatReservation;
		return end + MIN_PAGE_LIMIT > maxArea ? 0 : end;
	}

	/** Whether float placement advanced on the most recent page (finish() progress guard). */
	private boolean pageFloatProgressed = false;

	/**
	 * Most recent (page generation, occupied size, 1 once a remainder has grown) per element for floats split at page
	 * start.
	 */
	private final java.util.Map<Object, double[]> fragmentStartFloatSplits = new java.util.IdentityHashMap<>();

	/**
	 * Returns whether a float placed at page start <b>may be split again</b> (2026-09-17).
	 *
	 * <p>
	 * Block floats on the same axis are always treated as splittable, but if their contents cannot split along the
	 * page axis (explicit sizes such as {@code width:58pt} in vertical writing are reapplied in full to every
	 * fragment; orthogonal-flow cells cannot split), the remainder is rebuilt at <b>the same size</b> on the next
	 * page. Splitting at page start → same-sized remainder → splitting at page start repeated indefinitely, producing
	 * blank pages until OutOfMemoryError ("excessive page count" in the wild sweep: a 63.25 pt remainder continued for
	 * 27,820 pages on 60 pt paper).
	 * </p>
	 *
	 * <p>
	 * If occupied size has not shrunk since the previous page-start split, no progress has occurred. Stop splitting
	 * and place with overflow (same treatment as an unsplittable float at page start). A remainder that has grown may
	 * still be split once ({@link FloatMeasurement#splitMadeNoProgress}). Do not compare reclassification within the
	 * same page generation (column balancing/restyle).
	 * </p>
	 *
	 * @param record false to answer without recording, for a classification that may not be kept
	 * @return true if splitting is allowed; false if no progress occurred
	 */
	boolean fragmentStartFloatSplitProgresses(final Object element, final double occupiedExtent,
			final boolean record) {
		if (element == null) {
			return true;
		}
		final double[] previous = this.fragmentStartFloatSplits.get(element);
		if (DebugFlags.FLOAT_TRACE) {
			System.err.println("[float-progress] gen=" + this.pageGeneration + " extent=" + occupiedExtent + " previous="
					+ (previous == null ? "null" : previous[0] + "/" + previous[1] + "/" + previous[2]) + " element="
					+ System.identityHashCode(element) + (record ? "" : " (provisional)"));
		}
		if (previous != null && previous[0] < this.pageGeneration) {
			final boolean grewBefore = previous[2] != 0;
			if (FloatMeasurement.splitMadeNoProgress(occupiedExtent, previous[1], grewBefore)) {
				if (record) {
					this.fragmentStartFloatSplits.remove(element);
				}
				return false;
			}
			if (!record) {
				return true;
			}
			final boolean grew = grewBefore
					|| net.zamasoft.foliojet.layout.util.LayoutUtils.compare(occupiedExtent, previous[1]) > 0;
			this.fragmentStartFloatSplits.put(element, new double[] { this.pageGeneration, occupiedExtent, grew ? 1 : 0 });
		} else if (previous == null && record) {
			this.fragmentStartFloatSplits.put(element, new double[] { this.pageGeneration, occupiedExtent, 0 });
		}
		return true;
	}

	/**
	 * Whether this page has a narrow top float placed at page start with two-dimensional exclusion. Body text may run
	 * beside it, so prohibit later translation (shifted lines would overlap the new band). Exclude narrow top floats
	 * placed as bands by translation, since no body text runs beside them.
	 */
	private boolean narrowTopPlacedWithTextBeside = false;

	/** True while {@link #placeTopPageFloats} is called from translation (band placement). */
	private boolean placingTopByTranslate = false;

	/**
	 * Settles footnotes at page finalization (from finishLayout, after splitting and before drawing). Collects
	 * ::footnote-call IDs remaining in the finalized box tree and places only the continuous leading pending prefix
	 * whose entries are carried in (committed) or have a call remaining on this page at the type area bottom. Marks
	 * unplaced notes whose calls remain here as committed (capacity deferral/order preservation) for first-priority
	 * placement on the next page. Bottom-aligns using the total height actually placed, not reserved height (if call
	 * movement defers some notes, using reserved height leaves space below them). In bands with explicit
	 * height/min-height, arranges notes from the body side of the reserved area. Always settles ledger state, even
	 * with zero placements, so it does not leak into the next page.
	 */
	private double attachFootnotes() {
		final boolean probe = this.isFootnoteProbe();
		final boolean planned = this.hasFootnotePlan() || this.footnoteArea().isHeightFixed();
		final FootnoteCallScan probeScan = probe ? scanFootnoteCalls(this.pageBox, false)
				: planned ? this.scanFootnoteCalls(this.pageBox) : null;
		if (planned) {
			// Do not lose IDs awaiting their bodies, ownership, or numbering even if a call closes the page first.
			for (final long id : new java.util.TreeSet<>(probeScan.ids())) {
				if (!this.registeredFootnotes.contains(id)) this.bottomFootnote(id);
			}
			this.pageHadContent = probeScan.contentful();
			this.updateFootnotePrefix();
		}
		if (probe) {
			if (this.probeCallNumbers == null) this.probeCallNumbers = new java.util.HashMap<>();
			int number = 1;
			for (final long id : new java.util.TreeSet<>(probeScan.ids())) {
				boolean committed = false;
				boolean pending = false;
				for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
					if (entry.id == id) {
						pending = true;
						committed = entry.committed;
					}
				}
				if (!pending && this.registeredFootnotes.contains(id)) continue;
				if (!committed && !this.probeCallNumbers.containsKey(id)) this.probeCallNumbers.put(id, number++);
			}
		}
		final FootnoteCallScan columnPageScan = this.columnPageEntries.isEmpty() ? null : this.scanFootnoteCalls(this.pageBox);
		if (columnPageScan != null) this.numberColumnPageFootnotes(columnPageScan);
		if (this.pageFootnoteHost.pendingFootnotes.isEmpty()) {
			final double emptyArea = !this.isPageBandFootnoteArea()
					&& (this.footnoteArea().isHeightFixed() || this.footnoteArea().minHeight > 0)
					? this.pageFootnoteHost.footnoteReservation : 0;
			this.pageFootnoteHost.footnoteReservedCount = 0;
			this.pageFootnoteHost.footnoteReservation = 0;
			return emptyArea;
		}
		final FootnoteCallScan scan = columnPageScan != null ? columnPageScan
				: probe || planned ? probeScan : this.scanFootnoteCalls(this.pageBox);
		this.pageHadContent = scan.contentful();
		final java.util.Set<Long> retained = scan.ids();
		this.traceFootnote("page-plan", null, 0, retained);

		// Page-local numbering: assign numbers starting at 1 in FIFO (document) order to unnumbered
		// entries whose calls remain on this page. Do not renumber committed entries
		// (carry-in already numbered on earlier pages).
		if (columnPageScan == null) {
			int nextNumber = 1;
			for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
				if (!entry.committed && retained.contains(entry.id)) {
					entry.assignedNumber = probe ? this.probeCallNumbers.remove(entry.id) : nextNumber++;
				}
			}
		}
		// Placement plan (determine every destination without mutation, then commit once).
		int attachCount = 0;
		double attachedExtent = 0;
		// Content kept whole past the cut line (2026-10-08) narrows the reservation; notes that no longer fit go on.
		final net.zamasoft.foliojet.layout.box.content.BreakMode.PageEndUse pageEndUse = this.pageBox.getPageEndUse();
		final double intrusion = pageEndUse == null || planned || this.isPageBandFootnoteArea() ? 0
				: pageEndUse.intrusion();
		{
			int i = 0;
			for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
				final boolean forced = this.forceFootnoteAttach && i == 0;
				if (i >= this.pageFootnoteHost.footnoteReservedCount
						|| (!entry.committed && !retained.contains(entry.id) && !forced)) {
					break;
				}
				if (intrusion > 0 && !forced && net.zamasoft.foliojet.layout.util.LayoutUtils.compare(
						this.footnoteGap() + attachedExtent + this.footnoteExtent(entry.noteBox),
						this.pageFootnoteHost.footnoteReservation - intrusion) > 0) {
					break;
				}
				if (planned) {
					final FootnoteReservation reservation = this.footnotePlan.get(entry.id);
					if (entry.noteBox == null || reservation == null) break;
					final double height = this.isPageBandFootnoteArea() ? this.footnoteBandCost(entry.noteBox) : this.footnoteExtent(entry.noteBox);
					final double capacity = this.isPageBandFootnoteArea() ? this.footnoteBandCapacity() : this.pageFootnoteHost.footnoteReservation;
					// A vertical band's gap lies along paper height, outside the horizontal note-stacking calculation.
					final double gap = this.isVerticalFootnoteBand() ? 0 : this.footnoteGap();
					if (!(i == 0 && reservation.oversized())
							&& (net.zamasoft.foliojet.layout.util.LayoutUtils.compare(height, reservation.height()) > 0
									|| net.zamasoft.foliojet.layout.util.LayoutUtils.compare(gap + attachedExtent + height, capacity) > 0)) break;
				}
				++attachCount;
				if (this.isPageBandFootnoteArea()) {
					attachedExtent += this.footnoteBandCost(entry.noteBox);
				} else {
					attachedExtent += this.footnoteExtent(entry.noteBox);
				}
				++i;
			}
		}
		// Unplaced remaining notes whose calls stay on this page become carry-in.
		{
			int i = 0;
			for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
				this.traceFootnote(i < attachCount ? "attach" : "defer", entry, 0, retained);
				if (i >= attachCount && retained.contains(entry.id)) {
					entry.committed = true;
				}
				++i;
			}
		}
		// Resolve call labels remaining in this page's finalized tree (markers belong
		// to notes, so resolve them at attachment). Skip labels for IDs absent from pending
		// (such as markers in previously placed notes).
		if (!probe) {
			final java.util.Map<Long, Integer> numbers = new java.util.HashMap<>();
			for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) {
				if (entry.assignedNumber > 0) {
					numbers.put(entry.id, entry.assignedNumber);
				}
			}
			for (final net.zamasoft.foliojet.layout.box.impl.FootnoteLabelImage label : scan.labels()) {
				if (!label.isMarker()) {
					final Integer number = numbers.get(label.getFootnoteId());
					if (number != null) {
						label.resolve(number);
					}
				}
			}
		}
		final double base = this.isPageBandFootnoteArea() ? super.getPageLimit() : this.pageFootnoteHost.capacityBase.getAsDouble();
		final boolean sizedBlockArea = !this.isPageBandFootnoteArea()
				&& (this.footnoteArea().isHeightFixed() || this.footnoteArea().minHeight > 0);
		final double blockArea = sizedBlockArea ? this.pageFootnoteHost.footnoteReservation : 0;
		// A sized area (height or min-height) keeps its place at the page end and lays its notes from its top, so content
		// kept past the cut line moves them, and the rule, below it; capacity was checked against the area minus the
		// intrusion above (2026-10-08: a figure 6pt into a min-height area ran under the rule and note).
		final double areaStart = sizedBlockArea ? base - blockArea + intrusion : 0;
		double pageAxis = sizedBlockArea ? areaStart + this.footnoteGap() : base - attachedExtent;
		// Arrange bands from the reserved area's line start. Even oversized notes must not overflow toward body text.
		// Bottom lies outside the type area bottom (positive); top lies above the content origin (negative).
		// For top bands, PageBox.reserveHeadArea has lowered the content origin by the band extent,
		// so the band starts at minus the reserved extent.
		double lineAxis = 0;
		if (this.isPageBandFootnoteArea()) {
			lineAxis = this.footnoteArea().isHeadBand() ? -this.pageBox.getHeadInset()
					: this.pageBox.getInnerHeight() + this.footnoteGap();
		}
		// Horizontal paper position for notes stacked in a vertical band (advance from block-start).
		double bandPageAxis = 0;
		for (int i = 0; i < attachCount; ++i) {
			final FootnoteEntry entry = this.pageFootnoteHost.pendingFootnotes.removeFirst();
			if (planned) this.bottomFootnotes.remove(entry.id);
			if (entry.assignedNumber < 0) {
				// Footnotes whose calls the scan did not find (e.g. in table cells).
				// Use document-order sequential numbering without failing conversion (§5.13).
				entry.assignedNumber = (int) (entry.id + 1);
			}
			// Resolve the ::footnote-marker label at the note body start with the call-page number.
			if (!probe) {
				for (final net.zamasoft.foliojet.layout.box.impl.FootnoteLabelImage label : this
						.scanFootnoteCalls(entry.noteBox).labels()) {
					if (label.isMarker()) {
						label.resolve(entry.assignedNumber);
					}
				}
			}
			if (this.isPageBandFootnoteArea()) {
				// addFloating takes (lineAxis, pageAxis), not physical x/y. In vertical writing, the line axis is y.
				final WritingMode pageFlow = this.pageBox.getBlockParams().flow;
				if (this.isVerticalFootnoteBand()) {
					// Vertical band (2026-09-11): notes **stack horizontally**, with line starts aligned at the band top.
					// The pageAxis origin is block-start (right edge for RL), so advance left from there
					// by each note's width. lineAxis stays at the band top for all notes.
					this.pageBox.getContainer().addFloating(entry.noteBox, lineAxis, bandPageAxis);
					bandPageAxis += this.footnoteBandCost(entry.noteBox);
				} else {
					// Horizontal band: align notes to the paper's left edge. In RL, the pageAxis origin
					// is the right edge, so subtract the note's width (page-direction extent), preventing
					// left-edge overflow even when the carry-over page is narrower than the call page.
					final double notePageAxis = pageFlow == WritingMode.RL
							? this.pageBox.getInnerPageExtent(pageFlow) - entry.noteBox.getPageExtent(pageFlow)
							: 0;
					this.pageBox.getContainer().addFloating(entry.noteBox, lineAxis, notePageAxis);
					lineAxis += this.footnoteBandExtent(entry.noteBox);
				}
			} else {
				this.pageFootnoteHost.addFloating(entry.noteBox, pageAxis);
				pageAxis += this.footnoteExtent(entry.noteBox);
			}
			this.pageFootnoteHost.footnoteProgressed = true;
		}
		if (this.isPageBandFootnoteArea()) {
			if (attachCount > 0) {
				final net.zamasoft.foliojet.ua.FootnoteArea area = this.pageBox.getUserAgent()
						.getUAContext().getFootnoteArea();
				// Put the rule in the body-to-band gap (its center unless @footnote sets margin-top/padding-top).
				// A top band's rule is above the content origin, hence negative.
				this.pageBox.setFootnoteSeparatorLineAxis(
						area.isHeadBand() ? -area.ruleFromBody() : this.pageBox.getInnerHeight() + area.ruleFromBody(),
						area.flow == null ? this.pageBox.getBlockParams().flow : area.flow);
			}
			this.pageFootnoteHost.footnoteReservedCount = 0;
			this.pageFootnoteHost.footnoteReservation = 0;
			// The block-direction footnote extent passed to bottom page floats is 0.
			return 0;
		}
		if (attachCount > 0) {
			// Separator rule: inside the existing gap, so no extra
			// reservation. Draw after flows in PageSequence.drawPage (artifact).
			this.pageBox.setFootnoteSeparatorAxis(sizedBlockArea ? areaStart + this.footnoteArea().ruleFromBody()
					: base - attachedExtent - this.footnoteArea().ruleFromNotes());
		}
		this.pageFootnoteHost.footnoteReservedCount = 0;
		this.pageFootnoteHost.footnoteReservation = 0;
		return sizedBlockArea ? blockArea : attachedExtent == 0 ? 0 : attachedExtent + this.footnoteGap();
	}

	/** Numbers all hosts once by logical ID (document order). Carry-in does not consume a new number. */
	private void numberColumnPageFootnotes(final FootnoteCallScan scan) {
		final java.util.SortedMap<Long, FootnoteEntry> entries = new java.util.TreeMap<>(this.columnPageEntries);
		for (final FootnoteEntry entry : this.pageFootnoteHost.pendingFootnotes) entries.put(entry.id, entry);
		int nextNumber = 1;
		for (final FootnoteEntry entry : entries.values()) {
			if (!entry.committed && scan.ids().contains(entry.id)) entry.assignedNumber = nextNumber++;
		}
		final java.util.List<net.zamasoft.foliojet.layout.box.impl.FootnoteLabelImage> labels = new java.util.ArrayList<>(scan.labels());
		labels.addAll(this.columnPageLabels);
		for (final var label : labels) {
			final FootnoteEntry entry = entries.get(label.getFootnoteId());
			if (entry != null && entry.assignedNumber > 0) label.resolve(entry.assignedNumber);
		}
		for (final FootnoteEntry entry : entries.values()) {
			// Notes whose calls remain in the column but cannot be placed (carry-over to the next column/page)
			// become committed and receive top-priority carry-in placement, as with page attachment
			// (using this page's number).
			if (entry.columnCallRetained && entry.attachedColumnHost == null && scan.ids().contains(entry.id)) {
				entry.committed = true;
			}
			entry.columnCallRetained = false;
		}
	}

	/** Warns about footnotes larger than the type area once per document. */
	private boolean warnedOversizedFootnote = false;

	/**
	 * Whether to force placement from the front even for notes with no call found (finish() progress guarantee,
	 * 2026-08-02).
	 */
	private boolean forceFootnoteAttach = false;

	/**
	 * Scan result: call ID set, found footnote labels (calls and markers), and presence of content (lines/replaced
	 * elements).
	 */
	private record FootnoteCallScan(java.util.Set<Long> ids,
			java.util.List<net.zamasoft.foliojet.layout.box.impl.FootnoteLabelImage> labels, boolean contentful) {
	}

	/**
	 * Collects footnote call IDs and label atoms from the box tree (for carry-over and call
	 * label resolution). A set collapses duplicate inline fragments of the same call across lines into one entry. Uses
	 * iterative DFS with an explicit worklist. Besides flows, floats, lines, and inlines, descends into <b>tables (row
	 * groups → rows → cells) and absolutely positioned boxes</b> (2026-09-02). Previously those two were outside the
	 * scan; notes in table cells stayed pending until the end without their calls being found, then their bodies
	 * disappeared when EOF "gave up", while call numbers stayed document-wide (cti.li report, 2026-09-01: the note in
	 * a page-2 cell had no body and number 6).
	 */
	private FootnoteCallScan scanFootnoteCalls(final net.zamasoft.foliojet.layout.box.AbstractContainerBox root) {
		return scanFootnoteCalls(root, true);
	}

	/** Read-only scan for measurement. Does not perform deferred absolute binding or resolve footnote numbers. */
	public static java.util.Set<Long> collectFootnoteCalls(
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox root) {
		return java.util.Set.copyOf(scanFootnoteCalls(root, false).ids());
	}

	private static FootnoteCallScan scanFootnoteCalls(
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox root, final boolean bindAbsolute) {
		final java.util.ArrayDeque<Object> work = new java.util.ArrayDeque<>();
		work.push(root);
		return scanFootnoteCalls(work, root, bindAbsolute);
	}

	private static FootnoteCallScan scanFootnoteCalls(final net.zamasoft.foliojet.layout.box.content.Container source,
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox context, final boolean bindAbsolute) {
		final java.util.ArrayDeque<Object> work = new java.util.ArrayDeque<>();
		pushFootnoteChildren(source, context, bindAbsolute, work);
		return scanFootnoteCalls(work, context, bindAbsolute);
	}

	/** Popped after the children of a containing block: the block in force again. */
	private record FootnoteScanContext(net.zamasoft.foliojet.layout.box.AbstractContainerBox outer) {
	}

	/** Restores the scan mode after the shared source of a rescue fragment. */
	private record FootnoteRescueScanEnd(boolean outer) {
	}

	private static FootnoteCallScan scanFootnoteCalls(final java.util.ArrayDeque<Object> work,
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox root, final boolean bindAbsolute) {
		// As in finishLayout: an absolutely positioned box in a block that is not its containing block gets that one, or
		// a percentage size came from the block, 0 high, and clipped the content (2026-11-02)
		net.zamasoft.foliojet.layout.box.AbstractContainerBox context = root;
		final java.util.Set<Long> ids = new java.util.HashSet<>();
		final java.util.List<net.zamasoft.foliojet.layout.box.impl.FootnoteLabelImage> labels = new java.util.ArrayList<>();
		boolean contentful = false;
		boolean rescuedSource = false;
		while (!work.isEmpty()) {
			final Object node = work.pop();
			if (node instanceof FootnoteScanContext end) {
				context = end.outer();
				continue;
			}
			if (node instanceof FootnoteRescueScanEnd end) {
				rescuedSource = end.outer();
				continue;
			}
			if (node instanceof net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox fragment) {
				// 2026-12-07, round 19, review of the in-place cut: notes in a rescued box held later notes
				// until after END. Attribute calls and their labels to the first fragment, as getText does.
				// The shared source must neither bind deferred absolutes nor make this page contentful:
				// its lines may be invisible or lie in a later slice. Continuations must not count them again.
				if (fragment.isFirstFragment()) {
					work.push(new FootnoteRescueScanEnd(rescuedSource));
					rescuedSource = true;
					work.push(fragment.getSource());
				}
				continue;
			}
			if (!rescuedSource && (node instanceof net.zamasoft.foliojet.layout.box.AbstractReplacedBox
					|| node instanceof net.zamasoft.foliojet.layout.box.AbstractLineBox)) {
				contentful = true;
			}
			if (node instanceof net.zamasoft.foliojet.layout.box.IBox box) {
				final net.zamasoft.foliojet.layout.box.params.Params params = box.getParams();
				if (params != null && params.element == net.zamasoft.foliojet.css.CSSElement.FOOTNOTE_CALL
						&& params.footnoteId >= 0) {
					ids.add(params.footnoteId);
				}
			}
			if (node instanceof net.zamasoft.foliojet.layout.box.AbstractReplacedBox replaced
					&& replaced.getReplacedParams().image instanceof net.zamasoft.foliojet.layout.box.impl.FootnoteLabelImage label) {
				labels.add(label);
			}
			if (node instanceof net.zamasoft.foliojet.layout.box.AbstractContainerBox container) {
				if (container.isContextBox()) {
					work.push(new FootnoteScanContext(context));
					context = container;
				}
				pushFootnoteChildren(container.getContainer(), context, bindAbsolute && !rescuedSource, work);
			} else if (node instanceof net.zamasoft.foliojet.layout.box.impl.TableBox table) {
				// Tables: row groups in header → body → footer order, rows, and original cells
				// (skip extended cells because they refer to the same box).
				final java.util.List<net.zamasoft.foliojet.layout.box.impl.TableRowGroupBox> groups = new java.util.ArrayList<>();
				if (table.getTableHeader() != null) {
					groups.add(table.getTableHeader());
				}
				for (int i = 0; i < table.getTableBodyCount(); ++i) {
					groups.add(table.getTableBody(i));
				}
				if (table.getTableFooter() != null) {
					groups.add(table.getTableFooter());
				}
				for (final net.zamasoft.foliojet.layout.box.impl.TableRowGroupBox group : groups) {
					for (int r = 0; r < group.getTableRowCount(); ++r) {
						final net.zamasoft.foliojet.layout.box.impl.TableRowBox row = group.getTableRow(r);
						for (int c = 0; c < row.getCellCount(); ++c) {
							final net.zamasoft.foliojet.layout.box.impl.TableRowBox.Cell cell = row.getCell(c);
							if (cell.isSource() && cell.getCellBox() != null) {
								work.push(cell.getCellBox());
							}
						}
					}
				}
			} else if (node instanceof net.zamasoft.foliojet.layout.box.impl.TextBlockBox textBlock) {
				textBlock.forEachLine(work::push);
			} else if (node instanceof net.zamasoft.foliojet.layout.box.AbstractTextBox textBox) {
				textBox.forEachInlineBox(work::push);
			}
		}
		return new FootnoteCallScan(ids, labels, contentful);
	}

	/** Shares the container entry point. Binds deferred absolute boxes against {@code context}. */
	private static void pushFootnoteChildren(final net.zamasoft.foliojet.layout.box.content.Container source,
			final net.zamasoft.foliojet.layout.box.AbstractContainerBox context, final boolean bindAbsolute,
			final java.util.ArrayDeque<Object> work) {
		source.eachFlowBox(work::push);
		source.eachFloatingBox(work::push);
		source.eachAbsoluteBox(box -> {
			if (!bindAbsolute) return;
			if (box instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox absolute) {
				absolute.bindDeferredContent(context);
			}
			work.push(box);
		});
	}

}
