package net.zamasoft.foliojet.css.property;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.CompositeProperty.Entry;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;

/**
 * A composite property.
 *
 * @author MIYABE Tatsuhiko
 *          07:03:19Z miyabe $
 */
public abstract class AbstractCompositePrimitivePropertyInfo extends AbstractPropertyInfo
		implements PrimitivePropertyInfo {

	protected AbstractCompositePrimitivePropertyInfo(String name) {
		super(name);
	}

	protected abstract PrimitivePropertyInfo[] getPrimitives();

	protected abstract Entry[] parseValues(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException;

	public final Property parse(TokenStream tokens, UserAgent ua, URI uri, boolean important)
			throws PropertyException {
		Entry[] entries;
		KeywordValue global = tokens.globalKeyword();
		if (global != null) {
			// inherit / initial / unset (resolved by CSSStyle.get)
			PrimitivePropertyInfo[] primitives = this.getPrimitives();
			entries = new Entry[primitives.length];
			for (int i = 0; i < entries.length; ++i) {
				entries[i] = new Entry(primitives[i], global);
			}
		} else {
			entries = this.parseValues(tokens, ua, uri);
			requireEnd(tokens);
		}
		return new CompositeProperty(this.getName(), entries, uri, important);
	}

	public PrimitivePropertyInfo getEffectiveInfo(CSSStyle style) {
		return this;
	}
}