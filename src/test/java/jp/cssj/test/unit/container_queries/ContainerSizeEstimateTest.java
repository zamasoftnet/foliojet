package jp.cssj.test.unit.container_queries;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * The inline size of a query container is estimated from the styles before layout (2026-10-11): one pass gives the
 * same answer as several. A block of auto width fills its containing block less its margins, borders and padding,
 * percentages resolve, the root sits in the configured page area; a float of auto width is not known, and a query
 * against it does not hold. The default page is 300pt wide. The default query asks for 200pt (199pt to 201pt).
 */
public class ContainerSizeEstimateTest extends TestCase {
	private static final String QUERY = "(min-width: 199pt) and (max-width: 201pt)";

	/** 300pt less 20pt + 20pt of padding and a 10pt border is 250pt; 20% of it as a margin leaves 200pt. */
	private static final String PADDED = "<div style=\"padding: 0 20pt; border-left: 10pt solid\"><div class=\"c\" "
			+ "style=\"margin-right: 20%\"><div class=\"t\"></div></div></div>";

	public void testAutoWidthInPadding() throws Exception {
		assertEquals("yes", text(PADDED, "1", "0"));
	}

	public void testPercentageWidth() throws Exception {
		assertEquals("yes", text("<div style=\"width: 250pt\"><div class=\"c\" style=\"width: 80%\"><div class=\"t\">"
				+ "</div></div></div>", "1", "0"));
	}

	public void testBorderBoxWidth() throws Exception {
		assertEquals("yes", text("<div class=\"c\" style=\"width: 220pt; padding: 0 10pt; box-sizing: border-box\">"
				+ "<div class=\"t\"></div></div>", "1", "0"));
	}

	public void testStretchedColumnItem() throws Exception {
		// A flex item stretched across a column fills it: 300pt less 50pt of padding each side
		assertEquals("yes", text("<div style=\"display: flex; flex-direction: column; padding: 0 50pt\"><div class=\"c\">"
				+ "<div class=\"t\"></div></div></div>", "1", "0"));
	}

	public void testFloatOfColumnItemIgnored() throws Exception {
		// float does not apply to a flex item: stretched across the column, it fills it
		assertEquals("yes", text("<div style=\"display: flex; flex-direction: column; padding: 0 50pt\"><div class=\"c\" "
				+ "style=\"float: left\"><div class=\"t\"></div></div></div>", "1", "0"));
	}

	/** The hero is a block inside the slide (2026-12-19, real-site round 72, sensicomfort.com). */
	private static String slide(final String style, final String query) throws Exception {
		return text("<div><div style=\"display: flex\"><div style=\"" + style + "\"><div class=\"c\">"
				+ "<div class=\"t\"></div></div></div></div></div>", "1", "0", query);
	}

	public void testFixedRowSlide() throws Exception {
		assertEquals("yes", slide("flex: 0 0 100%; min-width: 0", "(width >= 300pt)"));
	}

	public void testHalfWidthRowSlide() throws Exception {
		assertEquals("yes", slide("flex: 0 0 50%; min-width: 0", "(width >= 149pt) and (width <= 151pt)"));
	}

	public void testAutoBasisInReverseRow() throws Exception {
		// The auto basis takes width. The 220pt maximum includes 20pt of padding.
		assertEquals("yes", text("<div style=\"display: flex; flex-direction: row-reverse\"><div class=\"c\" "
				+ "style=\"flex: none; width: 80%; overflow-x: hidden; max-width: 220pt; padding: 0 10pt; "
				+ "box-sizing: border-box\"><div class=\"t\"></div></div></div>", "1", "0"));
	}

	public void testGrowingRowSlideNotKnown() throws Exception {
		assertEquals("no", slide("flex: 1; min-width: 0", "(width >= 0pt)"));
	}

	public void testAutoMinimumRowSlide() throws Exception {
		// All of these are as wide as the row in Chrome, whose content is narrower (known since 2026-12-25)
		assertEquals("yes", slide("flex: 0 0 100%; min-width: auto; overflow-x: visible", "(width >= 0pt)"));
		assertEquals("yes", slide("flex: 0 0 100%", "(width >= 0pt)"));
		// overflow: clip is not a scroll container and keeps the automatic minimum (codex review, 2026-12-19)
		assertEquals("yes", slide("flex: 0 0 100%; overflow: clip", "(width >= 0pt)"));
		// initial and unset are auto (2026-12-24: they counted as a declared 0)
		assertEquals("yes", slide("flex: 0 0 100%; min-width: 0; min-width: initial", "(width >= 0pt)"));
		assertEquals("yes", slide("flex: 0 0 100%; min-width: 0; min-inline-size: unset", "(width >= 0pt)"));
	}

	public void testOtherAxisScrollContainerRowSlide() throws Exception {
		// overflow-y: hidden makes the x axis auto too: a scroll container, with no automatic minimum
		assertEquals("yes", slide("flex: 0 0 100%; overflow-y: hidden", "(width >= 300pt)"));
	}

