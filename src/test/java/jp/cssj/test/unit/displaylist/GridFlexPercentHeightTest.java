package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * Percentage heights in definite grid areas and flex items
 * (2026-12-20, real-site round 99, symbl.cc: a full-height image pushed the platform name outside the card).
 */
public class GridFlexPercentHeightTest extends TestCase {
	private static final double PX = 0.75;
	private static final Pattern FRAME = Pattern
			.compile("x=[-\\d.]+ y=([-\\d.]+) AbsoluteRectFrame\\[w=[-\\d.]+ h=([-\\d.]+)\\]");
	private static final String HEIGHT = "height:100px;";
	private static final String RATIO = "aspect-ratio:1/1;";
	private static final String COLUMN = "display:flex;flex-direction:column;";
	private static final String LABEL = "<div class=l>L</div>";
	private static final String GRID_IMAGE = "height:100%;width:auto;min-height:1px";

	public void testH1FirstRow() throws Exception {
		for (String size : new String[] { HEIGHT, RATIO }) {
			final Matcher frames = card(size + "display:grid;grid-template-rows:1fr 32px", block("height:100%") + LABEL);
			frame(frames, 1, 66);
			frame(frames, 67, 32);
		}
	}

	public void testH3ImageAboveLabel() throws Exception {
		imageAboveLabel(HEIGHT + "display:grid;grid-template-rows:1fr min-content", image(GRID_IMAGE));
	}

	public void testH3RatioImageAboveLabel() throws Exception {
		imageAboveLabel(RATIO + "display:grid;grid-template-rows:1fr min-content", image(GRID_IMAGE));
	}

	public void testGridExplicitZeroMinimum() throws Exception {
		imageAboveLabel(HEIGHT + "display:grid;grid-template-rows:1fr min-content",
				image("height:100%;min-height:0"));
	}

	public void testGridAutomaticMinimum() throws Exception {
		final Matcher frames = card(HEIGHT + "display:grid;grid-template-rows:1fr 1fr",
				image("height:50%"));
		// The auto minimum holds the first row at the image's natural size limited by max-width.
		frame(frames, 1, 49);
	}

	public void testSymblCard() throws Exception {
		final Matcher frames = card(RATIO + "width:93px;padding:8px 12px;gap:6px;display:grid;"
				+ "grid-template-rows:1fr min-content;line-height:32px", image(GRID_IMAGE) + LABEL, 93);
		frame(frames, 52, 32);
		frame(frames, 9, 37);
	}

	public void testGridItemChildUsesResolvedHeight() throws Exception {
		final Matcher frames = card(HEIGHT + "display:grid;grid-template-rows:1fr 32px",
				"<div style=\"height:50%;min-height:0\">" + image("height:100%") + "</div>");
		frame(frames, 1, 33);
	}

	public void testH4SecondRow() throws Exception {
		for (String size : new String[] { HEIGHT, RATIO }) {
			final Matcher frames = card(size + "display:grid;grid-template-rows:60px 1fr", LABEL + block("height:100%"));
			frame(frames, 1, 60);
			frame(frames, 61, 38);
		}
	}

	public void testH5HalfRow() throws Exception {
		for (String size : new String[] { HEIGHT, RATIO }) {
			frame(card(size + "display:grid;grid-template-rows:1fr 1fr;grid-template-columns:1fr 1fr",
					block("height:50%")), 1, 24.5);
		}
	}

	public void testK1FlexedImageInRatioColumn() throws Exception {
		imageAboveLabel(RATIO + COLUMN, flexedImage());
	}

	public void testK2FlexedImageInFixedColumn() throws Exception {
		imageAboveLabel(HEIGHT + COLUMN, flexedImage());
	}

	public void testContentBasisAfterFlexing() throws Exception {
		imageAboveLabel(HEIGHT + COLUMN, "<div style=\"flex:1 1 content;min-height:0\">"
				+ image("height:100%;width:auto") + "</div>");
	}

	public void testIndefiniteParentInsideFlexItem() throws Exception {
		final Matcher frames = card(HEIGHT + COLUMN, "<div style=\"flex:1;min-height:0\"><div style=\"width:30px\">"
				+ image("height:100%;width:auto") + "</div></div>" + LABEL);
		frame(frames, 83, 16);
		frame(frames, 1, 30);
	}

	public void testK3ReplacedFlexItem() throws Exception {
		imageAboveLabel(RATIO + COLUMN, image("flex:1;min-height:0;object-fit:contain;width:100%"));
	}

	public void testK4SpaceBetween() throws Exception {
		final Matcher frames = card(RATIO + COLUMN + "justify-content:space-between", block("") + LABEL);
		frame(frames, 1, 16);
		frame(frames, 83, 16);
	}

	public void testF1Grow() throws Exception {
		final Matcher frames = card(RATIO + COLUMN, block("flex:1") + LABEL);
		frame(frames, 1, 82);
		frame(frames, 83, 16);
	}

