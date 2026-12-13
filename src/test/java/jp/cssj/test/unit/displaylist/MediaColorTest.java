package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * The colour media features answer as Chrome does (2026-12-13, measured round 1, formel1.de: the site prints the
 * addresses of its links after them under {@code print} and withdraws them under {@code print and (color)}; with
 * {@code (color)} unmatched, 73 addresses ran over the race results and off the paper). {@code color} is 8,
 * {@code color-index} and {@code monochrome} are 0, {@code color-gamut} is {@code srgb} (and holds alone).
 */
public class MediaColorTest extends TestCase {
	public void testColorFeatures() throws Exception {
		final File dir = new File("local/media-color-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		// .y paragraphs show only when their query holds, .n paragraphs hide only when it holds
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ ".y { display: none } .n { display: block }"
				+ "@media (color) { p.c1 { display: block } }"
				+ "@media (min-color: 1) { p.c2 { display: block } }"
				+ "@media (min-color: 9) { p.c3 { display: none } }"
				+ "@media (max-color: 8) { p.c4 { display: block } }"
				+ "@media (color: 8) { p.c5 { display: block } }"
				+ "@media print and (color) { p.c6 { display: block } }"
				+ "@media (monochrome) { p.m1 { display: none } }"
				+ "@media (monochrome: 0) { p.m2 { display: block } }"
				+ "@media (min-monochrome: 1) { p.m3 { display: none } }"
				+ "@media (color-index) { p.i1 { display: none } }"
				+ "@media (max-color-index: 0) { p.i2 { display: block } }"
				+ "@media (color-gamut: srgb) { p.g1 { display: block } }"
				+ "@media (color-gamut: p3) { p.g2 { display: none } }"
				+ "@media (color-gamut) { p.g3 { display: block } }"
				+ "</style></head><body><p class='y c1'>C1</p><p class='y c2'>C2</p><p class='n c3'>C3</p>"
				+ "<p class='y c4'>C4</p><p class='y c5'>C5</p><p class='y c6'>C6</p><p class='n m1'>M1</p>"
				+ "<p class='y m2'>M2</p><p class='n m3'>M3</p><p class='n i1'>I1</p><p class='y i2'>I2</p>"
				+ "<p class='y g1'>G1</p><p class='n g2'>G2</p><p class='y g3'>G3</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "media-color"));
		for (final String shown : new String[] { "C1", "C2", "C3", "C4", "C5", "C6", "M1", "M2", "M3", "I1", "I2",
				"G1", "G2", "G3" }) {
			assertTrue(shown + "\n" + all, all.contains("\"" + shown + "\""));
		}
	}
}
