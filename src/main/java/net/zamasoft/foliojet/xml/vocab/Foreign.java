package net.zamasoft.foliojet.xml.vocab;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Namespaces for HTML5 <b>foreign content</b> ({@code <math>} and {@code <svg>}).
 *
 * <p>
 * <b>HTML normally omits {@code xmlns}.</b> HTML5 assigns the correct namespaces to these
 * two elements during parsing (as all browsers do), so authors specify nothing.
 * A path that knows only XML rules turns them into XHTML elements,
 * <b>flattening MathML into text and SVG into mere nested elements</b>.
 *
 * <p>
 * Discovered on 2026-08-05 in real-world corpus wave 11. arXiv's current HTML format
 * (ar5iv/LaTeXML) omits {@code xmlns}; {@code h_{t}} appeared as
 * "htsubscript … h_{t}", because even raw LaTeX inside {@code <annotation>}
 * flowed into the output.
 *
 * <p>
 * <b>Protection is needed in two places</b>; either alone is insufficient:
 * <ul>
 * <li>{@code HTMLParser}: <b>assign namespaces</b> to {@code <math>}/{@code <svg>}
 * without {@code xmlns} (NekoHTML does not implement foreign content).</li>
 * <li>{@code XHTMLNSFilter}: <b>do not collapse the assigned namespaces into XHTML</b>.
 * This path maps all elements with no declared prefix and identical local and qualified names
 * to XHTML, so without a guard it also affects {@code <math>}.</li>
 * </ul>
 *
 * @author MIYABE Tatsuhiko
 */
public final class Foreign {
	public static final String MATHML_URI = "http://www.w3.org/1998/Math/MathML";

	public static final String SVG_URI = "http://www.w3.org/2000/svg";

	/**
	 * SVG element names of mixed case (HTML Standard §13.2.6.5 "adjust SVG tag names"), by the name in lower case. HTML
	 * tokenizes inline SVG as HTML, so names become lower case, but the SVG DOM (Batik) knows only camelCase: a gradient
	 * left as {@code lineargradient} is none, paths with fill="url(#...)" are not drawn and the entire image disappears
	 * (found 2026-08-07 on yahoo.co.jp's AI assistant icon).
	 */
	private static final Map<String, String> SVG_TAGS = byLowerCase("altGlyph",
			"altGlyphDef", "altGlyphItem", "animateColor", "animateMotion", "animateTransform", "clipPath", "feBlend",
			"feColorMatrix", "feComponentTransfer", "feComposite", "feConvolveMatrix", "feDiffuseLighting",
			"feDisplacementMap", "feDistantLight", "feDropShadow", "feFlood", "feFuncA", "feFuncB", "feFuncG",
			"feFuncR", "feGaussianBlur", "feImage", "feMerge", "feMergeNode", "feMorphology", "feOffset",
			"fePointLight", "feSpecularLighting", "feSpotLight", "feTile", "feTurbulence", "foreignObject", "glyphRef",
			"linearGradient", "radialGradient", "textPath");

	/** SVG attribute names of mixed case ("adjust SVG attributes"), by the name in lower case. */
	private static final Map<String, String> SVG_ATTRIBUTES = byLowerCase("attributeName", "attributeType", "baseFrequency", "baseProfile", "calcMode", "clipPathUnits",
			"diffuseConstant", "edgeMode", "filterUnits", "glyphRef", "gradientTransform", "gradientUnits",
			"kernelMatrix", "kernelUnitLength", "keyPoints", "keySplines", "keyTimes", "lengthAdjust",
			"limitingConeAngle", "markerHeight", "markerUnits", "markerWidth", "maskContentUnits", "maskUnits",
			"numOctaves", "pathLength", "patternContentUnits", "patternTransform", "patternUnits", "pointsAtX",
			"pointsAtY", "pointsAtZ", "preserveAlpha", "preserveAspectRatio", "primitiveUnits", "refX", "refY",
			"repeatCount", "repeatDur", "requiredExtensions", "requiredFeatures", "specularConstant",
			"specularExponent", "spreadMethod", "startOffset", "stdDeviation", "stitchTiles", "surfaceScale",
			"systemLanguage", "tableValues", "targetX", "targetY", "textLength", "viewBox", "viewTarget",
			"xChannelSelector", "yChannelSelector", "zoomAndPan");

	private Foreign() {
		// Utility
	}

	private static Map<String, String> byLowerCase(final String... names) {
		final Map<String, String> map = new HashMap<>();
		for (final String name : names) {
			map.put(name.toLowerCase(Locale.ROOT), name);
		}
		return map;
	}

	/** The name of an SVG element given in lower case, as SVG spells it. */
	public static String svgTag(final String name) {
		return SVG_TAGS.getOrDefault(name, name);
	}

	/** The name of an SVG attribute given in lower case, as SVG spells it. */
	public static String svgAttribute(final String name) {
		return SVG_ATTRIBUTES.getOrDefault(name, name);
	}

	/** Whether this namespace must be preserved rather than collapsed into XHTML. */
	public static boolean is(String uri) {
		return MATHML_URI.equals(uri) || SVG_URI.equals(uri);
	}

	/** Whether the element name introduces foreign content. Returns {@code null} if it does not. */
	public static String uriOf(String localName) {
		if ("math".equalsIgnoreCase(localName)) {
			return MATHML_URI;
		}
		if ("svg".equalsIgnoreCase(localName)) {
			return SVG_URI;
		}
		return null;
	}
}
