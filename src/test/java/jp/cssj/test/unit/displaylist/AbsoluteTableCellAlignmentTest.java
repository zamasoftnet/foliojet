// Intended path: src/test/java/jp/cssj/test/unit/displaylist/AbsoluteTableCellAlignmentTest.java
package jp.cssj.test.unit.displaylist;

import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * 2026-12-08, round 20, london-fishing-tide-table: tide times and heights were pushed to the cell's bottom and
 * half clipped. Explicit insets use the unaligned padding box; auto insets still follow the aligned flow.
 */
public class AbsoluteTableCellAlignmentTest extends TestCase {
	private static final double EPS = 0.05;
	private static final String NUMBER = "([-0-9.]+)";
	private static final Pattern FRAME = Pattern.compile("x=" + NUMBER + " y=" + NUMBER
			+ " AbsoluteRectFrame\\[w=" + NUMBER + " h=" + NUMBER + "\\]");
	private static final Pattern CLIP = Pattern.compile("clip=\\[" + NUMBER + " " + NUMBER + " " + NUMBER + " "
			+ NUMBER + "\\]");
	private static final Pattern TRANSLATE = Pattern.compile("tf=\\[1.00 0.00 0.00 1.00 " + NUMBER + " " + NUMBER
			+ "\\]");
	private static final String CELL_CSS = "table{border-spacing:0}td{position:relative;width:120pt;height:100pt;"
			+ "padding:7pt 11pt 13pt 17pt;border:3pt solid black}"
			+ ".mark{height:10pt;background:red;margin:0;padding:0}"
			+ ".start{position:absolute;left:0;top:0;width:21pt}"
			+ ".end{position:absolute;right:0;bottom:0;width:22pt}"
			+ ".half{position:absolute;left:50%;top:50%;width:23pt}"
			+ ".static{position:absolute;width:24pt}.flow{width:25pt}"
			+ ".nested{position:relative;width:26pt;height:10pt}"
			+ ".child{position:absolute;left:0;top:0;width:27pt}";
	private static final String CELL_BODY = "<table><tr><td>"
			+ "<div class='mark start'></div><div class='mark end'></div><div class='mark half'></div>"
			+ "<div class='mark static'></div><div class='mark flow'></div>"
			+ "<div class='nested'><div class='mark child'></div></div></td></tr></table>";

	public void testHorizontalAlignmentKeepsExplicitInsetsAtPaddingBox() throws Exception {
		checkAlignment("horizontal-tb");
	}

	public void testVerticalRlAlignmentKeepsExplicitInsetsAtPaddingBox() throws Exception {
		checkAlignment("vertical-rl");
	}

	public void testVerticalLrAlignmentKeepsExplicitInsetsAtPaddingBox() throws Exception {
		checkAlignment("vertical-lr");
	}

	private static void checkAlignment(final String mode) throws Exception {
		final String base = CELL_CSS + "table{writing-mode:" + mode + "}";
		final String top = onlyPage(pages(base + "td{vertical-align:top}", CELL_BODY));
		// 2026-12-08, round 20, london-fishing-tide-table: the origin must match the padding-box extent used by sizing.
		final String clipped = onlyPage(pages(base + "td{vertical-align:top;overflow:hidden}", CELL_BODY));
		final Frame padding = frame(clipped, 21);
		assertNotNull(padding.line, padding.clip);
		assertEquals(padding.line, padding.clip.x, padding.bounds.x, EPS);
		assertEquals(padding.line, padding.clip.y, padding.bounds.y, EPS);
		final Frame end = frame(clipped, 22);
		assertEquals(end.line, padding.clip.getMaxX(), end.bounds.getMaxX(), EPS);
		assertEquals(end.line, padding.clip.getMaxY(), end.bounds.getMaxY(), EPS);
		final Frame half = frame(clipped, 23);
		assertEquals(half.line, padding.clip.getCenterX(), half.bounds.x, EPS);
		assertEquals(half.line, padding.clip.getCenterY(), half.bounds.y, EPS);
		for (final String alignment : new String[] { "vertical-align:middle", "vertical-align:bottom",
				"vertical-align:bottom;align-content:start", "vertical-align:top;align-content:center",
				"vertical-align:top;align-content:end" }) {
			final String aligned = onlyPage(pages(base + "td{" + alignment + "}", CELL_BODY));
			for (final int width : new int[] { 21, 22, 23 }) {
				assertSamePosition(mode + ": " + alignment, frame(top, width), frame(aligned, width));
			}
			final Frame flowBefore = frame(top, 25), flowAfter = frame(aligned, 25);
			final double dx = flowAfter.bounds.x - flowBefore.bounds.x;
			final double dy = flowAfter.bounds.y - flowBefore.bounds.y;
			if (alignment.endsWith(":start")) {
				assertEquals(alignment, 0, dx, EPS);
				assertEquals(alignment, 0, dy, EPS);
			} else if (mode.equals("horizontal-tb")) {
				assertEquals(alignment, 0, dx, EPS);
				assertTrue(alignment + ": flow must move down", dy > 1);
			} else {
				assertEquals(alignment, 0, dy, EPS);
				assertTrue(alignment + ": flow must move along the block axis",
						mode.equals("vertical-rl") ? dx < -1 : dx > 1);
			}
			for (final int width : new int[] { 24, 27 }) {
				final Frame before = frame(top, width), after = frame(aligned, width);
				assertEquals(alignment + ": static/nested X follows flow", dx, after.bounds.x - before.bounds.x, EPS);
				assertEquals(alignment + ": static/nested Y follows flow", dy, after.bounds.y - before.bounds.y, EPS);
			}
		}
	}

