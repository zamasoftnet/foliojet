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
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The size an svg of no width or height lays out is the size it is drawn at, when it uses a symbol that holds an svg
 * (2026-12-12, the menu and arrow icons of www.open3d.org without its stylesheet: 24 x 24, the inner svg's viewport, was
 * laid out and 400 x 400 drawn over the text after it).
 */
public class SvgNestedViewportTest extends TestCase {
	private static String icon(final String inner) {
		return "<svg xmlns=\"http://www.w3.org/2000/svg\"><defs><symbol id=\"menu\" viewBox=\"0 0 24 24\">" + inner
				+ "</symbol></defs><use href=\"#menu\"/></svg><div>T2</div>";
	}

	public void testSvgInASymbol() throws Exception {
		final String path = "<path d=\"M4 6h16 M4 12h16 M4 18h16\" fill=\"none\" stroke=\"black\" stroke-width=\"2\"/>";
		final double plain = pos(page("", icon(path)), "T2")[1];
		assertEquals("the text after a 300 x 150 svg (px)", 114.94, plain, 0.01);
		assertEquals(plain, pos(page("", icon("<svg viewBox=\"0 0 24 24\">" + path + "</svg>")), "T2")[1], 0.01);
	}

	/** A percentage of the root is the default viewport's. */
	public void testPercentageWidth() throws Exception {
		final String path = "<path d=\"M4 6h16\" stroke=\"black\"/>";
		final String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"50%\" height=\"25%\"><defs><symbol id=\"s\" "
				+ "viewBox=\"0 0 24 24\"><svg viewBox=\"0 0 24 24\">" + path + "</svg></symbol></defs><use href=\"#s\"/>"
				+ "</svg><div>T2</div>";
		final String flat = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"50%\" height=\"25%\"><defs><symbol id=\"s\" "
				+ "viewBox=\"0 0 24 24\">" + path + "</symbol></defs><use href=\"#s\"/></svg><div>T2</div>";
		assertEquals(pos(page("", flat), "T2")[1], pos(page("", svg), "T2")[1], 0.01);
	}

	private static double[] pos(final String page, final String token) {
		return find(page, "x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"" + Pattern.quote(token) + "\"");
	}

	/** The position of the first text that starts with {@code token}. */
	private static double[] prefix(final String page, final String token) {
		return find(page, "x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"" + Pattern.quote(token));
	}

	private static double[] find(final String page, final String regex) {
		final Matcher m = Pattern.compile(regex).matcher(page);
		assertTrue(page, m.find());
		return new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
	}

	private static String html(final String css, final String body) {
		return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: 400pt 600pt; margin: 10pt } body { margin: 0; font: 7pt/8.5pt serif }" + css
				+ "</style></head><body>" + body + "</body></html>";
	}

	private static String page(final String css, final String body) throws Exception {
		return dumpPage(html(css, body));
	}

	private static String dumpPage(final String html) throws Exception {
		final File dir = Files.createTempDirectory("svg-nested-viewport").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
	}
}
