package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * 2026-12-07, round 18, ltn-tw: percentage-width footer links beside a full-width float became
 * a clipped one-character column. Measure a painted child filling the BFC's content line extent,
 * so the display-list frame does not include the BFC's float offset or its margins.
 *
 * <p>
 * 2026-12-24: a percentage is of the containing block for the used size as well, not only for the fit, and the float
 * pushes the border box, so a margin may lie under the float. The numbers are Chrome's (it was the room beside the
 * float for the size, and the margin box for the fit).
 * </p>
 */
public class PercentageBfcBesideFloatTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\]");

	public void testFullWidthPercentageFlexAndFlowRootClearFloat() throws Exception {
		for (final String display : new String[] { "flex", "flow-root" }) {
			check("horizontal-tb", display, "left", 300, "100%", "", 0, 40, 300);
		}
	}

	public void testAutoWidthKeepsBothExistingPlacements() throws Exception {
		check("horizontal-tb", "flex", "left", 280, "auto", "", 280, 0, 20);
		check("horizontal-tb", "flex", "left", 300, "auto", "", 0, 40, 300);
	}

	public void testPercentageThatFitsIsOfTheContainingBlock() throws Exception {
		check("horizontal-tb", "flow-root", "left", 100, "50%", "", 100, 0, 150);
		check("horizontal-tb", "flex", "right", 100, "50%", "", 0, 0, 150);
	}

	public void testPartlyOccupiedBandStillUsesContainingBlockForFit() throws Exception {
		check("horizontal-tb", "flow-root", "left", 100, "75%", "", 0, 40, 225);
		check("horizontal-tb", "flex", "right", 100, "75%", "", 0, 40, 225);
	}

	public void testMarginLiesUnderTheFloat() throws Exception {
		check("horizontal-tb", "flow-root", "left", 100, "60%", "margin-left:30pt", 100, 0, 180);
		check("horizontal-tb", "flow-root", "left", 100, "50%", "margin-left:20pt", 100, 0, 150);
		// A percentage margin also refers to the containing block: 30pt, under the float
		check("horizontal-tb", "flow-root", "left", 100, "60%", "margin-left:10%", 100, 0, 180);
		// A margin longer than the float counts from the line's start
		check("horizontal-tb", "flow-root", "left", 100, "50%", "margin-left:120pt", 120, 0, 150);
		// ... also when the box then runs past the line's end: the float is not in its way, so going below it would
		// not help
		check("horizontal-tb", "flow-root", "left", 100, "60%", "margin-left:130pt", 130, 0, 180);
		// An end margin that does not fit is given up, as without a float (CSS 2.1 §10.3.3)
		check("horizontal-tb", "flow-root", "left", 100, "60%", "margin-right:30pt", 100, 0, 180);
	}

	public void testAutoMarginsCanGiveUpFreeSpaceWithoutMovingTheBox() throws Exception {
		check("horizontal-tb", "flow-root", "left", 100, "50%", "margin:0 auto", 125, 0, 150);
		check("horizontal-tb", "flow-root", "left", 100, "60%", "margin-right:auto", 100, 0, 180);
	}

	public void testRtlAlignmentCanGiveUpFreeSpaceWithoutMovingTheBox() throws Exception {
		check("horizontal-tb", "flow-root", "left", 100, "50%", "", 150, 0, 150, true);
	}

	public void testBoxSizingAndMaximumStillConstrainTheFitSize() throws Exception {
		check("horizontal-tb", "flow-root", "left", 100, "60%", "padding:0 15pt", 15, 40, 180);
		check("horizontal-tb", "flow-root", "left", 100, "60%",
				"padding:0 15pt;box-sizing:border-box", 115, 0, 150);
		check("horizontal-tb", "flow-root", "left", 100, "100%", "max-width:150pt", 100, 0, 150);
	}

	public void testCalcPercentageUsesTheSameFitBasis() throws Exception {
		check("horizontal-tb", "flow-root", "left", 100, "calc(100% - 50pt)", "", 0, 40, 250);
	}

	public void testVerticalWritingChecksHeightAlongTheParentsLineAxis() throws Exception {
		for (final String mode : new String[] { "vertical-rl", "vertical-lr" }) {
			check(mode, "flow-root", "left", 300, "100%", "", 0, 40, 300);
			check(mode, "flow-root", "left", 100, "50%", "", 100, 0, 150);
			check(mode, "flow-root", "left", 100, "60%", "margin-top:30pt", 100, 0, 180);
			check(mode, "flow-root", "left", 100, "60%", "margin-top:130pt", 130, 0, 180);
		}
	}

	public void testAbsoluteWidthBehaviourIsUnchanged() throws Exception {
		check("horizontal-tb", "flow-root", "left", 100, "150pt", "", 100, 0, 150);
		check("horizontal-tb", "flow-root", "left", 100, "250pt", "", 0, 40, 250);
	}

	private static void check(final String mode, final String display, final String side, final double floatLine,
			final String lineSize, final String extra, final double lineStart, final double pageStart,
			final double lineExtent) throws Exception {
		check(mode, display, side, floatLine, lineSize, extra, lineStart, pageStart, lineExtent, false);
	}

	private static void check(final String mode, final String display, final String side, final double floatLine,
			final String lineSize, final String extra, final double lineStart, final double pageStart,
			final double lineExtent, final boolean rtl) throws Exception {
		final boolean vertical = !mode.equals("horizontal-tb");
		final String line = vertical ? "height" : "width";
		final String page = vertical ? "width" : "height";
		final String html = "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "@page{size:300pt 300pt;margin:0}html{writing-mode:" + mode + ";direction:" + (rtl ? "rtl" : "ltr") + "}"
				+ "body{margin:0;width:300pt;height:300pt;font:10pt/10pt serif}"
				+ ".f{float:" + side + ";" + line + ":" + floatLine + "pt;" + page + ":40pt}"
				+ ".b{display:" + display + ";flex-wrap:wrap;" + line + ":" + lineSize + ";" + extra + "}"
				+ ".probe{background:#ccc;flex:0 0 auto;" + line + ":100%;" + page + ":10pt}"
				+ "</style></head><body><div class='f'></div><div class='b'><div class='probe'></div></div></body></html>";
		final double[] box = frame(html);
		final String message = mode + " / " + display + " / " + side + " / " + lineSize + " / " + extra + " / rtl=" + rtl;
		assertEquals(message + " x", vertical ? (mode.equals("vertical-rl") ? 290 - pageStart : pageStart) : lineStart,
				box[0], 0.05);
		assertEquals(message + " y", vertical ? lineStart : pageStart, box[1], 0.05);
		assertEquals(message + " width", vertical ? 10 : lineExtent, box[2], 0.05);
		assertEquals(message + " height", vertical ? lineExtent : 10, box[3], 0.05);
	}

	private static double[] frame(final String html) throws Exception {
		final File dir = Files.createTempDirectory("percentage-bfc-beside-float").toFile();
		try {
			final File input = new File(dir, "input.html");
			Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
			try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
					ByteArrayOutputStream out = new ByteArrayOutputStream();
					AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				CTISessionHelper.transcodeFile(session, input, "text/html", null);
			}
			final File[] pages = dir.listFiles((d, name) -> name.matches("page-\\d+\\.txt"));
			assertNotNull(pages);
			assertEquals("Expected one page: " + html, 1, pages.length);
			final String dump = Files.readString(pages[0].toPath(), StandardCharsets.UTF_8);
			final Matcher m = FRAME.matcher(dump);
			assertTrue("Missing painted child: " + dump, m.find());
			final double[] frame = { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) };
			assertFalse("Unexpected additional frame: " + dump, m.find());
			return frame;
		} finally {
			final File[] files = dir.listFiles();
			if (files != null) {
				for (final File file : files) {
					Files.deleteIfExists(file.toPath());
				}
			}
			Files.deleteIfExists(dir.toPath());
		}
	}
}
