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
 * A rule after a line starting with {@code //} in a stylesheet does not apply, as in browsers (2026-12-09, real-site
 * round 24, tis-gdv.de: {@code // #anfang links ausblenden} before {@code a[href^="#"] { display: none !important }} hid
 * every link to a place on the page; ph-css reads {@code //} as a comment).
 */
public class LineCommentRuleTest extends TestCase {
	public void testRuleAfterDoubleSlashIsDropped() throws Exception {
		final String page = dump("<!DOCTYPE html><html><head><style>\n// hide links\na[href^=\"#\"] {\n  display: none !important;\n}\n"
				+ "</style></head><body><p><a href=\"#x\">LINKTEXT</a> after</p></body></html>");
		assertTrue(page, page.contains("LINKTEXT"));
	}

	private static String dump(final String html) throws Exception {
		final File dir = Files.createTempDirectory("line-comment-rule").toFile();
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
