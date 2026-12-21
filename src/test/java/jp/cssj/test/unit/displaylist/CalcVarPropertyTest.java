package jp.cssj.test.unit.displaylist;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import org.xml.sax.helpers.AttributesImpl;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.CSSStyleSheet;
import net.zamasoft.foliojet.css.StyleApplier;
import net.zamasoft.foliojet.css.StyleContext;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundPosition;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundSize;
import net.zamasoft.foliojet.css.impl.property.border.BorderRadius;
import net.zamasoft.foliojet.css.impl.property.box.BoxShadow;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.Transform;
import net.zamasoft.foliojet.css.impl.property.box.Translate;
import net.zamasoft.foliojet.css.impl.property.column.ColumnGap;
import net.zamasoft.foliojet.css.impl.property.flex.FlexBasisProperty;
import net.zamasoft.foliojet.css.impl.property.font.FontSize;
import net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks;
import net.zamasoft.foliojet.css.impl.property.grid.RowGap;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.token.VarSubstitution;
import net.zamasoft.foliojet.css.value.css3.BorderRadiusValue;
import net.zamasoft.foliojet.css.value.css3.TransformValue;
import net.zamasoft.foliojet.ua.impl.recorder.RecorderUserAgent;
import net.zamasoft.foliojet.xml.vocab.XHTML;

/** Compare the cascade after var() substitution with the same declaration written literally. */
public class CalcVarPropertyTest extends TestCase {
	private static final String VARS = "--m:1400px;--g:16px;--n:1;";
	private static final String TRACK = "calc((min(var(--m) + var(--g) * 2, 100%) - var(--g) * 2) / var(--n))";
	private static final String COLUMNS = "[full-start] var(--g) [padded-start] 1fr [content-start] repeat(var(--n), "
			+ TRACK + ") [content-end] 1fr [padded-end] var(--g) [full-end]";

	private static CSSStyle style(String css) {
		final RecorderUserAgent ua = new RecorderUserAgent();
		ua.getDocumentContext().setBaseURI(URI.create("file:///inline.html"));
		final AttributesImpl attributes = new AttributesImpl();
		attributes.addAttribute("", "style", "style", "CDATA", css);
		final CSSElement div = new CSSElement(XHTML.URI, "div", null, null, null, null, null, attributes, null, 0, 0);
		final CSSStyle style = CSSStyle.getCSSStyle(ua, null, div);
		final StyleApplier applier = new StyleApplier(ua, new StyleContext(new CSSStyleSheet(), null));
		applier.startStyle(style);
		applier.endStyle();
		return style;
	}

	private static String literal(String css) {
		return css.replace("var(--m)", "1400px").replace("var(--g)", "16px").replace("var(--n)", "1");
	}

	private static void tracks(String css, PrimitivePropertyInfo info) {
		final var expected = GridTemplateTracks.get(style(literal(css)), info);
		final var actual = GridTemplateTracks.get(style(VARS + css), info);
		assertFalse(css, expected.getTracks().isEmpty());
		assertEquals(css, expected.getTracks(), actual.getTracks());
		assertEquals(css, expected.getLineNames(), actual.getLineNames());
	}

	public void testTemplateTracks() {
		tracks("grid-template-columns:16px 1fr [content-start] " + TRACK + " [content-end] 1fr 16px",
				GridTemplateTracks.COLUMNS);
		tracks("grid-template-rows:auto calc((min(var(--m) + 32px, 100%) - 32px) / 1)", GridTemplateTracks.ROWS);
		tracks("grid-template-columns:" + COLUMNS, GridTemplateTracks.COLUMNS);
		tracks("grid-template-columns:calc(min(var(--m), 100%) - 32px)", GridTemplateTracks.COLUMNS);
		tracks("grid-template-columns:repeat(var(--n), calc((min(1432px, 100%) - 32px) / 1))",
				GridTemplateTracks.COLUMNS);
	}

	public void testGridShorthands() {
		tracks("grid-template:20px / " + COLUMNS, GridTemplateTracks.COLUMNS);
		tracks("grid:" + TRACK + " / 1fr", GridTemplateTracks.ROWS);
		tracks("grid:20px / auto-flow " + TRACK, GridTemplateTracks.AUTO_COLUMNS);
		tracks("grid:auto-flow " + TRACK + " / 1fr", GridTemplateTracks.AUTO_ROWS);
	}

	public void testImplicitTracks() {
		tracks("grid-auto-columns:10px " + TRACK, GridTemplateTracks.AUTO_COLUMNS);
		tracks("grid-auto-rows:" + TRACK + " auto", GridTemplateTracks.AUTO_ROWS);
	}

