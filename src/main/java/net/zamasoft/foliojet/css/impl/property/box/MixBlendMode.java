package net.zamasoft.foliojet.css.impl.property.box;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.paint.BlendMode;

/**
 * {@code mix-blend-mode} (compositing-1 §4, added 2026-08-29).
 *
 * <p>
 * Defaults to {@code normal} and is not inherited. Accepts 16 blend modes and passes them to
 * pdfg2d's {@code GC.setBlendMode} during rendering ({@code /BM} in PDF ExtGState).
 * </p>
 *
 * <p>
 * A non-normal mode creates a stacking context. Drawer blends its contents with the backdrop
 * as one group (2026-12-20). Only outputs without group support use the nearest ancestor's
 * mode as a fallback for individual drawing operations.
 * </p>
 */
public class MixBlendMode extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new MixBlendMode();

	/** The element's own mode and the per-operation fallback (2026-12-20). */
	public record BlendModeValue(BlendMode mode, BlendMode fallback) implements Value {
		public BlendModeValue(final BlendMode mode) {
			this(mode, mode);
		}

		@Override
		public String toString() {
			return this.mode.cssName;
		}
	}

	private static final BlendModeValue NORMAL = new BlendModeValue(BlendMode.NORMAL);

	/**
	 * Parses one {@code <blend-mode>}. Background layer blending uses the same keyword set,
	 * so value conversion is shared here.
	 */
	public static BlendMode parseBlendMode(final CssToken token) {
		if (token instanceof CssToken.Ident ident) {
			return BlendMode.fromCssName(ident.lower());
		}
		return null;
	}

	public static BlendMode get(final CSSStyle style) {
		return getValue(style).mode();
	}

	public static BlendModeValue getValue(final CSSStyle style) {
		return (BlendModeValue) style.get(INFO);
	}

	protected MixBlendMode() {
		super("mix-blend-mode");
	}

	public Value getDefault(final CSSStyle style) {
		return NORMAL;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(final Value value, final CSSStyle style) {
		final CSSStyle parent = style.getParentStyle();
		if (parent == null || ((BlendModeValue) value).mode() != BlendMode.NORMAL) {
			return value;
		}
		final BlendModeValue inherited = getValue(parent);
		return inherited.mode() == BlendMode.NORMAL ? inherited : new BlendModeValue(BlendMode.NORMAL, inherited.mode());
	}

	public Value parseValue(final TokenStream tokens, final UserAgent ua, final URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		final BlendMode mode = parseBlendMode(lu);
		if (mode != null && !tokens.hasNext()) {
			return mode == BlendMode.NORMAL ? NORMAL : new BlendModeValue(mode);
		}
		throw new PropertyException();
	}
}
