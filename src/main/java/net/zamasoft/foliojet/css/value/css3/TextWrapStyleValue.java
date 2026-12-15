package net.zamasoft.foliojet.css.value.css3;

import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;

/**
 * A CSS Text 4 {@code text-wrap-style} value (added on 2026-07-25).
 *
 * <p>
 * Supports {@code auto} (greedy), {@code pretty} (Knuth-Plass global optimization) and {@code balance}
 * (lines of even length, 2026-12-15). Accepts {@code stable} syntactically, but maps it
 * to {@link #AUTO_VALUE} (it only matters while text is edited).
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public enum TextWrapStyleValue implements Value {
	AUTO_VALUE(AbstractTextParams.TEXT_WRAP_STYLE_AUTO),

	PRETTY_VALUE(AbstractTextParams.TEXT_WRAP_STYLE_PRETTY),

	BALANCE_VALUE(AbstractTextParams.TEXT_WRAP_STYLE_BALANCE);

	private final byte textWrapStyle;

	private TextWrapStyleValue(byte textWrapStyle) {
		this.textWrapStyle = textWrapStyle;
	}

	public byte getTextWrapStyle() {
		return this.textWrapStyle;
	}

	public String toString() {
		switch (this.textWrapStyle) {
		case AbstractTextParams.TEXT_WRAP_STYLE_AUTO:
			return "auto";

		case AbstractTextParams.TEXT_WRAP_STYLE_PRETTY:
			return "pretty";

		case AbstractTextParams.TEXT_WRAP_STYLE_BALANCE:
			return "balance";

		default:
			throw new IllegalStateException();
		}
	}
}
