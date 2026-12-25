package net.zamasoft.foliojet.css.parser;

import junit.framework.TestCase;

/**
 * {@link NestedAtRuleHoister} (2026-11-28): conditional group rules nested in style rules, lifted out of them. The
 * results are compared with white space taken out (the hoister keeps the text it moves as written).
 */
public class NestedAtRuleHoisterTest extends TestCase {
	private static void assertHoisted(final String expected, final String css) {
		assertEquals(expected.replaceAll("\\s+", ""), NestedAtRuleHoister.hoist(css).replaceAll("\\s+", ""));
	}

	public void testLiftsAndSplitsTheRule() {
		assertHoisted("a{color:red;} @media (max-width:1100px){a{padding:10px 0;.b{color:blue}}} a{margin:1px;}",
				"a { color: red; @media (max-width: 1100px) { padding: 10px 0; .b { color: blue } } margin: 1px; }");
	}

	public void testDeeperNestingFromTheInsideOut() {
		// the rules left empty are not written
		assertHoisted("@media q{a{b{x:1}}}", "a { b { @media q { x: 1 } } }");
		// a conditional rule in a conditional rule in a style rule
		assertHoisted("@supports (display:grid){@media print{a{x:1}}}",
				"a { @supports (display: grid) { @media print { x: 1 } } }");
	}

	public void testInsideTopLevelAtRules() {
		assertHoisted("@media screen{a{x:1;} @container (width>1px){a{y:2}}}",
				"@media screen { a { x: 1; @container (width > 1px) { y: 2 } } }");
	}

	public void testNothingToLiftIsTheSameInstance() {
		final String plain = "@media print { a { b: c } } a { & .b { c: d } } @page { @top-center { content: 'x' } }"
				+ " @keyframes k { from { x: 1 } } @layer a, b;";
		assertSame(plain, NestedAtRuleHoister.hoist(plain));
		final String noAt = "a { b { c: d } }";
		assertSame(noAt, NestedAtRuleHoister.hoist(noAt));
	}

	public void testStringsCommentsAndParenthesesAreSkipped() {
		assertHoisted("a{content:\"{@media x {\";background:url(data:x;y{z});} @media q{a{k:v}}",
				"a { content: \"{@media x {\"; background: url(data:x;y{z}); @media q { k: v } }");
		final String comment = "a { /* @media q { x: 1 } */ b: c }";
		assertSame(comment, NestedAtRuleHoister.hoist(comment));
	}

	public void testUnbalancedIsLeftAlone() {
		final String open = "a { @media q { x: 1 }";
		assertSame(open, NestedAtRuleHoister.hoist(open));
		final String extra = "a { @media q { x: 1 } } }";
		assertSame(extra, NestedAtRuleHoister.hoist(extra));
	}

	/**
	 * An at-rule ph-css loses inside a layer is lifted out and the layer split round it (2026-11-29): a {@code @container}
	 * keeps its rules in the layer, reopened by name; other at-rules go out as they are.
	 */
	public void testSplitsALayerRoundForeignAtRules() {
		assertHoisted("@layer p{.a{x:1}} @container (width>1px){@layer p{.b{y:2}}} @layer p{.c{z:3}}",
				"@layer p { .a { x: 1 } @container (width > 1px) { .b { y: 2 } } .c { z: 3 } }");
		assertHoisted("@layer p{.a{x:1}} @position-try --t{top:0} @page{margin:1cm} @layer p{.c{z:3}}",
				"@layer p { .a { x: 1 } @position-try --t { top: 0 } @page { margin: 1cm } .c { z: 3 } }");
		// an anonymous layer keeps being one layer: it is given a name
		assertHoisted("@layer " + NestedAtRuleHoister.ANONYMOUS + "1{.a{x:1}} @scope (.s){.b{y:2}} @layer "
				+ NestedAtRuleHoister.ANONYMOUS + "1{.c{z:3}}", "@layer { .a { x: 1 } @scope (.s) { .b { y: 2 } } .c { z: 3 } }");
		// a comment before the at-rule does not hide it (2026-12-25)
		assertHoisted("@layer p{.a{x:1}} /* b */ @starting-style{.a{y:2}} @layer p{.c{z:3}}",
				"/*# sourceMappingURL=a.css.map */@layer p { .a { x: 1 } /* b */ @starting-style { .a { y: 2 } } .c { z: 3 } }");
		assertHoisted("@layer " + NestedAtRuleHoister.ANONYMOUS + "1{.a{x:1}} @scope (.s){.b{y:2}} @layer "
				+ NestedAtRuleHoister.ANONYMOUS + "1{.c{z:3}}",
				"/* a */ @layer /* b */ { .a { x: 1 } @scope (.s) { .b { y: 2 } } .c { z: 3 } }");
		// what ph-css reads in a layer stays
		final String kept = "@layer p { @media print { .a { x: 1 } } @supports (a: b) { .b { y: 2 } } @font-face { f: g }"
				+ " @keyframes k { from { x: 1 } } @layer q { .c { z: 3 } } }";
		assertSame(kept, NestedAtRuleHoister.hoist(kept));
		// a layer in a layer: from the inside out
		assertHoisted("@layer a{@layer b{.x{x:1}}} @container (width>1px){@layer a{@layer b{.y{y:2}}}}",
				"@layer a { @layer b { .x { x: 1 } @container (width > 1px) { .y { y: 2 } } } }");
	}

	public void testRunningTwiceChangesNothingMore() {
		final String once = NestedAtRuleHoister.hoist("a { x: 1; @media q { y: 2; b { @supports (z: 1) { z: 3 } } } }");
		assertSame(once, NestedAtRuleHoister.hoist(once));
	}
}
