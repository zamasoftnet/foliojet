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
 * {@code isolation: isolate} creates a stacking context (2026-12-09, real-site round 26, malvernpanalytical.com: the
 * hero's {@code z-index: -1} picture went behind the hero's own dark background, which painted over it).
 */
public class IsolationStackingTest extends TestCase {
	public void testNegativeChildAboveTheBackground() throws Exception {
		final String page = dump("<!DOCTYPE html><html><body><div style='background:#222;position:relative;isolation:isolate;height:120px'>"
				+ "<div style='height:100px;position:relative;z-index:-1;background:#00c'>PIC</div></div></body></html>");
		final int background = page.indexOf("h=90.00]");
		assertTrue(page, background != -1);
		assertTrue(page, background < page.indexOf("drawer z=-1"));
	}

	/** Not on a table cell, whose float was drawn before, and so under, the cell's background (codex review). */
	public void testCellKeepsItsFloatAboveTheBackground() throws Exception {
		final String page = dump("<!DOCTYPE html><html><body><table style='border-spacing:0'><tr>"
				+ "<td style='isolation:isolate;background:yellow;width:250px;height:80px;padding:0'>"
				+ "<div style='float:left;width:100px;height:60px;background:red'>FLOATTD</div>TEXT</td></tr></table>"
				+ "</body></html>");
		final int background = page.indexOf("h=60.00]");
		assertTrue(page, background != -1);
		assertTrue(page, background < page.indexOf("FLOATTD"));
	}

	public static String dump(final String html) throws Exception {
		final File dir = Files.createTempDirectory("isolation").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
	}
}
