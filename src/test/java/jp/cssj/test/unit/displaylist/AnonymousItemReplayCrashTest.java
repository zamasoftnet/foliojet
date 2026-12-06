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

/** A nested column flex must choose the same item coordinator when recorded and replayed inside a grid. */
public class AnonymousItemReplayCrashTest extends TestCase {
	private static final String PAGE = "@page { size: 360pt 300pt; margin: 20pt }"
			+ " body { margin: 0; font: 10pt/12pt sans-serif }";
	private static final String CSS = PAGE + " .g { display: grid; width: 240px }"
			+ " .p { display: flex; flex-direction: column }"
			+ " .c { flex: 1; height: 120px; display: flex; flex-direction: column }";
	private static final String ITEM = "<div class='p'><a class='v'></a><div class='c'>X</div></div>";
	private static final Pattern TEXT = Pattern
			.compile("x=([-0-9.]+) y=([-0-9.]+) (?:artifact )?Text\\[\"([^\"]*)\"");
	private static final Pattern FRAME = Pattern
			.compile("x=([-0-9.]+) y=([-0-9.]+) AbsoluteRectFrame\\[w=([-0-9.]+) h=([-0-9.]+)\\]");

	private record TextAt(int page, double x, double y) {
	}

	/** The original empty link must not leave X's recorded anonymous item without its coordinator. */
	public void testEmptyLinkBeforeNestedColumn() throws Exception {
		final String body = "<div class='g'>" + ITEM + "</div>";
		final TextAt grid = once(pages("repro-grid", CSS, body), "X");
		final TextAt block = once(pages("repro-block", CSS + " .g { display: block }", body), "X");
		final TextAt top = once(pages("top-left", PAGE, "<div>X</div>"), "X");
		assertSamePosition(block, grid);
		assertSamePosition(top, grid);
		assertEquals("X must start at the left edge of the type area (dump coordinates start there)", 0, grid.x(), 0.02);
	}

	/** Painted boxes also expose a conversion that succeeds but drops the specified 120px height. */
	public void testNestedColumnKeepsItsBoxGeometry() throws Exception {
		final String css = CSS + " .g { background: #eee } .p { background: #cfc } .c { background: #fcc }";
		final String body = "<div class='g'>" + ITEM + "</div>";
		final List<String> grid = pages("boxes-grid", css, body);
		final List<String> block = pages("boxes-block", css + " .g { display: block }", body);
		assertSamePosition(once(block, "X"), once(grid, "X"));
		final List<String> gridFrames = frames(grid);
		assertEquals("grid and block must place all three painted boxes identically", frames(block), gridFrames);
		assertEquals("the grid, outer flex and inner flex must each paint one box", 3, gridFrames.size());
		for (final String frame : gridFrames) {
			// 240px wide is 180pt. flex: 1 is a 0% basis, which an indefinite column resolves as content, so the
			// inner column is one 12pt line tall, not its 120px height (Chrome measured 2026-12-07: one line, as
			// FlexColumnPercentageBasisTest). Below the zero-height link, at the type area origin.
			assertEquals("page=1 x=0.00 y=0.00 AbsoluteRectFrame[w=180.00 h=12.00]", frame);
		}
	}

	/** A second grid item must not reuse the first item's anonymous anchor or draw its text again. */
	public void testTwoGridItems() throws Exception {
		final String body = "<div class='g'>" + ITEM + ITEM.replace(">X<", ">Y<") + "</div>";
		final List<String> grid = pages("two-grid", CSS, body);
		final List<String> block = pages("two-block", CSS + " .g { display: block }", body);
		final TextAt x = once(grid, "X");
		final TextAt y = once(grid, "Y");
		assertSamePosition(once(block, "X"), x);
		assertSamePosition(once(block, "Y"), y);
		assertEquals("the second item follows the first", x.x(), y.x(), 0.02);
		assertTrue("the second item must be below the first", y.y() > x.y());
	}

	/** A row outer flex already has a coordinator and must keep the inner column's anonymous item. */
	public void testRowOuterFlex() throws Exception {
		final String css = CSS + " .p { flex-direction: row }";
		final String body = "<div class='g'>" + ITEM + "</div>";
		final TextAt grid = once(pages("row-grid", css, body), "X");
		assertSamePosition(once(pages("row-block", css + " .g { display: block }", body), "X"), grid);
		assertSamePosition(once(pages("row-top-left", PAGE, "<div>X</div>"), "X"), grid);
	}

	/** Text in the preceding link changes source ordinals but must not change ownership of the next item. */
	public void testNonemptyLinkBeforeNestedColumn() throws Exception {
		final String body = "<div class='g'>" + ITEM.replace("<a class='v'></a>", "<a class='v'>A</a>") + "</div>";
		final List<String> grid = pages("link-text-grid", CSS, body);
		final List<String> block = pages("link-text-block", CSS + " .g { display: block }", body);
		final TextAt a = once(grid, "A");
		final TextAt x = once(grid, "X");
		assertSamePosition(once(block, "A"), a);
		assertSamePosition(once(block, "X"), x);
		assertTrue("X must follow the nonempty link", x.y() > a.y());
	}

	private static void assertSamePosition(final TextAt expected, final TextAt actual) {
		assertEquals("page", expected.page(), actual.page());
		assertEquals("x", expected.x(), actual.x(), 0.02);
		assertEquals("y", expected.y(), actual.y(), 0.02);
	}

	/** Counts the actual text drawables on every page, including artifacts. */
	private static TextAt once(final List<String> pages, final String token) {
		int count = 0;
		TextAt found = null;
		for (int page = 0; page < pages.size(); ++page) {
			final Matcher m = TEXT.matcher(pages.get(page));
			while (m.find()) {
				if (m.group(3).equals(token)) {
					++count;
					found = new TextAt(page + 1, Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)));
				}
			}
		}
		assertEquals(token + " must be drawn exactly once across all pages: " + pages, 1, count);
		assertEquals("the small fixture must fit on one page", 1, pages.size());
		return found;
	}

	private static List<String> frames(final List<String> pages) {
		final List<String> result = new ArrayList<>();
		for (int page = 0; page < pages.size(); ++page) {
			final Matcher m = FRAME.matcher(pages.get(page));
			while (m.find()) {
				result.add("page=" + (page + 1) + " " + m.group());
			}
		}
		return result;
	}

	/** Local conversion, as in RealWeb1205cTest/RealWeb1206Test, with a page-by-page display-list capture. */
	private static List<String> pages(final String name, final String css, final String body) throws Exception {
		final File dir = new File("local/anonymous-item-replay-" + name);
		Files.createDirectories(dir.toPath());
		final File[] old = dir.listFiles((d, n) -> n.startsWith("page-") && n.endsWith(".txt"));
		assertNotNull("cannot read the display-list directory", old);
		for (final File page : old) {
			Files.delete(page.toPath());
		}
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>" + css
				+ "</style></head><body>" + body + "</body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (AutoCloseable scope = DisplayListDumper.scopedDir(dir.getPath())) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
			} finally {
				session.close();
			}
		}
		assertTrue("conversion must produce a PDF", out.size() > 5);
		assertEquals("%PDF-", new String(out.toByteArray(), 0, 5, StandardCharsets.US_ASCII));
		final File[] files = dir.listFiles((d, n) -> n.startsWith("page-") && n.endsWith(".txt"));
		assertNotNull("cannot read the display-list directory", files);
		Arrays.sort(files);
		final List<String> pages = new ArrayList<>();
		for (final File page : files) {
			pages.add(Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
		assertFalse("conversion must draw at least one page", pages.isEmpty());
		return pages;
	}
}
