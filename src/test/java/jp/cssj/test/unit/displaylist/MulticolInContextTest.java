package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Multi-column containers taller than the page and multi-column containers of floats alone (2026-11-02).
 *
 * <p>
 * A multi-column container in a cell, a float or a grid item is balanced where the page is not known, to one height that
 * can pass the page. A page break cuts the last column only, so what the earlier columns held past the cut ran off the
 * paper: 63 words of 120 reached it. Its remainder in a cell was laid out in one column, with no page context to resume
 * in.
 * </p>
 *
 * <p>
 * Floats in columns are placed in the coordinates of one band, and only a line below them reaches a break. Without such a
 * line a multi-column container of floats stayed on its page, and balancing, which measures flows, put them all back in
 * the first column.
 * </p>
 */
public class MulticolInContextTest extends TestCase {
	private static final long WATCHDOG_MS = 60_000L;

	private static final double PAGE_WIDTH = 300, PAGE_HEIGHT = 200;

	private static final Pattern TEXT = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"([^\"]*)\" asc=");

	private static final Pattern FRAME = Pattern.compile("AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final Pattern TOKEN = Pattern.compile("T(\\d+)Z");

	private static final Pattern WORD = Pattern.compile("Text\\[\"(T\\d+)\"");

	private static final String WORDS = " word".repeat(18);

	private static String paragraphs(final int count) {
		final StringBuilder s = new StringBuilder();
		for (int i = 0; i < count; ++i) {
			s.append("<p>T").append(i).append('Z').append(WORDS).append("</p>");
		}
		return s.toString();
	}

	private static String floats(final int count, final String width) {
		final StringBuilder s = new StringBuilder();
		for (int i = 0; i < count; ++i) {
			s.append("<div style='float:left;width:").append(width).append("'><p>T").append(i).append('Z').append(WORDS)
					.append("</p></div>");
		}
		return s.toString();
	}

	private static String document(final String style, final String body) {
		return "<!DOCTYPE html><html xmlns=\"http://www.w3.org/1999/xhtml\" lang=\"en\"><head><meta charset=\"UTF-8\"/><style>"
				+ "@page { size: 300pt 200pt; margin: 0 } body { margin: 0; font: 10pt/12pt sans-serif } p { margin: 0 }"
				+ "td { padding: 0 } table { border-spacing: 0; width: 100% }" + style + "</style></head><body>" + body
				+ "</body></html>";
	}

	private static final String MULTICOL = "<div style='columns:2;column-gap:0'>";

	private static final String[][] HOSTS = { //
			{ "cell", "<table><tr><td>", "</td></tr></table>" }, //
			{ "cell-after-text", "<p>Lead</p><table><tr><td>", "</td></tr></table>" }, //
			{ "cell-with-rows", "<table><tr><td>Row</td></tr><tr><td>", "</td></tr><tr><td>Row</td></tr></table>" }, //
			{ "cell-with-head", "<table><thead><tr><th>Head</th></tr></thead><tbody><tr><td>", "</td></tr></tbody></table>" }, //
			{ "grid", "<div style='display:grid'>", "</div>" }, //
			{ "grid-two-tracks", "<div style='display:grid;grid-template-columns:0 1fr'><div></div>", "</div>" }, //
			{ "flex-two-items", "<div style='display:flex'><div style='width:0'></div><div style='flex:1'>", "</div></div>" }, //
			{ "float", "<div style='float:left;width:100%'>", "</div>" } };

	public void testLongMulticolStaysOnThePaperInReadingOrder() throws Exception {
		for (final String[] host : HOSTS) {
			final String name = "long-" + host[0];
			final List<String> pages = convertPages(name, document("", host[1] + MULTICOL + paragraphs(60) + "</div>" + host[2]));
			assertTrue(name + ": 頁をまたがない", pages.size() >= 3);
			assertReadingOrder(name, pages, 60, 2);
		}
	}

	public void testThreeColumnsStayOnThePaperInReadingOrder() throws Exception {
		final String name = "three-columns";
		final String html = document("", "<table><tr><td><div style='columns:3;column-gap:0'>" + paragraphs(90)
				+ "</div></td></tr></table>");
		assertReadingOrder(name, convertPages(name, html), 90, 3);
	}

	/** One paragraph has no block boundary to cut at: the columns are cut between its lines. */
	public void testOneLongParagraph() throws Exception {
		final String name = "one-paragraph";
		final StringBuilder p = new StringBuilder("<p>");
		for (int i = 0; i < 60; ++i) {
			p.append('T').append(i).append('Z').append(WORDS).append(' ');
		}
		final String html = document("", "<table><tr><td>" + MULTICOL + p + "</p></div></td></tr></table>");
		final List<String> pages = convertPages(name, html);
		assertEquals(name + ": 語の数", 60, tokens(name, pages, 2).size());
	}

	/** The box around the columns keeps one frame, cut at the pages, and what follows the table stays after it. */
	public void testFrameAndWhatFollows() throws Exception {
		final String name = "frame";
		final String html = document("", "<table><tr><td><div style='columns:2;column-gap:0;border:1pt solid;background:#eee'>"
				+ paragraphs(60) + "</div></td></tr></table><p>T60Z</p>");
		final List<String> pages = convertPages(name, html);
		final List<double[]> found = tokens(name, pages, 2);
		assertEquals(name + ": 語の数", 61, found.size());
		double columnsEnd = 0;
		double after = 0;
		for (final double[] token : found) {
			if (token[3] == 60) {
				assertEquals(name + ": 表の後の段落の頁", pages.size() - 1.0, token[2]);
				after = token[1];
			} else if (token[2] == pages.size() - 1) {
				columnsEnd = Math.max(columnsEnd, token[1]);
			}
		}
		assertTrue(name + ": 表の後の段落が段に重なる: " + after + " / " + columnsEnd, after > columnsEnd);
	}

	/** The rest of a multi-column container in a cell is laid out with no page context, and in columns all the same. */
	public void testRestOfACellKeepsItsColumns() throws Exception {
		final String name = "rest-of-cell";
		final List<String> pages = convertPages(name,
				document("", "<table><tr><td>" + MULTICOL + paragraphs(60) + "</div></td></tr></table>"));
		final String last = pages.get(pages.size() - 1);
		final Matcher m = TEXT.matcher(last);
		boolean first = false, second = false;
		while (m.find()) {
			if (TOKEN.matcher(m.group(3)).find()) {
				first |= Double.parseDouble(m.group(1)) < PAGE_WIDTH / 2;
				second |= Double.parseDouble(m.group(1)) >= PAGE_WIDTH / 2;
			}
		}
		assertTrue(name + ": 最後の頁が 2 段に組まれていない: " + first + " " + second, first && second);
	}

	public void testFloatsAloneBreakThePage() throws Exception {
		final String[][] forms = { //
				{ "floats-body", "body { columns: 2; column-gap: 0 }", floats(40, "90%") }, //
				{ "floats-block", "", MULTICOL + floats(40, "90%") + "</div>" }, //
				{ "floats-heading", "body { columns: 2; column-gap: 0 }", "<p>Heading</p>" + floats(40, "90%") }, //
				{ "floats-after-text", "", "<p>Lead</p>" + MULTICOL + floats(40, "90%") + "</div>" }, //
				{ "floats-in-a-wrapper", "", MULTICOL + "<div>" + floats(40, "90%") + "</div></div>" }, //
				{ "one-tall-float", "", MULTICOL + "<div style='float:left;width:90%'>" + paragraphs(40) + "</div></div>" } };
		for (final String[] form : forms) {
			final List<String> pages = convertPages(form[0], document(form[1], form[2]));
			assertTrue(form[0] + ": 頁をまたがない", pages.size() >= 3);
			assertEquals(form[0] + ": 語の数", 40, tokens(form[0], pages, 2).size());
		}
	}

	/** Columns of floats stay where the page cut them: laid out again they all went back to the first column. */
	public void testFloatsLeftInSecondColumnStayThere() throws Exception {
		final String name = "floats-second-column";
		final StringBuilder floats = new StringBuilder();
		for (int i = 0; i < 3; ++i) {
			floats.append("<div style='float:left;width:90%;height:120pt'>T").append(i).append("Z</div>");
		}
		final List<String> pages = convertPages(name, document("", MULTICOL + floats + "</div>"));
		assertEquals(name + ": 語の数", 3, tokens(name, pages, 2).size());
	}

	/** What follows columns of floats goes below them: at no height it went beside them. */
	public void testBoxHoldsFloatsAlone() throws Exception {
		final String name = "floats-held";
		final String html = document("", MULTICOL + floats(2, "90%") + "</div><p>T2Z</p>");
		final List<String> pages = convertPages(name, html);
		assertEquals(name + ": 頁の数", 1, pages.size());
		final List<double[]> found = tokens(name, pages, 2);
		assertEquals(name + ": 語の数", 3, found.size());
		double floatsEnd = 0;
		double after = 0;
		for (final double[] token : found) {
			if (token[3] == 2) {
				after = token[1];
			} else {
				floatsEnd = Math.max(floatsEnd, token[1]);
			}
		}
		assertTrue(name + ": 後の段落が float の下に来ない: " + after + " / " + floatsEnd, after > floatsEnd);
	}

	/** A column is the containing block of a float in it. */
	public void testPercentageOfAFloatIsOfTheColumn() throws Exception {
		final String name = "float-percent";
		final String html = document("", "<div style='columns:3;column-gap:0'><div style='float:left;width:90%;background:#fdd'>"
				+ "Box</div>" + paragraphs(6) + "</div>");
		final List<String> pages = convertPages(name, html);
		final Matcher m = FRAME.matcher(pages.get(0));
		assertTrue(name + ": float の枠が無い", m.find());
		assertEquals(name + ": float の幅", PAGE_WIDTH / 3 * 0.9, Double.parseDouble(m.group(1)), 0.01);
	}

	/**
	 * A multicol in the columns of another, where there is no page, stays one stack: each column of the outer one laid
	 * it out again and cut it again, its floats into 2,000 fragments and no end (sweep WILD seed 63893318).
	 */
	public void testColumnsInColumnsInACellEnd() throws Exception {
		final String name = "columns-in-columns";
		assertTrue(name + ": 頁が無い", fixture(name, "columns-in-columns-in-a-cell").size() > 10);
	}

	/**
	 * The head of a cut takes its given size back when it is laid out again, so 112pt came to 400pt, one cut after another,
	 * and the page breaks did not end (sweep seed 64251976).
	 */
	public void testGivenSizeIsCutOnce() throws Exception {
		final String name = "given-size-cut-once";
		assertTrue(name + ": 頁が増えた", fixture(name, "columns-given-size-in-a-table").size() <= 4);
	}

	/** Columns that come out no shorter are not filled again: this form ran to 1,018 pages (sweep seed 64388451). */
	public void testColumnsThatDoNotShrink() throws Exception {
		final String name = "columns-do-not-shrink";
		assertTrue(name + ": 頁が増えた", fixture(name, "columns-that-grow-in-a-table").size() < 100);
	}

	/**
	 * What a block of max-height paints past its box counts in the length of the columns: taken for no shrinking, it
	 * left five paragraphs of sixty off the paper.
	 */
	public void testMaxHeightBlockInColumnsInACell() throws Exception {
		final String name = "max-height-in-columns";
		final String html = document("@page { size: 300pt 100pt } body { font: 8pt/10pt serif }",
				"<table><tr><td>" + MULTICOL + "<div style='max-height:400pt'>" + paragraphs(60) + "</div></div></td></tr></table>");
		final List<double[]> found = tokens(name, convertPages(name, html), 2);
		assertEquals(name + ": 語の数", 60, found.size());
		for (final double[] token : found) {
			assertTrue(name + ": 紙の外: T" + (int) token[3] + " y=" + token[1], token[1] < 100);
		}
	}

	private static final Pattern PAGE_WIDTH_PI = Pattern.compile("output\\.page-width\" value=\"([\\d.]+)pt"),
			PAGE_HEIGHT_PI = Pattern.compile("output\\.page-height\" value=\"([\\d.]+)pt");

	/** A fixture of the sweep, sized by its PIs (which the converter does not read here) and with its image found. */
	private static List<String> fixture(final String name, final String file) throws Exception {
		String html = java.nio.file.Files.readString(new File("files/fuzz-repro/" + file + ".html").toPath(),
				StandardCharsets.UTF_8).replace("../unittest/red.png", new File("files/unittest/red.png").toURI().toString());
		final Matcher w = PAGE_WIDTH_PI.matcher(html), h = PAGE_HEIGHT_PI.matcher(html);
		if (w.find() && h.find()) {
			html = html.replace("@page{margin:", "@page{size:" + w.group(1) + "pt " + h.group(1) + "pt;margin:");
		}
		return convertPages(name, html, "text/html");
	}

	/**
	 * A cell does not break a page as a flow does when floats end a multicol, so the box holds them: its flows made it
	 * 12pt tall, the row stayed on the page, and the end of a float of 288pt ran off the paper.
	 */
	public void testLongFloatInColumnsInACell() throws Exception {
		final String name = "long-float-in-a-cell";
		final String html = document("", "<table><tr><td>" + MULTICOL + "<p>Lead</p><div style='float:left;width:90%'>"
				+ paragraphs(6) + "</div><p>Tail</p></div></td></tr></table>");
		assertEquals(name + ": 語の数", 6, tokens(name, convertPages(name, html), 2).size());
	}

	/** What the inner multicol holds stays on the paper in the columns of the outer one. */
	public void testLongMulticolInColumnsInACell() throws Exception {
		final String name = "long-columns-in-columns";
		final String html = document("", "<table><tr><td>" + MULTICOL + "<div style='columns:2;column-gap:0'>" + paragraphs(30)
				+ "</div></div></td></tr></table>");
		assertReadingOrder(name, convertPages(name, html), 30, 2);
	}

	/**
	 * A flex item cut again in columns of columns, after the break before had marked its paragraph for replay from source,
	 * keeps only its own part: replayed, the paragraph that had gone on to the next column was drawn in both (sweep seed
	 * 65660213).
	 */
	public void testItemCutAfterItsRangeIsStamped() throws Exception {
		final String name = "cut-after-stamp";
		final List<String> words = new ArrayList<>();
		for (final String page : fixture(name, "flex-item-cut-in-columns-in-columns")) {
			final Matcher m = WORD.matcher(page);
			while (m.find()) {
				words.add(m.group(1));
			}
		}
		words.sort(null);
		assertEquals(name + ": 語", List.of("T170", "T171", "T172", "T173", "T175", "T176", "T177", "T179", "T181"), words);
	}

	/**
	 * The head of a cut keeps the length it was cut to when it is laid out again: a width:90pt block in three columns of
	 * 0.8pt, in a column of a multicol on the page, grew back to 90pt beside its continuation each time the columns were
	 * balanced or filled again, 22.4pt more a page, and the page breaks did not end (sweep seed 77153564); in a flex item
	 * as well.
	 */
	public void testCutHeadKeepsItsLength() throws Exception {
		for (final String file : new String[] { "given-size-cut-in-columns-in-columns",
				"given-size-cut-in-columns-in-a-flex-item" }) {
			final List<String> words = new ArrayList<>();
			for (final String page : fixture(file, file)) {
				final Matcher m = WORD.matcher(page);
				while (m.find()) {
					words.add(m.group(1));
				}
			}
			words.sort(null);
			assertEquals(file + ": 語", List.of("T1", "T2", "T3", "T4", "T5"), words);
		}
	}

	/**
	 * The head of a cut takes the length it was cut to back after its content, not as its size: a child of height:40%
	 * resolved against the head alone came out 20pt instead of 40pt, and the paragraph after it went over its last lines
	 * (found in review of the fix for sweep seed 77153564).
	 */
	public void testPercentInACutHeadIsOfTheWholeBox() throws Exception {
		final String name = "percent-in-a-cut-head";
		final String html = document("@page { size: 200pt 40pt } body { font: 8pt/10pt serif } p { height: 10pt }"
				+ " table { table-layout: fixed }",
				"<table><tr><td><div style='columns:2;column-gap:0'><div style='height:100pt'>"
						+ "<div style='height:40%;overflow:hidden'><p>A</p><p>B</p><p>C</p><p>D</p></div>"
						+ "<p>E</p><p>F</p><p>G</p><p>H</p><p>I</p><p>J</p></div></div></td></tr></table>");
		final List<String> pages = convertPages(name, html);
		final java.util.Set<String> places = new java.util.HashSet<>();
		final List<String> words = new ArrayList<>();
		for (int i = 0; i < pages.size(); ++i) {
			final Matcher m = TEXT.matcher(pages.get(i));
			while (m.find()) {
				words.add(m.group(3));
				assertTrue(name + ": 重なり: " + m.group(3), places.add(i + " " + m.group(1) + " " + m.group(2)));
			}
		}
		words.sort(null);
		assertEquals(name + ": 語", List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J"), words);
	}

	/** Each numbered token once, on the paper, in order of pages, columns and lines. */
	private static void assertReadingOrder(final String name, final List<String> pages, final int count, final int columns) {
		final List<double[]> found = tokens(name, pages, columns);
		final List<Integer> numbers = new ArrayList<>();
		for (final double[] token : found) {
			numbers.add((int) token[3]);
		}
		final List<Integer> expected = new ArrayList<>();
		for (int i = 0; i < count; ++i) {
			expected.add(i);
		}
		assertEquals(name + ": 語の順", expected, numbers);
	}

	/** {x, y, page, number} of each numbered token on the paper, by page, column and line. */
	private static List<double[]> tokens(final String name, final List<String> pages, final int columns) {
		final List<double[]> found = new ArrayList<>();
		for (int p = 0; p < pages.size(); ++p) {
			final Matcher m = TEXT.matcher(pages.get(p));
			while (m.find()) {
				final Matcher token = TOKEN.matcher(m.group(3));
				while (token.find()) {
					final double x = Double.parseDouble(m.group(1));
					final double y = Double.parseDouble(m.group(2));
					assertTrue(name + ": 紙の外: " + token.group() + " x=" + x + " y=" + y,
							x >= 0 && x < PAGE_WIDTH && y >= 0 && y < PAGE_HEIGHT);
					found.add(new double[] { x, y, p, Integer.parseInt(token.group(1)) });
				}
			}
		}
		final double column = PAGE_WIDTH / columns;
		found.sort(Comparator.<double[]>comparingDouble(t -> t[2]).thenComparingDouble(t -> Math.floor(t[0] / column))
				.thenComparingDouble(t -> t[1]));
		return found;
	}

	private static List<String> convertPages(final String name, final String html) throws Exception {
		return convertPages(name, html, "application/xhtml+xml");
	}

	private static List<String> convertPages(final String name, final String html, final String type) throws Exception {
		final File dir = new File("local/multicol-in-context/" + name);
		dir.mkdirs();
		final File[] old = dir.listFiles();
		if (old != null) {
			for (final File f : old) {
				f.delete();
			}
		}
		final File input = new File(dir, "input.html");
		try (Writer w = new OutputStreamWriter(new FileOutputStream(input), StandardCharsets.UTF_8)) {
			w.write(html);
		}
		final Throwable[] failure = new Throwable[1];
		final Thread worker = new Thread(null, () -> {
			try (OutputStream out = new FileOutputStream(new File(dir, "out.pdf"));
					AutoCloseable scope = DisplayListDumper.scopedDir(dir.getPath())) {
				final DirectSession session = (DirectSession) new DirectDriver()
						.getSession(URI.create("copper:direct:"), null);
				try {
					session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
					session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
					session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
					CTISessionHelper.transcodeFile(session, input, type, null);
				} finally {
					session.close();
				}
			} catch (final Throwable t) {
				failure[0] = t;
			}
		}, "multicol-in-context-" + name, 64L * 1024 * 1024);
		worker.setDaemon(true);
		worker.start();
		worker.join(WATCHDOG_MS);
		assertFalse(name + ": 変換が" + WATCHDOG_MS / 1000 + "秒で終わらない", worker.isAlive());
		if (failure[0] != null) {
			throw new AssertionError(name + ": 変換が例外で終わった", failure[0]);
		}
		final File[] pages = dir.listFiles((d, n) -> n.endsWith(".txt"));
		assertNotNull(name + ": ページが1枚も出ていない", pages);
		assertTrue(name + ": ページが1枚も出ていない", pages.length > 0);
		Arrays.sort(pages);
		final List<String> result = new ArrayList<>();
		for (final File page : pages) {
			result.add(java.nio.file.Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
		return result;
	}
}
