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
 * A fixed box inside an ancestor with a negative z-index stays behind the content on every page (2026-12-08, real-site
 * round 23, chuo-alps.com: the header photo in {@code .pages-header { position: relative; z-index: -1 }} was behind the
 * text on the first page, and the following pages drew it last, over the footer's address).
 */
public class FixedNegativeContextTest extends TestCase {
	public void testRepeatedFixedBoxStaysBehindText() throws Exception {
		final String page = page2();
		final int frame = page.indexOf("h=300.00]");
		final int text = page.indexOf("Text[");
		assertTrue(page, frame >= 0 && text >= 0);
		assertTrue("the fixed box must be painted before (behind) the text\n" + page, frame < text);
	}

	private static String page2() throws Exception {
		final StringBuilder text = new StringBuilder();
		for (int i = 1; i < 300; ++i) {
			text.append("Line").append(i).append(' ');
		}
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: A4; margin: 36pt } body { margin: 0; font: 14pt serif }"
				+ " .hd { position: relative; z-index: -1 }"
				+ " .fx { position: fixed; top: 0; left: 0; width: 100%; height: 300pt; background: navy }"
				+ " .main { margin-top: 320pt }</style></head><body><div class=\"hd\"><div class=\"fx\"></div></div>"
				+ "<div class=\"main\">" + text + "</div></body></html>";
		final File dir = Files.createTempDirectory("fixed-in-negative-context").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return Files.readString(new File(dir, "page-0002.txt").toPath(), StandardCharsets.UTF_8);
	}
}
