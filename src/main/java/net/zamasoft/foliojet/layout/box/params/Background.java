package net.zamasoft.foliojet.layout.box.params;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;


import net.zamasoft.foliojet.css.value.PaintValue;
import net.zamasoft.foliojet.layout.util.BorderRenderer;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.text.TextClip;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.paint.BlendMode;
import net.zamasoft.pdfg2d.gc.paint.Pattern;

/**
 * Background layers with image sizes resolved against their positioning area.
 *
 * <p>
 * Stacks {@code background-image} layers over the background color (multiple layers added 2026-08-29).
 * Each layer is an image ({@link BackgroundImage}) or gradient ({@link PaintLayer}); as in CSS, the
 * first layer is frontmost, so drawing starts at the last. Each layer has its own repetition, position and size
 * (2026-12-14, {@code BackgroundLayers}); the attachment is the first layer's for all.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: Background.java 1635 2023-04-03 08:16:41Z miyabe $
 */
public class Background {
	/** Background layer (image or gradient). */
	public interface Layer {
	}

	/**
	 * Gradient layer. With the default size, position and repetition (and any whose image is as large as the positioning
	 * area and not moved) it fills the entire painting area; otherwise it is an image of the size its
	 * {@code background-size} gives, auto being the positioning area's (a gradient has no intrinsic size), placed and
	 * repeated as an image layer (2026-12-01, {@link PaintImage}). The size was ignored: a link underlined with
	 * {@code linear-gradient(currentColor, currentColor) no-repeat 0 100% / 100% 1px} was painted all over in its text
	 * color, and stripes, grids and dots of a small size came out as one large stripe.
	 */
	public record PaintLayer(PaintValue paint, byte repeat, Offset position, Dimension size) implements Layer {
		public PaintLayer(final PaintValue paint) {
			this(paint, BackgroundImage.REPEAT, Offset.ZERO_OFFSET, Dimension.AUTO_DIMENSION);
		}

		/** Whether the layer fills the painting area as a whole: its image is the positioning area, not moved. */
		boolean fillsArea() {
			final boolean areaSize = areaLength(this.size.getWidthType(), this.size.getWidth())
					&& areaLength(this.size.getHeightType(), this.size.getHeight());
			return areaSize && (this.position.getXType() == LengthType.RELATIVE || this.position.getX() == 0)
					&& (this.position.getYType() == LengthType.RELATIVE || this.position.getY() == 0);
		}

		/** Whether its image, wherever repeated or not, leaves no part of the positioning area. */
		public boolean coversArea() {
			return this.fillsArea();
		}

		private static boolean areaLength(final LengthType type, final double value) {
			return type == LengthType.AUTO || type == LengthType.RELATIVE && value == 1;
		}
	}

	/** Scroll-image coordinates carried by a sliced block, independently of its fragment clip. */
	public record Slice(WritingMode flow, double consumed, double extent, RectBorder border, Insets padding) {
		public Slice advance(final double distance) {
			return new Slice(this.flow, this.consumed + distance, this.extent, this.border, this.padding);
		}

		private ImageArea area(final ImageArea fragment) {
			final boolean vertical = this.flow.isVertical();
			final double length = Math.max(this.extent,
					this.consumed + (vertical ? fragment.width : fragment.height));
			final double dx = this.flow == WritingMode.LR ? -this.consumed
					: this.flow == WritingMode.RL ? fragment.width - length + this.consumed : 0;
			return new ImageArea(fragment.x + dx, fragment.y - (vertical ? 0 : this.consumed),
					vertical ? length : fragment.width, vertical ? fragment.height : length,
					this.border.getLeft().width, this.border.getTop().width,
					this.border.getRight().width, this.border.getBottom().width,
					this.padding.getLeft(), this.padding.getTop(), this.padding.getRight(), this.padding.getBottom());
		}
	}

	private record ImageArea(double x, double y, double width, double height, double pbLeft, double pbTop,
			double pbRight, double pbBottom, double ppLeft, double ppTop, double ppRight, double ppBottom) {
	}

