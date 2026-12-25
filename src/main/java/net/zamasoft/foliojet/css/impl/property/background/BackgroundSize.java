package net.zamasoft.foliojet.css.impl.property.background;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractCompositePrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.CompositeProperty.Entry;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.BoxValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;

/**
 * Background and mask sizes. Preserve the percentage part of a calculation
 * until the positioning area of the image or gradient is known.
 *
 * @author MIYABE Tatsuhiko
 */
public class BackgroundSize extends AbstractCompositePrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO_WIDTH = new BackgroundSize();

	public static final PrimitivePropertyInfo INFO_HEIGHT = new BackgroundSize();

	private static final PrimitivePropertyInfo[] PRIMITIVES = { INFO_WIDTH, INFO_HEIGHT };

	/** Version with target primitives (shared by mask-size, 2026-08-29). */
	protected static net.zamasoft.foliojet.layout.box.params.BackgroundFit getFit(CSSStyle style,
			PrimitivePropertyInfo infoWidth) {
		return getFit(style, infoWidth, 0);
	}

	private static net.zamasoft.foliojet.layout.box.params.BackgroundFit getFit(CSSStyle style,
			PrimitivePropertyInfo infoWidth, int layer) {
		Value widthValue = BackgroundLayers.at(style.get(infoWidth), layer);
		if (widthValue == KeywordValue.CONTAIN) {
			return net.zamasoft.foliojet.layout.box.params.BackgroundFit.CONTAIN;
		}
		if (widthValue == KeywordValue.COVER) {
			return net.zamasoft.foliojet.layout.box.params.BackgroundFit.COVER;
		}
		return net.zamasoft.foliojet.layout.box.params.BackgroundFit.NONE;
	}

	/**
	 * Fit that accounts for the image's intrinsic dimensions (css-backgrounds-3 §background-size,
	 * 2026-08-27). With auto×auto, if the image has only an aspect ratio (e.g. an SVG with only
	 * a viewBox), fits it into the positioning area using contain constraints. Previously,
	 * substitute values (viewBox dimensions) were treated as the intrinsic size, so logo SVGs
	 * remained hundreds of px wide and overflowed their boxes (the Re:Ron logo in the asahi.com footer).
	 */
	public static net.zamasoft.foliojet.layout.box.params.BackgroundFit getFit(CSSStyle style, Image image) {
		return getFit(style, image, 0);
	}

	/** {@link #getFit(CSSStyle, Image)} of a layer of a multiple background ({@link BackgroundLayers}). */
	public static net.zamasoft.foliojet.layout.box.params.BackgroundFit getFit(CSSStyle style, Image image,
			int layer) {
		return getFit(style, image, INFO_WIDTH, INFO_HEIGHT, layer);
	}

	protected static net.zamasoft.foliojet.layout.box.params.BackgroundFit getFit(CSSStyle style, Image image,
			PrimitivePropertyInfo infoWidth, PrimitivePropertyInfo infoHeight) {
		return getFit(style, image, infoWidth, infoHeight, 0);
	}

	private static net.zamasoft.foliojet.layout.box.params.BackgroundFit getFit(CSSStyle style, Image image,
			PrimitivePropertyInfo infoWidth, PrimitivePropertyInfo infoHeight, int layer) {
		final net.zamasoft.foliojet.layout.box.params.BackgroundFit declared = getFit(style, infoWidth, layer);
		if (declared != net.zamasoft.foliojet.layout.box.params.BackgroundFit.NONE) {
			return declared;
		}
		if (BackgroundLayers.at(style.get(infoWidth), layer) == KeywordValue.AUTO
				&& BackgroundLayers.at(style.get(infoHeight), layer) == KeywordValue.AUTO
				&& image.getIntrinsic() == Image.Intrinsic.RATIO) {
			return net.zamasoft.foliojet.layout.box.params.BackgroundFit.CONTAIN;
		}
		return declared;
	}

	public static Dimension get(CSSStyle style, Image image) {
		return get(style, image, 0);
	}

	/** {@link #get(CSSStyle, Image)} of a layer of a multiple background ({@link BackgroundLayers}). */
	public static Dimension get(CSSStyle style, Image image, int layer) {
		return get(style, image, INFO_WIDTH, INFO_HEIGHT, layer);
	}

	/**
	 * The size of a layer without intrinsic dimensions nor ratio, a gradient (2026-12-01, {@code Background.PaintLayer}):
	 * auto stays auto, which the renderer resolves to the positioning area's along its axis; contain and cover are
	 * {@link #getFit} with an auto size.
	 */
	public static Dimension getWithoutIntrinsic(final CSSStyle style, final int layer) {
		return getWithoutIntrinsic(style, INFO_WIDTH, INFO_HEIGHT, layer);
	}

	protected static Dimension getWithoutIntrinsic(final CSSStyle style, final PrimitivePropertyInfo infoWidth,
			final PrimitivePropertyInfo infoHeight, final int layer) {
		final Value widthValue = BackgroundLayers.at(style.get(infoWidth), layer);
		if (widthValue == KeywordValue.CONTAIN || widthValue == KeywordValue.COVER) {
			return Dimension.AUTO_DIMENSION;
		}
		final Value heightValue = BackgroundLayers.at(style.get(infoHeight), layer);
		return BoxValueUtils.toDimension(widthValue, heightValue);
	}

	protected static Dimension get(CSSStyle style, Image image, PrimitivePropertyInfo infoWidth,
			PrimitivePropertyInfo infoHeight) {
		return get(style, image, infoWidth, infoHeight, 0);
	}

	private static Dimension get(CSSStyle style, Image image, PrimitivePropertyInfo infoWidth,
			PrimitivePropertyInfo infoHeight, int layer) {
		Value widthValue = BackgroundLayers.at(style.get(infoWidth), layer);
		if (widthValue == KeywordValue.CONTAIN || widthValue == KeywordValue.COVER) {
			// The renderer calculates the actual dimensions using getFit().
			return Dimension.AUTO_DIMENSION;
		}
		Value heightValue = BackgroundLayers.at(style.get(infoHeight), layer);
		if (widthValue != KeywordValue.AUTO || heightValue != KeywordValue.AUTO) {
			return BoxValueUtils.toDimension(widthValue, heightValue);
		}
		return switch (image.getIntrinsic()) {
		case RATIO -> Dimension.AUTO_DIMENSION; // The renderer applies contain constraints.
		case NONE -> Dimension.create(1, 1, LengthType.RELATIVE, LengthType.RELATIVE);
		default -> Dimension.create(image.getWidth(), image.getHeight(), LengthType.ABSOLUTE, LengthType.ABSOLUTE);
		};
	}

	protected BackgroundSize() {
		this("background-size");
	}

	/** For derived properties such as mask-size that use the same grammar (2026-08-29). */
	protected BackgroundSize(String name) {
		super(name);
	}

	/** Public entry point for passing a sequence of values from a shorthand (2026-08-29). */
	public Entry[] parseSizeValues(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		return this.parseValues(tokens, ua, uri);
	}

	public Value getDefault(CSSStyle style) {
		return KeywordValue.AUTO;
	}

	public boolean isInherited() {
		return false;
	}

	protected PrimitivePropertyInfo[] getPrimitives() {
		return PRIMITIVES;
	}

	/**
	 * Resolve relative units in each layer, leaving percentage components for painting.
	 */
	public Value getComputedValue(Value value, CSSStyle style) {
		return BackgroundLayers.map(value, v -> {
			// A missing attr() inside a list bypasses CSSStyle's top-level unset handling.
			// Normalize it before getFit() and get() test for auto on both axes.
			final Value resolved = ValueUtils.emExToAbsoluteLength(v, style);
			return resolved == KeywordValue.NONE ? KeywordValue.AUTO : resolved;
		});
	}

	protected Entry[] parseValues(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		if (tokens.isInherit()) {
			return new Entry[] { new Entry(this.getPrimitives()[0], KeywordValue.INHERIT),
					new Entry(this.getPrimitives()[1], KeywordValue.INHERIT) };
		}
		// One size per layer of a multiple background (BackgroundLayers); mask-size has one, the first
		final java.util.List<TokenStream> layers = tokens.splitComma();
		if (layers.isEmpty()) {
			throw new PropertyException();
		}
		if (this.getPrimitives() == PRIMITIVES) {
			return BackgroundLayers.parseLayers(layers, layer -> this.parseLayer(layer, ua));
		}
		return this.parseLayer(layers.get(0), ua);
	}

	private Entry[] parseLayer(TokenStream tokens, UserAgent ua) throws PropertyException {
		final CssToken lu = tokens.next();
		// **contain/cover keyword form** (2026-08-06). Only a standalone value is allowed;
		// it cannot combine with the width/height pair (trailing tokens invalidate it, per the specification).
		// Previously unsupported: `ValueUtils.toLength` failed with an exception,
		// causing the whole value to fall back to the default auto/auto. auto/auto displays
		// the intrinsic image size, so images larger than the intended size (sprites, etc.)
		// showed only a small portion inside the box
		// (found in yahoo.co.jp sidebar icons).
		if (ValueUtils.isKeyword(lu, "contain")) {
			if (tokens.hasNext()) {
				throw new PropertyException();
			}
			return new Entry[] { new Entry(this.getPrimitives()[0], KeywordValue.CONTAIN),
					new Entry(this.getPrimitives()[1], KeywordValue.CONTAIN) };
		}
		if (ValueUtils.isKeyword(lu, "cover")) {
			if (tokens.hasNext()) {
				throw new PropertyException();
			}
			return new Entry[] { new Entry(this.getPrimitives()[0], KeywordValue.COVER),
					new Entry(this.getPrimitives()[1], KeywordValue.COVER) };
		}
		final Value w = component(ua, lu);
		final Value h = tokens.hasNext() ? component(ua, tokens.next()) : KeywordValue.AUTO;
		if (w == null || h == null || tokens.hasNext()) {
			throw new PropertyException();
		}
		return new Entry[] { new Entry(this.getPrimitives()[0], w), new Entry(this.getPrimitives()[1], h) };
	}

	/** One size component, also used after the slash in the background shorthand. */
	public static Value component(UserAgent ua, CssToken token) {
		return ValueUtils.isAuto(token) ? KeywordValue.AUTO : BoxValueUtils.toPositiveLength(ua, token);
	}
}