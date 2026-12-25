package jp.cssj.test.unit.container_queries;

import java.net.URI;
import java.util.List;

import com.helger.css.reader.CSSReaderDeclarationList;
import com.helger.css.reader.CSSReaderSettings;

import jp.cssj.test.unit.displaylist.IsolationStackingTest;
import junit.framework.TestCase;
import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.part.NullImage;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundPosition;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundSize;
import net.zamasoft.foliojet.css.impl.property.box.Height;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.MaskSize;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.Transform;
import net.zamasoft.foliojet.css.impl.property.box.Translate;
import net.zamasoft.foliojet.css.impl.property.box.Width;
import net.zamasoft.foliojet.css.impl.property.column.ColumnGap;
import net.zamasoft.foliojet.css.impl.property.font.FontSize;
import net.zamasoft.foliojet.css.impl.property.font.LineHeight;
import net.zamasoft.foliojet.css.impl.property.grid.RowGap;
import net.zamasoft.foliojet.css.property.ElementPropertySet;
import net.zamasoft.foliojet.css.token.Tokens;
import net.zamasoft.foliojet.css.token.Unit;
import net.zamasoft.foliojet.css.util.BoxValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.ua.impl.recorder.RecorderUserAgent;

/** Parse real declarations and resolve them against an explicit query container and an 800 by 600px page area. */
public class ContainerLengthTest extends TestCase {
	private static final double PT_PER_PX = 72.0 / 96;
	private static final double EPS = 1e-6;
	private final RecorderUserAgent ua = new RecorderUserAgent();

	@Override
	protected void setUp() {
		this.ua.setProperty("output.resolution", "96");
		this.ua.setProperty("output.page-width", "840px");
		this.ua.setProperty("output.page-height", "640px");
		this.ua.setProperty("output.page-margins", "20px");
	}

	private CSSStyle style(CSSStyle parent, String css) {
		final CSSElement element = new CSSElement(null, "div", null, null, null, null, null, null, null, 0, 0);
		final CSSStyle style = CSSStyle.getCSSStyle(this.ua, parent, element);
		final var declarations = CSSReaderDeclarationList.readFromString(css,
				new CSSReaderSettings().setBrowserCompliantMode(true));
		assertNotNull(css, declarations);
		assertEquals(css, css.split(";").length, declarations.getAllDeclarations().size());
		for (final var declaration : declarations.getAllDeclarations()) {
			final var property = ElementPropertySet.getInstance().parseDeclaration(declaration.getProperty(),
					Tokens.fromExpression(declaration.getExpression()), this.ua, URI.create("file:///test.html"), false);
			assertNotNull(css, property);
			property.applyProperty(style);
		}
		return style;
	}

	private CSSStyle container(CSSStyle parent, double widthPx, String size) {
		final CSSStyle style = style(parent, "container-type:inline-size; font-size:" + size);
		style.getCSSElement().setQueryContainer(new CSSElement.QueryContainer(new String[0],
				widthPx * PT_PER_PX, (Double.isNaN(widthPx) ? 250 : widthPx) * PT_PER_PX, 12, 12));
		return style;
	}

	private static void assertPx(double expected, Value value) {
		assertTrue(String.valueOf(value), value instanceof AbsoluteLengthValue);
		assertEquals(expected, ((AbsoluteLengthValue) value).getLength(Unit.PX), EPS);
	}