	private record ImagePlacement(double x, double y, double width, double height) {
		private Rectangle2D intersection(final byte repeat, final Rectangle2D clip) {
			final boolean repeatX = repeat == BackgroundImage.REPEAT || repeat == BackgroundImage.REPEAT_X;
			final boolean repeatY = repeat == BackgroundImage.REPEAT || repeat == BackgroundImage.REPEAT_Y;
			final Rectangle2D tile = new Rectangle2D.Double(repeatX ? clip.getX() : this.x,
					repeatY ? clip.getY() : this.y, repeatX ? clip.getWidth() : this.width,
					repeatY ? clip.getHeight() : this.height);
			return tile.createIntersection(clip);
		}
	}

	/**
	 * Background color. null means no background fill.
	 */
	private final PaintValue backgroundPaint;

	/**
	 * Background layers (first is frontmost). null means no layers are drawn.
	 */
	private final Layer[] layers;

	public static final byte BORDER_BOX = 1;

	public static final byte PADDING_BOX = 2;

	public static final byte CONTENT_BOX = 3;

	public static final byte TEXT = 4;

	/**
	 * Background clipping mode.
	 */
	private final byte backgroundClip;

	/** Positioning reference for background images. Cycles the values if there are fewer than the layers. */
	private final byte[] backgroundOrigins;

	/**
	 * What {@link #maskRegion} is made of: the parts of the box between the edges of its nested boxes, so that masks of
	 * the border, padding and content box combine as sets of them.
	 */
	public static final byte BORDER_PART = 1, PADDING_PART = 2, CONTENT_PART = 4;

	/** The {@link #maskRegion} of a box that is not masked. */
	public static final byte WHOLE_BOX = BORDER_PART | PADDING_PART | CONTENT_PART;

	/** The parts of the box a mask leaves of the background (2026-12-25, {@code MaskImage.Gradients}). */
	private final byte maskRegion;

	/** Background-layer blend modes. Cycles the values if there are fewer than the layers. */
	private final BlendMode[] backgroundBlendModes;

	/**
	 * Plain background.
	 */
	public static final Background NULL_BACKGROUND = new Background(null, null, BORDER_BOX,
			new byte[] { PADDING_BOX }, new BlendMode[] { BlendMode.NORMAL }, WHOLE_BOX);

	public static Background create(PaintValue backgroundPaint, BackgroundImage backgroundImage, byte backgroundClip) {
		return create(backgroundPaint, backgroundImage == null ? null : new Layer[] { backgroundImage },
				backgroundClip, new byte[] { PADDING_BOX });
	}

	public static Background create(PaintValue backgroundPaint, Layer[] layers, byte backgroundClip) {
		return create(backgroundPaint, layers, backgroundClip, new byte[] { PADDING_BOX });
	}

	public static Background create(PaintValue backgroundPaint, BackgroundImage backgroundImage, byte backgroundClip,
			byte[] backgroundOrigins) {
		return create(backgroundPaint, backgroundImage == null ? null : new Layer[] { backgroundImage },
				backgroundClip, backgroundOrigins);
	}

	public static Background create(PaintValue backgroundPaint, Layer[] layers, byte backgroundClip,
			byte[] backgroundOrigins) {
		return create(backgroundPaint, layers, backgroundClip, backgroundOrigins,
				new BlendMode[] { BlendMode.NORMAL });
	}

	public static Background create(PaintValue backgroundPaint, Layer[] layers, byte backgroundClip,
			byte[] backgroundOrigins, BlendMode[] backgroundBlendModes) {
		if (layers != null && layers.length == 0) {
			layers = null;
		}
		if (backgroundPaint == null && layers == null) {
			return NULL_BACKGROUND;
		}
		return new Background(backgroundPaint, layers, backgroundClip, backgroundOrigins, backgroundBlendModes,
				WHOLE_BOX);
	}

