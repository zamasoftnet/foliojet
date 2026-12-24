package net.zamasoft.foliojet.layout.util;

import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.zamasoft.foliojet.layout.box.params.Border;
import net.zamasoft.foliojet.layout.box.params.RectBorder;
import net.zamasoft.foliojet.layout.box.params.RectBorder.Radius;
import net.zamasoft.foliojet.layout.part.TableCollapsedBorders;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.paint.Color;
import net.zamasoft.pdfg2d.gc.paint.RGBColor;

/**
 * Draws borders of boxes and tables.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: BorderRenderer.java 1554 2018-04-26 03:34:02Z miyabe $
 */
public class BorderRenderer {
	public static BorderRenderer INSTANCE = new BorderRenderer();

	/** Solid line */
	public static final double[] STROKE_SOLID = new double[0];

	/** Dotted line */
	public static final double[] STROKE_DOTTED = new double[] { 1, 2 };

	/** Dashed line */
	public static final double[] STROKE_DASHED = new double[] { 3, 3 };

	private BorderRenderer() {
		// private
	}

	protected static void setStroke(GC gc, double w, double[] pattern) {
		gc.setLineWidth(w);
		if (pattern.length == 0 || w == 1) {
			gc.setLinePattern(pattern);
			return;
		}
		double[] p = new double[pattern.length];
		for (int i = 0; i < p.length; ++i) {
			p[i] = pattern[i] * w;
		}
		gc.setLinePattern(p);
	}

	protected Color brighter(Color color) {
		float r = color.getRed();
		float g = color.getGreen();
		float b = color.getBlue();
		return RGBColor.create(r + (1f - r) / 2, g + (1f - g) / 2, b + (1f - b) / 2);
	}

	protected Color darker(Color color) {
		float r = color.getRed();
		float g = color.getGreen();
		float b = color.getBlue();
		return RGBColor.create(r / 2, g / 2, b / 2);
	}

