package jp.cssj.test.unit.displaylist;

import java.util.List;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * {@code target-counter()} and {@code target-text()} in a page-margin box and in a running element follow the rule
 * of the flow (2026-12-24): a page number in decimal is a fixed-width field filled when the document closes, any
 * other form needs the pages of an earlier pass and warns once (2823) without one. Both printed nothing, in every
 * configuration and without a warning; in a running element {@code target-text()} was "unsupported content".
 * {@code attr()} in a margin box reads the root element, as in Chrome.
 *
 * <p>
 * Three pages: #s1 "One", #s2 "Two" and #s3 "Three" each start a page.
 * </p>
 */
public class MarginBoxTargetCounterTest extends TestCase {
	private static final String BODY = "<h1 id='s1'>One</h1><h1 id='s2'>Two</h1><h1 id='s3'>Three</h1>";

	private static Css1224Harness.Output convert(final String root, final String css, final String body,
			final String... props) throws Exception {
		return Css1224Harness.html("<!DOCTYPE html><html" + root + "><head><style>@page{size:300pt 400pt;margin:40pt}"
				+ "body{margin:0;font:10pt/20pt sans-serif}h1{font-size:10pt;margin:0;break-before:page}" + css
				+ "</style></head><body>" + body + "</body></html>", props);
	}

	private static void assertFound(final String regex, final String text) {
		assertTrue(text, Pattern.compile(regex).matcher(text).find());
	}

	public void testForwardPageNumberInOnePass() throws Exception {
		final Css1224Harness.Output out = convert("",
				"@page{@top-left{content:'TL[' target-counter('#s3', page) ']'}"
						+ "@bottom-left{content:'BL[' target-counter('#s1', page) ']'}"
						+ "@bottom-right{content:'BR[' target-counter('#none', page) ']'}}",
				BODY);
		for (int page = 1; page <= 3; ++page) {
			final String text = out.pdfText(page);
			// TL[] and BL[]
			assertFound("TL\\[\\s*3\\]", text);
			assertFound("BL\\[\\s*1\\]", text);
			assertFound("BR\\[\\s*\\]", text);
		}
		assertEquals(List.of(), out.messagesWith("2823 "));
		assertEquals(List.of(), out.messagesWith("2822 "));
	}

	public void testOtherFormsWarnOnceInOnePass() throws Exception {
		final Css1224Harness.Output out = convert("",
				"@page{@top-left{content:'TL[' target-counter('#s3', page, lower-roman) ']'}"
						+ "@top-right{content:'TR[' target-text('#s2') ']'}}",
				BODY);
		// nothing was said
		assertEquals(out.messages().toString(), 1, out.messagesWith("2823 ").size());
	}

	public void testEarlierPassGivesEveryForm() throws Exception {
		final Css1224Harness.Output out = convert("",
				"@page{@top-left{content:'TL[' target-counter('#s3', page, lower-roman) ']'}"
						+ "@top-right{content:'TR[' target-text('#s2') ']'}"
						+ "@bottom-left{content:'BL[' target-counter('#s2', page) '/' counter(pages) ']'}}",
				BODY, "processing.pass-count", "2", "processing.page-references", "true");
		final String text = out.pdfText(1);
		// TL[], TR[] and BL[/3]
		assertFound("TL\\[iii\\]", text);
		assertFound("TR\\[Two\\]", text);
		assertFound("BL\\[2/3\\]", text);
		assertEquals(List.of(), out.messagesWith("2823 "));
	}

	public void testAttrReadsTheRootElement() throws Exception {
		final String css = "@page{@top-left{content:'TL[' target-counter(attr(data-to), page) ']'}"
				+ "@top-right{content:'TR[' attr(data-name) ']'}}";
		final Css1224Harness.Output out = convert(" data-to='#s3' data-name='Root'", css, BODY);
		assertFound("TL\\[\\s*3\\]", out.pdfText(1));
		assertFound("TR\\[Root\\]", out.pdfText(1));
		// Without the attribute there is nothing to print: said once
		final Css1224Harness.Output none = convert("", css, BODY);
		assertFound("TL\\[\\s*\\]", none.pdfText(1));
		assertEquals(none.messages().toString(), 1, none.messagesWith("'target-counter(attr(data-to))'").size());
	}

	public void testRunningElement() throws Exception {
		final String css = "@page{@top-center{content:element(head)}}.h{position:running(head)}"
				+ ".h a::after{content:' p.' target-counter(attr(href), page)}"
				+ ".h b::after{content:' t.' target-text(attr(title))}";
		final String body = "<div class='h'>Head <a href='#s3'>three</a><b title='#s2'></b></div>" + BODY;
		final Css1224Harness.Output out = convert("", css, body);
		for (int page = 1; page <= 3; ++page) {
			// "Head three p."
			assertFound("three p\\.\\s*3", out.pdfText(page));
		}
		assertEquals(out.messages().toString(), List.of(), out.messagesWith("unsupported content"));
		assertEquals(out.messages().toString(), 1, out.messagesWith("2823 ").size());
		final Css1224Harness.Output two = convert("", css, body, "processing.pass-count", "2",
				"processing.page-references", "true");
		assertFound("three p\\.\\s*3", two.pdfText(1));
		assertFound("t\\.Two", two.pdfText(1));
		assertEquals(List.of(), two.messagesWith("2823 "));
	}

	/** Quotes, images and leaders are content of a margin box as of the flow. */
	public void testOtherContentForms() throws Exception {
		final Css1224Harness.Output out = convert("",
				"@page{@top-left{content:open-quote 'q' close-quote;quotes:'<<' '>>'}"
						+ "@bottom-center{content:'A' leader('.') 'Z';width:200pt}}",
				BODY);
		final String text = out.pdfText(1);
		assertFound("<<q>>", text);
		assertFound("A\\.{20,}\\s*Z", text.replace(" ", ""));
	}

	/** A number outside the range of roman numerals is written in decimal, as in Chrome ("underflow" was printed). */
	public void testRomanOutOfRange() throws Exception {
		final Css1224Harness.Output out = convert("",
				"p{counter-reset:c 0}p::before{content:'R[' counter(c, lower-roman) ']'}", "<p>x</p>");
		assertFound("R\\[0\\]", out.pdfText(1));
	}
}
