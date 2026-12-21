package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.parser.AtRulePreludeRewriter;

/** An unreadable declaration in {@code @supports} must not consume the following rules (unmc.edu, 2026-12-20). */
public class SupportsUnreadableValueTest extends TestCase {
	public void testConditionsAndFollowingRules() throws Exception {
		final File dir = new File("local/supports-unreadable-in");
		dir.mkdirs();
		final File html = new File(dir, "input.html");
		Files.writeString(html.toPath(), """
				<!DOCTYPE html><html><head><style>
				body { margin:0; font:10px/20px sans-serif }
				@supports ((-webkit-text-decoration-color: $green) or (text-decoration-color: $green)) {
					.a { display:none }
				}
				.b { display:none }
				@supports (color: red) or (color: $green) { .c { display:none } }
				@supports not (color: $green) { .d { display:none } }
				@supports (--x: $green) { .e { display:none } }
				@supports (color: #{$green}) { .f { display:none } }
				.g { display:none }
				@supports (color: red) { .h { display:none } }
				@supports (width: calc(1px + $a)) { .i { display:none } }
				.j { display:none }
				</style></head><body>
				<p class="a">A</p><p class="b">B</p><p class="c">C</p><p class="d">D</p>
				<p class="e">E</p><p class="f">F</p><p class="g">G</p><p class="h">H</p>
				<p class="i">I</p><p class="j">J</p>
				</body></html>
				""", StandardCharsets.UTF_8);
		final Map<String, double[]> texts = EndTagReopenTest.texts(html.getPath(), "supports-unreadable");
		// The unmc.edu condition, Sass interpolation and calc() with a variable are false.
		for (final String visible : List.of("A", "F", "I")) {
			assertTrue(visible + " is drawn: " + texts.keySet(), texts.containsKey(visible));
		}
		// B, G and J follow false conditions. The other four are hidden by true conditions.
		for (final String hidden : List.of("B", "C", "D", "E", "G", "H", "J")) {
			assertFalse(hidden + " is hidden: " + texts.keySet(), texts.containsKey(hidden));
		}
	}

	public void testRewriteProbesOnlyLeafDeclarations() {
		final List<String> probed = new ArrayList<>();
		final String css = "@supports ((color: blue) or (content: \"(x: $green)\")) and (/* ) */ --x: blue)"
				+ " {a{b:c}} z{b:c}";
		final String rewritten = AtRulePreludeRewriter.rewrite(css, selector -> false, condition -> {
			probed.add(condition);
			return !condition.endsWith("blue");
		});
		assertEquals(List.of("color: blue", "content: \"(x: $green)\"", "/* ) */ --x: blue"), probed);
		assertEquals("@supports ((-foliojet-supports:0) or (content: \"(x: $green)\")) and (-foliojet-supports:1)"
				+ " {a{b:c}} z{b:c}", rewritten);
	}

	public void testCommentInsideSelectorFunction() {
		final List<String> tested = new ArrayList<>();
		final String css = "@supports selector(p/*,*/) {a{b:c}} @supports selector(p/*)*/) {d{e:f}}";
		AtRulePreludeRewriter.rewrite(css, selector -> {
			tested.add(selector);
			return true;
		}, condition -> true);
		// A comma or parenthesis in a comment neither makes a list nor closes the function (codex review, 2026-12-20).
		assertEquals(List.of("p/*,*/", "p/*)*/"), tested);
	}
}
