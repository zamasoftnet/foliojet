package net.zamasoft.foliojet.css.impl.property.shorthand;

import java.net.URI;

import net.zamasoft.foliojet.css.property.AbstractShorthandPropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.property.ShorthandPropertyInfo;
import net.zamasoft.foliojet.css.util.BoxValueUtils;
import net.zamasoft.foliojet.css.util.FontValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.FontFamilyValue;
import net.zamasoft.foliojet.css.value.FontFeatureSettingsValue;
import net.zamasoft.foliojet.css.value.FontStyleValue;
import net.zamasoft.foliojet.css.value.FontPaletteValue;
import net.zamasoft.foliojet.css.value.FontVariantAlternatesValue;
import net.zamasoft.foliojet.css.value.FontVariantEastAsianValue;
import net.zamasoft.foliojet.css.value.FontVariantLigaturesValue;
import net.zamasoft.foliojet.css.value.FontVariantNumericValue;
import net.zamasoft.foliojet.css.value.FontVariantValue;
import net.zamasoft.foliojet.css.value.FontWeightValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontFamily;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontStyle;
import net.zamasoft.foliojet.css.impl.property.font.FontFeatureSettings;
import net.zamasoft.foliojet.css.impl.property.font.FontSize;
import net.zamasoft.foliojet.css.impl.property.font.FontPalette;
import net.zamasoft.foliojet.css.impl.property.font.FontVariantAlternates;
import net.zamasoft.foliojet.css.impl.property.font.FontVariantCaps;
import net.zamasoft.foliojet.css.impl.property.font.FontVariantEastAsian;
import net.zamasoft.foliojet.css.impl.property.font.FontVariantLigatures;
import net.zamasoft.foliojet.css.impl.property.font.FontVariantNumeric;
import net.zamasoft.foliojet.css.impl.property.font.FontWeight;
import net.zamasoft.foliojet.css.impl.property.font.LineHeight;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.ua.AbsoluteFontSize;

/**
 * @author MIYABE Tatsuhiko
 */
public class FontShorthand extends AbstractShorthandPropertyInfo {
	public static final ShorthandPropertyInfo INFO = new FontShorthand();

	protected FontShorthand() {
		super("font");
	}