	public void testF2RowCrossSize() throws Exception {
		frame(card(RATIO + "display:flex;border:0", block("height:50%")), 0, 50);
		frame(card(RATIO + "display:flex", block("height:50%")), 1, 49);
	}

	/**
	 * A border-box minimum of 0 still holds the border and padding (2026-12-20, codex review of the round 99 fix: the
	 * label row overlapped the padded row). Chrome: 1 + 60, 61 + 38.
	 */
	public void testBorderBoxZeroMinimumKeepsPadding() throws Exception {
		final Matcher frames = card(HEIGHT + "display:grid;grid-template-rows:1fr 1fr",
				"<div class=p style=\"box-sizing:border-box;min-height:0;padding-top:60px\"></div>" + LABEL);
		frame(frames, 1, 60);
		frame(frames, 61, 38);
	}

	/**
	 * Nested grids measure each item once (2026-12-20, codex review of the round 99 fix: each level measured and bound
	 * its nested grids again, 22 levels exceeded the retained text limit).
	 */
	public void testNestedGridsMeasureOnce() throws Exception {
		String body = LABEL;
		for (int i = 0; i < 24; ++i) {
			body = "<div style=\"display:grid;height:100px;grid-template-rows:1fr\"><div style=\"height:100%\">" + body
					+ "</div></div>";
		}
		final long binds = net.zamasoft.foliojet.layout.builder.impl.GridBuilder.GRID_ITEM_BINDS.get();
		card(HEIGHT + "display:grid;grid-template-rows:1fr", body);
		// Quadratic in the depth: without sharing, 2^24 binds and minutes
		final long count = net.zamasoft.foliojet.layout.builder.impl.GridBuilder.GRID_ITEM_BINDS.get() - binds;
		assertTrue("grid item binds: " + count, count < 25 * 25 * 4);
	}

	/**
	 * A grid measured at two widths (a wrapping column flex measures its items before it stretches them) does not
	 * reuse the height measured with the percentage padding of the other width (2026-12-20, codex's second review of
	 * the round 99 fix). Chrome: the second row at 1 + 29.8 + 10.
	 */
	public void testMeasureMemoKeepsTheAreaWidth() throws Exception {
		final Matcher frames = card("width:300px;height:300px;display:flex;flex-flow:column wrap",
				"<div style=\"min-width:100px\"><div style=\"display:grid;grid-template-columns:1fr;"
						+ "grid-template-rows:auto 10px;height:100px;align-content:start\">"
						+ "<div class=p style=\"width:100px;height:100%;padding-top:10%\"><div style=\"height:10px\"></div></div>"
						+ "<div class=l></div></div></div>", 300);
		assertTrue("missing item frame", frames.find());
		frame(frames, 40.8, 10);
	}

	/** Negative margins reduce the minimum of a border-box item (Chrome: the second row at 50). */
	public void testBorderBoxMinimumWithNegativeMargin() throws Exception {
		final Matcher frames = card(HEIGHT + "border:0;display:grid;grid-template-rows:1fr 1fr",
				"<div class=p style=\"box-sizing:border-box;min-height:0;padding-top:70px;margin-bottom:-20px\"></div>"
						+ LABEL);
		assertTrue("missing item frame", frames.find());
		frame(frames, 50, 50);
	}

	private static void imageAboveLabel(String style, String first) throws Exception {
		// Backgrounds are painted before the image.
		final Matcher frames = card(style, first + LABEL);
		frame(frames, 83, 16);
		frame(frames, 1, 82);
	}

	private static String block(String style) {
		return "<div class=p style=\"" + style + "\">P</div>";
	}

	private static String flexedImage() throws Exception {
		return "<div style=\"flex:1;min-height:0\">" + image("height:100%;width:auto") + "</div>";
	}

	private static String image(String style) throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		assertTrue(ImageIO.write(new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB), "png", out));
		return "<img style=\"" + style + "\" src=\"data:image/png;base64,"
				+ Base64.getEncoder().encodeToString(out.toByteArray()) + "\">";
	}

	private static void frame(Matcher frames, double top, double height) {
		assertTrue("missing item frame", frames.find());
		assertEquals("top", top * PX, Double.parseDouble(frames.group(1)), 0.5 * PX);
		assertEquals("height", height * PX, Double.parseDouble(frames.group(2)), 0.5 * PX);
	}

	private static Matcher card(String style, String body) throws Exception {
		return card(style, body, 100);
	}

	private static Matcher card(String style, String body, double height) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page{size:300pt 300pt;margin:0}body{margin:0;font:12px/16px serif}"
				+ ".c{width:100px;border:1px solid;overflow:hidden;box-sizing:border-box;background:white}"
				+ ".p,.l{background:#ddd}img{display:block;max-width:100%}</style></head>"
				+ "<body><div class=c style=\"" + style + "\">" + body + "</div></body></html>";
		final File dir = Files.createTempDirectory("grid-flex-percent").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final String page = Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
		final Matcher frames = FRAME.matcher(page);
		if (body.contains(LABEL)) {
			assertTrue(page, page.contains("Text[\"L\""));
		}
		frame(frames, 0, height);
		return frames;
	}
}
