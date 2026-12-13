package net.zamasoft.foliojet.css.impl.property.background;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * {@code background-position-y}. Sets only the Y component, one per layer of a multiple background
 * ({@link BackgroundLayers}).
 */
public class BackgroundPositionY extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new BackgroundPositionY();

	protected BackgroundPositionY() {
		super("background-position-y");
	}

	public Value getDefault(final CSSStyle style) {
		return PercentageValue.ZERO;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(final Value value, final CSSStyle style) {
		return BackgroundLayers.map(value, v -> ValueUtils.emExToAbsoluteLength(v, style));
	}

	@Override
	public PrimitivePropertyInfo getEffectiveInfo(final CSSStyle style) {
		return BackgroundPosition.INFO_Y;
	}

	public Value parseValue(final TokenStream tokens, final UserAgent ua, final URI uri) throws PropertyException {
		return BackgroundPosition.parseAxisValues(tokens, ua, false);
	}
}
