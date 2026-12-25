package net.zamasoft.foliojet.css.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.value.ColorValue;

/**
 * Relative colors (CSS Color 5): {@code oklch(from <color> l c calc(h + 180) / 50%)}. The origin color is converted to
 * the function's own color space, the channel keywords ({@code l}, {@code c}, {@code h}, {@code alpha} ...) become its
 * numbers, inside math functions too, and the result is read as the same function without {@code from}. An alpha that
 * is not written is the origin's.
 *
 * <p>
 * 2026-12-25, measured round 116 of COPPER 4, ihi.org: the site's palette is {@code --ihi-color-navy: oklch(from
 * #004565 l c h)} and its lighter and darker steps, every declaration with one was dropped, and the white text of the
 * dark sections and of the footer printed on white.
 * </p>
 */
final class RelativeColor {
	/** The color functions that take {@code from}, by the names of their channels. */
	private static final Map<String, List<String>> CHANNELS = Map.ofEntries(Map.entry("rgb", List.of("r", "g", "b")),
			Map.entry("rgba", List.of("r", "g", "b")), Map.entry("hsl", List.of("h", "s", "l")),
			Map.entry("hsla", List.of("h", "s", "l")), Map.entry("hwb", List.of("h", "w", "b")),
			Map.entry("lab", List.of("l", "a", "b")), Map.entry("lch", List.of("l", "c", "h")),
			Map.entry("oklab", List.of("l", "a", "b")), Map.entry("oklch", List.of("l", "c", "h")));

	private static final Set<String> XYZ_SPACES = Set.of("xyz", "xyz-d50", "xyz-d65");

	/** The chromas below which a hue is noise of the conversion, in oklch and in lch (CSS Color 4, sample code). */
	private static final double OKLCH_ACHROMATIC = 0.000004, LCH_ACHROMATIC = 0.0015;

	private RelativeColor() {
		// utility
	}

	/** The token of the origin color, {@code null} when the function is not a relative color. */
	static CssToken origin(final CssToken.Func func) {
		final List<CssToken> args = func.args();
		return args.size() > 2 && args.get(0) instanceof CssToken.Ident from && from.is("from")
				&& (func.is("color") || CHANNELS.containsKey(func.name().toLowerCase(Locale.ROOT))) ? args.get(1) : null;
	}

	/**
	 * @return the function with the origin's channels in place of the keywords, {@code null} for a color space not
	 *         handled
	 */
	static CssToken.Func absolute(final CssToken.Func func, final ColorValue origin) {
		String space = func.name().toLowerCase(Locale.ROOT);
		List<String> names = CHANNELS.get(space);
		final List<CssToken> args = new ArrayList<>(func.args().subList(2, func.args().size()));
		if (names == null) {
			if (!(args.get(0) instanceof CssToken.Ident ident)) {
				return null;
			}
			space = ident.name().toLowerCase(Locale.ROOT);
			names = XYZ_SPACES.contains(space) ? List.of("x", "y", "z") : List.of("r", "g", "b");
		}
		final double[] channels = channels(space, origin);
		if (channels == null) {
			return null;
		}
		final Map<String, Double> values = Map.of(names.get(0), channels[0], names.get(1), channels[1], names.get(2),
				channels[2], "alpha", (double) origin.getAlpha());
		final List<CssToken> replaced = replace(args, values);
		if (origin.getAlpha() < 1 && !args.contains(CssToken.Op.SLASH)) {
			replaced.add(CssToken.Op.SLASH);
			replaced.add(new CssToken.Num(origin.getAlpha(), false));
		}
		return new CssToken.Func(func.name(), replaced);
	}

	private static List<CssToken> replace(final List<CssToken> tokens, final Map<String, Double> values) {
		final List<CssToken> replaced = new ArrayList<>(tokens.size() + 2);
		for (final CssToken token : tokens) {
			if (token instanceof CssToken.Ident ident) {
				final Double value = values.get(ident.name().toLowerCase(Locale.ROOT));
				replaced.add(value == null ? token : new CssToken.Num(value, false));
			} else if (token instanceof CssToken.Func func) {
				replaced.add(new CssToken.Func(func.name(), replace(func.args(), values)));
			} else {
				replaced.add(token);
			}
		}
		return replaced;
	}

	/** The channels of a color as numbers in the scale the function takes them. */
	private static double[] channels(final String space, final ColorValue color) {
		final double r = color.getRed(), g = color.getGreen(), b = color.getBlue();
		switch (space) {
		case "rgb":
		case "rgba":
			return new double[] { r * 255, g * 255, b * 255 };
		case "hsl":
		case "hsla": {
			final double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
			final double light = (max + min) / 2;
			final double saturation = max == min ? 0 : (max - light) / Math.min(light, 1 - light);
			return new double[] { hue(r, g, b), saturation * 100, light * 100 };
		}
		case "hwb":
			return new double[] { hue(r, g, b), Math.min(r, Math.min(g, b)) * 100, (1 - Math.max(r, Math.max(g, b))) * 100 };
		case "lch":
			return polar(ColorValueUtils.toMixSpace(space, color), LCH_ACHROMATIC);
		case "oklch":
			return polar(ColorValueUtils.toMixSpace(space, color), OKLCH_ACHROMATIC);
		default:
			// srgb, srgb-linear, the xyz spaces, lab and oklab
			return ColorValueUtils.toMixSpace(space, color);
		}
	}

	/** The hue of hsl() and hwb() in degrees, 0 for a gray. */
	private static double hue(final double r, final double g, final double b) {
		final double max = Math.max(r, Math.max(g, b)), d = max - Math.min(r, Math.min(g, b));
		if (d == 0) {
			return 0;
		}
		final double sixth = max == r ? (g - b) / d + (g < b ? 6 : 0) : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
		return sixth * 60;
	}

	private static double[] polar(final double[] lab, final double achromatic) {
		final double chroma = Math.hypot(lab[1], lab[2]);
		if (chroma <= achromatic) {
			return new double[] { lab[0], 0, 0 };
		}
		final double hue = Math.toDegrees(Math.atan2(lab[2], lab[1]));
		return new double[] { lab[0], chroma, hue < 0 ? hue + 360 : hue };
	}
}
