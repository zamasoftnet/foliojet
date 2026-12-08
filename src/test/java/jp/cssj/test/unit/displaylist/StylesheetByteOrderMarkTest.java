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
 * The first rule of a stylesheet that begins with a byte order mark applies (2026-12-09, real-site round 24,
 * irfca.org: the mark made the @font-face of the upright face invalid, and the whole page was set in the italic face).
 */
public class StylesheetByteOrderMarkTest extends TestCase {
	public void testFirstRuleApplies() throws Exception {
		final File dir = Files.createTempDirectory("stylesheet-bom").toFile();
		Files.write(new File(dir, "a.css").toPath(), "\uFEFF.hidden { display: none }\n".getBytes(StandardCharsets.UTF_8));
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"a.css\"></head>"
				+ "<body><p class=\"hidden\">HIDDEN</p><p>SHOWN</p></body></html>", StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.property("input.include", "**");
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final String page = Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
		assertTrue(page, page.contains("SHOWN"));
		assertFalse(page, page.contains("HIDDEN"));
	}
}
