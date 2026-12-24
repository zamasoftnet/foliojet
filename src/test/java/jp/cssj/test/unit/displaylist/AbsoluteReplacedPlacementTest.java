package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * An absolutely positioned image is placed by the rule of the absolutely positioned block (2026-12-24). It had a
 * copy of the equation that counted margin-top twice when placing from bottom ({@code bottom: 0; margin-top: 20pt}
 * stood 20pt too high), always kept the left inset, and its percentage margins and padding were of the line of its
 * static position instead of the containing block. The numbers are Chrome's, measured with the same shapes.
 *
 * <p>
 * The containing block is x 90..390, y 0..200; the image is 50pt square. The frames are margin boxes.
 * </p>
 */
public class AbsoluteReplacedPlacementTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\]");

	/** A 100×100 px image. */
	static final String IMAGE_SRC = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='100'"
			+ " height='100'%3E%3Crect width='100' height='100' fill='blue'/%3E%3C/svg%3E";

	private static final String HEAD = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
			+ "@page{size:500pt 400pt;margin:0}body{margin:0}"
			+ ".cb{position:relative;margin-left:90pt;width:300pt;height:200pt}"
			+ ".a{position:absolute;width:50pt;height:50pt;background:#f00}</style></head><body>";

	/** The display list of page 1; data: images need the generic resolver. */
	public static String dump(final String html) throws Exception {
		final Path dir = Files.createTempDirectory("abs-replaced");
		try (AutoCloseable d = DisplayListDumper.scopedDir(dir.toString())) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				CTISessionHelper.transcodeStream(session,
						new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
						URI.create("file:///abs-replaced.html"), "text/html", null);
			} finally {
				session.close();
			}
		}
		return Files.readString(dir.resolve("page-0001.txt"));
	}

	private static double[] frame(final String body) throws Exception {
		final String page = dump(HEAD + body + "</body></html>");
		final Matcher m = FRAME.matcher(page);
		assertTrue(page, m.find());
		final double[] frame = { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
				Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) };
		assertFalse("more than one frame: " + page, m.find());
		return frame;
	}

	/** The margin box of an absolutely positioned image. */
	private static double[] image(final String containerStyle, final String style) throws Exception {
		return frame("<div class='cb' style='" + containerStyle + "'><img class='a' style='" + style + "' src=\""
				+ IMAGE_SRC + "\"/></div>");
	}

	/** The same in a 100pt wide static parent: the containing block is an ancestor. */
	private static double[] nestedImage(final String style) throws Exception {
		return frame("<div class='cb'><div style='width:100pt'><img class='a' style='" + style + "' src=\""
				+ IMAGE_SRC + "\"/></div></div>");
	}

	public void testBottomWithMarginTop() throws Exception {
		// The margin box ends at the bottom edge: 200 - 50 - 20 (y was 110)
		AbsoluteMinClampTest.assertBox(image("", "bottom:0;left:0;margin-top:20pt"), 90, 130, 50, 70);
		AbsoluteMinClampTest.assertBox(image("", "bottom:0;right:0;margin:20pt"), 300, 110, 90, 90);
	}

	public void testSameAsBlock() throws Exception {
		AbsoluteMinClampTest.assertBox(frame("<div class='cb'><div class='a' style='bottom:0;left:0;margin-top:20pt'>"
				+ "</div></div>"), 90, 130, 50, 70);
	}

	public void testOtherSidesStay() throws Exception {
		AbsoluteMinClampTest.assertBox(image("", "bottom:0;left:0;margin-bottom:10pt"), 90, 140, 50, 60);
		AbsoluteMinClampTest.assertBox(image("", "top:0;right:0;margin-left:20pt"), 320, 0, 70, 50);
		AbsoluteMinClampTest.assertBox(image("", "top:0;left:10pt;right:10pt"), 100, 0, 50, 50);
	}

	public void testOverConstrainedImageKeepsStartInsetOfContainingBlock() throws Exception {
		// rtl containing block: the right inset is kept (x was 100)
		AbsoluteMinClampTest.assertBox(image("direction:rtl", "top:0;left:10pt;right:10pt"), 330, 0, 50, 50);
	}

	public void testPercentMarginAndPaddingAreOfContainingBlock() throws Exception {
		// 10% of 300pt, not of the 100pt parent (the margin box was 60pt wide)
		AbsoluteMinClampTest.assertBox(nestedImage("bottom:0;left:0;margin-left:10%"), 90, 150, 80, 50);
		// (it was 70pt square at x 320, y 130)
		AbsoluteMinClampTest.assertBox(nestedImage("bottom:0;right:0;padding:10%"), 280, 90, 110, 110);
	}
}
