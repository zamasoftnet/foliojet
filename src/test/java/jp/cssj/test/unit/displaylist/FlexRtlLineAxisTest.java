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
 * The items of a horizontal flex container with {@code direction: rtl} run from the right (2026-11-30,
 * FlexBuilder.lineAxisRtl): the first item at the right, row-reverse from the left, auto margins on the physical side
 * they are written on, and flex-start of a column at the right. They ran from the left, which turned the stars of
 * rating widgets that reverse their order with {@code direction: rtl} the wrong way round. Positions as Chrome's.
 */
public class FlexRtlLineAxisTest extends TestCase {
	/** A text run of the dump: {@code Text["A1" ...]}, or {@code text logical="A1" ...} for right-to-left text. */
	private static final Pattern TEXT = Pattern
			.compile("x=(-?[0-9.]+) y=-?[0-9.]+ (?:Text\\[\"|text logical=\")([A-Z][0-9])\"");

	public void testRtlRows() throws Exception {
		final File dir = new File("local/flex-rtl-line-axis");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		// 300px = 225pt wide containers, 60px = 45pt items; the text at the left of each item, where it is measured
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "body { margin: 0 } div.f { width: 300px; display: flex; direction: rtl }"
				+ "span { display: block; width: 60px; text-align: left } span.w { width: 200px; flex-shrink: 0 }"
				+ "</style></head><body>"
				+ "<div class='f'><span>A1</span><span>B1</span><span>C1</span></div>"
				+ "<div class='f' style='flex-direction: row-reverse'><span>A2</span><span>B2</span><span>C2</span></div>"
				+ "<div class='f'><span style='margin-left: auto'>A3</span><span>B3</span><span>C3</span></div>"
				+ "<div class='f'><span style='margin-right: 12px'>A4</span><span>B4</span></div>"
				+ "<div class='f' style='flex-direction: column; align-items: flex-start'><span>A5</span>"
				+ "<span style='align-self: flex-end'>B5</span></div>"
				+ "<div class='f' style='flex-direction: column; height: 100px; align-items: flex-start'><span>A6</span>"
				+ "<span style='align-self: flex-end'>B6</span></div>"
				+ "<div style='width: 300px; display: flex'><span>A7</span><span>B7</span></div>"
				+ "<div class='f'><span class='w'>A8</span><span class='w'>B8</span></div>"
				+ "<div class='f' style='justify-content: flex-end'><span class='w'>A9</span><span class='w'>B9</span></div>"
				+ "</body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "flex-rtl"));
		final Map<String, Double> x = new HashMap<>();
		final Matcher m = TEXT.matcher(all);
		while (m.find()) {
			x.put(m.group(2), Double.parseDouble(m.group(1)));
		}
		for (final String name : new String[] { "A1", "B1", "C1", "A2", "C2", "A3", "B3", "C3", "A4", "B4", "A5", "B5",
				"A6", "B6", "A7", "B7", "A8", "B8", "A9", "B9" }) {
			assertTrue(name + "\n" + all, x.containsKey(name));
		}
		final double origin = x.get("A7");
		// the first item at the right, the others to its left
		assertEquals(all, origin + 180, x.get("A1"), 0.01);
		assertEquals(all, origin + 135, x.get("B1"), 0.01);
		assertEquals(all, origin + 90, x.get("C1"), 0.01);
		// row-reverse: from the left
		assertEquals(all, origin, x.get("A2"), 0.01);
		assertEquals(all, origin + 90, x.get("C2"), 0.01);
		// margin-left: auto on the first item leaves the room between it and the next
		assertEquals(all, origin + 180, x.get("A3"), 0.01);
		assertEquals(all, origin + 45, x.get("B3"), 0.01);
		assertEquals(all, origin, x.get("C3"), 0.01);
		// a physical margin-right stays at the right of its item
		assertEquals(all, origin + 171, x.get("A4"), 0.01);
		assertEquals(all, origin + 126, x.get("B4"), 0.01);
		// columns, streamed (auto height) and laid out at once (a height): flex-start at the right
		assertEquals(all, origin + 180, x.get("A5"), 0.01);
		assertEquals(all, origin, x.get("B5"), 0.01);
		assertEquals(all, origin + 180, x.get("A6"), 0.01);
		assertEquals(all, origin, x.get("B6"), 0.01);
		// ltr: unchanged
		assertEquals(all, origin + 45, x.get("B7"), 0.01);
		// a line that does not fit (two 150pt items): runs past the left, or with flex-end past the right
		assertEquals(all, origin + 75, x.get("A8"), 0.01);
		assertEquals(all, origin - 75, x.get("B8"), 0.01);
		assertEquals(all, origin + 150, x.get("A9"), 0.01);
		assertEquals(all, origin, x.get("B9"), 0.01);
	}
}
