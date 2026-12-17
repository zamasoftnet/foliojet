package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * A chain of margin-less blocks joined by {@code page-break-before: avoid} fills its pages (2026-10-09). The avoid
 * pushback of the body probes the block before the chain just before its end (FLAGS_AVOID_PROBE). At the start of the
 * page that block had no break keeping the avoids or widows, and left its first line alone on the page instead, page
 * after page (jp-wikisource: 41 18 1 1 38 4 1 39 38 lines). Now it stays whole and the body relaxes its avoid. The
 * page breaks are Chrome's.
 */
public class AvoidChainPageStartTest extends TestCase {
	private static final Pattern WORD = Pattern.compile("Text\\[\"([DT])(\\d\\d)");
	private static final Pattern LINE = Pattern.compile("Text\\[\"L(\\d\\d)");

	/** A paragraph before the chain: its last 2 lines (widows) go with the chain once, and only once. */
	public void testParagraphBeforeChainIsNotLeftLineByLine() throws Exception {
		final StringBuilder body = new StringBuilder("<p>HEAD</p><p>");
		for (int i = 0; i < 15; ++i) {
			body.append(String.format("%sL%02d line of the paragraph.", i == 0 ? "" : "<br>", i));
		}
		body.append("</p>");
		for (int i = 0; i < 30; ++i) {
			body.append(String.format("<dl><dt>T%02d</dt><dd>D%02d body</dd></dl>", i, i));
		}
		final List<String> pages = convert(body.toString());
		assertEquals("pages", 5, pages.size());
		final int[] linePage = new int[15];
		for (int p = 0; p < pages.size(); ++p) {
			final Matcher m = LINE.matcher(pages.get(p));
			while (m.find()) {
				linePage[Integer.parseInt(m.group(1))] = p;
			}
		}
		assertEquals("L00-L12 on page 1", 0, linePage[12]);
		assertEquals("L13 and L14 on page 2", 1, linePage[13]);
		assertEquals("L13 and L14 on page 2", 1, linePage[14]);
		assertTrue("the chain starts on page 2", pages.get(1).contains("Text[\"T00"));
	}

	/**
	 * A chain from the start of the page fills it: 4 pages, 20 lines each. Every break from the top of the page breaks an
	 * avoid, and the last of them is taken, between a dt and its dd (Chrome: T09 | D09, T19 | D19, T29 | D29;
	 * 2026-10-11, FLAGS_AVOID_SPENT; before, each dl moved whole).
	 */
	public void testChainOfDefinitionListsFillsPages() throws Exception {
		final StringBuilder body = new StringBuilder("<p>HEAD</p>");
		for (int i = 0; i < 30; ++i) {
			body.append(String.format("<dl><dt>T%02d</dt><dd>D%02d body</dd></dl>", i, i));
		}
		final List<String> pages = convert(body.toString());
		assertEquals("pages", 4, pages.size());
		final int[] termPage = new int[30];
		final int[] descPage = new int[30];
		Arrays.fill(termPage, -1);
		Arrays.fill(descPage, -1);
		for (int p = 0; p < pages.size(); ++p) {
			final Matcher m = WORD.matcher(pages.get(p));
			while (m.find()) {
				final int i = Integer.parseInt(m.group(2));
				if (m.group(1).equals("T")) {
					termPage[i] = p;
				} else {
					descPage[i] = p;
				}
			}
		}
		for (int i = 0; i < 30; ++i) {
			assertEquals("dt " + i, i / 10, termPage[i]);
			assertEquals("dd " + i, (i + 1) / 10, descPage[i]);
		}
	}

