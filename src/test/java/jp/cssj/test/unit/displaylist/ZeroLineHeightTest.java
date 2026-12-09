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
 * Lines with line-height: 0 do not advance, bulleted or not (2026-12-09, real-site round 34, jperm.net: a fixed menu
 * of nested lists with line-height: 0 grew 8.4pt an item and ran over the body text; a negative half-leading descent
 * was lost and the bullet image counted its height).
 */
public class ZeroLineHeightTest extends TestCase {
	private static String convert(final String html) throws Exception {
		final File dir = Files.createTempDirectory("zerolh").toFile();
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

	private static void assertBelowTop(final String list) throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>body{margin:0;font:16px serif}ul,p{margin:0}"
				+ ".z{line-height:0}</style></head><body><div class='z'>" + list + "</div><p>FFF</p></body></html>");
		final int i = page.indexOf("Text[\"FFF");
		assertTrue(page, i > 0);
		final String line = page.substring(page.lastIndexOf('\n', i) + 1, i);
		final double y = Double.parseDouble(line.replaceAll(".*y=(-?[0-9.]+).*", "$1"));
		assertTrue(page, Math.abs(y) < 2);
	}

	public void testParagraphs() throws Exception {
		assertBelowTop("<p>A</p><p>B</p><p>C</p><p>D</p><p>E</p>");
	}

	public void testBulletedList() throws Exception {
		assertBelowTop("<ul><li>A<li>B<li>C<li>D<li>E</ul>");
	}
}