	/** A card in a 400pt grid (2026-12-20, driffle.com). */
	private static String grid(final String columns, final String item, final String query) throws Exception {
		return text("<div style=\"display: grid; grid-template-columns: " + columns + "\"><div class=\"c\" style=\""
				+ item + "\"><div class=\"t\"></div></div></div>", "1", "0", query, "400pt");
	}

	public void testGridCard() throws Exception {
		final String columns = "repeat(2, minmax(0, 1fr)); gap: 12pt";
		assertEquals("yes", grid(columns, "", "(width: 194pt)"));
		assertEquals("yes", grid(columns, "padding: 0 4pt; box-sizing: border-box", "(width: 186pt)"));
	}

	public void testGridAutoRepeat() throws Exception {
		assertEquals("yes", grid("repeat(auto-fill, minmax(150pt, 1fr)); gap: 20pt", "", "(width: 190pt)"));
		// Count both tracks even though auto-fit can collapse the empty one in layout.
		assertEquals("yes", grid("repeat(auto-fit, minmax(150pt, 1fr)); gap: 5%", "", "(width: 190pt)"));
		assertEquals("yes", grid("repeat(auto-fill, 150pt); gap: 20pt", "", "(width: 150pt)"));
	}

	public void testGridColumnSpan() throws Exception {
		// Two shares of 380pt and the gap between them.
		assertEquals("yes", grid("1fr 1fr 1fr; gap: 10pt", "grid-column: span 2",
				"(width >= 263.33pt) and (width <= 263.34pt)"));
		assertEquals("yes", grid("repeat(3, 25%); gap: 10pt", "grid-column: 2 / -1", "(width: 210pt)"));
	}

	public void testGridJustification() throws Exception {
		final String columns = "repeat(2, minmax(60%, 1fr)); justify-items: center";
		assertEquals("no", grid(columns, "", "(width >= 0pt)"));
		assertEquals("yes", grid(columns, "justify-self: stretch", "(width: 240pt)"));
		assertEquals("yes", grid(columns, "width: 50%", "(width: 120pt)"));
	}

	public void testGridColumnWeights() throws Exception {
		assertEquals("yes", grid("2fr 2fr", "", "(width: 200pt)"));
		assertEquals("no", grid("2fr 1fr", "", "(width >= 0pt)"));
	}

	/** Cases from the codex review (2026-12-20), measured in Chrome 160 with the widths scaled to the 400pt grid. */
	public void testGridReviewCases() throws Exception {
		// One column of minmax(480pt, 1fr) keeps its minimum
		assertEquals("yes", grid("repeat(auto-fill, minmax(480pt, 1fr))", "", "(width: 480pt)"));
		// Flex factors summing to less than 1 take that part of the free space
		assertEquals("yes", grid(".25fr .25fr", "", "(width: 100pt)"));
		// Auto margins do not stretch
		assertEquals("no", grid("200pt 200pt", "margin: 0 auto; min-width: 60pt", "(width >= 0pt)"));
		// Named lines, implicit columns, column-first placement and distributed space are not known
		assertEquals("no", grid("[a] 200pt 200pt [b]", "grid-column: a / b", "(width >= 0pt)"));
		assertEquals("no", grid("200pt 200pt; grid-auto-columns: 80pt", "grid-column: 3 / 4", "(width >= 0pt)"));
		assertEquals("no", grid("200pt 200pt; grid-auto-columns: 80pt", "grid-column: span 3", "(width >= 0pt)"));
		assertEquals("no", grid("200pt 200pt; grid-auto-columns: 80pt", "grid-column: -4 / -3", "(width >= 0pt)"));
		assertEquals("no", grid("200pt 200pt; grid-auto-flow: column", "", "(width >= 0pt)"));
		assertEquals("no", grid("100pt 100pt; justify-content: space-between", "grid-column: 1 / -1",
				"(width >= 0pt)"));
		// Within the explicit grid
		assertEquals("yes", grid("100pt 100pt; justify-content: space-between", "grid-column: 2", "(width: 100pt)"));
		assertEquals("yes", grid("1fr 1fr 1fr", "grid-column: 2 / span 2",
				"(width >= 266.66pt) and (width <= 266.67pt)"));
		assertEquals("no", grid("1fr 1fr 1fr", "grid-column: 3 / span 2", "(width >= 0pt)"));
	}

	public void testAbsolutePlacedInGrid() throws Exception {
		// The containing block is the grid area: 200pt in Chrome, not the 400pt padding box
		assertEquals("no", text("<div style=\"display: grid; grid-template-columns: 200pt 200pt; position: relative; "
				+ "height: 60pt\"><div class=\"c\" style=\"position: absolute; grid-column: 2 / 3; left: 0; right: 0; "
				+ "top: 0\"><div class=\"t\"></div></div></div>", "1", "0", "(width >= 0pt)", "400pt"));
		assertEquals("yes", text("<div style=\"display: grid; grid-template-columns: 200pt 200pt; position: relative; "
				+ "height: 60pt\"><div class=\"c\" style=\"position: absolute; left: 0; right: 0; top: 0\">"
				+ "<div class=\"t\"></div></div></div>", "1", "0", "(width: 400pt)", "400pt"));
	}

