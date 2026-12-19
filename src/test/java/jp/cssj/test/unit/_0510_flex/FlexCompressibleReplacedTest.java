package jp.cssj.test.unit._0510_flex;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * A percentage size or limit can reduce a replaced element's min-content contribution to its flex ancestors
 * (CSS Sizing 3 §5.2.2). As in Chrome, a direct row item keeps its content-based automatic minimum, capped by
 * its definite width or maximum width (Flexbox §4.5).
 * On gamingonlinux.com (2026-12-19) the 740px image inside two more flex containers pushed the article's
 * title and summary off the sheet. The fixed space for the text here leaves 222pt for the 555pt image.
 */
public class FlexCompressibleReplacedTest extends TestCase {
	private static final String IMG = "<img width='740' height='420' src=\"data:image/svg+xml,"
			+ "%3Csvg xmlns='http://www.w3.org/2000/svg' width='740' height='420'%3E"
			+ "%3Crect width='740' height='420' fill='red'/%3E%3C/svg%3E\">";

	private static final String NESTED = "<div class='image'><a href='#'>" + IMG + "</a></div>";

	private static String layout(final String content, final String css) throws Exception {
		return render("<div class='article'>" + content + "<div class='info'>TITLE<br>SUMMARY</div></div>",
				".article,.image,a{display:flex} .article{width:360pt} a{align-items:start;justify-content:center}"
				+ "img{height:auto;background:green} .info{flex:none;width:138pt;height:36pt;background:blue}" + css);
	}

	private static String render(final String body, final String css) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "@page{size:420pt 500pt;margin:0} body{margin:0;font:10pt/12pt sans-serif}"
				+ css + "</style></head><body>" + body + "</body></html>";
		final Path dir = Files.createTempDirectory("flex-compressible");
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.toString());
				AutoCloseable geometry = DisplayListDumper.scopedDetailedGeometry(true)) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///flex-compressible.html"), "text/html", null);
		}
		return Files.readString(dir.resolve("page-0001.txt"));
	}

	private static void assertArticle(final String page) {
		assertTrue(page, page.contains("x=222.00 y=0.00 AbsoluteRectFrame[w=138.00 h=36.00]"));
		assertTrue(page, page.contains("AbsoluteRectFrame[w=222.00 h=126.00]"));
		assertTrue(page, page.contains("\"TITLE\""));
		assertTrue(page, page.contains("\"SUMMARY\""));
	}

	public void testNestedPercentageLimit() throws Exception {
		assertArticle(layout(NESTED, "img{max-width:100%}"));
		assertArticle(layout(NESTED, "a{flex-direction:column;height:180pt} img{max-width:100%}"));
		assertArticle(layout(NESTED, "img{width:100%}"));
	}

	private static void assertDirectRow(final String page) {
		assertTrue(page, page.contains("x=0.00 y=0.00 AbsoluteRectFrame[w=360.00 h="));
		assertTrue(page, page.contains("x=360.00 y=0.00 AbsoluteRectFrame[w=138.00 h=36.00]"));
	}

	public void testDirectPercentageSizeAndLimit() throws Exception {
		assertDirectRow(layout(IMG, "img{width:100%}"));
		assertDirectRow(layout(IMG, "img{max-width:100%}"));
	}

	public void testVisibleSvg() throws Exception {
		final String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='740' height='420' viewBox='0 0 740 420'>"
				+ "<rect width='740' height='420' fill='red'/></svg>";
		assertDirectRow(layout(svg, "svg{overflow:visible;max-width:100%;height:auto;background:green}"));
	}

	public void testColumnMainAxis() throws Exception {
		final String css = ".article,.image,a{flex-direction:column} .article{height:162pt} "
				+ "img{width:222pt;height:315pt;max-height:100%}";
		final String direct = layout(IMG, css);
		assertTrue(direct, direct.contains("x=0.00 y=126.00 AbsoluteRectFrame[w=138.00 h=36.00]"));
		assertTrue(direct, direct.contains("AbsoluteRectFrame[w=222.00 h=126.00]"));

		final String nested = layout(NESTED, css);
		assertTrue(nested, nested.contains("x=0.00 y=315.00 AbsoluteRectFrame[w=138.00 h=36.00]"));
		assertTrue(nested, nested.contains("AbsoluteRectFrame[w=222.00 h=315.00]"));
	}

	public void testFixedSizeAndExplicitMinimum() throws Exception {
		final String fixed = layout(NESTED, "");
		assertTrue(fixed, fixed.contains("AbsoluteRectFrame[w=555.00 h=315.00]"));
		final String limited = layout(NESTED, "img{max-width:100%;min-width:259pt}");
		assertTrue(limited, limited.contains("x=259.00 y=0.00 AbsoluteRectFrame[w=138.00 h=36.00]"));
	}

	private static final String BADGE_CSS = ".badges{display:flex;gap:32px;background:green}"
			+ "img{display:block;max-width:100%;height:auto}";

	private static String badge(final String style) {
		return "<img style='" + style + "' src=\"data:image/svg+xml,"
				+ "%3Csvg xmlns='http://www.w3.org/2000/svg' width='94' height='108'%3E"
				+ "%3Crect width='94' height='108' fill='red'/%3E%3C/svg%3E\">";
	}

	private static String badges(final String repeated, final String last) {
		return "<div class='badges'>" + repeated + repeated + last + "</div>";
	}

	private static final String FIXED_BADGE = badge("flex:0 0 auto;width:112px");
	private static final String LAST_BADGE = badge("width:144px");

	private static void assertBadgeWidth(final String row, final int widthPt) throws Exception {
		final String page = render(row, BADGE_CSS + ".badges{width:min-content}");
		assertTrue(page, page.contains("x=0.00 y=0.00 AbsoluteRectFrame[w=" + widthPt + ".00 h="));
	}

	public void testBadgeMinContent() throws Exception {
		// Only the two non-shrinkable images with definite widths add to the two 32px gaps.
		assertBadgeWidth(badges(FIXED_BADGE, LAST_BADGE), 216);
		assertBadgeWidth(badges(badge("width:112px"), LAST_BADGE), 48);
		assertBadgeWidth(badges(badge("flex:0 0 auto"), badge("")), 48);
	}

	public void testWrappedBadgeMinContent() throws Exception {
		final String image = badge("width:112px");
		assertBadgeWidth(badges("<div style='flex:0 0 auto'>" + image + "</div>", LAST_BADGE), 48);
		assertBadgeWidth(badges("<div>" + image + "</div>", LAST_BADGE), 48);
	}

	public void testCyrismaColumns() throws Exception {
		// The badge row needs 288px of 552px, leaving 264px (198pt) for the heading.
		final String page = render("<div class='cta'><div class='heading'>TITLE</div>"
				+ badges(FIXED_BADGE, LAST_BADGE) + "</div>", BADGE_CSS
				+ ".cta{display:flex;width:552px} .heading,.badges{flex:1 1 0%}"
				+ ".heading{background:blue} .badges{justify-content:flex-end}");
		assertTrue(page, page.contains("x=0.00 y=0.00 AbsoluteRectFrame[w=198.00 h="));
		assertTrue(page, page.contains("x=198.00 y=0.00 AbsoluteRectFrame[w=216.00 h="));
	}
}
