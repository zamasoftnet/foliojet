package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.parser.DelimiterValueRewriter;

/**
 * A declaration whose value holds {@code *} or another delimiter outside parentheses no longer takes the rest of its
 * {@code @layer} out of the layer (2026-12-01, DelimiterValueRewriter). ph-css lost the end of the block and of the
 * enclosing layer: daisyUI's {@code --size: var(--size-selector, .25rem) * 6} put its later {@code .tab-content
 * { display: none }} outside the layer, where it beat the layered rule showing the checked tab's panel, and every
 * example of its documentation pages vanished.
 */
public class DelimiterValueTest extends TestCase {
	public void testLayerKeepsItsRules() throws Exception {
		final File dir = new File("local/delimiter-value-input");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>@page{size:300pt 300pt;margin:0}"
				+ "body{margin:0}"
				+ "@layer u{@layer d{.t:checked+.c{display:block}.r{--size:var(--s,10px) * 6;display:block}"
				+ ".c{display:none}}}"
				+ ".box{width:calc(var(--size));height:10px;background:#000}"
				+ "</style></head><body><div class='r'><input type='radio' class='t' checked><div class='c'>SHOWN</div>"
				+ "<div class='box'></div></div></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "delimiter-value"));
		// the layered rule of higher specificity shows the panel
		assertTrue(all, all.contains("Text[\"SHOWN\""));
		// the product is kept as calc(): 10px * 6 = 60px = 45pt
		assertTrue(all, all.contains("AbsoluteRectFrame[w=45.00 h=7.50]"));
	}

	public void testRewrite() {
		assertEquals("a{--s:calc(var(--x,.25rem) * 6);b:c}",
				DelimiterValueRewriter.rewrite("a{--s:var(--x,.25rem) * 6;b:c}"));
		assertEquals("a{--s: calc(2*3) !important}", DelimiterValueRewriter.rewrite("a{--s: 2*3 !important}"));
		// removed, as a browser drops an invalid declaration
		assertEquals("a{;color:red}", DelimiterValueRewriter.rewrite("a{width:1px * 2;color:red}"));
		assertEquals("a{;d:e}", DelimiterValueRewriter.rewrite("a{v:a < b;d:e}"));
		// a custom property is kept with a value no property takes (a fallback of var() must not apply)
		assertEquals("a{--v:-foliojet-invalid();d:e}", DelimiterValueRewriter.rewrite("a{--v:a < b;d:e}"));
		assertEquals("a{--v:-foliojet-invalid()!important}", DelimiterValueRewriter.rewrite("a{--v:a < b!important}"));
		assertEquals("a{;d:e}", DelimiterValueRewriter.rewrite("a{color:red !ie;d:e}"));
		assertEquals("width:1px;", DelimiterValueRewriter.rewrite("width:1px;height:2px*3"));
		// a term, a space or comment, then a parenthesis block (foodnavigator.com, 2026-12-20): removed
		assertEquals("a{--x:-foliojet-invalid();b:c}", DelimiterValueRewriter.rewrite("a{--x: var (--y,);b:c}"));
		assertEquals("a{--x/**/:-foliojet-invalid();b:c}", DelimiterValueRewriter.rewrite("a{--x/**/:var (--y,);b:c}"));
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x /* n */ :1px * 2;b:c}"));
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x:foo(a) (b);b:c}"));
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x:50% (a);b:c}"));
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x:\"s\"\n(a);b:c}"));
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x:url(x.png) (a);b:c}"));
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x:a/**/(b);b:c}"));
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x:[a] (b);b:c}"));
		assertEquals(";b:c", DelimiterValueRewriter.rewrite("x:1.5 (a);b:c"));
		// a wildcard of a unicode-range is kept; another ? is not
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x:y?z;b:c}"));
		// A colon in a value (2026-12-25, XenForo's --xf-publicLogoUrl: https://...)
		assertEquals("a{;b:c}", DelimiterValueRewriter.rewrite("a{x:y:z;b:c}"));
		assertEquals("a{--v:-foliojet-invalid();d:e}", DelimiterValueRewriter.rewrite("a{--v:https://a.example/b.png;d:e}"));
		// preludes, parentheses, strings, comments, url(), nesting and important: unchanged
		for (final String same : new String[] { "a:hover>b~c{d:e}", "@media (width > 1px){a{b:c}}", "a{content:\"*\"}",
				"a{b:url(x*.png)}", "a{b:calc(1px * 2)}", "a{--x:{a:b}}", ".a{color:red;&:hover{color:blue}}",
				"a{b:c !important}", "a{b:c/*>*/}", "@supports (--x: a * b){a{b:c}}", "*{zoom:1}",
				"@font-face{unicode-range:U+00??, u+4??-4FF}", "a{b:calc(10px + var (--x))}", "a{b:calc(100% - (2 * 1rem))}",
				"a{b:a - (b)}", "a{b:(a) (b)}", "a{b:a,(b)}", "a{b:a/(b)}", "a{b:var(--x)}", "a{b:url( \"x\" ) c}",
				"a:not(b) (c){d:e}", "@media screen and (min-width:1px){a{b:c}}" }) {
			assertSame(same, DelimiterValueRewriter.rewrite(same));
		}
	}
}
