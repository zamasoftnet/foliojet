package net.zamasoft.foliojet.css.impl.property.box;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * {@code isolation: auto | isolate} (compositing-1 §3, added 2026-08-29).
 *
 * <p>
 * {@code isolate} creates a stacking context (2026-12-09, real-site round 26, malvernpanalytical.com: the hero's
 * {@code isolation: isolate} keeps its {@code z-index: -1} picture above its own dark background; without the
 * context the picture went behind the background, and the hero was an empty dark box). It does not make a group for
 * {@code mix-blend-mode}, which is applied to each drawing element (see {@link MixBlendMode}).
 * </p>
 */
public class Isolation extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new Isolation();

	/** Keyword value for {@code isolate}. */
	public static final Value ISOLATE = new Value() {
		@Override
		public String toString() {
			return "isolate";
		}
	};

	/** Whether {@code isolation: isolate} applies. */
	public static boolean isIsolate(final CSSStyle style) {
		return style.get(INFO) == ISOLATE;
	}

	protected Isolation() {
		super("isolation");
	}

	public Value getDefault(final CSSStyle style) {
		return KeywordValue.AUTO;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(final Value value, final CSSStyle style) {
		return value;
	}

	public Value parseValue(final TokenStream tokens, final UserAgent ua, final URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		if (lu instanceof CssToken.Ident ident && !tokens.hasNext()) {
			if (ident.is("auto")) {
				return KeywordValue.AUTO;
			}
			if (ident.is("isolate")) {
				return ISOLATE;
			}
		}
		throw new PropertyException();
	}
}
