package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * The top margin of a first child that collapses through the open top of a parent of a set height (2026-11-28,
 * BlockBuilder): in CSS 2.1 §8.3.1 and Chrome the parent goes down with the margin, so its end does too. The parent
 * here keeps its place and holds the margin inside; it ended at its top plus its height, and the next box ran over its
 * content (usa.gov's breadcrumb under the heading). Expected positions are Chrome's.
 */
public class MarginCollapseThroughTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("y=([-0-9.]+) Text\\[\"([A-Z0-9-]+)\"");

	public void testSetHeightParentEndsAfterTheCollapsedMargin() throws Exception {
		final File dir = new File("local/margin-collapse-through-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "body { margin: 0; font: 16px/1 sans-serif } p { margin: 0 } .c { margin-top: 16px }"
				+ "</style></head><body><p>TOP</p>"
				+ "<div><p class='c'>AUTO</p></div><p>AFTER1</p>"
				+ "<div style='height:20px'><p class='c'>FIXED</p></div><p>AFTER2</p>"
				+ "<div style='height:20px'><div><p class='c'>NESTED</p></div></div><p>AFTER3</p>"
				+ "<div style='height:20px;padding-top:1px'><p class='c'>PADDED</p></div><p>AFTER4</p>"
				+ "</body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "margin-collapse-through"));
		final Map<String, Double> y = new HashMap<String, Double>();
		final Matcher t = TEXT.matcher(all);
		while (t.find()) {
			y.putIfAbsent(t.group(2), Double.parseDouble(t.group(1)));
		}
		// an auto height: the line after the child, as before
		assertEquals(all, y.get("AUTO") + 12, y.get("AFTER1"), 0.01);
		// a set height of 20px (15pt) from where the child starts, not over it
		assertEquals(all, y.get("FIXED") + 15, y.get("AFTER2"), 0.01);
		// through an auto box inside the box of a set height
		assertEquals(all, y.get("NESTED") + 15, y.get("AFTER3"), 0.01);
		// padding seals the top: the margin stays inside, the content box ends 20px after it, the text runs over it (as
		// in Chrome)
		assertEquals(all, y.get("PADDED") - 12 + 15, y.get("AFTER4"), 0.01);
	}
}
