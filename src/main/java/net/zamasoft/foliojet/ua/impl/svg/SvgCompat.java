package net.zamasoft.foliojet.ua.impl.svg;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Rewrites, before the graphics tree is built, what SVG 2 and CSS Color 3/4 allow and Batik 1.19 (SVG 1.1) refuses
 * (2026-11-26, 9,903 local SVG files drawn by COPPER 4 and Chrome; copperpdf4 docs/history/2026-11-25-realweb-test.md
 * section 8):
 * <ul>
 * <li>{@code href} without {@code xlink:} becomes {@code xlink:href}: Batik reads only the latter and failed the whole
 * SVG at a {@code <use href>}, {@code <image href>} or a gradient's {@code href}. As in SVG 2, {@code href} wins when
 * both are written (an empty one is left alone: Batik would fail the whole SVG on it).</li>
 * <li>A colour Batik does not read in {@code fill}, {@code stroke}, {@code stop-color}, {@code flood-color},
 * {@code lighting-color} and {@code color} ({@code transparent}, {@code rgba()}, {@code hsl()}, {@code hsla()},
 * {@code hwb()}, {@code rgb(r g b / a)}, {@code #RRGGBBAA}, {@code #RGBA}, {@code color()} of an RGB space taken as
 * sRGB, and {@code light-dark()}'s light colour, as on paper) becomes {@code rgb(r,g,b)} and its alpha goes to the
 * matching {@code *-opacity}, multiplied with the opacity the element has or inherits; {@code transparent} paint
 * becomes {@code none}. Batik painted such a value black (Graphviz draws its background polygon with
 * {@code stroke="transparent"}: a black frame round every graph), and one such value in a {@code <style>} made it
 * drop the whole sheet. Attributes, {@code style} attributes and {@code <style>} elements are rewritten; a value
 * Batik already reads is left as written.</li>
 * <li>{@code var()} in attributes and {@code style} attributes is replaced with the custom properties' values
 * ({@link SvgVariables}, 2026-12-05).</li>
 * <li>CSS Writing Modes 3's {@code writing-mode} values ({@code vertical-rl} and so on) become SVG 1.1's
 * ({@code tb-rl}), and {@code text-orientation} becomes {@code glyph-orientation-vertical}: Batik dropped a whole
 * {@code <style>} for {@code vertical-rl} (2026-11-26).</li>
 * <li>A {@code display} value Batik refuses ({@code inline-block}, {@code flex}...) becomes {@code inline}
 * ({@link #svg11Display}, 2026-11-28).</li>
 * <li>A {@code version} on the root other than 1.0, 1.1 and 1.2 is taken off, so that it is drawn as SVG 1.1
 * (2026-11-28, see {@link SvgDocumentFactory}).</li>
 * <li>A reference within the document to an element it does not have (or not of the kind the property takes), or a
 * reference outside the document (2026-12-15), is drawn as Chrome draws it, see {@link #danglingReference}: in an
 * attribute, a {@code style} attribute and a {@code <style>} element (2026-12-19); a {@code <use>} of such an element
 * goes (2026-11-28).</li>
 * </ul>
 * Approximations: the opacity is inherited where the colour is, so a descendant that sets its own colour by attribute
 * or {@code style} gets the opacity it had before back (one set by a style sheet rule does not); {@code color} has no
 * opacity property, so its alpha is dropped ({@code color: transparent} too, to keep the sheet). Running it twice
 * changes nothing more (a document can be built again, running elements).
 */
public final class SvgCompat {
	private static final String XLINK_NS = "http://www.w3.org/1999/xlink";

	private static final String[] COLOR_PROPERTIES = { "fill", "stroke", "stop-color", "flood-color",
			"lighting-color", "color" };

	private static final String SVG_NS = "http://www.w3.org/2000/svg";

	private static final java.util.Set<String> PAINT_SERVERS = java.util.Set.of("linearGradient", "radialGradient",
			"pattern");

	/** The properties that refer to an element, and the kinds of element each takes. */
	private static final Map<String, java.util.Set<String>> REFERENCES = Map.of("fill", PAINT_SERVERS, "stroke",
			PAINT_SERVERS, "clip-path", java.util.Set.of("clipPath"), "mask", java.util.Set.of("mask"), "filter",
			java.util.Set.of("filter"), "marker-start", java.util.Set.of("marker"), "marker-mid",
			java.util.Set.of("marker"), "marker-end", java.util.Set.of("marker"), "marker", java.util.Set.of("marker"));

	/** {@code url(#id)} and what follows it (a paint's fallback). */
	private static final Pattern LOCAL_URL = Pattern.compile("\\s*url\\(\\s*(['\"]?)#([^'\")\\s]+)\\1\\s*\\)\\s*(.*)",
			Pattern.DOTALL);

	/** {@code url(…)} of any target and what follows it. */
	private static final Pattern ANY_URL = Pattern.compile("\\s*url\\(\\s*(['\"]?)[^'\")]*\\1\\s*\\)\\s*(.*)",
			Pattern.DOTALL);

	/**
	 * A reference to an element the document does not have, or not of the kind the property takes, as Chrome draws it
	 * (2026-11-28: 30 of the local SVG files, among them the icons of a WordPress plugin exported with their patterns
	 * left out; Batik failed the whole SVG): a paint is its fallback, or none; a clip path, mask, filter or marker is
	 * as if not given (null: the declaration goes). The value as written, the same instance, otherwise. A reference
	 * outside the document is one too (2026-12-15, round 62, cmpsport.com: a build tool had rewritten the logo's
	 * {@code mask="url(#b)"} to {@code url(../../frontend/…/css/#b)}; Chrome draws it unmasked, Batik failed the logo).
	 */
	static String danglingReference(final Document doc, final String property, final String value) {
		final java.util.Set<String> kinds = REFERENCES.get(property);
		if (kinds == null || value == null) {
			return value;
		}
		final String fallback;
		final Matcher m = LOCAL_URL.matcher(value);
		if (m.matches()) {
			final Element target = doc.getElementById(m.group(2));
			if (target != null && SVG_NS.equals(target.getNamespaceURI()) && kinds.contains(localName(target))) {
				return value;
			}
			fallback = m.group(3).trim();
		} else {
			final Matcher any = ANY_URL.matcher(value);
			if (!any.matches()) {
				return value;
			}
			fallback = any.group(2).trim();
		}
		if (kinds != PAINT_SERVERS) {
			return null;
		}
		return fallback.isEmpty() ? "none" : fallback;
	}

	/** The keywords Batik takes for an attribute of a filter primitive, the first one its default. */
	private static final Map<String, List<String>> FILTER_ENUMS = Map.of(
			"feBlend mode", List.of("normal", "multiply", "screen", "darken", "lighten"),
			"feColorMatrix type", List.of("matrix", "saturate", "hueRotate", "luminanceToAlpha"),
			"feComposite operator", List.of("over", "in", "out", "atop", "xor", "arithmetic"),
			"feMorphology operator", List.of("erode", "dilate"),
			"feTurbulence type", List.of("turbulence", "fractalNoise"),
			"feTurbulence stitchTiles", List.of("noStitch", "stitch"),
			"feDisplacementMap xChannelSelector", List.of("A", "R", "G", "B"),
			"feDisplacementMap yChannelSelector", List.of("A", "R", "G", "B"));

	/** The number attributes of the filter primitives, those that take two numbers and no negative one marked with 2. */
	private static final Map<String, List<String>> FILTER_NUMBERS = Map.of(
			"feGaussianBlur", List.of("stdDeviation2"), "feDropShadow", List.of("dx", "dy", "stdDeviation2"),
			"feOffset", List.of("dx", "dy"), "feMorphology", List.of("radius2"),
			"feComposite", List.of("k1", "k2", "k3", "k4"), "feDisplacementMap", List.of("scale"),
			"feTurbulence", List.of("baseFrequency2", "numOctaves", "seed"));

	/**
	 * Drops the values of filter primitives that Batik cannot read, which leaves their defaults, as an unreadable
	 * attribute does in Chrome (2026-12-25, measured round 120 of COPPER 4: the shadow in the logo of VS Code, exported
	 * by Figma with {@code <feBlend mode="overlay">}, which is only drawn on nothing). Batik failed the whole SVG, so a
	 * picture was lost to the shadow under it. The blend modes of Compositing 1 it does not have become {@code normal},
	 * {@code operator="lighter"} the sum it is, and {@code <feDropShadow>} the primitives it is short for.
	 */
	private static void fixFilterPrimitives(final Element filter) {
		final List<Element> primitives = new ArrayList<>();
		for (Node child = filter.getFirstChild(); child != null; child = child.getNextSibling()) {
			if (child instanceof Element primitive && SVG_NS.equals(primitive.getNamespaceURI())) {
				primitives.add(primitive);
			}
		}
		Element previous = null;
		for (int i = 0; i < primitives.size(); ++i) {
			Element primitive = primitives.get(i);
			final String name = localName(primitive);
			if ("feComposite".equals(name) && "lighter".equals(primitive.getAttributeNS(null, "operator").trim())) {
				primitive.setAttributeNS(null, "operator", "arithmetic");
				primitive.setAttributeNS(null, "k1", "0");
				primitive.setAttributeNS(null, "k2", "1");
				primitive.setAttributeNS(null, "k3", "1");
				primitive.setAttributeNS(null, "k4", "0");
			}
			for (final Map.Entry<String, List<String>> e : FILTER_ENUMS.entrySet()) {
				final String[] key = e.getKey().split(" ");
				if (key[0].equals(name) && !e.getValue().contains(primitive.getAttributeNS(null, key[1]).trim())) {
					primitive.removeAttributeNS(null, key[1]);
				}
			}
			for (final String attr : FILTER_NUMBERS.getOrDefault(name, List.of())) {
				final boolean two = attr.endsWith("2") && attr.length() > 2;
				keepNumbers(primitive, two ? attr.substring(0, attr.length() - 1) : attr, 1, two ? 2 : 1, !two);
			}
			if ("feColorMatrix".equals(name)) {
				final String type = primitive.getAttributeNS(null, "type").trim();
				final int count = switch (type) {
				case "saturate", "hueRotate" -> 1;
				case "luminanceToAlpha" -> 0;
				default -> 20;
				};
				if (count > 0) {
					keepNumbers(primitive, "values", count, count, true);
				}
				if (count == 1 && !primitive.hasAttributeNS(null, "values")) {
					// The defaults, which Batik wants written
					primitive.setAttributeNS(null, "values", type.equals("saturate") ? "1" : "0");
				}
			} else if ("feDropShadow".equals(name)) {
				primitive = expandDropShadow(filter, primitive, previous, i);
			}
			previous = primitive;
		}
	}

	private static final Pattern PLAIN_NUMBER = Pattern.compile("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?");

	/** Removes an attribute that is not a list of {@code min} to {@code max} numbers (SVG 2, number-optional-number). */
	private static void keepNumbers(final Element e, final String attr, final int min, final int max,
			final boolean negative) {
		final Attr a = plainAttr(e, attr);
		if (a == null) {
			return;
		}
		final String[] values = a.getValue().trim().split("\\s*,\\s*|\\s+");
		boolean good = values.length >= min && values.length <= max;
		for (int i = 0; good && i < values.length; ++i) {
			good = PLAIN_NUMBER.matcher(values[i]).matches() && (negative || !values[i].startsWith("-"));
		}
		if (!good) {
			e.removeAttributeNode(a);
		}
	}

	/** Writes a {@code <feDropShadow>} as Filter Effects 1 defines it; returns the last primitive, its result. */
	private static Element expandDropShadow(final Element filter, final Element shadow, final Element previous,
			final int index) {
		final String key = "-copper-shadow-" + index;
		String in = shadow.getAttributeNS(null, "in").trim();
		if (in.isEmpty()) {
			in = previous == null ? "SourceGraphic" : previous.getAttributeNS(null, "result");
			if (in.isEmpty()) {
				in = key + "-in";
				previous.setAttributeNS(null, "result", in);
			}
		}
		final Element blur = primitiveBefore(filter, shadow, "feGaussianBlur", "in", in, "stdDeviation",
				shadow.hasAttributeNS(null, "stdDeviation") ? shadow.getAttributeNS(null, "stdDeviation") : "2",
				"result", key + "-blur");
		final Element offset = primitiveBefore(filter, shadow, "feOffset", "in", key + "-blur", "dx",
				shadow.hasAttributeNS(null, "dx") ? shadow.getAttributeNS(null, "dx") : "2", "dy",
				shadow.hasAttributeNS(null, "dy") ? shadow.getAttributeNS(null, "dy") : "2", "result", key + "-offset");
		final Element flood = primitiveBefore(filter, shadow, "feFlood", "result", key + "-flood");
		for (final String attr : List.of("flood-color", "flood-opacity", "color", "style", "class")) {
			if (shadow.hasAttributeNS(null, attr)) {
				flood.setAttributeNS(null, attr, shadow.getAttributeNS(null, attr));
			}
		}
		final Element shape = primitiveBefore(filter, shadow, "feComposite", "in", key + "-flood", "in2",
				key + "-offset", "operator", "in", "result", key + "-shape");
		final Element merge = primitiveBefore(filter, shadow, "feMerge");
		for (final String layer : List.of(key + "-shape", in)) {
			final Element node = filter.getOwnerDocument().createElementNS(SVG_NS, "feMergeNode");
			node.setAttributeNS(null, "in", layer);
			merge.appendChild(node);
		}
		if (shadow.hasAttributeNS(null, "result")) {
			merge.setAttributeNS(null, "result", shadow.getAttributeNS(null, "result"));
		}
		for (final Element part : List.of(blur, offset, flood, shape, merge)) {
			// The colours stay as they are: the shadow has one colour, and the picture is only drawn over it
			part.setAttributeNS(null, "color-interpolation-filters", "sRGB");
		}
		filter.removeChild(shadow);
		return merge;
	}

	private static Element primitiveBefore(final Element filter, final Element next, final String name,
			final String... attributes) {
		final Element primitive = filter.getOwnerDocument().createElementNS(SVG_NS, name);
		for (int i = 0; i < attributes.length; i += 2) {
			primitive.setAttributeNS(null, attributes[i], attributes[i + 1]);
		}
		filter.insertBefore(primitive, next);
		return primitive;
	}

	private static final java.util.Set<String> FILTER_KEYWORDS = java.util.Set.of("SourceGraphic", "SourceAlpha",
			"BackgroundImage", "BackgroundAlpha", "FillPaint", "StrokePaint");

	/**
	 * A filter primitive's {@code in} or {@code in2} naming no result defined before it is the previous primitive's
	 * result, or SourceGraphic for the first, as Filter Effects 1 says and Chrome draws it (2026-11-28: three local SVG
	 * files, among them Inkscape's icons; Batik failed the whole SVG). The previous primitive gets a result name when it
	 * has none.
	 */
	private static void fixFilterInputs(final Element filter) {
		final java.util.Set<String> results = new java.util.HashSet<String>();
		Element previous = null;
		int index = 0;
		for (Node child = filter.getFirstChild(); child != null; child = child.getNextSibling()) {
			if (!(child instanceof Element primitive) || !SVG_NS.equals(primitive.getNamespaceURI())
					|| !localName(primitive).startsWith("fe")) {
				continue;
			}
			fixFilterInput(primitive, "in", results, previous, index, false);
			fixFilterInput(primitive, "in2", results, previous, index, NEEDS_IN2.contains(localName(primitive)));
			if ("feMerge".equals(localName(primitive))) {
				for (Node node = primitive.getFirstChild(); node != null; node = node.getNextSibling()) {
					if (node instanceof Element mergeNode && "feMergeNode".equals(localName(mergeNode))) {
						fixFilterInput(mergeNode, "in", results, previous, index, false);
					}
				}
			}
			final String result = primitive.getAttributeNS(null, "result");
			if (!result.isEmpty()) {
				results.add(result);
			}
			previous = primitive;
			++index;
		}
	}

	/**
	 * The primitives whose second input Batik requires. Filter Effects 1 gives an absent {@code in2} the same default as
	 * {@code in}, and Chrome draws it so (2026-11-29: a browser icon of Playwright's dashboard, an Inkscape icon; Batik
	 * failed the whole SVG).
	 */
	private static final java.util.Set<String> NEEDS_IN2 = java.util.Set.of("feBlend", "feComposite",
			"feDisplacementMap");

	/** @param required whether an absent input takes the default too ({@link #NEEDS_IN2}) */
	private static void fixFilterInput(final Element primitive, final String attr, final java.util.Set<String> results,
			final Element previous, final int index, final boolean required) {
		final String in = primitive.getAttributeNS(null, attr).trim();
		if ((in.isEmpty() && !required) || FILTER_KEYWORDS.contains(in) || results.contains(in)) {
			return;
		}
		if (previous == null) {
			primitive.setAttributeNS(null, attr, "SourceGraphic");
			return;
		}
		String result = previous.getAttributeNS(null, "result");
		if (result.isEmpty()) {
			result = "-copper-previous-" + (index - 1);
			previous.setAttributeNS(null, "result", result);
			results.add(result);
		}
		primitive.setAttributeNS(null, attr, result);
	}

	/**
	 * A textPath of a basic shape ({@code <circle>}, SVG 2) is given a path of the same outline, as Chrome draws it
	 * (2026-11-29: an OpenCV figure writes its labels round circles; Batik takes only a path and failed the whole SVG).
	 * The path goes in a {@code <defs>} next to the shape, with its transform.
	 *
	 * @return false when the target is neither a path nor a shape with plain numbers: the textPath draws nothing
	 */
	private static boolean textPathTarget(final Element textPath, final Element target) {
		if (!SVG_NS.equals(target.getNamespaceURI())) {
			return false;
		}
		if ("path".equals(localName(target))) {
			return true;
		}
		final String d = shapeOutline(target);
		if (d == null || target.getAttributeNS(null, "id").isEmpty() || target.getParentNode() == null) {
			return false;
		}
		final Document doc = target.getOwnerDocument();
		final String id = target.getAttributeNS(null, "id") + "-copper-path";
		if (doc.getElementById(id) == null) {
			final Element path = doc.createElementNS(SVG_NS, "path");
			path.setAttributeNS(null, "id", id);
			path.setAttributeNS(null, "d", d);
			final String transform = target.getAttributeNS(null, "transform");
			if (!transform.isEmpty()) {
				path.setAttributeNS(null, "transform", transform);
			}
			final Element defs = doc.createElementNS(SVG_NS, "defs");
			defs.appendChild(path);
			target.getParentNode().insertBefore(defs, target.getNextSibling());
		}
		textPath.setAttributeNS(XLINK_NS, "xlink:href", "#" + id);
		return true;
	}

	/** The outline SVG 2 gives a basic shape as a path, or null when its geometry is not plain numbers. */
	static String shapeOutline(final Element shape) {
		try {
			switch (localName(shape)) {
			case "circle": {
				final double cx = num(shape, "cx", 0), cy = num(shape, "cy", 0), r = num(shape, "r", -1);
				return r <= 0 ? null : ellipse(cx, cy, r, r);
			}
			case "ellipse": {
				final double rx = num(shape, "rx", -1), ry = num(shape, "ry", -1);
				return rx <= 0 || ry <= 0 ? null : ellipse(num(shape, "cx", 0), num(shape, "cy", 0), rx, ry);
			}
			case "rect": {
				final double x = num(shape, "x", 0), y = num(shape, "y", 0), w = num(shape, "width", -1),
						h = num(shape, "height", -1);
				return w <= 0 || h <= 0 ? null
						: "M" + number(x) + " " + number(y) + "H" + number(x + w) + "V" + number(y + h) + "H" + number(x)
								+ "Z";
			}
			case "line":
				return "M" + number(num(shape, "x1", 0)) + " " + number(num(shape, "y1", 0)) + "L"
						+ number(num(shape, "x2", 0)) + " " + number(num(shape, "y2", 0));
			case "polyline":
			case "polygon": {
				final String[] p = shape.getAttributeNS(null, "points").trim().split("[\\s,]+");
				if (p.length < 4) {
					return null;
				}
				final StringBuilder d = new StringBuilder("M");
				for (int i = 0; i + 1 < p.length; i += 2) {
					d.append(i == 0 ? "" : "L").append(number(Double.parseDouble(p[i]))).append(' ')
							.append(number(Double.parseDouble(p[i + 1])));
				}
				return "polygon".equals(localName(shape)) ? d.append('Z').toString() : d.toString();
			}
			default:
				return null;
			}
		} catch (final NumberFormatException ex) {
			return null;
		}
	}

	/** Two half arcs from the right end, clockwise on the page (the positive angle in SVG). */
	private static String ellipse(final double cx, final double cy, final double rx, final double ry) {
		final String r = number(rx) + " " + number(ry) + " 0 0 1 ";
		return "M" + number(cx + rx) + " " + number(cy) + "A" + r + number(cx - rx) + " " + number(cy) + "A" + r
				+ number(cx + rx) + " " + number(cy) + "Z";
	}

	/** An attribute as a plain number (px allowed); NumberFormatException for units or percentages. */
	private static double num(final Element e, final String attr, final double absent) {
		String v = e.getAttributeNS(null, attr).trim();
		if (v.isEmpty()) {
			return absent;
		}
		if (v.endsWith("px")) {
			v = v.substring(0, v.length() - 2).trim();
		}
		return Double.parseDouble(v);
	}

	/**
	 * A marker with SVG 2's {@code orient="auto-start-reverse"}, which Batik refuses with the whole SVG (2026-11-29, a
	 * figure of llama.cpp's documentation): {@code auto}, and for a {@code marker-start} that names it, in an attribute
	 * or a style attribute, a copy turned half round its reference point. The {@code marker} shorthand and the style
	 * sheets keep the marker as it is ({@code auto} at the start too).
	 */
	private static void reverseStartMarker(final Element marker) {
		marker.setAttributeNS(null, "orient", "auto");
		final String id = marker.getAttributeNS(null, "id");
		if (id.isEmpty() || marker.getParentNode() == null) {
			return;
		}
		final Document doc = marker.getOwnerDocument();
		final String reversedId = id + "-copper-reverse";
		final Pattern start = Pattern.compile("(marker-start\\s*:\\s*)url\\(\\s*(['\"]?)#" + Pattern.quote(id)
				+ "\\2\\s*\\)");
		boolean used = false;
		final org.w3c.dom.NodeList all = doc.getElementsByTagNameNS("*", "*");
		for (int i = 0; i < all.getLength(); ++i) {
			final Element user = (Element) all.item(i);
			final Attr attr = plainAttr(user, "marker-start");
			if (attr != null && start.matcher("marker-start:" + attr.getValue()).matches()) {
				attr.setValue("url(#" + reversedId + ")");
				used = true;
			}
			final Attr style = plainAttr(user, "style");
			if (style != null) {
				final Matcher m = start.matcher(style.getValue());
				if (m.find()) {
					style.setValue(m.replaceAll("$1url(#" + reversedId + ")"));
					used = true;
				}
			}
		}
		if (!used || doc.getElementById(reversedId) != null) {
			return;
		}
		final Element reversed = (Element) marker.cloneNode(false);
		reversed.setAttributeNS(null, "id", reversedId);
		final Element turn = doc.createElementNS(SVG_NS, "g");
		final String refX = marker.getAttributeNS(null, "refX").trim(), refY = marker.getAttributeNS(null, "refY").trim();
		turn.setAttributeNS(null, "transform",
				"rotate(180 " + (refX.isEmpty() ? "0" : refX) + " " + (refY.isEmpty() ? "0" : refY) + ")");
		for (Node child = marker.getFirstChild(); child != null; child = child.getNextSibling()) {
			turn.appendChild(child.cloneNode(true));
		}
		reversed.appendChild(turn);
		marker.getParentNode().insertBefore(reversed, marker.getNextSibling());
	}

	/** Declarations ({@code a:b;c:d}) with {@link #danglingReference} applied; the same instance when nothing changes. */
	static String rewriteReferences(final Document doc, final String text) {
		final List<String> decls = split(text);
		final StringBuilder out = new StringBuilder(text.length());
		boolean changed = false;
		for (final String decl : decls) {
			final int colon = decl.indexOf(':');
			String result = decl;
			if (colon > 0) {
				final String property = decl.substring(0, colon).trim().toLowerCase(Locale.ROOT);
				String value = decl.substring(colon + 1);
				final Matcher important = IMPORTANT.matcher(value);
				final boolean isImportant = important.matches();
				if (isImportant) {
					value = important.group(1);
				}
				final String fixed = danglingReference(doc, property, value);
				if (fixed == null) {
					result = null;
				} else if (fixed != value) {
					result = property + ":" + fixed + (isImportant ? " !important" : "");
				}
			}
			if (result != decl) {
				changed = true;
			}
			if (result != null) {
				if (out.length() > 0) {
					out.append(';');
				}
				out.append(result);
			}
		}
		return changed ? out.toString() : text;
	}

	/** The inherited opacities fill and stroke would have without this rewrite, and with it. */
	private record Inherited(double fill, double effectiveFill, double stroke, double effectiveStroke) {
		static final Inherited NONE = new Inherited(1, 1, 1, 1);
	}

	private SvgCompat() {
	}

	public static void apply(final Document doc) {
		final Element root = doc.getDocumentElement();
		if (root == null) {
			return;
		}
		// A version Batik does not know (SVG 2's "2.0") would have it build the tree with its SVG 1.2 bridges, over the
		// SVG 1.1 DOM SvgDocumentFactory reads such a document with (2026-11-28)
		final String version = root.getAttributeNS(null, "version");
		if (!version.isEmpty() && !version.equals("1.0") && !version.equals("1.1") && !version.equals("1.2")) {
			root.removeAttributeNS(null, "version");
		}
		// var() first: the colours it gives are rewritten below (an inline SVG has had those of the page around it,
		// SVGInlineObject)
		SvgVariables.resolve(doc, null);
		// iterative: deep SVG (generated maps) must not exhaust the stack
		final ArrayDeque<Element> elements = new ArrayDeque<Element>();
		final ArrayDeque<Inherited> inherited = new ArrayDeque<Inherited>();
		elements.push(root);
		inherited.push(Inherited.NONE);
		while (!elements.isEmpty()) {
			final Element e = elements.pop();
			if (e.getAttributeNS(null, "color").trim().equalsIgnoreCase("currentcolor")) {
				// the inherited color, on color itself (CSS Color 4)
				e.removeAttributeNS(null, "color");
			}
			final Inherited own = fixElement(e, inherited.pop());
			for (Node child = e.getLastChild(); child != null; child = child.getPreviousSibling()) {
				if (child instanceof Element c) {
					elements.push(c);
					inherited.push(own);
				}
			}
		}
	}

	/**
	 * In a {@code <switch>}, the branch COPPER cannot draw, a {@code <foreignObject>} or one that requires SVG 1.1's
	 * Extensibility ({@link MyUserAgent#hasFeature}), is drawn as its text, in the position and style of the fallback
	 * {@code <text>} after it, a line for each {@code <br>} or block; none when it has no text (2026-12-10, codex
	 * review of real-site round 37: prometheus.io's draw.io diagram printed the fallbacks, "[Not supported by viewer]"
	 * over the labels and "pull&lt;br&gt;metrics"; Chrome draws the HTML of the foreignObject). A fallback that is not
	 * text is drawn as written.
	 */
	private static void extensibilityAsText(final Element switchElement) {
		for (Node child = switchElement.getFirstChild(); child != null; child = child.getNextSibling()) {
			if (!(child instanceof Element branch)) {
				continue;
			}
			final boolean foreign = "foreignObject".equals(localName(branch));
			if (!foreign && !branch.getAttributeNS(null, "requiredFeatures").contains("#Extensibility")) {
				// a branch COPPER may draw: Batik's switch decides from here
				return;
			}
			Node next = branch.getNextSibling();
			while (next != null && !(next instanceof Element)) {
				next = next.getNextSibling();
			}
			final Element text = next instanceof Element fallback ? firstText(fallback) : null;
			if (text == null) {
				return;
			}
			final List<String> lines = new ArrayList<String>();
			final StringBuilder line = new StringBuilder();
			textLines(branch, lines, line);
			breakLine(lines, line);
			while (text.getFirstChild() != null) {
				text.removeChild(text.getFirstChild());
			}
			final Document doc = text.getOwnerDocument();
			for (int i = 0; i < lines.size(); ++i) {
				if (lines.size() == 1) {
					text.appendChild(doc.createTextNode(lines.get(0)));
					break;
				}
				// the lines centred on the fallback's line, as draw.io centres its labels
				final Element tspan = doc.createElementNS(SVG_NS, "tspan");
				tspan.setAttributeNS(null, "x", text.getAttributeNS(null, "x").isEmpty() ? "0"
						: text.getAttributeNS(null, "x").trim().split("[\\s,]+")[0]);
				tspan.setAttributeNS(null, "dy",
						i == 0 ? (BigDecimal.valueOf(-0.6 * (lines.size() - 1)).stripTrailingZeros().toPlainString() + "em")
								: "1.2em");
				tspan.appendChild(doc.createTextNode(lines.get(i)));
				text.appendChild(tspan);
			}
			return;
		}
	}

	/** The element itself if a {@code <text>}, else its first {@code <text>} descendant; null for none. */
	private static Element firstText(final Element e) {
		if ("text".equals(localName(e))) {
			return e;
		}
		for (Node child = e.getFirstChild(); child != null; child = child.getNextSibling()) {
			if (child instanceof Element c) {
				final Element text = firstText(c);
				if (text != null) {
					return text;
				}
			}
		}
		return null;
	}

	private static final java.util.Set<String> LINE_BLOCKS = java.util.Set.of("div", "p", "li", "ul", "ol", "h1", "h2",
			"h3", "h4", "h5", "h6", "tr", "table", "blockquote", "pre", "section", "article", "header", "footer");

	/** The text of an HTML subtree in lines, white space collapsed. */
	private static void textLines(final Node node, final List<String> lines, final StringBuilder line) {
		for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
			if (child instanceof Element c) {
				final String name = localName(c).toLowerCase(Locale.ROOT);
				if ("br".equals(name)) {
					breakLine(lines, line);
					continue;
				}
				final boolean block = LINE_BLOCKS.contains(name);
				if (block) {
					breakLine(lines, line);
				}
				textLines(c, lines, line);
				if (block) {
					breakLine(lines, line);
				}
			} else if (child.getNodeType() == Node.TEXT_NODE || child.getNodeType() == Node.CDATA_SECTION_NODE) {
				line.append(child.getNodeValue());
			}
		}
	}

	private static void breakLine(final List<String> lines, final StringBuilder line) {
		final String text = line.toString().replaceAll("\\s+", " ").trim();
		if (!text.isEmpty()) {
			lines.add(text);
		}
		line.setLength(0);
	}

	/**
	 * Gives a rect, circle or ellipse whose size is missing, empty or negative the size 0, which draws nothing, as SVG 2
	 * and Chrome do (2026-12-08: CAMEO Chemicals' NFPA 704 diamond starts with {@code <rect x="0" y="0" fill="white"/>};
	 * Batik, for which the size is required and may not be negative, failed the whole image, and the chemical cards
	 * printed the hazard numbers without the diamond). An ellipse's missing radius is the other one (SVG 2's auto). A
	 * rect's negative corner radius is auto, as an invalid value is in SVG 2 and Chrome (2026-12-14, measured round 4,
	 * pointclickcare.com: an Illustrator icon's {@code rx="-252.3922"} on a rect off the view box failed the whole
	 * icon).
	 */
	private static void fixShapeSize(final Element e, final String name) {
		switch (name) {
		case "rect" -> {
			zeroIfBad(e, "width");
			zeroIfBad(e, "height");
			for (final String radius : new String[] { "rx", "ry" }) {
				if (negative(e, radius)) {
					e.removeAttributeNode(plainAttr(e, radius));
				}
			}
		}
		case "circle" -> zeroIfBad(e, "r");
		case "ellipse" -> {
			if (negative(e, "rx") || negative(e, "ry")) {
				e.setAttributeNS(null, "rx", "0");
				e.setAttributeNS(null, "ry", "0");
				return;
			}
			final boolean rx = usableLength(e, "rx"), ry = usableLength(e, "ry");
			if (!rx && ry) {
				e.setAttributeNS(null, "rx", e.getAttributeNS(null, "ry"));
			} else if (rx && !ry) {
				e.setAttributeNS(null, "ry", e.getAttributeNS(null, "rx"));
			} else if (!rx) {
				e.setAttributeNS(null, "rx", "0");
				e.setAttributeNS(null, "ry", "0");
			}
		}
		default -> {
		}
		}
	}

	/**
	 * A table or discrete transfer function with one value, which gives that value (2026-12-09, real-site round 25,
	 * use-the-index-luke.com's header logo: {@code <feFuncR type="discrete" tableValues="1"/>}): Batik takes two values
	 * at least and failed the whole image. The value is written twice, which gives the same. An empty list is the
	 * identity, as in the SVG specification.
	 */
	private static void fixTableValues(final Element e) {
		final String type = e.getAttributeNS(null, "type").trim();
		if (!type.equals("table") && !type.equals("discrete")) {
			return;
		}
		final String values = e.getAttributeNS(null, "tableValues").trim();
		final String[] v = values.isEmpty() ? new String[0] : values.split("[\\s,]+");
		if (v.length == 0) {
			e.setAttributeNS(null, "type", "identity");
		} else if (v.length == 1) {
			e.setAttributeNS(null, "tableValues", v[0] + " " + v[0]);
		}
	}

	private static void zeroIfBad(final Element e, final String attr) {
		if (!usableLength(e, attr)) {
			e.setAttributeNS(null, attr, "0");
		}
	}

	/** Whether the attribute is there, not blank and not negative (its syntax is left to Batik). */
	private static boolean usableLength(final Element e, final String attr) {
		final Attr a = plainAttr(e, attr);
		return a != null && !a.getValue().isBlank() && !negative(e, attr);
	}

	private static boolean negative(final Element e, final String attr) {
		final Attr a = plainAttr(e, attr);
		return a != null && a.getValue().trim().startsWith("-");
	}

	/** Rewrites one element; returns what its children inherit. */
	private static Inherited fixElement(final Element e, final Inherited from) {
		final Attr href = plainAttr(e, "href");
		if (href != null && !href.getValue().isEmpty() && !href.getValue().equals(e.getAttributeNS(XLINK_NS, "href"))) {
			e.setAttributeNS(XLINK_NS, "xlink:href", href.getValue());
		}
		// A <use> or <textPath> of an element the document does not have draws nothing, as in Chrome; Batik failed the
		// whole SVG
		final String name = localName(e);
		if (("use".equals(name) || "textPath".equals(name)) && SVG_NS.equals(e.getNamespaceURI())
				&& e.getParentNode() != null) {
			final String ref = e.getAttributeNS(XLINK_NS, "href");
			if (ref.startsWith("#")) {
				final Element target = e.getOwnerDocument().getElementById(ref.substring(1));
				if (target == null || ("textPath".equals(name) && !textPathTarget(e, target))) {
					e.getParentNode().removeChild(e);
					return from;
				}
			}
		}
		if ("path".equals(name) && SVG_NS.equals(e.getNamespaceURI())) {
			final Attr d = plainAttr(e, "d");
			if (d != null) {
				final String valid = PathData.validPrefix(d.getValue());
				if (valid != d.getValue()) {
					d.setValue(valid);
				}
			}
		}
		if (SVG_NS.equals(e.getNamespaceURI())) {
			fixShapeSize(e, name);
		}
		if ("marker".equals(name) && SVG_NS.equals(e.getNamespaceURI())
				&& "auto-start-reverse".equals(e.getAttributeNS(null, "orient").trim())) {
			reverseStartMarker(e);
		}
		if ("filter".equals(name) && SVG_NS.equals(e.getNamespaceURI())) {
			fixFilterPrimitives(e);
			fixFilterInputs(e);
		}
		if ("switch".equals(name) && SVG_NS.equals(e.getNamespaceURI())) {
			extensibilityAsText(e);
		}
		if (name.startsWith("feFunc") && SVG_NS.equals(e.getNamespaceURI())) {
			fixTableValues(e);
		}
		for (final String property : REFERENCES.keySet()) {
			final Attr attr = plainAttr(e, property);
			if (attr != null) {
				final String value = danglingReference(e.getOwnerDocument(), property, attr.getValue());
				if (value == null) {
					e.removeAttributeNode(attr);
				} else if (value != attr.getValue()) {
					attr.setValue(value);
				}
			}
		}
		final Attr style = plainAttr(e, "style");
		if (style != null) {
			final String value = rewriteReferences(e.getOwnerDocument(), style.getValue());
			if (value != style.getValue()) {
				style.setValue(value);
			}
		}
		final Map<String, String> styleDecls = style == null ? Map.of() : declarations(style.getValue());
		if (SVG_NS.equals(e.getNamespaceURI()) && SvgTransform.applies(name)) {
			final String declared = styleDecls.getOrDefault("transform", styleDecls.get("-webkit-transform"));
			final Matcher important = declared == null ? null : IMPORTANT.matcher(declared);
			final String transform = declared == null ? null
					: SvgTransform.attribute(e, important.matches() ? important.group(1) : declared,
							styleDecls.get("transform-origin"), styleDecls.get("transform-box"));
			if (transform != null && transform.isEmpty()) {
				e.removeAttributeNS(null, "transform");
			} else if (transform != null) {
				e.setAttributeNS(null, "transform", transform);
			}
		}
		// the opacities as written (an attribute, or the style attribute that overrides it), before any rewrite
		final double fillWritten = opacity(e, styleDecls, "fill-opacity"),
				strokeWritten = opacity(e, styleDecls, "stroke-opacity");
		final double fill = Double.isNaN(fillWritten) ? from.fill() : fillWritten;
		final double stroke = Double.isNaN(strokeWritten) ? from.stroke() : strokeWritten;
		double effectiveFill = Double.isNaN(fillWritten) ? from.effectiveFill() : fillWritten;
		double effectiveStroke = Double.isNaN(strokeWritten) ? from.effectiveStroke() : strokeWritten;
		// A colour set here with no opacity of its own: the opacity inherited is what it had before, whatever an
		// ancestor's alpha made of it
		final boolean ownFill = plainAttr(e, "fill") != null || styleDecls.containsKey("fill");
		final boolean ownStroke = plainAttr(e, "stroke") != null || styleDecls.containsKey("stroke");
		if (ownFill && Double.isNaN(fillWritten) && effectiveFill != fill) {
			e.setAttributeNS(null, "fill-opacity", number(fill));
			effectiveFill = fill;
		}
		if (ownStroke && Double.isNaN(strokeWritten) && effectiveStroke != stroke) {
			e.setAttributeNS(null, "stroke-opacity", number(stroke));
			effectiveStroke = stroke;
		}
		for (final String property : COLOR_PROPERTIES) {
			final Attr attr = plainAttr(e, property);
			if (attr == null) {
				continue;
			}
			final Color color = convert(property, attr.getValue());
			if (color == null) {
				continue;
			}
			if (color.value() == null) {
				e.removeAttributeNode(attr);
				continue;
			}
			attr.setValue(color.value());
			final String opacity = opacityProperty(property);
			if (color.alpha() < 1 && opacity != null) {
				final double base = switch (property) {
				case "fill" -> fill;
				case "stroke" -> stroke;
				default -> {
					final Attr written = plainAttr(e, opacity);
					yield written == null ? 1 : parseOpacity(written.getValue(), 1);
				}
				};
				final double value = base * color.alpha();
				e.setAttributeNS(null, opacity, number(value));
				if (property.equals("fill")) {
					effectiveFill = value;
				} else if (property.equals("stroke")) {
					effectiveStroke = value;
				}
			}
		}
		final Attr displayAttr = plainAttr(e, "display");
		if (displayAttr != null) {
			final String display = svg11Display(displayAttr.getValue());
			if (display != null) {
				displayAttr.setValue(display);
			}
		}
		final Attr writingMode = plainAttr(e, "writing-mode");
		if (writingMode != null) {
			final String mode = svg11WritingMode(writingMode.getValue());
			if (mode != null) {
				writingMode.setValue(mode);
			}
		}
		final Attr textOrientation = plainAttr(e, "text-orientation");
		if (textOrientation != null) {
			final String orientation = glyphOrientation(textOrientation.getValue());
			if (orientation != null) {
				e.removeAttributeNode(textOrientation);
				if (plainAttr(e, "glyph-orientation-vertical") == null) {
					e.setAttributeNS(null, "glyph-orientation-vertical", orientation);
				}
			}
		}
		if (style != null) {
			// the alpha multiplies the opacity the element has or inherits, as for an attribute
			final String rewritten = rewriteDeclarations(style.getValue(), fill, stroke);
			if (!rewritten.equals(style.getValue())) {
				style.setValue(rewritten);
				// an alpha in the style attribute sets the opacity there, over the attribute
				final Map<String, String> after = declarations(rewritten);
				effectiveFill = parseOpacity(after.get("fill-opacity"), effectiveFill);
				effectiveStroke = parseOpacity(after.get("stroke-opacity"), effectiveStroke);
			}
		}
		if ("style".equals(localName(e))) {
			final String sheet = e.getTextContent();
			if (sheet != null) {
				final String rewritten = rewriteSheet(e.getOwnerDocument(), sheet);
				if (!rewritten.equals(sheet)) {
					while (e.getFirstChild() != null) {
						e.removeChild(e.getFirstChild());
					}
					e.appendChild(e.getOwnerDocument().createCDATASection(rewritten));
				}
			}
		}
		return new Inherited(fill, effectiveFill, stroke, effectiveStroke);
	}

	/**
	 * The SVG 1.1 writing-mode for a CSS Writing Modes 3 value Batik refuses, or null to leave it (2026-11-26: the
	 * vertical newspaper pages of a local film project set {@code writing-mode:vertical-rl} in their {@code <style>},
	 * and Batik dropped the whole sheet: no vertical text, no fonts, no fills). A single text has one line, so
	 * {@code vertical-lr} is {@code tb} as well. The sideways modes become plain vertical: their glyph orientation is
	 * not made up here (a made-up {@code glyph-orientation-vertical} would outlive a later {@code writing-mode} that
	 * overrides them), and {@code sideways-lr}'s bottom-to-top is not drawn.
	 */
	static String svg11WritingMode(final String value) {
		return switch (value.trim().toLowerCase(Locale.ROOT)) {
		case "horizontal-tb" -> "lr-tb";
		case "vertical-rl", "sideways-rl" -> "tb-rl";
		case "vertical-lr", "sideways-lr" -> "tb";
		default -> null;
		};
	}

	/** The display values Batik's CSS 2 validation reads (the list of SVGAuthorCss's guard). */
	private static final java.util.Set<String> BATIK_DISPLAY_VALUES = java.util.Set.of("none", "inline", "block",
			"list-item", "run-in", "compact", "marker", "table", "inline-table", "table-row-group", "table-header-group",
			"table-footer-group", "table-row", "table-column-group", "table-column", "table-cell", "table-caption",
			"inherit");

	/**
	 * {@code inline} for a display value Batik refuses ({@code inline-block}, {@code flex}, {@code grid}...), null to
	 * leave it (2026-11-28: an icon's {@code style="fill:...;display:inline-block"} on a BBC Good Food page; Batik
	 * dropped the whole style attribute, a {@code <style>} the whole sheet). In SVG only none and the others differ,
	 * and inline is one of the others.
	 */
	static String svg11Display(final String value) {
		final String v = value.trim().toLowerCase(Locale.ROOT);
		return v.isEmpty() || BATIK_DISPLAY_VALUES.contains(v) ? null : "inline";
	}

	/**
	 * SVG 1.1's glyph-orientation-vertical for text-orientation (CSS Writing Modes 3), which Batik does not know, or
	 * null to leave the value as written (Batik ignores the property). Both are inherited: inherit and unset stay
	 * inherit, initial is mixed.
	 */
	static String glyphOrientation(final String value) {
		return switch (value.trim().toLowerCase(Locale.ROOT)) {
		case "upright" -> "0";
		case "sideways", "sideways-right" -> "90";
		case "mixed", "initial" -> "auto";
		case "inherit", "unset" -> "inherit";
		default -> null;
		};
	}

	/** An opacity written on the element (the style attribute over the attribute), NaN if none. */
	private static double opacity(final Element e, final Map<String, String> style, final String property) {
		final String inStyle = style.get(property);
		if (inStyle != null) {
			return parseOpacity(inStyle, Double.NaN);
		}
		final Attr a = plainAttr(e, property);
		return a == null ? Double.NaN : parseOpacity(a.getValue(), Double.NaN);
	}

	private static double parseOpacity(final String value, final double otherwise) {
		if (value == null) {
			return otherwise;
		}
		String v = value.trim();
		final boolean percent = v.endsWith("%");
		if (percent) {
			v = v.substring(0, v.length() - 1);
		}
		try {
			final double d = Double.parseDouble(v) / (percent ? 100 : 1);
			return Double.isNaN(d) ? otherwise : Math.max(0, Math.min(1, d));
		} catch (final NumberFormatException ex) {
			return otherwise;
		}
	}

	/**
	 * An attribute in no namespace, made with or without namespace support (the HTML side). Looked up by name: Batik's
	 * attribute list walks from its start for every index.
	 */
	private static Attr plainAttr(final Element e, final String name) {
		Attr a = e.getAttributeNodeNS(null, name);
		if (a == null) {
			a = e.getAttributeNode(name);
			if (a != null && a.getNamespaceURI() != null) {
				a = null;
			}
		}
		return a;
	}

	private static String localName(final Node n) {
		return n.getLocalName() != null ? n.getLocalName() : n.getNodeName();
	}

	private static String opacityProperty(final String property) {
		return switch (property) {
		case "fill" -> "fill-opacity";
		case "stroke" -> "stroke-opacity";
		case "stop-color" -> "stop-opacity";
		case "flood-color" -> "flood-opacity";
		default -> null;
		};
	}

	/**
	 * A colour as Batik reads it (null: drop the declaration) and the alpha that goes to the opacity property.
	 */
	record Color(String value, double alpha) {
	}

	private static final Pattern FUNCTION = Pattern.compile("(rgba?|hsla?|hwb)\\s*\\((.*)\\)",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	/** The colour spaces of color() whose components are red, green and blue. */
	private static final java.util.Set<String> RGB_SPACES = java.util.Set.of("srgb", "srgb-linear", "display-p3",
			"a98-rgb", "prophoto-rgb", "rec2020");

	private static final Pattern WRAPPED = Pattern.compile("(light-dark|color)\\s*\\((.*)\\)",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern HEX = Pattern.compile("#([0-9a-fA-F]{4}|[0-9a-fA-F]{8})");

	/** The value without its CSS comments (an unclosed one runs to the end); the same instance when it has none. */
	static String withoutComments(final String value) {
		int start = value.indexOf("/*");
		if (start < 0) {
			return value;
		}
		final StringBuilder out = new StringBuilder(value.length());
		int copied = 0;
		while (start >= 0) {
			out.append(value, copied, start).append(' ');
			final int end = value.indexOf("*/", start + 2);
			copied = end < 0 ? value.length() : end + 2;
			start = value.indexOf("/*", copied);
		}
		return out.append(value, copied, value.length()).toString();
	}

	/** The first comma outside parentheses, or -1. */
	private static int topLevelComma(final String args) {
		int depth = 0;
		for (int i = 0; i < args.length(); ++i) {
			final char c = args.charAt(i);
			if (c == '(') {
				++depth;
			} else if (c == ')') {
				--depth;
			} else if (c == ',' && depth == 0) {
				return i;
			}
		}
		return -1;
	}
	private static final Pattern NUMBER = Pattern
			.compile("([+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?)(%|deg|rad|grad|turn)?", Pattern.CASE_INSENSITIVE);

	/**
	 * The colour Batik reads for a value it refuses, or null when the value is to stay as written (Batik reads it, or
	 * it is not a colour this knows).
	 */
	static Color convert(final String property, final String value) {
		// Comments go first (2026-12-19): Framer writes fill="rgb(252 252 252) /* {"name":"Text & Icons"} */", which
		// Batik refused, and the white logos were drawn black on the dark page
		final String v = withoutComments(value).trim();
		final Matcher wrapped = WRAPPED.matcher(v);
		if (wrapped.matches()) {
			final String name = wrapped.group(1).toLowerCase(Locale.ROOT);
			final String args = wrapped.group(2);
			if (name.equals("light-dark")) {
				// light-dark(light, dark) (CSS Color 5; draw.io writes it in every style attribute): the light one, as on
				// paper. Batik dropped the whole style attribute, and the shapes were black
				final int comma = topLevelComma(args);
				if (comma < 0) {
					return null;
				}
				final String light = args.substring(0, comma).trim();
				final Color c = convert(property, light);
				if (c != null) {
					return c;
				}
				return light.regionMatches(true, 0, "var(", 0, 4) ? null : new Color(light, 1);
			}
			// color(srgb | display-p3 | ... r g b [/ a]): the components as sRGB (bulma's logo writes display-p3 after
			// a fallback, and Batik dropped the whole style attribute)
			final String[] parts = args.trim().split("\\s*/\\s*|\\s+");
			if (parts.length < 4 || parts.length > 5 || !RGB_SPACES.contains(parts[0].toLowerCase(Locale.ROOT))) {
				return null;
			}
			final double[] n = new double[parts.length - 1];
			for (int i = 1; i < parts.length; ++i) {
				final Matcher p = NUMBER.matcher(parts[i]);
				if (!p.matches() || p.group(2) != null && !p.group(2).equals("%")) {
					return null;
				}
				n[i - 1] = Double.parseDouble(p.group(1)) / (p.group(2) != null ? 100 : 1);
			}
			return new Color(rgb(n[0] * 255, n[1] * 255, n[2] * 255), n.length == 4 ? Math.max(0, Math.min(1, n[3])) : 1);
		}
		if (v.equalsIgnoreCase("transparent")) {
			return switch (property) {
			case "fill", "stroke" -> new Color("none", 1);
			case "color" -> new Color(null, 1);
			default -> new Color("black", 0);
			};
		}
		Matcher m = HEX.matcher(v);
		if (m.matches()) {
			final String h = m.group(1);
			final boolean shortForm = h.length() == 4;
			final int[] c = new int[4];
			for (int i = 0; i < 4; ++i) {
				c[i] = shortForm ? Integer.parseInt(h.substring(i, i + 1), 16) * 17
						: Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
			}
			return new Color(rgb(c[0], c[1], c[2]), c[3] / 255d);
		}
		m = FUNCTION.matcher(v);
		if (!m.matches()) {
			return null;
		}
		final String name = m.group(1).toLowerCase(Locale.ROOT);
		final String args = m.group(2).trim();
		final boolean commas = args.indexOf(',') >= 0;
		final String[] parts = args.split("\\s*[,/]\\s*|\\s+");
		if (parts.length < 3 || parts.length > 4) {
			return null;
		}
		final double[] n = new double[parts.length];
		final String[] units = new String[parts.length];
		for (int i = 0; i < parts.length; ++i) {
			final Matcher p = NUMBER.matcher(parts[i]);
			if (!p.matches()) {
				return null; // var(), none, relative colours: not this
			}
			n[i] = Double.parseDouble(p.group(1));
			units[i] = p.group(2) == null ? "" : p.group(2).toLowerCase(Locale.ROOT);
		}
		double alpha = 1;
		if (parts.length == 4) {
			alpha = units[3].equals("%") ? n[3] / 100 : n[3];
			alpha = Math.max(0, Math.min(1, alpha));
		}
		if (name.startsWith("rgb")) {
			if (name.equals("rgb") && parts.length == 3 && commas) {
				return null; // rgb(r,g,b): Batik reads it
			}
			final double[] c = new double[3];
			for (int i = 0; i < 3; ++i) {
				c[i] = units[i].equals("%") ? n[i] * 255 / 100 : n[i];
			}
			return new Color(rgb(c[0], c[1], c[2]), alpha);
		}
		double hue = switch (units[0]) {
		case "rad" -> Math.toDegrees(n[0]);
		case "grad" -> n[0] * 0.9;
		case "turn" -> n[0] * 360;
		default -> n[0];
		};
		hue = ((hue % 360) + 360) % 360;
		// hwb(h w b) (2026-12-05, DLMF's icons): the pure hue, hsl(h 100% 50%), mixed with white and black
		final boolean hwb = name.equals("hwb");
		final double s = hwb ? 1 : Math.max(0, Math.min(1, n[1] / 100)),
				l = hwb ? 0.5 : Math.max(0, Math.min(1, n[2] / 100));
		// CSS Color 4, 7.1 (hsl to rgb)
		final double a = s * Math.min(l, 1 - l);
		final double[] c = new double[3];
		final int[] k0 = { 0, 8, 4 };
		for (int i = 0; i < 3; ++i) {
			final double k = (k0[i] + hue / 30) % 12;
			c[i] = 255 * (l - a * Math.max(-1, Math.min(Math.min(k - 3, 9 - k), 1)));
		}
		if (hwb) {
			// CSS Color 4, 8.1: a white and a black that add up to 100% or more make a grey
			final double white = Math.max(0, Math.min(1, n[1] / 100)), black = Math.max(0, Math.min(1, n[2] / 100));
			for (int i = 0; i < 3; ++i) {
				c[i] = white + black >= 1 ? 255 * white / (white + black) : c[i] * (1 - white - black) + 255 * white;
			}
		}
		return new Color(rgb(c[0], c[1], c[2]), alpha);
	}

	private static String rgb(final double r, final double g, final double b) {
		return "rgb(" + octet(r) + "," + octet(g) + "," + octet(b) + ")";
	}

	private static long octet(final double v) {
		return Math.round(Math.max(0, Math.min(255, v)));
	}

	private static String number(final double v) {
		return new BigDecimal(v).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

	/**
	 * The declaration blocks of a style sheet rewritten: the innermost blocks (rules inside {@code @media} too), found
	 * outside strings and comments.
	 */
	static String rewriteSheet(final String sheet) {
		return rewriteSheet(null, sheet);
	}

	/**
	 * As {@link #rewriteSheet(String)}, with the references to elements the document does not have drawn as Chrome
	 * draws them ({@link #rewriteReferences}) when a document is given (2026-12-19, real-site round 77, alistapart.com:
	 * the A Book Apart logo, exported from Illustrator, has {@code .style0{clip-path: url(#SVGID_2_)}} in its
	 * {@code <style>} and no such clip path; Batik failed the whole logo, Chrome draws it unclipped).
	 */
	static String rewriteSheet(final Document doc, final String sheet) {
		// Batik's parser reads no functional pseudo-class but :lang() (SvgDocumentFactory.Engine#pseudoClasses)
		return rewriteSheet(doc, NOT_TARGET.matcher(sheet).replaceAll(":not-target"), true);
	}

	private static final Pattern NOT_TARGET = Pattern.compile(":not\\(\\s*:target\\s*\\)");

	/** As {@link #rewriteSheet(Document, String)}, the @media blocks rewritten if {@code media}. */
	private static String rewriteSheet(final Document doc, final String sheet, final boolean media) {
		StringBuilder out = null;
		int copied = 0;
		final ArrayDeque<int[]> open = new ArrayDeque<int[]>(); // {start of the block's text, has a nested block}
		final int len = sheet.length();
		int prelude = 0;
		for (int i = 0; i < len; ++i) {
			final char c = sheet.charAt(i);
			if (c == '/' && i + 1 < len && sheet.charAt(i + 1) == '*') {
				final int end = sheet.indexOf("*/", i + 2);
				i = end < 0 ? len : end + 1;
			} else if (c == '"' || c == '\'') {
				i = stringEnd(sheet, i);
			} else if (c == '{') {
				// the enclosing block has a nested one, kept or not (tenth codex review: a dropped @media nested in a
				// rule left its rule rewritten as innermost, past the text already copied)
				if (!open.isEmpty()) {
					open.peek()[1] = 1;
				}
				// Batik's parser loses every rule after an @media with a feature (2026-12-22, ninth codex review of round
				// 115 of COPPER 4: @media (prefers-color-scheme: dark) in a logo's style): one that holds on paper is
				// given as @media all, another goes with its rules. A sheet with a feature not read is left as Batik read
				// it before (twelfth codex review: the rules between, applied now, hid a logo by display:none the
				// @media (min-width) after it showed)
				final String query = COMMENT.matcher(sheet.substring(prelude, i)).replaceAll(" ").trim();
				if (media && query.regionMatches(true, 0, "@media", 0, 6) && query.indexOf('(') >= 0) {
					final Boolean holds = SvgVariables.media(query.substring(6));
					if (holds == null) {
						return rewriteSheet(doc, sheet, false);
					}
					if (out == null) {
						out = new StringBuilder(len + 32);
					}
					out.append(sheet, copied, prelude);
					if (holds) {
						out.append(" @media all");
						copied = i;
					} else {
						i = blockEnd(sheet, i);
						copied = Math.min(i + 1, len);
						prelude = copied;
						continue;
					}
				}
				prelude = i + 1;
				open.push(new int[] { i + 1, 0 });
			} else if (c == ';') {
				prelude = i + 1;
			} else if (c == '}' && !open.isEmpty()) {
				prelude = i + 1;
				final int[] block = open.pop();
				if (block[1] == 0) {
					final String text = sheet.substring(block[0], i);
					// references first, as for the style attribute: the color left after a missing paint server
					// (fill: url(#none) rgba(...)) is then rewritten for Batik too
					final String refs = doc == null ? text : rewriteReferences(doc, text);
					final String rewritten = rewriteDeclarations(refs);
					if (!rewritten.equals(text)) {
						if (out == null) {
							out = new StringBuilder(len + 32);
						}
						out.append(sheet, copied, block[0]).append(rewritten);
						copied = i;
					}
				}
			}
		}
		if (out == null) {
			return sheet;
		}
		return out.append(sheet, copied, len).toString();
	}

	/** The index of the brace closing the block opened at {@code open} (the last index if none). */
	private static int blockEnd(final String text, final int open) {
		int depth = 0;
		for (int i = open; i < text.length(); ++i) {
			final char c = text.charAt(i);
			if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '*') {
				final int end = text.indexOf("*/", i + 2);
				i = end < 0 ? text.length() : end + 1;
			} else if (c == '"' || c == '\'') {
				i = stringEnd(text, i);
			} else if (c == '{') {
				++depth;
			} else if (c == '}' && --depth == 0) {
				return i;
			}
		}
		return text.length() - 1;
	}

	/** The index of the quote closing the string that starts at {@code start} (the last index if none). */
	private static int stringEnd(final String text, final int start) {
		final char quote = text.charAt(start);
		for (int i = start + 1; i < text.length(); ++i) {
			final char c = text.charAt(i);
			if (c == '\\') {
				++i;
			} else if (c == quote || c == '\n') {
				return i;
			}
		}
		return text.length() - 1;
	}

	private static final Pattern IMPORTANT = Pattern.compile("(.*?)\\s*!\\s*important\\s*",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);

	/** The declarations of a block as written (comments taken out), the later one of a property winning. */
	private static Map<String, String> declarations(final String text) {
		final Map<String, String> out = new HashMap<String, String>();
		for (final String decl : split(text)) {
			final String d = COMMENT.matcher(decl).replaceAll(" ");
			final int colon = d.indexOf(':');
			if (colon > 0) {
				out.put(d.substring(0, colon).trim().toLowerCase(Locale.ROOT), d.substring(colon + 1).trim());
			}
		}
		return out;
	}

	/**
	 * Declarations ({@code a:b;c:d}) with the colours Batik refuses rewritten; the text as written otherwise. An alpha
	 * goes to the opacity property after the colour, multiplied with the opacity the block itself sets (which then
	 * gets the product too, wherever it is).
	 */
	static String rewriteDeclarations(final String text) {
		return rewriteDeclarations(text, 1, 1);
	}

	/**
	 * A number in exponent notation (an exponent of up to two digits), not inside a name, a reference or a hex colour.
	 */
	private static final Pattern EXPONENT = Pattern
			.compile("\"(?:[^\"\\\\]|\\\\.)*\"?|'(?:[^'\\\\]|\\\\.)*'?|(?i:url)\\([^)]*\\)?|/\\*.*?(?:\\*/|$)"
					+ "|(?<![\\p{L}\\p{N}_#.-])([+-]?(?:\\d+\\.?\\d*|\\.\\d+)[eE][+-]?\\d{1,2})(?![\\d.])",
					Pattern.DOTALL);

	/**
	 * The text with numbers in exponent notation written out: Batik's CSS parser reads {@code 5.000000e-02} as a
	 * length with the unit {@code e} and drops the declaration, and the shapes it made faint were drawn opaque
	 * black (2026-12-09, real-site round 31: Illustrator writes {@code .st0{opacity:5.000000e-02;}}, and the
	 * background of the Japan Institute of Life Insurance's page titles blacked out the title).
	 */
	static String plainNumbers(final String text) {
		if (text.indexOf('e') < 0 && text.indexOf('E') < 0) {
			return text;
		}
		// strings and references are names and stay as written (codex review 2026-12-09)
		final Matcher m = EXPONENT.matcher(text);
		StringBuilder out = null;
		while (m.find()) {
			if (m.group(1) == null) {
				continue;
			}
			if (out == null) {
				out = new StringBuilder(text.length());
			}
			m.appendReplacement(out, new BigDecimal(m.group(1)).stripTrailingZeros().toPlainString());
		}
		if (out == null) {
			return text;
		}
		m.appendTail(out);
		return out.toString();
	}

	/** As {@link #rewriteDeclarations(String)}, with the fill and stroke opacities the declarations multiply when they set none. */
	private static String rewriteDeclarations(final String written0, final double fillBase, final double strokeBase) {
		final String text = plainNumbers(written0);
		final List<String> decls = split(text);
		final Map<String, String> written = declarations(text);
		final Map<String, Double> products = new HashMap<String, Double>();
		final String[] rewritten = new String[decls.size()];
		boolean changed = false;
		for (int i = 0; i < decls.size(); ++i) {
			final String d = COMMENT.matcher(decls.get(i)).replaceAll(" ");
			final int colon = d.indexOf(':');
			if (colon < 0) {
				continue;
			}
			final String property = d.substring(0, colon).trim().toLowerCase(Locale.ROOT);
			final boolean writing = property.equals("writing-mode") || property.equals("text-orientation");
			final boolean display = property.equals("display");
			if (!writing && !display && opacityProperty(property) == null && !property.equals("lighting-color")
					&& !property.equals("color")) {
				continue;
			}
			String value = d.substring(colon + 1);
			final Matcher important = IMPORTANT.matcher(value);
			final boolean isImportant = important.matches();
			if (isImportant) {
				value = important.group(1);
			}
			if (display) {
				final String converted = svg11Display(value);
				if (converted != null) {
					rewritten[i] = "display:" + converted + (isImportant ? " !important" : "");
					changed = true;
				}
				continue;
			}
			if (writing) {
				final String suffix = isImportant ? " !important" : "";
				final String converted = property.equals("writing-mode") ? svg11WritingMode(value)
						: glyphOrientation(value);
				if (converted == null) {
					continue;
				}
				rewritten[i] = (property.equals("writing-mode") ? "writing-mode:" : "glyph-orientation-vertical:")
						+ converted + suffix;
				changed = true;
				continue;
			}
			final Color color = convert(property, value);
			if (color == null) {
				continue;
			}
			changed = true;
			if (color.value() == null) {
				rewritten[i] = "";
				continue;
			}
			final String suffix = isImportant ? " !important" : "";
			final StringBuilder out = new StringBuilder().append(property).append(':').append(color.value())
					.append(suffix);
			final String opacity = opacityProperty(property);
			if (color.alpha() < 1 && opacity != null) {
				final double base = opacity.equals("fill-opacity") ? fillBase
						: opacity.equals("stroke-opacity") ? strokeBase : 1;
				final double product = parseOpacity(written.get(opacity), base) * color.alpha();
				products.put(opacity, product);
				out.append(';').append(opacity).append(':').append(number(product)).append(suffix);
			}
			rewritten[i] = out.toString();
		}
		// Batik's parser stops at an identifier that starts with a hyphen and drops the whole sheet (2026-12-22,
		// measured round 115 of COPPER 4, goguardian.com: font-family:..., -apple-system, ... in the mockups' style
		// drew every panel black; cursor:-webkit-grab does the same). Looked for in what Batik is given, after the
		// colours above (light-dark(black, -webkit-link) is black). A font family is quoted (no such font, as
		// before); another value goes with its declaration
		for (int i = 0; i < decls.size(); ++i) {
			final String d = COMMENT.matcher(rewritten[i] != null ? rewritten[i] : decls.get(i)).replaceAll(" ");
			final int colon = d.indexOf(':');
			if (colon < 0 || hyphenIdent(d, colon + 1) < 0) {
				continue;
			}
			final String property = d.substring(0, colon).trim().toLowerCase(Locale.ROOT);
			if (property.equals("display") || property.startsWith("--")) {
				continue;
			}
			rewritten[i] = property.equals("font-family") || property.equals("font")
					? d.substring(0, colon + 1) + quoteHyphenIdents(d, colon + 1)
					: "";
			changed = true;
		}
		if (!changed) {
			return text;
		}
		final StringBuilder out = new StringBuilder(text.length() + 32);
		for (int i = 0; i < decls.size(); ++i) {
			String decl = rewritten[i] != null ? rewritten[i] : decls.get(i);
			if (rewritten[i] == null && !products.isEmpty()) {
				final String d = COMMENT.matcher(decl).replaceAll(" ");
				final int colon = d.indexOf(':');
				final Double product = colon < 0 ? null
						: products.get(d.substring(0, colon).trim().toLowerCase(Locale.ROOT));
				if (product != null) {
					final Matcher important = IMPORTANT.matcher(d.substring(colon + 1));
					decl = d.substring(0, colon).trim() + ':' + number(product)
							+ (important.matches() ? " !important" : "");
				}
			}
			if (i > 0) {
				out.append(';');
			}
			out.append(decl);
		}
		return out.toString();
	}

	/**
	 * The index of the first identifier from {@code from} that starts with one hyphen and a letter or an underscore
	 * ({@code -apple-system}, not {@code -1px}, {@code --a} or one in a string), or -1.
	 */
	static int hyphenIdent(final String text, final int from) {
		for (int i = from; i < text.length(); ++i) {
			final char c = text.charAt(i);
			if (c == '"' || c == '\'') {
				i = stringEnd(text, i);
			} else if (c == '(' && i >= 3 && text.regionMatches(true, i - 3, "url", 0, 3)) {
				// url(#-a) names an element; a quoted one may hold a parenthesis (fifth codex review)
				int j = i + 1;
				while (j < text.length() && Character.isWhitespace(text.charAt(j))) {
					++j;
				}
				if (j < text.length() && (text.charAt(j) == '"' || text.charAt(j) == '\'')) {
					j = stringEnd(text, j);
				}
				final int close = text.indexOf(')', Math.min(j, text.length()));
				i = close < 0 ? text.length() : close;
			} else if (c == '-' && i + 1 < text.length()
					&& (Character.isLetter(text.charAt(i + 1)) || text.charAt(i + 1) == '_' || text.charAt(i + 1) >= 0x80)
					&& (i == from || "#.-_".indexOf(text.charAt(i - 1)) < 0 && !identChar(text.charAt(i - 1)))
					&& !infinity(text, i)) {
				return i;
			}
		}
		return -1;
	}

	/** Whether the identifier at {@code i} is -infinity of calc() (not -InfinitySans: sixth codex review). */
	private static boolean infinity(final String text, final int i) {
		final int end = i + 9;
		return text.regionMatches(true, i, "-infinity", 0, 9)
				&& (end == text.length() || !identChar(text.charAt(end)) && "-_\\".indexOf(text.charAt(end)) < 0);
	}

	/** A letter, a digit or any character beyond ASCII (A·-B is one identifier: fifth codex review). */
	private static boolean identChar(final char c) {
		return Character.isLetterOrDigit(c) || c >= 0x80;
	}

	/** The text from {@code from} with each identifier {@link #hyphenIdent} finds in double quotes. */
	private static String quoteHyphenIdents(final String text, final int from) {
		final StringBuilder out = new StringBuilder();
		int copied = from;
		for (int i = hyphenIdent(text, from); i >= 0; i = hyphenIdent(text, copied)) {
			int end = i + 1;
			while (end < text.length()) {
				final char c = text.charAt(end);
				if (c == '\\' && end + 1 < text.length()) {
					// an escape: up to six hex digits and one white space, or one character (seventh codex review)
					int hex = end + 1;
					while (hex < text.length() && hex < end + 7 && Character.digit(text.charAt(hex), 16) >= 0) {
						++hex;
					}
					end = hex == end + 1 ? end + 2
							: hex < text.length() && Character.isWhitespace(text.charAt(hex)) ? hex + 1 : hex;
				} else if (identChar(c) || c == '-' || c == '_') {
					++end;
				} else {
					break;
				}
			}
			out.append(text, copied, i).append('"').append(text, i, end).append('"');
			copied = end;
		}
		return out.append(text, copied, text.length()).toString();
	}

	/** The declarations of a block, split at the semicolons outside parentheses, strings and comments. */
	static List<String> split(final String text) {
		final List<String> out = new ArrayList<String>();
		int depth = 0, start = 0;
		final int len = text.length();
		for (int i = 0; i < len; ++i) {
			final char c = text.charAt(i);
			if (c == '/' && i + 1 < len && text.charAt(i + 1) == '*') {
				final int end = text.indexOf("*/", i + 2);
				i = end < 0 ? len : end + 1;
			} else if (c == '"' || c == '\'') {
				i = stringEnd(text, i);
			} else if (c == '(') {
				++depth;
			} else if (c == ')') {
				depth = Math.max(0, depth - 1);
			} else if (c == ';' && depth == 0) {
				out.add(text.substring(start, i));
				start = i + 1;
			}
		}
		out.add(text.substring(Math.min(start, len)));
		return out;
	}
}
