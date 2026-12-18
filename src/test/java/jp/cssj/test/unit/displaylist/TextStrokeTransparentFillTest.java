package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Text drawn only by its outline: {@code color: transparent} with {@code -webkit-text-stroke} (a book's chapter
 * number, 2026-12-18). The 3.x name {@code -cssj-text-stroke} was removed on 2026-12-03 and is ignored, so the same
 * declaration with that name draws nothing. The weight is 400: a synthesized bold also strokes the glyphs (mode 2).
 */
public class TextStrokeTransparentFillTest extends TestCase {
	private static final String DECL = "color: transparent; %s: 0.6pt #2b5797";

	public void testWebkitTextStrokeDrawsTheOutline() throws Exception {
		final Ops ops = render(String.format(DECL, "-webkit-text-stroke"));
		assertTrue("a stroking text mode: " + ops.modes, ops.modes.contains(1) || ops.modes.contains(2));
		assertTrue("the stroke color #2b5797: " + ops.strokeColors, ops.strokeColors.stream()
				.anyMatch(c -> c.length == 3 && near(c[0], 0x2b) && near(c[1], 0x57) && near(c[2], 0x97)));
	}

	public void testRemovedCssjNameIsIgnored() throws Exception {
		final Ops ops = render(String.format(DECL, "-cssj-text-stroke"));
		assertFalse("no stroking text mode: " + ops.modes, ops.modes.contains(1) || ops.modes.contains(2));
		assertFalse("no stroke color #2b5797", ops.strokeColors.stream()
				.anyMatch(c -> c.length == 3 && near(c[0], 0x2b) && near(c[1], 0x57) && near(c[2], 0x97)));
	}

	private static boolean near(final float v, final int byteValue) {
		return Math.abs(v - byteValue / 255f) < 0.01f;
	}

	private record Ops(List<Integer> modes, List<float[]> strokeColors) {
	}

	private static Ops render(final String decl) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:200pt 200pt;margin:0}body{margin:0}"
				+ "p{margin:0;font:400 92pt/1 sans-serif;" + decl + "}</style></head><body><p>1</p></body></html>";
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session,
					new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)), URI.create("file:///stroke.html"),
					"text/html", "UTF-8");
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final PDFStreamParser parser = new PDFStreamParser(doc.getPage(0));
			final List<Integer> modes = new ArrayList<>();
			final List<float[]> strokeColors = new ArrayList<>();
			final List<Object> operands = new ArrayList<>();
			Object token;
			while ((token = parser.parseNextToken()) != null) {
				if (!(token instanceof final Operator operator)) {
					operands.add(token);
					continue;
				}
				if ("Tr".equals(operator.getName()) && !operands.isEmpty()
						&& operands.get(operands.size() - 1) instanceof final COSNumber number) {
					modes.add(number.intValue());
				} else if ("RG".equals(operator.getName()) || "SC".equals(operator.getName())
						|| "SCN".equals(operator.getName())) {
					final float[] c = new float[operands.size()];
					for (int i = 0; i < c.length; ++i) {
						c[i] = operands.get(i) instanceof final COSNumber n ? n.floatValue() : Float.NaN;
					}
					strokeColors.add(c);
				}
				operands.clear();
			}
			return new Ops(modes, strokeColors);
		}
	}
}
