package jp.cssj.test.unit._0510_flex;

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
 * A replaced element of auto width and height stretched in a single-line row of a definite height takes that height
 * before its width, which its ratio then gives (2026-12-01, CSS Flexbox §9.8 1 and §9.2 3B, FlexItemBox.stretchedPage).
 * Bulma's logo, an svg with width="640" height="160" under {@code svg { width: auto; height: auto }} in an inline-flex
 * box of 160 x 40px, kept its natural size and covered the navigation; Chrome draws it 160 x 40px.
 */
public class FlexStretchedReplacedTest extends TestCase {
	private static String firstPage(final String style, final String body) throws Exception {
		final String doc = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>@page{size:300pt 300pt;margin:0pt}"
				+ "body{margin:0}" + style + "</style></head><body>" + body + "</body></html>";
		final File dir = Files.createTempDirectory("flex-stretched-replaced").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), doc, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
	}

	private static final String SVG = "<svg width=\"640\" height=\"160\" viewBox=\"0 0 640 160\">"
			+ "<rect width=\"640\" height=\"160\" fill=\"#0a0\"/></svg>";

	public void testLargeImageTakesTheLineHeight() throws Exception {
		final String page = firstPage("svg{width:auto;height:auto;background:#000}"
				+ ".f{display:inline-flex;width:300px;height:40px}", "<div class=\"f\">" + SVG + "</div>");
		// 160 x 40px (the container is 300 x 40px)
		assertTrue(page, page.contains("AbsoluteRectFrame[w=120.00 h=30.00]"));
		assertFalse(page, page.contains("AbsoluteRectFrame[w=480.00"));
	}

	public void testSmallImageGrowsToTheLineHeight() throws Exception {
		final String page = firstPage("svg{width:auto;height:auto;background:#000}"
				+ ".f{display:flex;width:300px;height:40px}",
				"<div class=\"f\">" + SVG.replace("\"640\" height=\"160\"", "\"64\" height=\"16\"") + "</div>");
		assertTrue(page, page.contains("AbsoluteRectFrame[w=120.00 h=30.00]"));
	}

	public void testAlignedImageKeepsItsSize() throws Exception {
		final String page = firstPage("svg{width:auto;height:auto;background:#000}"
				+ ".f{display:flex;align-items:center;width:300px;height:40px}",
				"<div class=\"f\">" + SVG.replace("\"640\" height=\"160\"", "\"64\" height=\"16\"") + "</div>");
		// not stretched: 64 x 16px
		assertTrue(page, page.contains("AbsoluteRectFrame[w=48.00 h=12.00]"));
	}
}