	/** This background in the given parts of the box only. */
	public Background masked(final byte region) {
		if (this == NULL_BACKGROUND || region == this.maskRegion) {
			return this;
		}
		return region == 0 ? NULL_BACKGROUND
				: new Background(this.backgroundPaint, this.layers, this.backgroundClip, this.backgroundOrigins,
						this.backgroundBlendModes, region);
	}

	private Background(PaintValue backgroundPaint, Layer[] layers, byte backgroundClip, byte[] backgroundOrigins,
			BlendMode[] backgroundBlendModes, byte maskRegion) {
		this.maskRegion = maskRegion;
		this.backgroundPaint = backgroundPaint;
		this.layers = layers;
		this.backgroundClip = backgroundClip;
		if (backgroundOrigins == null || backgroundOrigins.length == 0) {
			throw new IllegalArgumentException("backgroundOrigins");
		}
		this.backgroundOrigins = backgroundOrigins.clone();
		if (backgroundBlendModes == null || backgroundBlendModes.length == 0) {
			throw new IllegalArgumentException("backgroundBlendModes");
		}
		this.backgroundBlendModes = backgroundBlendModes.clone();
	}

	/**
	 * Returns the background color.
	 *
	 * @return
	 */
	public PaintValue getBackgroundPaint() {
		return this.backgroundPaint;
	}

	/** Whether there is anything over the background color. */
	public boolean hasLayers() {
		return this.layers != null;
	}

	/**
	 * Summarizes gradient layers for display-list dumps.
	 * An empty string if there are no gradients (preserves existing golden data).
	 */
	public String describeGradients() {
		if (this.layers == null && this.maskRegion == WHOLE_BOX) {
			return "";
		}
		final StringBuilder s = new StringBuilder();
		for (final Layer layer : this.layers == null ? new Layer[0] : this.layers) {
			if (layer instanceof PaintLayer paint) {
				s.append(" bg=").append(paint.paint());
			}
		}
		if (this.maskRegion != WHOLE_BOX) {
			s.append(" mask=").append(this.maskRegion);
		}
		return s.toString();
	}

	/**
	 * Returns the background clipping mode.
	 *
	 * @return
	 */
	public byte getBackgroundClip() {
		return this.backgroundClip;
	}

	/** Returns the background-image positioning reference for the specified layer. */
	public byte getBackgroundOrigin(int layer) {
		return this.backgroundOrigins[layer % this.backgroundOrigins.length];
	}

	/** Returns the specified layer's blend mode using CSS list-repetition rules. */
	public BlendMode getBackgroundBlendMode(int layer) {
		return this.backgroundBlendModes[layer % this.backgroundBlendModes.length];
	}

	/**
	 * Draws the background.
	 *
	 * @param gc
	 * @param x
	 * @param y
	 * @param width
	 * @param height
	 * @param border TODO
	 * @throws GraphicsException TODO
	 */
	public void draw(GC gc, double x, double y, double width, double height, RectBorder border, Insets padding,
			TextClip textClip) throws GraphicsException {
		this.draw(gc, x, y, width, height, border, padding, textClip, null);
	}

