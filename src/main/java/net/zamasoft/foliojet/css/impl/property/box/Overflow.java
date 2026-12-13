package net.zamasoft.foliojet.css.impl.property.box;

import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.OverflowMode;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.value.OverflowValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;

/**
 * Axis-specific primitives for overflow-x / overflow-y. The
 * {@code overflow} shorthand is expanded to both axes by
 * {@link net.zamasoft.foliojet.css.impl.property.shorthand.OverflowShorthand}.
 *
 * @author MIYABE Tatsuhiko
 */
public class Overflow extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO_X = new Overflow("overflow-x");
	public static final PrimitivePropertyInfo INFO_Y = new Overflow("overflow-y");

	/**
	 * Logical-axis {@code overflow-block} / {@code overflow-inline} (css-overflow-3,
	 * 2026-08-30).
	 *
	 * <p>
	 * For print, {@code hidden}/{@code scroll}/{@code auto} all mean "clip".
	 * Since {@link #get(CSSStyle)} ultimately merges the axes,
	 * <b>the mapping to physical axes via writing-mode is not considered</b>.
	 * The simplified rule clips if any of the four values is non-visible
	 * (as with the physical version, clipping cannot be enabled for only one axis).
	 * </p>
	 */
	public static final PrimitivePropertyInfo INFO_BLOCK = new Overflow("overflow-block");

	/** @see #INFO_BLOCK */
	public static final PrimitivePropertyInfo INFO_INLINE = new Overflow("overflow-inline");

	/**
	 * Collapses both axes into a single rendering mode.
	 *
	 * <p>
	 * Under CSS Overflow 3 computation rules, if one axis is non-visible, visible on the other
	 * computes to auto (clipping and non-clipping axes cannot be mixed).
	 * For print, hidden/scroll/auto all clip and are treated alike,
	 * so returns visible only when both axes are visible; otherwise returns
	 * the non-visible axis's mode.
	 * </p>
	 */
	public static OverflowMode get(CSSStyle style) {
		final OverflowMode x = strongest(((OverflowValue) style.get(INFO_X)).getOverflow(),
				((OverflowValue) style.get(INFO_INLINE)).getOverflow());
		final OverflowMode y = strongest(((OverflowValue) style.get(INFO_Y)).getOverflow(),
				((OverflowValue) style.get(INFO_BLOCK)).getOverflow());
		if (x == y) {
			return x;
		}
		if (x == OverflowMode.VISIBLE) {
			return y;
		}
		if (y == OverflowMode.VISIBLE) {
			return x;
		}
		// If both axes are non-visible but have different types, they all clip during rendering
		// and are equivalent. Prefer the stronger mode (hidden); clip with any of them computes to hidden (CSS Overflow 3).
		return (x == OverflowMode.HIDDEN || y == OverflowMode.HIDDEN || x == OverflowMode.CLIP
				|| y == OverflowMode.CLIP) ? OverflowMode.HIDDEN : x;
	}

	/**
	 * Which axes the box clips ({@link BlockParams#overflowAxes}): one axis when that one is {@code clip} and the
	 * other {@code visible}, which CSS Overflow 3 keeps visible (only hidden, scroll and auto turn the other axis'
	 * visible into auto), otherwise both. 2026-12-13, page-break sweep, docs.arduino.cc: the body's
	 * {@code overflow-x: clip} cut the page's content at its bottom edge too, and two lines at every page break (the
	 * content had {@code position: relative; top: 64px}) and the last lines were lost; Chrome clips the sides only.
	 */
	public static byte clipAxes(CSSStyle style) {
		final OverflowMode x = strongest(((OverflowValue) style.get(INFO_X)).getOverflow(),
				((OverflowValue) style.get(INFO_INLINE)).getOverflow());
		final OverflowMode y = strongest(((OverflowValue) style.get(INFO_Y)).getOverflow(),
				((OverflowValue) style.get(INFO_BLOCK)).getOverflow());
		if (x == OverflowMode.CLIP && y == OverflowMode.VISIBLE) {
			return BlockParams.OVERFLOW_X;
		}
		if (y == OverflowMode.CLIP && x == OverflowMode.VISIBLE) {
			return BlockParams.OVERFLOW_Y;
		}
		return BlockParams.OVERFLOW_BOTH;
	}

	/**
	 * Chooses the clipping mode from the physical and logical axes (2026-08-30).
	 * For print, everything except visible clips, so the non-visible value wins.
	 */
	private static OverflowMode strongest(final OverflowMode physical, final OverflowMode logical) {
		if (physical == OverflowMode.VISIBLE) {
			return logical;
		}
		if (logical == OverflowMode.VISIBLE || physical == logical) {
			return physical;
		}
		return (physical == OverflowMode.HIDDEN || logical == OverflowMode.HIDDEN || physical == OverflowMode.CLIP
				|| logical == OverflowMode.CLIP) ? OverflowMode.HIDDEN : physical;
	}

	private Overflow(String name) {
		super(name);
	}

	public Value getDefault(CSSStyle style) {
		return OverflowValue.VISIBLE_VALUE;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		if (value == OverflowValue.CLIP_VALUE) {
			// clip computes to hidden when another axis is scroll, auto or hidden (CSS Overflow 3 §3.1, 2026-10-10), so
			// that a child inherits hidden
			for (final PrimitivePropertyInfo other : new PrimitivePropertyInfo[] { INFO_X, INFO_Y, INFO_BLOCK,
					INFO_INLINE }) {
				if (other != this && style.get(other) instanceof OverflowValue o && o.getOverflow().isScrollContainer()) {
					return OverflowValue.HIDDEN_VALUE;
				}
			}
		}
		return value;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		final Value value = toValue(lu);
		if (value == null) {
			throw new PropertyException();
		}
		return value;
	}

	/**
	 * Converts one overflow keyword to a value. Returns null if it does not match.
	 */
	public static Value toValue(CssToken lu) {
		if (lu instanceof CssToken.Ident) {
			String ident = ((CssToken.Ident) lu).lower();
			switch (ident) {
			case "visible":
				return OverflowValue.VISIBLE_VALUE;
			case "hidden":
				return OverflowValue.HIDDEN_VALUE;
			case "clip":
				// clip (CSS Overflow 3) clips without scrolling: in print it paints as hidden does, but the box is not a
				// scroll container (OverflowMode.CLIP, 2026-10-10)
				return OverflowValue.CLIP_VALUE;
			case "scroll":
				return OverflowValue.SCROLL_VALUE;
			case "auto":
				return OverflowValue.AUTO_VALUE;
			}
		}
		return null;
	}

}
