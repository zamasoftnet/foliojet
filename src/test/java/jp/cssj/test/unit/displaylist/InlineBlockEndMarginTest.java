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
 * A positive end margin of a block-level box in a line does not count as a negative margin for the next box
 * (2026-12-09, real-site A/B, arstechnica.com: the -16px top of the text settings bar after the photo credit's
 * inline-flex with margin-bottom 16px took 16px more and the bar covered the credit).
 */
public class InlineBlockEndMarginTest extends TestCase {
	private static String convert(final String html) throws Exception {
		final File dir = Files.createTempDirectory("ibmargin").toFile();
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

	public void testNegativeTopAfterPositiveEnd() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{margin:0}body{margin:0;font:16px/20px sans-serif}"
				+ ".credit{display:inline-flex;margin-bottom:16px}.settings{margin-top:-16px;height:40px}</style></head>"
				+ "<body><div class='credit'>CREDIT</div><div class='settings'>SETTINGS</div></body></html>");
		final java.util.regex.Matcher m = java.util.regex.Pattern.compile("y=(-?[0-9.]+) Text\\[\"SETTINGS").matcher(page);
		assertTrue(page, m.find());
		// The credit's line is 15pt; its 12pt end margin and the bar's -12pt top cancel out
		assertEquals(page, 15, Double.parseDouble(m.group(1)), 0.5);
	}
}