	public void draw(GC gc, double x, double y, double width, double height, RectBorder border, Insets padding,
			TextClip textClip, Slice slice) throws GraphicsException {
		/* NoAndroid begin */
		double pbLeft = border == null ? 0 : border.getLeft().width;
		double pbTop = border == null ? 0 : border.getTop().width;
		double pbRight = border == null ? 0 : border.getRight().width;
		double pbBottom = border == null ? 0 : border.getBottom().width;
		double ppLeft = padding == null ? 0 : padding.getLeft();
		double ppTop = padding == null ? 0 : padding.getTop();
		double ppRight = padding == null ? 0 : padding.getRight();
		double ppBottom = padding == null ? 0 : padding.getBottom();

		final Shape clip = clipShape(this.backgroundClip, x, y, width, height, border, pbLeft, pbTop, pbRight, pbBottom,
				ppLeft, ppTop, ppRight, ppBottom);
		final Rectangle2D box = clip.getBounds2D();
		final Shape shape;
		if (this.maskRegion == WHOLE_BOX) {
			shape = clip;
		} else {
			// The outlines of the boxes at whose edge the background starts or ends, filled by the even-odd rule
			final Path2D parts = new Path2D.Double(Path2D.WIND_EVEN_ODD);
			final int region = this.maskRegion & partsOf(this.backgroundClip);
			boolean inside = false;
			for (byte edge = BORDER_BOX; edge <= CONTENT_BOX; ++edge) {
				final boolean painted = (region & 1 << edge - BORDER_BOX) != 0;
				if (painted != inside) {
					parts.append(clipShape(edge, x, y, width, height, border, pbLeft, pbTop, pbRight, pbBottom, ppLeft,
							ppTop, ppRight, ppBottom), false);
					inside = painted;
				}
			}
			shape = parts;
		}
		if (this.backgroundClip == TEXT && textClip != null) {
			gc.clipToText(textClip, g -> this.paint(g, shape, box, x, y, width, height, pbLeft, pbTop, pbRight, pbBottom,
					ppLeft, ppTop, ppRight, ppBottom, slice));
		} else {
			this.paint(gc, shape, box, x, y, width, height, pbLeft, pbTop, pbRight, pbBottom, ppLeft, ppTop, ppRight,
					ppBottom, slice);
		}
	}

	/** The parts of the box within {@code BORDER_BOX}, {@code PADDING_BOX} or {@code CONTENT_BOX}. */
	public static byte partsOf(final byte box) {
		return switch (box) {
		case PADDING_BOX -> PADDING_PART | CONTENT_PART;
		case CONTENT_BOX -> CONTENT_PART;
		default -> WHOLE_BOX;
		};
	}

	private static Shape clipShape(final byte box, final double x, final double y, final double width,
			final double height, final RectBorder border, final double pbLeft, final double pbTop, final double pbRight,
			final double pbBottom, final double ppLeft, final double ppTop, final double ppRight,
			final double ppBottom) {
		// background-clip: text paints the border box (whose bounds also size the gradients) inside the text
		final Shape shape;
		if (border == null) {
			switch (box) {
			case TEXT:
			case BORDER_BOX:
			case PADDING_BOX:
				shape = new Rectangle2D.Double(x, y, width, height);
				break;
			case CONTENT_BOX:
				shape = new Rectangle2D.Double(x + ppLeft, y + ppTop, width - ppLeft - ppRight,
						height - ppTop - ppBottom);
				break;
			default:
				throw new IllegalStateException(Byte.toString(box));
			}
		} else {
			switch (box) {
			case TEXT:
			case BORDER_BOX:
				shape = BorderRenderer.INSTANCE.getBorderShape(border, x, y, width, height);
				break;
			// 2026-12-24: inside a rounded border the padding box and the content box have curves of their own; as
			// rectangles their corners stood out past a border that is thin, translucent or dashed
			case PADDING_BOX:
				shape = BorderRenderer.INSTANCE.getInnerShape(border, width, height, new Rectangle2D.Double(x + pbLeft,
						y + pbTop, width - pbLeft - pbRight, height - pbTop - pbBottom), pbTop, pbRight, pbBottom,
						pbLeft);
				break;
			case CONTENT_BOX:
				shape = BorderRenderer.INSTANCE.getInnerShape(border, width, height,
						new Rectangle2D.Double(x + pbLeft + ppLeft, y + pbTop + ppTop,
								width - pbLeft - pbRight - ppLeft - ppRight,
								height - pbTop - pbBottom - ppTop - ppBottom),
						pbTop + ppTop, pbRight + ppRight, pbBottom + ppBottom, pbLeft + ppLeft);
				break;
			default:
				throw new IllegalStateException(Byte.toString(box));
			}
		}
		/* NoAndroid end */
		/* Android begin *//*
							 * jp.cssj.cr.compat.XPath shape; if (border == null) { shape = new
							 * jp.cssj.cr.compat.XPath(); shape.addRect(new XRectF(x, y, width, height),
							 * android.graphics.Path.Direction.CW); } else { shape =
							 * BorderRenderer.INSTANCE.getBorderXRectF (border, x, y, width, height);
							 * }
							 *//* Android end */
		return shape;
	}

