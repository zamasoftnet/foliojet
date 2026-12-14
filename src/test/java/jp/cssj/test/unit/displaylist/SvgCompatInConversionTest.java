package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import junit.framework.TestCase;

/**
 * SVG 2's {@code href} in an SVG image and in an inline SVG converts (2026-11-26, net.zamasoft.foliojet.ua.impl.svg
 * .SvgCompat, called by SVGImageLoader): Batik failed the whole SVG at a {@code <use href>}, which then took the
 * broken image's place (a 40pt box) instead of its own size.
 */
public class SvgCompatInConversionTest extends TestCase {
	public void testUseHrefConverts() throws Exception {
		final File dir = new File("local/svg-compat-in-conversion-in");
		dir.mkdirs();
		final String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='80' height='80'><defs>"
				+ "<rect id='r' width='80' height='80' fill='rgba(255,0,0,.5)' stroke='transparent'/></defs>"
				+ "<use href='#r'/></svg>";
		Files.writeString(new File(dir, "use.svg").toPath(), svg, StandardCharsets.UTF_8);
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><body style='margin:0'><p>BEFORE</p>"
				+ "<img src='use.svg' alt=''><div>" + svg.replace("'r'", "'r2'").replace("#r'", "#r2'")
				+ "</div><p>AFTER</p></body></html>", StandardCharsets.UTF_8);
		final List<String> pages = DisplayListPages.of(input.getPath(), "svg-compat-in-conversion");
		final String all = String.join("\n", pages);
		// 80px = 60pt, the image and the inline SVG; a failed SVG is a 40pt box
		assertEquals(all, 2, all.split("AbsoluteRectFrame\\[w=60\\.00 h=60\\.00\\]", -1).length - 1);
		assertFalse(all, all.contains("w=40.00 h=40.00"));
	}

	/**
	 * SVG 1.2's flowRoot in an SVG 1.1 document (Inkscape) and a version Batik does not know (2026-11-28,
	 * SvgDocumentFactory): Batik refused the whole SVG while parsing, in an image and inline.
	 */
	public void testFlowRootAndUnknownVersionConvert() throws Exception {
		final File dir = new File("local/svg-compat-in-conversion-in");
		dir.mkdirs();
		final String flow = "<svg xmlns='http://www.w3.org/2000/svg' width='80' height='80' version='1.1'>"
				+ "<rect width='80' height='80' fill='blue'/><flowRoot><flowRegion><rect width='50' height='50'/>"
				+ "</flowRegion><flowPara>FLOWED</flowPara></flowRoot></svg>";
		final String v2 = "<svg xmlns='http://www.w3.org/2000/svg' width='80' height='80' version='2.0'>"
				+ "<rect width='80' height='80' fill='green'/></svg>";
		Files.writeString(new File(dir, "flow.svg").toPath(), flow, StandardCharsets.UTF_8);
		Files.writeString(new File(dir, "v2.svg").toPath(), v2, StandardCharsets.UTF_8);
		final File input = new File(dir, "input-flow.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><body style='margin:0'><p>BEFORE</p>"
				+ "<img src='flow.svg' alt=''><img src='v2.svg' alt=''><div>" + flow + v2 + "</div><p>AFTER</p></body></html>",
				StandardCharsets.UTF_8);
		final List<String> pages = DisplayListPages.of(input.getPath(), "svg-compat-in-conversion-flow");
		final String all = String.join("\n", pages);
		// 80px = 60pt, two images and two inline SVGs; a failed SVG is a 40pt box (an inline one: nothing)
		assertEquals(all, 4, all.split("AbsoluteRectFrame\\[w=60\\.00 h=60\\.00\\]", -1).length - 1);
		assertFalse(all, all.contains("w=40.00 h=40.00"));
		assertFalse(all, all.contains("FLOWED"));
	}

	/**
	 * An SVG file whose name has a space and a '#', with an {@code <image>} in it, and a link whose href has a space
	 * (2026-11-28): the decoded file name went into xml:base and Batik threw resolving the image against it; the link
	 * threw in URI.create. Each lost the whole SVG.
	 */
	public void testFileNameAndLinkWithSpacesConvert() throws Exception {
		final File dir = new File("local/svg-compat-in-conversion-in");
		dir.mkdirs();
		// a 1x1 PNG
		final String png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFBQIAX8jx0gAAAABJRU5ErkJggg==";
		final String svg = "<svg xmlns='http://www.w3.org/2000/svg' xmlns:xlink='http://www.w3.org/1999/xlink' width='80'"
				+ " height='80'><rect width='80' height='80' fill='blue'/><image width='20' height='20'"
				+ " xlink:href='data:image/png;base64," + png + "'/><a xlink:href='tes hi'><rect width='10' height='10'/></a>"
				+ "</svg>";
		Files.writeString(new File(dir, "#1 a b.svg").toPath(), svg, StandardCharsets.UTF_8);
		final File input = new File(dir, "input-names.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><body style='margin:0'><p>BEFORE</p>"
				+ "<img src='%231%20a%20b.svg' alt=''><div>" + svg + "</div><p>AFTER</p></body></html>", StandardCharsets.UTF_8);
		final List<String> pages = DisplayListPages.of(input.getPath(), "svg-compat-in-conversion-names");
		final String all = String.join("\n", pages);
		// 80px = 60pt, the image and the inline SVG; a failed SVG is a 40pt box
		assertEquals(all, 2, all.split("AbsoluteRectFrame\\[w=60\\.00 h=60\\.00\\]", -1).length - 1);
		assertFalse(all, all.contains("w=40.00 h=40.00"));
	}

	/**
	 * SVGs that Batik failed whole for one part (2026-11-29): an {@code <image>} naming a file path with a space and
	 * one of a scheme Batik's origin rule refuses, a filter primitive without its {@code in2}, a textPath of a circle,
	 * path data with an error, and a marker of {@code orient="auto-start-reverse"}. Each draws the rest.
	 */
	public void testPartsBatikRefusedConvert() throws Exception {
		final File dir = new File("local/svg-compat-in-conversion-parts-in");
		dir.mkdirs();
		final String head = "<svg xmlns='http://www.w3.org/2000/svg' xmlns:xlink='http://www.w3.org/1999/xlink' width='80'"
				+ " height='80'><rect width='80' height='80' fill='blue'/>";
		final String[] parts = { "<image width='20' height='20' xlink:href='no such dir/a b.png'/>",
				"<image width='20' height='20' xlink:href='printdata://images/x.jpg'/>",
				"<filter id='f'><feFlood flood-color='red'/><feComposite operator='in'/></filter>"
						+ "<rect width='10' height='10' filter='url(#f)'/>",
				"<circle id='c' cx='40' cy='40' r='30' fill='none'/><text><textPath xlink:href='#c'>T</textPath></text>",
				"<path d='M0 0L10 10C1 2 3 4z' stroke='black'/>",
				"<marker id='m' orient='auto-start-reverse' markerWidth='4' markerHeight='4'><path d='M0 0L4 2L0 4z'/>"
						+ "</marker><path d='M10 10L70 70' stroke='black' marker-start='url(#m)' marker-end='url(#m)'/>" };
		final StringBuilder body = new StringBuilder("<!DOCTYPE html><html><body style='margin:0'><p>BEFORE</p>");
		for (final String part : parts) {
			body.append("<div>").append(head).append(part).append("</svg></div>");
		}
		body.append("<p>AFTER</p></body></html>");
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), body.toString(), StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "svg-compat-in-conversion-parts"));
		// 80px = 60pt for each SVG drawn; a failed SVG is a 40pt box
		assertEquals(all, parts.length, all.split("AbsoluteRectFrame\\[w=60\\.00 h=60\\.00\\]", -1).length - 1);
		assertFalse(all, all.contains("w=40.00 h=40.00"));
	}

	/**
	 * {@code inherit} on the root element, by an attribute, a {@code style} attribute and a {@code <style>} rule, in an
	 * image and inline (2026-12-14, real-site round 55, ajaib.co.id's {@code <svg fill="inherit">} chevron;
	 * SvgDocumentFactory.RootInheritEngine): Batik threw at the inherit value and lost the whole SVG.
	 */
	public void testInheritOnRootConverts() throws Exception {
		final File dir = new File("local/svg-compat-in-conversion-inherit-in");
		dir.mkdirs();
		final String[] roots = { "fill='inherit'", "style='stroke-width: inherit; fill-opacity: INHERIT'",
				"opacity='inherit' visibility='inherit'" };
		final StringBuilder body = new StringBuilder("<!DOCTYPE html><html><body style='margin:0'><p>BEFORE</p>");
		for (int i = 0; i < roots.length; ++i) {
			final String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='80' height='80' " + roots[i]
					+ "><rect width='80' height='80' fill='blue' stroke='inherit'/></svg>";
			Files.writeString(new File(dir, i + ".svg").toPath(), svg, StandardCharsets.UTF_8);
			body.append("<img src='").append(i).append(".svg' alt=''><div>").append(svg).append("</div>");
		}
		final String styled = "<svg xmlns='http://www.w3.org/2000/svg' width='80' height='80'>"
				+ "<style>svg{stroke:inherit}</style><rect width='80' height='80' fill='blue'/></svg>";
		Files.writeString(new File(dir, "styled.svg").toPath(), styled, StandardCharsets.UTF_8);
		body.append("<img src='styled.svg' alt=''><div>").append(styled).append("</div><p>AFTER</p></body></html>");
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), body.toString(), StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "svg-compat-in-conversion-inherit"));
		// 80px = 60pt for each SVG drawn, the images and the inline ones; a failed image is a 40pt box, a failed
		// inline SVG nothing
		assertEquals(all, 2 * (roots.length + 1),
				all.split("AbsoluteRectFrame\\[w=60\\.00 h=60\\.00\\]", -1).length - 1);
		assertFalse(all, all.contains("w=40.00 h=40.00"));
	}
}
