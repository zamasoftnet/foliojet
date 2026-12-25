package net.zamasoft.foliojet.layout.box.content;

import net.zamasoft.foliojet.layout.box.params.Fiducial;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import net.zamasoft.foliojet.layout.box.DrawStep;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.impl.PageBox;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.WritingMode;

import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.visitor.Visitor;

/**
 * Manages out-of-flow boxes together.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: Absolutes.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class Absolutes {
	/**
	 * An absolutely positioned box.
	 *
	 * @author MIYABE Tatsuhiko
	 * @version $Id: Absolutes.java 1552 2018-04-26 01:43:24Z miyabe $
	 */
	public static class Absolute {
		public final IAbsoluteBox box;
		public final double x, y;
		/**
		 * Whether {@code x} is the distance from the owner box's right edge to the box's right edge, and {@code y}
		 * the one from the owner's bottom edge to the box's bottom edge, rather than physical coordinates: the
		 * static position is kept from the side where the owner starts (the right for vertical-rl and for
		 * right-to-left lines, the bottom for bottom-to-top lines). Neither the owner's size nor the absolutely
		 * positioned box's is definite at registration time, so they are converted at drawing time, with
		 * {@code ownerWidth - x - box.getWidth()} and {@code ownerHeight - y - box.getHeight()}.
		 */
		public final boolean fromRight, fromBottom;

		/** Whether the box is the copy of a layer for the rest of its block ({@link Backdrop}): no content of a page. */
		boolean backdrop;

		public Absolute(IAbsoluteBox box, double x, double y) {
			this(box, x, y, false, false);
		}

		public Absolute(IAbsoluteBox box, double x, double y, boolean fromRight, boolean fromBottom) {
			this.box = box;
			this.x = x;
			this.y = y;
			this.fromRight = fromRight;
			this.fromBottom = fromBottom;
		}

		/**
		 * Where the box is drawn, before its own offsets. A static position kept from the right or the bottom: the final
		 * sizes of the owner and of the box give the origin. A flex or grid container aligns the box in the room those
		 * sizes leave (2026-12-25).
		 *
		 * @param context    the start of the containing block
		 * @param owner      the start of the owner, for a static position
		 * @param ownerWidth the owner's inner width
		 */
		double drawX(final double context, final double owner, final double ownerWidth) {
			if (LayoutUtils.isNone(this.x)) {
				return context;
			}
			final double room = ownerWidth - this.box.getWidth(), at = this.x + room * this.box.getAbsolutePos().alignX;
			return owner + (this.fromRight ? room - at : at);
		}

		/** See {@link #drawX}. */
		double drawY(final double context, final double owner, final double ownerHeight) {
			if (LayoutUtils.isNone(this.y)) {
				return context;
			}
			final double room = ownerHeight - this.box.getHeight(), at = this.y + room * this.box.getAbsolutePos().alignY;
			return owner + (this.fromBottom ? room - at : at);
		}
	}

	/**
	 * Absolutely positioned boxes.
	 */
	private List<Absolute> absolutes = null;

	public Absolutes() {
		// ignore
	}

	/**
	 * Adds an absolutely positioned box.
	 *
	 * @param box
	 * @param staticX
	 * @param staticY
	 */
	public void addAbsolute(IAbsoluteBox box, double staticX, double staticY) {
		this.addAbsolute(box, staticX, staticY, false, false);
	}

	/**
	 * @param fromRight  true if {@code staticX} is measured from the owner's right edge to the box's right edge
	 * @param fromBottom true if {@code staticY} is measured from the owner's bottom edge to the box's bottom edge
	 */
	public void addAbsolute(IAbsoluteBox box, double staticX, double staticY, boolean fromRight,
			boolean fromBottom) {
		assert !LayoutUtils.isNone(staticX) : "Undefined x";
		assert !LayoutUtils.isNone(staticY) : "Undefined y";
		AbsolutePos pos = box.getAbsolutePos();
		if (pos.location.getLeftType() != LengthType.AUTO || pos.location.getRightType() != LengthType.AUTO) {
			staticX = LayoutUtils.NONE;
		}
		if (pos.location.getTopType() != LengthType.AUTO || pos.location.getBottomType() != LengthType.AUTO) {
			staticY = LayoutUtils.NONE;
		}
		Absolute absolute = new Absolute(box, staticX, staticY, fromRight && !LayoutUtils.isNone(staticX),
				fromBottom && !LayoutUtils.isNone(staticY));
		if (this.absolutes == null) {
			this.absolutes = new ArrayList<Absolute>();
		}
		this.absolutes.add(absolute);
	}

	/** Adds the copy of a layer ({@link Absolute#backdrop}). */
	final void addBackdrop(final Absolute layer) {
		this.addAbsolute(layer.box, layer.x, layer.y, layer.fromRight, layer.fromBottom);
		this.absolutes.get(this.absolutes.size() - 1).backdrop = true;
	}

	/** Whether every box is the copy of a layer. */
	final boolean isBackdrop() {
		return this.absolutes == null || this.absolutes.stream().allMatch(absolute -> absolute.backdrop);
	}

	/**
	 * Iterative drawing (2026-07-20, for the same reason as IBox.draw). Registering fixed-position
	 * boxes (pageBox.addFixed) adds no drawing to the current Drawer sequence; a separate page
	 * cycle handles it, so registration may run immediately regardless of traversal order.
	 * Push only the drawing steps of context-positioned boxes onto {@code worklist} in
	 * **reverse order** to preserve the original traversal order (reverse traversal eliminates
	 * the need to adjust indices on removal).
	 *
	 * @param ownerWidth  the owner's inner width (used to convert {@link Absolute#fromRight})
	 * @param ownerHeight the owner's inner height (used to convert {@link Absolute#fromBottom})
	 */
	public void pushDraw(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip, AffineTransform transform,
			double contextX, double contextY, double x, double y, double ownerWidth, double ownerHeight,
			Deque<DrawStep> worklist) {
		assert !LayoutUtils.isNone(x) : "Undefined x";
		assert !LayoutUtils.isNone(y) : "Undefined y";
		if (this.absolutes == null) {
			return;
		}
		for (int i = this.absolutes.size() - 1; i >= 0; --i) {
			final Absolute c = (Absolute) this.absolutes.get(i);
			final double xx = c.drawX(contextX, x, ownerWidth), yy = c.drawY(contextY, y, ownerHeight);
			if (c.box.getAbsolutePos().fiducial != Fiducial.CONTEXT) {
				// Fixed positioning. To preserve the order of registration and initial drawing (pageBox.addFixed)
				// relative to other items, only remove the item from the list immediately;
				// defer actual registration and drawing by pushing it onto the worklist (2026-07-20:
				// discovered in the FixedOrderTest regression. Immediate drawing preceded interspersed
				// non-fixed items, breaking the original traversal order).
				this.absolutes.remove(i);
				worklist.push(w -> pageBox.addFixed(drawer, visitor, c.box, xx, yy));
			} else if (!LayoutUtils.isNone(xx) && !LayoutUtils.isNone(yy)) {
				// (No containing block on this piece: a continuation of a sliced box, drawn with the first piece)
				worklist.push(IBox.drawStep(c.box, pageBox, drawer, visitor, clip, transform, contextX, contextY, xx,
						yy));
			}
		}
	}

	/** Walks the text of the boxes in the containing block of the sink, at the places {@link #pushDraw} draws them at. */
	void pushTextShape(final PageBox pageBox, final net.zamasoft.foliojet.layout.box.TextShapeSink sink,
			final AffineTransform transform, final double x, final double y, final double ownerWidth,
			final double ownerHeight, final Deque<net.zamasoft.foliojet.layout.box.TextShapeStep> worklist) {
		final java.awt.geom.Point2D context = sink.containingBlock();
		for (int i = this.absolutes == null ? -1 : this.absolutes.size() - 1; i >= 0; --i) {
			final Absolute c = this.absolutes.get(i);
			if (c.box.getAbsolutePos().fiducial == Fiducial.CONTEXT && c.box.getParams().opacity != 0) {
				worklist.push(IBox.textShapeStep(c.box, pageBox, sink, transform,
						c.drawX(context.getX(), x, ownerWidth), c.drawY(context.getY(), y, ownerHeight)));
			}
		}
	}

	public int getCount() {
		if (this.absolutes == null) {
			return 0;
		}
		return this.absolutes.size();
	}

	public Absolute getAbsolute(int i) {
		return (Absolute) this.absolutes.get(i);
	}

	// Space left on this page by a flow that moved whole. Applied only after the draw-time checks.
	double pageGap;

	/**
	 * Translates static positions along the page axis and rebuilds the ledger in the original order.
	 * For static positions stored as physical coordinates, use {@code y + dy} in horizontal writing,
	 * {@code x + dy} in vertical LR, and {@code x - dy} in vertical RL.
	 * If the page-axis value is {@link LayoutUtils#NONE}, that axis is determined by explicit
	 * {@code top/bottom} or {@code left/right}, not a static position, so leave it unchanged.
	 * Fixed-position boxes other than {@link Fiducial#CONTEXT} and boxes in {@code keep}
	 * also remain fixed on the page without moving.
	 *
	 * @param dy   the translation along the page axis
	 * @param flow the writing direction of the page container holding this ledger
	 * @param keep the set of boxes to keep at their current positions without moving
	 */
	public void shiftPageAxis(final double dy, final WritingMode flow, final java.util.Set<IBox> keep) {
		if (this.absolutes == null) {
			return;
		}
		for (int i = 0; i < this.absolutes.size(); ++i) {
			final Absolute absolute = this.absolutes.get(i);
			if (keep.contains(absolute.box)
					|| absolute.box.getAbsolutePos().fiducial != Fiducial.CONTEXT) {
				continue;
			}
			final Absolute shifted;
			switch (flow) {
			case TB:
				if (LayoutUtils.isNone(absolute.y)) {
					continue;
				}
				shifted = new Absolute(absolute.box, absolute.x, absolute.y + dy, absolute.fromRight,
						absolute.fromBottom);
				break;
			case LR:
				if (LayoutUtils.isNone(absolute.x)) {
					continue;
				}
				shifted = new Absolute(absolute.box, absolute.x + dy, absolute.y, absolute.fromRight,
						absolute.fromBottom);
				break;
			case RL:
				if (LayoutUtils.isNone(absolute.x)) {
					continue;
				}
				// Use +dy for a logical page position relative to the right edge, or -dy for physical X.
				shifted = new Absolute(absolute.box, absolute.fromRight ? absolute.x + dy : absolute.x - dy,
						absolute.y, absolute.fromRight, absolute.fromBottom);
				break;
			default:
				throw new IllegalStateException();
			}
			this.absolutes.set(i, shifted);
		}
	}
}
