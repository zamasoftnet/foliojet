package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * The reference box of clip-path on an image with padding, a border or margins is found from its content size, as
 * for a container (2026-12-24). The image's copy of the routine took the content size for the size of the margin
 * box: an image of 100pt with a frame was cut to 84pt at its right and bottom, whatever the reference box and the
 * shape. The numbers are Chrome's, measured with the same shapes.
 *
 * <p>
 * The box: content 100pt square; padding 6 12 18 24; border 5 10 15 20; margin 4 8 12 16. The border box is x
 * 16..182, y 4..148; the padding box x 36..172, y 9..133; the content box x 60..160, y 15..115.
 * </p>
 */
public class ReplacedClipPathFrameTest extends TestCase {
	private static final Pattern CLIP = Pattern
			.compile("AbsoluteRectFrame\\[w=[\\d.]+ h=[\\d.]+\\] clip=\\[(-?[\\d.]+) (-?[\\d.]+) ([\\d.]+) ([\\d.]+)\\]");

	private static final String HEAD = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
			+ "@page{size:500pt 400pt;margin:0}body{margin:0}"
			+ ".c{display:block;width:100pt;height:100pt;margin:4pt 8pt 12pt 16pt;border-style:solid;border-color:#0a0;"
			+ "border-width:5pt 10pt 15pt 20pt;padding:6pt 12pt 18pt 24pt;background:#f00}</style></head><body>";

	/** The bounds of the clip of the first clipped frame. */
	private static double[] clip(final String body) throws Exception {
		final String page = AbsoluteReplacedPlacementTest.dump(HEAD + body + "</body></html>");
		final Matcher m = CLIP.matcher(page);
		assertTrue(page, m.find());
		return new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
				Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) };
	}

	private static double[] image(final String style) throws Exception {
		return clip("<img class='c' style='" + style + "' src=\"" + AbsoluteReplacedPlacementTest.IMAGE_SRC + "\"/>");
	}

	public void testReferenceBoxes() throws Exception {
		// border-box is the default (the clip was 84pt square)
		AbsoluteMinClampTest.assertBox(image("clip-path:inset(0)"), 16, 4, 166, 144);
		AbsoluteMinClampTest.assertBox(image("clip-path:inset(0) padding-box"), 36, 9, 136, 124);
		AbsoluteMinClampTest.assertBox(image("clip-path:inset(0) content-box"), 60, 15, 100, 100);
		// An inline-level image keeps its right margin in the margin box
		AbsoluteMinClampTest.assertBox(clip("<div style='width:300pt'><img class='c' style='display:inline-block;"
				+ "clip-path:inset(0) margin-box' src=\"" + AbsoluteReplacedPlacementTest.IMAGE_SRC + "\"/></div>"), 0, 0,
				190, 160);
	}

	public void testShapes() throws Exception {
		AbsoluteMinClampTest.assertBox(image("clip-path:inset(10pt)"), 26, 14, 146, 124);
		// The radius is the closest side of the border box: 72pt around (99, 76)
		AbsoluteMinClampTest.assertBox(image("clip-path:circle()"), 27, 4, 144, 144);
		AbsoluteMinClampTest.assertBox(image("clip-path:ellipse(50% 50%) padding-box"), 36, 9, 136, 124);
	}

	public void testSameAsContainer() throws Exception {
		AbsoluteMinClampTest.assertBox(clip("<div class='c' style='clip-path:inset(0)'></div>"), 16, 4, 166, 144);
		AbsoluteMinClampTest.assertBox(clip("<div class='c' style='clip-path:circle()'></div>"), 27, 4, 144, 144);
	}

	public void testImageWithoutFrameStays() throws Exception {
		AbsoluteMinClampTest.assertBox(image("margin:0;border:0;padding:0;clip-path:inset(10pt)"), 10, 10, 80, 80);
	}
}
