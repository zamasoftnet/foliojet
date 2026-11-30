package net.zamasoft.foliojet.css.impl.property.box;

import java.util.Map;

import net.zamasoft.foliojet.css.property.KeywordPropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.value.KeywordValue;

/**
 * forced-color-adjust property (css-color-adjust-1, 2026-12-01). Paper has no forced colors, so it changes nothing; it
 * is read so that {@code @supports (forced-color-adjust: preserve-parent-color)} holds as in Chrome. BBC's pages color
 * their logos with LinkText in browsers without it, blue where Chrome's are black.
 *
 * @author MIYABE Tatsuhiko
 */
public class ForcedColorAdjust extends KeywordPropertyInfo {
	public static final PrimitivePropertyInfo INFO = new ForcedColorAdjust();

	protected ForcedColorAdjust() {
		super("forced-color-adjust", true, KeywordValue.AUTO, Map.of("auto", KeywordValue.AUTO, "none",
				KeywordValue.NONE, "preserve-parent-color", KeywordValue.AUTO));
	}
}
