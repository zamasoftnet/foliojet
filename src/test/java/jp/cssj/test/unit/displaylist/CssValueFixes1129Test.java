package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * Values that were invalid, and their declarations dropped (2026-11-29): min()/max() of a length and a percentage
 * (arXiv's {@code max-width: min(30rem, 100%)}), a percentage gap (Sapporo City's
 * {@code gap: 0 calc(60 / 1100 * 100%)}), a background-position of several layers, and a font-relative length in a
 * transform (GitHub's breadcrumb separators, {@code translateY(.0625em)}).
 */
public class CssValueFixes1129Test extends TestCase {
	public void testValues() throws Exception {
		final File dir = new File("local/css-value-fixes-1129-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "body { margin: 0 }"
				+ ".mw { width: 2000px; max-width: min(30rem, 100%); height: 10px; background: #ccc }"
				+ ".mx { width: max(10px, 50%); height: 10px; background: #ddd }"
				+ ".flex { display: flex; width: 400px; gap: 0 10% } .flex span { width: 40px; flex: none }"
				+ ".grid { display: grid; width: 400px; grid-template-columns: 40px 40px; column-gap: calc(5% + 4px) }"
				+ ".bp { height: 20px; background-image: linear-gradient(red, red), linear-gradient(blue, blue);"
				+ " background-repeat: no-repeat; background-size: 5px 5px;"
				+ " background-position: right 10px bottom, left bottom 4px }"
				+ ".tf { display: inline-block; background: #eee; transform: rotate(15deg)translateY(1em) } .tf2 { display: inline-block; background: #eee; transform: translateY(1em) }"
				+ "</style></head><body>"
				+ "<div class='mw'></div><div class='mx'></div>"
				+ "<div class='flex'><span>F1</span><span>F2</span></div>"
				+ "<div class='grid'><span>G1</span><span>G2</span></div>"
				+ "<div class='bp'></div><span class='tf'>TF</span><span class='tf2'>TF2</span></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "css-value-fixes-1129"));
		// min(30rem, 100%): 30rem = 360pt, narrower than the page area (523.28pt); max(10px, 50%): 50%
		assertTrue(all, all.contains("AbsoluteRectFrame[w=360.00 h=7.50]"));
		assertTrue(all, all.contains("AbsoluteRectFrame[w=261.64 h=7.50]"));
		// gap: 0 10% of a 300pt flex container: 30pt between two 30pt items
		assertTrue(all, all.contains("x=60.00 y=15.00 Text[\"F2\""));
		// column-gap: calc(5% + 4px) of a 300pt grid: 18pt
		assertTrue(all, all.contains("x=48.00 y=29.40 Text[\"G2\""));
		// translateY(1em) = 12pt, alone and after a rotation
		assertTrue(all, all.contains("tf=[1.00 0.00 0.00 1.00 0.00 12.00]"));
		assertTrue(all, all.contains("tf=[0.97 0.26 -0.26 0.97"));
	}
}
