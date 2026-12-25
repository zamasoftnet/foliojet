package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** On elimparcial.com the footer after an empty ad slot was drawn below the sheet (2026-12-20). */
public class AbsolutePastPageEndTest extends TestCase {
	private static final String HTML = """
			<!doctype html><meta charset="utf-8"><style>
			@page { size: A4; margin: 36pt }
			body { margin: 0 }
			.layout { position: relative }
			.feeds { min-height: 1500px }
			.footer { position: absolute; width: 100%%; background: #222; color: white }
			%s
			</style>
			<div class="layout">
			  <p>ARTICLE text</p>
			  <div class="feeds"></div>
			  <div class="footer"><p>FOOTERTEXT Boletín</p><p>FOOTERTEXT Copyright</p></div>
			</div>
			<p>AFTERTEXT</p>
			""";

	/** Where the empty box begins: it is higher than a page, so it is cut where it stands (2026-12-25). */
	private static final double FEEDS = 41.28;

	private List<String> pages(String css, int passes) throws Exception {
		final String name = "absolute-past-end-" + getName() + "-" + passes;
		final Path input = Files.createDirectories(Path.of("local", "absolute-past-end-in")).resolve(name + ".html");
		Files.writeString(input, HTML.formatted(css));
		return DisplayListPages.of(input.toString(), name, Map.of("processing.pass-count", Integer.toString(passes)));
	}

	private static double y(List<String> pages, String word, int page) {
		final double[] point = DisplayListPages.find(pages, word);
		assertNotNull(pages.toString(), point);
		assertEquals(pages.toString(), page, (int) point[0]);
		return point[1];
	}

	private static void checkFooter(List<String> pages, int page, double start) {
		assertEquals(pages.toString(), page, pages.size());
		assertEquals(pages.toString(), 2, String.join("", pages).split("FOOTERTEXT", -1).length - 1);
		final double first = y(pages, "FOOTERTEXT", page);
		final double last = y(pages, "Copyright", page);
		final double after = y(pages, "AFTERTEXT", page);
		assertEquals(pages.toString(), start + 13.44, first, 1);
		assertTrue(pages.toString(), first > 0 && first < last && last < 770);
		assertEquals(pages.toString(), page == 1 ? start : first, after, 1);
	}

	public void testStaticPosition() throws Exception {
		for (int passes : new int[] { 1, 2 }) {
			checkFooter(pages("", passes), 2, FEEDS + 1125 - 769.89);
		}
	}

	public void testInitialContainingBlock() throws Exception {
		checkFooter(pages(".layout{position:static}", 1), 2, FEEDS + 1125 - 769.89);
	}

	private static void checkExplicit(List<String> pages, int page, double start) {
		assertEquals(pages.toString(), page + 1, pages.size());
		assertEquals(start + 13.44, y(pages, "FOOTERTEXT", page), 1);
		assertFalse(pages.getLast().contains("FOOTERTEXT"));
		y(pages, "AFTERTEXT", page + 1);
	}

	public void testExplicitTop() throws Exception {
		for (int passes : new int[] { 1, 2 }) {
			checkExplicit(pages(".footer{top:1500px}", passes), 1, 1125);
		}
	}

	public void testExplicitTopOnContinuation() throws Exception {
		// The inset starts on page 2, where the containing block continues.
		checkExplicit(pages(".feeds{break-before:page}.footer{top:1500px}", 1), 2, 1125);
	}

	public void testPageBoundary() throws Exception {
		final var pages = pages("@page{size:600pt 800pt;margin:30pt}.layout{margin-top:100pt}.footer{top:640pt}", 1);
		checkExplicit(pages, 1, 740);
	}

	public void testPushedWhole() throws Exception {
		checkFooter(pages(".feeds{break-before:page}", 1), 3, 1125 - 769.89);
		checkFooter(pages(".feeds{background:#ddd}", 1), 2, FEEDS + 1125 - 769.89);
	}

	public void testAutoWidthFloatReplay() throws Exception {
		final String css = ".layout{float:left;width:auto;min-width:500pt;max-width:500pt}body>p{clear:both}";
		final var pages = pages(css, 1);
		assertEquals(pages.toString(), 2, pages.size());
		assertEquals(1125 - 769.89 + 13.44, y(pages, "FOOTERTEXT", 2), 1);
		assertEquals(1125 - 769.89, y(pages, "AFTERTEXT", 2), 1);
		checkExplicit(pages(css + ".footer{top:1500px}", 1), 1, 1125);
	}

	public void testExplicitTopDoesNotAddPage() throws Exception {
		final var pages = pages(".feeds{min-height:0}.footer{top:1500px}"
				+ "body:before{content:'FIXED';position:fixed;top:0}", 1);
		assertEquals(pages.toString(), 1, pages.size());
		assertTrue(pages.getFirst().contains("FIXED"));
		y(pages, "AFTERTEXT", 1);
		assertEquals(1125 + 13.44, y(pages, "FOOTERTEXT", 1), 1);
	}

	public void testMultipleEmptyFragments() throws Exception {
		checkFooter(pages(".feeds{min-height:2150px}", 1), 2, FEEDS + 1612.5 - 2 * 769.89);
		checkExplicit(pages(".feeds{min-height:2150px}.footer{top:2150px}", 1), 1, 1612.5);
	}

	public void testSamePage() throws Exception {
		checkFooter(pages(".feeds{min-height:100pt}", 1), 1, FEEDS + 100);
	}

	public void testOnlyStartChoosesPage() throws Exception {
		final var pages = pages(".footer{top:745pt}.footer p+p{margin-top:100pt}", 1);
		assertEquals(2, pages.size());
		assertEquals(745 + 13.44, y(pages, "FOOTERTEXT", 1), 1);
		assertTrue(y(pages, "Copyright", 1) > 842);
		assertFalse(pages.get(1).contains("FOOTERTEXT"));
		y(pages, "AFTERTEXT", 2);
	}

	public void testVertical() throws Exception {
		for (String mode : List.of("vertical-rl", "vertical-lr")) {
			final String css = "html{writing-mode:" + mode + "}.feeds{min-height:0;min-width:800pt}.footer{width:60pt}";
			checkVertical(mode, pages(css, 1), 2, FEEDS + 800 - 523.28);
			final String edge = mode.equals("vertical-rl") ? "right" : "left";
			checkVertical(mode, pages(css + ".footer{" + edge + ":800pt}", 1), 1, 800);
		}
	}

	private static void checkVertical(String mode, List<String> pages, int page, double start) {
		assertEquals(pages.toString(), 2, pages.size());
		y(pages, "FOOTERTEXT", page);
		y(pages, "AFTERTEXT", 2);
		final var frame = Pattern.compile("x=([-0-9.]+) y=[-0-9.]+ AbsoluteRectFrame").matcher(pages.get(page - 1));
		assertTrue(pages.toString(), frame.find());
		assertEquals(mode, mode.equals("vertical-rl") ? 523.28 - start - 60 : start,
				Double.parseDouble(frame.group(1)), 1);
	}
}
