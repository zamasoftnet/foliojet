package net.zamasoft.foliojet.layout.box;

import java.awt.geom.AffineTransform;
import java.awt.geom.GeneralPath;

import net.zamasoft.foliojet.layout.box.impl.PageBox;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.pdfg2d.font.FontMetricsImpl;
import net.zamasoft.pdfg2d.font.ImageFont;
import net.zamasoft.pdfg2d.font.ShapedFont;
import net.zamasoft.pdfg2d.gc.font.util.FontUtils;
import net.zamasoft.pdfg2d.gc.text.Text;
import net.zamasoft.pdfg2d.gc.text.TextClip;

/**
 * Receives the text runs that {@link IBox#textShape} walks (2026-10-09).
 */
@FunctionalInterface
public interface TextShapeSink {
	/**
	 * Receives one run.
	 *
	 * @param text      the text
	 * @param transform the transform from the run's space, where the text would be drawn at (0, 0), to the space
	 *                  of the walk
	 */
	public void text(Text text, AffineTransform transform);

	/**
	 * Receives one replaced box, a picture for instance, that is not transparent.
	 *
	 * @param x         where it is drawn in its container's space
	 * @param y         see {@code x}
	 * @param width     its width
	 * @param height    its height
	 * @param transform the transform from that space to the space of the walk
	 */
	public default void replaced(final double x, final double y, final double width, final double height,
			final AffineTransform transform) {
	}

	/**
	 * This sink for what stands in the containing block of absolutely positioned boxes whose padding box starts at the
	 * place. Only a sink that takes such boxes ({@link #containingBlock}) keeps it (2026-12-25).
	 *
	 * @param x where the padding box starts in the space of the walk
	 * @param y see {@code x}
	 * @return the sink for the contents
	 */
	public default TextShapeSink inContainingBlock(final double x, final double y) {
		return this;
	}

	/**
	 * Where the containing block of absolutely positioned boxes starts, {@code null} for a sink that leaves such boxes
	 * out, as {@code background-clip: text} does.
	 */
	public default java.awt.geom.Point2D containingBlock() {
		return null;
	}

	/**
	 * A sink that adds the glyph outlines of fonts that have them to {@code path} and leaves out the rest.
	 *
	 * @param path the path to add to
	 * @return the sink
	 */
	public static TextShapeSink outlines(final GeneralPath path) {
		return (text, transform) -> {
			if (((FontMetricsImpl) text.getFontMetrics()).getFont() instanceof ShapedFont font) {
				FontUtils.addTextPath(path, font, text, transform);
			}
		};
	}

	/**
	 * A sink that adds the runs to {@code clip} for {@code background-clip: text}. Glyphs drawn as images (emoji
	 * images) have no shape to clip with: they are left out with a warning.
	 *
	 * @param pageBox the page, for the warning
	 * @param clip    the clip to add to
	 * @return the sink
	 */
	public static TextShapeSink backgroundClip(final PageBox pageBox, final TextClip clip) {
		return (text, transform) -> {
			if (((FontMetricsImpl) text.getFontMetrics()).getFont() instanceof ImageFont) {
				final String c = new String(text.getChars(), 0, text.getCharCount());
				final StringBuilder codes = new StringBuilder();
				for (int j = 0; j < c.length(); ++j) {
					codes.append("[").append(Integer.toHexString(c.charAt(j))).append("]");
				}
				pageBox.getUserAgent().message(MessageCodes.WARN_MISSING_FONT_OUTLINE, c + codes);
				return;
			}
			clip.add(text, transform);
		};
	}
}
