package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

import junit.framework.TestCase;

/**
 * A calc() that comes out below the range a property takes is clamped to it (CSS Values 4 10.12, 2026-12-19,
 * real-site round 76): nsta.org's {@code .wrapper{padding:0 calc(50% - 570px)}} is -221px on a 698px page, and the
 * cards ran 165pt past both edges of the paper (Chrome clamps it to 0). Gaps and font-size, found with it, too.
 */
public class NegativeCalcClampTest extends TestCase {
	private static Map<String, double[]> texts(final String name, final String css, final String body)
			throws Exception {
		final File dir = new File("local/negative-calc-clamp-in");
		dir.mkdirs();
		final File input = new File(dir, name + ".html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "body{margin:0} p{margin:0}" + css + "</style></head><body><p>REF</p>" + body
				+ "<p>END</p></body></html>", StandardCharsets.UTF_8);
		return EndTagReopenTest.texts(input.getPath(), "negative-calc-clamp-" + name);
	}

	public void testNegativePaddingIsZero() throws Exception {
		final Map<String, double[]> t = texts("padding", ".w{padding:0 calc(50% - 570px)}"
				+ " .v{padding-top:calc(10% - 400px)}", "<div class='w'><p>PAD</p></div><p>MID</p>"
						+ "<div class='v'><p>TOP</p></div>");
		assertTrue(t.keySet().toString(), t.containsKey("PAD"));
		assertEquals(t.get("REF")[0], t.get("PAD")[0], 0.01);
		// a negative padding-top does not lift the text over the one before it
		assertTrue(t.get("TOP")[1] > t.get("MID")[1]);
	}

	public void testNegativeGapsAreZero() throws Exception {
		final Map<String, double[]> t = texts("gap", ".f{display:flex;gap:calc(10% - 200px)}"
				+ " .g{display:grid;row-gap:calc(10px - 50px)} .m{columns:2;column-gap:calc(10px - 100px)}",
				"<div class='f'><span>F1</span><span>F2</span></div>"
						+ "<div class='g'><div>R1</div><div>R2</div></div>"
						+ "<div class='m'><p>C1</p><p>C2</p><p>C3</p><p>C4</p></div>");
		assertTrue(t.keySet().toString(), t.containsKey("F2"));
		assertTrue(t.get("F2")[0] > t.get("F1")[0]);
		assertTrue(t.get("R2")[1] > t.get("R1")[1]);
		// the second column starts right of the first, not over it
		assertTrue(t.keySet().toString(), t.containsKey("C3"));
		assertTrue(t.get("C3")[0] > t.get("C1")[0] + 100);
	}

	public void testNegativeFontSizeIsZero() throws Exception {
		final Map<String, double[]> t = texts("font-size", ".s{font-size:calc(10px - 30px)}",
				"<p class='s'>NEG</p>");
		// size 0: nothing drawn left of the page area (a negative size drew it mirrored into the margin)
		if (t.containsKey("NEG")) {
			assertTrue(t.get("NEG")[0] >= t.get("REF")[0] - 0.01);
		}
		assertTrue(t.keySet().toString(), t.containsKey("END"));
	}

	public void testFlexWrapUsesClampedPadding() throws Exception {
		final Map<String, double[]> t = texts("wrap", ".f{display:flex;flex-wrap:wrap;width:300px}"
				+ ".f>div{flex:0 0 180px}.pad>div{padding-left:calc(10% - 70px)}"
				+ ".neg>div{margin-right:-40px}",
				"<div class='f pad'><div>AAA</div><div>BBB</div></div>"
						+ "<div class='f neg'><div>CCC</div><div>DDD</div></div>");
		assertEquals(t.get("AAA")[0], t.get("BBB")[0], 0.01);
		assertTrue(t.get("BBB")[1] > t.get("AAA")[1]);
		// The same negative amount as a margin still lets both items fit.
		assertEquals(t.get("CCC")[1], t.get("DDD")[1], 0.01);
	}

	public void testIntrinsicFlexGapIsZero() throws Exception {
		final Map<String, double[]> t = texts("intrinsic-gap", ".outer{display:inline-block}"
				+ ".f{display:flex;column-gap:calc(10% - 100px)}.f>div{flex:0 0 100px}",
				"<div class='outer'><div class='f'><div>ONE</div><div>TWO</div></div></div>AFTER");
		assertEquals(100 * 0.75, t.get("TWO")[0] - t.get("ONE")[0], 0.01);
		assertEquals(200 * 0.75, t.get("AFTER")[0] - t.get("ONE")[0], 0.01);
	}

