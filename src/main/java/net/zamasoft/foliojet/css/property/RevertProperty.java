package net.zamasoft.foliojet.css.property;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;

/**
 * A declaration whose value is {@code revert} (css-cascade-4 §7.3.3, 2026-12-06): each longhand it covers goes back
 * to the value it had before the author's declarations, the user agent's (see {@link CSSStyle#revert}).
 *
 * <p>
 * Round 17 of the real-site test: Gravity Forms resets its form with
 * {@code :where(...) { all: unset; display: revert }}. Discarding the {@code revert} declaration left
 * {@code display: unset}, which made every element of the form inline, {@code <style>} and {@code <script>} too, and
 * their text was printed.
 * </p>
 */
public final class RevertProperty implements Property {
	/** The same declaration with {@code unset}: its entries are the longhands the declaration covers. */
	private final CompositeProperty longhands;

	RevertProperty(final CompositeProperty longhands) {
		this.longhands = longhands;
	}

	@Override
	public boolean isImportant() {
		return this.longhands.isImportant();
	}

	@Override
	public String getName() {
		return this.longhands.getName();
	}

	@Override
	public URI getURI() {
		return this.longhands.getURI();
	}

	@Override
	public boolean mayApply(final PrimitivePropertyInfo info) {
		return this.longhands.mayApply(info);
	}

	@Override
	public void applyProperty(final CSSStyle style) {
		final byte mode = this.isImportant() ? CSSStyle.MODE_IMPORTANT : CSSStyle.MODE_NORMAL;
		for (final CompositeProperty.Entry entry : this.longhands.getEntries()) {
			style.revert(entry.getPrimitivePropertyInfo().getEffectiveInfo(style), mode);
		}
	}

	@Override
	public String toString() {
		return this.getName() + ": revert" + (this.isImportant() ? " !important" : "");
	}
}
