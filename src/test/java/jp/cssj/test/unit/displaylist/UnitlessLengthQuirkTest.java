package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * In quirks mode (no DOCTYPE) a unitless length is in px, as in browsers (the HTML Standard's unitless length quirk,
 * 2026-12-08, real-site round 22, woodgears.ca: {@code div.th img { width: 192; height: 126 }} were dropped and the
 * photos took their own size). In standards mode the declaration is still invalid.
 */
public class UnitlessLengthQuirkTest extends TestCase {
	private static final String IMG = "<img src=\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg'"
			+ " width='200' height='131'%3E%3Crect width='200' height='131' fill='%23c87'/%3E%3C/svg%3E\">";
	private static final Pattern FRAME = Pattern.compile("AbsoluteRectFrame\\[w=([-0-9.]+) h=([-0-9.]+)\\]");

	public void testQuirksModeTakesPx() throws Exception {
		assertEquals("75.00x45.00", imageSize(""));
	}

	public void testStandardsModeDropsIt() throws Exception {
		assertEquals("150.00x98.25", imageSize("<!DOCTYPE html>"));
	}

	/**
	 * Any DOCTYPE turns the quirk off: HTML 4.01 Transitional with a system identifier is limited quirks in browsers,
	 * where unitless lengths are invalid (the gate's yahoo.html and its digest, 2026-12-08).
	 */
	public void testLegacyDoctypeDropsIt() throws Exception {
		assertEquals("150.00x98.25", imageSize("<!DOCTYPE HTML PUBLIC \"-//W3C//DTD HTML 4.01 Transitional//EN\""
				+ " \"http://www.w3.org/TR/html4/loose.dtd\">"));
	}

	private static String imageSize(final String doctype) throws Exception {
		final String html = doctype + "<html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: A4; margin: 20mm } body { margin: 0 } img { width: 100; height: 60 }"
				+ "</style></head><body>" + IMG + "</body></html>";
		final File dir = Files.createTempDirectory("unitless-length-quirk").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final String page = Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
		final Matcher m = FRAME.matcher(page);
		assertTrue(page, m.find());
		return m.group(1) + "x" + m.group(2);
	}
}
