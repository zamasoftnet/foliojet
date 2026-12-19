package net.zamasoft.foliojet.css.parser;

import junit.framework.TestCase;

/**
 * {@link JunkDeclarationRemover} (2026-12-09, real-site round 26, geology.com's {@code width:100%; !important;} in
 * {@code @media}): a declaration that starts with no name goes; everything else is kept as written.
 */
public class JunkDeclarationRemoverTest extends TestCase {
	public void testDropped() {
		assertEquals("@media x{body{width:100%; ; margin:0} .h{display:none}}", JunkDeclarationRemover
				.remove("@media x{body{width:100%; !important; margin:0} .h{display:none}}"));
		assertEquals("a{b:1; }", JunkDeclarationRemover.remove("a{b:1; !important}"));
		assertEquals("a{b:1;;c:2}", JunkDeclarationRemover.remove("a{b:1;12px;c:2}"));
		assertEquals("a{b:1;/* c */ ;c:2}", JunkDeclarationRemover.remove("a{b:1;/* c */ ! important;c:2}"));
		// up to the ; at the same level, past strings and parentheses
		assertEquals("a{b:1;;c:2}", JunkDeclarationRemover.remove("a{b:1;!x(\";\" ;);c:2}"));
	}

	/** A declaration that lost its ; and runs on to the next line's name: (jra.go.jp, round 28). */
	public void testRunOnDropped() {
		assertEquals(":root {\n--a: #fff;\n;\n--main: #007853;\n}", JunkDeclarationRemover
				.remove(":root {\n--a: #fff;\n--b: #098825\n\n/* c */\n--c: #ccc;\n--main: #007853;\n}"));
		assertEquals(".x{;\n--d: red}", JunkDeclarationRemover.remove(".x{color: blue\n  background: yellow;\n--d: red}"));
		// a colon inside a line is the value's own; a rule on the next line is a nested rule
		final String kept = "a{--x: a:b; grid-area: 1 / 2} @media print{\n.a,\n.b:hover{c:1}} a{b:1\n c:hover{d:2}}"
				+ " a{filter: progid:DX.M(x=1)} a{font: 12px\n  Arial} a{background:\n url(data:x;y)}";
		assertSame(kept, JunkDeclarationRemover.remove(kept));
	}

	/** An IE hack with a space after its *, which takes the next declaration with it in ph-css (providerportal.com). */
	public void testSpacedStarDropped() {
		assertEquals("#c{position:absolute; ; /* IE */ left:0px; top:0px}", JunkDeclarationRemover
				.remove("#c{position:absolute; * position: relative; /* IE */ left:0px; top:0px}"));
		assertEquals(".x{; position:absolute}", JunkDeclarationRemover.remove(".x{* position: relative; position:absolute}"));
		assertEquals("@media x{.x{a:1; }}", JunkDeclarationRemover.remove("@media x{.x{a:1; *\tzoom: 1}}"));
		// a nested rule, and the universal selector of a rule, are kept
		final String kept = ".a{b:1; * {c:2}} .a{* + p {c:2}} @media print{* {margin:0}} * {box-sizing:border-box}";
		assertSame(kept, JunkDeclarationRemover.remove(kept));
	}

	public void testKept() {
		final String kept = "@import url(a.css); .a{b:1} @charset \"x\"; #i{c:2} a{b:1; *zoom:1; _h:1; --v:2; c:x}"
				+ " a{b:1; &:hover{c:2}} a{b:1; @media print{c:2}} a{content:\"; !x\"} a{b:url(data:x;base64,!A)}"
				+ " a{ !important; } a{b:1;}";
		assertSame(kept, JunkDeclarationRemover.remove(kept));
		// codex review: the statements of the top level, and a { or ; in an unquoted url()
		final String statements = "@charset 'x'; @import 'a.css'; @import 'b.css'; @layer a; @layer b, c; @import url(c.css);"
				+ " .i{background:url(a{;!b;}.png) no-repeat; color:red} @media print{@page{margin:0}}";
		assertSame(statements, JunkDeclarationRemover.remove(statements));
		// a layer statement in a conditional rule; junk at the top level is the next rule's prelude, left to ph-css
		final String inBlock = "@media print{@layer a; @layer b; .x{c:1}} @import 'a.css'; ]; .b{c:1}";
		assertSame(inBlock, JunkDeclarationRemover.remove(inBlock));
	}
}
