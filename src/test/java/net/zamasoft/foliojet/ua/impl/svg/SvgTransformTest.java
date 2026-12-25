package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.geom.AffineTransform;
import java.io.StringReader;
import java.util.Arrays;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.xml.sax.InputSource;

import junit.framework.TestCase;

/**
 * The CSS transform of an SVG element as the attribute that Batik reads (2026-12-25), and what is left alone because it
 * cannot be read here. The figures follow from CSS Transforms 1; the drawn results are in the table of ChromeCasesTest.
 */
public class SvgTransformTest extends TestCase {
	private static Element rect(final String svg) throws Exception {
		final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		return (Element) factory.newDocumentBuilder()
				.parse(new InputSource(new StringReader(
						"<svg xmlns='http://www.w3.org/2000/svg' " + svg + "><g><rect/></g></svg>")))
				.getElementsByTagName("rect").item(0);
	}

	private static void check(final AffineTransform expected, final String transform, final String origin,
			final String box, final String svg) throws Exception {
		final String value = SvgTransform.attribute(rect(svg), transform, origin, box);
		assertNotNull(transform, value);
		assertTrue(value, value.matches("matrix\\(.*\\)"));
		final double[] actual = Arrays.stream(value.substring(7, value.length() - 1).split(" "))
				.mapToDouble(Double::parseDouble).toArray(), a = new double[6];
		expected.getMatrix(a);
		for (int i = 0; i < 6; ++i) {
			assertEquals(transform + " " + origin + ": " + value, a[i], actual[i], 1e-6);
		}
	}

	private static void check(final AffineTransform expected, final String transform) throws Exception {
		check(expected, transform, null, null, "viewBox='0 0 400 200'");
	}

	private static AffineTransform translate(final double x, final double y) {
		return AffineTransform.getTranslateInstance(x, y);
	}

	public void testFunctions() throws Exception {
		check(translate(10, 0), "translate(10px)");
		check(translate(10, -20), " translate( 10px , -20px ) ");
		check(translate(10, 5), "translate3d(10px,5px,0)");
		check(translate(10, 0), "translateX(10px)");
		check(translate(0, 10), "translateY(10px)");
		check(translate(0, 0), "translate(0,0)");
		check(AffineTransform.getScaleInstance(2, 2), "scale(2)");
		check(AffineTransform.getScaleInstance(2, .5), "scale(2,.5)");
		check(AffineTransform.getScaleInstance(2, 1), "scaleX(2)");
		check(AffineTransform.getScaleInstance(1, 2), "scaleY(2)");
		for (final String angle : new String[] { "90deg", ".25turn", "100grad", "1.5707963267948966rad" }) {
			check(AffineTransform.getRotateInstance(Math.PI / 2), "rotate(" + angle + ")");
		}
		check(new AffineTransform(), "rotate(0)");
		check(new AffineTransform(1, 0, 1, 1, 0, 0), "skew(45deg)");
		check(new AffineTransform(1, 1, 1, 1, 0, 0), "skew(45deg,45deg)");
		check(new AffineTransform(1, 0, 1, 1, 0, 0), "skewX(45deg)");
		check(new AffineTransform(1, 1, 0, 1, 0, 0), "skewY(45deg)");
		check(new AffineTransform(1, 2, 3, 4, 5, 6), "matrix(1,2,3,4,5,6)");
		final AffineTransform both = translate(10, 0);
		both.scale(2, 2);
		check(both, "translate(10px) scale(2)");
		assertEquals("", SvgTransform.attribute(rect(""), " none ", null, null));
	}

	/** Percentages are of the viewBox, or of the size of an svg without one, in its user units. */
	public void testPercentages() throws Exception {
		check(translate(40, 40), "translate(10%,20%)");
		check(translate(0, 100), "translateY(50%)");
		check(translate(30, 10), "translate(10%,10%)", null, null, "width='300' height='100px'");
		check(translate(0, 0), "translate(10%,10%)", null, null, "width='100%'");
		check(translate(0, 0), "translate(10%,10%)", null, null, "viewBox='0 0 40'");
	}

	public void testOrigin() throws Exception {
		final String[][] origins = { { "20px 30px", "20", "30" }, { "0 0", "0", "0" }, { "50% 25%", "200", "50" },
				{ "center", "200", "100" }, { "left", "0", "100" }, { "right", "400", "100" }, { "top", "200", "0" },
				{ "bottom", "200", "200" }, { "10px", "10", "100" }, { "bottom right", "400", "200" },
				{ "10px bottom", "10", "200" }, { "center left", "0", "100" }, { " Right  TOP ", "400", "0" } };
		for (final String[] origin : origins) {
			final double x = Double.parseDouble(origin[1]), y = Double.parseDouble(origin[2]);
			for (final String box : new String[] { null, "view-box" }) {
				check(new AffineTransform(2, 0, 0, 2, -x, -y), "scale(2)", origin[0], box, "viewBox='0 0 400 200'");
			}
		}
		check(translate(5, 0), "translate(5px)", "20px 30px", null, "");
	}

	/** Of the element's own box only a translation by lengths is read. */
	public void testOwnBox() throws Exception {
		check(translate(5, 6), "translate(5px,6px)", "center", "fill-box", "");
		check(translate(5, 6), "translate(5px,6px)", null, "stroke-box", "");
		assertNull(SvgTransform.attribute(rect(""), "scale(2)", null, "fill-box"));
		assertNull(SvgTransform.attribute(rect(""), "rotate(10deg)", "0 0", "fill-box"));
		assertNull(SvgTransform.attribute(rect("viewBox='0 0 400 200'"), "translate(50%)", null, "fill-box"));
	}

	public void testLeftAlone() throws Exception {
		for (final String transform : new String[] { "", "x", "translate(1em)", "translate(calc(1px + 2px))",
				"rotate(5)", "scale(2px)", "matrix(1,0,0,1,0)", "matrix(1,0,0,1,0,0,0)", "nope(1)",
				"translate(1px) x scale(2)", "translate(1px) x", "translate(1px), scale(2)", "translate(1px) scale(x)" }) {
			assertNull(transform, SvgTransform.attribute(rect(""), transform, null, null));
		}
		for (final String origin : new String[] { "foo", "1em 0", "0 1em", "left foo" }) {
			assertNull(origin, SvgTransform.attribute(rect(""), "scale(2)", origin, null));
		}
	}

	public void testElements() {
		assertTrue(SvgTransform.applies("rect"));
		assertFalse(SvgTransform.applies("linearGradient"));
	}
}