	public void parseValues(TokenStream tokens, UserAgent ua, URI uri, Primitives primitives) throws PropertyException {
		KeywordValue global = tokens.globalKeyword();
		if (global != null) {
			primitives.set(CSSFontStyle.INFO, global);
			primitives.set(FontVariantCaps.INFO, global);
			primitives.set(FontWeight.INFO, global);
			primitives.set(FontSize.INFO, global);
			primitives.set(LineHeight.INFO, global);
			primitives.set(CSSFontFamily.INFO, global);
			primitives.set(FontFeatureSettings.INFO, global);
			primitives.set(FontVariantLigatures.INFO, global);
			primitives.set(FontVariantAlternates.INFO, global);
			primitives.set(FontVariantEastAsian.INFO, global);
			primitives.set(FontVariantNumeric.INFO, global);
			primitives.set(FontPalette.INFO, global);
			resetOutsideSyntax(primitives, global);
			return;
		} else if (tokens.peek() instanceof CssToken.Ident systemFont) {
			String ident = systemFont.lower();
			if (ident.equals("caption") || ident.equals("icon") || ident.equals("menu") || ident.equals("message-box")
					|| ident.equals("small-caption") || ident.equals("status-bar")) {
				tokens.next();
				if (tokens.hasNext()) {
					// A system font stands alone ("font: menu bogus" is invalid, as in Chrome; 2026-12-16)
					throw new PropertyException();
				}
				// Not very important.
				final FontFamilyValue defaultFamily = ua.getDefaultFontFamily();
				primitives.set(CSSFontStyle.INFO, FontStyleValue.NORMAL_VALUE);
				primitives.set(FontVariantCaps.INFO, FontVariantValue.NORMAL_VALUE);
				primitives.set(FontWeight.INFO, FontWeightValue.NORMAL_VALUE);
				primitives.set(FontSize.INFO,
						AbsoluteLengthValue.create(ua, ua.getFontSize(AbsoluteFontSize.MEDIUM)));
				primitives.set(LineHeight.INFO, KeywordValue.NORMAL);
				primitives.set(CSSFontFamily.INFO, defaultFamily);
				primitives.set(FontFeatureSettings.INFO, FontFeatureSettingsValue.NORMAL_VALUE);
				primitives.set(FontVariantLigatures.INFO, FontVariantLigaturesValue.NORMAL_VALUE);
				primitives.set(FontVariantAlternates.INFO, FontVariantAlternatesValue.NORMAL_VALUE);
				primitives.set(FontVariantEastAsian.INFO, FontVariantEastAsianValue.NORMAL_VALUE);
				primitives.set(FontVariantNumeric.INFO, FontVariantNumericValue.NORMAL_VALUE);
				primitives.set(FontPalette.INFO, FontPaletteValue.NORMAL_VALUE);
				resetOutsideSyntax(primitives, KeywordValue.INITIAL);
				return;
			}
		}

		FontStyleValue fontStyle = null;
		FontVariantValue fontVariant = null;
		FontWeightValue fontWeight = null;
		while (tokens.hasNext()) {
			final CssToken lu = tokens.peek();
			if (fontStyle == null) {
				fontStyle = FontValueUtils.toFontStyle(lu);
				if (fontStyle != null) {
					tokens.next();
					continue;
				}
			}
			if (fontVariant == null) {
				final FontVariantValue candidate = FontValueUtils.toFontVariant(lu);
				if (candidate == FontVariantValue.NORMAL_VALUE || candidate == FontVariantValue.SMALL_CAPS_VALUE) {
					fontVariant = candidate;
					tokens.next();
					continue;
				}
			}
			if (fontWeight == null) {
				fontWeight = FontValueUtils.toFontWeight(lu);
				if (fontWeight != null) {
					tokens.next();
					continue;
				}
			}
			break;
		}

		final Value fontSize;
		if (!tokens.hasNext() || (fontSize = FontValueUtils.toFontSize(ua, tokens.next())) == null) {
			throw new PropertyException("フォントサイズが未指定です");
		}

		if (!tokens.hasNext()) {
			throw new PropertyException("フォントファミリが未指定です");
		}

		Value lineHeight = null;
		if (tokens.eatSlash()) {
			if (!tokens.hasNext() || (lineHeight = BoxValueUtils.toLineHeight(ua, tokens.next())) == null) {
				throw new PropertyException("行高さが不正です");
			}
		}

		final FontFamilyValue fontFamily;
		if (!tokens.hasNext() || (fontFamily = FontValueUtils.toFontFamily(ua, tokens)) == null) {
			throw new PropertyException("フォントファミリが未指定です");
		}

		primitives.set(FontSize.INFO, fontSize);
		if (lineHeight == null) {
			lineHeight = LineHeight.INFO.getDefault(null);
		}
		primitives.set(LineHeight.INFO, lineHeight);
		if (fontStyle == null) {
			fontStyle = (FontStyleValue) CSSFontStyle.INFO.getDefault(null);
		}
		primitives.set(CSSFontStyle.INFO, fontStyle);
		if (fontVariant == null) {
			fontVariant = (FontVariantValue) FontVariantCaps.INFO.getDefault(null);
		}
		primitives.set(FontVariantCaps.INFO, fontVariant);
		if (fontWeight == null) {
			fontWeight = (FontWeightValue) FontWeight.INFO.getDefault(null);
		}
		primitives.set(FontWeight.INFO, fontWeight);
		primitives.set(CSSFontFamily.INFO, fontFamily);
		// css-fonts-4 §5.9: the font shorthand also resets font properties outside its syntax
		// to their initial values (font-palette was added in Level 4, 2026-08-30).
		primitives.set(FontFeatureSettings.INFO, FontFeatureSettingsValue.NORMAL_VALUE);
		primitives.set(FontVariantLigatures.INFO, FontVariantLigaturesValue.NORMAL_VALUE);
		primitives.set(FontVariantAlternates.INFO, FontVariantAlternatesValue.NORMAL_VALUE);
		primitives.set(FontVariantEastAsian.INFO, FontVariantEastAsianValue.NORMAL_VALUE);
		primitives.set(FontVariantNumeric.INFO, FontVariantNumericValue.NORMAL_VALUE);
		primitives.set(FontPalette.INFO, FontPaletteValue.NORMAL_VALUE);
		resetOutsideSyntax(primitives, KeywordValue.INITIAL);
	}

	/**
	 * The font properties this parser does not read that font still resets (2026-12-16: an earlier
	 * font-stretch: condensed or font-kerning: none survived a later font declaration; Chrome resets them).
	 */
	private static void resetOutsideSyntax(final Primitives primitives, final Value value) {
		primitives.set(net.zamasoft.foliojet.css.impl.property.font.FontStretch.INFO, value);
		primitives.set(net.zamasoft.foliojet.css.impl.property.font.FontKerning.INFO, value);
		primitives.set(net.zamasoft.foliojet.css.impl.property.font.FontVariationSettings.INFO, value);
	}

}
