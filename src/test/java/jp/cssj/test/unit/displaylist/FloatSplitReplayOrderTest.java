package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
 * Two photo floats with captions in a row with a clearfix, inside a float split by the page: on the next page each
 * caption stays under its own photo (2026-12-08, real-site round 23, cloudatlas.wmo.int: the split remainder of the row
 * was renumbered, the clearfix replayed before the right float's remainder and pushed that caption under the left
 * photo).
 */
public class FloatSplitReplayOrderTest extends TestCase {
	private static final Pattern CAPTION = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"(LEFTCAP|RIGHTCAP)\"");

	public void testCaptionStaysUnderItsPhoto() throws Exception {
		final List<String> pages = convert();
		assertEquals("pages", 2, pages.size());
		final Matcher m = CAPTION.matcher(pages.get(1));
		double left = Double.NaN, right = Double.NaN;
		while (m.find()) {
			if (m.group(3).equals("LEFTCAP")) {
				left = Double.parseDouble(m.group(1));
			} else {
				right = Double.parseDouble(m.group(1));
			}
		}
		assertFalse(pages.get(1), Double.isNaN(left) || Double.isNaN(right));
		assertTrue("right caption at x=" + right + ", left at x=" + left, right > left + 50);
	}

	private static String photo(final int h) {
		return "<img src=\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='108' height='" + h
				+ "'%3E%3Crect width='108' height='" + h + "' fill='%23369'/%3E%3C/svg%3E\">";
	}

	private static List<String> convert() throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: 400pt 400pt; margin: 20pt } body { margin: 0; font: 12pt sans-serif }"
				+ " * { box-sizing: border-box } .spacer { height: 230pt }"
				+ " .row:after { content: \"\"; clear: both; display: block }"
				+ " .photo { float: left; margin: 12px; text-align: center; width: 30% }"
				+ " .photo img { width: 100%; height: auto } .photo p { margin: 6px 0 }"
				+ "</style></head><body><div class=\"spacer\"></div><div style=\"float: left; width: 100%\">"
				+ "<div class=\"row\"><div class=\"photo\"><div>" + photo(190) + "</div><p>LEFTCAP</p></div>"
				+ "<div class=\"photo\"><div>" + photo(110) + "</div><p>RIGHTCAP</p></div></div></div></body></html>";
		final File dir = Files.createTempDirectory("float-split-replay").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final File[] dumps = dir.listFiles((d, name) -> name.startsWith("page-") && name.endsWith(".txt"));
		assertNotNull(dumps);
		Arrays.sort(dumps);
		final List<String> pages = new ArrayList<>();
		for (final File dump : dumps) {
			pages.add(Files.readString(dump.toPath(), StandardCharsets.UTF_8));
		}
		return pages;
	}
}
