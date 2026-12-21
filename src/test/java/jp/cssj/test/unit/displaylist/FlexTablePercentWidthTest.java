package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;

/** Both table columns in semtech.com's wrapping flex row use the row width as their base (2026-12-20). */
public class FlexTablePercentWidthTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile(
			"x=([-0-9.]+) y=([-0-9.]+) (?:BackgroundBorder|AbsoluteRectFrame)\\[w=([0-9.]+)");
	private static final Pattern TEXT = Pattern.compile("x=([-0-9.]+) y=[-0-9.]+ Text\\[.*?\\] w=([0-9.]+)");
	private static final String PHOTO = "<img src=\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg'"
			+ " width='600' height='300'%3E%3Crect width='600' height='300' fill='%23c87830'/%3E%3C/svg%3E\">";

	private static void check(String name, String display, int shrink, String layout) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/flex-table-percent-in")).resolve(name + ".html");
		Files.writeString(input, "<!doctype html><style>@page{size:596pt 842pt;margin:0}body{margin:6pt}"
				+ ".row{display:flex;flex-wrap:wrap}.col{flex:0 " + shrink + " auto;width:50%;display:" + display
				+ ";background:#ddd;table-layout:" + layout + "}.cell{display:" + (display.equals("table") ? "table-cell" : "block")
				+ ";vertical-align:middle}img{max-width:100%;height:auto;display:block}</style>"
				+ "<div class=row><div class=col><div class=cell>" + PHOTO + "</div></div>"
				+ "<div class=col><div class=cell><p>The Academy for LoRaWAN is a comprehensive program that "
				+ "connects next-generation engineers with LoRaWAN standard-based low power wide area network "
				+ "(LPWAN) technology for applied learning and innovative research. The all-encompassing, hands-on "
				+ "curriculum teaches developers, enterprises, or students about the LoRaWAN open specification."
				+ "</p></div></div></div>");
		final List<String> pages;
		try (var geometry = DisplayListDumper.scopedDetailedGeometry(true)) {
			pages = DisplayListPages.of(input.toString(), "flex-table-percent-" + name);
		}
		assertEquals(pages.toString(), 1, pages.size());
		final String page = pages.getFirst();
		final Matcher frame = FRAME.matcher(page);
		boolean left = false, right = false;
		while (frame.find()) {
			final double x = Double.parseDouble(frame.group(1));
			assertEquals(page, 292, Double.parseDouble(frame.group(3)), 1);
			assertEquals(page, 6, Double.parseDouble(frame.group(2)), 1);
			left |= Math.abs(x - 6) <= 1;
			right |= Math.abs(x - 298) <= 1;
		}
		assertTrue(page, left && right);
		final Matcher text = TEXT.matcher(page);
		int words = 0;
		while (text.find()) {
			final double x = Double.parseDouble(text.group(1));
			assertTrue(page, x >= 297 && x + Double.parseDouble(text.group(2)) <= 591);
			++words;
		}
		assertTrue(page, words > 1);
	}

	public void testTable() throws Exception {
		check("table", "table", 0, "auto");
	}

	public void testShrink() throws Exception {
		check("shrink", "table", 1, "auto");
	}

	public void testFixedLayout() throws Exception {
		check("fixed", "table", 0, "fixed");
	}

	public void testBlock() throws Exception {
		check("block", "block", 0, "auto");
	}
}
