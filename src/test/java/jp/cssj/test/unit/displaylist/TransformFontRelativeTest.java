// Intended path: src/test/java/jp/cssj/test/unit/displaylist/TransformFontRelativeTest.java
package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * 2026-12-07, round 18, buttondown-pricing: the clipped subscriber counter showed fragments of 766 and 877
 * instead of 100. Font-relative translations must use the element's computed font, including inside calc().
 */
public class TransformFontRelativeTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile(
			"AbsoluteRectFrame\\[w=80\\.00 h=40\\.00\\](?: tf=\\[([-0-9. ]+)\\])?");

	private static String document(final String css, final String body) {
		return "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "@page{size:400pt 400pt;margin:0}html{font-size:20px;line-height:28px}"
				+ "body{margin:0;font:16px sans-serif}"
				+ ".box{position:absolute;left:0;top:0;width:80pt;height:40pt;"
				+ "background:#ddd;transform-origin:0 0}"
				+ css + "</style></head><body>" + body + "</body></html>";
	}

	private record Result(String dump, byte[] pdf) {
	}

	private static String dump(final String html) throws Exception {
		return convert(html).dump();
	}

	private static Result convert(final String html) throws Exception {
		final Path dir = Files.createTempDirectory("transform-font-relative");
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			try (AutoCloseable d = DisplayListDumper.scopedDir(dir.toString());
					AutoCloseable g = DisplayListDumper.scopedDetailedGeometry(true)) {
				final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
						null);
				try {
					session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
					session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
					session.property("output.pdf.fonts.policy", "embedded");
					CTISessionHelper.transcodeStream(session,
							new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
							URI.create("file:///transform-font-relative.html"), "text/html", null);
				} finally {
					session.close();
				}
			}
			try (var files = Files.list(dir)) {
				assertEquals("one page", 1L, files.filter(p -> p.getFileName().toString().matches("page-.*\\.txt")).count());
			}
			return new Result(Files.readString(dir.resolve("page-0001.txt")), out.toByteArray());
		} finally {
			try (var files = Files.list(dir)) {
				for (final Path file : files.toList()) {
					Files.delete(file);
				}
			}
			Files.delete(dir);
		}
	}

	private static List<double[]> matrices(final String dump) {
		final List<double[]> result = new ArrayList<>();
		final Matcher m = FRAME.matcher(dump);
		while (m.find()) {
			final double[] matrix = { 1, 0, 0, 1, 0, 0 };
			if (m.group(1) != null) {
				final String[] fields = m.group(1).split(" ");
				assertEquals(dump, 6, fields.length);
				for (int i = 0; i < fields.length; ++i) {
					matrix[i] = Double.parseDouble(fields[i]);
				}
			}
			result.add(matrix);
		}
		return result;
	}

	private static void assertMatrix(final String message, final double[] actual, final double... expected) {
		for (int i = 0; i < 6; ++i) {
			assertEquals(message + " m[" + i + "]", expected[i], actual[i], 0.01);
		}
	}

	private static void assertTransform(final String css, final double... expected) throws Exception {
		final String result = dump(document(".box{font-size:24px;" + css + "}", "<div class='box'></div>"));
		final List<double[]> matrices = matrices(result);
		assertEquals(result, 1, matrices.size());
		assertMatrix(css + "\n" + result, matrices.get(0), expected);
	}

	public void testSharedDeclarationUsesEachElementsFont() throws Exception {
		final String result = dump(document(".box{transform:translate(1em,2em)}",
				"<div class='box' style='font-size:24px'></div>"
						+ "<div class='box' style='font-size:40px;left:150pt'></div>"));
		final List<double[]> matrices = matrices(result);
		assertEquals(result, 2, matrices.size());
		assertMatrix(result, matrices.get(0), 1, 0, 0, 1, 18, 36);
		assertMatrix(result, matrices.get(1), 1, 0, 0, 1, 30, 60);
	}

	public void testRemAndCalcUseRootAndElementFonts() throws Exception {
		assertTransform("transform:translate(1rem,-1rem)", 1, 0, 0, 1, 15, -15);
		assertTransform("transform:translate(calc(2em + 1rem + 4px),calc(-1rem - 50%))",
				1, 0, 0, 1, 54, -35);
	}

	public void testFontAndPercentTranslationsKeepTheirPlaceInTheSequence() throws Exception {
		assertTransform("transform:translate(5pt,7pt) rotate(90deg) scale(2,3)"
				+ " translate(calc(1em + 50%),calc(-1rem - 25%)) scale(.5) translateX(2em)",
				0, 1, -1.5, 0, 80, 159);
		assertTransform("transform:translate(1em,2em) rotate(90deg) scale(2,3)",
				0, 2, -3, 0, 18, 36);
	}

	public void testIndividualTranslatePrecedesRotateScaleAndTransform() throws Exception {
		assertTransform("translate:calc(1em + 50%) calc(1rem - 25%);rotate:90deg;scale:2 3;"
				+ "transform:translate(1em,1em)", 0, 2, -3, 0, 4, 41);
		assertTransform("translate:1em 2rem 5em", 1, 0, 0, 1, 18, 30);
	}

	public void testTranslate3dAndExistingMatrixLengthSyntax() throws Exception {
		assertTransform("transform:translate3d(1em,2rem,5em) rotate(90deg)",
				0, 1, -1, 0, 18, 30);
		assertTransform("transform:rotate(90deg) matrix(1,0,0,1,1em,2rem)",
				0, 1, -1, 0, -30, 18);
	}

	public void testCalcZeroAbsolutePartAndFontDependentMinimum() throws Exception {
		assertTransform("transform:translateX(calc(1em - 18pt + 50%))", 1, 0, 0, 1, 40, 0);
		assertTransform("transform:translateX(min(1em,20px))", 1, 0, 0, 1, 15, 0);
	}

	public void testLineHeightUnitsUseComputedMetrics() throws Exception {
		assertTransform("line-height:40px;transform:translate(1lh,1rlh)", 1, 0, 0, 1, 30, 21);
	}

	public void testExplicitInheritanceUsesTheParentsComputedLength() throws Exception {
		final String result = dump(document(".parent{position:absolute;left:0;top:0;font-size:24px;"
				+ "transform:translateX(1em)} .box{font-size:40px;transform:inherit}",
				"<div class='parent'><div class='box'></div></div>"));
		final List<double[]> matrices = matrices(result);
		assertEquals(result, 1, matrices.size());
		assertMatrix(result, matrices.get(0), 1, 0, 0, 1, 36, 0);
	}

	public void testAbsoluteAndPercentOnlyTransformsStayUnchanged() throws Exception {
		assertTransform("transform:rotate(90deg) scale(2,3) translate(50%,25%) translate(4px,8px)",
				0, 2, -3, 0, -48, 86);
		assertTransform("transform:none", 1, 0, 0, 1, 0, 0);
	}

	public void testButtondownDigitWindowsMatchAbsoluteLengthControl() throws Exception {
		final String css = "@page{size:A4;margin:36pt}"
				+ ".card{margin:350px auto 0;padding:20px;width:400px;background:#f1f3f4}"
				+ ".counter{display:flex;align-items:center;justify-content:center;gap:8px;font-size:24px;font-weight:bold}"
				+ "button{font:inherit;display:inline-flex;align-items:baseline;overflow:hidden;white-space:nowrap;"
				+ "line-height:1.1em;padding:0 8px;border:1px solid #ccd0d4;background:transparent}"
				+ ".digits{display:inline-flex;align-items:baseline}"
				+ ".digit{position:relative;display:inline-block;height:1.1em;overflow:hidden;line-height:1.1em}"
				+ ".placeholder{visibility:hidden}"
				+ ".strip{position:absolute;left:0;right:0;top:0;display:flex;flex-direction:column}"
				+ ".strip>span{display:block;height:1.1em;line-height:1.1em}";
		final StringBuilder body = new StringBuilder("<div class='card'><p>Sample account</p>"
				+ "<div class='counter'><button><span class='digits'>");
		for (final String shift : new String[] { "-12.100000000000001em", "-11em", "-11em" }) {
			body.append("<span class='digit'><span class='placeholder'>0</span>"
					+ "<span class='strip' style='transform:translateY(").append(shift).append(")'>");
			for (int row = 0; row < 12; ++row) {
				body.append("<span>").append(row % 10).append("</span>");
			}
			body.append("</span></span>");
		}
		body.append("</span></button><span>subscribers</span></div><p>Expected count: 100</p></div>");
		final String html = document(css, body.toString());
		final Result control = convert(html.replace("-12.100000000000001em", "-290.4px").replace("-11em", "-264px"));
		final Result actual = convert(html);
		// Rows 11, 10, 10 contain 1, 0, 0; each row is 1.1 * 24px = 19.8pt high.
		assertTrue(control.dump(), control.dump().contains("clip=["));
		assertTrue(control.dump(), control.dump().contains("Text[\"1\""));
		assertEquals("The digit rows and clipping windows must match the px control", control.dump(), actual.dump());
		// 2026-12-07, round 18, buttondown-pricing: the flex strip's transform is absent from its text dump.
		// Compare the rendered output too: equal dumps alone still allowed the wrong visible digits.
		try (PDDocument expectedPdf = Loader.loadPDF(control.pdf());
				PDDocument actualPdf = Loader.loadPDF(actual.pdf())) {
			assertEquals(1, expectedPdf.getNumberOfPages());
			assertEquals(1, actualPdf.getNumberOfPages());
			final BufferedImage expected = new PDFRenderer(expectedPdf).renderImageWithDPI(0, 144);
			final BufferedImage rendered = new PDFRenderer(actualPdf).renderImageWithDPI(0, 144);
			assertEquals(expected.getWidth(), rendered.getWidth());
			assertEquals(expected.getHeight(), rendered.getHeight());
			int different = 0;
			for (int y = 0; y < expected.getHeight(); ++y) {
				for (int x = 0; x < expected.getWidth(); ++x) {
					if (expected.getRGB(x, y) != rendered.getRGB(x, y)) {
						++different;
					}
				}
			}
			assertEquals("The visible counter must match the px control's 100", 0, different);
		}
	}
}
