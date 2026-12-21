package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** A fragment's remaining height must not narrow the section on vikingcloud.com (2026-12-20). */
public class AspectRatioFragmentTest extends TestCase {
	private static List<String> pages(String name, String body) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/aspect-ratio-fragment-in")).resolve(name + ".html");
		Files.writeString(input, "<!doctype html><style>@page{size:596pt 842pt;margin:36pt}body{margin:0}"
				+ ".navy{background:#1e3a8a;color:white}</style>" + body);
		return DisplayListPages.of(input.toString(), "aspect-ratio-fragment-" + name);
	}

	private static void checkWidth(String page, double width) {
		final Matcher frame = Pattern.compile("AbsoluteRectFrame\\[w=([0-9.]+) h=").matcher(page);
		assertTrue(page, frame.find());
		assertEquals(page, width, Double.parseDouble(frame.group(1)), 1);
		assertFalse(page, frame.find());
	}

	private static void checkFragment(String tag, String style, String height, double width) throws Exception {
		final List<String> pages = pages(tag + height, "<" + tag + " style='aspect-ratio:16/9;" + style + "'>"
				+ "<div style='height:" + height + "'>Before</div><section class='navy'>"
				+ "<p>Built by security assessors. AI governance from the security assessors leading brands trust.</p>"
				+ "<p>Second paragraph in navy.</p></section></" + tag + ">");
		assertEquals(pages.toString(), 2, pages.size());
		assertTrue(pages.getLast(), pages.getLast().contains("Built"));
		checkWidth(pages.getLast(), width);
	}

	public void testAutoWidth() throws Exception {
		checkFragment("main", "", "1200px", 524);
	}

	public void testStartsAtBreak() throws Exception {
		checkFragment("main", "", "770pt", 524);
	}

	public void testDefiniteWidth() throws Exception {
		checkFragment("div", "width:360pt", "1200px", 360);
	}

	public void testContinuationGrowsWithContent() throws Exception {
		final String page = pages("grow", "<main style='background:silver;aspect-ratio:16/9'>"
				+ "<div style='height:1200px'>Before</div><section class='navy' style='height:140pt'>"
				+ "Built</section></main>").getLast();
		final Matcher frame = Pattern.compile("AbsoluteRectFrame\\[w=524.00 h=([0-9.]+)\\]").matcher(page);
		assertTrue(page, frame.find());
		assertEquals(page, 270, Double.parseDouble(frame.group(1)), 1);
	}

	public void testFloat() throws Exception {
		checkWidth(pages("float", "<div class='navy' style='float:left;height:40px;aspect-ratio:2'>F</div>")
				.getFirst(), 60);
	}

	public void testPercentageOnContinuation() throws Exception {
		final var pages = pages("percent", "<style>@page{size:300pt 200pt;margin:0}</style>"
				+ "<div style='width:200pt;aspect-ratio:1/2'><div style='height:150pt'>A</div>"
				+ "<div style='break-before:page;height:25%;background:red'></div>B</div>");
		assertTrue(pages.toString(), pages.get(1).contains("AbsoluteRectFrame[w=200.00 h=100.00]"));
	}
}