	/**
	 * Sections with break-inside: avoid, each ending in a heading with break-after: avoid, chain the whole page, and
	 * the avoid pushback of the body reaches its start. The break is the first one, before the section that does not
	 * fit, and no page is blank (2026-12-08, real-site round 21, uic.edu assessment rubrics: the first section was left
	 * alone and the remnant of its margin made a blank page, twice in the document; Chrome: 2 pages). The
	 * headings' white background matters: without it the second section was left alone instead (4 pages, none blank).
	 */
	public void testChainOfSectionsLeavesNoBlankPage() throws Exception {
		final StringBuilder body = new StringBuilder("<style>@page { size: A4; margin: 36pt }"
				+ " body { font: 12pt sans-serif } section { break-inside: avoid; margin-bottom: 45pt }"
				+ " h3 { break-after: avoid; margin: 0 0 8pt; font: 12pt sans-serif } h3 > div { height: 32pt; background: white }"
				+ " section::after { content: ''; display: block; clear: both } .text { height: 400pt }"
				+ " .following { height: 150pt }</style>");
		body.append("<section><h3><div>T01</div></h3><h3><div>T02</div></h3></section><section>");
		for (int i = 3; i <= 6; ++i) {
			body.append(String.format("<h3><div>T%02d</div></h3>", i));
		}
		body.append("</section><section><div class='text'>T07</div><h3><div>T08</div></h3></section>");
		for (int i = 9; i <= 11; ++i) {
			body.append(String.format("<section><div class='following'>T%02d</div></section>", i));
		}
		final List<String> pages = convert(body.toString());
		for (int p = 0; p < pages.size(); ++p) {
			assertTrue("page " + (p + 1) + " of " + pages.size() + " is blank", WORD.matcher(pages.get(p)).find());
		}
		assertTrue("pages: " + pages.size(), pages.size() <= 3);
	}

	private static final Pattern BLOCK = Pattern.compile("Text\\[\"B(\\d\\d)");

	/**
	 * Blocks that avoid breaks inside them and between them fill the page, breaking inside the block that crosses its
	 * end, as Chrome 160 does: 5, 4 and 1 blocks of 70pt on pages of 300pt (2026-12-16). The pushback walked back to
	 * the first block, which the start of the page lets split where the probe asks, 1pt before its end: one block on
	 * the first page and blank below it, the same on each page the chain began.
	 */
	public void testBlocksAvoidingBreaksFillThePage() throws Exception {
		final String blocks = blocks(10);
		final String inside = ".b { height: 70pt; break-inside: avoid; ";
		assertBlocksByPage("break-after", inside + "break-after: avoid }", blocks, "01 02 03 04 05", "06 07 08 09", "10");
		assertBlocksByPage("break-before", inside + "break-before: avoid }", blocks, "01 02 03 04 05", "06 07 08 09",
				"10");
		assertBlocksByPage("nested", inside + "break-after: avoid }", "<div>" + blocks + "</div>", "01 02 03 04 05",
				"06 07 08 09", "10");
		// Inside a table cell, a flex item and a grid item, split when their row is
		final String chain = ".b { height: 70pt; break-inside: avoid; break-after: avoid } ";
		assertBlocksByPage("cell", chain + "table { border-collapse: collapse } td { padding: 0 }",
				"<table><tr><td>" + blocks + "</td><td>X</td></tr></table>", "01 02 03 04 05", "06 07 08 09", "10");
		assertBlocksByPage("flex-item", chain + ".f { display: flex } .f > div { flex: 1 }",
				"<div class='f'><div>" + blocks + "</div><div>X</div></div>", "01 02 03 04 05", "06 07 08 09", "10");
		assertBlocksByPage("grid-item", chain + ".g { display: grid; grid-template-columns: 1fr 1fr }",
				"<div class='g'><div>" + blocks + "</div><div>X</div></div>", "01 02 03 04 05", "06 07 08 09", "10");
		// The chain begins on the second page, after a break it keeps
		assertBlocksByPage("chain-on-next-page", inside + "} .b:not(:nth-of-type(2)) { break-after: avoid }", blocks,
				"01 02", "03 04 05 06 07", "08 09 10");
	}

