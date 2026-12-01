package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * A radio button or a checkbox of {@code appearance: none} is an ordinary box with its {@code ::before} and
 * {@code ::after}, without the drawn mark (2026-12-01, StyleApplier). daisyUI's tabs are radio buttons whose
 * {@code ::after} shows {@code attr(aria-label)}; they came out as three radio marks without their labels. A native one
 * keeps its mark, and {@code -webkit-appearance} is the same property.
 */
public class AppearanceNoneTest extends TestCase {
	public void testLabelsShowWithoutTheMark() throws Exception {
		final File dir = new File("local/appearance-none-input");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>@page{size:300pt 300pt;margin:0}"
				+ "body{margin:0} .t{appearance:none;padding:2px} .w{-webkit-appearance:none}"
				+ " .t::after,.w::after{content:attr(aria-label)}</style></head><body><p>"
				+ "<input type='radio' class='t' aria-label='TABLABEL' checked>"
				+ "<input type='checkbox' class='w' aria-label='BOXLABEL'>"
				+ "<input type='radio' aria-label='PLAIN'></p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "appearance-none"));
		assertTrue(all, all.contains("Text[\"TABLABEL\""));
		assertTrue(all, all.contains("Text[\"BOXLABEL\""));
		// the native radio button keeps its 12pt mark and shows no label
		assertFalse(all, all.contains("Text[\"PLAIN\""));
		assertEquals(all, 1, all.split("AbsoluteRectFrame\\[w=12.00 h=12.00\\]", -1).length - 1);
	}

	/**
	 * Without the mark it is an inline-block, as every input in Chrome's UA sheet: a custom checkbox drawn by its own
	 * width, height and background keeps its size (19195 drew a zero-wide inline box and nothing showed).
	 */
	public void testSizeOfAnInlineOne() throws Exception {
		final File dir = new File("local/appearance-none-size");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>@page{size:300pt 300pt;margin:0}"
				+ "body{margin:0} input{appearance:none;width:20pt;height:10pt;background:#00ff00;border:0;margin:0}"
				+ "</style></head><body><p><input type='radio' checked><input type='checkbox'></p></body></html>",
				StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "appearance-none-sized"));
		assertEquals(all, 2, all.split("AbsoluteRectFrame\\[w=20.00 h=10.00\\]", -1).length - 1);
	}
}
