package net.zamasoft.foliojet.css.impl.property.font;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.util.FontValueUtils;
import net.zamasoft.foliojet.css.value.FontStyleValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.font.FontStyle.Style;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;

/**
 * @author MIYABE Tatsuhiko
 */
public class CSSFontStyle extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new CSSFontStyle();

	public static Style get(CSSStyle style) {
		return ((FontStyleValue) style.get(INFO)).getFontStyle();
	}

	protected CSSFontStyle() {
		super("font-style");
	}

	public Value getDefault(CSSStyle style) {
		return FontStyleValue.NORMAL_VALUE;
	}

	public boolean isInherited() {
		return true;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return value;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		final FontStyleValue fontStyle = FontValueUtils.toFontStyle(lu);
		if (fontStyle == null) {
			throw new PropertyException();
		}
		// Font selection distinguishes oblique, but does not use the angle.
		if (fontStyle == FontStyleValue.OBLIQUE_VALUE && tokens.hasNext()) {
			parseObliqueAngle(tokens.next());
		}
		return fontStyle;
	}

	public static void parseObliqueAngle(CssToken token) throws PropertyException {
		final Double angle = ColorValueUtils.toAngleRadians(token);
		if (angle == null || Math.abs(angle) > Math.PI / 2) {
			throw new PropertyException();
		}
	}
}
