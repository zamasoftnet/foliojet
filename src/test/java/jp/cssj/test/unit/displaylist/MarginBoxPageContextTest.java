package jp.cssj.test.unit.displaylist;

import java.util.List;

import junit.framework.TestCase;

/**
 * A page-margin box inherits from the page context (2026-12-24). The page context took no text property:
 * {@code @page { font: 12px serif }} was rejected as an unsupported property and the margin boxes kept 16px; their
 * own {@code text-transform}, {@code text-indent} and {@code visibility} did nothing. The root element does not
 * reach the page context (in Chrome it does): the folios of a vertical book stay horizontal.
 *
 * <p>
 * The page is 300pt wide with margins of 30pt unless a test sets them; the body text is 10pt/20pt sans-serif.
 * Positions are measured from the page area.
 * </p>
 */
public class MarginBoxPageContextTest extends TestCase {
	private static Css1224Harness.Output convert(final String css, final String body) throws Exception {
		return Css1224Harness.html("<!DOCTYPE html><html><head><style>@page{size:300pt 400pt;margin:30pt}"
				+ "body{margin:0;font:10pt/20pt sans-serif}p{margin:0}" + css + "</style></head><body>" + body
				+ "</body></html>");
	}

	private static double ascent(final Css1224Harness.Output out, final String text) {
		return Css1224Harness.run(out.page(1), text).ascent();
	}

	public void testFontShorthandOfThePageContext() throws Exception {
		final Css1224Harness.Output out = convert("@page{font:20pt/20pt sans-serif;@top-left{content:'MB'}}",
				"<p style='font-size:20pt'>BIG</p><p>small</p>");
		// the margin box was 16px
		assertEquals(ascent(out, "BIG"), ascent(out, "MB"), 0.001);
		assertEquals(out.messages().toString(), List.of(), out.messagesWith("font"));
	}

	public void testFontLonghandsAndInheritedTextProperties() throws Exception {
		final Css1224Harness.Output out = convert(
				"@page{font-size:20pt;line-height:20pt;font-family:sans-serif;text-transform:uppercase;letter-spacing:2pt;"
						+ "@top-left{content:'mb'}}",
				"<p style='font-size:20pt'>BIG</p>");
		assertEquals(ascent(out, "BIG"), ascent(out, "MB"), 0.001);
		assertEquals(out.messages().toString(), List.of(), out.messagesWith("Unsupported"));
	}

	/**
	 * Deliberate: the root element's font and writing mode do not reach the margin boxes. Chrome 160 hands both on;
	 * the folio of a vertical book would be set vertically unless every margin box said horizontal-tb.
	 */
	public void testRootElementDoesNotReachMarginBoxes() throws Exception {
		final String page = "@page{@top-left{content:'MB'}@bottom-right{content:counter(page)}}";
		final Css1224Harness.Output plain = convert(page, "<p>x</p>");
		for (final String root : new String[] { "html{font:30pt/40pt sans-serif;color:red;letter-spacing:5pt}",
				"body{font-size:30pt}", "html{writing-mode:vertical-rl}" }) {
			final Css1224Harness.Output out = convert(root + page, "<p>x</p>");
			for (final String text : new String[] { "MB", "1" }) {
				final Css1224Harness.Run expected = Css1224Harness.run(plain.page(1), text);
				final Css1224Harness.Run actual = Css1224Harness.run(out.page(1), text);
				assertEquals(root, expected.ascent(), actual.ascent(), 0.001);
				if (!root.contains("vertical")) {
					assertEquals(root, expected.x(), actual.x(), 0.01);
					assertEquals(root, expected.y(), actual.y(), 0.01);
				}
			}
			// horizontal text keeps the letters of a run on one line of the dump: "MB" is one run in each
		}
	}

	public void testBoxWinsOverPageContext() throws Exception {
		final Css1224Harness.Output out = convert("@page{font:20pt/20pt sans-serif;"
				+ "@top-left{content:'MB'}@top-right{content:'OWN';font-size:10pt}"
				+ "@bottom-left{content:'EM';font-size:0.5em}}", "<p style='font-size:20pt'>BIG</p><p>small</p>");
		assertEquals(ascent(out, "BIG"), ascent(out, "MB"), 0.001);
		assertEquals(ascent(out, "small"), ascent(out, "OWN"), 0.001);
		// half of the page context's 20pt (it was half of 16px)
		assertEquals(ascent(out, "small"), ascent(out, "EM"), 0.001);
	}