	private void paint(final GC gc, final Shape shape, final Rectangle2D box, final double x, final double y,
			final double width,
			final double height, final double pbLeft, final double pbTop, final double pbRight, final double pbBottom,
			final double ppLeft, final double ppTop, final double ppRight, final double ppBottom, final Slice slice)
			throws GraphicsException {
		try (final var gcState = gc.begin()) {
			if (this.backgroundPaint != null) {
				// Background color. Keep fill paint in its own scope: leaving an alpha-bearing
				// background color (rgba) in the outer scope causes the following background image
				// to use that alpha (α=0 made the entire image invisible in asahi.com video
				// thumbnails, 2026-08-27).
				try (final var colorState = gc.begin()) {
					this.backgroundPaint.fill(gc, shape, box);
				}
			}
			if (this.layers != null) {
				// The first layer is frontmost, so draw from the last.
				for (int i = this.layers.length - 1; i >= 0; --i) {
					final Layer layer = this.layers[i];
					try (final var layerState = gc.begin()) {
						final BlendMode previousBlend = gc.getBlendMode();
						final BlendMode layerBlend = this.getBackgroundBlendMode(i);
						final boolean blendChanged = layerBlend != BlendMode.NORMAL && layerBlend != previousBlend;
						if (blendChanged) {
							gc.setBlendMode(layerBlend);
						}
						try {
							if (layer instanceof PaintLayer paint && paint.fillsArea()) {
								paint.paint().fill(gc, shape, box);
							} else if (layer instanceof PaintLayer paint) {
								drawPaintLayer(gc, paint, shape, x, y, width, height, pbLeft, pbTop, pbRight, pbBottom,
										ppLeft, ppTop, ppRight, ppBottom, this.getBackgroundOrigin(i));
							} else if (layer instanceof BackgroundImage image) {
								drawImageLayer(gc, image, shape, x, y, width, height, pbLeft, pbTop, pbRight,
										pbBottom, ppLeft, ppTop, ppRight, ppBottom, this.getBackgroundOrigin(i), slice);
							}
						} finally {
							if (blendChanged) {
								gc.setBlendMode(previousBlend);
							}
						}
					}
				}
			}
		}
	}

	/**
	 * Draws a gradient layer that does not fill the painting area ({@link PaintLayer#fillsArea}) as an image layer of
	 * its size: auto (contain and cover too, {@code BackgroundSize.getWithoutIntrinsic}) is the positioning area's along
	 * its axis, a gradient having no intrinsic size nor ratio (css-backgrounds-3 §3.9).
	 */
	private static void drawPaintLayer(GC gc, PaintLayer paint, Shape shape, double x, double y, double width,
			double height, double pbLeft, double pbTop, double pbRight, double pbBottom, double ppLeft, double ppTop,
			double ppRight, double ppBottom, byte backgroundOrigin) throws GraphicsException {
		final double originWidth, originHeight;
		switch (backgroundOrigin) {
		case BORDER_BOX:
			originWidth = width;
			originHeight = height;
			break;
		case PADDING_BOX:
			originWidth = width - pbLeft - pbRight;
			originHeight = height - pbTop - pbBottom;
			break;
		case CONTENT_BOX:
			originWidth = width - pbLeft - pbRight - ppLeft - ppRight;
			originHeight = height - pbTop - pbBottom - ppTop - ppBottom;
			break;
		default:
			throw new IllegalStateException(Byte.toString(backgroundOrigin));
		}
		final Dimension size = paint.size();
		final double imageWidth = size.getWidthType() == LengthType.AUTO ? originWidth
				: LayoutUtils.computeDimensionWidth(size, originWidth);
		final double imageHeight = size.getHeightType() == LengthType.AUTO ? originHeight
				: LayoutUtils.computeDimensionHeight(size, originHeight);
		if (!(imageWidth > 0 && imageHeight > 0)) {
			return;
		}
		drawImageLayer(gc,
				BackgroundImage.create(new PaintImage(paint.paint(), imageWidth, imageHeight), paint.repeat(),
						BackgroundImage.ATTACHMENT_SCROLL, paint.position(),
						Dimension.create(imageWidth, imageHeight, LengthType.ABSOLUTE, LengthType.ABSOLUTE),
						BackgroundFit.NONE),
				shape, x, y, width, height, pbLeft, pbTop, pbRight, pbBottom, ppLeft, ppTop, ppRight, ppBottom,
				backgroundOrigin, null);
	}

