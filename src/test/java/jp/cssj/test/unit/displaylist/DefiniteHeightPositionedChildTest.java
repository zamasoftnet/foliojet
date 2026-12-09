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
 * A grid or flex container of a definite height whose content overflows it goes on over the pages, a positioned
 * child or not (2026-12-09, real-site round 32, michelin.co.jp: a 100dvh layout grid with a fixed sticky footer cut
 * the whole article after page 1).
 */
public class DefiniteHeightPositionedChildTest extends TestCase {
	/** The last page and the page count. */
	private static String all(final String display, final String position) throws Exception {
		final StringBuilder paras = new StringBuilder();
		for (int i = 0; i < 120; ++i) {
			paras.append("<p>para").append(i).append(" lorem ipsum dolor sit amet</p>");
		}
		final String html = "<!DOCTYPE html><html><head><style>body{margin:0}.b{display:" + display
				+ ";height:500px}.f{position:" + position + ";bottom:8rem;right:1rem}</style></head><body>"
				+ "<div class='b'><header>H</header><main>" + paras + "</main><div class='f'>F</div></div></body></html>";
		final File dir = Files.createTempDirectory("defheight").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		// the text past the paper stays in the display list, so the last page is what tells (fix-1102)
		int last = 0;
		while (new File(dir, String.format("page-%04d.txt", last + 1)).exists()) {
			++last;
		}
		return last == 0 ? "" : Files.readString(new File(dir, String.format("page-%04d.txt", last)).toPath(),
				StandardCharsets.UTF_8) + "|pages=" + last;
	}

	public void testGridWithFixedChild() throws Exception {
		final String pages = all("grid", "fixed");
		assertTrue(pages, pages.contains("para119") && !pages.endsWith("|pages=1"));
	}

	public void testFlexWithAbsoluteChild() throws Exception {
		final String pages = all("flex;flex-direction:column", "absolute");
		assertTrue(pages, pages.contains("para119") && !pages.endsWith("|pages=1"));
	}
}