	private static String absolute(final String style, final String query) throws Exception {
		return text("<div style=\"position: relative; width: 300pt; padding: 10pt; height: 60pt\">"
				+ "<div class=\"c\" style=\"position: absolute; top: 0; " + style + "\"><div class=\"t\"></div>"
				+ "</div></div>", "1", "0", query, "400pt");
	}

	public void testAbsoluteInPaddingBox() throws Exception {
		assertEquals("yes", absolute("left: 0; right: 0", "(width: 320pt)"));
		assertEquals("yes", absolute("width: 50%", "(width: 160pt)"));
		assertEquals("yes", absolute("width: 200pt; max-width: 50%; padding: 0 5%; box-sizing: border-box",
				"(width: 128pt)"));
		assertEquals("no", absolute("left: 0", "(width >= 0pt)"));
	}

	public void testAbsoluteInGridItem() throws Exception {
		// The maximum leaves 140pt of content and 10% of the 200pt track on each side.
		assertEquals("yes", text("<div style=\"display: grid; grid-template-columns: 1fr 1fr\">"
				+ "<div style=\"position: relative; max-width: 140pt; padding: 10%; height: 60pt\">"
				+ "<div class=\"c\" style=\"position: absolute; top: 0; left: 10%; right: 10pt\">"
				+ "<div class=\"t\"></div></div></div></div>", "1", "0", "(width: 152pt)", "400pt"));
	}

	public void testFloatNotKnown() throws Exception {
		// Sized by its content in layout: not estimated, the query does not hold (Chrome: it would if 200pt wide)
		assertEquals("no", text("<div class=\"c\" style=\"float: left\"><div class=\"t\"></div><div style=\"width: "
				+ "200pt\"></div></div>", "1", "0"));
	}

	public void testAlgorithmSizedNotKnown() throws Exception {
		// A 200pt flex item is taken at its width, though this row shrinks it (Chrome 150pt)
		assertEquals("yes", text("<div style=\"display: flex\"><div class=\"c\" style=\"width: 200pt; min-width: 0\">"
				+ "<div class=\"t\"></div></div><div style=\"width: 200pt; min-width: 0\"></div></div>", "1", "0"));
		// A column that wraps splits its width, a block in a table sits in an anonymous cell: not estimated, the query
		// does not hold
		assertEquals("no", text("<div style=\"display: flex; flex-flow: column wrap; height: 20pt; padding: 0 50pt\">"
				+ "<div class=\"c\" style=\"flex: none; height: 20pt\"><div class=\"t\"></div></div>"
				+ "<div style=\"flex: none; height: 20pt\"></div></div>", "1", "0"));
		assertEquals("no", text("<div style=\"display: table; width: 200pt\"><div class=\"c\"><div class=\"t\"></div>"
				+ "</div></div>", "1", "0"));
	}

	public void testDocumentPageNotConsulted() throws Exception {
		// The configured margins are 36pt, the document's @page has none: the root is estimated in the configured page
		// area (228pt) as media queries take it, the container's 14pt margins leave 200pt (laid out 272pt wide)
		for (final String passes : new String[] { "1", "3" }) {
			assertEquals(passes, "yes", text("<style>@page { margin: 0 }</style><div class=\"c\" "
					+ "style=\"margin: 0 14pt\"><div class=\"t\"></div></div>", passes, "36pt"));
		}
	}

	public void testSameInSeveralPasses() throws Exception {
		assertEquals("yes", text(PADDED, "3", "0"));
	}

	/** The text of the query's generated content. */
	private static String text(final String body, final String passes, final String margins) throws Exception {
		return text(body, passes, margins, QUERY);
	}

	private static String text(final String body, final String passes, final String margins, final String query)
			throws Exception {
		return text(body, passes, margins, query, "300pt");
	}

	private static String text(final String body, final String passes, final String margins, final String query,
			final String pageWidth) throws Exception {
		final File dir = Files.createTempDirectory("container-size-estimate").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "body { margin: 0 } .c { container-type: inline-size } .t::before { content: \"no\" } "
				+ "@container " + query + " { .t::before { content: \"yes\" } }</style></head><body>" + body
				+ "</body></html>",
				StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.property("output.page-width", pageWidth);
			session.property("output.page-height", "300pt");
			session.property("output.page-margins", margins);
			session.property("processing.pass-count", passes);
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final String list = Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
		return list.contains("Text[\"yes\"") ? "yes" : list.contains("Text[\"no\"") ? "no" : list;
	}
}
