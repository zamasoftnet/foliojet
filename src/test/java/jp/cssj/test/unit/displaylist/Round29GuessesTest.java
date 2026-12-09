package jp.cssj.test.unit.displaylist;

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
 * Real-site round 29 (2026-12-09): a full-area backdrop of negative z-index, a hidden fixed overlay shown by a :has()
 * guess.
 */
public class Round29GuessesTest extends TestCase {
	/** trunkbaseddevelopment.com: the white backdrop behind the content stays positioned and paints. */
	public void testNegativeZIndexBackdropStaysPositioned() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><style>"
				+ "html{height:100%} body{background:#5677fc;position:relative;min-height:100%;margin:0}"
				+ ".backdrop{position:absolute;top:0;right:0;bottom:0;left:0;z-index:-1;background:#fff}"
				+ "</style></head><body><div class=\"backdrop\"></div><h1>Heading</h1><p>Text</p></body></html>");
		// The backdrop stays positioned (its own drawer below the content) and fills the body (0 high in normal flow)
		assertTrue(page, page.contains("drawer z=-1\n    x=0.00 y=0.00 AbsoluteRectFrame[w=523.28 h=88.80]"));
	}

	/** boost.org: a hidden fixed overlay is not shown by a :has() its content does not meet. */
	public void testHiddenFixedOverlayStaysHidden() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><style>"
				+ ".modal{display:none;position:fixed;top:0;left:0;width:100px;height:100px}"
				+ "body > div:has(> .x){display:flex}"
				+ "</style></head><body><div class=\"modal\"><span>MODAL</span></div><p>END</p></body></html>");
		assertTrue(page, page.contains("END"));
		assertFalse(page, page.contains("MODAL"));
	}
	/**
	 * tokokai (round 28): the floats of a box that clips a definite height stay with it past a page break, clipped like
	 * its lines, instead of going to the head of the next page.
	 */
	public void testFloatsOfAClippedBoxAreNotCarried() throws Exception {
		final StringBuilder items = new StringBuilder();
		for (int i = 1; i <= 8; ++i) {
			items.append("<ul><li>D").append(i).append("</li><li>Title").append(i).append("</li></ul>");
		}
		final String[] pages = dumpPages("<!DOCTYPE html><html><head><style>"
				+ ".spacer{height:820px} .info{overflow:auto;height:160px} .info li:first-child{float:left}"
				+ "</style></head><body><div class=\"spacer\">SPACER</div><div class=\"info\">" + items
				+ "</div><p>AFTER1</p><p>AFTER2</p><p>AFTER3</p></body></html>");
		assertEquals(2, pages.length);
		assertTrue(pages[1], pages[1].contains("AFTER2"));
		assertFalse(pages[1], pages[1].contains("\"D6\"") || pages[1].contains("\"D7\"") || pages[1].contains("\"D8\""));
	}

	/** The display lists of every page (IsolationStackingTest.dump gives the first). */
	private static String[] dumpPages(final String html) throws Exception {
		final File dir = Files.createTempDirectory("round29").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final java.util.List<String> pages = new java.util.ArrayList<>();
		for (int i = 1;; ++i) {
			final File page = new File(dir, String.format("page-%04d.txt", i));
			if (!page.exists()) {
				return pages.toArray(new String[0]);
			}
			pages.add(Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
	}
}
