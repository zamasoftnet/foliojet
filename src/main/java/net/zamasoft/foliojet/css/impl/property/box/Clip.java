package net.zamasoft.foliojet.css.impl.property.box;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.util.BoxValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.LengthValue;
import net.zamasoft.foliojet.css.value.PositionValue;
import net.zamasoft.foliojet.css.value.RectValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.ClipPathShape;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * CSS 2.1's {@code clip} ({@code auto} or {@code rect(top, right, bottom, left)}, the sides separated by commas or
 * spaces). It applies to absolutely positioned boxes ({@link #toShape}, 2026-11-28; until then it was read and not
 * used). A side written {@code auto} is the border box's edge (it was taken as 0, which made the right and bottom
 * edges the left and top).
 *
 * @author MIYABE Tatsuhiko
 */
public class Clip extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new Clip();

	private Clip() {
		super("clip");
	}

	public Value getDefault(CSSStyle style) {
		return KeywordValue.AUTO;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		if (!(value instanceof RectValue rect)) {
			return value;
		}
		// font-relative lengths to absolute ones here, where the element's font is known
		return new RectValue(absolute(rect.getTop(), style), absolute(rect.getRight(), style),
				absolute(rect.getBottom(), style), absolute(rect.getLeft(), style));
	}

	private static LengthValue absolute(final LengthValue side, final CSSStyle style) {
		return side == null ? null : (LengthValue) ValueUtils.emExToAbsoluteLength(side, style);
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		if (ValueUtils.isAuto(lu)) {
			return KeywordValue.AUTO;
		}
		if (lu instanceof CssToken.Func func && func.is("rect")) {
			final TokenStream params = func.argStream();
			final LengthValue top = toSide(ua, params);
			final LengthValue right = toSide(ua, params);
			final LengthValue bottom = toSide(ua, params);
			final LengthValue left = toSide(ua, params);
			return new RectValue(top, right, bottom, left);
		}
		throw new PropertyException(String.valueOf(lu));
	}

	/** One side: a length, or null for {@code auto}. */
	private static LengthValue toSide(UserAgent ua, TokenStream params) throws PropertyException {
		params.eatComma();
		final CssToken token = params.next();
		if (token == null) {
			throw new PropertyException("rectの値が不足しています");
		}
		if (ValueUtils.isAuto(token)) {
			return null;
		}
		final LengthValue length = ValueUtils.toLength(ua, token);
		if (length == null) {
			throw new PropertyException(String.valueOf(token));
		}
		return length;
	}

	/** The clip of an absolutely positioned box as a layout shape, null where {@code clip} does not apply. */
	public static ClipPathShape toShape(final CSSStyle style) {
		if (!(style.get(INFO) instanceof RectValue rect)) {
			return null;
		}
		final byte position = CSSPosition.get(style);
		if (position != PositionValue.ABSOLUTE && position != PositionValue.FIXED) {
			return null;
		}
		return new ClipPathShape.Rect(length(rect.getTop()), length(rect.getRight()), length(rect.getBottom()),
				length(rect.getLeft()));
	}

	private static net.zamasoft.foliojet.layout.box.params.Length length(final LengthValue side) {
		return side == null ? null : BoxValueUtils.toLength(side);
	}
}