	private static void drawImageLayer(GC gc, BackgroundImage backgroundImage, Shape shape, double x, double y,
			double width, double height, double pbLeft, double pbTop, double pbRight, double pbBottom, double ppLeft,
			double ppTop, double ppRight, double ppBottom, byte backgroundOrigin, Slice slice)
			throws GraphicsException {
		ImageArea area = new ImageArea(x, y, width, height, pbLeft, pbTop, pbRight, pbBottom,
				ppLeft, ppTop, ppRight, ppBottom);
		if (slice != null && backgroundImage.attachment == BackgroundImage.ATTACHMENT_SCROLL) {
			area = slice.area(area);
		}
		final ImagePlacement placement = imagePlacement(backgroundImage, area, backgroundOrigin);
		if (placement == null || slice != null && backgroundImage.attachment == BackgroundImage.ATTACHMENT_SCROLL
				&& placement.intersection(backgroundImage.repeat, shape.getBounds2D()).isEmpty()) {
			return;
		}
		final double offX = placement.x, offY = placement.y;
		final double imageWidth = placement.width, imageHeight = placement.height;

		double sx = imageWidth / backgroundImage.image.getWidth();
		double sy = imageHeight / backgroundImage.image.getHeight();
		Image image = backgroundImage.image;
		if (image.getIntrinsic() == Image.Intrinsic.NONE) {
			// The positioning area is the viewport of an SVG of no size (FluidSVGImage, 2026-12-25)
			final Image fitted = image.viewport(imageWidth, imageHeight);
			if (fitted != null) {
				image = fitted;
				sx = sy = 1;
			}
		} else if (Math.abs(sx - sy) > 1e-6 * Math.max(sx, sy)) {
			// A background-size of another ratio: an SVG with a viewBox is laid out anew by its preserveAspectRatio
			// instead of stretched, as browsers do (2026-11-26, Image.viewport)
			final Image fitted = image.viewport(image.getWidth(), imageHeight / sx);
			if (fitted != null) {
				image = fitted;
				sy = sx;
			}
		}

		// Draw
		gc.clip(shape);
		switch (backgroundImage.repeat) {
		case BackgroundImage.REPEAT_NO: {
			// No repeat
			double tx = offX;
			double ty = offY;
			AffineTransform at = new AffineTransform(sx, 0, 0, sy, tx, ty);
			try (final var gcState2 = gc.begin()) {
				gc.transform(at);
				gc.drawImage(image);
			}
		}
			break;

		case BackgroundImage.REPEAT_X: {
			// Horizontal repeat
			try (final var gcState2 = gc.begin()) {
				double tx = offX % imageWidth;
				double ty = offY;
				AffineTransform at = AffineTransform.getTranslateInstance(tx, ty);
				at.scale(sx, sy);

				Pattern pattern = new Pattern(image, at);
				gc.setFillPaint(pattern);
				Rectangle2D rect = new Rectangle2D.Double(x, ty, width, imageHeight);
				gc.fill(rect);
			}
		}
			break;

		case BackgroundImage.REPEAT_Y: {
			// Vertical repeat
			try (final var gcState2 = gc.begin()) {
				double tx = offX;
				double ty = offY % imageHeight;
				AffineTransform at = AffineTransform.getTranslateInstance(tx, ty);
				at.scale(sx, sy);

				Pattern pattern = new Pattern(image, at);
				gc.setFillPaint(pattern);
				Rectangle2D rect = new Rectangle2D.Double(tx, y, imageWidth, height);
				gc.fill(rect);
			}
		}
			break;

		case BackgroundImage.REPEAT: {
			// Tiling
			try (final var gcState2 = gc.begin()) {
				double tx = offX % imageWidth;
				double ty = offY % imageHeight;
				AffineTransform at = AffineTransform.getTranslateInstance(tx, ty);
				at.scale(sx, sy);

				Pattern pattern = new Pattern(image, at);
				gc.setFillPaint(pattern);
				Rectangle2D rect = new Rectangle2D.Double(x, y, width, height);
				gc.fill(rect);
			}
		}
			break;

		default:
			throw new IllegalStateException();
		}
	}