	public void testTideRowsAfterPageBreakRemainInsideClip() throws Exception {
		final String css = "table{border-collapse:collapse;border-spacing:0;margin-left:12pt}"
				+ "td{height:30px;padding:0;vertical-align:middle}.day{width:44px}"
				+ ".tide{position:relative;overflow:hidden;width:120px;padding:0 5px;border:1px solid #b2e8ff}"
				+ ".time,.level{position:absolute;top:50%;transform:translate(0,-50%);height:12pt;"
				+ "font:8pt/12pt monospace;background:white}.time{width:40pt}.level{right:5px;width:30pt}"
				+ ".empty{height:auto}.table-page{page-break-before:always}";
		final StringBuilder body = new StringBuilder("<p>PRELUDE</p><div class='table-page'><table>");
		for (int i = 1; i <= 3; ++i) {
			body.append("<tr><td class='day' rowspan='2'>").append(i)
					.append("</td><td class='tide'><div class='time'>08:15</div><div class='level'>1.2m</div>")
					.append("</td></tr><tr><td class='empty'></td></tr>");
		}
		body.append("</table></div>");
		final List<String> aligned = pages(css, body.toString());
		final List<String> top = pages(css + ".tide{vertical-align:top}", body.toString());
		assertEquals("the prelude and tide table stay on separate pages", 2, aligned.size());
		assertEquals(aligned.size(), top.size());
		for (final int width : new int[] { 40, 30 }) {
			final List<Frame> values = frames(aligned.get(1), width), control = frames(top.get(1), width);
			assertEquals("all three days are drawn", 3, values.size());
			assertEquals(values.size(), control.size());
			for (int i = 0; i < values.size(); ++i) {
				final Frame value = values.get(i);
				assertSamePosition("tide alignment must not shift its value", control.get(i), value);
				assertNotNull(value.line, value.clip);
				assertTrue("the whole value must remain visible: " + value.line,
						value.bounds.getMinX() >= value.clip.getMinX() - EPS
						&& value.bounds.getMaxX() <= value.clip.getMaxX() + EPS
						&& value.bounds.getMinY() >= value.clip.getMinY() - EPS
						&& value.bounds.getMaxY() <= value.clip.getMaxY() + EPS);
			}
		}
		assertTrue(aligned.get(1), aligned.get(1).contains("Text[\"08:15\""));
		assertTrue(aligned.get(1), aligned.get(1).contains("Text[\"1.2m\""));
	}

	private record Frame(Rectangle2D.Double bounds, Rectangle2D.Double clip, String line) { }

	private static List<Frame> frames(final String page, final double width) {
		final List<Frame> frames = new ArrayList<>();
		for (final String line : page.split("\n")) {
			final Matcher m = FRAME.matcher(line);
			if (!m.find()) continue;
			final Rectangle2D.Double bounds = rectangle(m);
			if (Math.abs(bounds.width - width) > EPS) continue;
			final Matcher transform = TRANSLATE.matcher(line);
			if (transform.find()) {
				bounds.x += Double.parseDouble(transform.group(1));
				bounds.y += Double.parseDouble(transform.group(2));
			} else {
				assertFalse("unexpected transform: " + line, line.contains("tf=["));
			}
			final Matcher clip = CLIP.matcher(line);
			frames.add(new Frame(bounds, clip.find() ? rectangle(clip) : null, line));
		}
		return frames;
	}

	private static Rectangle2D.Double rectangle(final Matcher m) {
		return new Rectangle2D.Double(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
				Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)));
	}

	private static Frame frame(final String page, final double width) {
		final List<Frame> frames = frames(page, width);
		assertEquals("one marker of width " + width + ": " + page, 1, frames.size());
		return frames.get(0);
	}

	private static void assertSamePosition(final String message, final Frame expected, final Frame actual) {
		assertEquals(message + ": X", expected.bounds.x, actual.bounds.x, EPS);
		assertEquals(message + ": Y", expected.bounds.y, actual.bounds.y, EPS);
	}

	private static String onlyPage(final List<String> pages) {
		assertEquals(pages.toString(), 1, pages.size());
		return pages.get(0);
	}

	private static List<String> pages(final String css, final String body) throws Exception {
		final String html = "<!doctype html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:400pt 400pt;margin:0}html,body{margin:0}body{font:10pt/12pt monospace}"
				+ css + "</style></head><body>" + body + "</body></html>";
		final Path dir = Files.createTempDirectory("absolute-table-cell-alignment-");
		try {
			try (AutoCloseable scope = DisplayListDumper.scopedDir(dir.toString())) {
				final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				try {
					session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
					session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
					CTISessionHelper.transcodeStream(session,
							new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
							URI.create("file:///absolute-table-cell-alignment.html"), "text/html", "UTF-8");
				} finally {
					session.close();
				}
			}
			final List<String> pages = new ArrayList<>();
			try (var files = Files.list(dir)) {
				for (final Path file : files.filter(p -> p.getFileName().toString().matches("page-\\d+\\.txt"))
						.sorted().toList()) {
					pages.add(Files.readString(file, StandardCharsets.UTF_8));
				}
			}
			assertFalse("conversion produced no display lists", pages.isEmpty());
			return pages;
		} finally {
			try (var files = Files.list(dir)) {
				for (final Path file : files.toList()) Files.deleteIfExists(file);
			}
			Files.deleteIfExists(dir);
		}
	}
}
