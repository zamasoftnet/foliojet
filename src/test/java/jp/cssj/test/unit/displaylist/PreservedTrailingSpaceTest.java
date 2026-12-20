package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

import junit.framework.TestCase;

/**
 * Preserved spaces and tabs at the end of a paragraph stay on the line, as in Chrome (2026-12-19): they count in the
 * width of a shrink-to-fit box and in the alignment. They were dropped, so adaptivesecurity.com's button, "Get" and
 * "started" with a {@code white-space: pre} space in an inline-block of its own, read "Getstarted". Each token is two
 * digits, which are as wide as each other in the fonts used.
 */
public class PreservedTrailingSpaceTest extends TestCase {
	private static Map<String, double[]> texts;

	@Override
	protected void setUp() throws Exception {
		if (texts != null) {
			return;
		}
		final File dir = new File("local/preserved-trailing-space-in");
		dir.mkdirs();
		final File input = new File(dir, "in.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "body{font-size:16px} .ib{display:inline-block}</style></head><body>"
				+ "<p>03 04</p>" // the reference: two digits and a space
				+ "<p style='white-space:pre'>17  18</p>" // two digits and two spaces
				+ "<p>01<span class='ib' style='white-space:pre'> </span>02</p>"
				+ "<p><span class='ib' style='white-space:pre-wrap'>05 </span>06</p>"
				+ "<p><span class='ib' style='white-space:break-spaces'>07 </span>08</p>"
				+ "<div style='overflow:hidden'><span style='float:left;white-space:pre'>09 </span>10</div>"
				+ "<div style='width:300px;text-align:right;white-space:pre'>11  </div>"
				+ "<div style='width:300px;text-align:right'>12</div>"
				+ "<p><span class='ib' style='white-space:pre'>21\t</span>22</p>"
				+ "<p style='white-space:pre'>23\t24</p>"
				+ "<div style='width:1.4em;overflow:hidden;text-overflow:ellipsis;white-space:pre-wrap'>25     </div>"
				+ "<div style='width:1.4em;overflow:hidden;text-overflow:ellipsis;white-space:pre'>26     </div>"
				+ "</body></html>", StandardCharsets.UTF_8);
		texts = EndTagReopenTest.texts(input.getPath(), "preserved-trailing-space");
	}

	private static double x(final String text) {
		final double[] xy = texts.get(text);
		assertNotNull(text + " in " + texts.keySet(), xy);
		return xy[0];
	}

	private static double gap(final String a, final String b) {
		return x(b) - x(a);
	}

	public void testSpaceOnlyInlineBlock() {
		assertEquals(gap("03", "04"), gap("01", "02"), 0.01);
	}

	public void testTrailingSpaceInShrinkToFit() {
		assertEquals("pre-wrap", gap("03", "04"), gap("05", "06"), 0.01);
		assertEquals("break-spaces", gap("03", "04"), gap("07", "08"), 0.01);
		assertEquals("float", gap("03", "04"), gap("09", "10"), 0.01);
	}

	public void testTrailingTab() {
		assertEquals(gap("23", "24"), gap("21", "22"), 0.01);
	}

	public void testEndAlignmentCountsSpaces() {
		final double space = gap("17", "18") - gap("03", "04");
		assertTrue(String.valueOf(space), space > 1);
		assertEquals(2 * space, gap("11", "12"), 0.01);
	}

	/**
	 * With pre the spaces count for text-overflow, as in Chrome ("2…"); with pre-wrap the spaces that do not fit go to a
	 * line of their own.
	 */
	public void testTextOverflowCountsSpaces() {
		// The first ellipsis drawn is the one of the pre line
		final double[] ellipsis = texts.get("\u2026");
		assertNotNull(texts.keySet().toString(), ellipsis);
		assertEquals(texts.get("26")[1], ellipsis[1], 0.01);
	}
}
