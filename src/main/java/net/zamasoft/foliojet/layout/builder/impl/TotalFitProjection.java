package net.zamasoft.foliojet.layout.builder.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.pdfg2d.gc.text.pipeline.BreakNode;
import net.zamasoft.pdfg2d.gc.text.pipeline.LineMeasure;
import net.zamasoft.pdfg2d.gc.text.pipeline.TotalFit;

/**
 * Projects the measured event sequence (a sequence of {@link Piece}s) from a TextBuilder construction
 * session onto Knuth-Plass {@link BreakNode}s, and returns the breakpoints selected by {@link TotalFit}
 * as a {@link Plan} (a set of flush ordinals)
 * (introduced on 2026-07-23).
 *
 * <p>
 * BreakNode is <b>only a projection for selection</b>, not the sole intermediate representation
 * (see the design in the development records). The existing {@link TextBuilder} handles all physical line construction
 * (kinsoku (line-breaking rules), hyphen materialization, inline regeneration, and justification);
 * this class only supplies "which flush causes a line break." Kinsoku maps as follows: a flush
 * actually delivered downstream becomes a normal penalty, a flush immediately after SoftHyphen
 * becomes a hyphen penalty, and a flush for an explicit line break (toLineFeed) becomes a forced
 * penalty. Whitespace becomes virtual Glue; only when a flush follows it immediately do we place
 * a zero-cost penalty before it to make it a candidate (the TeX convention). Breaking there excludes
 * the whitespace width from the line width, matching trailing whitespace collapse.
 * </p>
 *
 * <p>
 * <b>Stretch/shrink model</b>: foliojet4 justification only stretches; it does not implement shrinking
 * ({@code AbstractLineBox.align}), so Glue shrink is always 0. This prevents K-P from selecting
 * a "squeezed line" that cannot be physically reproduced. Stretch is a conservative approximation
 * used only for selection: whitespace Glue gets half its width, and zero-width trailing Glue
 * (about 2 em), protected by a forbidden-break guard, precedes each breakpoint candidate.
 * <b>Stretch is intentionally kept small</b>: {@link TotalFit} does not remove active nodes
 * (TeX deactivation), so a model with enough stretch to make "almost every breakpoint feasible"
 * explodes the candidate set to O(n²) and cannot finish in practical time (effectively hung in
 * measurements). As a result, layouts with large gaps in lines
 * are not feasible K-P solutions; the subsequent width validation detects this and falls back
 * to legacy.
 * </p>
 *
 * <p>
 * Returns null for sequences that cannot be projected (no breakpoint candidates, an indivisible
 * run between candidates exceeding the line width, overflowing lines remaining in the selection,
 * etc.), and the caller falls back to legacy. This is a pure function that can be unit tested
 * with synthetic inputs.
 * </p>
 */
public final class TotalFitProjection {

	/** Hyphenation cost equivalent to TeX's \hyphenpenalty. */
	static final int HYPHEN_COST = 50;

	private TotalFitProjection() {
	}

	/** A measured event. {@link TotalFitSession} constructs it during recording. */
	public sealed interface Piece {
		/**
		 * Total width of indivisible material (glyphs, etc.) between breakpoint candidates.
		 *
		 * @param width  the width
		 * @param shrink    at least as much as greedy layout may compress of it to keep a line (JLREQ 3.8.3,
		 *                  {@link TotalFitProjection#balance})
		 * @param endShrink as much again as it may compress when a line ends with it (a full stop, a hanging comma)
		 */
		record Box(double width, double shrink, double endShrink) implements Piece {
			public Box(final double width) {
				this(width, 0, 0);
			}

			public Box(final double width, final double shrink) {
				this(width, shrink, 0);
			}
		}

		/**
		 * Whitespace ({@code WhiteSpace}). The width is the advance before collapse.
		 *
		 * @param width  the width
		 * @param shrink at least as much as greedy layout may compress of it (see {@link Box})
		 */
		record Space(double width, double shrink) implements Piece {
			public Space(final double width) {
				this(width, 0);
			}
		}

		/**
		 * A soft hyphen ({@code SoftHyphen}). The width is the advance of the hyphen glyph
		 * materialized at a break.
		 */
		record Hyphen(double width) implements Piece {
		}

		/** An explicit line break ({@code '\n'}, forcing a break at the next flush). */
		record LineFeed() implements Piece {
		}

