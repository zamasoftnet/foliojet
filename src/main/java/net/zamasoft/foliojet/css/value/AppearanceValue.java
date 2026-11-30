package net.zamasoft.foliojet.css.value;

/**
 * An appearance value (css-ui-4, 2026-12-01): {@code none}, or {@code auto} for the keywords that keep the native look
 * ({@code auto} and the compatibility keywords such as {@code menulist-button} and {@code textfield}).
 *
 * <p>
 * Only a checkbox or a radio button looks different: with {@code none} it is an ordinary box of its own CSS instead of
 * the internally drawn mark, and its {@code ::before} and {@code ::after} show, as in Chrome
 * ({@code StyleApplier}). The other controls are drawn from their CSS already.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public enum AppearanceValue implements Value {
	AUTO_VALUE(AppearanceValue.AUTO),

	NONE_VALUE(AppearanceValue.NONE);

	public static final byte AUTO = 0;

	public static final byte NONE = 1;

	private final byte appearance;

	private AppearanceValue(final byte appearance) {
		this.appearance = appearance;
	}

	public byte getAppearance() {
		return this.appearance;
	}

	public String toString() {
		return this.appearance == NONE ? "none" : "auto";
	}
}
