package jp.cssj.test.unit.builder;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

import junit.framework.TestCase;
import net.zamasoft.foliojet.layout.builder.impl.TotalFitProjection;
import net.zamasoft.foliojet.layout.builder.impl.TotalFitProjection.Piece;
import net.zamasoft.foliojet.layout.builder.impl.TotalFitProjection.Plan;
import net.zamasoft.pdfg2d.gc.text.pipeline.TotalFit;

/**
 * Unit tests for Knuth-Plass projection ({@code TotalFitProjection}).
 * Checks breakpoint selection and fallback decisions using only synthetic measured event sequences
 * (Piece sequences), without starting TextBuilder.
 */
public class TotalFitProjectionTest extends TestCase {

	private static TotalFit.Parameters params() {
		return new TotalFit.Parameters(200, 10, 10000, 10000, 5000, TotalFit.LastLinePolicy.RAGGED);
	}

	/**
	 * A Latin-style sequence of {@code count} words of width {@code word}, separated by spaces.
	 * {@code em} corresponds to the font size passed to flush and serves as the expansion basis.
	 */
	private static List<Piece> latinWords(final int count, final double word, final double space, final double em) {
		final List<Piece> pieces = new ArrayList<>();
		int ordinal = 0;
		for (int i = 0; i < count; ++i) {
			pieces.add(new Piece.Box(word));
			if (i < count - 1) {
				pieces.add(new Piece.Space(space));
				pieces.add(new Piece.Flush(ordinal++, em * 0.5));
			}
		}
		return pieces;
	}

	/** A Japanese-style sequence with a flush after each indivisible unit of width {@code w}. */
	private static List<Piece> cjkUnits(final int count, final double w, final double stretch) {
		final List<Piece> pieces = new ArrayList<>();
		int ordinal = 0;
		for (int i = 0; i < count; ++i) {
			pieces.add(new Piece.Box(w));
			pieces.add(new Piece.Flush(ordinal++, stretch));
		}
		return pieces;
	}

	/**
	 * Computes each line's width when split at the selected breakpoints
	 * (excludes spaces broken at line end from the width, modeling trailing-space collapse).
	 */
	private static List<Double> lineWidths(final List<Piece> pieces, final BitSet chosen) {
		final List<Double> widths = new ArrayList<>();
		double current = 0;
		boolean lineHead = true;
		for (int i = 0; i < pieces.size(); ++i) {
			switch (pieces.get(i)) {
			case Piece.Box box -> {
				current += box.width();
				lineHead = false;
			}
			case Piece.Space space -> {
				if (i + 1 < pieces.size() && pieces.get(i + 1) instanceof Piece.Flush f
						&& chosen.get(f.ordinal())) {
					widths.add(current);
					current = 0;
					lineHead = true;
					++i;
				} else if (!lineHead) {
					current += space.width();
				}
			}
			case Piece.Hyphen hyphen -> {
				if (i + 1 < pieces.size() && pieces.get(i + 1) instanceof Piece.Flush f
						&& chosen.get(f.ordinal())) {
					widths.add(current + hyphen.width());
					current = 0;
					lineHead = true;
					++i;
				}
			}
			case Piece.LineFeed lf -> {
				// Force a line break at the next flush (this test puts a flush immediately afterward).
			}
			case Piece.Flush flush -> {
				if (chosen.get(flush.ordinal())) {
					widths.add(current);
					current = 0;
					lineHead = true;
				}
			}
			}
		}
		widths.add(current);
		return widths;
	}