		/**
		 * A flush delivered downstream (= a breakpoint candidate).
		 *
		 * @param ordinal zero-based flush ordinal within the session
		 * @param stretch base virtual stretch at this candidate (half the current font size).
		 *                The trailing Glue stretch is four times this amount (about 2 em)
		 */
		record Flush(int ordinal, double stretch) implements Piece {
		}
	}

	/**
	 * The selected breakpoints (a set of flush ordinals). During replay, {@link TotalFitSession}
	 * advances the cursor with {@link #arriveFlush} immediately before each flush event, and
	 * {@link TextBuilder} consumes "whether to break at this flush" exactly once via
	 * {@link #takeBreakAtCursor} (consume-once prevents a duplicate line break on reentry into
	 * the legacy {@code while(flush())} loop).
	 */
	public static final class Plan {
		private final BitSet chosen;

		private boolean pending = false;

		Plan(final BitSet chosen) {
			this.chosen = chosen;
		}

		/** Signals the arrival of the flush event with ordinal {@code ordinal}. */
		public void arriveFlush(final int ordinal) {
			this.pending = this.chosen.get(ordinal);
		}

		/** Returns true exactly once if a line break is required at the current flush. */
		public boolean takeBreakAtCursor() {
			if (!this.pending) {
				return false;
			}
			this.pending = false;
			return true;
		}

		/** Returns the set of selected flush ordinals (for tests). */
		public BitSet chosenOrdinals() {
			return (BitSet) this.chosen.clone();
		}
	}

	/**
	 * Selects breakpoints from an event sequence.
	 *
	 * @param pieces         measured event sequence
	 * @param firstLineWidth available width of the first line (with text-indent applied)
	 * @param lineWidth      available width of the second and subsequent lines
	 * @param params         parameters for {@link TotalFit}
	 * @return the selected breakpoints, or null if projection is impossible or the selection takes more lines than
	 *         greedy layout may (the caller falls back to legacy)
	 */
	public static Plan plan(final List<Piece> pieces, final double firstLineWidth, final double lineWidth,
			final TotalFit.Parameters params) {
		final Projection projection = project(pieces, firstLineWidth, lineWidth);
		if (projection == null) {
			return null;
		}
		final List<BreakNode> nodes = projection.nodes();
		final List<Integer> ordinals = projection.ordinals();

		// firstLineThenConstant declares easyLine=1. Unless line numbers from the second line onward
		// collapse into dominance equivalence classes, Japanese text with justify (every character is
		// a breakpoint) retains active nodes for every line-count variant, taking minutes to solve (measured).
		// Greedy layout keeps on a line what overflows it by less than LayoutUtils.THRESHOLD; so does K-P
		// (2026-12-16: a shrink-to-fit box of a line's natural width, short of it by rounding, took two lines)
		final double slack = LayoutUtils.THRESHOLD * 0.99;
		final LineMeasure measure = LineMeasure.firstLineThenConstant(firstLineWidth + slack, lineWidth + slack);
		// Greedy layout compresses spaces down to a quarter em, and punctuation, where a line would overflow
		// (JLREQ 3.8.3), which K-P does not count (see the stretch/shrink model above): where that sets the paragraph
		// in fewer lines, leave it to greedy layout (2026-12-15: a line that fit only with its spaces narrowed took
		// two, the last of one word, where Chrome sets one). Not reproducing the compression, pretty does not add a
		// line.
		final int fewest = fewestLines(projection, candidateEnds(projection), firstLineWidth, lineWidth);
		// (Avoiding a short last line keeps the number of lines: TotalFit.Parameters.shortLastLineRoom)
		final List<TotalFit.BrokenLine> lines = TotalFit.totalFit(nodes, measure, params);

		// Post-selection width validation: treat remaining overflowing lines (fit-anyway degeneration
		// after feasible solutions are exhausted) as projection failure.
		final double[] sumWidth = projection.sumWidth();
		final BitSet chosen = new BitSet();
		for (int lineIndex = 0; lineIndex < lines.size(); ++lineIndex) {
			final TotalFit.BrokenLine line = lines.get(lineIndex);
			final int breakIndex = line.breakIndex();
			// Natural width excluding Glue discarded at the line start.
			int lineStart = line.begin();
			while (lineStart < breakIndex && nodes.get(lineStart) instanceof BreakNode.Glue) {
				++lineStart;
			}
			double natural = sumWidth[Math.min(breakIndex, nodes.size())] - sumWidth[lineStart];
			if (breakIndex < nodes.size() && nodes.get(breakIndex) instanceof BreakNode.Penalty penalty) {
				natural += penalty.width();
			}
			if (LayoutUtils.compare(natural, lineIndex == 0 ? firstLineWidth : lineWidth) > 0) {
				return null;
			}
			if (line.kind() == TotalFit.BreakKind.PARAGRAPH_END) {
				continue;
			}
			if (breakIndex < 0 || breakIndex >= ordinals.size()) {
				return null;
			}
			final int ordinal = ordinals.get(breakIndex);
			if (ordinal < 0) {
				// Broke at a node that is not a candidate: inconsistent projection. Fail safely.
				return null;
			}
			chosen.set(ordinal);
		}
		if (lines.size() > fewest) {
			return null;
		}
		return new Plan(chosen);
	}