	public void testTextPropertiesOfTheBox() throws Exception {
		final Css1224Harness.Output out = convert("@page{@top-left{content:'abc';text-transform:uppercase}"
				+ "@bottom-left{content:'IND';text-indent:40pt}@bottom-right{content:'HID';visibility:hidden}}", "<p>x</p>");
		Css1224Harness.run(out.page(1), "ABC");
		// the box begins at the left of the page area: the indent was not applied
		assertEquals(40, Css1224Harness.run(out.page(1), "IND").x(), 0.01);
		assertFalse(out.pdfText(1), out.pdfText(1).contains("HID"));
		assertTrue(out.pdfText(1), out.pdfText(1).contains("IND"));
	}

	/** Chrome applies no effect of the box itself to a margin box; nor did the engine before. */
	public void testBoxEffectsStayOff() throws Exception {
		final Css1224Harness.Output plain = convert("@page{@top-left{content:'OP'}}", "<p>x</p>");
		final Css1224Harness.Output effects = convert(
				"@page{@top-left{content:'OP';opacity:0.5;transform:rotate(90deg);filter:blur(2px);zoom:2}}", "<p>x</p>");
		final Css1224Harness.Run expected = Css1224Harness.run(plain.page(1), "OP");
		final Css1224Harness.Run actual = Css1224Harness.run(effects.page(1), "OP");
		assertEquals(expected.x(), actual.x(), 0.01);
		assertEquals(expected.y(), actual.y(), 0.01);
		assertEquals(expected.ascent(), actual.ascent(), 0.001);
		assertTrue(effects.pdfText(1), effects.pdfText(1).contains("OP"));
	}

	public void testPageMarginInFontUnitsOfThePageContext() throws Exception {
		final Css1224Harness.Output out = convert("@page{font-size:20pt;margin:2em}p{background:#cde}"
				+ "@page lh{font:10pt/25pt serif;margin:2lh}.lh{page:lh}", "<p>x</p><p class='lh'>y</p>");
		// 300pt less two margins of 40pt and of 50pt (they were 2em of 16px: 252pt)
		assertEquals(out.page(1), 220, Css1224Harness.frames(out.page(1)).get(0)[2], 0.01);
		assertEquals(out.page(2), 200, Css1224Harness.frames(out.page(2)).get(0)[2], 0.01);
	}

	/** A box of explicit width keeps it and the automatic one beside it takes the rest (Chrome). */
	public void testAutoBoxTakesTheRestBesideAnExplicitOne() throws Exception {
		final Css1224Harness.Output out = convert("@page{@top-left{content:'L';background:#cde}"
				+ "@top-right{content:'R';width:100pt;background:#edc}}", "<p>x</p>");
		final List<double[]> frames = Css1224Harness.frames(out.page(1));
		assertEquals(out.page(1), 2, frames.size());
		// the page area is 240pt wide; the two shared it by their contents
		assertEquals(out.page(1), 140, frames.get(0)[2], 0.01);
		assertEquals(out.page(1), 100, frames.get(1)[2], 0.01);
	}

	/** Asserts that the first page has each of the words, as a reader extracts them. */
	private static void assertDrawn(final Css1224Harness.Output out, final String... words) throws Exception {
		final String text = out.pdfText(1);
		for (final String word : words) {
			assertTrue(word + " is not in: " + text, text.contains(word));
		}
	}

	private static final String LONG = "a title much longer than the whole edge of this page, set on more lines than one";

	/** A middle box as long as the edge left its neighbours no room: the folio was not in the PDF. */
	public void testBoxesBesideALongMiddleBoxAreDrawn() throws Exception {
		final String middle = "@top-center{content:'" + LONG + "'}";
		assertDrawn(convert("@page{@top-left{content:'LEFT'}" + middle + "@top-right{content:'P' counter(page)}}",
				"<p>x</p>"), "LEFT", "title", "P1");
		assertDrawn(convert("@page{" + middle + "@top-right{content:'P' counter(page)}}", "<p>x</p>"), "title", "P1");
		assertDrawn(convert("@page{@top-left{content:'LEFT'}@top-center{content:'MID';width:240pt}}", "<p>x</p>"), "LEFT",
				"MID");
		// the neighbours take the edge
		assertDrawn(convert("@page{@top-left{content:'LEFT';width:200pt}@top-center{content:'MID'}"
				+ "@top-right{content:'RIGHT';width:200pt}}", "<p>x</p>"), "LEFT", "MID", "RIGHT");
	}

