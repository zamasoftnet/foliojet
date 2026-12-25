package net.zamasoft.foliojet.css.impl.property.box;

import java.awt.geom.AffineTransform;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundColor;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.token.Unit;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.util.LengthUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.PaintValue;
import net.zamasoft.foliojet.css.value.URIValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.css3.GradientValue;
import net.zamasoft.foliojet.layout.box.params.Background;
import net.zamasoft.foliojet.layout.util.FilterOps;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.ImageLoadDiagnostics;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.impl.image.RasterImageLoader;
import net.zamasoft.foliojet.ua.impl.svg.SVGImageLoader;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.image.util.TransformedImage;
import net.zamasoft.pdfg2d.gc.paint.Color;

/**
 * Approximations of gradient and URL masks.
 *
 * <p>
 * For a solid background, draw the URL mask tinted with the background color.
 * SVG masks use the SVG loader's paint substitution. Raster masks use the image's
 * alpha multiplied by the background alpha (simplify.jobs wordmarks, 2026-12-19).
 * </p>
 *
 * <p>
 * Real sites use an excerpt idiom that fixes the body text excerpt with {@code max-height}
 * and fades its bottom edge with {@code mask-image: linear-gradient(#000 60%, transparent)}.
 * They sometimes omit {@code overflow: hidden}; the mask makes overflow transparent,
 * so this works on screen. Ignoring the mask entirely renders overflowing body text
 * over subsequent content (measured on the 5ch.io thread list).
 * </p>
 *
 * <p>
 * Full alpha mask compositing would require major PDF output changes, so <b>approximate gradient
 * masks with a paint box clip</b>: when the value contains a gradient function,
 * use {@link KeywordValue#CLIP} as the computed value and apply only the same paint clip
 * as {@code overflow: hidden} via {@code BlockParams.paintClip}
 * (with no layout effects such as establishing a BFC).
 * Drawing inside the box remains unfaded. This compromise prioritizes hiding overflow
 * over fading for print.
 * </p>
 *
 * <p>
 * The background is masked as well when it can be ({@link #maskBackground}, 2026-12-25): a layer of one color over a
 * photograph, faded out by a mask, covered it (stripe.com's customer cards), and a frame drawn as a background with its
 * middle cut out by {@code mask-composite: exclude} covered the text it frames. The contents of the box stay as they are.
 * </p>
 */
