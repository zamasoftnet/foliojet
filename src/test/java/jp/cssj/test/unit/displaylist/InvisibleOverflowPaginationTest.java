package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;


/**
 * 2026-12-07, round 19, hillwalk-west-highland / hillwalk-dingle-way: a transparent
 * 100px carousel inserted two blank pages and moved the newsletter to page eight.
 */
public class InvisibleOverflowPaginationTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) Text\\[\"([^\"]*)\"");

	private static List<String> pages(final String name, final String html) throws Exception {
		final File dir = new File("local/invisible-overflow-input-" + name);
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		return DisplayListPages.of(input.getPath(), "invisible-overflow-" + name);
	}

	private static String document(final String css, final String body) {
		return "<!DOCTYPE html><html><head><style>"
				+ "@page{size:300pt 200pt;margin:0}body{margin:0;font:10pt/20pt serif}p{margin:0}"
				+ css + "</style></head><body>" + body + "</body></html>";
	}

	private static String lines() {
		final StringBuilder s = new StringBuilder();
		for (int i = 0; i < 40; ++i) {
			s.append("<p>L").append(i).append("</p>");
		}
		return s.toString();
	}

	private static double[] position(final List<String> pages, final String text) {
		for (int i = 0; i < pages.size(); ++i) {
			final Matcher m = TEXT.matcher(pages.get(i));
			while (m.find()) {
				if (m.group(3).contains(text)) {
					return new double[] { i + 1, Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
				}
			}
		}
		fail("Missing text " + text + "\n" + String.join("\n", pages));
		return null;
	}

	private static void samePosition(final List<String> expected, final List<String> actual, final String text) {
		final double[] a = position(expected, text), b = position(actual, text);
		assertEquals(text + " page", a[0], b[0], 0);
		assertEquals(text + " x", a[1], b[1], 0.05);
		assertEquals(text + " y", a[2], b[2], 0.05);
	}

	private static String framed(final String style, final String children) {
		return "<div style='border:1pt solid'><p>BEFORE</p><div style='height:75pt;"
				+ style + "'>" + children + "</div></div><p>AFTER</p>";
	}

	public void testTransparentOverflowKeepsTheSpecifiedSpace() throws Exception {
		final List<String> empty = pages("empty", document("", framed("", "")));
		assertEquals(1, empty.size());
		for (final String style : List.of("opacity:0", "opacity:0;visibility:hidden")) {
			final List<String> actual = pages("transparent-" + style.length(),
					document("", framed(style, lines())));
			assertEquals(String.join("\n", actual), 1, actual.size());
			samePosition(empty, actual, "BEFORE");
			samePosition(empty, actual, "AFTER");
			assertFalse(String.join("\n", actual).contains("Text[\"L"));
		}
	}

	/** Nothing follows the transparent box: its unpainted overflow must not keep further pages alive. */
	public void testTransparentOverflowAtTheEndAddsNoPage() throws Exception {
		for (final String parent : List.of("border:1pt solid", "", "float:left;width:200pt")) {
			final String body = "<div style='" + parent + "'><p>BEFORE</p><div style='height:75pt;opacity:0'>"
					+ lines() + "</div></div>";
			final List<String> actual = pages("end-" + parent.length(), document("", body));
			assertEquals(parent + "\n" + String.join("\n", actual), 1, actual.size());
		}
	}

	/**
	 * 2026-12-07, round 19, berkeley-rooms: a 100vh section at opacity 0 went whole to the next page and left a blank
	 * page. A box crossing the bottom of the page (100pt left) is cut there; one taller than a page goes on over the
	 * pages it needs, and its overflow still takes none.
	 */
	public void testCrossingTheCutLineCutsInPlace() throws Exception {
		// height, then the page and the y of AFTER
		for (final double[] c : List.of(new double[] { 150, 2, 50 }, new double[] { 450, 3, 150 })) {
			final String body = "<p>B1</p><p>B2</p><p>B3</p><p>B4</p><p>BEFORE</p><div style='height:" + c[0]
					+ "pt;opacity:0'>" + lines() + "</div><p>AFTER</p>";
			final List<String> actual = pages("cross-" + (int) c[0], document("", body));
			assertEquals(String.join("\n", actual), (int) c[1], actual.size());
			final double[] after = position(actual, "AFTER");
			assertEquals(c[0] + " page", c[1], after[0], 0);
			assertEquals(c[0] + " y", c[2], after[2], 0.05);
			assertFalse(String.join("\n", actual).contains("Text[\"L"));
		}
	}

	public void testInheritedZeroOpacityCannotBeMadeVisible() throws Exception {
		final String body = "<p>BEFORE</p><div style='opacity:0'><div style='height:75pt;opacity:1'>"
				+ "<div style='visibility:visible'>" + lines() + "</div></div></div><p>AFTER</p>";
		final List<String> actual = pages("inherited", document("", body));
		final List<String> empty = pages("inherited-empty", document("", body.replace(lines(), "")));
		assertEquals(1, actual.size());
		samePosition(empty, actual, "AFTER");
		assertFalse(String.join("\n", actual).contains("Text[\"L"));
	}

	public void testVisibleOverflowAndRestoredVisibilityRemainReadable() throws Exception {
		for (final boolean hidden : List.of(false, true)) {
			final String children = hidden ? "<div style='visibility:visible'>" + lines() + "</div>" : lines();
			final List<String> actual = pages("visible-" + hidden,
					document("", framed(hidden ? "visibility:hidden" : "", children)));
			assertTrue(String.join("\n", actual), actual.size() > 1);
			for (int i = 0; i < 40; ++i) {
				assertNotNull("L" + i, DisplayListPages.find(actual, "L" + i));
			}
			position(actual, "AFTER");
		}
	}

	public void testAutoHeightStillTakesItsContentHeight() throws Exception {
		final String body = "<div style='border:1pt solid'><p>BEFORE</p><div style='opacity:0'>"
				+ lines() + "</div></div><p>AFTER</p>";
		final List<String> hidden = pages("auto-hidden", document("", body));
		final List<String> visible = pages("auto-visible", document("", body.replace("opacity:0", "opacity:1")));
		assertTrue(hidden.size() > 1);
		assertEquals(visible.size(), hidden.size());
		samePosition(visible, hidden, "AFTER");
	}

	public void testForcedBreaksAroundTheBoxAreHonored() throws Exception {
		final String body = "<p>BEFORE</p><div style='height:75pt;opacity:0;page-break-before:always;"
				+ "page-break-after:always'>" + lines() + "</div><p>AFTER</p>";
		final List<String> actual = pages("forced", document("", body));
		assertEquals(3, actual.size());
		assertEquals(1, (int) position(actual, "BEFORE")[0]);
		assertEquals(3, (int) position(actual, "AFTER")[0]);
	}

	public void testForcedBreakInsideMatchesClipping() throws Exception {
		final String body = framed("opacity:0", "<p>ONE</p><p style='page-break-before:always'>TWO</p>" + lines());
		final List<String> actual = pages("forced-inside", document("", body));
		final List<String> clipped = pages("forced-inside-clipped",
				document("", body.replace("opacity:0", "opacity:0;overflow:hidden")));
		assertEquals(1, actual.size());
		samePosition(clipped, actual, "AFTER");
	}

	public void testVerticalDefiniteWidthKeepsTheSpecifiedSpace() throws Exception {
		for (final String flow : List.of("vertical-rl", "vertical-lr")) {
			final String css = "body{writing-mode:" + flow + "}";
			final String body = "<div style='border:1pt solid'><p>BEFORE</p><div style='width:75pt;opacity:0'>"
					+ lines() + "</div></div><p>AFTER</p>";
			final List<String> actual = pages(flow, document(css, body));
			final List<String> empty = pages(flow + "-empty", document(css, body.replace(lines(), "")));
			assertEquals(1, actual.size());
			samePosition(empty, actual, "AFTER");
		}
	}

	public void testSourceReplayKeepsTheInvisibleBoundary() throws Exception {
		final String body = "<div style='width:max-content'>" + framed("opacity:0", lines()) + "</div>";
		final List<String> actual = pages("replay", document("", body));
		final List<String> empty = pages("replay-empty", document("", body.replace(lines(), "")));
		assertEquals(1, actual.size());
		samePosition(empty, actual, "AFTER");
	}

	public void testWestHighlandAndDingleDoNotInsertBlankPages() throws Exception {
		int n = 0;
		for (final String html : List.of(WEST, DINGLE)) {
			final List<String> actual = pages("real-" + n, html);
			final List<String> clipped = pages("real-clipped-" + n,
					html.replace(".more-scroll {", ".more-scroll {overflow:hidden;"));
			assertEquals(5, clipped.size());
			assertEquals(String.join("\n", actual), 5, actual.size());
			samePosition(clipped, actual, "Suggested");
			samePosition(clipped, actual, "Subscribe");
			assertEquals(5, (int) position(actual, "Subscribe")[0]);
			++n;
		}
	}

	private static final String WEST = """
			<!doctype html><meta charset="utf-8"><style>@page {size:A4;margin:.5cm}
			* {box-sizing:border-box}
			body {margin:0;font:15px/1.4 sans-serif;color:black}
			.previous {height:100px;page-break-after:always}
			.preceding {height:454.41pt}
			section {width:95%;margin:30px auto;position:relative;overflow:hidden}
			.more-tours {border:1px solid #d5dfe8;padding:30px 15px}
			h3 {margin:0 0 20px;font-size:24px;line-height:28px;clear:both}
			.more-scroll {opacity:0;visibility:hidden;height:100px}
			.scroll-tour {display:block;background:white;margin:0 15px;border:1px solid #d5dfe8}
			.feat-image-tour {height:200px;position:relative}
			.tour-scroll-text {padding:20px;text-align:center}
			.trail-review {font-size:90%;margin:0 0 10px;display:block;font-style:italic}
			.tour-scroll-title {font:600 20px/20px sans-serif;padding:0;display:block;margin:0 0 10px}
			.tour-scroll-price {display:block}
			.tour-scroll-price strong {font-size:120%}
			.pps-text {display:inline-block;line-height:20px}
			.tour-button {display:block;max-width:170px;margin:20px auto 0;line-height:40px;height:40px;border-bottom:3px solid #ddd}
			.newsletter {padding:30px 0;overflow:hidden}
			.nl-title {font:100 22px/22px sans-serif;text-align:center;padding:0;margin:0 0 20px}
			</style><div class="previous">Preceding page 1</div><div class="previous">Preceding page 2</div><div class="previous">Preceding page 3</div><div class="previous">Preceding page 4</div><div class="preceding"></div><section><div class="more-tours"><h3>Suggested routes</h3><div class="more-scroll"><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Sample Hiking Route</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">View Details</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Sample Hiking Route</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">View Details</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Sample Hiking Route</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">View Details</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Sample Hiking Route</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">View Details</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Sample Hiking Route</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">View Details</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Sample Hiking Route</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">View Details</a></div></div></div></div></section><div class="newsletter"><div class="nl-title">Subscribe for <b>more walking stories</b></div></div>
			""";

	private static final String DINGLE = """
			<!DOCTYPE html>
			<html><head><meta charset="utf-8"/><style>@page {size:A4;margin:.5cm}
			* {box-sizing:border-box}
			body {margin:0;font:15px/1.4 sans-serif;color:black}
			.previous {height:100px;page-break-after:always}
			.preceding {height:319.41pt}
			section {width:95%;margin:30px auto;position:relative;overflow:hidden}
			.more-tours {border:1px solid #d5dfe8;padding:30px 15px}
			h3 {margin:0 0 20px;font-size:24px;line-height:28px;clear:both}
			.more-scroll {opacity:0;visibility:hidden;height:100px}
			.scroll-tour {display:block;background:white;margin:0 15px;border:1px solid #d5dfe8}
			.feat-image-tour {height:200px;position:relative}
			.tour-scroll-text {padding:20px;text-align:center}
			.trail-review {font-size:90%;margin:0 0 10px;display:block;font-style:italic}
			.tour-scroll-title {font:600 20px/20px sans-serif;padding:0;display:block;margin:0 0 10px}
			.tour-scroll-price {display:block}
			.tour-scroll-price strong {font-size:120%}
			.pps-text {display:inline-block;line-height:20px}
			.tour-button {display:block;max-width:170px;margin:20px auto 0;line-height:40px;height:40px;border-bottom:3px solid #ddd}
			.newsletter {padding:30px 0;overflow:hidden}
			.nl-title {font:100 22px/22px sans-serif;text-align:center;padding:0;margin:0 0 20px}
			</style></head><body><div class="previous">Preceding page 1</div><div class="previous">Preceding page 2</div><div class="previous">Preceding page 3</div><div class="previous">Preceding page 4</div><div class="preceding"></div><section><div class="more-tours"><h3>Suggested routes</h3><div class="more-scroll"><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Route 1 description 1<br/>Route 1 description 2<br/>Route 1 description 3</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">Details line 1<br/>Details line 2<br/>Details line 3<br/>Details line 4</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Route 2 description 1</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">Details line 1<br/>Details line 2<br/>Details line 3</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Route 3 description 1<br/>Route 3 description 2<br/>Route 3 description 3</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">Details line 1<br/>Details line 2<br/>Details line 3<br/>Details line 4</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Route 4 description 1</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">Details line 1<br/>Details line 2<br/>Details line 3</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Route 5 description 1<br/>Route 5 description 2<br/>Route 5 description 3</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">Details line 1<br/>Details line 2<br/>Details line 3<br/>Details line 4</a></div></div><div class="scroll-tour"><div class="feat-image-tour"></div><div class="tour-scroll-text"><div style="height:21px"></div><span class="trail-review">9/10 - 80 reviews</span><a class="tour-scroll-title">Route 6 description 1<br/>Route 6 description 2</a><span class="tour-scroll-price">from <strong>800</strong><span class="pps-text">per person</span></span><a class="tour-button">Details line 1<br/>Details line 2<br/>Details line 3<br/>Details line 4</a></div></div></div></div></section><div class="newsletter"><div class="nl-title">Subscribe for <b>more walking stories</b></div></div></body></html>
			""";
}
