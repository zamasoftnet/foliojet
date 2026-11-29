package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * The rules of a {@code @layer} block after a {@code @container}, {@code @position-try} or {@code @page} in it apply
 * (2026-11-29, NestedAtRuleHoister): ph-css lost them. Primer React (GitHub) keeps its whole stylesheet in
 * {@code @layer primer-react}, and the repository page printed its breadcrumbs as a numbered list. The container
 * query's rules stay in the layer: an unlayered declaration still wins over them.
 */
public class LayerAtRuleInConversionTest extends TestCase {
	public void testRulesAfterForeignAtRulesInALayer() throws Exception {
		final File dir = new File("local/layer-at-rule-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ ".kept { display: block }"
				+ "@layer p {"
				+ " .gone, .kept, .query { display: none }"
				+ " @container (min-width: 1px) { .query { display: block } .kept { display: none } }"
				+ " @position-try --t { top: 0 }"
				+ " @page { margin: 1cm }"
				+ " .after { display: none }"
				+ "}"
				+ ".box { container-type: inline-size }"
				+ "</style></head><body><p>START</p><p class='gone'>GONE</p><p class='after'>AFTER</p>"
				+ "<div class='box'><p class='query'>QUERY</p><p class='kept'>KEPT</p></div></body></html>",
				StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "layer-at-rule"));
		assertFalse(all, all.contains("\"GONE\""));
		// after the @container, @position-try and @page: still read
		assertFalse(all, all.contains("\"AFTER\""));
		// the container query applies, in the layer
		assertTrue(all, all.contains("\"QUERY\""));
		// the unlayered rule wins over the layered one in the query
		assertTrue(all, all.contains("\"KEPT\""));
	}
}
