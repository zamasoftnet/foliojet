package net.zamasoft.foliojet.layout.box.content;

import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.paint.Color;

/**
 * An image that stands for text of its element, as the alt string of an image that failed to load (2026-12-14). It is
 * drawn in the element's content box at that box's size, in the element's color and font size, instead of being
 * scaled with the box as an image is: scaled, the alt string of a Next.js image that fills its card, or the page,
 * came out at 79pt over the content, and in black although the image is {@code color: transparent} to hide it
 * (real-site round 57, alko.fi, whose images the site refused).
 */
public interface BoxTextImage {
	/**
	 * The image to draw in a content box of {@code width} by {@code height}: its natural size is that box.
	 *
	 * @param color    the element's text color, or null for the default
	 * @param fontSize the element's font size
	 */
	public Image inBox(double width, double height, Color color, double fontSize);

	/**
	 * The size of the text set in a content box {@code width} wide ({@code LayoutUtils.NONE}: on one line), inside
	 * the margin {@link #inBox} leaves: {width, height}; zeros for an empty text, a 12pt icon's size without any. A
	 * replaced box with only one axis set
	 * takes the other from it, as browsers lay out the alt string of an image that failed to load (2026-12-20,
	 * real-site round 90, shopfa.com: lazy logos of {@code src=""} and {@code width: 100%} took the square of the
	 * 40pt box and filled 19 pages; Chrome gives each one line).
	 */
	public double[] textSize(double width, double fontSize);
}
