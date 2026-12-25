package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import junit.framework.TestCase;

/**
 * The rest of a box drawn higher than it is laid out begins its page with a space of as much (RootBuilder,
 * spaceForRaisedContinuation). A box in it is still the first of the page (2026-12-25, measured round 121,
 * strada.tech): one that did not fit under the space went on to the same space on page after page, 32 of them.
 */
public class RaisedRestEmptyBoxTest extends TestCase {
	/** @param height of the empty box, on pages of 200pt that have 100pt left */
	private static List<String> pages(final String name, final String outer, final String inner, final int height)
			throws Exception {
		final File input = new File("local/raised-rest-in/" + name + ".html");
		input.getParentFile().mkdirs();
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>@page { size: 300pt 200pt; margin: 0 }"
				+ "body { margin: 0; background: #eee } p { margin: 0; font: 10pt/10pt serif }</style></head><body><div style='"
				+ outer + "'><div style='" + inner + "'><div style='height: 100pt'></div><div><div style='height: " + height
				+ "pt; background: #ccf'></div></div></div></div><p>AFTER</p></body></html>", StandardCharsets.UTF_8);
		return DisplayListPages.of(input.getPath(), "raised-rest-" + name);
	}

	private static void check(final String name, final String outer, final String inner) throws Exception {
		for (final int height : new int[] { 150, 190, 195, 250, 500 }) {
			final List<String> pages = pages(name + "-" + height, outer, inner, height);
			assertTrue(name + " " + height + ": " + pages.size() + " pages", pages.size() <= 2 + (height + 99) / 200);
			assertTrue(name + " " + height, String.join("", pages).contains("AFTER"));
		}
	}

	public void testRelativeOffset() throws Exception {
		check("relative", "position: relative; top: -15pt", "");
	}

	public void testTranslation() throws Exception {
		check("translation", "transform: translateY(-15pt)", "");
	}

	public void testLoweredInside() throws Exception {
		check("lowered", "transform: translateY(-15pt)", "transform: translateY(60pt)");
	}
}
