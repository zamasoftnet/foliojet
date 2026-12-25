package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.geom.AffineTransform;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.w3c.dom.Element;

/**
 * The CSS {@code transform} and {@code transform-origin} of an element's style attribute, as the transform attribute
 * that Batik (SVG 1.1) reads (2026-12-25, measured round 118: pff.com places the 41 points of a scatter chart with
 * {@code style="transform: translate(649.158px, 53.5385px)"}, and all of them were drawn at the origin).
 *
 * <p>
 * The reference box is the view box: the origin is 0 0 unless given, and percentages are of the size of the viewBox.
 * Left alone, with the element's own attribute: values not read here (calc(), font-relative lengths), and an origin or a
 * percentage of the element's own box ({@code transform-box: fill-box}), which is not known before the element is drawn.
 * </p>
 */
final class SvgTransform {
	/** The elements with a transform attribute. */
	private static final Set<String> ELEMENTS = Set.of("g", "a", "path", "rect", "circle", "ellipse", "line", "polyline",
			"polygon", "text", "image", "use", "switch", "foreignObject");

	private static final Pattern FUNCTION = Pattern.compile("\\s*([a-zA-Z0-9]+)\\(([^()]*)\\)\\s*");
	private static final Pattern NUMBER = Pattern
			.compile("([-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?)([a-zA-Z]*|%)");

	private SvgTransform() {
		// unused
	}

	/** Whether the element takes a transform. */
	static boolean applies(final String name) {
		return ELEMENTS.contains(name);
	}

	/** The declared transform as the value of the attribute; empty for none, null for one that is not read. */
	static String attribute(final Element e, final String transform, final String origin, final String box) {
		final String text = transform.trim();
		if (text.equalsIgnoreCase("none")) {
			return "";
		}
		final double[] size = viewSize(e);
		final boolean ownBox = box != null && !box.trim().equalsIgnoreCase("view-box");
		if (ownBox && text.indexOf('%') >= 0) {
			return null;
		}
		final AffineTransform at = new AffineTransform();
		final Matcher m = FUNCTION.matcher(text);
		int end = 0;
		while (m.find() && m.start() == end) {
			end = m.end();
			if (!concatenate(at, m.group(1).toLowerCase(Locale.ROOT), m.group(2).trim().split("\\s*,\\s*"), size)) {
				return null;
			}
		}
		if (end == 0 || end != text.length()) {
			return null;
		}
		if (ownBox) {
			// Its origin is a point of the element's own box, which is not known here; a translation has none
			if ((at.getType() & ~AffineTransform.TYPE_TRANSLATION) != 0) {
				return null;
			}
		} else if (origin != null) {
			final double[] point = origin(origin.trim().toLowerCase(Locale.ROOT).split("\\s+"), size);
			if (point == null) {
				return null;
			}
			at.preConcatenate(AffineTransform.getTranslateInstance(point[0], point[1]));
			at.translate(-point[0], -point[1]);
		}
		final double[] a = new double[6];
		at.getMatrix(a);
		return "matrix(" + a[0] + " " + a[1] + " " + a[2] + " " + a[3] + " " + a[4] + " " + a[5] + ")";
	}

	private static boolean concatenate(final AffineTransform at, final String name, final String[] args,
			final double[] size) {
		final double[] v = new double[args.length];
		for (int i = 0; i < v.length; ++i) {
			v[i] = switch (name) {
			case "translate", "translate3d", "translatex" -> length(args[i], size[Math.min(i, 1)]);
			case "translatey" -> length(args[i], size[1]);
			case "rotate", "rotatez", "skew", "skewx", "skewy" -> angle(args[i]);
			default -> value(args[i], "");
			};
			if (Double.isNaN(v[i])) {
				return false;
			}
		}
		switch (name) {
		case "translate", "translate3d" -> at.translate(v[0], v.length > 1 ? v[1] : 0);
		case "translatex" -> at.translate(v[0], 0);
		case "translatey" -> at.translate(0, v[0]);
		case "scale", "scale3d" -> at.scale(v[0], v.length > 1 ? v[1] : v[0]);
		case "scalex" -> at.scale(v[0], 1);
		case "scaley" -> at.scale(1, v[0]);
		case "rotate", "rotatez" -> at.rotate(v[0]);
		case "skew" -> at.concatenate(
				new AffineTransform(1, v.length > 1 ? Math.tan(v[1]) : 0, Math.tan(v[0]), 1, 0, 0));
		case "skewx" -> at.concatenate(new AffineTransform(1, 0, Math.tan(v[0]), 1, 0, 0));
		case "skewy" -> at.concatenate(new AffineTransform(1, Math.tan(v[0]), 0, 1, 0, 0));
		case "matrix" -> {
			if (v.length != 6) {
				return false;
			}
			at.concatenate(new AffineTransform(v));
		}
		default -> {
			return false;
		}
		}
		return true;
	}

	/** The transform-origin (two values, or one and center), or null. */
	private static double[] origin(final String[] parts, final double[] size) {
		final boolean swapped = parts[0].equals("top") || parts[0].equals("bottom")
				|| parts.length > 1 && (parts[1].equals("left") || parts[1].equals("right"));
		final String first = parts.length > 1 ? parts[1] : "center";
		final double x = place(swapped ? first : parts[0], "left", "right", size[0]);
		final double y = place(swapped ? parts[0] : first, "top", "bottom", size[1]);
		return Double.isNaN(x) || Double.isNaN(y) ? null : new double[] { x, y };
	}

	private static double place(final String text, final String start, final String end, final double size) {
		return text.equals(start) ? 0 : text.equals("center") ? size / 2 : text.equals(end) ? size : length(text, size);
	}

	private static double length(final String text, final double size) {
		final double percent = value(text, "%");
		return Double.isNaN(percent) ? value(text, "px") : percent * size / 100;
	}

	private static double angle(final String text) {
		for (final String[] unit : new String[][] { { "deg", "360" }, { "turn", "1" }, { "grad", "400" } }) {
			final double value = value(text, unit[0]);
			if (!Double.isNaN(value)) {
				return value * 2 * Math.PI / Double.parseDouble(unit[1]);
			}
		}
		return value(text, "rad");
	}

	/** A number of the unit, or 0 without one; NaN otherwise. */
	private static double value(final String text, final String unit) {
		final Matcher m = NUMBER.matcher(text);
		if (!m.matches()) {
			return Double.NaN;
		}
		final double value = Double.parseDouble(m.group(1));
		return m.group(2).equalsIgnoreCase(unit) || value == 0 && m.group(2).isEmpty() ? value : Double.NaN;
	}

	/** The size of the nearest viewport in its user units; 0 when it is not written. */
	private static double[] viewSize(final Element e) {
		for (org.w3c.dom.Node n = e.getParentNode(); n instanceof Element svg; n = n.getParentNode()) {
			if (!"svg".equals(svg.getLocalName() == null ? svg.getNodeName() : svg.getLocalName())) {
				continue;
			}
			final String[] box = svg.getAttributeNS(null, "viewBox").trim().split("[\\s,]+");
			final double[] size = new double[2];
			for (int i = 0; i < 2; ++i) {
				final String text = box.length == 4 ? box[2 + i] : svg.getAttributeNS(null, i == 0 ? "width" : "height");
				final double plain = value(text.trim(), "");
				size[i] = Double.isNaN(plain) ? value(text.trim(), "px") : plain;
				if (Double.isNaN(size[i])) {
					size[i] = 0;
				}
			}
			return size;
		}
		return new double[2];
	}
}
