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
 * A grid item that ends before the cut line keeps its own height when its row is split (2026-12-09, real-site round
 * 35, plantuml.com: a 30px overflow: hidden header beside a long main grew to the cut line and its background covered
 * the text on every page but the last).
 */
public class GridFinishedItemSplitTest extends TestCase {
	private static String convert(final String html) throws Exception {
		final File dir = Files.createTempDirectory("gridfin").toFile();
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

	public void testFinishedItemKeepsHeight() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{size:300px 240px;margin:20px}body,p{margin:0}"
				+ ".g{display:grid;grid-template-columns:60px 1fr}aside{grid-row:1/3}header{grid-column:2;grid-row:1;"
				+ "height:30px;z-index:10;overflow:hidden;background:#edeff3}main{grid-column:2;grid-row:2}p{height:80px}"
				+ "</style></head><body><div class='g'><aside>NAV</aside><header>HEADER</header>"
				+ "<main><p>BODY ONE</p><p>BODY TWO</p><p>BODY THREE</p></main></div></body></html>");
		assertTrue(page, page.contains("\"ONE"));
		assertTrue(page, page.contains("h=22.50"));
		assertFalse(page, page.contains("h=150.00"));
	}
}