	private static ImagePlacement imagePlacement(final BackgroundImage backgroundImage, final ImageArea area,
			final byte backgroundOrigin) {
		final double x = area.x;
		final double y = area.y;
		final double width = area.width;
		final double height = area.height;
		final double pbLeft = area.pbLeft;
		final double pbTop = area.pbTop;
		final double pbRight = area.pbRight;
		final double pbBottom = area.pbBottom;
		final double ppLeft = area.ppLeft;
		final double ppTop = area.ppTop;
		final double ppRight = area.ppRight;
		final double ppBottom = area.ppBottom;
		// Draw the background image.
		final double originX;
		final double originY;
		final double originWidth;
		final double originHeight;
		switch (backgroundOrigin) {
		case BORDER_BOX:
			originX = x;
			originY = y;
			originWidth = width;
			originHeight = height;
			break;
		case PADDING_BOX:
			originX = x + pbLeft;
			originY = y + pbTop;
			originWidth = width - pbLeft - pbRight;
			originHeight = height - pbTop - pbBottom;
			break;
		case CONTENT_BOX:
			originX = x + pbLeft + ppLeft;
			originY = y + pbTop + ppTop;
			originWidth = width - pbLeft - pbRight - ppLeft - ppRight;
			originHeight = height - pbTop - pbBottom - ppTop - ppBottom;
			break;
		default:
			throw new IllegalStateException(Byte.toString(backgroundOrigin));
		}

		// Size
		double imageWidth = 0, imageHeight = 0;
		// An image with neither a size nor a ratio fills the positioning area on an axis the size leaves open, for contain
		// and cover on both (css-backgrounds-3 §3.9)
		final boolean sizeless = backgroundImage.image.getIntrinsic() == Image.Intrinsic.NONE;
		if (backgroundImage.fit != BackgroundFit.NONE) {
			// background-size: contain/cover (2026-08-06). Only here, where the box's actual
			// size is known, compare aspect ratios and determine the actual image size
			// (see comments in BackgroundFit/BackgroundSize.getFit).
			double natW = backgroundImage.image.getWidth();
			double natH = backgroundImage.image.getHeight();
			if (sizeless) {
				imageWidth = originWidth;
				imageHeight = originHeight;
			} else if (natW > 0 && natH > 0) {
				double scale = backgroundImage.fit == BackgroundFit.CONTAIN
						? Math.min(originWidth / natW, originHeight / natH)
						: Math.max(originWidth / natW, originHeight / natH);
				imageWidth = natW * scale;
				imageHeight = natH * scale;
			}
		} else {
			Dimension size = backgroundImage.size;
			imageWidth = LayoutUtils.computeDimensionWidth(size, originWidth);
			imageHeight = LayoutUtils.computeDimensionHeight(size, originHeight);
			if (size.getWidthType() == LengthType.AUTO) {
				if (size.getHeightType() == LengthType.AUTO) {
					throw new IllegalStateException();
				}
				imageWidth = sizeless ? originWidth
						: imageHeight * backgroundImage.image.getWidth() / backgroundImage.image.getHeight();
			} else if (size.getHeightType() == LengthType.AUTO) {
				imageHeight = sizeless ? originHeight
						: imageWidth * backgroundImage.image.getHeight() / backgroundImage.image.getWidth();
			}
		}

		// Also reject zero intrinsic image sizes: proceeding to scale calculation (lines 265-266)
		// with zero creates a Pattern (BufferedImage) with an Infinity scale and aborts the entire
		// conversion with "Width (0) and height (0) cannot be <= 0".
		if (!(imageWidth > 0 && imageHeight > 0 && backgroundImage.image.getWidth() > 0
				&& backgroundImage.image.getHeight() > 0)) {
			return null;
		}
		double offX = originX;
		double offY = originY;
		if (backgroundImage.attachment == BackgroundImage.ATTACHMENT_FIXED) {
			// Fixed position
			offX -= x;
			offY -= y;
		}

		// Position
		Offset pos = backgroundImage.position;
		switch (pos.getXType()) {
		case ABSOLUTE:
			offX += pos.getX();
			break;
		case RELATIVE:
			offX += pos.getX() * (originWidth - imageWidth);
			break;
		case MIXED:
			// Positions using calc(100% - 10px) or four-value syntax (right 10px) (2026-08-29).
			// Previously, an exception here failed the entire conversion.
			offX += pos.getX() + pos.getXRatio() * (originWidth - imageWidth);
			break;
		case AUTO:
		default:
			throw new IllegalStateException();
		}
		switch (pos.getYType()) {
		case ABSOLUTE:
			offY += pos.getY();
			break;
		case RELATIVE:
			offY += pos.getY() * (originHeight - imageHeight);
			break;
		case MIXED:
			offY += pos.getY() + pos.getYRatio() * (originHeight - imageHeight);
			break;
		case AUTO:
		default:
			throw new IllegalStateException();
		}

		return new ImagePlacement(offX, offY, imageWidth, imageHeight);
	}

