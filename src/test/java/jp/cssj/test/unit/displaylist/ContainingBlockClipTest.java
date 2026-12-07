// Intended path: src/test/java/jp/cssj/test/unit/displaylist/ContainingBlockClipTest.java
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
 * 2026-12-07, round 18, ibkr-stock-commissions: the closed LANGUAGE menu's white submenu covered the prices on
 * every page. A static wrapper discarded the transformed containing block's clip. Measure the painted frame's
 * clip, not just PDF text: a white overlay leaves the covered text in the PDF and in the display list.
 */
public class ContainingBlockClipTest extends TestCase {
	private static final String NUMBER = "([-0-9.]+)";
	private static final Pattern FRAME = Pattern.compile("x=" + NUMBER + " y=" + NUMBER
			+ " AbsoluteRectFrame\\[w=" + NUMBER + " h=" + NUMBER + "\\]");
	private static final Pattern CLIP = Pattern.compile("clip=\\[" + NUMBER + " " + NUMBER + " " + NUMBER + " "
			+ NUMBER + "\\]");
	private static final String MENU_CSS = ".menu{position:fixed;inset:0 auto 0 0;z-index:10;width:400px;"
			+ "height:100vh;background:white;overflow:hidden;transform:translateX(-100%)}"
			+ ".panel{position:fixed;top:0;bottom:0;left:400px;width:100%;min-height:100%;"
			+ "background:white;overflow:hidden}.panel p{margin:0;padding:12px 30px}"
			+ "section{padding-top:70px}section+section{break-before:page}h1{font-size:24px}p{line-height:1.5}";
	private static final String PANEL = "<div class='panel'><p>Back</p><p>LANGUAGE</p><p>Alpha</p><p>Beta</p></div>";
	private static final String STATEMENTS = "<section><h1>Statement one</h1><p>Amount due: 100.00.</p></section>"
			+ "<section><h1>Statement two</h1><p>Amount due: 200.00.</p></section>";

	public void testClosedMenuThroughStaticWrappersOnBothPages() throws Exception {
		for (final int depth : new int[] { 1, 3 }) {
			assertClosedMenu(pages(MENU_CSS, "<div class='menu'>" + "<div>".repeat(depth) + PANEL
					+ "</div>".repeat(depth) + "</div>" + STATEMENTS));
		}
	}

	public void testDirectChildRemainsClipped() throws Exception {
		assertClosedMenu(pages(MENU_CSS, "<div class='menu'>" + PANEL + "</div>" + STATEMENTS));
	}

	private static void assertClosedMenu(final List<String> pages) {
		assertEquals("both printed statements must remain on their own pages", 2, pages.size());
		for (int i = 0; i < pages.size(); ++i) {
			final String page = pages.get(i);
			assertTrue(page, page.contains("Text[\"Statement\""));
			assertTrue(page, page.contains("Text[\"" + (i == 0 ? "100.00." : "200.00.") + "\""));
			final Frame panel = frame(page, 300, 300, -1);
			assertTrue(panel.dump, panel.dump.contains("tf=[1.00 0.00 0.00 1.00 -300.00 0.00]"));
			assertNotNull("the white panel lost the menu's clip: " + panel.dump, panel.clip);
			assertTrue("the closed menu covers the statement: " + panel.dump, panel.clip.isEmpty());
		}
	}

	public void testIntermediateOverflowDoesNotClipAbsoluteButStillClipsFlow() throws Exception {
		final String page = onlyPage(pages(".outer{position:relative;width:200pt;height:120pt;overflow:hidden}"
				+ ".inner{width:20pt;height:20pt;overflow:hidden}"
				+ ".a{position:absolute;left:80pt;top:50pt;width:30pt;height:20pt;background:red}"
				+ ".flow{margin-left:80pt;width:31pt;height:11pt;background:blue}",
				"<div class='outer'><div class='inner'><div class='a'></div><div class='flow'></div></div></div>"));
		final Frame absolute = frame(page, 80, 30, 20);
		assertClip(absolute, 0, 0, 200, 120);
		assertTrue(absolute.dump, absolute.clip.contains(95, 60));
		final Frame flow = frame(page, 0, 111, 11);
		assertClip(flow, 0, 0, 20, 20);
		assertFalse(flow.dump, flow.clip.contains(95, 5));
	}

	public void testNestedContainingBlockRestoresParentAndFollowingSibling() throws Exception {
		final String page = onlyPage(pages(".outer{position:relative;width:200pt;height:120pt;overflow:hidden}"
				+ ".nested{position:relative;width:20pt;height:20pt;overflow:hidden}"
				+ ".a{position:absolute;left:80pt;top:50pt;width:30pt;height:20pt;background:red}"
				+ ".b{width:31pt}.c{left:240pt;width:32pt}",
				"<div class='outer'><div class='nested'><div><div class='a'></div></div></div>"
						+ "<div><div class='a b'></div></div></div><div><div class='a c'></div></div>"));
		final Frame nested = frame(page, 80, 30, 20);
		assertClip(nested, 0, 0, 20, 20);
		assertFalse(nested.dump, nested.clip.intersects(nested.bounds));
		assertClip(frame(page, 80, 31, 20), 0, 0, 200, 120);
		final Frame sibling = frame(page, 240, 32, 20);
		assertNull("the preceding containing block must not clip its sibling: " + sibling.dump, sibling.clip);
	}

