package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** The shifted mobile footer on blocksite.co must stay off the page on every repetition (2026-12-20). */
public class FixedStaticPositionRepeatTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) AbsoluteRectFrame");

	private static List<String> pages(String name, String css, String boxes) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/fixed-static-in")).resolve(name + ".html");
		Files.writeString(input, "<!doctype html><style>@page{size:595pt 842pt;margin:36pt}body{margin:0}"
				+ "i{position:fixed;width:100%;height:100px;background:#c33}" + css + "</style>" + boxes
				+ "First<p style='break-before:page'>Second</p><p style='break-before:page'>Third</p>");
		final var pages = DisplayListPages.of(input.toString(), "fixed-static-" + name);
		assertEquals(pages.toString(), 3, pages.size());
		return pages;
	}

	public void testHorizontal() throws Exception {
		for (String page : pages("horizontal", "", "<div style='margin-left:300px'><i style='bottom:0'></i></div>"
				+ "<div style='position:relative;right:-100%'><i style='top:0;background:#33c'></i>"
				+ "<i style='left:0;top:10pt'></i></div>")) {
			final Matcher frame = FRAME.matcher(page);
			for (double x : new double[] { 261, 559, 36 }) {
				assertTrue(page, frame.find());
				assertEquals(page, x, 36 + Double.parseDouble(frame.group(1)), 1);
			}
			assertFalse(page, frame.find());
		}
	}

	public void testAutoTopAndVerticalWriting() throws Exception {
		for (String mode : List.of("horizontal-tb", "vertical-rl", "vertical-lr")) {
			final var pages = pages(mode, "html{writing-mode:" + mode + "}i{width:40pt;height:30pt}",
					"<div style='position:relative;top:60pt;left:25pt'><i></i></div>");
			final double x = mode.equals("vertical-rl") ? 523 - 40 + 25 : 25;
			for (String page : pages) {
				final Matcher frame = FRAME.matcher(page);
				assertTrue(page, frame.find());
				assertEquals(page, x, Double.parseDouble(frame.group(1)), 1);
				assertEquals(page, 60, Double.parseDouble(frame.group(2)), 1);
			}
		}
	}
}