	/** Whether this background has an image whose origin must continue across slice fragments. */
	public boolean hasScrollImage() {
		if (this.layers != null) {
			for (final Layer layer : this.layers) {
				if (layer instanceof BackgroundImage image && image.attachment == BackgroundImage.ATTACHMENT_SCROLL) {
					return true;
				}
			}
		}
		return false;
	}

	/** The image paint's page-axis end inside this fragment; other background kinds keep their old full extent. */
	public double paintedPageExtent(final WritingMode flow, final double width, final double height,
			final RectBorder border, final Insets padding, final Slice slice) {
		final double full = flow.isVertical() ? width : height;
		if (this.backgroundPaint != null) {
			return full;
		}
		if (this.layers == null) {
			return 0;
		}
		final ImageArea fragment = new ImageArea(0, 0, width, height,
				border.getLeft().width, border.getTop().width, border.getRight().width, border.getBottom().width,
				padding.getLeft(), padding.getTop(), padding.getRight(), padding.getBottom());
		final Rectangle2D clip = clipShape(this.backgroundClip, 0, 0, width, height, border,
				fragment.pbLeft, fragment.pbTop, fragment.pbRight, fragment.pbBottom,
				fragment.ppLeft, fragment.ppTop, fragment.ppRight, fragment.ppBottom).getBounds2D();
		double end = 0;
		for (int i = 0; i < this.layers.length; ++i) {
			if (!(this.layers[i] instanceof BackgroundImage image)
					|| image.attachment != BackgroundImage.ATTACHMENT_SCROLL) {
				return full;
			}
			final ImagePlacement placement = imagePlacement(image, slice == null ? fragment : slice.area(fragment),
					this.getBackgroundOrigin(i));
			if (placement == null) {
				continue;
			}
			final Rectangle2D painted = placement.intersection(image.repeat, clip);
			if (!painted.isEmpty()) {
				end = Math.max(end, switch (flow) {
				case TB -> painted.getMaxY();
				case LR -> painted.getMaxX();
				case RL -> width - painted.getMinX();
				});
			}
		}
		return end;
	}

	/**
	 * Returns true if the background is visible.
	 *
	 * @return
	 */
	public boolean isVisible() {
		return this.backgroundPaint != null || this.layers != null;
	}

	public String toString() {
		return super.toString() + "[paint=" + this.getBackgroundPaint() + ",layers="
				+ java.util.Arrays.toString(this.layers) + "]";
	}
}
