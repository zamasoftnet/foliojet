package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Pages that broke in the 44th and 45th rounds of real web pages (2026-12-12). The expected values are Chrome's.
 * <ul>
 * <li>www.ite.or.jp: a paragraph of font-size: 0 and line-height: 1.7 holding text of 13px went a character a page
 * ({@code LineCutter.decide}).</li>
 * <li>evolutionsociety.org: {@code width="192 height=" 254=""} lost its width ({@code HTMLStyleUtils.parseLength}).</li>
 * <li>www.cilip.org.uk: {@code grid-column-end: span min(...)} was dropped ({@code GridPlacement.parseLine}).</li>
 * <li>python-graphblas.readthedocs.io: the caption of an inline table went between its header and body
 * ({@code Display.getComputedValue}).</li>
 * <li>nixtlaverse.nixtla.io: the guess of a :has() in one pass showed style sheets and templates
 * ({@code StyleContext.textOnly}).</li>
 * <li>www.eps.org and SnpEff's manual: a long word under {@code overflow-wrap: anywhere} or
 * {@code word-break: break-word} was as wide as it was long in the min-content size
 * ({@code IntrinsicMeasurer.breaksAnywhere}).</li>
 * </ul>
 */
public class RealWebRound45Test extends TestCase {
	private static final String PNG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAA"
			+ "ADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

