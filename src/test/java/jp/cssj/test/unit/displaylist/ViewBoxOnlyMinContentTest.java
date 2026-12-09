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
 * An image without a natural size and no size given has no min-content: a flex item holding a viewBox-only SVG shrinks
 * (2026-12-09, real-site round 34, prusa3d.com: the breadcrumb's Font Awesome house kept its item 432pt wide and the
 * overflow: hidden list cut the crumbs after it).
 */
public class ViewBoxOnlyMinContentTest extends TestCase {
	private static String convert(final String html) throws Exception {
		final File dir = Files.createTempDirectory("viewboxmin").toFile();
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

	public void testMinWidthStays() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>table{width:100pt;border-spacing:0}td{padding:0;"
				+ "vertical-align:top}svg{display:block;min-width:160pt}</style></head><body><table><tr><td>"
				+ "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 200 60'><rect width='200' height='60'/></svg>"
				+ "</td><td>LABEL</td></tr></table></body></html>");
		final java.util.regex.Matcher m = java.util.regex.Pattern.compile("x=([0-9.]+) y=[0-9.]+ Text\\[\"LABEL").matcher(page);
		assertTrue(page, m.find());
		assertTrue(page, Double.parseDouble(m.group(1)) >= 160);
	}

	public void testNestedViewBoxOnlySvgShrinks() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>ol{display:flex;overflow:hidden;width:300px;"
				+ "list-style:none;padding:0}svg{display:block}</style></head><body><ol><li>"
				+ "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 576 512'><rect width='576' height='512'/></svg>"
				+ "</li><li>SUPPORT</li></ol></body></html>");
		assertTrue(page, page.contains("SUPPORT"));
		final java.util.regex.Matcher m = java.util.regex.Pattern.compile("x=([0-9.]+) y=[0-9.]+ Text\\[\"SUPPORT").matcher(page);
		assertTrue(page, m.find());
		assertTrue(page, Double.parseDouble(m.group(1)) < 200);
	}
}
