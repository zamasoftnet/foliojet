package net.zamasoft.foliojet.css.impl.property.background;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractCompositePrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.CompositeProperty.Entry;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.BoxValueUtils;
import net.zamasoft.foliojet.css.util.CalcValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.CalcFontRelativeValue;
import net.zamasoft.foliojet.css.value.CalcLengthValue;
import net.zamasoft.foliojet.css.value.ContainerRelativeLengthValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.RelativeLengthValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.Offset;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;

/**
 * <a href="http://www.w3.org/TR/CSS21/colors.html#propdef-background-position">
 * background-position property </a>.
 * <p>
 * 2026-07-20: Removed the x/y axis swap in vertical writing when
 * {@code -cssj-direction-mode} was abolished (real-world CSS/browsers have no such behavior).
 * background-position always uses physical coordinates.
 * </p>
 * <p>
 * 2026-08-27: Rewrote the &lt;position&gt; grammar completely. Added sharing with object-position
 * (derived properties replace the targets via {@code getPrimitives()}),
 * &lt;length-percentage&gt; such as calc(), three/four-value edge-keyword + offset syntax
 * (e.g. {@code right 10px bottom 20px}; offsets from the edge collapse into MIXED values
 * such as {@code 100% - 10px}), and center as the second component for a single value (css-values-4).
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public class BackgroundPosition extends AbstractCompositePrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO_X = new BackgroundPosition();

	public static final PrimitivePropertyInfo INFO_Y = new BackgroundPosition();

	private static final PrimitivePropertyInfo[] PRIMITIVES = { INFO_X, INFO_Y };

	public static Offset get(CSSStyle style) {
		return get(style, 0);
	}

	/** The position of a layer of a multiple background ({@link BackgroundLayers}). */
	public static Offset get(CSSStyle style, int layer) {
		return BoxValueUtils.toOffset(BackgroundLayers.at(style.get(INFO_X), layer),
				BackgroundLayers.at(style.get(INFO_Y), layer));
	}

	/** Whether the property takes one value per background layer (mask- and object-position have one). */
	private boolean layered() {
		return this.getPrimitives() == PRIMITIVES;
	}

	protected BackgroundPosition() {
		this("background-position");
	}

	/** For derived properties such as object-position that use the same &lt;position&gt; grammar. */
	protected BackgroundPosition(String name) {
		super(name);
	}

	public Value getDefault(CSSStyle style) {
		return PercentageValue.ZERO;
	}

	public boolean isInherited() {
		return false;
	}

	protected PrimitivePropertyInfo[] getPrimitives() {
		return PRIMITIVES;
	}

	/**
	 * Resolve relative units, retaining any percentage of the space left after sizing the image.
	 */
	public Value getComputedValue(Value value, CSSStyle style) {
		return BackgroundLayers.map(value, v -> ValueUtils.emExToAbsoluteLength(v, style));
	}

	/**
	 * Public entry point for passing &lt;position&gt; tokens from shorthands
	 * ({@code background} and {@code mask}) (2026-08-29). Also resolves four-value syntax
	 * ({@code right 10px bottom 20px}).
	 */
	public Entry[] parsePositionValues(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		return this.parseValues(tokens, ua, uri);
	}

	protected Entry[] parseValues(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		// Choose the target primitives via getPrimitives() so derived properties
		// (object-position) can also use this.
		final PrimitivePropertyInfo infoX = this.getPrimitives()[0];
		final PrimitivePropertyInfo infoY = this.getPrimitives()[1];
		if (tokens.isInherit()) {
			return new Entry[] { new Entry(infoX, KeywordValue.INHERIT), new Entry(infoY, KeywordValue.INHERIT) };
		}
		{
			// One position per layer of a multiple background (2026-11-29; each layer its own since 2026-12-14,
			// BackgroundLayers). The comma ended the reading and the declaration was dropped: Sapporo City's
			// "left calc(50% + 172px) bottom, left bottom 4px" put its icons at the top left.
			final java.util.List<TokenStream> layers = tokens.splitComma();
			if (layers.isEmpty()) {
				throw new PropertyException();
			}
			if (layers.size() > 1 && this.layered()) {
				return BackgroundLayers.parseLayers(layers, layer -> this.parseValues(layer, ua, uri));
			}
			if (layers.size() > 1) {
				// object-position and mask-position: the first one
				Entry[] first = null;
				for (final TokenStream layer : layers) {
					final Entry[] entries = this.parseValues(layer, ua, uri);
					if (first == null) {
						first = entries;
					}
				}
				return first;
			}
			tokens = layers.get(0);
		}

		// Read up to four components (keywords or <length-percentage>).
		final String[] kw = new String[4];
		final Value[] val = new Value[4];
		int n = 0;
		for (CssToken token = tokens.next(); token != null; token = tokens.next()) {
			if (n >= 4) {
				throw new PropertyException();
			}
			if (token instanceof CssToken.Ident ident) {
				final String k = ident.lower();
				if (!(k.equals("left") || k.equals("right") || k.equals("top") || k.equals("bottom")
						|| k.equals("center"))) {
					throw new PropertyException();
				}
				kw[n++] = k;
			} else {
				final Value v = toOffsetValue(ua, token);
				if (v == null) {
					throw new PropertyException();
				}
				val[n++] = v;
			}
		}
		if (n == 0) {
			throw new PropertyException();
		}

		final Value x, y;
		if (n == 1) {
			// SPEC css-values <position>: when only one value is specified, the second is center.
			if (kw[0] != null) {
				switch (kw[0]) {
				case "left":
					x = PercentageValue.ZERO;
					y = PercentageValue.HALF;
					break;
				case "right":
					x = PercentageValue.FULL;
					y = PercentageValue.HALF;
					break;
				case "top":
					x = PercentageValue.HALF;
					y = PercentageValue.ZERO;
					break;
				case "bottom":
					x = PercentageValue.HALF;
					y = PercentageValue.FULL;
					break;
				default:
					x = y = PercentageValue.HALF;
					break;
				}
			} else {
				x = val[0];
				y = PercentageValue.HALF;
			}
		} else if (n == 2 && (kw[0] == null || kw[1] == null)) {
			// Two-value syntax containing a value: first=x, second=y. Keywords have fixed axes.
			if (kw[0] != null) {
				x = keywordAxis(kw[0], true);
			} else {
				x = val[0];
			}
			if (kw[1] != null) {
				y = keywordAxis(kw[1], false);
			} else {
				y = val[1];
			}
		} else if (n == 2) {
			// Two keywords: assign to each axis in either order.
			String kx = null, ky = null;
			int centers = 0;
			for (int i = 0; i < 2; ++i) {
				final String k = kw[i];
				if (k.equals("left") || k.equals("right")) {
					if (kx != null) {
						throw new PropertyException();
					}
					kx = k;
				} else if (k.equals("top") || k.equals("bottom")) {
					if (ky != null) {
						throw new PropertyException();
					}
					ky = k;
				} else {
					++centers;
				}
			}
			if (kx == null && centers > 0) {
				kx = "center";
				--centers;
			}
			if (ky == null && centers > 0) {
				ky = "center";
				--centers;
			}
			if (kx == null || ky == null) {
				throw new PropertyException();
			}
			x = keywordAxis(kx, true);
			y = keywordAxis(ky, false);
		} else {
			// Three/four values: pairs of [edge keyword offset?]. center cannot have an offset.
			Value xv = null, yv = null;
			boolean centerPending = false;
			int i = 0;
			while (i < n) {
				final String k = kw[i];
				if (k == null) {
					throw new PropertyException();
				}
				Value off = null;
				if (i + 1 < n && val[i + 1] != null) {
					if (k.equals("center")) {
						throw new PropertyException();
					}
					off = val[i + 1];
					i += 2;
				} else {
					i += 1;
				}
				switch (k) {
				case "left":
					if (xv != null) {
						throw new PropertyException();
					}
					xv = off == null ? PercentageValue.ZERO : off;
					break;
				case "right":
					if (xv != null) {
						throw new PropertyException();
					}
					xv = off == null ? PercentageValue.FULL : flipFromFull(ua, off);
					break;
				case "top":
					if (yv != null) {
						throw new PropertyException();
					}
					yv = off == null ? PercentageValue.ZERO : off;
					break;
				case "bottom":
					if (yv != null) {
						throw new PropertyException();
					}
					yv = off == null ? PercentageValue.FULL : flipFromFull(ua, off);
					break;
				default:
					if (centerPending) {
						throw new PropertyException();
					}
					centerPending = true;
					break;
				}
			}
			if (centerPending) {
				if (xv == null) {
					xv = PercentageValue.HALF;
				} else if (yv == null) {
					yv = PercentageValue.HALF;
				} else {
					throw new PropertyException();
				}
			}
			if (xv == null || yv == null) {
				throw new PropertyException();
			}
			x = xv;
			y = yv;
		}
		return new Entry[] { new Entry(infoX, x), new Entry(infoY, y) };
	}

	/** Reads a value for an individual axis property: one per layer of a multiple background. */
	static Value parseAxisValues(final TokenStream tokens, final UserAgent ua, final boolean horizontal)
			throws PropertyException {
		final java.util.List<Value> values = new java.util.ArrayList<Value>();
		for (final TokenStream layer : tokens.splitComma()) {
			final CssToken token = layer.next();
			if (token == null || layer.hasNext()) {
				throw new PropertyException();
			}
			final Value value;
			if (token instanceof CssToken.Ident ident) {
				final String keyword = ident.lower();
				if (keyword.equals("center")) {
					value = PercentageValue.HALF;
				} else if ((horizontal && keyword.equals("left")) || (!horizontal && keyword.equals("top"))) {
					value = PercentageValue.ZERO;
				} else if ((horizontal && keyword.equals("right")) || (!horizontal && keyword.equals("bottom"))) {
					value = PercentageValue.FULL;
				} else {
					throw new PropertyException();
				}
			} else {
				value = toOffsetValue(ua, token);
				if (value == null) {
					throw new PropertyException();
				}
			}
			values.add(value);
		}
		if (values.isEmpty()) {
			throw new PropertyException();
		}
		return BackgroundLayers.of(values);
	}

	/** Resolves keyword axes in two-value syntax. top/bottom cannot be used on the horizontal axis. */
	private static Value keywordAxis(String keyword, boolean horizontal) throws PropertyException {
		switch (keyword) {
		case "left":
		case "top":
			if (horizontal != keyword.equals("left")) {
				throw new PropertyException();
			}
			return PercentageValue.ZERO;
		case "right":
		case "bottom":
			if (horizontal != keyword.equals("right")) {
				throw new PropertyException();
			}
			return PercentageValue.FULL;
		default:
			return PercentageValue.HALF;
		}
	}

	/** Reads &lt;length-percentage&gt; (including calc). Returns null if it cannot be parsed. */
	private static Value toOffsetValue(UserAgent ua, CssToken token) {
		Value v = ValueUtils.toPercentage(token);
		if (v == null) {
			v = ValueUtils.toLength(ua, token);
		}
		if (v == null) {
			final Value calc = CalcValueUtils.toCalc(ua, token);
			if (calc instanceof PercentageValue || calc instanceof AbsoluteLengthValue
					|| calc instanceof CalcLengthValue || calc instanceof CalcFontRelativeValue) {
				v = calc;
			}
		}
		return v;
	}

	/**
	 * Converts an offset from an edge keyword (right/bottom) to
	 * {@code 100% - offset}, relative to the start edge.
	 */
	private static Value flipFromFull(UserAgent ua, Value off) throws PropertyException {
		if (off instanceof PercentageValue p) {
			return PercentageValue.create(100 - p.getRatio() * 100);
		}
		if (off instanceof AbsoluteLengthValue l) {
			return CalcLengthValue.create(ua, -l.getLength(), 1);
		}
		if (off instanceof CalcLengthValue c) {
			return CalcLengthValue.create(ua, -c.getAbsolute(), 1 - c.getRatio());
		}
		if (off instanceof RelativeLengthValue r) {
			final Value flipped = CalcFontRelativeValue.fullMinus(r.getUnit(), r.getValue());
			if (flipped == null) {
				throw new PropertyException();
			}
			return flipped;
		}
		if (off instanceof ContainerRelativeLengthValue container) {
			return container.subtractedFromFull();
		}
		if (off instanceof CalcFontRelativeValue f) {
			return f.subtractedFromFull();
		}
		throw new PropertyException();
	}
}