public class MaskImage extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new MaskImage();

	/** The layers of a mask of gradients only (frontmost first). */
	public record Gradients(GradientValue[] layers) implements Value {
		private boolean opaque() {
			for (final GradientValue layer : this.layers) {
				if (!layer.getStops().isOpaque()) {
					return false;
				}
			}
			return true;
		}

		@Override
		public String toString() {
			return java.util.Arrays.toString(this.layers);
		}
	}

	/** Whether to clip painting to the box as an approximation of a gradient mask. */
	public static boolean isClip(CSSStyle style) {
		return style.get(INFO) == KeywordValue.CLIP || style.get(INFO) instanceof Gradients;
	}

	/**
	 * The background of an element under its gradient mask.
	 * <ul>
	 * <li>Layers that are opaque all over leave whole boxes: {@code mask-composite} makes a set of the parts of the box
	 * of them, usually its border or padding, a frame.</li>
	 * <li>Otherwise a background of one color becomes the mask's gradient in that color. Layers added to each other are
	 * painted over each other, which is the same; of layers that cut each other the first one is taken, which leaves at
	 * least what the mask leaves.</li>
	 * </ul>
	 * Any other background is returned as it is: a gradient or an image under a gradient mask, layers of a size or a
	 * place of their own (the longhands keep the first layer's), and masks by luminance.
	 */
	public static Background maskBackground(final CSSStyle style, final Background background) {
		if (!(style.get(INFO) instanceof Gradients mask) || background == Background.NULL_BACKGROUND
				|| MaskMode.hasLuminance(style)) {
			return background;
		}
		final Background.PaintLayer first = new Background.PaintLayer(mask.layers()[0], MaskRepeat.get(style),
				MaskPosition.get(style), MaskSize.getWithoutIntrinsic(style));
		final MaskComposite.CompositeValue[] composites = MaskComposite.getLayers(style);
		final int count = mask.layers().length;
		if (mask.opaque() && first.coversArea()) {
			int region = parts(style, count - 1);
			for (int i = count - 2; i >= 0; --i) {
				final int layer = parts(style, i);
				region = switch (composites[i % composites.length]) {
				case ADD -> layer | region;
				case SUBTRACT -> layer & ~region;
				case INTERSECT -> layer & region;
				case EXCLUDE -> layer ^ region;
				};
			}
			return background.masked((byte) region);
		}
		if (!(background.getBackgroundPaint() instanceof ColorValue color) || background.hasLayers()) {
			return background;
		}
		int used = 1;
		if (count > 1) {
			final MaskComposite.CompositeValue composite = composites[0];
			boolean same = true;
			for (int i = 1; i < count - 1; ++i) {
				same &= composites[i % composites.length] == composite;
			}
			if (!same || composite == MaskComposite.CompositeValue.EXCLUDE || !first.coversArea()) {
				return background;
			}
			used = composite == MaskComposite.CompositeValue.ADD ? count : 1;
		}
		final Background.Layer[] layers = new Background.Layer[used];
		int region = 0;
		for (int i = 0; i < used; ++i) {
			final GradientValue gradient = mask.layers()[i];
			layers[i] = new Background.PaintLayer(gradient.withStops(gradient.getStops().tint(color.getColor())),
					first.repeat(), first.position(), first.size());
			region |= parts(style, i);
		}
		final MaskOrigin.OriginValue origin = MaskOrigin.get(style);
		return Background.create(null, layers, background.getBackgroundClip(),
				new byte[] { origin.isPaintSupported() ? origin.getBackgroundOrigin() : Background.BORDER_BOX })
				.masked((byte) region);
	}

	/** The parts of the box a layer of the mask is clipped to. */
	private static byte parts(final CSSStyle style, final int layer) {
		final MaskClip.ClipValue[] clips = MaskClip.getLayers(style);
		final MaskClip.ClipValue clip = clips[layer % clips.length];
		return clip.isPaintSupported() ? Background.partsOf(clip.getBackgroundClip()) : Background.WHOLE_BOX;
	}

	/**
	 * Returns a URL mask tinted with the background color.
	 */
	public static Image getImage(final CSSStyle style) {
		return getImage(style, style);
	}

	/**
	 * The nearest ancestor with a URL mask, or null (2026-12-02). A mask cuts out the element and its descendants
	 * together; the approximation reaches a descendant's background color by tinting the ancestor's mask with it
	 * ({@link #getImage(CSSStyle, CSSStyle)}), so a rating bar inside a row of masked stars fills stars, not a bar.
	 */
	public static CSSStyle getMaskingAncestor(final CSSStyle style) {
		for (CSSStyle ancestor = style.getParentStyle(); ancestor != null; ancestor = ancestor.getParentStyle()) {
			if (ancestor.get(INFO) instanceof URIValue) {
				return ancestor;
			}
		}
		return null;
	}

	/**
	 * The URL mask of {@code maskStyle} tinted with the background color of {@code colorStyle}
	 * (the same element, or a descendant of it).
	 */
	public static Image getImage(final CSSStyle maskStyle, final CSSStyle colorStyle) {
		final Value value = maskStyle.get(INFO);
		if (!(value instanceof URIValue uriValue)) {
			return null;
		}
		final CSSStyle style = colorStyle;
		final PaintValue backgroundPaint = BackgroundColor.get(style);
		if (backgroundPaint == null) {
			return null;
		}
		final Color color = backgroundPaint instanceof ColorValue colorValue
				? colorValue.getColor()
				: CSSColor.get(style);
		final URI uri = uriValue.getURI();
		final String key = uri + "#mask-color=" + Math.round(color.getRed() * 255f) + ","
				+ Math.round(color.getGreen() * 255f) + "," + Math.round(color.getBlue() * 255f) + ","
				+ Math.round(color.getAlpha() * 255f);
		final UserAgent ua = style.getUserAgent();
		Image image = ua.getDocumentContext().getMaskImage(key);
		if (image != null) {
			// The cache holds the image as the file orients it; image-orientation belongs to the element (codex
			// review, 2026-12-19)
			return net.zamasoft.foliojet.css.impl.property.image.ImageOrientation.apply(maskStyle, image);
		}
		image = ImageLoadDiagnostics.load(ua, uri, (resolvedUri, source) -> {
			final SVGImageLoader loader = new SVGImageLoader();
			if (loader.match(source)) {
				return loader.loadImage(ua, source, color);
			}
			final Image raster = new RasterImageLoader().loadImage(ua, source);
			return tintRaster(ua, raster, color);
		});
		if (image != null) {
			ua.getDocumentContext().putMaskImage(key, image);
		}
		return net.zamasoft.foliojet.css.impl.property.image.ImageOrientation.apply(maskStyle, image);
	}

	private static Image tintRaster(final UserAgent ua, final Image raster, final Color color) {
		// A zero-blur shadow is the colored alpha mask, with no padding. Keep the EXIF
		// wrapper around the new pixels so paged SVG can recognize the orientation too.
		final FilterOps.Shadow mask = FilterOps.shadowOf(RasterImageLoader.withoutOrientation(raster), color, 0);
		if (mask == null) {
			return null;
		}
		final Image image = raster instanceof RasterImageLoader.OrientedImage oriented
				? oriented.rewrap(mask.image()) : mask.image();
		// Match the CSS pixel conversion applied by AbstractUserAgent.getImage.
		final double scale = LengthUtils.convert(ua, 1, Unit.PX, Unit.PT);
		return scale == 0 || scale == 1 ? image
				: new TransformedImage(image, AffineTransform.getScaleInstance(scale, scale));
	}

	private MaskImage() {
		super("mask-image");
	}

	public Value getDefault(CSSStyle style) {
		return KeywordValue.NONE;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return value;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken first = tokens.next();
		if (ValueUtils.isNone(first)) {
			if (tokens.hasNext()) {
				throw new PropertyException();
			}
			return KeywordValue.NONE;
		}
		try {
			// url() and image-set() (2026-08-29).
			final URIValue uriValue = ValueUtils.toImage(ua, uri, first);
			if (uriValue != null) {
				if (tokens.hasNext()) {
					throw new PropertyException();
				}
				return uriValue;
			}
			if (ValueUtils.isImage(first)) {
				throw new PropertyException();
			}
		} catch (URISyntaxException e) {
			ua.message(MessageCodes.WARN_BAD_LINK_URI, ValueUtils.uriText(first));
			throw new PropertyException();
		}

		// Read all tokens, including multiple comma-separated layers. If any gradient
		// function is present, apply the clipping approximation.
		final java.util.List<GradientValue> gradients = new java.util.ArrayList<>();
		tokens.rewind(0);
		for (final TokenStream layer : tokens.splitComma()) {
			gradients.add(ColorValueUtils.toGradient(ua, layer.next()) instanceof GradientValue gradient
					&& !layer.hasNext() ? gradient : null);
		}
		if (!gradients.contains(null)) {
			return new Gradients(gradients.toArray(new GradientValue[gradients.size()]));
		}
		tokens.rewind(1);
		boolean clip = false;
		if (first instanceof CssToken.Func func
				&& func.name().toLowerCase(Locale.ROOT).endsWith("gradient")) {
			clip = true;
		}
		while (tokens.hasNext()) {
			final CssToken token = tokens.next();
			if (token instanceof CssToken.Func func
					&& func.name().toLowerCase(Locale.ROOT).endsWith("gradient")) {
				clip = true;
			}
		}
		if (!clip) {
			throw new PropertyException();
		}
		return KeywordValue.CLIP;
	}

}
