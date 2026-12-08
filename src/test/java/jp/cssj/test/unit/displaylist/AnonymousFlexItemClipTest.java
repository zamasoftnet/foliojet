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
 * An image in a flex container with aspect-ratio and overflow: hidden is not clipped by its anonymous item (2026-12-08,
 * real-site round 23, aceboater.com: the item copied the container's aspect-ratio of its own narrower width and its
 * overflow, and cut the bottom of a square image in a related-article card).
 */
public class AnonymousFlexItemClipTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile(
			"AbsoluteRectFrame\\[w=[-0-9.]+ h=([-0-9.]+)\\] clip=\\[[-0-9.]+ [-0-9.]+ [-0-9.]+ ([-0-9.]+)\\]");
	private static final String IMG = "<img src=\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg'"
			+ " width='400' height='400'%3E%3Crect width='400' height='400' fill='%23369'/%3E%3C/svg%3E\">";

	public void testImageIsNotCutByTheItem() throws Exception {
		final String page = dump();
		final Matcher m = FRAME.matcher(page);
		assertTrue(page, m.find());
		final double image = Double.parseDouble(m.group(1));
		final double clip = Double.parseDouble(m.group(2));
		assertTrue("clip " + clip + " cuts the image " + image + ": " + page, clip >= image);
	}

	private static String dump() throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: A4; margin: 36pt } body { margin: 0 } * { box-sizing: border-box }"
				+ " .w { display: flex; align-items: center; justify-content: center; padding: 25px; overflow: hidden;"
				+ " width: 550px; aspect-ratio: 16/9 } img { display: block; height: auto; max-width: 100%; max-height: 100% }"
				+ "</style></head><body><span class=\"w\">" + IMG + "</span></body></html>";
		final File dir = Files.createTempDirectory("anon-flex-clip").toFile();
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
