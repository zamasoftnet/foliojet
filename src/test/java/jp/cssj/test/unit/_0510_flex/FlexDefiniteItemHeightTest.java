package jp.cssj.test.unit._0510_flex;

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
 * A flex item of a definite height that ends above a page's cut line keeps its height when the line it is in goes on
 * to the next page (2026-12-01, dev.to's comments). A flex line split at a page break splits every item in it at the
 * cut line, and the kept side of each took the page down to the cut line: the 24px avatar beside a comment that went on
 * to the next page came out as tall as the rest of the page, a grey bar down the page. An item whose content goes on
 * past the cut line still takes the page to it.
 */
public class FlexDefiniteItemHeightTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("AbsoluteRectFrame\\[w=([0-9.]+) h=([0-9.]+)\\]");

	/** The display list of the first page of a document of 300pt square pages without margins. */
	private static String firstPage(final String writingMode, final String body) throws Exception {
		final String doc = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>@page{size:300pt 300pt;margin:0pt}"
				+ "html{writing-mode:" + writingMode + "} body{margin:0;font:10pt/12pt serif} p{margin:0}</style></head>"
				+ "<body>" + body + "</body></html>";
		final File dir = Files.createTempDirectory("flex-definite-item-height").toFile();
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

	public void testItemAboveTheCutKeepsItsHeight() throws Exception {
		final StringBuilder lines = new StringBuilder();
		for (int i = 0; i < 40; ++i) {
			lines.append("<p>line</p>");
		}
		final String page = firstPage("horizontal-tb", "<div style=\"display:flex;align-items:flex-start\">"
				+ "<div style=\"width:20pt;height:18pt;background:#777\"></div><div>" + lines + "</div></div>");
		final Matcher m = FRAME.matcher(page);
		assertTrue(page, m.find());
		assertEquals(20.0, Double.parseDouble(m.group(1)), 0.01);
		assertEquals("頁で割った行の項目が切れ目まで伸びています", 18.0, Double.parseDouble(m.group(2)), 0.01);
	}
}