	/** A positioned card like the illustration on adaptivesecurity.com (real-site round 81). */
	public void testPositionedCard() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body style='margin:0'>"
				+ "<div style='position:relative;container-type:inline-size;width:400px;height:200px'>"
				+ "<div style='position:absolute;left:calc(50% - 5cqw);top:calc(50% - 5cqw);"
				+ "width:calc(50% - 5cqw);font-size:10cqw;line-height:1;height:1em;background:red'>"
				+ "CARD</div></div></body></html>");
		// (180px, 80px), width 180px and 1em = 40px, expressed in points in the display list.
		assertTrue(page, page.contains("x=135.00 y=60.00 AbsoluteRectFrame[w=135.00 h=30.00]"));
		assertTrue(page, page.contains("Text[\"CARD\""));
	}

	public void testFontSizeUsesParentContainer() {
		final CSSStyle parent = container(null, 400, "16px");
		final CSSStyle child = style(parent, "font-size:10cqw");
		assertPx(40, child.get(FontSize.INFO));

		final CSSStyle card = style(container(null, 680, "16px"),
				"font-size:1.789369cqw; left:calc(50% + 0.003604cqw)");
		assertPx(1.789369 * 6.8, card.get(FontSize.INFO));
		final var left = BoxValueUtils.toLength(card.get(Inset.LEFT));
		assertEquals((340 + 0.003604 * 6.8) * PT_PER_PX, LayoutUtils.computeLength(left, 680 * PT_PER_PX), EPS);
	}

	public void testContainerSkipsItselfAndPassesOnAbsoluteSize() {
		final CSSStyle outer = container(null, 400, "16px");
		final CSSStyle inner = container(outer, 120, "10cqw");
		final CSSStyle inherited = style(inner, "width:10cqi");
		assertPx(40, inherited.get(FontSize.INFO));
		assertPx(40, inner.get(FontSize.INFO));
		assertPx(12, inherited.get(Width.INFO));
		assertPx(12, style(inner, "font-size:10cqw").get(FontSize.INFO));
	}

	public void testRootAndMissingContainerUsePageArea() {
		final CSSStyle root = style(null, "font-size:3cqw");
		assertPx(24, root.get(FontSize.INFO));
		// The root uses the initial medium (12pt = 16px) for em and the page area for cqw.
		assertPx(32, style(null, "font-size:calc(1em + 2cqw)").get(FontSize.INFO));
		final CSSStyle child = style(root, "font-size:calc(5cqw + 1em); width:10cqi");
		assertPx(64, child.get(FontSize.INFO));
		assertPx(80, child.get(Width.INFO));
	}

	/**
	 * The units of a container of unknown size are of the space around it as far as its styles tell (2026-12-25), not of
	 * the outer container.
	 */
	public void testUnknownEstimateDoesNotSkipToOuterContainer() {
		final CSSStyle outer = container(null, 400, "16px");
		final CSSStyle unknown = container(outer, Double.NaN, "16px");
		final CSSStyle child = style(unknown, "width:10cqw; height:calc(10cqi + 1px)");
		assertPx(25, child.get(Width.INFO));
		assertPx(26, child.get(Height.INFO));
	}

	public void testBlockAxisAndExtrema() {
		for (double width : new double[] { 400, 900 }) {
			final CSSStyle child = style(container(null, width, "16px"),
					"width:10cqh; height:10cqb; margin:10cqmin; padding:10cqmax; left:calc(1cqmax - 1cqmin)");
			assertPx(60, child.get(Width.INFO));
			assertPx(60, child.get(Height.INFO));
			assertPx(Math.min(width, 600) / 10, child.get(Margin.TOP));
			assertPx(Math.max(width, 600) / 10, child.get(Padding.TOP));
			assertPx(Math.abs(width - 600) / 100, child.get(Inset.LEFT));
		}
	}

	public void testPercentageAndContainerUseDifferentBases() {
		final CSSStyle parent = container(null, 400, "16px");
		final CSSStyle child = style(parent, "left:calc(50% - 5cqw); width:calc(50% - 5cqw)");
		for (Value value : List.of(child.get(Inset.LEFT), child.get(Width.INFO))) {
			// 50% of the containing block minus 5% of the query container.
			final double used = LayoutUtils.computeLength(BoxValueUtils.toLength(value), 300 * PT_PER_PX);
			assertEquals(130 * PT_PER_PX, used, EPS);
		}
	}

	public void testFontMathAndLineHeight() {
		final CSSStyle parent = container(null, 400, "20px");
		final CSSStyle child = style(parent, "font-size:clamp(10px, calc(1em + 5cqw), 50px);"
				+ "line-height:calc(100% + 1cqb); width:min(10cqi, 45px); height:max(5cqh, 25px)");
		assertPx(40, child.get(FontSize.INFO));
		assertPx(46, child.get(LineHeight.INFO));
		assertPx(40, child.get(Width.INFO));
		assertPx(30, child.get(Height.INFO));
	}

	public void testFontComparisonsUseParentAndContainer() {
		final CSSStyle parent = container(null, 400, "16px");
		assertPx(16, style(parent, "font-size:min(100%, 10cqi)").get(FontSize.INFO));
		assertPx(40, style(parent, "font-size:max(100%, 10cqi)").get(FontSize.INFO));
		assertPx(24, style(parent, "font-size:min(calc(50% + 1em), 10cqi)").get(FontSize.INFO));
		assertPx(32, style(parent, "font-size:clamp(1em, 10cqi, 200%)").get(FontSize.INFO));
		assertPx(8, style(container(null, 80, "16px"), "font-size:min(100%, 10cqi)").get(FontSize.INFO));
	}

	public void testComparisonEstimatesOnlyLayoutPercentage() {
		final CSSStyle parent = container(null, 400, "16px");
		// 8% of the page is 64px. The container contributes 40px, not 80px.
		final CSSStyle child = style(parent, "width:min(8%, 10cqi); height:max(8%, 10cqi);"
				+ "transform:translateX(min(50%, 10cqi)) translateY(max(8%, 10cqi))");
		assertPx(40, child.get(Width.INFO));
		// When the percentage wins, it still uses the real box at layout time.
		assertEquals(24 * PT_PER_PX, LayoutUtils.computeLength(BoxValueUtils.toLength(child.get(Height.INFO)),
				300 * PT_PER_PX), EPS);
		assertEquals(40 * PT_PER_PX, Transform.get(child).getTranslateX(), EPS);
		assertEquals(0, Transform.getTxRatio(child), EPS);
		assertEquals(0.08, Transform.getTyRatio(child), EPS);
		assertEquals(0, Transform.get(child).getTranslateY(), EPS);
	}

	public void testSpacingAndTranslation() {
		final CSSStyle child = style(container(null, 400, "16px"),
				"inset:calc(2cqw + 1px); margin:calc(1cqi + 1px); padding:calc(1cqb + 2px);"
				+ "gap:calc(1cqw + 1px) calc(1cqh + 1px); transform:translate(calc(50% - 5cqw), 2cqi);"
				+ "translate:calc(2cqw + 2px)");
		assertPx(9, child.get(Inset.TOP));
		assertPx(5, child.get(Margin.LEFT));
		assertPx(8, child.get(Padding.RIGHT));
		assertPx(5, child.get(RowGap.INFO));
		assertPx(7, child.get(ColumnGap.INFO));
		assertEquals(0.5, Transform.getTxRatio(child), EPS);
		assertEquals(-20 * PT_PER_PX, Transform.get(child).getTranslateX(), EPS);
		assertEquals(8 * PT_PER_PX, Transform.get(child).getTranslateY(), EPS);
		assertEquals(10 * PT_PER_PX, Translate.get(child).getTransform().getTranslateX(), EPS);
	}

	public void testInvalidBackgroundComponents() {
		final NullImage image = new NullImage("");
		for (String value : List.of("attr(data-size cqi)", "var(--missing, attr(data-size cqi))")) {
			for (String suffix : List.of("", ", 20px")) {
				final CSSStyle child = style(null, "background-size:" + value + suffix);
				final Dimension first = BackgroundSize.get(child, image, 0);
				assertEquals(image.getWidth(), first.getWidth(), EPS);
				assertEquals(image.getHeight(), first.getHeight(), EPS);
				if (!suffix.isEmpty()) {
					assertEquals(20 * PT_PER_PX, BackgroundSize.get(child, image, 1).getWidth(), EPS);
				}
			}
		}
		for (String bad : List.of("var(--missing)", "var(--missing, red)", "var(--missing), 20px",
				"var(--missing, attr(data-x cqi))")) {
			final CSSStyle child = style(null, "background-size:" + bad + ";background-position:" + bad);
			assertEquals(image.getWidth(), BackgroundSize.get(child, image).getWidth(), EPS);
			assertEquals(0, BackgroundPosition.get(child).getX(), EPS);
			assertEquals(0, BackgroundPosition.get(child).getY(), EPS);
		}
	}

	public void testMaskAndBackgroundSizes() {
		final CSSStyle parent = container(null, 400, "16px");
		final String size = "calc(50% - 5cqw) calc(25% + 1cqh)";
		for (String name : List.of("mask-size", "-webkit-mask-size")) {
			final CSSStyle child = style(parent, name + ":" + size);
			assertSize(MaskSize.get(child, new NullImage("")));
		}
		final CSSStyle child = style(parent, "background-size:" + size
				+ "; background-position:right 2cqw bottom calc(1cqh + 1px)");
		assertSize(BackgroundSize.getWithoutIntrinsic(child, 0));
		assertEquals(-8 * PT_PER_PX, BackgroundPosition.get(child).getX(), EPS);
		assertEquals(-7 * PT_PER_PX, BackgroundPosition.get(child).getY(), EPS);
		final CSSStyle shorthand = style(parent, "background:0 0 / " + size + " no-repeat");
		assertSize(BackgroundSize.get(shorthand, new NullImage("")));
	}

	private static void assertSize(Dimension size) {
		assertEquals(130 * PT_PER_PX, LayoutUtils.computeDimensionWidth(size, 300 * PT_PER_PX), EPS);
		assertEquals(56 * PT_PER_PX, LayoutUtils.computeDimensionHeight(size, 200 * PT_PER_PX), EPS);
	}
}
