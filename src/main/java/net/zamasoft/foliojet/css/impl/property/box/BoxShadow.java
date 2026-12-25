package net.zamasoft.foliojet.css.impl.property.box;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.LengthValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.css3.BoxShadowValue;
import net.zamasoft.foliojet.css.value.css3.BoxShadowValue.Shadow;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.paint.Color;

/**
 * box-shadow property (CSS Backgrounds 3 §7, 2026-08-29).
 *
 * <p>
 * Syntax: {@code none | <shadow>#},
 * {@code <shadow> = inset? && <length>{2,4} && <color>?}. Lengths are ordered as
 * offset-x, offset-y, blur-radius, spread-radius. Reject negative blur radii.
 * Discard the shadow itself when the color is transparent (as with text-shadow).
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public class BoxShadow extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new BoxShadow();

	/**
	 * Returns the sequence of shadows as used values. Null if there are no shadows. The first shadow is frontmost.
	 */
	public static net.zamasoft.foliojet.layout.box.params.BoxShadow[] get(CSSStyle style) {
		final BoxShadowValue value = (BoxShadowValue) style.get(INFO);
		final Shadow[] src = value.getShadows();
		if (src.length == 0) {
			return null;
		}
		final net.zamasoft.foliojet.layout.box.params.BoxShadow[] shadows = new net.zamasoft.foliojet.layout.box.params.BoxShadow[src.length];
		for (int i = 0; i < src.length; ++i) {
			final Shadow s = src[i];
			// A color-mix() with currentcolor too (codex review, 2026-12-10: the shadow was mixed with black)
			final Color color = s.color == null ? CSSColor.get(style)
					: net.zamasoft.foliojet.css.value.CurrentColorFunctionValue.colorOf(s.color, CSSColor.get(style));
			shadows[i] = new net.zamasoft.foliojet.layout.box.params.BoxShadow(toLength(s.x, style),
					toLength(s.y, style), toLength(s.blur, style), toLength(s.spread, style), color, s.inset);
		}
		return shadows;
	}

	private static double toLength(LengthValue value, CSSStyle style) {
		if (value == null) {
			return 0;
		}
		return ((AbsoluteLengthValue) ValueUtils.emExToAbsoluteLength(value, style)).getLength();
	}

	protected BoxShadow() {
		super("box-shadow");
	}

	public Value getDefault(CSSStyle style) {
		return BoxShadowValue.NONE;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return value;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		if (ValueUtils.isNone(tokens.peek())) {
			tokens.next();
			if (tokens.hasNext()) {
				throw new PropertyException();
			}
			return BoxShadowValue.NONE;
		}
		final List<Shadow> shadows = new ArrayList<Shadow>();
		for (final TokenStream part : tokens.splitComma()) {
			final Shadow shadow = parseShadow(part, ua);
			if (shadow != null) {
				shadows.add(shadow);
			}
		}
		return BoxShadowValue.create(shadows.toArray(new Shadow[shadows.size()]));
	}

	/**
	 * Parses one shadow. A transparent shadow is null (it would be invisible if drawn).
	 */
	private static Shadow parseShadow(TokenStream tokens, UserAgent ua) throws PropertyException {
		final LengthValue[] lengths = new LengthValue[4];
		int count = 0;
		// Lengths must be consecutive (stop if interrupted by a color or inset).
		boolean lengthsClosed = false;
		boolean colorSeen = false;
		Value color = null;
		boolean inset = false;
		while (tokens.hasNext()) {
			final CssToken lu = tokens.next();
			if (lu instanceof CssToken.Ident ident && ident.lower().equals("inset")) {
				if (inset) {
					throw new PropertyException();
				}
				inset = true;
				if (count > 0) {
					lengthsClosed = true;
				}
				continue;
			}
			final LengthValue length = ValueUtils.toLength(ua, lu);
			if (length != null) {
				if (lengthsClosed || count >= 4) {
					throw new PropertyException();
				}
				// The blur radius (third value) cannot be negative.
				if (count == 2 && length.isNegative()) {
					throw new PropertyException();
				}
				lengths[count++] = length;
				continue;
			}
			if (colorSeen) {
				throw new PropertyException();
			}
			final Value parsed = ColorValueUtils.isTransparent(lu) ? KeywordValue.TRANSPARENT
					: ColorValueUtils.toColorOrCurrent(ua, lu);
			if (parsed == null) {
				throw new PropertyException();
			}
			colorSeen = true;
			// Resolve currentColor in get(), just like an omitted color.
			color = parsed == KeywordValue.DEFAULT ? null : parsed;
			lengthsClosed = count > 0;
		}
		if (count < 2) {
			throw new PropertyException();
		}
		if (color == KeywordValue.TRANSPARENT) {
			return null;
		}
		return new Shadow(lengths[0], lengths[1], lengths[2], lengths[3], (ColorValue) color, inset);
	}
}
