package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.DrawObject;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.contentstream.operator.state.SetGraphicsStateParameters;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.blend.BlendMode;
import org.apache.pdfbox.pdmodel.graphics.form.PDTransparencyGroup;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/** On elicit.com, multiplying each white glyph by its own teal section made the text disappear (2026-12-20). */
public class MixBlendGroupTest extends TestCase {
	private static final String SECTION = "<section style='background:#0a5c5c;color:white;padding:20px'>Try now</section>";

	private static PDDocument pdf(final String body) throws Exception {
		return pdf(body, "1.7", new ArrayList<>());
	}

	private static PDDocument pdf(final String body, final String version, final List<String> approximations)
			throws Exception {
		final String html = "<!doctype html><style>@page{size:240pt 160pt;margin:0}"
				+ "body{margin:0;font:bold 24pt/32pt serif}</style>" + body;
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.property("output.pdf.version", version);
			session.setMessageHandler((code, args, message) -> {
				if ((code & 0xffff) == MessageCodes.WARN_APPROXIMATED_RENDERING) {
					approximations.add(args[0]);
				}
			});
			session.property("output.pdf.fonts.policy", "embedded");
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///mix-blend.html"), "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return Loader.loadPDF(out.toByteArray());
	}

	private static final class GroupProbe extends PDFStreamEngine {
		int groups;
		boolean textInGroup;
		boolean inside;
		double alpha;

		GroupProbe() {
			addOperator(new Save(this));
			addOperator(new Restore(this));
			addOperator(new SetGraphicsStateParameters(this));
			addOperator(new DrawObject(this));
		}

		@Override
		public void showTransparencyGroup(final PDTransparencyGroup group) throws IOException {
			assertFalse("unexpected nested group", inside);
			assertSame("blend at Do", BlendMode.MULTIPLY, getGraphicsState().getBlendMode());
			alpha = getGraphicsState().getNonStrokeAlphaConstant();
			++groups;
			inside = true;
			super.showTransparencyGroup(group);
			inside = false;
		}

		@Override
		protected void processOperator(final Operator op, final List<COSBase> args) throws IOException {
			super.processOperator(op, args);
			if (inside) {
				assertSame("blend inside the form", BlendMode.NORMAL, getGraphicsState().getBlendMode());
				textInGroup |= "Tj".equals(op.getName()) || "TJ".equals(op.getName());
			}
		}
	}

	private static void checkGroup(final PDDocument doc, final double alpha) throws IOException {
		final GroupProbe probe = new GroupProbe();
		probe.processPage(doc.getPage(0));
		assertEquals(1, probe.groups);
		assertEquals(alpha, probe.alpha, .001);
		assertTrue("expected text operators inside the form", probe.textInGroup);
		assertEquals("Try now", new PDFTextStripper().getText(doc).trim());
	}

	private static void checkWhiteText(final PDDocument doc) throws IOException {
		final BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(0, 72);
		assertEquals(0x0a5c5c, image.getRGB(10, 30) & 0xffffff);
		int white = 0;
		for (int y = 15; y < 47; ++y) {
			for (int x = 15; x < 140; ++x) {
				final int rgb = image.getRGB(x, y);
				if ((rgb & 255) > 240 && ((rgb >> 8) & 255) > 240 && ((rgb >> 16) & 255) > 240) {
					++white;
				}
			}
		}
		assertTrue("white glyphs missing on teal", white > 0);
	}

	public void testWhiteTextOnTeal() throws Exception {
		try (PDDocument doc = pdf("<div style='mix-blend-mode:multiply'>" + SECTION + "</div>")) {
			checkWhiteText(doc);
			checkGroup(doc, 1);
		}
	}

	public void testMultiplyOverRed() throws Exception {
		try (PDDocument doc = pdf("<div style='background:red'><div style='height:60pt;"
				+ "background:#808080;mix-blend-mode:multiply'></div></div>")) {
			final BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(0, 72);
			assertEquals(0x800000, image.getRGB(30, 30) & 0xffffff);
		}
	}

	public void testOpacityFilterAndMultiplyShareOneGroup() throws Exception {
		try (PDDocument doc = pdf("<div style='filter:opacity(.5);mix-blend-mode:multiply'>" + SECTION + "</div>")) {
			checkGroup(doc, .5);
		}
	}

	public void testTableAndItsWrapperShareOneGroup() throws Exception {
		try (PDDocument doc = pdf("<table style='mix-blend-mode:multiply;filter:opacity(.5)'>"
				+ "<tr><td>Try now</td></tr></table>")) {
			checkGroup(doc, .5);
		}
	}

	public void testOpacityAndMultiplyShareOneGroup() throws Exception {
		try (PDDocument doc = pdf("<div style='opacity:.5;mix-blend-mode:multiply'>"
				+ "<div style='position:relative;z-index:0'>" + SECTION + "</div></div>")) {
			checkGroup(doc, .5);
		}
	}

	public void testVisibleChildOfHiddenBlendGroup() throws Exception {
		try (PDDocument doc = pdf("<div style='visibility:hidden;mix-blend-mode:multiply'>"
				+ "<div style='visibility:visible'>" + SECTION + "</div></div>")) {
			checkWhiteText(doc);
			checkGroup(doc, 1);
		}
	}

	public void testNestedMultiplyUsesItsOwnBackdrop() throws Exception {
		try (PDDocument doc = pdf("<div style='background:red;mix-blend-mode:multiply'>"
				+ "<div style='background:#808080;mix-blend-mode:multiply;height:60pt'></div></div>")) {
			final BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(0, 72);
			assertEquals(0x800000, image.getRGB(30, 30) & 0xffffff);
		}
	}

	public void testDescendantFallbackWithoutTransparency() throws Exception {
		final List<String> approximations = new ArrayList<>();
		try (PDDocument doc = pdf("<div style='mix-blend-mode:multiply'>" + SECTION + "</div>",
				"1.4A-1", approximations)) {
			assertTrue(approximations.contains("mix-blend-mode"));
			assertFalse(doc.getPage(0).getResources().getXObjectNames().iterator().hasNext());
			assertEquals("Try now", new PDFTextStripper().getText(doc).trim());
		}
	}

	public void testNormalDoesNotGroup() throws Exception {
		try (PDDocument doc = pdf("<div style='mix-blend-mode:normal'>" + SECTION + "</div>")) {
			checkWhiteText(doc);
			final GroupProbe probe = new GroupProbe();
			probe.processPage(doc.getPage(0));
			assertEquals(0, probe.groups);
		}
	}
}