	/** The long box makes room, on more lines, for the words of the others: they do not lie on each other. */
	public void testLongBoxMakesRoomForTheOthers() throws Exception {
		final String side = "background:#cde";
		assertApart(3, "@page{@top-left{content:'LEFT';" + side + "}@top-center{content:'" + LONG + "';" + side
				+ "}@top-right{content:'P' counter(page);" + side + "}}");
		assertApart(2, "@page{@top-left{content:'" + LONG + " and " + LONG + "';" + side
				+ "}@top-right{content:'P' counter(page);" + side + "}}");
		// a word or a width longer than the part of its box
		final String word = "content:'Donaudampfschifffahrtsgesellschaft';" + side;
		assertApart(2, "@page{font:10pt/20pt sans-serif;@top-left{content:'" + TITLE + "';" + side + "}@top-right{" + word
				+ "}}");
		assertApart(2, "@page{font:10pt/20pt sans-serif;@top-left{content:'LEFT';width:100pt;" + side
				+ "}@top-center{content:'" + TITLE + "';" + side + "}}");
	}

	/**
	 * A box that needs no more than a part of the edge keeps its line, and the long ones wrap. Between Japanese
	 * characters a line can break anywhere: the box beside a long title was one character wide.
	 */
	public void testShortBoxBesideALongOneKeepsItsLine() throws Exception {
		final String title = TITLE;
		final String chapter = "第一章序文";
		for (final String css : new String[] {
				"@top-left{content:'" + chapter + "'}@top-center{content:'" + title + "'}@top-right{content:'第12頁'}",
				"@top-left{content:'" + title + "'}@top-right{content:'" + chapter + "'}",
				"@top-left{content:'" + chapter + "'}@top-right{content:'" + title + "'}",
				"@top-left{content:'" + title + "'}@top-center{content:'" + chapter + "'}@top-right{content:'" + title + "'}" }) {
			final Css1224Harness.Output out = convert("@page{margin-top:120pt;font:10pt/20pt sans-serif;" + css + "}",
					"<p>x</p>");
			assertEquals(css, 1, Css1224Harness.runs(out.page(1)).stream().filter(run -> chapter.startsWith(run.text()))
					.mapToDouble(Css1224Harness.Run::y).distinct().count());
			assertTrue(css, out.pdfText(1).contains(chapter));
		}
		// 24 characters of 10pt go into the edge of 240pt. The box keeps its characters, one is left free, and the title
		// has the rest
		final String folio = "content:'第十二頁目'";
		assertFirstLine(18, "@top-left{content:'" + TITLE + "'}@top-right{" + folio + "}");
		assertFirstLine(18, "@top-left{" + folio + "}@top-right{content:'" + TITLE + "'}");
		assertFirstLine(12, "@top-center{content:'" + TITLE + "'}@top-right{" + folio + "}");
		assertFirstLine(24, "@top-center{content:'" + TITLE + "'}");
		// more than a part each: a third of the edge, a quarter with a middle box, and the rest by what they lack
		assertFirstLine(12, "@top-left{content:'" + TITLE + "'}@top-right{content:'" + "目".repeat(40) + "'}");
		assertFirstLine(8, "@top-center{content:'" + TITLE + "'}@top-right{content:'" + "目".repeat(40) + "'}");
		assertFirstLine(9, "@top-left{content:'" + TITLE.substring(0, 16) + "'}@top-right{content:'" + "目".repeat(40)
				+ "'}");
		assertFirstLine(11, "@top-center{content:'" + TITLE + "'}@top-right{content:'" + "目".repeat(6) + "'}");
		// contents that fit need no space between them
		assertFirstLine(14, "@top-center{content:'" + TITLE.substring(0, 14) + "'}@top-right{" + folio + "}");
	}

	private static final String TITLE = "長い題名".repeat(12);

	/** Asserts how many characters of {@link #TITLE} are on its first line, set in 10pt over an edge of 240pt. */
	private static void assertFirstLine(final int length, final String css) throws Exception {
		final String page = convert("@page{margin-top:120pt;font:10pt/20pt sans-serif;" + css + "}", "<p>x</p>").page(1);
		final Css1224Harness.Run line = Css1224Harness.runs(page).stream().filter(run -> TITLE.startsWith(run.text()))
				.findFirst().orElseThrow(() -> new AssertionError(page));
		assertEquals(css, length, line.text().length());
	}

