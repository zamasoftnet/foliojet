package net.zamasoft.foliojet.css.value;

import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.property.container.ContainerType;
import net.zamasoft.foliojet.css.token.Unit;
import net.zamasoft.foliojet.css.util.ViewportUnits;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * A container query length, resolved at computed-value time against the nearest
 * eligible ancestor. The element itself is never its own query container.
 *
 * <p>Only inline-size containers are supported. We assume horizontal writing even
 * for vertical text: cqw and cqi use the same inline size, and cqh and cqb have
 * no eligible block-axis container. cqmin and cqmax compare the two axes.
 *
 * <p>CSS Containment 3 uses the small viewport for an axis without a container.
 * In paged media this is the configured page area. If the nearest container's
 * inline size estimate is unknown, we approximate it with the page area width
 * instead of searching past that container.
 *
 * @author MIYABE Tatsuhiko
 */
public final class ContainerRelativeLengthValue implements LengthValue {
	private final Unit unit;

	private final double value;

	private ContainerRelativeLengthValue(Unit unit, double value) {
		this.unit = unit;
		this.value = value;
	}

	public static ContainerRelativeLengthValue of(Unit unit, double value) {
		return new ContainerRelativeLengthValue(unit, value);
	}

	public AbsoluteLengthValue toAbsoluteLength(CSSStyle style) {
		final UserAgent ua = style.getUserAgent();
		return AbsoluteLengthValue.create(ua, this.value * unitLength(ua, style, this.unit));
	}

	/** One unit in points for both plain lengths and math. A null style means a parse-time estimate. */
	static double unitLength(UserAgent ua, CSSStyle style, Unit unit) {
		return switch (unit) {
		case CQW, CQI -> inlineUnit(ua, style);
		case CQH, CQB -> ViewportUnits.resolve(ua, Unit.VH, 1).getLength();
		case CQMIN -> Math.min(inlineUnit(ua, style), ViewportUnits.resolve(ua, Unit.VH, 1).getLength());
		case CQMAX -> Math.max(inlineUnit(ua, style), ViewportUnits.resolve(ua, Unit.VH, 1).getLength());
		default -> throw new IllegalArgumentException(unit.toString());
		};
	}

	private static double inlineUnit(UserAgent ua, CSSStyle style) {
		for (CSSStyle s = style == null ? null : style.getParentStyle(); s != null; s = s.getParentStyle()) {
			final CSSElement ce = s.getCSSElement();
			if (ce == null || ce.getQueryContainer() == null || ContainerType.get(s) != ContainerTypeValue.INLINE_SIZE) {
				continue;
			}
			final double inline = ce.getQueryContainer().inline();
			if (Double.isNaN(inline)) {
				break;
			}
			return inline / 100;
		}
		return ViewportUnits.resolve(ua, Unit.VW, 1).getLength();
	}

	/** Converts a right or bottom offset to an offset from the start edge. */
	public Value subtractedFromFull() {
		return CalcFontRelativeValue.fullMinus(this.unit, this.value);
	}

	public boolean isNegative() {
		return this.value < 0;
	}

	public boolean isZero() {
		return this.value == 0;
	}

	public String toString() {
		return this.value + this.unit.name().toLowerCase(java.util.Locale.ROOT);
	}
}