	public void testTrackFunctions() {
		tracks("grid-template-columns:repeat(2, minmax(" + TRACK + ", 1fr))", GridTemplateTracks.COLUMNS);
		tracks("grid-template-rows:minmax(0," + TRACK + ")", GridTemplateTracks.ROWS);
		tracks("grid-template-columns:fit-content(" + TRACK + ") 1fr", GridTemplateTracks.COLUMNS);
		// Grid approximates fit-content() as auto, so also check its argument before parsing.
		compareTokens("fit-content(" + TRACK + ") 1fr");
		tracks("grid-template-columns:calc(calc(min(var(--m) + 32px, 100%) - 32px) / var(--n))",
				GridTemplateTracks.COLUMNS);
		tracks("grid-template-columns:calc((max(var(--g) + 2px, 50%) - 1px) / (var(--n) + 1))",
				GridTemplateTracks.COLUMNS);
		tracks("grid-template-columns:calc((clamp(0px, var(--m) + 1px, 100%) - 1px) * 2)",
				GridTemplateTracks.COLUMNS);
	}

	public void testContentGrid() throws Exception {
		final Path input = Files.createDirectories(Path.of("local/calc-var-in")).resolve("content-grid.html");
		Files.writeString(input, "<!doctype html><style>@page{size:400pt 300pt;margin:0}body{margin:0}section{"
				+ VARS + "display:grid;grid-template-columns:" + COLUMNS + "}.c{grid-column:content;background:#ccc}"
				+ "</style><section><div class=c>" + "long text ".repeat(30) + "</div></section>");
		final var pages = DisplayListPages.of(input.toString(), "calc-var-content-grid");
		final var frame = Pattern.compile("x=([-0-9.]+) y=[-0-9.]+ AbsoluteRectFrame\\[w=([0-9.]+)")
				.matcher(pages.getFirst());
		assertTrue(frame.find());
		assertEquals(12, Double.parseDouble(frame.group(1)), 0.01);
		assertEquals(376, Double.parseDouble(frame.group(2)), 0.01);
	}

	private static void compare(String css, PrimitivePropertyInfo... infos) {
		final CSSStyle expected = style(literal(css));
		final CSSStyle actual = style(VARS + css);
		for (final var info : infos) {
			assertTrue(css, expected.isDeclared(info));
			assertTrue(css, actual.isDeclared(info));
			final var value = expected.get(info);
			if (value instanceof TransformValue transform) {
				assertEquals(css, transform.getTransform(), ((TransformValue) actual.get(info)).getTransform());
			} else {
				assertEquals(css, value.toString(), actual.get(info).toString());
			}
		}
	}

	public void testListsAndShorthands() {
		for (String math : List.of("min(var(--g) + 8px, 40px)", "max(var(--g) * 2, 10px)",
				"clamp(1px, var(--g) + 4px, 30px)")) {
			final String size = "calc((" + math + " - 2px) / var(--n))";
			compare("margin:1px " + size, Margin.TOP, Margin.LEFT);
			compare("padding:" + size + " 3px", Padding.TOP, Padding.RIGHT);
			compare("inset:1px 2px " + size, Inset.BOTTOM, Inset.LEFT);
			compare("gap:4px " + size, RowGap.INFO, ColumnGap.INFO);
			compare("grid-gap:" + size + " 4px", RowGap.INFO, ColumnGap.INFO);
			compare("background-position:" + size + " 3px", BackgroundPosition.INFO_X, BackgroundPosition.INFO_Y);
			compare("background-size:10px " + size, BackgroundSize.INFO_WIDTH, BackgroundSize.INFO_HEIGHT);
			compare("transform:translate(" + size + ", 2px) scale(2)", Transform.INFO);
			compare("translate:1px " + size, Translate.INFO);
			compare("font:italic " + size + "/1.5 serif", FontSize.INFO);
			compare("flex:1 0 " + size, FlexBasisProperty.INFO);
			compare("flex-basis:" + size, FlexBasisProperty.INFO);
		}
	}

	private static void compareTokens(String value) {
		final CSSStyle style = style(VARS + "--expected:" + literal(value) + ";--actual:" + value);
		assertNotNull(value, style.getCustomProperty("--expected"));
		assertNotNull(value, style.getCustomProperty("--actual"));
		assertEquals(value, style.getCustomProperty("--expected"),
				VarSubstitution.substitute(style.getCustomProperty("--actual"), style));
	}

	public void testRadiusAndShadow() {
		// These parsers also reject literal calculations. Check the input tokens as well as the computed defaults.
		final String size = "calc((min(var(--g) + 8px, 40px) - 2px) / var(--n))";
		final String radii = size + " 3px / 4px";
		final String shadows = "1px " + size + " 3px red, 2px 3px blue";
		compareTokens(radii);
		compareTokens(shadows);
		final String css = "border-radius:" + radii + ";box-shadow:" + shadows;
		final CSSStyle expected = style(literal(css));
		final CSSStyle actual = style(VARS + css);
		final var radius = (BorderRadiusValue) expected.get(BorderRadius.TOP_LEFT);
		final var resolved = (BorderRadiusValue) actual.get(BorderRadius.TOP_LEFT);
		assertEquals(radius.hr.toString(), resolved.hr.toString());
		assertEquals(radius.vr.toString(), resolved.vr.toString());
		assertEquals(Arrays.toString(BoxShadow.get(expected)), Arrays.toString(BoxShadow.get(actual)));
	}
}
