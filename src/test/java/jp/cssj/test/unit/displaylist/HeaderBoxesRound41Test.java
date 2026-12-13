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
 * Site headers that broke in the 41st round of real web pages (2026-12-12). The expected values are Chrome's.
 * <ul>
 * <li>aij.or.jp: an image-only logo link with line-height: 80px lent the line nothing, so the header was as tall as the
 * image and the navigation bar after it came up over the buttons floated beside the logo
 * ({@code TextBuilder.lendInlineLineHeights}).</li>
 * <li>psych.or.jp: a search field of display: block and width: 100% put its placeholder into the min-content of the
 * search form, which could not shrink and pushed the field over the logo ({@code IntrinsicMeasurer.endFlow}).</li>
 * <li>jspp.org: with an author's display on inputs, the hidden search parameters came out as empty fields (the UA's
 * {@code input[type=hidden]} is important, as Chrome's).</li>
 * </ul>
 */
public class HeaderBoxesRound41Test extends TestCase {
	private static final String BLOCK = "<img src=\"data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAA"
			+ "ADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==\" style=\"width: 10pt; height: 10pt; vertical-align: "
			+ "middle\">";

	/** A frameless inline lends its line-height to the line once it holds an image. */
	public void testLinkAroundAnImageLendsItsLineHeight() throws Exception {
		assertEquals(40, pos(page("", "<div><a style=\"line-height: 40pt\">" + BLOCK + "</a></div><div>T2</div>"),
				"T2")[1], 0.01);
	}

	/** An inline block takes the line-height it inherits as its own, as before; the inline lends no more. */
	public void testLinkAroundAnInlineBlock() throws Exception {
		assertEquals(40, pos(page("", "<div><a style=\"line-height: 40pt\"><span style=\"display: inline-block; width: "
				+ "10pt; height: 10pt; vertical-align: middle\"></span></a></div><div>T2</div>"), "T2")[1], 0.01);
	}

	/** Nested: each inline lends its own. */
	public void testOuterInlineLendsItsLineHeight() throws Exception {
		assertEquals(40, pos(page("", "<div><a style=\"line-height: 40pt\"><span>" + BLOCK + "</span></a></div>"
				+ "<div>T2</div>"), "T2")[1], 0.01);
	}

	/** A link of font-size: 0 (an image link the site hides its text in) lends nothing more than the line has. */
	public void testZeroFontLinkLendsNothingMore() throws Exception {
		final double plain = pos(page("", "<div>" + BLOCK + "</div><div>T2</div>"), "T2")[1];
		assertEquals(plain, pos(page("", "<div><a style=\"font-size: 0\">" + BLOCK + "</a></div><div>T2</div>"), "T2")[1],
				0.01);
	}

	/** An inline with neither text nor an inline block keeps an otherwise empty line empty (CSS 2.1 §9.4.2). */
	public void testEmptyInlineLendsNothing() throws Exception {
		assertEquals(0, pos(page("", "<div><a style=\"line-height: 40pt\"></a></div><div>T2</div>"), "T2")[1], 0.01);
	}

	/** Quirks mode leaves it out, as browsers do (the line height calculation quirk). */
	public void testQuirksModeLendsNothing() throws Exception {
		final String body = "<div>" + BLOCK + "</div><div>T2</div>";
		final double plain = pos(dumpPage(html("", body).replace("<!DOCTYPE html>", "")), "T2")[1];
		final String lent = "<div><a style=\"line-height: 40pt\">" + BLOCK + "</a></div><div>T2</div>";
		assertEquals(plain, pos(dumpPage(html("", lent).replace("<!DOCTYPE html>", "")), "T2")[1], 0.01);
	}

	/**
	 * A search form at the end of a row of 120pt: the field of width: 100% shrinks to what the button leaves (90pt) and
	 * starts where the row does, its placeholder cut.
	 */
	public void testBlockFieldDoesNotPushTheFormOut() throws Exception {
		final String css = ".row { display: flex; justify-content: flex-end; width: 120pt; margin-left: 60pt }"
				+ ".field { width: 100% } .button { flex: 0 0 30pt; height: 10pt; background: orange }"
				+ "input { display: block; width: 100%; box-sizing: border-box; border: 0; padding: 0; font: 7pt serif }";
		final String body = "<div class=\"row\"><div class=\"field\"><input placeholder=\"Qsearch the association and "
				+ "its journals of psychology\"></div><div class=\"button\"></div></div>";
		assertEquals(60, prefix(page(css, body), "Qsearch")[0], 0.01);
	}

	/** An inline-block field did so already. */
	public void testInlineBlockFieldDoesNotPushTheFormOut() throws Exception {
		final String css = ".row { display: flex; justify-content: flex-end; width: 120pt; margin-left: 60pt }"
				+ ".field { width: 100% } .button { flex: 0 0 30pt; height: 10pt; background: orange }"
				+ "input { display: inline-block; width: 100%; box-sizing: border-box; border: 0; padding: 0; "
				+ "font: 7pt serif }";
		final String body = "<div class=\"row\"><div class=\"field\"><input placeholder=\"Qsearch the association and "
				+ "its journals of psychology\"></div><div class=\"button\"></div></div>";
		assertEquals(60, prefix(page(css, body), "Qsearch")[0], 0.01);
	}

	public void testHiddenInputsStayHiddenWithAnAuthorDisplay() throws Exception {
		final String css = "input { display: block; height: 20pt; margin: 0; border: 0; padding: 0 }";
		final String hidden = "<input type=\"hidden\" name=\"hl\" value=\"ja\"><input type=\"hidden\" name=\"ie\" "
				+ "value=\"UTF-8\">";
		final String field = "<input type=\"text\" name=\"q\" value=\"q\">";
		assertEquals(pos(page(css, "<form>" + field + "</form><div>T2</div>"), "T2")[1],
				pos(page(css, "<form>" + hidden + field + "</form><div>T2</div>"), "T2")[1], 0.01);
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
				+ "@page { size: 222pt 462pt; margin: 10pt } body { margin: 0; font: 7pt/8.5pt serif }" + css
				+ "</style></head><body>" + body + "</body></html>";
	}

	private static String page(final String css, final String body) throws Exception {
		return dumpPage(html(css, body));
	}

	private static String dumpPage(final String html) throws Exception {
		final File dir = Files.createTempDirectory("header-boxes").toFile();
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