	/**
	 * Where the pushback reaches a first block that avoids breaks inside it, the avoids relax as for a move at the page
	 * start, in the same order (codex 2026-12-16): the probe of a parent's pushback is answered with the box whole, and
	 * a box too tall for a page is split inside. Chrome 160 breaks the same.
	 */
	public void testFirstBlockRelaxesAsAtThePageStart() throws Exception {
		assertBlocksByPage("probe-of-parent", ".w { break-after: avoid } .x { height: 30pt; break-inside: avoid;"
				+ " widows: 2 } .x1 { break-after: avoid } .big { height: 270pt; break-inside: avoid; background: #ccc }",
				"<div class='w'><div class='x x1'>B01 one<br>B01 two</div><div class='x'>B02 one<br>B02 two</div></div>"
						+ "<div class='big'>B03</div>",
				"01 01 02 02 03", "");
		// The display list keeps the text the slices clip, on both pages
		final List<String> tooTall = blocksByPage("h3 { font: 10pt/15pt serif; margin: 0; widows: 2; break-inside: avoid;"
				+ " break-after: avoid } .big { height: 400pt; overflow: hidden; break-inside: avoid; background: #ccc }",
				"<h3>B01 one<br>B01 two</h3><div class='big'>B02 top<div style='height: 300pt'></div>B02 bottom</div>");
		assertEquals("too-tall " + tooTall, 2, tooTall.size());
		assertTrue("too-tall " + tooTall, tooTall.get(0).startsWith("01 01 02"));
		// The first block overflows past the page in a float: the probe splits its lines (codex 2026-12-16; the
		// restart kept it whole and lost the lines below the page)
		final StringBuilder lines = new StringBuilder();
		for (int i = 1; i <= 24; ++i) {
			lines.append(i == 1 ? "" : "<br>").append(String.format("B%02d", i));
		}
		final List<String> overflow = blocksByPage("div { break-inside: avoid; break-after: avoid } .f { float: left;"
				+ " width: 100% } .a { height: 150pt } .bb { height: 60pt } .cc { height: 180pt }",
				"<div class='f'><div class='a'>" + lines + "</div><div class='bb'>B30</div><div class='cc'>B31</div></div>");
		// (the display list keeps the lines below the page, so look for the last one on the second page)
		assertEquals("overflow " + overflow, 2, overflow.size());
		assertTrue("overflow " + overflow, Arrays.asList(overflow.get(1).split(" ")).contains("24"));
	}

	private static String blocks(final int count) {
		final StringBuilder blocks = new StringBuilder();
		for (int i = 1; i <= count; ++i) {
			blocks.append(String.format("<div class='b'>B%02d</div>", i));
		}
		return blocks.toString();
	}

	private static void assertBlocksByPage(final String name, final String css, final String body,
			final String... expected) throws Exception {
		assertEquals(name, Arrays.asList(expected), blocksByPage(css, body));
	}

	/** The numbers of the blocks (B01...) of each page. */
	private static List<String> blocksByPage(final String css, final String body) throws Exception {
		final List<String> pages = convert("<style>" + css + "</style>" + body);
		final List<String> actual = new ArrayList<>();
		for (final String page : pages) {
			final StringBuilder numbers = new StringBuilder();
			final Matcher m = BLOCK.matcher(page);
			while (m.find()) {
				numbers.append(numbers.length() == 0 ? "" : " ").append(m.group(1));
			}
			actual.add(numbers.toString());
		}
		return actual;
	}

	private static List<String> convert(final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: 300pt 300pt; margin: 0 } body { margin: 0; font: 10pt/15pt serif }"
				+ " p, dl, dd, dt { margin: 0 } dl, dd { page-break-before: avoid }</style></head><body>" + body
				+ "</body></html>";
		final File dir = Files.createTempDirectory("avoid-chain-page-start").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final File[] dumps = dir.listFiles((d, name) -> name.startsWith("page-") && name.endsWith(".txt"));
		assertNotNull(dumps);
		Arrays.sort(dumps);
		final List<String> pages = new ArrayList<>();
		for (final File dump : dumps) {
			pages.add(Files.readString(dump.toPath(), StandardCharsets.UTF_8));
		}
		return pages;
	}
}
