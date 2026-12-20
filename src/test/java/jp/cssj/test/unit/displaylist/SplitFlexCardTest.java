package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** A split column card keeps its flexed body and all of its lines (sovendus-network.com). */
public class SplitFlexCardTest extends TestCase {
	public void testGrownBodyWithOnePixelHeight() throws Exception {
		check("grown", 400, 60, "height:1px", 2, 1, 1);
	}

	public void testGrownBodyWithAutoHeight() throws Exception {
		check("auto", 400, 60, "", 2, 1, 1);
	}

	public void testCutThroughBodyLines() throws Exception {
		// About 139px of the body fit. The fifth 32px line moves to the next page.
		check("lines", 700, 60, "height:1px", 2, 1, 2);
	}

	public void testBodyMovedWhole() throws Exception {
		// Only the image fits before the cut: the whole body moves on and keeps its flexed size
		// (FlexItemBox.setColumnMainSize; without it the body fell back to 1px and its text was lost).
		check("moved", 820, 60, "height:1px", 2, 2, 2);
	}

	public void testCardFits() throws Exception {
		// Leave room for AFTER too: the A4 content area is about 1026px high.
		check("fits", 300, 20, "height:1px", 1, 1, 1);
	}

	public void testCutsAcrossBodyLines() throws Exception {
		// The five lines exactly fill the shorter body. The taller one has space after BUTTON.
		for (final int card : new int[] { 297, 619 }) {
			for (int spacer = 600; spacer <= 760; spacer += 10) {
				checkTokens("cut-" + card + "-" + spacer, spacer, 60, "height:1px", card);
			}
		}
	}

	public void testPercentageBottomMargin() throws Exception {
		final String style = "height:1px; margin-bottom:1%";
		check("percent", 400, 60, style, 2, 1, 1);
		// With the whole body on one page its clip also checks the percentage basis.
		final List<String> pages = checkTokens("percent-fit", 300, 20, style, 619);
		final Matcher title = clippedText(String.join("\n", pages), "TITLE");
		assertEquals((482 - 397 * 0.01) * 0.75, Double.parseDouble(title.group(5)), 0.1);
	}

	private static void check(final String name, final int spacer, final int bottom, final String height,
			final int pageCount, final int titlePage, final int buttonPage) throws Exception {
		final List<String> pages = checkTokens(name, spacer, bottom, height, 619);
		assertEquals(pages.toString(), pageCount, pages.size());
		assertEquals("TITLE", titlePage, (int) DisplayListPages.find(pages, "TITLE")[0]);
		assertEquals("BUTTON", buttonPage, (int) DisplayListPages.find(pages, "BUTTON")[0]);
		// TOP and AFTER have the same line metrics. Account for the entire card, including its blank tail.
		final double[] top = DisplayListPages.find(pages, "TOP");
		final double[] after = DisplayListPages.find(pages, "AFTER");
		assertEquals("AFTER", pageCount, (int) after[0]);
		final double pageHeight = 297 * 72 / 25.4 - 72;
		assertEquals("AFTER", (spacer + 50 + 619 + bottom) * 0.75,
				after[1] - top[1] + (pageCount - 1) * pageHeight, 1);
	}

	private static List<String> checkTokens(final String name, final int spacer, final int bottom, final String height,
			final int card) throws Exception {
		final String html = """
				<!DOCTYPE html><html><head><style>
				@page { size:A4; margin:0.5in }
				body, h5, p { margin:0; font:16px/20px sans-serif }
				.wrap { position:relative; width:100%; height:auto }
				.pad { position:relative; height:100%; padding-top:50px; padding-bottom:BOTTOMpx }
				.row { display:flex; height:100%; gap:29px }
				.item { display:inline-flex; flex-shrink:0; height:100% }
				.cont { position:relative; width:397px; height:CARDpx }
				.card, .body { position:relative; display:flex; flex-flow:column; width:100% }
				.card { height:100%; overflow:hidden; background:#eef }
				.img { flex:none; width:100%; height:137px; background:#fa0 }
				.body { flex:1 0 0; overflow:clip; HEIGHT }
				.body > * { line-height:32px }
				</style></head><body><div style="height:SPACEpx">TOP</div>
				<div class="wrap"><div class="pad"><div class="row"><div class="item"><div class="cont">
				<div class="card"><div class="img"></div><div class="body">
				<h5>TITLE</h5><p>CONNECT</p><p>THREE</p><p>FOUR</p><p>BUTTON</p>
				</div></div></div></div></div></div></div><p>AFTER</p></body></html>
				""".replace("SPACE", Integer.toString(spacer)).replace("BOTTOM", Integer.toString(bottom))
				.replace("HEIGHT", height).replace("CARD", Integer.toString(card));
		final Path dir = Files.createDirectories(Path.of("local/split-flex-card-in"));
		final Path input = Files.writeString(dir.resolve(name + ".html"), html);
		final List<String> pages = DisplayListPages.of(input.toString(), "split-flex-card-" + name);
		final String dump = name + "\n" + String.join("\n", pages);
		double[] previous = null;
		for (final String token : List.of("TOP", "TITLE", "CONNECT", "THREE", "FOUR", "BUTTON", "AFTER")) {
			final double[] at = DisplayListPages.find(pages, token);
			assertNotNull(token + "\n" + dump, at);
			final String label = "Text[\"" + token + "\"";
			assertEquals(name + " " + token, dump.indexOf(label), dump.lastIndexOf(label));
			// Drawn, not only listed: a body clipped back to 1px keeps its text in the display list (2026-12-20).
			if (!token.equals("TOP") && !token.equals("AFTER")) {
				final Matcher m = clippedText(dump, token);
				final double y = Double.parseDouble(m.group(1));
				final double end = y + Double.parseDouble(m.group(2)) + Double.parseDouble(m.group(3));
				final double clipTop = Double.parseDouble(m.group(4));
				final double clipEnd = clipTop + Double.parseDouble(m.group(5));
				assertTrue(token + "\n" + dump, y >= clipTop - 0.5 && end <= clipEnd + 0.5);
			}
			assertTrue(token + "\n" + dump, previous == null || at[0] > previous[0]
					|| at[0] == previous[0] && at[1] >= previous[1] + 14);
			previous = at;
		}
		return pages;
	}

	private static Matcher clippedText(final String dump, final String token) {
		final Matcher m = Pattern.compile("y=([-0-9.]+) " + Pattern.quote("Text[\"" + token + "\"")
				+ " asc=([0-9.]+) desc=([0-9.]+)\\] clip=\\[[-0-9.]+ ([-0-9.]+) [-0-9.]+ ([-0-9.]+)\\]").matcher(dump);
		assertTrue(token + "\n" + dump, m.find());
		return m;
	}
}