	public void testLatinParagraphBreaksWithinMeasure() {
		// Ten words of width 30 + spaces of width 5, line width 100 → lines of exactly 3 words (100) are feasible.
		final List<Piece> pieces = latinWords(10, 30, 5, 10);
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params());
		assertNotNull(plan);
		final BitSet chosen = plan.chosenOrdinals();
		assertTrue(chosen.cardinality() >= 2);
		for (final double w : lineWidths(pieces, chosen)) {
			assertTrue("line overflow: " + w, w <= 100 + 0.5);
		}
	}

	public void testFirstLineIndentNarrowsFirstLineOnly() {
		// Only the first line has width 50 (equivalent to text-indent 50). With word 30 + space 5,
		// the first line fits only one word (trailing Glue expansion makes even a one-word line feasible).
		final List<Piece> pieces = latinWords(6, 30, 5, 10);
		final Plan plan = TotalFitProjection.plan(pieces, 50, 100, params());
		assertNotNull(plan);
		final List<Double> widths = lineWidths(pieces, plan.chosenOrdinals());
		assertTrue("first line must fit 50: " + widths.get(0), widths.get(0) <= 50 + 0.5);
	}

	public void testForcedBreakIsAlwaysChosen() {
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(20));
		pieces.add(new Piece.Space(5));
		pieces.add(new Piece.Flush(0, 0));
		pieces.add(new Piece.Box(20));
		pieces.add(new Piece.LineFeed());
		pieces.add(new Piece.Flush(1, 0));
		pieces.add(new Piece.Box(20));
		pieces.add(new Piece.Space(5));
		pieces.add(new Piece.Flush(2, 0));
		pieces.add(new Piece.Box(20));
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params());
		assertNotNull(plan);
		// The explicit line break (ordinal 1) is always selected; positions inside fitting lines (0, 2)
		// are not selected.
		final BitSet chosen = plan.chosenOrdinals();
		assertTrue(chosen.get(1));
		assertFalse(chosen.get(0));
		assertFalse(chosen.get(2));
	}

	public void testHyphenBreakAccountsHyphenWidth() {
		// [90][SHY(5)][flush][30], line width 100: a hyphenated break fits at 90+5=95.
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(90));
		pieces.add(new Piece.Hyphen(5));
		pieces.add(new Piece.Flush(0, 5));
		pieces.add(new Piece.Box(30));
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params());
		assertNotNull(plan);
		assertTrue(plan.chosenOrdinals().get(0));
		for (final double w : lineWidths(pieces, plan.chosenOrdinals())) {
			assertTrue("line overflow: " + w, w <= 100 + 0.5);
		}
	}

	public void testCjkParagraphBreaksWithinMeasure() {
		// Thirty 10 pt characters, line width 95 → break around 9 characters (trailing Glue makes this feasible).
		final List<Piece> pieces = cjkUnits(30, 10, 5);
		final Plan plan = TotalFitProjection.plan(pieces, 95, 95, params());
		assertNotNull(plan);
		final BitSet chosen = plan.chosenOrdinals();
		assertTrue(chosen.cardinality() >= 2);
		for (final double w : lineWidths(pieces, chosen)) {
			assertTrue("line overflow: " + w, w <= 95 + 0.5);
		}
	}

	public void testSingleWordLinesFeasibleWithTailStretch() {
		// Only one word fits per line (80/100). This is within the expansion range of
		// trailing Glue (2em=20), so five lines are possible.
		final List<Piece> pieces = latinWords(5, 80, 5, 10);
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params());
		assertNotNull(plan);
		final List<Double> widths = lineWidths(pieces, plan.chosenOrdinals());
		assertEquals(5, widths.size());
		for (final double w : widths) {
			assertTrue("line overflow: " + w, w <= 100 + 0.5);
		}
	}

	public void testInfeasibleLayoutFallsBack() {
		// With zero expansion (em=0), a one-word line is not feasible and the whole sequence
		// degenerates into an overflowing line; post-selection width validation detects this and falls back to legacy.
		final List<Piece> pieces = latinWords(5, 80, 5, 0);
		assertNull(TotalFitProjection.plan(pieces, 100, 100, params()));
	}

	public void testOversizedUnbreakableRunFallsBack() {
		// An unbreakable sequence (200) between breakpoint candidates exceeds line width 100 → legacy.
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(200));
		pieces.add(new Piece.Space(5));
		pieces.add(new Piece.Flush(0, 5));
		pieces.add(new Piece.Box(30));
		assertNull(TotalFitProjection.plan(pieces, 100, 100, params()));
	}

	public void testNowrapSpaceIsNotBreakable() {
		// Whitespace without a flush (nowrap) is not a breakpoint candidate, so an unbreakable
		// sequence exceeds the line width and triggers fallback.
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(60));
		pieces.add(new Piece.Space(5));
		pieces.add(new Piece.Box(60));
		pieces.add(new Piece.Space(5));
		pieces.add(new Piece.Flush(0, 5));
		pieces.add(new Piece.Box(10));
		assertNull(TotalFitProjection.plan(pieces, 100, 100, params()));
	}

	public void testNoBreakCandidatesFallsBack() {
		// No optimization when there are zero breakpoint candidates (no flush).
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(30));
		pieces.add(new Piece.Space(5));
		pieces.add(new Piece.Box(30));
		assertNull(TotalFitProjection.plan(pieces, 100, 100, params()));
	}

	public void testEmptyPiecesFallsBack() {
		assertNull(TotalFitProjection.plan(new ArrayList<>(), 100, 100, params()));
	}

	public void testMateriallessFlushIsNotACandidate() {
		// Do not place a penalty on a flush without material (consecutive flushes),
		// so no blank-line candidates are created.
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(80));
		pieces.add(new Piece.Flush(0, 5));
		pieces.add(new Piece.Flush(1, 5));
		pieces.add(new Piece.Box(80));
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params());
		assertNotNull(plan);
		assertTrue(plan.chosenOrdinals().get(0));
		assertFalse(plan.chosenOrdinals().get(1));
	}

	public void testPlanConsumeOnce() {
		final List<Piece> pieces = cjkUnits(30, 10, 5);
		final Plan plan = TotalFitProjection.plan(pieces, 95, 95, params());
		assertNotNull(plan);
		final int ordinal = plan.chosenOrdinals().nextSetBit(0);
		assertTrue(ordinal >= 0);
		plan.arriveFlush(ordinal);
		// true only once at a selected flush (re-entering the while(flush()) loop
		// does not add a second line break).
		assertTrue(plan.takeBreakAtCursor());
		assertFalse(plan.takeBreakAtCursor());
		// Always false at an unselected flush.
		int notChosen = 0;
		while (plan.chosenOrdinals().get(notChosen)) {
			++notChosen;
		}
		plan.arriveFlush(notChosen);
		assertFalse(plan.takeBreakAtCursor());
	}

	/** The units on each line of {@link #cjkUnits} of width 10 broken at the chosen flushes. */
	private static List<Integer> unitsPerLine(final List<Piece> pieces, final BitSet chosen) {
		final List<Integer> units = new ArrayList<>();
		for (final double w : lineWidths(pieces, chosen)) {
			units.add((int) Math.round(w / 10));
		}
		return units;
	}

	private static void assertEven(final List<Integer> units, final int lines) {
		assertEquals(units.toString(), lines, units.size());
		assertTrue(units.toString(), java.util.Collections.max(units) - java.util.Collections.min(units) <= 1);
	}

	/**
	 * 23 characters at 11 a line take three lines, the last of one character; balanced, they are 8, 8 and 7, as Chrome
	 * sets them (a chapter title of cti.li's books, 2026-12-15).
	 */
	public void testBalanceEvensOutTheLines() {
		final List<Piece> pieces = cjkUnits(23, 10, 5);
		final Plan plan = TotalFitProjection.balance(pieces, 110, 110);
		assertNotNull(plan);
		assertEven(unitsPerLine(pieces, plan.chosenOrdinals()), 3);
	}

	/**
	 * Six lines are balanced with the last line counted like the others: 56 characters at 11 a line are 10, 10, 9, 9,
	 * 9 and 9 (the least width that keeps six lines would set 10, 10, 10, 10, 10 and 6).
	 */
	public void testBalanceCountsTheLastLineOfSix() {
		final List<Piece> pieces = cjkUnits(56, 10, 5);
		final Plan plan = TotalFitProjection.balance(pieces, 110, 110);
		assertNotNull(plan);
		assertEven(unitsPerLine(pieces, plan.chosenOrdinals()), 6);
	}

	/** Seven lines and one line are left to greedy layout, as Chrome leaves them. */
	public void testBalanceLeavesSevenLinesAndOneLineAlone() {
		assertNull(TotalFitProjection.balance(cjkUnits(67, 10, 5), 110, 110));
		assertNotNull(TotalFitProjection.balance(cjkUnits(66, 10, 5), 110, 110));
		assertNull(TotalFitProjection.balance(cjkUnits(11, 10, 5), 110, 110));
	}

	/** Words are balanced the same way: 10 words of 30 that greedy layout sets 3, 3, 3 and 1 a line. */
	public void testBalanceOfWords() {
		final List<Piece> pieces = latinWords(10, 30, 5, 10);
		final Plan plan = TotalFitProjection.balance(pieces, 130, 130);
		assertNotNull(plan);
		final List<Double> widths = lineWidths(pieces, plan.chosenOrdinals());
		assertEquals(widths.toString(), 4, widths.size());
		for (final double w : widths) {
			assertTrue(widths.toString(), w >= 65 && w <= 130);
		}
	}

	/** The first line is balanced in its own width (text-indent): 20 characters in 6 then 11 a line. */
	public void testBalanceTakesTheFirstLineWidth() {
		final List<Piece> pieces = cjkUnits(20, 10, 5);
		final Plan plan = TotalFitProjection.balance(pieces, 60, 110);
		assertNotNull(plan);
		final List<Integer> units = unitsPerLine(pieces, plan.chosenOrdinals());
		assertEquals(units.toString(), 3, units.size());
		assertTrue(units.toString(), units.get(0) <= 6 && units.get(1) <= 8 && units.get(2) <= 8);
	}

	/**
	 * A forced break is kept, and the part after it is balanced in the lines it takes anyway: 3 characters, a break,
	 * then 13 at 11 a line are 3, then 7 and 6 (or 6 and 7).
	 */
	public void testBalanceKeepsForcedBreaks() {
		final List<Piece> pieces = new ArrayList<>();
		int ordinal = 0;
		for (int i = 0; i < 3; ++i) {
			pieces.add(new Piece.Box(10));
			pieces.add(new Piece.Flush(ordinal++, 5));
		}
		pieces.add(new Piece.LineFeed());
		final int forced = ordinal;
		pieces.add(new Piece.Flush(ordinal++, 5));
		for (int i = 0; i < 13; ++i) {
			pieces.add(new Piece.Box(10));
			pieces.add(new Piece.Flush(ordinal++, 5));
		}
		final Plan plan = TotalFitProjection.balance(pieces, 110, 110);
		assertNotNull(plan);
		assertTrue(plan.chosenOrdinals().get(forced));
		final List<Integer> units = unitsPerLine(pieces, plan.chosenOrdinals());
		assertEquals(units.toString(), 3, units.size());
		assertEquals(units.toString(), 3, (int) units.get(0));
		assertTrue(units.toString(), Math.abs(units.get(1) - units.get(2)) <= 1);
	}

	/**
	 * A paragraph that greedy layout may set in fewer lines by compressing it is left to greedy layout: 12 units of 10
	 * in 117, one of which may give up 5, fit one line compressed.
	 */
	public void testBalanceLeavesWhatCompressionMayShorten() {
		final List<Piece> pieces = new ArrayList<>();
		for (int i = 0; i < 12; ++i) {
			pieces.add(new Piece.Box(10, i == 5 ? 5 : 0));
			pieces.add(new Piece.Flush(i, 5));
		}
		assertNull(TotalFitProjection.balance(pieces, 117, 117));
		// Without the shrink it takes two lines, balanced
		assertNotNull(TotalFitProjection.balance(cjkUnits(12, 10, 5), 117, 117));
	}

	/**
	 * A paragraph that greedy layout sets in fewer lines with its spaces narrowed (JLREQ 3.8.3) is left to greedy
	 * layout: pretty does not add a line (2026-12-15: "TCF v2.2 for publishers and ad networks" took two lines, the
	 * last of one word, where greedy layout and Chrome set one). Nine words of 30 with spaces of 10 take three lines
	 * of 170 (four words at most, 150), two with each space narrowed by 5 (five words, 170).
	 */
	public void testPrettyLeavesWhatCompressionMayShorten() {
		final List<Piece> pieces = new ArrayList<>();
		for (int i = 0; i < 9; ++i) {
			pieces.add(new Piece.Box(30));
			if (i < 8) {
				pieces.add(new Piece.Space(10, 5));
				pieces.add(new Piece.Flush(i, 5));
			}
		}
		assertNull(TotalFitProjection.plan(pieces, 170, 170, params()));
		// Spaces that may not narrow take three lines either way: the plan stands
		final List<Piece> fixed = latinWords(9, 30, 10, 10);
		final Plan plan = TotalFitProjection.plan(fixed, 170, 170, params());
		assertNotNull(plan);
		assertEquals(3, lineWidths(fixed, plan.chosenOrdinals()).size());
	}

	/**
	 * Greedy layout keeps on a line what overflows it by less than half a point, and so does pretty (2026-12-16: a
	 * shrink-to-fit box exactly as wide as its line, short of it by rounding, took two lines, and pretty was refused).
	 */
	public void testPrettyKeepsWhatGreedyKeepsByThreshold() {
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(50));
		pieces.add(new Piece.Space(4));
		// Room enough to break there at a moderate ratio
		pieces.add(new Piece.Flush(0, 100));
		pieces.add(new Piece.Box(46.3));
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params());
		assertNotNull(plan);
		assertTrue(plan.chosenOrdinals().isEmpty());
	}

	/**
	 * A space at the paragraph end makes no candidate: the line after it would hold nothing (2026-12-16, codex: the
	 * fewest lines counted one more there, and a line greedy layout fits by narrowing its space took two).
	 */
	public void testTrailingSpaceMakesNoCandidate() {
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(60));
		pieces.add(new Piece.Space(10, 5));
		pieces.add(new Piece.Flush(0, 10));
		pieces.add(new Piece.Box(35));
		pieces.add(new Piece.Space(10));
		pieces.add(new Piece.Flush(1, 10));
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params());
		assertTrue(String.valueOf(plan == null ? null : plan.chosenOrdinals()),
				plan == null || plan.chosenOrdinals().isEmpty());
		// Nor a character's flush at the end, which K-P broke at to leave an empty last line, not a short one
		final List<Piece> one = new ArrayList<>(List.of(new Piece.Box(10), new Piece.Flush(0, 5)));
		final Plan alone = TotalFitProjection.plan(one, 31, 31, params().withShortLastLine(100000));
		assertTrue(alone == null || alone.chosenOrdinals().isEmpty());
	}

	/**
	 * Where moving a word down to the last line takes a line more, pretty keeps the short last line, as Chrome
	 * (2026-12-16, codex: three lines with a hyphen, refused for greedy layout).
	 */
	public void testShortLastLineDoesNotAddALine() {
		final List<Piece> pieces = new ArrayList<>();
		for (int i = 0; i < 3; ++i) {
			pieces.add(new Piece.Box(10));
			pieces.add(new Piece.Flush(i, 15));
		}
		pieces.add(new Piece.Box(65));
		pieces.add(new Piece.Hyphen(6));
		pieces.add(new Piece.Flush(3, 10));
		pieces.add(new Piece.Box(5));
		pieces.add(new Piece.Flush(4, 10));
		pieces.add(new Piece.Box(32));
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params().withShortLastLine(100000));
		assertNotNull(plan);
		assertEquals("{4}", plan.chosenOrdinals().toString());
	}

	/**
	 * The line a forced break ends is ragged like the last line (2026-12-16, verifone: measured as full, its room set
	 * the next line, which fit whole, on two to step between them, one line more than greedy layout, and pretty was
	 * refused).
	 */
	public void testLineBeforeForcedBreakIsRagged() {
		final List<Piece> pieces = new ArrayList<>();
		pieces.add(new Piece.Box(30));
		pieces.add(new Piece.LineFeed());
		pieces.add(new Piece.Flush(0, 5));
		int ordinal = 1;
		for (int i = 0; i < 10; ++i) {
			pieces.add(new Piece.Box(5));
			if (i < 9) {
				pieces.add(new Piece.Space(4));
				pieces.add(new Piece.Flush(ordinal++, 5));
			}
		}
		final Plan plan = TotalFitProjection.plan(pieces, 100, 100, params());
		assertNotNull(plan);
		assertEquals("only the forced break: the ten words take one line", "{0}", plan.chosenOrdinals().toString());
	}
}
