package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

import junit.framework.TestCase;

/**
 * A flex item of opacity 0 keeps its specified height instead of growing to its content (2026-12-20, real-site round
 * 107, etsi.org). The site's menu, hidden with {@code height: 0; opacity: 0; visibility: hidden} in a wrapping row of
 * its fixed header, grew to its submenus and made the header 385pt tall on every page, over the text. Chrome keeps the
 * item 0 high. A visible item still grows to its content, which COPPER does on purpose (2026-12-01).
 */
public class FlexOpacityZeroItemTest extends TestCase {
	private static Map<String, double[]> layout(final String name, final String itemStyle) throws Exception {
		final File dir = new File("local/" + name + "-input");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>@page{size:300pt 400pt;margin:0}"
				+ "body{margin:0;font:12px/20px sans-serif}.f{display:flex;flex-wrap:wrap}.f>b{width:100%}"
				+ ".m div{height:30px}</style></head><body><div class='f'><b>HEAD</b><div class='m' style='" + itemStyle
				+ "'><div>M1</div><div>M2</div><div>M3</div></div></div><p style='margin:0'>AFTER</p></body></html>",
				StandardCharsets.UTF_8);
		return EndTagReopenTest.texts(input.getPath(), name);
	}

	public void testHiddenItemKeepsItsHeight() throws Exception {
		final Map<String, double[]> texts = layout("flex-opacity-zero", "height:0;opacity:0;visibility:hidden");
		// HEAD's line (15pt), then the item of height 0: AFTER right below HEAD
		assertEquals(15, texts.get("AFTER")[1], 1);
	}

	public void testOpacityAloneKeepsItsHeight() throws Exception {
		final Map<String, double[]> texts = layout("flex-opacity-zero-only", "height:0;opacity:0");
		assertEquals(15, texts.get("AFTER")[1], 1);
	}

	public void testVisibleItemStillGrows() throws Exception {
		// 3 x 30px = 67.5pt under HEAD's 15pt
		final Map<String, double[]> texts = layout("flex-opacity-zero-visible", "height:0");
		assertEquals(82.5, texts.get("AFTER")[1], 1);
	}

	public void testPercentageAndBorderBox() throws Exception {
		for (String height : new String[] { "50%", "calc(40% + 10px)", "20px" }) {
			final boolean border = height.equals("20px");
			final String name = "flex-opacity-size-" + (border ? "border" : height.startsWith("calc") ? "mixed" : "percent");
			final File input = new File("local/" + name + ".html");
			input.getParentFile().mkdirs();
			Files.writeString(input.toPath(), "<!doctype html><style>@page{margin:0}body{margin:0;font:12px/20px serif}"
					+ ".f{display:flex;flex-wrap:wrap;align-content:start;width:100px;" + (border ? "" : "height:100px")
					+ "}.f>div{width:100px}</style><div class=f><div style='opacity:0;height:" + height
					+ (border ? ";padding:5px;box-sizing:border-box" : "")
					+ "'><div style='height:150px'></div></div><div>SHOWN</div></div>");
			assertEquals(height, border ? 15 : 37.5, EndTagReopenTest.texts(input.getPath(), name).get("SHOWN")[1], 1);
		}
	}
}
