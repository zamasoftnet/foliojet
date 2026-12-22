package net.zamasoft.foliojet.css.property;

import java.net.URI;

import net.zamasoft.foliojet.css.impl.property.font.CSSFontFamily;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontStyle;
import net.zamasoft.foliojet.css.impl.property.font.CSSUnicodeRange;
import net.zamasoft.foliojet.css.impl.property.font.Src;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.FontStyleValue;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * @author MIYABE Tatsuhiko
 */
public final class FontFacePropertySet extends PropertySet {
	private static final PropertySet INSTANCE = new FontFacePropertySet();

	private FontFacePropertySet() {
		// Descriptors for display during loading and metric adjustments (2026-08-29). Accept
		// and ignore them: they have no meaning for print, or actual font metrics are used.
		for (final String name : new String[] { "font-display", "size-adjust", "ascent-override",
				"descent-override", "line-gap-override", "font-variation-settings",
				"font-feature-settings", "font-named-instance" }) {
			put(new net.zamasoft.foliojet.css.property.IgnoredPropertyInfo(name));
		}
		// The font-stretch descriptor defines the face's width class (2026-08-29, FontFace.widthClass). The font-weight
		// descriptor takes a range of two weights (2026-12-01, FontFace.fontWeightMax)
		put(CSSFontFamily.INFO, Src.INFO, FontWeightDescriptor.INSTANCE, CSSUnicodeRange.INFO,
				net.zamasoft.foliojet.css.impl.property.font.FontStretch.INFO,
				net.zamasoft.foliojet.css.impl.property.font.FontVariationSettings.INFO);
		// Only the descriptor takes a range of oblique angles. Keep selecting the face as oblique.
		put(new AbstractPropertyInfo("font-style") {
			public Property parse(TokenStream tokens, UserAgent ua, URI uri, boolean important) throws PropertyException {
				if (tokens.size() != 3 || !tokens.eat("oblique")) {
					return CSSFontStyle.INFO.parse(tokens, ua, uri, important);
				}
				CSSFontStyle.parseObliqueAngle(tokens.next());
				CSSFontStyle.parseObliqueAngle(tokens.next());
				final CompositeProperty.Entry entry = new CompositeProperty.Entry(CSSFontStyle.INFO,
						FontStyleValue.OBLIQUE_VALUE);
				return new CompositeProperty(getName(), new CompositeProperty.Entry[] { entry }, uri, important);
			}
		});
	}

	public static PropertySet getInstance() {
		return INSTANCE;
	}
}
