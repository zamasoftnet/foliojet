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

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/** Row-spanning grids split in bands, without losing items that start partway through a band (round 17). */
public class GridRowSpanSplitTest extends TestCase {

	private static final Pattern TEXT = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"([^\"]*)\"");

	/** ColorMag's Watch Videos heading must not occupy a page by itself before an atomic row-spanning grid. */
	public void testWatchVideosStaysWithGrid() throws Exception {
		final List<String> pages = convertPages("watch-videos", """
				@page { size: A4; margin: 36pt }
				body { margin: 0; font: 16px sans-serif }
				.sec { background: #161616; color: white; padding: 40px 0 }
				h6 { break-after: avoid }
				.g { display: grid; grid-template-columns: 1fr; grid-template-rows: 1fr;
				     gap: 20px; overflow: hidden }
				.p { display: flex; flex-direction: column; width: 100%; position: relative }
				.p:first-child { display: block; grid-row: 1 / 5; height: 300px; background: #557 }
				.v { height: 120px; width: 180px; background: #575 }
				""", """
				<div style="height: 300px">SPACER</div><div class="sec"><h6>Watch Videos</h6><div class="g">
				<div class="p">BIG</div><div class="p"><div class="v"></div>ONE</div>
				<div class="p"><div class="v"></div>TWO</div><div class="p"><div class="v"></div>THREE</div>
				<div class="p"><div class="v"></div>FOUR</div></div></div>
				""");
		assertEquals("the heading must not add an otherwise empty page", 2, pages.size());
		int headingPage = -1;
		for (int p = 0; p < pages.size(); ++p) {
			if (pages.get(p).contains("Watch") && pages.get(p).contains("Videos")) {
				assertEquals("the heading is duplicated", -1, headingPage);
				headingPage = p;
			}
		}
		assertTrue("the heading is missing", headingPage >= 0);
		assertEquals("the grid must begin on the heading's page", headingPage, position(pages, "BIG").page());
		assertEquals("later grid items must continue on the next page", headingPage + 1,
				position(pages, "FOUR").page());
		for (final String marker : new String[] { "SPACER", "BIG", "ONE", "TWO", "THREE", "FOUR" }) {
			assertOnPaper(position(pages, marker), 842);
		}
	}

	/** Both the spanning item and the second-row item cross the same physical page boundary. */
	public void testBandSplitsEveryItemAtItsOwnOffset() throws Exception {
		assertSplitBand("crossing", 200, 140, 20, 15, 7, 2, 0);
	}

	/** A later-row item wholly below the cut keeps its offset in the continuation, including the row gap. */
	public void testLaterItemBelowCutKeepsItsOffset() throws Exception {
		assertSplitBand("below", 120, 100, 40, 12, 5, 0, 20);
	}

	private static void assertSplitBand(final String name, final int pageHeight, final int rowHeight,
			final int gap, final int spanningLines, final int smallLines, final int firstPageLaterLines,
			final double laterOffset) throws Exception {
		final String css = pageStyle(pageHeight) + ".g { display: grid; grid-template-columns: 140pt 140pt;"
				+ " grid-template-rows: " + rowHeight + "pt " + rowHeight + "pt; row-gap: " + gap + "pt }"
				+ " .a { grid-column: 1; grid-row: 1 / 3 } .b { grid-column: 2; grid-row: 1 }"
				+ " .c { grid-column: 2; grid-row: 2 }";
		// Descending row numbers inside a band must retain source order and their physical offsets.
		final List<String> pages = convertPages(name, css, "<div class='g'><div class='a'>"
				+ lines("A", spanningLines) + "</div><div class='c'>" + lines("C", smallLines)
				+ "</div><div class='b'>" + lines("B", smallLines) + "</div></div>");
		assertEquals(name + ": page count", 2, pages.size());
		for (int n = 0; n < spanningLines; ++n) {
			final Position p = position(pages, "A" + n);
			assertEquals("A" + n + ": page", n * 20 / pageHeight, p.page());
			assertEquals("A" + n + ": x", 0, p.x(), 0.1);
			assertOnPaper(p, pageHeight);
		}
		for (int n = 0; n < smallLines; ++n) {
			final Position b = position(pages, "B" + n);
			assertEquals("B" + n + " must stay on page 1", 0, b.page());
			assertEquals("B" + n + ": x", 140, b.x(), 0.1);
			assertOnPaper(b, pageHeight);
			final Position c = position(pages, "C" + n);
			assertEquals("C" + n + ": page", n < firstPageLaterLines ? 0 : 1, c.page());
			assertEquals("C" + n + ": x", 140, c.x(), 0.1);
			assertEquals("C" + n + ": offset", n < firstPageLaterLines ? rowHeight + gap + n * 20
					: laterOffset + (n - firstPageLaterLines) * 20, c.y(), 0.1);
			assertOnPaper(c, pageHeight);
		}
	}

	/** A later band is registered after the spanning band even when it appears first in the document. */
	public void testLaterBandReordersAndKeepsGap() throws Exception {
		final List<String> pages = convertPages("later-band", pageStyle(200)
				+ ".g { display: grid; grid-template-columns: 140pt 140pt;"
				+ " grid-template-rows: 140pt 140pt 20pt; row-gap: 20pt }"
				+ " .a { grid-column: 1; grid-row: span 2 } .b { grid-column: 2; grid-row: 1 }"
				+ " .c { grid-column: 2; grid-row: 2 } .d { grid-column: 1; grid-row: 3 }",
				"<div class='g'><div class='d'>AFTER</div><div class='a'>" + lines("A", 15)
						+ "</div><div class='b'>" + lines("B", 7) + "</div><div class='c'>" + lines("C", 7)
						+ "</div></div>");
		assertEquals("page count", 2, pages.size());
		final Position after = position(pages, "AFTER");
		assertEquals("the later band is on page 2", 1, after.page());
		assertEquals("the later band keeps the 20pt gap after the 100pt remainder", 120, after.y(), 0.1);
		assertEquals("the spanning band begins on page 1", 0, position(pages, "A0").page());
		assertEquals("the spanning band's last line precedes the next band", 80, position(pages, "A14").y(), 0.1);
	}

	/** Intersecting row ranges in different columns join transitively and survive more than one continuation. */
	public void testTransitiveBandAcrossThreePages() throws Exception {
		final List<String> pages = convertPages("transitive", pageStyle(160)
				+ ".g { display: grid; grid-template-columns: 140pt 140pt;"
				+ " grid-template-rows: repeat(3, 100pt); row-gap: 20pt }"
				+ " .a { grid-column: 1; grid-row: 1 / 3 } .b { grid-column: 2; grid-row: 2 / 4 }"
				+ " .c { grid-column: 2; grid-row: 1 } .d { grid-column: 1; grid-row: 3 }",
				"<div class='g'><div class='d'>" + lines("D", 5) + "</div><div class='a'>" + lines("A", 11)
						+ "</div><div class='c'>" + lines("C", 5) + "</div><div class='b'>" + lines("B", 11)
						+ "</div></div>");
		assertEquals("the joined band spans three pages", 3, pages.size());
		final String[] prefixes = { "A", "B", "C", "D" };
		final int[] starts = { 0, 120, 0, 240 };
		final int[] counts = { 11, 11, 5, 5 };
		for (int item = 0; item < prefixes.length; ++item) {
			for (int n = 0; n < counts[item]; ++n) {
				final String marker = prefixes[item] + n;
				final Position p = position(pages, marker);
				final int unbrokenY = starts[item] + n * 20;
				assertEquals(marker + ": page", unbrokenY / 160, p.page());
				assertEquals(marker + ": y", unbrokenY % 160, p.y(), 0.1);
				assertOnPaper(p, 160);
			}
		}
	}

	/** Single-span grids use the original row ledger and retain row positions and page assignments. */
	public void testSingleSpanGridUnchanged() throws Exception {
		List<Position> reference = null;
		for (final String span : new String[] { "", "grid-row: span 1;" }) {
			final List<String> pages = convertPages("single-span", pageStyle(200)
					+ ".g { display: grid; grid-template-columns: 140pt 140pt; row-gap: 10pt }"
					+ " .g > div { " + span + " }",
					"<div style='height: 100pt'>SPACER</div><div class='g'><div>" + lines("A", 4)
							+ "</div><div>" + lines("B", 4) + "</div><div>" + lines("C", 4)
							+ "</div><div>" + lines("D", 4) + "</div></div><p>END</p>");
			assertEquals("single-span page count", 2, pages.size());
			final List<Position> actual = new ArrayList<>();
			for (final String prefix : new String[] { "A", "B", "C", "D" }) {
				for (int n = 0; n < 4; ++n) {
					final Position p = position(pages, prefix + n);
					actual.add(p);
					final boolean firstRow = prefix.equals("A") || prefix.equals("B");
					assertEquals(prefix + n + ": page", firstRow ? 0 : 1, p.page());
					assertEquals(prefix + n + ": y", (firstRow ? 100 : 0) + n * 20, p.y(), 0.1);
					assertEquals(prefix + n + ": x", prefix.equals("A") || prefix.equals("C") ? 0 : 140,
							p.x(), 0.1);
				}
			}
			final Position end = position(pages, "END");
			assertEquals("content after the grid", 1, end.page());
			assertEquals("content after the grid", 80, end.y(), 0.1);
			actual.add(end);
			if (reference != null) {
				assertEquals("explicit span 1 must not change the single-row layout", reference, actual);
			}
			reference = actual;
		}
	}

	private static String pageStyle(final int height) {
		return "@page { size: 300pt " + height + "pt; margin: 0 }"
				+ " body { margin: 0; font: 10pt/20pt serif; orphans: 1; widows: 1 } p { margin: 0 }";
	}

	private static String lines(final String prefix, final int count) {
		final StringBuilder body = new StringBuilder();
		for (int n = 0; n < count; ++n) {
			body.append("<p>").append(prefix).append(n).append("</p>");
		}
		return body.toString();
	}

	private record Position(int page, double x, double y) {
	}

	/** Locate exactly one drawing, so both loss and duplication fail the test. */
	private static Position position(final List<String> pages, final String marker) {
		Position found = null;
		for (int p = 0; p < pages.size(); ++p) {
			final Matcher m = TEXT.matcher(pages.get(p));
			while (m.find()) {
				if (m.group(3).equals(marker)) {
					assertNull(marker + " is drawn more than once", found);
					found = new Position(p, Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)));
				}
			}
		}
		assertNotNull(marker + " is missing", found);
		return found;
	}

	private static void assertOnPaper(final Position position, final double height) {
		assertTrue("text outside the page: " + position, position.y() >= -0.1 && position.y() < height);
	}

	/** Use the same direct conversion as RealWeb1205cTest/RealWeb1206Test, recording text positions per page. */
	private static List<String> convertPages(final String name, final String css, final String body) throws Exception {
		final File dir = Files.createTempDirectory("grid-row-span-" + name + "-").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>" + css
				+ "</style></head><body>" + body + "</body></html>", StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("output.page-limit", "10");
			session.property("output.page-limit.abort", "normal");
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		}
		final File[] files = dir.listFiles((d, n) -> n.startsWith("page-") && n.endsWith(".txt"));
		assertNotNull(name + ": no display-list directory", files);
		Arrays.sort(files);
		final List<String> pages = new ArrayList<>();
		for (final File page : files) {
			pages.add(Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
		assertFalse(name + ": no pages", pages.isEmpty());
		return pages;
	}
}