	/**
	 * Paragraphs of more lines than this are not balanced (2026-12-15: Chrome balances six lines and sets seven
	 * greedily, measured).
	 */
	public static final int BALANCE_MAX_LINES = 6;

	/**
	 * Selects the breakpoints of {@code text-wrap-style: balance} (2026-12-15): of the ways to set the paragraph in
	 * as few lines as it can take, the one whose lines leave the most even room, the last line included (the least
	 * sum of the squared room, each as a share of its line width). Greedy layout takes as few lines as can be, so
	 * balancing never adds a line (css-text-4). Room left by a forced break counts too, so each part between forced
	 * breaks is evened out in the lines it takes anyway.
	 *
	 * <p>
	 * Not the bisection Chrome once used (the least line width that keeps the number of lines, then greedy layout):
	 * that leaves the last line short when there are many (56 characters at 11 a line: 10, 10, 10, 10, 10 and 6,
	 * where Chrome now sets 10, 10, 9, 9, 9 and 9, measured).
	 * </p>
	 *
	 * @param pieces         measured event sequence
	 * @param firstLineWidth available width of the first line (with text-indent applied)
	 * @param lineWidth      available width of the second and subsequent lines
	 * @return the selected breakpoints, or null for a paragraph of one line or of more than
	 *         {@link #BALANCE_MAX_LINES}, or if projection is impossible (the caller lays it out greedily)
	 */
	public static Plan balance(final List<Piece> pieces, final double firstLineWidth, final double lineWidth) {
		final Projection projection = project(pieces, firstLineWidth, lineWidth);
		if (projection == null) {
			return null;
		}
		final List<Integer> ends = candidateEnds(projection);
		final List<int[]> lines = layers(projection, ends, firstLineWidth, lineWidth, false);
		if (lines == null || lines.size() < 2) {
			// One line, or more than BALANCE_MAX_LINES: nothing to balance.
			return null;
		}
		// Greedy layout compresses punctuation, spaces and gaps where a line would overflow (JLREQ 3.8.3), which
		// these widths do not count: where that may set the paragraph in fewer lines, leave it to greedy layout
		// (a title that fits one line of 11.7 em only with its "、" compressed was split in two). The balanced lines
		// fit without compressing.
		final List<int[]> squeezed = layers(projection, ends, firstLineWidth, lineWidth, true);
		if (squeezed.size() < lines.size()) {
			return null;
		}
		final BitSet chosen = new BitSet();
		for (int line = lines.size() - 1, c = lines.get(line)[ends.size() - 1]; line > 0; --line) {
			chosen.set(projection.ordinals().get(ends.get(c)));
			c = lines.get(line - 1)[c];
		}
		return new Plan(chosen);
	}

	/** The breakpoint candidates (node indexes), then the paragraph end ({@code nodes.size()}). */
	private static List<Integer> candidateEnds(final Projection projection) {
		final List<BreakNode> nodes = projection.nodes();
		final List<Integer> ends = new ArrayList<>();
		for (int i = 0; i < nodes.size(); ++i) {
			if (nodes.get(i) instanceof BreakNode.Penalty penalty && penalty.cost() < BreakNode.Penalty.INFINITY
					&& projection.ordinals().get(i) >= 0) {
				ends.add(i);
			}
		}
		ends.add(nodes.size());
		return ends;
	}