	public void testStaticTableCellRetainsContainingBlockClip() throws Exception {
		final String page = onlyPage(pages(".outer{position:relative;width:100pt;height:100pt;overflow:hidden}"
				+ "table{width:100pt;border-spacing:0}td{padding:0}"
				+ ".a{position:absolute;left:120pt;top:10pt;width:31pt;height:21pt;background:red}",
				"<div class='outer'><table><tr><td><div class='a'></div></td></tr></table></div>"));
		final Frame absolute = frame(page, 120, 31, 21);
		assertClip(absolute, 0, 0, 100, 100);
		assertFalse(absolute.dump, absolute.clip.intersects(absolute.bounds));
	}

	public void testRelativeInlineEstablishesClipForIntermediateInlineBlock() throws Exception {
		final String page = onlyPage(pages(".crop{width:100pt;height:60pt;overflow:hidden}"
				+ ".context{position:relative}.wrapper{display:inline-block;width:10pt;height:10pt}"
				+ ".a{position:absolute;left:120pt;top:0;width:32pt;height:22pt;background:red}",
				"<div class='crop'><span class='context'><span class='wrapper'><span class='a'></span>"
						+ "</span></span></div>"));
		final Frame absolute = frame(page, 120, 32, 22);
		assertClip(absolute, 0, 0, 100, 60);
		assertFalse(absolute.dump, absolute.clip.intersects(absolute.bounds));
	}

	public void testViewportFixedChildDoesNotInheritFlowClip() throws Exception {
		final List<String> pages = pages(".outer{position:relative;width:20pt;height:20pt;overflow:hidden}"
				+ ".fixed{position:fixed;left:100pt;top:50pt;width:33pt;height:23pt;background:red}"
				+ ".a{position:absolute;left:40pt;top:0;width:34pt;height:24pt;background:blue}",
				"<div class='outer'><div><div class='fixed'></div><div class='a'></div></div></div>"
						+ "<p>ONE</p><p style='break-before:page'>TWO</p>");
		assertEquals(2, pages.size());
		assertClip(frame(pages.get(0), 40, 34, 24), 0, 0, 20, 20);
		for (final String page : pages) {
			final Frame fixed = frame(page, 100, 33, 23);
			assertNotNull(fixed.dump, fixed.clip);
			assertTrue("viewport-fixed content must escape ordinary ancestor overflow: " + fixed.dump,
					fixed.clip.contains(fixed.bounds));
		}
	}

	private record Frame(Rectangle2D.Double bounds, Rectangle2D.Double clip, String dump) { }

	private static Frame frame(final String page, final double x, final double width, final double height) {
		Frame found = null;
		for (final String line : page.split("\n")) {
			final Matcher frame = FRAME.matcher(line);
			if (!frame.find()) {
				continue;
			}
			final Rectangle2D.Double bounds = rectangle(frame);
			if (Math.abs(bounds.x - x) > 0.05 || Math.abs(bounds.width - width) > 0.05
					|| height >= 0 && Math.abs(bounds.height - height) > 0.05) {
				continue;
			}
			assertNull("ambiguous frame: " + page, found);
			final Matcher clip = CLIP.matcher(line);
			found = new Frame(bounds, clip.find() ? rectangle(clip) : null, line);
		}
		assertNotNull("missing frame x=" + x + " w=" + width + " h=" + height + ": " + page, found);
		return found;
	}

	private static Rectangle2D.Double rectangle(final Matcher m) {
		return new Rectangle2D.Double(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
				Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)));
	}

	private static void assertClip(final Frame frame, final double x, final double y, final double width,
			final double height) {
		assertNotNull(frame.dump, frame.clip);
		assertEquals(frame.dump, x, frame.clip.x, 0.05);
		assertEquals(frame.dump, y, frame.clip.y, 0.05);
		assertEquals(frame.dump, width, frame.clip.width, 0.05);
		assertEquals(frame.dump, height, frame.clip.height, 0.05);
	}

	private static String onlyPage(final List<String> pages) {
		assertEquals(pages.toString(), 1, pages.size());
		return pages.get(0);
	}

	private static List<String> pages(final String css, final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:A4;margin:36pt}body{margin:0;font:16px sans-serif}" + css
				+ "</style></head><body>" + body + "</body></html>";
		final Path dir = Files.createTempDirectory("containing-block-clip-");
		try {
			try (AutoCloseable scope = DisplayListDumper.scopedDir(dir.toString())) {
				final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
						null);
				try {
					session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
					session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
					CTISessionHelper.transcodeStream(session,
							new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
							URI.create("file:///containing-block-clip.html"), "text/html", "UTF-8");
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
				for (final Path file : files.toList()) {
					Files.deleteIfExists(file);
				}
			}
			Files.deleteIfExists(dir);
		}
	}
}
