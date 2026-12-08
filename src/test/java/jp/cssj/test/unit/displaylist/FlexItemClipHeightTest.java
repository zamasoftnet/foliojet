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
 * A row flex item with a specified height and overflow: hidden keeps that height and clips its content to it
 * (2026-12-08, real-site round 23, usd.edu: a 20px language toggle with text-indent: 9999px grew to its wrapped label,
 * and the label showed down every page under the fixed header).
 */
public class FlexItemClipHeightTest extends TestCase {
	private static final Pattern CLIP = Pattern.compile("Text\\[\"x\".*clip=\\[[-0-9.]+ [-0-9.]+ [-0-9.]+ ([-0-9.]+)\\]");

	public void testClippedItemKeepsItsHeight() throws Exception {
		final String page = dump();
		final Matcher m = CLIP.matcher(page);
		assertTrue(page, m.find());
		assertEquals(page, 15.0, Double.parseDouble(m.group(1)), 0.01);
	}

	private static String dump() throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: A4; margin: 36pt } body { margin: 0; font: 18px/1.2 sans-serif; word-wrap: break-word }"
				+ " .b { display: flex; align-items: center; width: 26px; height: 28px }"
				+ " .s { display: inline-block; width: 20px; height: 20px; overflow: hidden; text-indent: 9999px }"
				+ "</style></head><body><div class=\"b\"><span class=\"s\">Expand language menu</span></div>"
				+ "<p>Body</p></body></html>";
		final File dir = Files.createTempDirectory("flex-item-clip-height").toFile();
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