	/**
	 * Lines of 22.1px (13px × 1.7) on a page of 80pt hold four a page: twenty lines of a character each take five
	 * pages, not one a page.
	 */
	public void testZeroLineHeightParagraphBreaksByItsLines() throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: 150pt 100pt; margin: 10pt } body { margin: 0 }"
				+ "p { margin: 0; font-size: 0; line-height: 1.7; width: 0 } span { font-size: 13px }"
				+ "</style></head><body><p><span>あいうえおかきくけこさしすせそたちつてと</span></p></body></html>";
		assertEquals(5, render(html).list(Dump.PAGE).length);
	}

	/** A width attribute read up to its first number, as browsers do: 15px wide, its height by its ratio of 3:4. */
	public void testWidthAttributeReadUpToItsNumber() throws Exception {
		assertEquals(15, pos(page("img { display: block }",
				"<img src=\"" + PNG + "\" width=\"15 height=\" 40=\"\" style=\"aspect-ratio: 3 / 4\"><div>T2</div>"),
				"T2")[1], 0.01);
	}

	/**
	 * A width whose number is not at its start is not read (a review of the fix above): the image keeps its own size
	 * and is not drawn 0 wide from the 0 inside {@code calc(0px + 100%)}.
	 */
	public void testWidthAttributeNotStartingWithANumber() throws Exception {
		final double y = pos(page("img { display: block }",
				"<img src=\"" + PNG + "\" width=\"calc(0px + 100%)\"><div>T2</div>"), "T2")[1];
		final double natural = pos(page("img { display: block }", "<img src=\"" + PNG + "\"><div>T2</div>"), "T2")[1];
		assertTrue("自然な大きさで置く: " + natural, natural > 0.5);
		assertEquals(natural, y, 0.01);
	}

	/** {@code span min(2 * 2, 4)} spans all four columns, and the next item goes to the next row. */
	public void testGridSpanAsAMathFunction() throws Exception {
		final double[] t2 = pos(page(".g { display: grid; grid-template-columns: repeat(4, 1fr); width: 200pt }"
				+ ".a { grid-column-end: span min(2 * 2, 4) }",
				"<div class=\"g\"><div class=\"a\">T1</div><div>T2</div></div>"), "T2");
		assertEquals(0, t2[0], 0.01);
		assertEquals(8.5, t2[1], 0.01);
	}

	/** The caption of an inline table goes above its header, as a table's does. */
	public void testCaptionOfAnInlineTable() throws Exception {
		final String page = page("table { display: inline-table; border-collapse: collapse }",
				"<table><caption>CAP</caption><thead><tr><th>HEAD</th></tr></thead><tbody><tr><td>BODY</td></tr>"
						+ "</tbody></table>");
		final double cap = pos(page, "CAP")[1], head = pos(page, "HEAD")[1], body = pos(page, "BODY")[1];
		assertTrue(page, cap < head && head < body);
	}

	/** A :has() of a style or a template is not guessed true in one pass: neither is shown. */
	public void testTextOnlyElementsAreNotShownByAGuess() throws Exception {
		final String page = page(":has(> [data-part=\"title\"]) { display: flex !important }",
				"<style>.unused { color: red }</style><div>T1</div><template>TEMPLATE</template><div>T2</div>");
		assertFalse(page, page.contains("unused"));
		assertFalse(page, page.contains("TEMPLATE"));
		assertEquals(8.5, pos(page, "T2")[1], 0.01);
	}

	/** A word that may break anywhere does not hold a flex item of a row of 60pt wider than the row. */
	public void testOverflowWrapAnywhereShrinksMinContent() throws Exception {
		assertTrue(t2InARow("overflow-wrap: anywhere") <= 60);
	}

	/** {@code word-break: break-word} is {@code overflow-wrap: anywhere}. */
	public void testWordBreakBreakWordShrinksMinContent() throws Exception {
		assertTrue(t2InARow("word-break: break-word") <= 60);
	}

	/** {@code overflow-wrap: break-word} breaks lines only, as in Chrome: the word stays its width in min-content. */
	public void testOverflowWrapBreakWordKeepsMinContent() throws Exception {
		assertTrue(t2InARow("overflow-wrap: break-word") > 100);
	}

	/**
	 * Text in an inline with a frame breaks too, as in Chrome, and nothing runs over the next item (reviews of the fix):
	 * the line put the closing border of MM after both M's, or kept MM with the border that opens the i after them, past
	 * the min-content width. SnpEff's code names with padding broke in Chrome and stayed whole when framed inlines did not
	 * break at all, and a column of its table went off the page. In 20pt Times, M is 17.78pt, W 18.88pt and i 5.56pt.
	 */
	public void testFramedInlinesBreakWithinTheItem() throws Exception {
		assertWithinTheItem("<span style=\"border-right: 20pt solid\">M</span>", "M", 17.78 + 20);
		assertEquals(2, assertWithinTheItem("<span style=\"border-right: 20pt solid\">MM</span>", "M", 17.78 + 20));
		// The border that opens the i goes to the next line with it, as in Chrome: the item is as wide as the two
		final String opening = "W<span style=\"border-left: 20pt solid\">i</span>";
		assertWithinTheItem(opening, "W", 18.88);
		assertWithinTheItem(opening, "i", 5.56);
		assertEquals(20 + 5.56, pos(page(".row { display: flex; width: 40pt; font: 20pt/24pt Times-Roman }",
				"<div class=\"row\"><div style=\"overflow-wrap: anywhere\">" + opening + "</div><div>T2</div></div>"),
				"T2")[0], 0.01);
		final String padded = "<span style=\"padding: 0 5pt\">MMMM</span>";
		assertEquals(4, assertWithinTheItem(padded, "M", 17.78));
		// As wide as in Chrome: the padding with the first M, or with the last
		final String css = ".row { display: flex; width: 40pt; font: 20pt/24pt Times-Roman }";
		assertEquals(17.78 + 5, pos(page(css, "<div class=\"row\"><div style=\"overflow-wrap: anywhere\">" + padded
				+ "</div><div>T2</div></div>"), "T2")[0], 0.01);
		// The closing border has its room on the last line after the inline breaks onto a second: MM, M, and M with the
		// border, as in Chrome
		assertEquals(2, assertWithinTheItem("<span style=\"border-right: 20pt solid\">MMMM</span>", "M", 17.78));
		// The line breaks before the border that opens the i where it does not fit, as before a character
		assertEquals(2, assertWithinTheItem("<span style=\"padding-left: 1pt\">MM<span style=\"border-left: 20pt solid\">"
				+ "i</span></span>", "M", 17.78));
		// A child of white-space: nowrap goes to a line of its own with the characters it holds where they do not fit
		// after the ones before it
		assertWithinTheItem("<span style=\"padding: 0 5pt\">MM<span style=\"white-space: nowrap; border-right: 4pt solid\">"
				+ "MM</span></span>", "MM", 35.56);
	}

	/** The closing border of a line going from bottom to top is at its top (a review of the fix). */
	public void testFramedInlineBreaksBottomToTop() throws Exception {
		final String page = page(".row { display: flex; writing-mode: sideways-lr; width: 100pt; height: 40pt;"
				+ " font: 20pt/24pt Times-Roman }", "<div class=\"row\"><div style=\"overflow-wrap: anywhere\">"
						+ "<span style=\"border-top: 20pt solid\">MM</span></div><div>T2</div></div>");
		final Matcher m = Pattern.compile("Text\\[\"M\"").matcher(page);
		int columns = 0;
		while (m.find()) {
			++columns;
		}
		assertEquals(page, 2, columns);
	}

	/**
	 * A link that holds only the number of a {@code target-counter()} keeps the line-height it sets, as it does with
	 * the number in its text (a review of the fix): the line of 40pt went 10pt, and the next line onto the one beside it.
	 */
	public void testTargetCounterKeepsTheLineHeightOfItsLink() throws Exception {
		final String css = "body { font: 10pt/10pt Times-Roman } a { line-height: 40pt }";
		final double slot = pos(page(css + "a::after { content: target-counter(attr(href), page) }",
				"<div id=\"p\"><a href=\"#p\"></a></div>NEXT"), "NEXT")[1];
		final double text = pos(page(css + "a::after { content: \"1\" }", "<div id=\"p\"><a href=\"#p\"></a></div>NEXT"),
				"NEXT")[1];
		assertEquals(text, slot, 0.01);
		assertTrue("40pt の行: " + slot, slot >= 40 - 0.01);
	}

	/**
	 * A footnote call does not take the line-height of its note, which it inherits, but the inline round it keeps its
	 * own (a review of the fix).
	 */
	public void testFootnoteCallInALineHeightSpan() throws Exception {
		final String css = "body { font: 10pt/10pt Times-Roman } .fn { float: footnote; line-height: 30pt }";
		assertTrue(pos(page(css, "<div><span class=\"fn\">NOTE</span></div>NEXT"), "NEXT")[1] < 30);
		assertTrue(pos(page(css, "<div><span style=\"line-height: 40pt\"><span class=\"fn\">NOTE</span></span></div>NEXT"),
				"NEXT")[1] >= 40 - 0.01);
	}

	/**
	 * An inline aligned to the top or the bottom of the line keeps the line as tall as its line-height (a review of the
	 * fix): an image in a span of line-height: 40pt and vertical-align: bottom left a line of 13pt.
	 */
	public void testTopAndBottomInlinesKeepTheirLineHeight() throws Exception {
		for (final String align : new String[] { "top", "bottom" }) {
			final double next = pos(page("body { font: 10pt/10pt Times-Roman } span { line-height: 40pt; vertical-align: "
					+ align + " } img { width: 8pt; height: 8pt }", "<div><span><img src=\"" + PNG
							+ "\"></span></div>NEXT"), "NEXT")[1];
			assertEquals(align, 40, next, 0.01);
		}
	}

	/**
	 * A word that breaks anywhere breaks as it does without a span of white-space: nowrap at its end, even an empty one
	 * (a review of the fix, 2026-12-12): the word counted whole for the min-content width, all fourteen M's on one line,
	 * and the next item went off the page at 248.92pt. In a table too.
	 */
	public void testLongWordBeforeAnEmptyNowrapSpan() throws Exception {
		final String word = "MMMMMMMMMMMMMM<span style=\"white-space: nowrap\"></span>";
		assertEquals(14, assertWithinTheItem(word, "M", 17.78));
		final String page = page("table { width: 40pt; font: 20pt/24pt Times-Roman }",
				"<table><tr><td style=\"overflow-wrap: anywhere\">" + word + "</td><td>T2</td></tr></table>");
		assertTrue(page, pos(page, "T2")[0] < 40);
		// The nowrap MM in a span with an opening border goes to the next line with the border, where they do not fit
		// after MM: the border had broken off the run of the word, the MM stayed with it, and the line with the four M's
		// ran over the next item
		assertEquals(2, assertWithinTheItem("MM<span style=\"border-left: 6pt solid\"><span style=\"white-space: nowrap\">"
				+ "MM</span></span>", "MM", 35.56));
		// Nor an empty span with a border at each side
		assertWithinTheItem("MM<span style=\"border-left: 6pt solid; border-right: 20pt solid\"></span>", "M", 17.78);
	}

	/**
	 * A negative margin that closes an inline makes no room on the lines before its last (a review of the fix): each
	 * line took a character more than it holds, MM on the third over the next item. As in Chrome, the last line holds
	 * MM, which the margin pulls in.
	 */
	public void testNegativeClosingMarginMakesNoRoomBeforeTheLastLine() throws Exception {
		final String page = page(".row { display: flex; width: 52.22pt; font: 20pt/24pt Times-Roman }",
				"<div class=\"row\"><div style=\"overflow-wrap: anywhere\"><span style=\"margin-right: -9pt\">MMMMMMMM"
						+ "</span></div><div>T2</div></div>");
		assertEquals(page, 6, count(page, "Text\\[\"M\""));
		assertEquals(page, 1, count(page, "Text\\[\"MM\""));
	}

	/**
	 * An opening border after the first character of a block is measured against the width of its line (a review of
	 * the fix): before the line was placed it had none, and M with MMMMM in a span with a border of 1pt took three lines
	 * of 55pt instead of two.
	 */
	public void testOpeningFrameOnTheFirstLine() throws Exception {
		final String page = page("", "<div style=\"width: 55pt; overflow-wrap: anywhere; font: 20pt/24pt Times-Roman\">"
				+ "M<span style=\"border-left: 1pt solid\">MMMMM</span></div>NEXT");
		assertEquals(page, 48, pos(page, "NEXT")[1], 0.01);
	}

	/**
	 * A word may break before an opening frame after a child of white-space: nowrap, as the min-content width counts
	 * (a review of the fix, 2026-12-12): a nowrap M and a nowrap MM with a border after it stayed on one line, and the
	 * MM went under the next item.
	 */
	public void testBreakBeforeAFrameAfterANowrapChild() throws Exception {
		assertEquals(1, assertWithinTheItem("M<span style=\"white-space: nowrap\">M</span><span style=\"white-space:"
				+ " nowrap; border-left: 6pt solid\">MM</span>", "MM", 35.56));
	}

	/**
	 * An absolute box after a word broken where only the fallback breaks it goes after the lines of the word (a review
	 * of the fix): the line was measured as one before it closed, and ABS went onto the second line, over MMM.
	 */
	public void testAbsoluteAfterAFallbackBreak() throws Exception {
		final String page = page("", "<div style=\"width: 55pt; overflow-wrap: anywhere; font: 20pt/24pt Times-Roman\">"
				+ "MM<span style=\"white-space: nowrap\">MM</span><span style=\"position: absolute; display: block\">ABS"
				+ "</span></div>");
		assertEquals(page, 48, pos(page, "ABS")[1], 0.01);
	}

	/**
	 * An image aligned to the top of the line stays at its top when an inline aligned to the bottom makes the line
	 * taller, and one aligned to the bottom at its bottom (a review of the fix): the line grew after its content was
	 * placed, and the image at the top went 29pt down.
	 */
	public void testImagesAtTheTopAndBottomOfAGrownLine() throws Exception {
		final String css = "body { font: 10pt/10pt Times-Roman } img { width: 12pt; height: 8pt } span { line-height: 40pt }";
		final String image = "<img src=\"" + PNG + "\">";
		final Matcher top = Pattern.compile("x=0.00 y=(-?[\\d.]+) AbsoluteRectFrame\\[w=12.00 h=8.00").matcher(page(css,
				"<div><img style=\"vertical-align: top\" src=\"" + PNG + "\"><span style=\"vertical-align: bottom\">" + image
						+ "</span></div>NEXT"));
		assertTrue(top.find());
		assertEquals(0, Double.parseDouble(top.group(1)), 0.01);
		final Matcher bottom = Pattern.compile("x=0.00 y=(-?[\\d.]+) AbsoluteRectFrame\\[w=12.00 h=8.00").matcher(page(css,
				"<div><img style=\"vertical-align: bottom\" src=\"" + PNG + "\"><span style=\"vertical-align: top\">" + image
						+ "</span></div>NEXT"));
		assertTrue(bottom.find());
		assertEquals(32, Double.parseDouble(bottom.group(1)), 0.01);
	}

	/**
	 * A word that fits on the line before the space after it does not break (a review of the fix, 2026-12-12): the
	 * fallback for a line with no opportunity that fits counted the space, and break-word broke the next word as M and
	 * M MM, or of as o and f in a paragraph.
	 */
	public void testTrailingSpaceDoesNotBreakTheWord() throws Exception {
		final String page = page("", "<div style=\"width: 38pt; overflow-wrap: break-word; font: 20pt/24pt Times-Roman\">"
				+ "MM MM</div>");
		assertEquals(page, 2, count(page, "x=0.00 y=[\\d.]+ Text\\[\"MM\""));
	}

	/**
	 * A word breaks at the start of a run after a child of white-space: nowrap, as the min-content width counts (review 6
	 * of the fix, 2026-12-12): 1920×1080 with the numbers nowrap stayed on one line, and the second number went under
	 * the next item.
	 */
	public void testBreakAtTheStartOfARunAfterANowrapChild() throws Exception {
		assertEquals(2, assertWithinTheItem("<span style=\"white-space: nowrap\">MM</span>W<span style=\"white-space:"
				+ " nowrap\">MM</span>", "MM", 35.56));
	}

	/**
	 * The closing padding of a code name has no room on the lines before its last (review 6 of the fix): each line took a
	 * character less, and parseOptions took three lines of 47pt instead of two, parseO and ptions as in Chrome.
	 */
	public void testClosingPaddingOnlyOnTheLastLine() throws Exception {
		final String page = page("", "<div style=\"width: 47pt; overflow-wrap: anywhere; font: 12pt/16pt Courier\"><code"
				+ " style=\"font: inherit; padding: 0 3pt\">parseOptions</code></div>NEXT");
		assertEquals(page, 32, pos(page, "NEXT")[1], 0.01);
		pos(page, "parseO");
	}

	/**
	 * An absolute box after a word that the fallback breaks onto more than two lines goes after the last (review 6 of the
	 * fix): the measurement closed one line and put the rest on one, and New went over 4kg.
	 */
	public void testAbsoluteAfterTwoFallbackBreaks() throws Exception {
		final String page = page(".row { display: flex; width: 80pt; font: 12pt/16pt Courier }",
				"<div class=\"row\"><div style=\"overflow-wrap: anywhere\">X 1234<span style=\"white-space: nowrap\">kg"
						+ "</span><span style=\"position: absolute; display: block\">New</span></div><div style=\"flex-basis:"
						+ " 65pt\">HD</div></div>");
		assertEquals(page, 32, pos(page, "4")[1], 0.01);
		assertEquals(page, 48, pos(page, "New")[1], 0.01);
	}

	/**
	 * The fallback does not break after an outside list marker alone (review 7 of the fix): 1. went on a line of its own,
	 * and #12345 with the nowrap number after it on the next.
	 */
	public void testNoFallbackBreakAfterTheMarkerAlone() throws Exception {
		final String page = page("", "<ol style=\"width: 47pt; margin: 0; padding-left: 30pt; overflow-wrap: anywhere;"
				+ " font: 12pt/16pt Courier\"><li>#<span style=\"white-space: nowrap; padding-right: 6pt\">12345</span></li>"
				+ "<li>Paid</li></ol>");
		assertEquals(page, 16, pos(page, "Paid")[1], 0.01);
	}

	/**
	 * An absolute box after the lines of a word broken beside a float, where the next line is wider (review 7 of the
	 * fix): the measurement broke the second line at the width of the first, and NEW went a line too far, over NEXT.
	 */
	public void testAbsoluteAfterABreakBesideAFloat() throws Exception {
		final String page = page("", "<div style=\"width: 80pt; overflow-wrap: anywhere; font: 12pt/16pt Courier\"><div"
				+ " style=\"float: right; width: 45pt\">PIC</div>X 1234<span style=\"white-space: nowrap\">kg</span><div"
				+ " style=\"position: absolute\">NEW</div></div>");
		assertEquals(page, 32, pos(page, "NEW")[1], 0.01);
	}

	/**
	 * The closing padding of a link left at the start of the next line by a break after its space does not break the
	 * next link (review 7 of the fix): Next broke as Nex and t, where it holds without the padding, as in 19216.
	 */
	public void testClosingFrameAtTheStartOfALine() throws Exception {
		final String page = page("a { padding-right: 5pt }", "<div style=\"width: 38pt; overflow-wrap: anywhere; font:"
				+ " 12pt/16pt Courier\"><a>Prev </a><a>Next</a></div>END");
		pos(page, "Next");
		assertEquals(page, 32, pos(page, "END")[1], 0.01);
	}

	private static int count(final String page, final String regex) {
		final Matcher m = Pattern.compile(regex).matcher(page);
		int count = 0;
		while (m.find()) {
			++count;
		}
		return count;
	}

	/**
	 * Where each of the token's lines in the content, in a narrow flex row with {@code overflow-wrap: anywhere}, ends
	 * (the token's start and the given advance) before the next item; how many lines it was on.
	 */
	private static int assertWithinTheItem(final String content, final String token, final double advance)
			throws Exception {
		final String page = page(".row { display: flex; width: 40pt; font: 20pt/24pt Times-Roman }",
				"<div class=\"row\"><div style=\"overflow-wrap: anywhere\">" + content + "</div><div>T2</div></div>");
		final double next = pos(page, "T2")[0];
		final Matcher m = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"" + Pattern.quote(token) + "\"")
				.matcher(page);
		int lines = 0;
		while (m.find()) {
			++lines;
			assertTrue(content + "\n" + page, Double.parseDouble(m.group(1)) + advance <= next + 0.01);
		}
		assertTrue(page, lines > 0);
		// Nor the frames of the inlines
		final Matcher frame = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) AbsoluteRectFrame\\[w=([\\d.]+)").matcher(page);
		while (frame.find()) {
			assertTrue(content + "\n" + page,
					Double.parseDouble(frame.group(1)) + Double.parseDouble(frame.group(3)) <= next + 0.01);
		}
		return lines;
	}

	/** Nor between a character and a span of {@code white-space: nowrap} after it, where the line does not break. */
	public void testNoBreakBeforeANowrapSpan() throws Exception {
		assertSameAsPlain("M<span style=\"white-space: nowrap\">MM</span>");
	}

	/**
	 * A character that starts a line has no pair kerning with the one before (a review of the fix): AW in 50pt Times
	 * breaks into A and W, and the next item starts after the whole W (944 of 1000, 47.2pt), not 4.5pt into it.
	 */
	public void testKerningUndoneAtTheBreak() throws Exception {
		final String page = page(".row { display: flex; width: 60pt; font: 50pt/60pt Times-Roman }",
				"<div class=\"row\"><div style=\"overflow-wrap: anywhere\">AW</div><div>T2</div></div>");
		assertTrue(page, pos(page, "T2")[0] >= pos(page, "W")[0] + 47.2 - 0.01);
	}

	/** The next item after the content in a narrow flex row starts where it does without anywhere. */
	private static void assertSameAsPlain(final String content) throws Exception {
		final String css = ".row { display: flex; width: 40pt; font: 20pt/24pt Times-Roman }";
		final double plain = pos(page(css, "<div class=\"row\"><div>" + content + "</div><div>T2</div></div>"), "T2")[0];
		final double anywhere = pos(page(css, "<div class=\"row\"><div style=\"overflow-wrap: anywhere\">" + content
				+ "</div><div>T2</div></div>"), "T2")[0];
		assertEquals(content, plain, anywhere, 0.01);
	}

	/** Where lines do not wrap, nothing breaks. */
	public void testAnywhereWithoutWrapping() throws Exception {
		assertTrue(t2InARow("overflow-wrap: anywhere; white-space: nowrap") > 100);
	}

	/** Where the item after a word of thirty M's starts, in a flex row of 60pt. */
	private static double t2InARow(final String wrap) throws Exception {
		return pos(page(".row { display: flex; width: 60pt } .w { " + wrap + " }",
				"<div class=\"row\"><div class=\"w\">" + "M".repeat(30) + "</div><div>T2</div></div>"), "T2")[0];
	}

	private static double[] pos(final String page, final String token) {
		final Matcher m = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"" + Pattern.quote(token) + "\"")
				.matcher(page);
		assertTrue(page, m.find());
		return new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
	}

	private static String page(final String css, final String body) throws Exception {
		return Files.readString(new File(render("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: 222pt 462pt; margin: 10pt } body { margin: 0; font: 7pt/8.5pt serif }" + css
				+ "</style></head><body>" + body + "</body></html>"), "page-0001.txt").toPath(), StandardCharsets.UTF_8);
	}

	/** The directory of the dumped pages. */
	private static File render(final String html) throws Exception {
		final File dir = Files.createTempDirectory("round45").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return dir;
	}

	/** Picks the dumped pages out of the directory. */
	private enum Dump implements java.io.FilenameFilter {
		PAGE;

		@Override
		public boolean accept(final File dir, final String name) {
			return name.startsWith("page-") && name.endsWith(".txt");
		}
	}
}
