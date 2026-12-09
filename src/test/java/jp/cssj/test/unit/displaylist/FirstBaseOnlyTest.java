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
 * Only the first base element with an href sets the document's base, as in HTML (2026-12-09, real-site round 34,
 * richardspens.com: a navigation menu pasted into the body brought its own base and every later image answered 404).
 */
public class FirstBaseOnlyTest extends TestCase {
	private static String convert(final String html) throws Exception {
		final File dir = Files.createTempDirectory("firstbase").toFile();
		Files.writeString(new File(dir, "ok.css").toPath(), ".e { display: none }");
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.property("input.include", "**");
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
	}

	public void testLaterBaseIsIgnored() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><base target='_top'><base href='./'>"
				+ "<base href='missing/'><link rel='stylesheet' href='ok.css'></head>"
				+ "<body><p class='e'>EEE</p><p>FFF</p></body></html>");
		assertFalse(page, page.contains("EEE"));
		assertTrue(page, page.contains("FFF"));
	}
}