	/**
	 * The number of lines greedy layout may set the paragraph in: each line runs to the last end it holds with what
	 * greedy layout may compress of it (as {@link #layers} squeezed), or to a forced break. Taking all a line holds
	 * leaves no fewer for the lines after it, so this is the fewest.
	 *
	 * @param ends {@link #candidateEnds}
	 */
	private static int fewestLines(final Projection projection, final List<Integer> ends, final double firstLineWidth,
			final double lineWidth) {
		final List<BreakNode> nodes = projection.nodes();
		final double[] sumWidth = projection.sumWidth(), sumShrink = projection.sumShrink();
		final int n = nodes.size(), m = ends.size();
		int lines = 0;
		for (int a = -1; a < m - 1;) {
			final double width = lines == 0 ? firstLineWidth : lineWidth;
			// The line runs from the first box after the end before (the room it discards at its start)
			final int start = projection.nextBox()[a < 0 ? 0 : ends.get(a) + 1];
			int fit = a + 1;
			for (int c = a + 1; c < m; ++c) {
				final int end = ends.get(c);
				final BreakNode.Penalty at = end < n ? (BreakNode.Penalty) nodes.get(end) : null;
				final int last = projection.lastBox()[end];
				final double run = sumWidth[end] - sumWidth[start]
						- (sumShrink[end] - sumShrink[start] + (last >= start ? projection.endShrink()[last] : 0));
				if (LayoutUtils.compare(run, width) > 0) {
					// An overlong first run still takes a line of its own (fit stays at it).
					break;
				}
				if (at != null && LayoutUtils.compare(run + at.width(), width) > 0) {
					// No room for the hyphen of a soft hyphen: greedy layout goes on to the next end
					continue;
				}
				fit = c;
				if (at != null && at.cost() <= BreakNode.Penalty.FORCE) {
					break;
				}
			}
			++lines;
			a = fit;
		}
		return lines;
	}

	/**
	 * Sets the paragraph in as few lines as it can take, up to {@link #BALANCE_MAX_LINES}, the room of each line
	 * evened out. Layer by layer: the least cost of setting the paragraph up to each end in line + 1 lines, from the
	 * least of the layer before; the first layer to reach the paragraph end takes the fewest lines.
	 *
	 * @param squeeze whether each line may be as much shorter as greedy layout may compress it
	 * @return for each line, the end the line before closed at for each end (-1: the paragraph start), or null when
	 *         the paragraph takes more lines
	 */
	private static List<int[]> layers(final Projection projection, final List<Integer> ends,
			final double firstLineWidth, final double lineWidth, final boolean squeeze) {
		final List<BreakNode> nodes = projection.nodes();
		final double[] sumWidth = projection.sumWidth(), sumShrink = projection.sumShrink();
		final int n = nodes.size(), m = ends.size();
		final List<int[]> back = new ArrayList<>();
		double[] before = null;
		for (int line = 0; line < BALANCE_MAX_LINES; ++line) {
			final double width = line == 0 ? firstLineWidth : lineWidth;
			final double[] cost = new double[m];
			final int[] from = new int[m];
			Arrays.fill(cost, Double.POSITIVE_INFINITY);
			for (int c = 0; c < m; ++c) {
				final int end = ends.get(c);
				final BreakNode.Penalty at = end < n ? (BreakNode.Penalty) nodes.get(end) : null;
				// The box the line ends with
				final int last = projection.lastBox()[end];
				for (int a = c - 1; a >= -1; --a) {
					// The line runs from the first box after the end before (the room it discards at its start)
					final int start = Math.min(projection.nextBox()[a < 0 ? 0 : ends.get(a) + 1], end);
					double natural = sumWidth[end] - sumWidth[start] + (at == null ? 0 : at.width());
					if (squeeze) {
						natural -= sumShrink[end] - sumShrink[start] + (last >= start ? projection.endShrink()[last] : 0);
					}
					if (LayoutUtils.compare(natural, width) > 0) {
						// Starting earlier only makes the line longer.
						break;
					}
					final double prior = a < 0 ? (line == 0 ? 0 : Double.POSITIVE_INFINITY)
							: (before == null ? Double.POSITIVE_INFINITY : before[a]);
					if (prior < Double.POSITIVE_INFINITY) {
						final double room = (width - natural) / width;
						final double total = prior + 10000 * room * room + (at == null ? 0 : Math.max(0, at.cost()));
						if (total < cost[c]) {
							cost[c] = total;
							from[c] = a;
						}
					}
					if (a >= 0 && ((BreakNode.Penalty) nodes.get(ends.get(a))).cost() <= BreakNode.Penalty.FORCE) {
						// A line cannot run past a forced break.
						break;
					}
				}
			}
			back.add(from);
			if (cost[m - 1] < Double.POSITIVE_INFINITY) {
				return back;
			}
			before = cost;
		}
		return null;
	}