	/** The lines of a vertical box in a side column wrap for the box below it. */
	public void testVerticalTitleLeavesRoomForTheFolio() throws Exception {
		final String title = "@right-top{writing-mode:vertical-rl;background:#cde;content:'" + "長い題名".repeat(12) + "'}";
		final Css1224Harness.Output out = convert("@page{font:10pt/12pt sans-serif;" + title
				+ "@right-bottom{background:#edc;content:'P' counter(page)}}", "<p>x</p>");
		final List<double[]> frames = Css1224Harness.frames(out.page(1));
		assertEquals(out.page(1), 2, frames.size());
		assertTrue(out.page(1), frames.get(0)[1] + frames.get(0)[3] <= frames.get(1)[1] + 0.01);
		assertDrawn(out, "P1");
	}

	private static void assertApart(final int boxes, final String css) throws Exception {
		final Css1224Harness.Output out = convert(css, "<p>x</p>");
		final List<double[]> frames = new java.util.ArrayList<>(Css1224Harness.frames(out.page(1)));
		assertEquals(out.page(1), boxes, frames.size());
		frames.sort(java.util.Comparator.comparingDouble(frame -> frame[0]));
		for (int i = 1; i < boxes; ++i) {
			assertTrue(out.page(1), frames.get(i - 1)[0] + frames.get(i - 1)[2] <= frames.get(i)[0] + 0.01);
		}
	}

	/** Without a middle box, the one beside a long title or an explicit size as large as the edge. */
	public void testBoxBesideALongOneIsDrawn() throws Exception {
		assertDrawn(convert("@page{@top-left{content:'" + LONG + " and " + LONG + "'}@top-right{content:'P' counter(page)}}",
				"<p>x</p>"), "title", "P1");
		for (final String width : new String[] { "240pt", "100%", "400pt" }) {
			assertDrawn(convert("@page{@top-left{content:'LEFT';width:" + width + "}@top-right{content:'RIGHT'}"
					+ "@bottom-left{content:'BL'}@bottom-right{content:'BR';width:" + width + "}}", "<p>x</p>"), "LEFT",
					"RIGHT", "BL", "BR");
		}
	}

	public void testBoxesBesideATallOneInASideColumnAreDrawn() throws Exception {
		final String lines = "m\\A ".repeat(20);
		assertDrawn(convert("@page{@left-top{content:'LT';height:340pt}@left-bottom{content:'LB'}"
				+ "@right-top{content:'RT'}@right-middle{content:'" + lines + "';white-space:pre;font:10pt/20pt sans-serif}"
				+ "@right-bottom{content:'RB'}}", "<p>x</p>"), "LT", "LB", "RT", "RB");
	}

	/** A leader is measured as its pattern once: it took the whole edge, and the box beside it was not drawn. */
	public void testLeaderLeavesRoomForTheBoxBesideIt() throws Exception {
		final Css1224Harness.Output out = convert("@page{@top-left{content:'LL' leader('.') 'LR'}@top-right{content:'RIGHT'}"
				+ "@bottom-left{content:'BL'}@bottom-center{content:'CL' leader('-') 'CR'}@bottom-right{content:'BR'}}",
				"<p>x</p>");
		assertDrawn(out, "LL", "LR", "RIGHT", "BL", "CL", "CR", "BR");
		// it leaves its neighbour more than its longest word: that stays on one line
		assertDrawn(convert("@page{@top-left{content:'LL' leader('.') 'LR'}@top-right{content:'TWO WORDS'}}", "<p>x</p>"),
				"TWO WORDS");
		// it still fills its box
		assertDrawn(out, "......");
		assertTrue(Css1224Harness.run(out.page(1), "RIGHT").x() > Css1224Harness.run(out.page(1), "LR").x());
	}

	/** The boxes of every page are made anew; an image that cannot be read is said once. */
	public void testUnreadableImageIsReportedOnce() throws Exception {
		final Css1224Harness.Output out = convert("@page{@top-left{content:url(no-such-image.png) 'T'}}"
				+ "p{break-after:page}", "<p>x</p><p>y</p><p>z</p>");
		assertTrue(out.pages().size() >= 3);
		assertEquals(out.messages().toString(), 1, out.messagesWith("no-such-image.png").size());
	}
}