	protected void drawBottomDoubleLine(GC gc, RectBorder border, double tx, double ty, double width, double height)
			throws GraphicsException {
		double w = border.getBottom().width / 3.0;
		double y = height - border.getBottom().width / 2.0;
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.getBottom().color);
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.draw(new Line2D.Double(border.getLeft().width / 6.0 + tx, y + w + ty,
					width - border.getRight().width / 6.0 + tx, y + w + ty));
			gc.draw(new Line2D.Double(border.getLeft().width / 6.0 + tx, y - w + ty,
					width - border.getRight().width / 6.0 + tx, y - w + ty));
		}
	}

	protected void drawRightDoubleLine(GC gc, RectBorder border, double tx, double ty, double width, double height)
			throws GraphicsException {
		double w = border.getRight().width / 3f;
		double x = width - border.getRight().width / 2.0;
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.getRight().color);
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.draw(new Line2D.Double(x + w + tx, border.getTop().width / 6.0 + ty, x + w + tx,
					height - border.getBottom().width / 6.0 + ty));
			gc.draw(new Line2D.Double(x - w + tx, border.getTop().width / 6.0 + ty, x - w + tx,
					height - border.getBottom().width / 6.0 + ty));
		}
	}

	protected void drawTopDoubleLine(GC gc, RectBorder border, double tx, double ty, double width, double height)
			throws GraphicsException {
		double w = border.getTop().width / 3f;
		double y = border.getTop().width / 2.0;
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.getTop().color);
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.draw(new Line2D.Double(border.getLeft().width / 6.0 + tx, y - w + ty,
					width - border.getRight().width / 6.0 + tx, y - w + ty));
			gc.draw(new Line2D.Double(border.getLeft().width / 6.0 + tx, y + w + ty,
					width - border.getRight().width / 6.0 + tx, y + w + ty));
		}
	}

	protected void drawLeftDoubleLine(GC gc, RectBorder border, double tx, double ty, double width, double height)
			throws GraphicsException {
		double w = border.getLeft().width / 3f;
		double x = border.getLeft().width / 2.0;
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.getLeft().color);
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.draw(new Line2D.Double(x - w + tx, border.getTop().width / 6.0 + ty, x - w + tx,
					height - border.getBottom().width / 6.0 + ty));
			gc.draw(new Line2D.Double(x + w + tx, border.getTop().width / 6.0 + ty, x + w + tx,
					height - border.getBottom().width / 6.0 + ty));
		}
	}

	protected void drawBottomSimpleLine(GC gc, RectBorder border, double tx, double ty, double width, double height)
			throws GraphicsException {
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.getBottom().color);
			double y = height - border.getBottom().width / 2.0;
			gc.draw(new Line2D.Double(tx, y + ty, width + tx, y + ty));
		}
	}

	protected void drawRightSimpleLine(GC gc, RectBorder border, double tx, double ty, double width, double height)
			throws GraphicsException {
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.getRight().color);
			double x = width - border.getRight().width / 2.0;
			gc.draw(new Line2D.Double(x + tx, ty, x + tx, height + ty));
		}
	}

	protected void drawTopSimpleLine(GC gc, RectBorder border, double tx, double ty, double width, double height)
			throws GraphicsException {
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.getTop().color);
			double y = border.getTop().width / 2.0;
			gc.draw(new Line2D.Double(tx, y + ty, width + tx, y + ty));
		}
	}

	protected void drawLeftSimpleLine(GC gc, RectBorder border, double tx, double ty, double width, double height)
			throws GraphicsException {
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.getLeft().color);
			double x = border.getLeft().width / 2.0;
			gc.draw(new Line2D.Double(x + tx, ty, x + tx, height + ty));
		}
	}

	protected void drawRightGrooveLine(GC gc, RectBorder border, boolean ridge, double tx, double ty, double width,
			double height) throws GraphicsException {
		Color color = border.getRight().color;
		double w = border.getRight().width / 2.0;
		double x = width - border.getRight().width / 2.0;
		try (final var gcState = gc.begin()) {
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(ridge ? this.darker(color) : this.brighter(color));
			gc.draw(new Line2D.Double(x + w / 2.0 + tx, border.getTop().width / 4.0 + ty, x + w / 2.0 + tx,
					height - border.getBottom().width / 4.0 + ty));
			gc.setStrokePaint(ridge ? this.brighter(color) : this.darker(color));
			gc.draw(new Line2D.Double(x - w / 2.0 + tx, border.getTop().width / 4.0 + ty, x - w / 2.0 + tx,
					height - border.getBottom().width / 4.0 + ty));
		}
	}

	protected void drawLeftInsetLine(GC gc, RectBorder border, boolean outset, double tx, double ty, double width,
			double height) throws GraphicsException {
		Color color = border.getLeft().color;
		try (final var gcState = gc.begin()) {
			setStroke(gc, border.getLeft().width, BorderRenderer.STROKE_SOLID);
			double x = border.getLeft().width / 2.0;
			gc.setStrokePaint(outset ? this.brighter(color) : this.darker(color));
			gc.draw(new Line2D.Double(x + tx, border.getTop().width / 2.0 + ty, x + tx,
					height - border.getBottom().width / 2.0 + ty));
		}
	}

	protected void drawBottomGrooveLine(GC gc, RectBorder border, boolean ridge, double tx, double ty, double width,
			double height) throws GraphicsException {
		Color color = border.getBottom().color;
		double w = border.getBottom().width / 2.0;
		double y = height - border.getBottom().width / 2.0;
		try (final var gcState = gc.begin()) {
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(ridge ? this.darker(color) : this.brighter(color));
			gc.draw(new Line2D.Double(border.getLeft().width / 4.0 + tx, y + w / 2.0 + ty,
					width - border.getRight().width / 4.0 + tx, y + w / 2.0 + ty));
			gc.setStrokePaint(ridge ? this.brighter(color) : this.darker(color));
			gc.draw(new Line2D.Double(border.getLeft().width / 4.0 + tx, y - w / 2.0 + ty,
					width - border.getRight().width / 4.0 + tx, y - w / 2.0 + ty));
		}
	}

	protected void drawLeftGrooveLine(GC gc, RectBorder border, boolean ridge, double tx, double ty, double width,
			double height) throws GraphicsException {
		Color color = border.getLeft().color;
		double w = border.getLeft().width / 2.0;
		double x = border.getLeft().width / 2.0;
		try (final var gcState = gc.begin()) {
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(ridge ? this.brighter(color) : this.darker(color));
			gc.draw(new Line2D.Double(x - w / 2.0 + tx, border.getTop().width / 4.0 + ty, x - w / 2.0 + tx,
					height - border.getBottom().width / 4.0 + ty));
			gc.setStrokePaint(ridge ? this.darker(color) : this.brighter(color));
			gc.draw(new Line2D.Double(x + w / 2.0 + tx, border.getTop().width / 4.0 + ty, x + w / 2.0 + tx,
					height - border.getBottom().width / 4.0 + ty));
		}
	}

	protected void drawTopInsetLine(GC gc, RectBorder border, boolean outset, double tx, double ty, double width,
			double height) throws GraphicsException {
		Color color = border.getTop().color;
		try (final var gcState = gc.begin()) {
			setStroke(gc, border.getTop().width, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(outset ? this.brighter(color) : this.darker(color));
			double y = border.getTop().width / 2.0;
			gc.draw(new Line2D.Double(border.getLeft().width / 2.0 + tx, y + ty, width - border.getRight().width / 2.0 + tx,
					y + ty));
		}
	}

	protected void drawRightInsetLine(GC gc, RectBorder border, boolean outset, double tx, double ty, double width,
			double height) throws GraphicsException {
		Color color = border.getRight().color;
		try (final var gcState = gc.begin()) {
			setStroke(gc, border.getRight().width, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(outset ? this.darker(color) : this.brighter(color));
			double x = width - border.getRight().width / 2.0;
			gc.draw(new Line2D.Double(x + tx, border.getTop().width / 2.0 + ty, x + tx,
					height - border.getBottom().width / 2.0 + ty));
		}
	}

	protected void drawTopGrooveLine(GC gc, RectBorder border, boolean ridge, double tx, double ty, double width,
			double height) throws GraphicsException {
		Color color = border.getTop().color;
		double w = border.getTop().width / 2.0;
		double y = border.getTop().width / 2.0;
		try (final var gcState = gc.begin()) {
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(ridge ? this.brighter(color) : this.darker(color));
			gc.draw(new Line2D.Double(border.getLeft().width / 4.0 + tx, y - w / 2.0 + ty,
					width - border.getRight().width / 4.0 + tx, y - w / 2.0 + ty));
			gc.setStrokePaint(ridge ? this.darker(color) : this.brighter(color));
			gc.draw(new Line2D.Double(border.getLeft().width / 4.0 + tx, y + w / 2.0 + ty,
					width - border.getRight().width / 4.0 + tx, y + w / 2.0 + ty));
		}
	}

	protected void drawBottomInsetLine(GC gc, RectBorder border, boolean outset, double tx, double ty, double width,
			double height) throws GraphicsException {
		Color color = border.getBottom().color;
		try (final var gcState = gc.begin()) {
			setStroke(gc, border.getBottom().width, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(outset ? this.darker(color) : this.brighter(color));
			double y = height - border.getBottom().width / 2.0;
			gc.draw(new Line2D.Double(border.getLeft().width / 2.0 + tx, y + ty, width - border.getRight().width / 2.0 + tx,
					y + ty));
		}
	}

	/** Draws four equal sides of a box with square corners as one stroked rectangle. */
	protected void drawRect(GC gc, Border border, double x, double y, double width, double height)
			throws GraphicsException {
		final short style = border.style;
		final double w = border.width;
		final Color color = border.color;
		try (final var gcState = gc.begin()) {
			switch (style) {
			case Border.SOLID:
				setStroke(gc, w, BorderRenderer.STROKE_SOLID);
				break;

			case Border.DASHED:
				setStroke(gc, w, BorderRenderer.STROKE_DASHED);
				break;

			case Border.DOTTED:
				setStroke(gc, w, BorderRenderer.STROKE_DOTTED);
				break;

			case Border.DOUBLE:
				setStroke(gc, w / 3.0, BorderRenderer.STROKE_SOLID);
				break;
			default:
				throw new IllegalStateException();
			}
			gc.setStrokePaint(color);
			if (style == Border.DOUBLE) {
				gc.draw(new Rectangle2D.Double(w / 6.0 + x, w / 6.0 + y, width - w / 3.0, height - w / 3.0));
				gc.draw(new Rectangle2D.Double(w * 5.0 / 6.0 + x, w * 5.0 / 6.0 + y, width - w * 5.0 / 3.0,
						height - w * 5.0 / 3.0));
			} else {
				gc.draw(new Rectangle2D.Double(w / 2.0 + x, w / 2.0 + y, width - w, height - w));
			}
		}
	}

	protected void clipTopTrapezium(GC gc, Border border, double w1, double w2, double x, double y, double length)
			throws GraphicsException {
		length -= w1 + w2;
		y += border.width;
		x += w1;
		GeneralPath path = new GeneralPath(GeneralPath.WIND_EVEN_ODD, 4);
		path.moveTo((float) x, (float) y);
		path.lineTo((float) (x + length), (float) y);
		path.lineTo((float) (x + length + w2), (float) (y - border.width));
		path.lineTo((float) (x - w1), (float) (y - border.width));
		gc.clip(path);
	}

	protected void clipBottomTrapezium(GC gc, Border border, double w1, double w2, double x, double y, double length)
			throws GraphicsException {
		length -= w1 + w2;
		y -= border.width;
		x += w1;
		GeneralPath path = new GeneralPath(GeneralPath.WIND_EVEN_ODD, 4);
		path.moveTo((float) x, (float) y);
		path.lineTo((float) (x + length), (float) y);
		path.lineTo((float) (x + length + w2), (float) (y + border.width));
		path.lineTo((float) (x - w1), (float) (y + border.width));
		gc.clip(path);
	}

	protected void clipLeftTrapezium(GC gc, Border border, double w1, double w2, double x, double y, double length)
			throws GraphicsException {
		length -= w1 + w2;
		x += border.width;
		y += w1;
		GeneralPath path = new GeneralPath(GeneralPath.WIND_EVEN_ODD, 4);
		path.moveTo((float) x, (float) y);
		path.lineTo((float) x, (float) (y + length));
		path.lineTo((float) (x - border.width), (float) (y + length + w2));
		path.lineTo((float) (x - border.width), (float) (y - w1));
		gc.clip(path);
	}

	protected void clipRightTrapezium(GC gc, Border border, double w1, double w2, double x, double y, double length)
			throws GraphicsException {
		length -= w1 + w2;
		x -= border.width;
		y += w1;
		GeneralPath path = new GeneralPath(GeneralPath.WIND_EVEN_ODD, 4);
		path.moveTo((float) x, (float) y);
		path.lineTo((float) x, (float) (y + length));
		path.lineTo((float) (x + border.width), (float) (y + length + w2));
		path.lineTo((float) (x + border.width), (float) (y - w1));
		gc.clip(path);
	}

	protected void drawHorizontalSimpleLine(GC gc, Border border, double x, double y, double length)
			throws GraphicsException {
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.color);
			gc.draw(new Line2D.Double(x, y, x + length, y));
		}
	}

	protected void drawVerticalSimpleLine(GC gc, Border border, double x, double y, double length)
			throws GraphicsException {
		try (final var gcState = gc.begin()) {
			gc.setStrokePaint(border.color);
			gc.draw(new Line2D.Double(x, y, x, y + length));
		}
	}

	protected void drawHorizontalGrooveLine(GC gc, Border border, double x, double y, double length, boolean ridge)
			throws GraphicsException {
		Color color = border.color;
		double w = border.width / 2.0;
		try (final var gcState = gc.begin()) {
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(ridge ? this.darker(color) : this.brighter(color));
			gc.draw(new Line2D.Double(x, y + w / 2.0, x + length, y + w / 2.0));
			gc.setStrokePaint(ridge ? this.brighter(color) : this.darker(color));
			gc.draw(new Line2D.Double(x, y - w / 2.0, x + length, y - w / 2.0));
		}
	}

	protected void drawVerticalGrooveLine(GC gc, Border border, double x, double y, double length, boolean ridge)
			throws GraphicsException {
		Color color = border.color;
		double w = border.width / 2.0;
		// Scope the state as in the horizontal version (drawHorizontalGrooveLine). Until 2026-10-04 it was unscoped, so
		// groove/ridge table borders and column rules leaked line width and color into subsequent drawing
		try (final var gcState = gc.begin()) {
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(ridge ? this.darker(color) : this.brighter(color));
			gc.draw(new Line2D.Double(x + w / 2.0, y, x + w / 2.0, y + length));
			gc.setStrokePaint(ridge ? this.brighter(color) : this.darker(color));
			gc.draw(new Line2D.Double(x - w / 2.0, y, x - w / 2.0, y + length));
		}
	}

	protected void drawHorizontalDoubleLine(GC gc, Border border, double x, double y, double length)
			throws GraphicsException {
		Color color = border.color;
		double w = border.width / 3.0;
		try (final var gcState = gc.begin()) {
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(color);
			gc.draw(new Line2D.Double(x, y + w, x + length, y + w));
			gc.draw(new Line2D.Double(x, y - w, x + length, y - w));
		}
	}

	protected void drawVerticalDoubleLine(GC gc, Border border, double x, double y, double length)
			throws GraphicsException {
		Color color = border.color;
		double w = border.width / 3.0;
		try (final var gcState = gc.begin()) {
			setStroke(gc, w, BorderRenderer.STROKE_SOLID);
			gc.setStrokePaint(color);
			gc.draw(new Line2D.Double(x + w, y, x + w, y + length));
			gc.draw(new Line2D.Double(x - w, y, x - w, y + length));
		}
	}

	/**
	 * Draws collapsed table borders.
	 *
	 * @param gc
	 * @param borders
	 * @param x
	 * @param y
	 */
	public void drawTableCollapseBorders(final GC gc, final TableCollapsedBorders borders, final double x,
			final double y, final boolean vertical) throws GraphicsException {
		int cols = borders.getColumnCount();
		int rows = borders.getRowCount();
		class TBorder implements Comparable<Object> {
			final Border border;
			final double x, y, l;
			final boolean v;

			TBorder(Border border, double x, double y, double l, boolean v) {
				this.border = border;
				this.x = x;
				this.y = y;
				this.l = l;
				this.v = v;
			}

			void draw() throws GraphicsException {
				if (this.v) {
					BorderRenderer.this.drawVerticalBorder(gc, this.border, this.x, this.y, this.l);
				} else {
					BorderRenderer.this.drawHorizontalBorder(gc, this.border, this.x, this.y, this.l);
				}
			}

			public int compareTo(Object o) {
				TBorder tb = (TBorder) o;
				return -this.border.compareTo(tb.border);
			}
		}
		List<TBorder> list = new ArrayList<TBorder>();

		// Draw vertical lines
		if (vertical) {
			double cy = y;
			for (int index = 0; index <= cols; ++index) {
				double cx = x;
				for (int row = rows - 1; row >= 0; --row) {
					double ch = borders.getRowSize(row);
					Border border = borders.getVBorder(row, index);
					if (border != null && border.isVisible()) {
						double xx = cx;
						double yy = cy;
						double hh = ch;

						{
							Border ul = index == 0 ? null : borders.getHBorder(index - 1, row + 1);
							Border ur = index == cols ? null : borders.getHBorder(index, row + 1);
							double bw = Math.max(ul == null ? 0 : ul.width, ur == null ? 0 : ur.width) / 2.0;
							if (bw != 0) {
								xx -= bw;
								hh += bw;
							}
						}
						{
							Border bl = index == 0 ? null : borders.getHBorder(index - 1, row);
							Border br = index == cols ? null : borders.getHBorder(index, row);
							double bw = Math.max(bl == null ? 0 : bl.width, br == null ? 0 : br.width) / 2.0;
							if (bw != 0) {
								hh += bw;
							}
						}

						switch (border.style) {
						case Border.NONE:
						case Border.HIDDEN:
							break;
						default:
							list.add(new TBorder(border, xx, yy, hh, false));
							break;
						}
					}
					cx += ch;
				}
				if (index != cols) {
					cy += borders.getColumnSize(index);
				}
			}
		} else {
			double cx = x;
			for (int index = 0; index <= cols; ++index) {
				double cy = y;
				for (int row = 0; row < rows; ++row) {
					double ch = borders.getRowSize(row);
					Border border = borders.getVBorder(row, index);
					if (border != null && border.isVisible()) {
						double xx = cx;
						double yy = cy;
						double hh = ch;

						{
							Border ul = index == 0 ? null : borders.getHBorder(index - 1, row);
							Border ur = index == cols ? null : borders.getHBorder(index, row);
							double bw = Math.max(ul == null ? 0 : ul.width, ur == null ? 0 : ur.width) / 2.0;
							if (bw != 0) {
								yy -= bw;
								hh += bw;
							}
						}
						{
							Border bl = index == 0 ? null : borders.getHBorder(index - 1, row + 1);
							Border br = index == cols ? null : borders.getHBorder(index, row + 1);
							double bw = Math.max(bl == null ? 0 : bl.width, br == null ? 0 : br.width) / 2.0;
							if (bw != 0) {
								hh += bw;
							}
						}

						switch (border.style) {
						case Border.NONE:
						case Border.HIDDEN:
							break;
						default:
							list.add(new TBorder(border, xx, yy, hh, true));
							break;
						}
					}
					cy += ch;
				}
				if (index != cols) {
					cx += borders.getColumnSize(index);
				}
			}
		}

		// Draw horizontal lines
		if (vertical) {
			double cx = x;
			for (int index = rows; index >= 0; --index) {
				double cy = y;
				for (int col = 0; col < cols; ++col) {
					double cw = borders.getColumnSize(col);
					Border border = borders.getHBorder(col, index);
					if (border != null && border.isVisible()) {
						double xx = cx;
						double yy = cy;
						double ww = cw;

						{
							Border lu = index == 0 ? null : borders.getVBorder(index - 1, col);
							Border lb = index == rows ? null : borders.getVBorder(index, col);
							double bw = Math.max(lu == null ? 0 : lu.width, lb == null ? 0 : lb.width) / 2.0;
							if (bw != 0) {
								yy -= bw;
								ww += bw;
							}
						}
						{
							Border ru = index == 0 ? null : borders.getVBorder(index - 1, col + 1);
							Border rb = index == rows ? null : borders.getVBorder(index, col + 1);
							double bw = Math.max(ru == null ? 0 : ru.width, rb == null ? 0 : rb.width) / 2.0;
							if (bw != 0) {
								ww += bw;
							}
						}

						switch (border.style) {
						case Border.NONE:
						case Border.HIDDEN:
							break;
						default:
							list.add(new TBorder(border, xx, yy, ww, true));
							break;
						}
					}
					cy += cw;
				}
				if (index > 0) {
					cx += borders.getRowSize(index - 1);
				}
			}
		} else {
			double cy = y;
			for (int index = 0; index <= rows; ++index) {
				double cx = x;
				for (int col = 0; col < cols; ++col) {
					double cw = borders.getColumnSize(col);
					Border border = borders.getHBorder(col, index);
					if (border != null && border.isVisible()) {
						double xx = cx;
						double yy = cy;
						double ww = cw;

						{
							Border lu = index == 0 ? null : borders.getVBorder(index - 1, col);
							Border lb = index == rows ? null : borders.getVBorder(index, col);
							double bw = Math.max(lu == null ? 0 : lu.width, lb == null ? 0 : lb.width) / 2.0;
							if (bw != 0) {
								xx -= bw;
								ww += bw;
							}
						}
						{
							Border ru = index == 0 ? null : borders.getVBorder(index - 1, col + 1);
							Border rb = index == rows ? null : borders.getVBorder(index, col + 1);
							double bw = Math.max(ru == null ? 0 : ru.width, rb == null ? 0 : rb.width) / 2.0;
							if (bw != 0) {
								ww += bw;
							}
						}

						switch (border.style) {
						case Border.NONE:
						case Border.HIDDEN:
							break;
						default:
							list.add(new TBorder(border, xx, yy, ww, false));
							break;
						}
					}
					cx += cw;
				}
				if (index != rows) {
					cy += borders.getRowSize(index);
				}
			}
		}

		// Draw from thinnest to thickest
		Collections.sort(list);
		for (int i = 0; i < list.size(); ++i) {
			final TBorder tb = (TBorder) list.get(i);
			tb.draw();
		}
	}

	/**
	 * Draws a horizontal line.
	 *
	 * @param gc
	 * @param border
	 * @param x
	 * @param y
	 * @param l
	 */
	public void drawHorizontalBorder(GC gc, Border border, double x, double y, double l) {
		switch (border.style) {
		case Border.DOUBLE:
			BorderRenderer.this.drawHorizontalDoubleLine(gc, border, x, y, l);
			break;

		case Border.SOLID:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.width, BorderRenderer.STROKE_SOLID);
				BorderRenderer.this.drawHorizontalSimpleLine(gc, border, x, y, l);
			}
			break;

		case Border.DASHED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.width, BorderRenderer.STROKE_DASHED);
				BorderRenderer.this.drawHorizontalSimpleLine(gc, border, x, y, l);
			}
			break;

		case Border.DOTTED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.width, BorderRenderer.STROKE_DOTTED);
				BorderRenderer.this.drawHorizontalSimpleLine(gc, border, x, y, l);
			}
			break;

		case Border.RIDGE:
		case Border.OUTSET:
			BorderRenderer.this.drawHorizontalGrooveLine(gc, border, x, y, l, true);
			break;

		case Border.GROOVE:
		case Border.INSET:
			BorderRenderer.this.drawHorizontalGrooveLine(gc, border, x, y, l, false);
			break;

		default:
			throw new IllegalStateException();
		}
	}

	/**
	 * Draws a vertical line.
	 *
	 * @param gc
	 * @param border
	 * @param x
	 * @param y
	 * @param l
	 */
	public void drawVerticalBorder(GC gc, Border border, double x, double y, double l) {
		switch (border.style) {
		case Border.DOUBLE:
			BorderRenderer.this.drawVerticalDoubleLine(gc, border, x, y, l);
			break;

		case Border.SOLID:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.width, BorderRenderer.STROKE_SOLID);
				BorderRenderer.this.drawVerticalSimpleLine(gc, border, x, y, l);
			}
			break;

		case Border.DASHED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.width, BorderRenderer.STROKE_DASHED);
				BorderRenderer.this.drawVerticalSimpleLine(gc, border, x, y, l);
			}
			break;

		case Border.DOTTED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.width, BorderRenderer.STROKE_DOTTED);
				BorderRenderer.this.drawVerticalSimpleLine(gc, border, x, y, l);
			}
			break;

		case Border.RIDGE:
		case Border.OUTSET:
			BorderRenderer.this.drawVerticalGrooveLine(gc, border, x, y, l, true);
			break;

		case Border.GROOVE:
		case Border.INSET:
			BorderRenderer.this.drawVerticalGrooveLine(gc, border, x, y, l, false);
			break;

		default:
			throw new IllegalStateException();
		}
	}

	public Shape getBorderShape(RectBorder border, double x, double y, double w, double h) {
		// Resolve border-radius percentages here, after box dimensions are finalized
		final Radius topLeft = border.getTopLeft().resolve(w, h);
		final Radius topRight = border.getTopRight().resolve(w, h);
		final Radius bottomLeft = border.getBottomLeft().resolve(w, h);
		final Radius bottomRight = border.getBottomRight().resolve(w, h);
		return this.getRoundedShape(x, y, w, h, topLeft, topRight, bottomLeft, bottomRight);
	}

	/**
	 * The curve of {@code box}, which lies inside the {@code w} by {@code h} border box of {@code border} at the given
	 * distances from its edges: the padding edge at the border widths, the content edge at the border widths plus the
	 * padding. CSS Backgrounds 3 §5.2: its radii are those of the border edge less the distances, on each axis, and a
	 * corner where that leaves nothing is square. Returns {@code box} itself when all corners are square.
	 */
	public Shape getInnerShape(RectBorder border, double w, double h, Rectangle2D box, double top, double right,
			double bottom, double left) {
		final Radius[] used = Radius.fit(w, h, border.getTopLeft().resolve(w, h), border.getTopRight().resolve(w, h),
				border.getBottomLeft().resolve(w, h), border.getBottomRight().resolve(w, h));
		final Radius topLeft = innerRadius(used[0], left, top), topRight = innerRadius(used[1], right, top);
		final Radius bottomLeft = innerRadius(used[2], left, bottom), bottomRight = innerRadius(used[3], right, bottom);
		if (topLeft == Radius.ZERO_RADIUS && topRight == Radius.ZERO_RADIUS && bottomLeft == Radius.ZERO_RADIUS
				&& bottomRight == Radius.ZERO_RADIUS) {
			return box;
		}
		return this.getRoundedShape(box.getX(), box.getY(), box.getWidth(), box.getHeight(), topLeft, topRight,
				bottomLeft, bottomRight);
	}

	private static Radius innerRadius(final Radius outer, final double horizontal, final double vertical) {
		final double hr = outer.hr - horizontal, vr = outer.vr - vertical;
		return hr > 0 && vr > 0 ? Radius.create(hr, vr) : Radius.ZERO_RADIUS;
	}

	/**
	 * Returns a rectangle shape with resolved corner radii. Extracted so box-shadow/outline can
	 * expand or shrink the border box using the same corner construction (2026-08-29).
	 * Radii must contain no unresolved percentage components.
	 */
	public Shape getRoundedShape(double x, double y, double w, double h, Radius topLeft, Radius topRight,
			Radius bottomLeft, Radius bottomRight) {
		final Radius[] used = Radius.fit(w, h, topLeft, topRight, bottomLeft, bottomRight);
		/* NoAndroid begin */
		if (topLeft == Radius.ZERO_RADIUS && topRight == Radius.ZERO_RADIUS && bottomLeft == Radius.ZERO_RADIUS
				&& bottomRight == Radius.ZERO_RADIUS) {
			// Plain rectangle
			return new Rectangle2D.Double(x, y, w, h);
		}
		if (topLeft.equals(topRight) && topLeft.equals(bottomLeft) && topLeft.equals(bottomRight)) {
			// Simple rounded rectangle
			final Radius radius = used[0];
			return new RoundRectangle2D.Double(x, y, w, h, radius.hr * 2, radius.vr * 2);
		}
		/* NoAndroid end */

		final double topLeftHr = used[0].hr;
		final double topLeftVr = used[0].vr;
		final double topRightHr = used[1].hr;
		final double topRightVr = used[1].vr;
		final double bottomLeftHr = used[2].hr;
		final double bottomLeftVr = used[2].vr;
		final double bottomRightHr = used[3].hr;
		final double bottomRightVr = used[3].vr;

		GeneralPath path = new GeneralPath();

		// Left border
		path.moveTo((float) x, (float) (y + topLeftVr));
		path.lineTo((float) x, (float) (y + h - bottomLeftVr));
		if (bottomLeftHr != 0 || bottomLeftVr != 0) {
			Arc2D arc = new Arc2D.Double(x, y + h - bottomLeftVr * 2, bottomLeftHr * 2, bottomLeftVr * 2, 180, 45,
					Arc2D.OPEN);
			path.append(arc, true);
		}

		// Bottom border
		if (bottomLeftHr != 0 || bottomLeftVr != 0) {
			Arc2D arc = new Arc2D.Double(x, y + h - bottomLeftVr * 2, bottomLeftHr * 2, bottomLeftVr * 2, 225, 45,
					Arc2D.OPEN);
			path.append(arc, true);
		}
		path.lineTo((float) (x + w - bottomRightHr), (float) (y + h));
		if (bottomRightHr != 0 || bottomRightVr != 0) {
			Arc2D arc = new Arc2D.Double(x + w - bottomRightHr * 2, y + h - bottomRightVr * 2, bottomRightHr * 2,
					bottomRightVr * 2, 270, 45, Arc2D.OPEN);
			path.append(arc, true);
		}

		// Right border
		if (bottomRightHr != 0 || bottomRightVr != 0) {
			Arc2D arc = new Arc2D.Double(x + w - bottomRightHr * 2, y + h - bottomRightVr * 2, bottomRightHr * 2,
					bottomRightVr * 2, 315, 45, Arc2D.OPEN);
			path.append(arc, true);
		}
		path.lineTo((float) (x + w), (float) (y + topRightVr));
		if (topRightHr != 0 || topRightVr != 0) {
			Arc2D arc = new Arc2D.Double(x + w - topRightHr * 2, y, topRightHr * 2, topRightVr * 2, 0, 45, Arc2D.OPEN);
			path.append(arc, true);
		}

		// Top border
		if (topRightHr != 0 || topRightVr != 0) {
			Arc2D arc = new Arc2D.Double(x + w - topRightHr * 2, y, topRightHr * 2, topRightVr * 2, 45, 45, Arc2D.OPEN);
			path.append(arc, true);
		}
		path.lineTo((float) (x + topLeftHr), (float) y);
		if (topLeftHr != 0 || topLeftVr != 0) {
			Arc2D arc = new Arc2D.Double(x, y, topLeftHr * 2, topLeftVr * 2, 90, 45, Arc2D.OPEN);
			path.append(arc, true);
		}

		if (topLeftHr != 0 || topLeftVr != 0) {
			Arc2D arc = new Arc2D.Double(x, y, topLeftHr * 2, topLeftVr * 2, 135, 45, Arc2D.OPEN);
			path.append(arc, true);
		}
		path.closePath();
		return path;
	}

	/**
	 * Draws a box's borders.
	 *
	 * @param gc
	 * @param border
	 * @param x
	 * @param y
	 */
	public void drawRectBorder(GC gc, RectBorder border, double x, double y, double w, double h)
			throws GraphicsException {
		// SPEC css-backgrounds-3 §6: a drawable border image completely replaces
		// border-style rendering. Check before the "draw all four identical sides in one stroke"
		// shortcut below, or it will be bypassed
		if (BorderImageRenderer.INSTANCE.draw(gc, border, x, y, w, h)) {
			return;
		}
		final Border left = border.getLeft();
		final Border top = border.getTop();
		final Border right = border.getRight();
		final Border bottom = border.getBottom();

		// Resolve border-radius percentages here, after box dimensions are finalized, and shrink them to fit
		final Radius[] used = Radius.fit(w, h, border.getTopLeft().resolve(w, h), border.getTopRight().resolve(w, h),
				border.getBottomLeft().resolve(w, h), border.getBottomRight().resolve(w, h));
		for (final Radius radius : used) {
			if (radius.hr > 0 && radius.vr > 0) {
				this.drawRoundedBorder(gc, border, used, x, y, w, h);
				return;
			}
		}

		if (left.isVisible()) {
			// Check whether all border styles are identical
			if (left.style == Border.SOLID || left.style == Border.DOTTED || left.style == Border.DASHED
					|| left.style == Border.DOUBLE) {
				if (left.equals(top) && left.equals(right) && left.equals(bottom)) {
					// If all are identical, simply draw a rectangle
					this.drawRect(gc, left, x, y, w, h);
					return;
				}
			}

			if (left.style >= Border.DOUBLE) {
				// Left border
				try (final var gcState = gc.begin()) {
					if (left.width > 1) {
						this.clipLeftTrapezium(gc, left, top.width, bottom.width, x, y, h);
					}
					this.drawLeftBorder(gc, this, border, x, y, w, h);
				}
			}
		}
		if (top.isVisible() && top.style >= Border.DOUBLE) {
			// Top border
			try (final var gcState = gc.begin()) {
				if (top.width > 1) {
					this.clipTopTrapezium(gc, top, left.width, right.width, x, y, w);
				}
				this.drawTopBorder(gc, this, border, x, y, w, h);
			}
		}
		if (right.isVisible() && right.style >= Border.DOUBLE) {
			// Right border
			try (final var gcState = gc.begin()) {
				if (right.width > 1) {
					this.clipRightTrapezium(gc, right, top.width, bottom.width, x + w, y, h);
				}
				this.drawRightBorder(gc, this, border, x, y, w, h);
			}
		}
		if (bottom.isVisible() && bottom.style >= Border.DOUBLE) {
			// Bottom border
			try (final var gcState = gc.begin()) {
				if (bottom.width > 1) {
					this.clipBottomTrapezium(gc, bottom, left.width, right.width, x, y + h, w);
				}
				this.drawBottomBorder(gc, this, border, x, y, w, h);
			}
		}
	}

	/**
	 * The edges of a border with rounded corners. CSS Backgrounds 3 §5.2: border-radius is the curve of the border
	 * edge; the padding edge has those radii less the border widths, on each axis, and is square where nothing is
	 * left. An edge between the two takes the same share of the widths.
	 *
	 * @param radii the used radii of the top left, top right, bottom left and bottom right corners
	 */
	private record RoundedEdges(double x, double y, double w, double h, Radius[] radii, double top, double right,
			double bottom, double left) {
		/** The radii of the edge at {@code f} of the way from the border edge (0) to the padding edge (1). */
		private Radius[] radiiAt(final double f) {
			final double t = this.top * f, r = this.right * f, b = this.bottom * f, l = this.left * f;
			return Radius.fit(this.w - l - r, this.h - t - b, innerRadius(this.radii[0], l, t),
					innerRadius(this.radii[1], r, t), innerRadius(this.radii[2], l, b),
					innerRadius(this.radii[3], r, b));
		}

		/** Adds the edge at {@code f} to a path; false where the box has no room for it. */
		private boolean append(final Path2D path, final double f, final boolean clockwise) {
			final double ex = this.x + this.left * f, ey = this.y + this.top * f;
			final double ew = this.w - (this.left + this.right) * f, eh = this.h - (this.top + this.bottom) * f;
			if (ew <= 0 || eh <= 0) {
				return false;
			}
			final Radius[] radii = this.radiiAt(f);
			// Corners in the order of the radii; around the box that is 0, 1, 3, 2
			boolean first = true;
			for (final int corner : clockwise ? new int[] { 0, 1, 3, 2 } : new int[] { 0, 2, 3, 1 }) {
				final boolean atRight = (corner & 1) != 0, atBottom = corner >= 2;
				final double hr = radii[corner].hr, vr = radii[corner].vr;
				final double cx = atRight ? ex + ew : ex, cy = atBottom ? ey + eh : ey;
				if (hr <= 0 || vr <= 0) {
					if (first) {
						path.moveTo(cx, cy);
					} else {
						path.lineTo(cx, cy);
					}
				} else {
					// The quarter of the ellipse in this corner starts at 90, 0, 180 and 270 degrees
					final double from = (atBottom ? 180 : 90) + (atRight ? (atBottom ? 90 : -90) : 0);
					path.append(new Arc2D.Double(atRight ? cx - hr * 2 : cx, atBottom ? cy - vr * 2 : cy, hr * 2,
							vr * 2, clockwise ? from + 90 : from, clockwise ? -90 : 90, Arc2D.OPEN), !first);
				}
				first = false;
			}
			path.closePath();
			return true;
		}

		/** The edge at {@code f}, or null where the box has no room for it. */
		Shape edge(final double f) {
			final Path2D.Double path = new Path2D.Double();
			return this.append(path, f, true) ? path : null;
		}

		/**
		 * The band between two edges, or null where the box has no room for it. The edges run in opposite directions:
		 * where a side has no width they coincide, and a renderer that sums signed coverage then cancels them
		 * instead of leaving a hairline.
		 */
		Shape band(final double from, final double to) {
			final Path2D.Double path = new Path2D.Double();
			if (!this.append(path, from, true)) {
				return null;
			}
			this.append(path, to, false);
			return path;
		}

		/**
		 * Adds the part of the box where one side (0 top, 1 right, 2 bottom, 3 left) is painted. Sides meet on the line
		 * from the corner of the border box through the corner of the padding box, as at square corners
		 * ({@link BorderRenderer#clipTopTrapezium}); past that corner the line goes on to the chord of the padding
		 * edge's curve, so that the part covers the border inside the curve (as Chrome does).
		 */
		void appendSide(final Path2D path, final int side) {
			final Radius[] inner = this.radiiAt(1);
			final double[] a = this.joint(new int[] { 0, 1, 3, 2 }[side], inner);
			final double[] b = this.joint(new int[] { 1, 3, 2, 0 }[side], inner);
			path.moveTo(a[0], a[1]);
			path.lineTo(a[2], a[3]);
			path.lineTo(b[2], b[3]);
			path.lineTo(b[0], b[1]);
			path.closePath();
		}

		/** The line on which the two sides at a corner meet: the corner of the border box, then the inner end. */
		private double[] joint(final int corner, final Radius[] inner) {
			final boolean atRight = (corner & 1) != 0, atBottom = corner >= 2;
			final double hw = atRight ? this.right : this.left, vw = atBottom ? this.bottom : this.top;
			final double hr = inner[corner].hr, vr = inner[corner].vr;
			double k = 1;
			if (hr > 0 && vr > 0 && (hw > 0 || vw > 0)) {
				k += 1 / (hw / hr + vw / vr);
			}
			final double cx = atRight ? this.x + this.w : this.x, cy = atBottom ? this.y + this.h : this.y;
			return new double[] { cx, cy, cx + (atRight ? -hw : hw) * k, cy + (atBottom ? -vw : vw) * k };
		}
	}

	/**
	 * Draws the borders of a box that has a rounded corner: each side is its part of the band between the border edge
	 * and the padding edge ({@link RoundedEdges}), filled, or stroked along the middle of the band and clipped to it
	 * for dashes and dots. Sides that are painted alike are painted in one piece.
	 *
	 * <p>
	 * 2026-12-24: until then the corners were stroked arcs. Their centre line had the radius of the border edge
	 * (four equal sides: that radius less a quarter of the width, {@code 2r - w/2} for the diameter where
	 * {@code 2r - w} was meant), so the border stood out past the curve of the background by up to a quarter of its
	 * width and the background showed outside it; a corner between a wide and a narrow side, which has no single
	 * stroke width, came out in two pieces of different width.
	 * </p>
	 */
	private void drawRoundedBorder(final GC gc, final RectBorder border, final Radius[] radii, final double x,
			final double y, final double w, final double h) throws GraphicsException {
		if (w <= 0 || h <= 0) {
			return;
		}
		final Border[] sides = { border.getTop(), border.getRight(), border.getBottom(), border.getLeft() };
		final RoundedEdges edges = new RoundedEdges(x, y, w, h, radii, sides[0].width, sides[1].width, sides[2].width,
				sides[3].width);
		final boolean[] done = new boolean[4];
		for (int i = 0; i < 4; ++i) {
			final Border side = sides[i];
			if (done[i] || !side.isVisible() || side.style < Border.DOUBLE) {
				continue;
			}
			// Top and left are lit the other way than bottom and right (ridge, groove, inset, outset)
			final boolean lit = i == 0 || i == 3;
			final Path2D.Double area = new Path2D.Double();
			int count = 0;
			for (int j = i; j < 4; ++j) {
				if (!done[j] && sides[j].isVisible() && paintedAlike(side, lit, sides[j], j == 0 || j == 3)) {
					edges.appendSide(area, j);
					done[j] = true;
					++count;
				}
			}
			try (final var gcState = gc.begin()) {
				if (count < 4) {
					gc.clip(area);
				}
				switch (side.style) {
				case Border.DOUBLE:
					fillBand(gc, edges, 0, 1 / 3.0, side.color);
					fillBand(gc, edges, 2 / 3.0, 1, side.color);
					break;

				case Border.DASHED:
				case Border.DOTTED:
					final Shape middle = edges.edge(0.5);
					if (middle != null) {
						gc.clip(edges.band(0, 1));
						gc.setStrokePaint(side.color);
						setStroke(gc, side.width,
								side.style == Border.DASHED ? BorderRenderer.STROKE_DASHED : BorderRenderer.STROKE_DOTTED);
						// The dashes are as long as their own side is wide, and reach across the band where it widens
						// towards a wider side
						gc.setLineWidth(Math.max(Math.max(sides[0].width, sides[1].width),
								Math.max(sides[2].width, sides[3].width)));
						gc.draw(middle);
					}
					break;

				case Border.RIDGE:
				case Border.GROOVE:
					final boolean brightOutside = (side.style == Border.RIDGE) == lit;
					fillBand(gc, edges, 0, 0.5, brightOutside ? this.brighter(side.color) : this.darker(side.color));
					fillBand(gc, edges, 0.5, 1, brightOutside ? this.darker(side.color) : this.brighter(side.color));
					break;

				case Border.OUTSET:
				case Border.INSET:
					fillBand(gc, edges, 0, 1, (side.style == Border.OUTSET) == lit ? this.brighter(side.color)
							: this.darker(side.color));
					break;

				default:
					fillBand(gc, edges, 0, 1, side.color);
					break;
				}
			}
		}
	}

	private static void fillBand(final GC gc, final RoundedEdges edges, final double from, final double to,
			final Color color) throws GraphicsException {
		final Shape band = edges.band(from, to);
		if (band != null) {
			gc.setFillPaint(color);
			gc.fill(band);
		}
	}

	/** Whether two sides of a rounded border get the same paint, so that one piece does for both. */
	private static boolean paintedAlike(final Border a, final boolean aLit, final Border b, final boolean bLit) {
		if (a.style != b.style || !a.color.equals(b.color)) {
			return false;
		}
		switch (a.style) {
		case Border.DASHED:
		case Border.DOTTED:
			// The dashes are as long as the side is wide
			return a.width == b.width;
		case Border.RIDGE:
		case Border.GROOVE:
		case Border.OUTSET:
		case Border.INSET:
			return aLit == bLit;
		default:
			return true;
		}
	}

	private void drawLeftBorder(GC gc, BorderRenderer renderer, RectBorder border, double x, double y, double w,
			double h) {
		switch (border.getLeft().style) {
		case Border.DOUBLE:
			renderer.drawLeftDoubleLine(gc, border, x, y, w, h);
			break;

		case Border.SOLID:
			Border left = border.getLeft();
			try (final var gcState = gc.begin()) {
				setStroke(gc, left.width, BorderRenderer.STROKE_SOLID);
				renderer.drawLeftSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.DASHED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.getLeft().width, BorderRenderer.STROKE_DASHED);
				renderer.drawLeftSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.DOTTED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.getLeft().width, BorderRenderer.STROKE_DOTTED);
				renderer.drawLeftSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.RIDGE:
			renderer.drawLeftGrooveLine(gc, border, true, x, y, w, h);
			break;

		case Border.OUTSET:
			renderer.drawLeftInsetLine(gc, border, true, x, y, w, h);
			break;

		case Border.GROOVE:
			renderer.drawLeftGrooveLine(gc, border, false, x, y, w, h);
			break;

		case Border.INSET:
			renderer.drawLeftInsetLine(gc, border, false, x, y, w, h);
			break;

		default:
			throw new IllegalStateException();
		}
	}

	private void drawTopBorder(GC gc, BorderRenderer renderer, RectBorder border, double x, double y, double w,
			double h) {
		switch (border.getTop().style) {
		case Border.DOUBLE:
			renderer.drawTopDoubleLine(gc, border, x, y, w, h);
			break;

		case Border.SOLID:
			Border top = border.getTop();
			try (final var gcState = gc.begin()) {
				setStroke(gc, top.width, BorderRenderer.STROKE_SOLID);
				renderer.drawTopSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.DASHED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.getTop().width, BorderRenderer.STROKE_DASHED);
				renderer.drawTopSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.DOTTED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.getTop().width, BorderRenderer.STROKE_DOTTED);
				renderer.drawTopSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.RIDGE:
			renderer.drawTopGrooveLine(gc, border, true, x, y, w, h);
			break;

		case Border.OUTSET:
			renderer.drawTopInsetLine(gc, border, true, x, y, w, h);
			break;

		case Border.GROOVE:
			renderer.drawTopGrooveLine(gc, border, false, x, y, w, h);
			break;

		case Border.INSET:
			renderer.drawTopInsetLine(gc, border, false, x, y, w, h);
			break;

		default:
			throw new IllegalStateException();
		}
	}

	private void drawRightBorder(GC gc, BorderRenderer renderer, RectBorder border, double x, double y, double w,
			double h) {
		switch (border.getRight().style) {
		case Border.DOUBLE:
			renderer.drawRightDoubleLine(gc, border, x, y, w, h);
			break;

		case Border.SOLID:
			Border right = border.getRight();
			try (final var gcState = gc.begin()) {
				setStroke(gc, right.width, BorderRenderer.STROKE_SOLID);
				renderer.drawRightSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.DASHED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.getRight().width, BorderRenderer.STROKE_DASHED);
				renderer.drawRightSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.DOTTED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.getRight().width, BorderRenderer.STROKE_DOTTED);
				renderer.drawRightSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.RIDGE:
			renderer.drawRightGrooveLine(gc, border, true, x, y, w, h);
			break;

		case Border.OUTSET:
			renderer.drawRightInsetLine(gc, border, true, x, y, w, h);
			break;

		case Border.GROOVE:
			renderer.drawRightGrooveLine(gc, border, false, x, y, w, h);
			break;

		case Border.INSET:
			renderer.drawRightInsetLine(gc, border, false, x, y, w, h);
			break;

		default:
			throw new IllegalStateException();
		}
	}

	private void drawBottomBorder(GC gc, BorderRenderer renderer, RectBorder border, double x, double y, double w,
			double h) {
		switch (border.getBottom().style) {
		case Border.DOUBLE:
			renderer.drawBottomDoubleLine(gc, border, x, y, w, h);
			break;

		case Border.SOLID:
			Border bottom = border.getBottom();
			try (final var gcState = gc.begin()) {
				setStroke(gc, bottom.width, BorderRenderer.STROKE_SOLID);
				renderer.drawBottomSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.DASHED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.getBottom().width, BorderRenderer.STROKE_DASHED);
				renderer.drawBottomSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.DOTTED:
			try (final var gcState = gc.begin()) {
				setStroke(gc, border.getBottom().width, BorderRenderer.STROKE_DOTTED);
				renderer.drawBottomSimpleLine(gc, border, x, y, w, h);
			}
			break;

		case Border.RIDGE:
			renderer.drawBottomGrooveLine(gc, border, true, x, y, w, h);
			break;

		case Border.OUTSET:
			renderer.drawBottomInsetLine(gc, border, true, x, y, w, h);
			break;

		case Border.GROOVE:
			renderer.drawBottomGrooveLine(gc, border, false, x, y, w, h);
			break;

		case Border.INSET:
			renderer.drawBottomInsetLine(gc, border, false, x, y, w, h);
			break;

		default:
			throw new IllegalStateException();
		}
	}
}
