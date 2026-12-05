package net.zamasoft.foliojet.css.parser;

import junit.framework.TestCase;

/**
 * {@link BlocklessAtRuleRemover} (2026-12-05): unknown at-rules without a block, which made ph-css lose the rest of
 * the stylesheet, are taken out; everything else is kept as written.
 */
public class BlocklessAtRuleRemoverTest extends TestCase {
	public void testInsideStyleRules() {
		// Tailwind's @apply as published: ended by "}" without ";", and with brackets and colons in the prelude
		assertEquals(".a{} .b{color:blue}", BlocklessAtRuleRemover.remove(".a{@apply pr-[25px]} .b{color:blue}"));
		assertEquals(".x{color:red;} .b{color:blue}",
				BlocklessAtRuleRemover.remove(".x{color:red;@apply foo;} .b{color:blue}"));
		assertEquals(".d{} .e{x:1}",
				BlocklessAtRuleRemover.remove(".d{@apply relative after:transition-[width] after:duration-300} .e{x:1}"));
		// in a conditional rule in a layer
		assertEquals("@layer u{@media (hover:hover){.x\\:y{}}} .b{x:1}", BlocklessAtRuleRemover
				.remove("@layer u{@media (hover:hover){.x\\:y{@apply bg-[#F4EACE] text-black}}} .b{x:1}"));
	}

	public void testAtTheTopLevel() {
		assertEquals(" .b{x:1}", BlocklessAtRuleRemover.remove("@tailwind base; .b{x:1}"));
		assertEquals(".a{x:1} ", BlocklessAtRuleRemover.remove(".a{x:1} @apply foo"));
	}

	public void testKeptAsTheyAre() {
		final String kept = "@charset \"UTF-8\"; @import url(a.css) screen; @namespace svg url(x); @layer a, b;"
				+ " @media print{a{b:c}} @font-face{font-family:x} @page{@top-center{content:'@x;'}}"
				+ " a{content:\"@apply x;\";background:url(a@2x.png)} /* @apply y; */ @scope (.y){a{b:c}}"
				+ " a{b:c;@container (width > 1px){d:e}}";
		assertSame(kept, BlocklessAtRuleRemover.remove(kept));
		final String noAt = "a{b:c}";
		assertSame(noAt, BlocklessAtRuleRemover.remove(noAt));
	}

	public void testPreludeSkipsStringsAndBrackets() {
		// a ";" or "{" inside a string or brackets does not end the prelude
		assertEquals("a{} b{x:1}", BlocklessAtRuleRemover.remove("a{@x \"; {\" [;{] (;{);} b{x:1}"));
	}
}
