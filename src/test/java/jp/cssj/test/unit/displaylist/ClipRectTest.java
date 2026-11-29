package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * CSS 2.1's {@code clip: rect()} on absolutely positioned boxes (2026-11-28; it was read and not used): a
 * visually-hidden text written with the clip alone printed in full. {@code auto} is the box's edge; a box that is not
 * absolutely positioned is not clipped.
 */
public class ClipRectTest extends TestCase {
	private static final Pattern CLIP = Pattern
			.compile("Text\\[\"([A-Z]+)\"[^\\]]*\\] clip=\\[([-0-9.]+) ([-0-9.]+) ([-0-9.]+) ([-0-9.]+)\\]");

	public void testClipRect() throws Exception {
		final File dir = new File("local/clip-rect-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "body { margin: 0; font: 16px sans-serif } span { white-space: nowrap }"
				+ ".a { position: absolute; top: 0; left: 0; clip: rect(0 0 0 0) }"
				+ ".b { position: absolute; top: 100px; left: 0; clip: rect(0, 40px, auto, 0) }"
				+ ".c { clip: rect(0 0 0 0) }"
				+ "</style></head><body><p><span class='a'>HIDDEN</span><span class='b'>PART</span>"
				+ "<span class='c'>STATIC</span></p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "clip-rect"));
		final Matcher m = CLIP.matcher(all);
		boolean hidden = false, part = false;
		while (m.find()) {
			final double w = Double.parseDouble(m.group(4)), h = Double.parseDouble(m.group(5));
			switch (m.group(1)) {
			case "HIDDEN" -> {
				hidden = true;
				assertEquals(all, 0, w, 0.01);
				assertEquals(all, 0, h, 0.01);
			}
			case "PART" -> {
				part = true;
				// 40px = 30pt wide, the box's height tall (auto)
				assertEquals(all, 30, w, 0.01);
				assertTrue(all, h > 10);
			}
			case "STATIC" -> fail("a static box is clipped: " + all);
			default -> {
			}
			}
		}
		assertTrue(all, hidden && part);
	}
}