	public void testPagePaddingIsZero() throws Exception {
		final String page = "body{margin-left:80px}@page{size:600px 800px;margin:0;padding:";
		final Map<String, double[]> zero = texts("page-zero", page + "0}", "");
		final Map<String, double[]> calc = texts("page-calc", page + "0 calc(50% - 350px)}", "");
		assertEquals(zero.get("REF")[0], calc.get("REF")[0], 0.01);
	}

	public void testCalcOverridesPositivePadding() throws Exception {
		final Map<String, double[]> t = texts("padding-cascade", "div{padding:20px}"
				+ ".abs{padding:calc(10px - 50px)}.pct{padding-left:calc(10% - 50%)}"
				+ ".literal{padding:-5px;padding-left:-10%}",
				"<div class='abs'>ABS</div><div class='pct'>PCT</div><div class='literal'>LITERAL</div>");
		assertEquals(t.get("REF")[0], t.get("ABS")[0], 0.01);
		assertEquals(t.get("REF")[0], t.get("PCT")[0], 0.01);
		assertEquals(20 * 0.75, t.get("LITERAL")[0] - t.get("REF")[0], 0.01);
	}

	public void testCalcOverridesPositiveGaps() throws Exception {
		final Map<String, double[]> t = texts("gap-cascade", ".f{display:flex;gap:24px}.f>div{flex:0 0 100px}"
				+ ".abs{gap:calc(10px - 50px)}.pct{column-gap:calc(10% - 50%)}.literal{gap:-5px}"
				+ ".g{display:grid;grid-template-rows:40px 40px;row-gap:24px;row-gap:calc(10px - 50px)}",
				"<div class='f abs'><div>A1</div><div>A2</div></div>"
						+ "<div class='f pct'><div>B1</div><div>B2</div></div>"
						+ "<div class='f literal'><div>C1</div><div>C2</div></div>"
						+ "<div class='g'><div>D1</div><div>D2</div></div>");
		assertEquals(100 * 0.75, t.get("A2")[0] - t.get("A1")[0], 0.01);
		assertEquals(100 * 0.75, t.get("B2")[0] - t.get("B1")[0], 0.01);
		assertEquals(124 * 0.75, t.get("C2")[0] - t.get("C1")[0], 0.01);
		assertEquals(40 * 0.75, t.get("D2")[1] - t.get("D1")[1], 0.01);
	}

	public void testCalcOverridesPositiveFontSize() throws Exception {
		// Measure the size through 1em of padding. The marker itself stays visible even at size zero.
		final Map<String, double[]> t = texts("font-cascade", "div{font-size:32px;padding-left:1em}"
				+ "span{font-size:16px}"
				+ ".abs{font-size:calc(10px - 50px)}.pct{font-size:calc(10% - 50%)}"
				+ ".rel{font-size:calc(1em - 2em)}.mix{font-size:calc(10% - 50px)}",
				"<div class='abs'><span>ABS</span></div><div class='pct'><span>PCT</span></div>"
						+ "<div class='rel'><span>REL</span></div><div class='mix'><span>MIX</span></div>");
		for (final String key : new String[] { "ABS", "PCT", "REL", "MIX" }) {
			assertEquals(key, t.get("REF")[0], t.get(key)[0], 0.01);
		}
	}

	public void testNegativeLiteralFontSizeIsInvalid() throws Exception {
		final Map<String, double[]> t = texts("font-literal", "div{font-size:16px}"
				+ "div>p{padding-left:1em}span{font-size:16px}"
				+ ".parent{font-size:-2px}.child{font-size:150%}.rel{font-size:-1em}"
				+ ".short{font:-1rem sans-serif}.pct{font-size:-10%}",
				"<div class='parent'><p><span>PARENT</span></p>"
						+ "<p class='child'><span>CHILD</span></p></div>"
						+ "<div class='rel'><p><span>REL</span></p></div>"
						+ "<div class='short'><p><span>SHORT</span></p></div>"
						+ "<div class='pct'><p><span>PCT</span></p></div>");
		for (final String key : new String[] { "PARENT", "REL", "SHORT", "PCT" }) {
			assertEquals(key, 16 * 0.75, t.get(key)[0] - t.get("REF")[0], 0.01);
		}
		assertEquals(24 * 0.75, t.get("CHILD")[0] - t.get("REF")[0], 0.01);
	}
}
