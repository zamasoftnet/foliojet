package net.zamasoft.foliojet.css.impl.part;

import java.awt.geom.Rectangle2D;

import net.zamasoft.foliojet.layout.box.content.BoxTextImage;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.paint.Color;

/**
 * Default substitute (broken-image=none) for an {@code <img>} that fails to load
 * (2026-08-06).
 *
 * <p>
 * Previously, a failed image load set no {@link Image} at all, so the element degraded
 * to a normal inline box instead of a replaced box. This caused CSS
 * {@code width}/{@code height} (including both HTML attribute hints and author CSS overrides)
 * to be ignored entirely. The defect appeared on an actual woocommerce.com documentation page:
 * when an image failed to load inside a {@code display:table} figure (the WordPress image caption
 * pattern), no element remained to determine the width. The entire table collapsed to
 * min-content (the longest word's width), and the figcaption became a tall column
 * with one word per line.
 * </p>
 *
 * <p>
 * Unlike {@link NullImage}, this draws the alt string (drawing nothing would simply
 * lose the alternative text that was previously visible). Unlike {@link BrokenImage},
 * it does not draw a red cross (broken-image=none means "show only the alt string
 * without decoration").
 * </p>
 *
 * <p>
 * A replaced box draws it at its own size in the element's color and font size ({@link BoxTextImage}, 2026-12-14), as
 * browsers draw the alt string: nothing when the color is transparent, as Next.js sets on its images to hide the alt
 * string while they load. {@link #drawTo} keeps the 40pt square for other uses.
 * </p>
 */
public class AltTextImage implements Image, BoxTextImage {
	/** The space between the box's edge and the alt string. */
	private static final double INSET = 3;

	protected static final double WIDTH = 40, HEIGHT = 40;

	/** The size Chrome gives an image without an alt attribute that failed to load, in pt ({@link #textSize}). */
	private static final double ICON = 12;

	protected final UserAgent ua;

	protected final String alt;

	public AltTextImage(UserAgent ua, String alt) {
		this.ua = ua;
		this.alt = alt;
	}

	public double getWidth() {
		return WIDTH;
	}

	public double getHeight() {
		return HEIGHT;
	}

	public String getAltString() {
		return this.alt;
	}

	@Override
	public Image inBox(final double width, final double height, final Color color, final double fontSize) {
		return new InBox(this.ua, this.alt, width, height, color, fontSize);
	}

	@Override
	public double[] textSize(final double width, final double fontSize) {
		if (this.alt == null) {
			// No alt attribute: the 16px of Chrome's broken-image icon (an empty alt is nothing)
			return new double[] { ICON, ICON };
		}
		if (this.alt.isEmpty() || !(fontSize > 0)) {
			return new double[] { 0, 0 };
		}
		try {
			final double[] lines = LayoutUtils.measureText(this.ua.getFontManager(),
					this.ua.getDefaultFontPolicy().asFontPolicyList(), fontSize, this.alt,
					LayoutUtils.isNone(width) ? Double.MAX_VALUE : Math.max(fontSize, width - INSET * 2));
			return new double[] { lines[0] + INSET * 2, lines[1] + INSET * 2 };
		} catch (final GraphicsException e) {
			return new double[] { WIDTH, HEIGHT };
		}
	}

	/** The alt string in a box of its own size ({@link #inBox}). */
	public static final class InBox implements Image {
		private final UserAgent ua;

		private final String alt;

		private final double width, height;

		private final Color color;

		private final double fontSize;

		private InBox(final UserAgent ua, final String alt, final double width, final double height, final Color color,
				final double fontSize) {
			this.ua = ua;
			this.alt = alt;
			this.width = width;
			this.height = height;
			this.color = color;
			this.fontSize = fontSize;
		}

		@Override
		public double getWidth() {
			return this.width;
		}

		@Override
		public double getHeight() {
			return this.height;
		}

		@Override
		public String getAltString() {
			return this.alt;
		}

		@Override
		public void drawTo(final GC gc) throws GraphicsException {
			if (this.alt == null || this.alt.isEmpty() || (this.color != null && this.color.getAlpha() == 0)
					|| !(this.fontSize > 0)) {
				return;
			}
			final double size = this.fittedSize();
			try (final var state = gc.begin()) {
				gc.clip(new Rectangle2D.Double(0, 0, this.width, this.height));
				if (this.color != null) {
					gc.setFillPaint(this.color);
				}
				LayoutUtils.drawText(gc, this.ua.getDefaultFontPolicy().asFontPolicyList(), size, this.alt, INSET,
						INSET, Math.max(size, this.width - INSET * 2));
			}
		}

		/**
		 * The element's font size, or the largest smaller one down to the 5pt the alt string used to be set in, at
		 * which it fits the box in whole words (2026-12-14, the A/B of rounds 51-60). An image without a size takes
		 * the 40pt square, where "Translational Cancer Research" at 12pt was cut to "Translat / Cancer / Researc"
		 * (amegroups.com). Browsers make such an image as large as its alt string instead.
		 */
		private double fittedSize() throws GraphicsException {
			final double width = this.width - INSET * 2, height = this.height - INSET * 2;
			final double min = Math.min(this.fontSize, 5);
			double size = this.fontSize;
			while (size > min) {
				final double[] lines = LayoutUtils.measureText(this.ua.getFontManager(),
						this.ua.getDefaultFontPolicy().asFontPolicyList(), size, this.alt, Math.max(size, width));
				if (lines[0] <= width + 0.01 && lines[1] <= height + 0.01) {
					return size;
				}
				size = Math.max(min, size * 0.9);
			}
			return min;
		}
	}

	public void drawTo(GC gc) throws GraphicsException {
		if (this.alt != null && this.alt.length() > 0) {
			try (final var state = gc.begin()) {
				// The alt string stays inside the image. It is set in this 40pt square and scaled with it to the
				// element's box, so a long alt in a large box ran far below it over the next text (The Met, 2026-12-05)
				gc.clip(new Rectangle2D.Double(0, 0, WIDTH, HEIGHT));
				LayoutUtils.drawText(gc, this.ua.getDefaultFontPolicy().asFontPolicyList(), 5, this.alt, 3, 3,
						WIDTH - 6);
			}
		}
	}
}
