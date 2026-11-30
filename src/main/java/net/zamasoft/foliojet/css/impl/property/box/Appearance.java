package net.zamasoft.foliojet.css.impl.property.box;

import java.util.Map;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.KeywordPropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.value.AppearanceValue;

/**
 * appearance property (css-ui-4, 2026-12-01; {@code -webkit-appearance} and {@code -moz-appearance} are aliases). See
 * {@link AppearanceValue} for what it changes.
 *
 * @author MIYABE Tatsuhiko
 */
public class Appearance extends KeywordPropertyInfo {
	public static final PrimitivePropertyInfo INFO = new Appearance();

	public static byte get(final CSSStyle style) {
		return ((AppearanceValue) style.get(INFO)).getAppearance();
	}

	protected Appearance() {
		super("appearance", false, AppearanceValue.AUTO_VALUE, Map.ofEntries(Map.entry("none", AppearanceValue.NONE_VALUE),
				Map.entry("auto", AppearanceValue.AUTO_VALUE), Map.entry("menulist-button", AppearanceValue.AUTO_VALUE),
				Map.entry("textfield", AppearanceValue.AUTO_VALUE), Map.entry("button", AppearanceValue.AUTO_VALUE),
				Map.entry("checkbox", AppearanceValue.AUTO_VALUE), Map.entry("radio", AppearanceValue.AUTO_VALUE),
				Map.entry("listbox", AppearanceValue.AUTO_VALUE), Map.entry("menulist", AppearanceValue.AUTO_VALUE),
				Map.entry("meter", AppearanceValue.AUTO_VALUE), Map.entry("progress-bar", AppearanceValue.AUTO_VALUE),
				Map.entry("push-button", AppearanceValue.AUTO_VALUE), Map.entry("searchfield", AppearanceValue.AUTO_VALUE),
				Map.entry("slider-horizontal", AppearanceValue.AUTO_VALUE),
				Map.entry("square-button", AppearanceValue.AUTO_VALUE), Map.entry("textarea", AppearanceValue.AUTO_VALUE)));
	}
}
