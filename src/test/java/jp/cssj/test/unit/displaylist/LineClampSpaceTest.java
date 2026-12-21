package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** The excerpt on cntraveler.com keeps the space before its first visible line (2026-12-20). */
public class LineClampSpaceTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("AbsoluteRectFrame\\[w=([0-9.]+) h=([0-9.]+)\\]");
	private static final String CLIP = " clip=\\[[-0-9.]+ ([-0-9.]+) [0-9.]+ ([0-9.]+)\\]";
	private static final Pattern LINE = Pattern.compile("y=([-0-9.]+) Text\\[\"(First|Second)\" asc=([0-9.]+)"
			+ " desc=([0-9.]+)\\]" + CLIP);
	private static final String TWO = "First<br>Second";
	private static final String THREE = TWO + "<br>Third";

	private static String page(String name, String css, String paragraph, String after) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/line-clamp-space-in")).resolve(name + ".html");
		Files.writeString(input, "<!doctype html><style>@page{size:400pt 500pt;margin:0}html{font-size:16px}"
				+ "body{margin:0;font:16px/1.5 serif}.clamp{display:-webkit-box;-webkit-box-orient:vertical;"
				+ "-webkit-line-clamp:2;overflow:hidden;text-overflow:ellipsis;background:#f6f6f2}"
				+ ".clamp p{margin:0}" + css + "</style><p>Before</p><div class='clamp'><div><div><p>"
				+ paragraph + "</p>" + after + "</div></div></div><p>After</p>");
		final var pages = DisplayListPages.of(input.toString(), "line-clamp-space-" + name);
		assertEquals(1, pages.size());
		return pages.getFirst();
	}

	private static void checkHeight(String page, double expected) {
		final Matcher frame = FRAME.matcher(page);
		assertTrue(page, frame.find());
		assertEquals(page, expected, Double.parseDouble(frame.group(2)), 0.01);
	}

	private static void checkLines(String page, double expected) {
		checkHeight(page, expected);
		final Matcher line = LINE.matcher(page);
		for (String word : new String[] { "First", "Second" }) {
			assertTrue(page, line.find());
			assertEquals(page, word, line.group(2));
			final double y = Double.parseDouble(line.group(1));
			final double height = Double.parseDouble(line.group(3)) + Double.parseDouble(line.group(4));
			final double top = Double.parseDouble(line.group(5));
			assertTrue(page, y >= top && y + height <= top + Double.parseDouble(line.group(6)) + 0.01);
		}
		assertFalse(page, page.contains("Third"));
	}

	public void testPadding() throws Exception {
		checkLines(page("padding", ".clamp p{padding-top:2.5rem}", THREE, ""), 66);
		checkLines(page("border", ".clamp{padding-bottom:6pt;border-bottom:3pt solid}"
				+ ".clamp p{border-top:4pt solid;padding-bottom:9pt}", THREE, ""), 49);
	}

	public void testMargin() throws Exception {
		checkLines(page("margin", ".clamp p{margin-top:16px}", THREE, ""), 48);
	}

	public void testTallerLines() throws Exception {
		checkLines(page("taller", ".clamp{font-size:18px}.clamp p{font-size:20px}", THREE, ""), 45);
	}

	public void testExactlyTwo() throws Exception {
		final String page = page("two", ".clamp p{padding:12pt 0 9pt}", TWO, "");
		checkLines(page, 57);
		assertFalse(page, page.contains("…"));
	}

	public void testImage() throws Exception {
		final String image = "<img style='display:block;width:60pt;height:90pt' src='"
				+ Path.of("files/unittest/red.png").toUri() + "'>";
		for (String text : new String[] { THREE, TWO }) {
			final String page = page(text.equals(THREE) ? "image" : "only-image", "", text, image);
			checkLines(page, 36);
			final Matcher img = Pattern.compile("y=([-0-9.]+) AbsoluteRectFrame\\[w=60.00 h=90.00\\]" + CLIP)
					.matcher(page);
			assertTrue(page, img.find());
			assertTrue(page, Double.parseDouble(img.group(1)) + 0.01 >= Double.parseDouble(img.group(2))
					+ Double.parseDouble(img.group(3)));
		}
	}

	public void testSmallerSizes() throws Exception {
		checkHeight(page("max", ".clamp{max-height:20pt}", THREE, ""), 20);
		checkHeight(page("height", ".clamp{height:24pt}", THREE, ""), 24);
	}

	public void testFollowingFloatAndTable() throws Exception {
		checkLines(page("float", "", TWO, "<div style='float:left;width:20pt;height:90pt;background:red'></div>"), 36);
		checkLines(page("table", "", TWO, "<table><tr><td style='height:90pt'>Table</td></tr></table>"), 36);
	}

	public void testVertical() throws Exception {
		final String page = page("vertical", "html{writing-mode:vertical-rl}.clamp p{padding-right:30pt}", THREE, "");
		final Matcher frame = FRAME.matcher(page);
		assertTrue(page, frame.find());
		assertEquals(page, 66, Double.parseDouble(frame.group(1)), 0.01);
	}

	public void testMinimumAndIndependentChild() throws Exception {
		final String one = ".clamp{-webkit-line-clamp:1;line-height:20px}";
		checkHeight(page("min", one + ".clamp{min-height:80px}", TWO, ""), 60);
		checkHeight(page("auto-margin", one + ".clamp p{width:fit-content;margin:auto}", THREE, ""), 15);
		final String vertical = page("min-width", one + "html{writing-mode:vertical-rl}.clamp{min-width:80px}", TWO, "");
		final Matcher frame = FRAME.matcher(vertical);
		assertTrue(vertical, frame.find());
		assertEquals(vertical, 60, Double.parseDouble(frame.group(1)), 1);
	}
}
