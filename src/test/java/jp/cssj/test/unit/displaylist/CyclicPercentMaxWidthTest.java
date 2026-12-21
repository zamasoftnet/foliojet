package jp.cssj.test.unit.displaylist;

import java.awt.geom.Rectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** A percentage maximum applies after the containing block has taken its width from the child (uqwimax.jp). */
public class CyclicPercentMaxWidthTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) (?:artifact )?"
			+ "AbsoluteRectFrame\\[w=([0-9.]+) h=([0-9.]+)\\]");
	private static final String CELL = "<table><tr><td>%s</td></tr></table>";
	private static final String FLEX = "<div style='display:flex'><div>%s</div></div>";
	private static final String BUTTON = "<span style='display:block;width:55px;height:20px;"
			+ "max-width:100%;background:red'></span>";

	private static List<Rectangle2D.Double> frames(final String name, final String body, final int count)
			throws Exception {
		final Path input = Files.createDirectories(Path.of("local/cyclic-percent-max-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>@page{size:300pt 300pt;margin:0}"
				+ "body{margin:0;font:12px/12pt sans-serif}table{border-spacing:0}td{padding:0;font:inherit}"
				+ "</style></head><body>" + body + "</body></html>");
		final List<String> pages = DisplayListPages.of(input.toString(), "cyclic-percent-max-" + name);
		assertEquals(name, 1, pages.size());
		final String page = pages.getFirst();
		final Matcher match = FRAME.matcher(page);
		final List<Rectangle2D.Double> boxes = new ArrayList<>();
		while (match.find()) {
			boxes.add(new Rectangle2D.Double(Double.parseDouble(match.group(1)), Double.parseDouble(match.group(2)),
					Double.parseDouble(match.group(3)), Double.parseDouble(match.group(4))));
		}
		assertEquals(name + "\n" + page, count, boxes.size());
		return boxes;
	}

	private static double textWidth(final String name, final String wrapper, final String style) throws Exception {
		final String box = "<div style='background:red;" + style + "'>Hello world here</div>";
		final Rectangle2D.Double frame = frames(name, wrapper.formatted(box), 1).getFirst();
		assertEquals(name + " should occupy one line", 12, frame.height, 0.01);
		return frame.width;
	}

	public void testTableCell() throws Exception {
		assertEquals(150, textWidth("cell", CELL, "width:200px;max-width:100%"), 0.01);
		assertEquals(75, textWidth("half", CELL, "width:200px;max-width:50%"), 0.01);
	}

	public void testFlexItem() throws Exception {
		assertEquals(150, textWidth("flex", FLEX, "width:200px;max-width:100%"), 0.01);
		assertEquals(142.5, textWidth("calc", FLEX, "width:200px;max-width:calc(100% - 10px)"), 0.01);
	}

	public void testEmptyButtons() throws Exception {
		checkButton("empty-cell", CELL);
		checkButton("empty-flex", FLEX);
	}

	private static void checkButton(final String name, final String wrapper) throws Exception {
		final Rectangle2D.Double button = frames(name, wrapper.formatted(BUTTON), 1).getFirst();
		assertEquals(name, 41.25, button.width, 0.01);
		assertEquals(name, 15, button.height, 0.01);
	}

	public void testButtonsShareTheRightEndOfTheRow() throws Exception {
		final String button = "<span style='display:inline-block'>" + BUTTON + "</span>";
		final List<Rectangle2D.Double> buttons = frames("header",
				"<div style='display:flex;justify-content:space-between'><div>L</div><div>"
						+ button + button + "</div></div>", 2);
		final Rectangle2D.Double first = buttons.getFirst(), second = buttons.getLast();
		assertEquals(41.25, first.width, 0.01);
		assertEquals(41.25, second.width, 0.01);
		assertEquals(first.y, second.y, 0.01);
		assertEquals(first.getMaxX(), second.x, 0.01);
		assertEquals(300, second.getMaxX(), 0.01);
	}

	public void testAutoWidthStaysAtTextWidth() throws Exception {
		final double natural = textWidth("natural", "%s", "display:inline-block;white-space:nowrap");
		assertEquals(natural, textWidth("auto-cell", CELL, "max-width:100%"), 0.01);
		assertEquals(natural, textWidth("auto-flex", FLEX, "max-width:100%"), 0.01);
	}

	/** Less available space than the specified width exercises the min-content measurement on the scratch page. */
	public void testShrinkToFitMinimum() throws Exception {
		final String wrapper = "<div style='width:100pt'><div style='%s'>%%s</div></div>";
		final String style = "width:200px;max-width:100%";
		assertEquals(150, textWidth("inline", wrapper.formatted("display:inline-block"), style), 0.01);
		assertEquals(150, textWidth("float", wrapper.formatted("float:left"), style), 0.01);
	}

	public void testFrameAndAbsoluteMinimum() throws Exception {
		final String item = "<div style='display:flex'><div style='background:red'><div style='box-sizing:%s;"
				+ "width:40pt;min-width:60pt;max-width:100%%;height:10pt;padding:0 5pt;margin:0 2pt'></div></div></div>";
		assertEquals(74, frames("content", item.formatted("content-box"), 1).getFirst().width, 0.01);
		assertEquals(64, frames("border", item.formatted("border-box"), 1).getFirst().width, 0.01);
	}
}