	/**
	 * The {@link BreakNode}s projected from the pieces, with the flush ordinal of each (-1: not a candidate), the
	 * prefix sums of their widths (penalties count only when broken at) and of their shrink ({@link Piece.Box}), the
	 * line-end shrink of each node ({@link Piece.Box#endShrink()}), the last box before each node index (-1: none)
	 * and the first box from it ({@code nodes.size()}: none). The boxes are looked up, not searched: thousands of
	 * {@code <br>} in a row took a search across all of them for each (2026-12-16, codex).
	 */
	private record Projection(List<BreakNode> nodes, List<Integer> ordinals, double[] sumWidth, double[] sumShrink,
			double[] endShrink, int[] lastBox, int[] nextBox) {
	}

	/**
	 * Projects the pieces onto {@link BreakNode}s, or returns null when they cannot be (no breakpoint candidates, an
	 * indivisible run between candidates wider than a line).
	 */
	private static Projection project(final List<Piece> pieces, final double firstLineWidth, final double lineWidth) {
		if (!(firstLineWidth > 0) || !(lineWidth > 0) || Double.isInfinite(firstLineWidth)
				|| Double.isInfinite(lineWidth)) {
			return null;
		}
		final List<BreakNode> nodes = new ArrayList<>();
		final List<Integer> ordinals = new ArrayList<>();
		// The shrink of each node (at most four nodes a piece), and the line-end shrink
		final double[] shrink = new double[pieces.size() * 4 + 1];
		final double[] endShrink = new double[shrink.length];
		// Indivisible run width between breakpoint candidates. Do not project a sequence whose width
		// exceeds the minimum line width: K-P may exhaust feasible solutions and degenerate globally.
		// (Legacy also overflows in this case, so fallback produces the same output as legacy.)
		final double maxUsable = Math.min(firstLineWidth, lineWidth);
		double unbreakable = 0;
		// Whether material with nonzero width has appeared since the previous breakpoint candidate.
		// Suppress penalties for flushes with no material, since they would create empty-line candidates.
		boolean material = false;
		boolean pendingForced = false;
		boolean anyCandidate = false;

		final int n = pieces.size();
		// Use zero-width Glue for whitespace known to be line-final (no material with nonzero width
		// or flush from there to LineFeed or the sequence end). This whitespace is not a candidate
		// (it has a forbidden guard), and must end up at a forced break or the end of the paragraph.
		// Legacy TextBuilder collapses trailing whitespace, so counting its width makes K-P see
		// an overflow in a line that actually fits exactly, systematically moving the break
		// to the preceding candidate. (Trailing whitespace from a newline before a closing tag
		// is extremely common in HTML.)
		final boolean[] lineFinal = new boolean[n];
		{
			boolean finalRun = true;
			for (int i = n - 1; i >= 0; --i) {
				switch (pieces.get(i)) {
				case Piece.Space space -> lineFinal[i] = finalRun;
				case Piece.LineFeed lf -> finalRun = true;
				// Flush is a candidate marker with no width, so it does not change whether whitespace is line-final.
				// (The whitespace in [Space, Flush] at the end of a paragraph is also line-final.) A flush in a final
				// run is not a candidate: the line after it would hold nothing (2026-12-16, codex: K-P broke there to
				// leave an empty last line instead of a short one, and the trailing space counted a line more)
				case Piece.Flush flush -> lineFinal[i] = finalRun;
				default -> finalRun = false;
				}
			}
		}
		for (int i = 0; i < n; ++i) {
			switch (pieces.get(i)) {
			case Piece.Box box -> {
				shrink[nodes.size()] = box.shrink();
				endShrink[nodes.size()] = box.endShrink();
				nodes.add(new BreakNode.Box(box.width()));
				ordinals.add(-1);
				unbreakable += box.width();
				material = true;
				if (LayoutUtils.compare(unbreakable, maxUsable) > 0) {
					return null;
				}
			}

			case Piece.Space space -> {
				final Piece.Flush flush = !pendingForced && material && !lineFinal[i] && i + 1 < n
						&& pieces.get(i + 1) instanceof Piece.Flush f ? f : null;
				if (flush != null) {
					// Flush immediately after whitespace: place a zero-cost penalty before the whitespace Glue
					// (the TeX convention). Breaking there excludes the whitespace width from the line width,
					// and the next line discards it at the start, matching whitespace collapse.
					// Using a penalty includes the trailing Glue stretch in the line.
					// (Breaking at the Glue itself would exclude that Glue's stretch
					// from the line.)
					addTailGlue(nodes, ordinals, flush);
					nodes.add(new BreakNode.Penalty(0, 0, false));
					ordinals.add(flush.ordinal());
					shrink[nodes.size()] = space.shrink();
					nodes.add(new BreakNode.Glue(space.width(), space.width() * 0.5, 0));
					ordinals.add(-1);
					++i;
					unbreakable = 0;
					material = false;
					anyCandidate = true;
				} else {
					// Whitespace without a flush (nowrap, etc.), or leading whitespace:
					// Glue with breaks forbidden. Leave material unchanged (whitespace alone does not make
					// a following flush a breakpoint candidate, so it cannot create a whitespace-only line).
					// Line-final whitespace has zero width (see the lineFinal note above).
					final double w = lineFinal[i] ? 0 : space.width();
					nodes.add(BreakNode.Penalty.forbidden());
					ordinals.add(-1);
					shrink[nodes.size()] = lineFinal[i] ? 0 : space.shrink();
					nodes.add(new BreakNode.Glue(w, w * 0.5, 0));
					ordinals.add(-1);
					unbreakable += w;
				}
			}

			case Piece.Hyphen hyphen -> {
				if (!pendingForced && material && i + 1 < n && !lineFinal[i + 1]
						&& pieces.get(i + 1) instanceof Piece.Flush f) {
					// Flush immediately after SoftHyphen: a hyphen penalty. Its width counts toward the line width
					// only at a break, matching the width of the materialized hyphen.
					addTailGlue(nodes, ordinals, f);
					nodes.add(new BreakNode.Penalty(hyphen.width(), HYPHEN_COST, true));
					ordinals.add(f.ordinal());
					++i;
					unbreakable = 0;
					material = false;
					anyCandidate = true;
				}
				// A soft hyphen without a flush has zero width and no effect (not a candidate).
			}

			case Piece.LineFeed lf -> pendingForced = true;

			case Piece.Flush flush -> {
				if (pendingForced) {
					if (material) {
						addTailGlue(nodes, ordinals, flush);
					}
					nodes.add(BreakNode.Penalty.forced());
					ordinals.add(flush.ordinal());
					pendingForced = false;
					unbreakable = 0;
					material = false;
					anyCandidate = true;
				} else if (material && !lineFinal[i]) {
					addTailGlue(nodes, ordinals, flush);
					nodes.add(new BreakNode.Penalty(0, 0, false));
					ordinals.add(flush.ordinal());
					unbreakable = 0;
					material = false;
					anyCandidate = true;
				}
				// A flush without material is not a candidate.
			}
			}
		}
		if (!anyCandidate || nodes.isEmpty()) {
			// No breakpoint candidates (a single-line paragraph, nowrap, etc.): nothing to optimize.
			return null;
		}
		final double[] sumWidth = new double[nodes.size() + 1], sumShrink = new double[nodes.size() + 1];
		final int[] lastBox = new int[nodes.size() + 1], nextBox = new int[nodes.size() + 1];
		lastBox[0] = -1;
		for (int i = 0; i < nodes.size(); ++i) {
			final BreakNode node = nodes.get(i);
			sumWidth[i + 1] = sumWidth[i] + (node instanceof BreakNode.Penalty ? 0 : node.width());
			sumShrink[i + 1] = sumShrink[i] + shrink[i];
			lastBox[i + 1] = node instanceof BreakNode.Box ? i : lastBox[i];
		}
		nextBox[nodes.size()] = nodes.size();
		for (int i = nodes.size() - 1; i >= 0; --i) {
			nextBox[i] = nodes.get(i) instanceof BreakNode.Box ? i : nextBox[i + 1];
		}
		return new Projection(nodes, ordinals, sumWidth, sumShrink, endShrink, lastBox, nextBox);
	}

	/**
	 * Places zero-width trailing Glue with a forbidden-break guard immediately before a breakpoint
	 * candidate (the virtual stretch available to a line broken here, about 2 em). Without the guard,
	 * an alternative breakpoint with no cost or flag would appear (an empty-line candidate before
	 * a forced break, or bypassed hyphen demerits).
	 */
	private static void addTailGlue(final List<BreakNode> nodes, final List<Integer> ordinals,
			final Piece.Flush flush) {
		final double stretch = flush.stretch() * 4;
		if (stretch <= 0) {
			return;
		}
		nodes.add(BreakNode.Penalty.forbidden());
		ordinals.add(-1);
		nodes.add(new BreakNode.Glue(0, stretch, 0));
		ordinals.add(-1);
	}
}
