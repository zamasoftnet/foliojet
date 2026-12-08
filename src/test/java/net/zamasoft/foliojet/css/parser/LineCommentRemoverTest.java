package net.zamasoft.foliojet.css.parser;

import junit.framework.TestCase;

/**
 * {@link LineCommentRemover} (2026-12-09, real-site round 24, tis-gdv.de's print stylesheet): what a browser drops
 * because of a {@code //} goes; everything else is kept as written.
 */
public class LineCommentRemoverTest extends TestCase {
	public void testRuleIsDropped() {
		// tis-gdv.de: the comment-looking line starts the selector of the next rule, which is invalid
		assertEquals(".a{x:1}\n.b{y:2}", LineCommentRemover
				.remove(".a{x:1}\n// hide links\na[href^=\"#\"] {\n  display:none !important;\n}\n.b{y:2}"));
		// in a conditional rule, up to its own end when no block follows
		assertEquals("@media print{.a{x:1}} .b{y:2}",
				LineCommentRemover.remove("@media print{.a{x:1} // c\n.c{z:3}} .b{y:2}"));
		assertEquals("@media print{.a{x:1}} .b{y:2}", LineCommentRemover.remove("@media print{.a{x:1} // c\n} .b{y:2}"));
		// codex review: the text before the // goes with the rule, not into the next one
		assertEquals(" .keep{display:none}", LineCommentRemover.remove("a // bad\n{color:red} .keep{display:none}"));
		// a comment before the at-keyword
		assertEquals("/* l */ @media print {}", LineCommentRemover.remove("/* l */ @media print {// bad;\n.k{x:1}}"));
		// a { in an unquoted url() is not a block
		assertEquals(" .keep{display:none}",
				LineCommentRemover.remove("// bad\n.drop{background:url(data:,{)} .keep{display:none}"));
	}

	public void testDeclarationIsDropped() {
		assertEquals(".a{color:red; background:blue}",
				LineCommentRemover.remove(".a{color:red; // c\n margin:0; background:blue}"));
		assertEquals(".a{color:red;} .b{y:2}", LineCommentRemover.remove(".a{color:red; // c\n margin:0} .b{y:2}"));
		assertEquals("a{ display:none}", LineCommentRemover.remove("a{color: // bad\nred; display:none}"));
		// a conditional rule in a style rule holds declarations
		assertEquals("a{@media print{ display:none}}",
				LineCommentRemover.remove("a{@media print{// bad\ncolor:red; display:none}}"));
	}

	public void testKeptAsTheyAre() {
		final String kept = "a{background:url(//cdn.example/x.png);content:\"//x\"} /* // */ b{c:url(\"//y\")}"
				+ " c{d:'a//b'} @import url(//x.example/a.css);";
		assertSame(kept, LineCommentRemover.remove(kept));
		final String none = "a{b:c}";
		assertSame(none, LineCommentRemover.remove(none));
		// a custom property takes any tokens; a forgiving list drops only its own item
		final String custom = "a{--x: // tokens\n; display:none}";
		assertSame(custom, LineCommentRemover.remove(custom));
		final String is = ":is(.keep, // bad\n.bad){display:none} .next{color:red}";
		assertSame(is, LineCommentRemover.remove(is));
		// an escaped CR LF continues the string
		final String crlf = "a::before{content:\"one\\\r\n//two\";color:red} .keep{display:none}";
		assertSame(crlf, LineCommentRemover.remove(crlf));
	}
}
