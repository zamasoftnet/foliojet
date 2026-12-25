package net.zamasoft.foliojet.layout.box.impl;

import net.zamasoft.foliojet.layout.box.params.WritingMode;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractBox;
import net.zamasoft.foliojet.layout.box.DrawStep;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IFloatBox;
import net.zamasoft.foliojet.layout.fragment.SplitResult;
import net.zamasoft.foliojet.layout.box.content.BreakMode;
import net.zamasoft.foliojet.layout.box.content.Container;
import net.zamasoft.foliojet.layout.box.content.FlowContainer;
import net.zamasoft.foliojet.layout.box.params.Background;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.PagePos;
import net.zamasoft.foliojet.layout.box.params.Pos;
import net.zamasoft.foliojet.layout.box.params.RectFrame;
import net.zamasoft.foliojet.layout.builder.impl.BlockBuilder;
import net.zamasoft.foliojet.layout.draw.BackgroundBorderDrawable;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.part.AbsoluteRectFrame;
import net.zamasoft.foliojet.layout.util.ClipShapes;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.visitor.Visitor;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.text.TextRole;

/**
 * A page.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: PageBox.java 1561 2018-07-04 11:44:21Z miyabe $
 */
public class PageBox extends AbstractBlockBox {
	protected final UserAgent ua;

	/**
	 * The bleed width (2026-09-02). Draw the {@code @page} background this far beyond the trim line
	 * instead of stopping there, to avoid white edges after trimming.
	 * Supplied by {@code PageSequence} when creating the page.
	 */
	private double bleed = 0;

	public void setBleed(final double bleed) {
		this.bleed = Math.max(0, bleed);
	}

	/** The {@code @page} background, drawn across the entire sheet separately from the normal frame (canvas) background. */
	private final Background pageBackground;

	/**
	 * A fixed-position block.
	 *
	 * @author MIYABE Tatsuhiko
	 * @version $Id: PageBox.java 1561 2018-07-04 11:44:21Z miyabe $
	 */
	protected static class Fixed {
		public final IAbsoluteBox box;
		public final double x, y;
		/**
		 * The z-index of the stacking context the box was first drawn in; the following pages draw it at the same
		 * level (2026-12-08, real-site round 23, chuo-alps.com: a fixed header photo inside
		 * {@code .pages-header { position: relative; z-index: -1 }} was behind the content on page 1 and covered the
		 * footer's address on page 2).
		 */
		public final int z;

		public Fixed(IAbsoluteBox box, double x, double y, int z) {
			this.box = box;
			this.x = x;
			this.y = y;
			this.z = z;
		}
	}

	/**
	 * Fixed-position content.
	 */
	protected List<Fixed> fixeds = null;

	protected List<Fixed> toAddFixeds = null;

	// Keep blocksite.co's physical static position across restyles, including vertical-rl conversion (2026-12-20).
	private java.util.IdentityHashMap<IAbsoluteBox, Fixed> repeatedFixeds;

	// Carry the resolved box once, without rebinding its contents or repeating it like a fixed box (elimparcial.com, 2026-12-20).
	// A rest is what a page end cut off a box (continueAbsolute). Only one that was cut is still to be finished.
	private record PendingAbsolute(IAbsoluteBox box, double x, double y, double start, double remaining,
			int z, AxisClip lineClip, boolean rest, boolean unfinished) {
		PendingAbsolute advance(double extent) {
			return remaining < extent ? this
					: new PendingAbsolute(box, x, y, start, remaining - extent, z, lineClip, rest, unfinished);
		}
	}
	private List<PendingAbsolute> pendingAbsolutes;
	private AffineTransform flowTransform;
	private boolean lastOfFlow;

	/** Tells that no text of the document follows this page, so that rests may go on after it. */
	public final void setLastOfFlow() {
		this.lastOfFlow = true;
	}

	public final void takePendingAbsolutes(PageBox previous) {
		this.pendingAbsolutes = previous.pendingAbsolutes;
		previous.pendingAbsolutes = null;
	}

	public final boolean hasPendingAbsolutes() {
		return this.pendingAbsolutes != null;
	}

	// Skip empty areas in one step after the last flow, even for a distant static position.
	public final void prepareAbsolutePage(PageBox previous) {
		this.fixeds = previous.fixeds;
		final double extent = this.getInnerPageExtent(this.params.flow);
		final double first = this.pendingAbsolutes.stream().mapToDouble(PendingAbsolute::remaining).min().orElseThrow();
		if (extent > 0 && first >= extent) {
			final double offset = first % extent;
			this.pendingAbsolutes.replaceAll(item -> new PendingAbsolute(item.box, item.x, item.y, item.start,
					(item.remaining - first) + offset, item.z, item.lineClip, item.rest, item.unfinished));
		}
	}

	// Empty fragments on elimparcial.com consume space even when their sheets are suppressed.
	public final void skipEmptyFragment() {
		if (this.pendingAbsolutes != null) {
			final double extent = this.getInnerPageExtent(this.params.flow);
			this.pendingAbsolutes.replaceAll(item -> item.advance(extent));
		}
	}

	private double blockStart() {
		return switch (this.params.flow) {
		case TB -> this.frame.getFrameTop() - this.frame.margin.top;
		case LR -> this.frame.getFrameLeft() - this.frame.margin.left;
		case RL -> this.frame.getFrameLeft() - this.frame.margin.left + this.getInnerWidth();
		};
	}

	public final boolean deferAbsolute(IAbsoluteBox box, AbsoluteRectFrame frame, Drawer drawer, Shape clip,
			AffineTransform transform, double x, double y) {
		final WritingMode flow = this.params.flow;
		if (!box.getAbsolutePos().usesStaticPageAxis(flow) || !this.canGoOn(box, clip, transform)) {
			return false;
		}
		final double extent = this.getInnerPageExtent(flow);
		final double marginEdge = switch (flow) {
		case TB -> y;
		case LR -> x;
		case RL -> x + box.getWidth();
		};
		// Keep the box here if either start edge is still on this sheet. Replay from the border edge.
		final double sign = LayoutUtils.pageAxisSign(flow);
		final double pageStart = this.blockStart();
		final double start = marginEdge + sign * frame.getMarginPageStart(flow);
		final double position = (start - pageStart) * sign;
		if (!Double.isFinite(position) || position < extent || (marginEdge - pageStart) * sign < extent
				|| extent <= 0 || this.size.getPageType(flow) == LengthType.AUTO) {
			return false;
		}
		if (box instanceof AbsoluteBlockBox block && hasPageBoundDescendant(block)) {
			return false;
		}
		final FlowContainer parent = ((AbstractBox) box).getContentParent();
		final double remaining = position - extent + (parent == null ? 0 : parent.absolutePageGap(flow));
		if (this.pendingAbsolutes == null) {
			this.pendingAbsolutes = new ArrayList<>();
		}
		this.pendingAbsolutes.add(new PendingAbsolute(box, x, y, start, remaining,
				drawer.getContextZ(), this.lineClip(clip), false, false));
		return true;
	}

	/** Whether the box, drawn in the page's own space, may go on on another page, whole or in part. */
	private boolean canGoOn(final IAbsoluteBox box, final Shape clip, final AffineTransform transform) {
		final var params = box.getParams();
		if (box.getAbsolutePos().isFixed() || params.opacity == 0) {
			return false;
		}
		// AbstractBox.transform passes the page's matrix through unchanged until the first transform.
		// Compare references so even two ancestor transforms that cancel prevent deferral.
		if (this.flowTransform == null || transform != this.flowTransform || this.replayPage) {
			return false;
		}
		final byte lineAxis = this.params.flow.isVertical() ? BlockParams.OVERFLOW_Y : BlockParams.OVERFLOW_X;
		if (clip != null && (!(clip instanceof AxisClip axis) || axis.axis != lineAxis)) {
			return false;
		}
		// The pre-transform border edge does not locate the painted box, unless it is only shifted along the lines:
		// left: 50%; transform: translateX(-50%) (2026-12-25)
		final AffineTransform own = params.transform;
		final boolean vertical = this.params.flow.isVertical();
		return params.zoom == 1 && (own.getType() & ~AffineTransform.TYPE_TRANSLATION) == 0
				&& (vertical ? own.getTranslateX() == 0 && params.transformTxRatio == 0
						: own.getTranslateY() == 0 && params.transformTyRatio == 0)
				&& params.transformTxRatioH == 0 && params.transformTyRatioW == 0;
	}

	/** The ancestors' clip across the lines, less the page's own, for a box that {@link #canGoOn}. */
	private AxisClip lineClip(final Shape clip) {
		return clip == this.viewportOverflowClip ? null : (AxisClip) clip;
	}

	/**
	 * Cuts an absolutely positioned box whose content goes on past the sheet, and keeps the rest for the next page
	 * (2026-12-25, real-site round 124, knifecenter.com: the footer's lists stand in a {@code position: absolute} box
	 * at the end of the document, longer than the rest of its page; two pages of links were lost). The rest is drawn
	 * at the start of the next page, as in Chrome, but only down to the first text or picture of that page in its place
	 * ({@link #textStart}): a menu panel over a long text ends at its page's end as before.
	 *
	 * @param x where the box is drawn, before its own offsets
	 * @param y see {@code x}
	 * @return whether the whole box goes on, so that nothing of it is drawn here
	 */
	final boolean continueAbsolute(final AbsoluteBlockBox box, final Drawer drawer, final Shape clip,
			final AffineTransform transform, final double x, final double y) {
		return this.canGoOn(box, clip, transform)
				&& this.continueAbsolute(box, x, y, drawer.getContextZ(), this.lineClip(clip), false, false,
						this.getInnerPageExtent(this.params.flow), false);
	}

	/**
	 * @param unfinished whether it is a rest that is still to be finished
	 * @param room where the box ends at the latest: the extent of the page, or less for a rest
	 * @param waits whether a rest of which nothing fits there goes on to the next page
	 */
	private boolean continueAbsolute(final AbsoluteBlockBox box, final double x, final double y, final int z,
			final AxisClip lineClip, final boolean isRest, final boolean unfinished, final double room,
			final boolean waits) {
		final WritingMode flow = this.params.flow;
		final double extent = this.getInnerPageExtent(flow);
		if (box.getBlockParams().flow.isVertical() != flow.isVertical() || !(extent > 0)
				|| this.size.getPageType(flow) == LengthType.AUTO) {
			return false;
		}
		final double sign = LayoutUtils.pageAxisSign(flow);
		final double position = (box.marginEdge(x, y, flow) - this.blockStart()) * sign;
		final boolean whole = room >= extent;
		if (!Double.isFinite(position) || position >= extent || LayoutUtils.compare(position + box.inkedEnd(),
				whole ? extent + this.frame.getMarginPageEnd(flow) : room) <= 0) {
			return false;
		}
		// What holds for a box holds for its rest. Text hidden beside the paper (left: -9999px) gives no pages.
		if (!isRest && (hasPageBoundDescendant(box) || !this.inks(box, x, y, this.paperPast(extent)))) {
			return false;
		}
		final AbsoluteBlockBox rest = box.cutAtPageEnd(room - position, extent,
				whole && LayoutUtils.compare(position, 0) <= 0);
		if (!whole && (rest == null || rest == box)) {
			if (waits) {
				this.addRest(box, x, y, z, lineClip, unfinished);
			}
			return true;
		}
		if (rest == null) {
			return false;
		}
		if (rest != box && !rest.hasVisibleContent()) {
			return false;
		}
		if (rest == box) {
			// A box of which nothing fits goes on whole, but not where a relative offset raises a line of it onto this page.
			final double start = this.blockStart();
			final Rectangle2D here = switch (flow) {
			case TB -> new Rectangle2D.Double(-EVERYWHERE, start, 2 * EVERYWHERE, extent);
			case LR -> new Rectangle2D.Double(start, -EVERYWHERE, extent, 2 * EVERYWHERE);
			case RL -> new Rectangle2D.Double(start - extent, -EVERYWHERE, extent, 2 * EVERYWHERE);
			};
			if (this.inks(box, x, y, here)) {
				return false;
			}
		}
		this.addRest(rest, x, y, z, lineClip, rest != box || unfinished);
		return rest == box;
	}

	/** Keeps a rest for the start of the next page. */
	private void addRest(final AbsoluteBlockBox rest, final double x, final double y, final int z,
			final AxisClip lineClip, final boolean unfinished) {
		if (this.pendingAbsolutes == null) {
			this.pendingAbsolutes = new ArrayList<>();
		}
		final WritingMode flow = this.params.flow;
		final double restX = flow.isVertical() ? 0 : x;
		final double restY = flow.isVertical() ? y : 0;
		final double start = rest.marginEdge(restX, restY, flow)
				+ LayoutUtils.pageAxisSign(flow) * rest.getFrame().getMarginPageStart(flow);
		this.pendingAbsolutes.add(new PendingAbsolute(rest, restX, restY, start, 0, z, lineClip, true, unfinished));
	}

	/** The paper past the extent from the start of the page, going on without an end. */
	private Rectangle2D paperPast(final double extent) {
		final double width = this.getWidth() + 2 * this.bleed, height = this.getHeight() + 2 * this.bleed;
		final double left = -this.frame.margin.left - this.bleed, top = -this.frame.margin.top - this.bleed;
		final double start = this.blockStart();
		return switch (this.params.flow) {
		case TB -> new Rectangle2D.Double(left, start + extent, width, EVERYWHERE);
		case LR -> new Rectangle2D.Double(start + extent, top, EVERYWHERE, height);
		case RL -> new Rectangle2D.Double(start - extent - EVERYWHERE, top, EVERYWHERE, height);
		};
	}

	/**
	 * Where the first text or picture of this page's flow in the place starts (2026-12-25, measured round 128,
	 * dolyame.ru: 23 shops in an absolute box longer than its containing block were lost for the one line of the footer
	 * after it).
	 */
	private double textStart(final Rectangle2D place) {
		return this.firstInk(this, -this.frame.margin.left, -this.frame.margin.top, place, false);
	}

	/** The distance from the start of the page to the start of the place along the page axis. */
	private double fromPageStart(final Rectangle2D place) {
		return switch (this.params.flow) {
		case TB -> place.getMinY() - this.blockStart();
		case LR -> place.getMinX() - this.blockStart();
		case RL -> this.blockStart() - place.getMaxX();
		};
	}

	/** Past any place on the line axis. */
	private static final double EVERYWHERE = 1e7;

	/** Whether a text or a picture of the box, drawn at (x, y), stands in the place. */
	private boolean inks(final net.zamasoft.foliojet.layout.box.AbstractContainerBox box, final double x,
			final double y, final Rectangle2D place) {
		return this.firstInk(box, x, y, place, true) < Double.POSITIVE_INFINITY;
	}

	/**
	 * Where the first text or picture of the box in the place starts, from the start of the page; infinite if there is
	 * none.
	 *
	 * @param any whether any of them does, not the first
	 */
	private double firstInk(final net.zamasoft.foliojet.layout.box.AbstractContainerBox box, final double x,
			final double y, final Rectangle2D place, final boolean any) {
		final double[] first = { Double.POSITIVE_INFINITY };
		/** Takes the text and pictures in this page's place, of absolutely positioned boxes too. */
		class Ink implements net.zamasoft.foliojet.layout.box.TextShapeSink {
			private final Point2D containingBlock;

			Ink(final Point2D containingBlock) {
				this.containingBlock = containingBlock;
			}

			@Override
			public Point2D containingBlock() {
				return this.containingBlock;
			}

			@Override
			public net.zamasoft.foliojet.layout.box.TextShapeSink inContainingBlock(final double x, final double y) {
				return new Ink(new Point2D.Double(x, y));
			}

			@Override
			public void text(final net.zamasoft.pdfg2d.gc.text.Text text, final AffineTransform transform) {
				final double ascent = text.getAscent(), advance = text.getAdvance();
				final boolean vertical = text.getFontMetrics().getFontSource().getDirection() == net.zamasoft.pdfg2d.gc.font.FontStyle.Direction.TB;
				this.add(vertical ? new Rectangle2D.Double(-text.getDescent(), 0, ascent + text.getDescent(), advance)
						: new Rectangle2D.Double(0, -ascent, advance, ascent + text.getDescent()), transform);
			}

			@Override
			public void replaced(final double x, final double y, final double width, final double height,
					final AffineTransform transform) {
				this.add(new Rectangle2D.Double(x, y, width, height), transform);
			}

			private void add(final Rectangle2D bounds, final AffineTransform transform) {
				// Every line of the page is asked: no shape is made of one that is only moved
				final Rectangle2D ink;
				if ((transform.getType() & ~AffineTransform.TYPE_TRANSLATION) == 0) {
					bounds.setRect(bounds.getX() + transform.getTranslateX(), bounds.getY() + transform.getTranslateY(),
							bounds.getWidth(), bounds.getHeight());
					ink = bounds;
				} else {
					ink = transform.createTransformedShape(bounds).getBounds2D();
				}
				if (place.intersects(ink)) {
					first[0] = Math.min(first[0], PageBox.this.fromPageStart(ink));
				}
			}
		}
		final Deque<net.zamasoft.foliojet.layout.box.TextShapeStep> worklist = new java.util.ArrayDeque<>();
		box.pushTextShapeSteps(this, new Ink(new Point2D.Double(x, y)), new AffineTransform(), x, y, worklist);
		while (!worklist.isEmpty() && !(any && first[0] < Double.POSITIVE_INFINITY)) {
			worklist.pop().run(worklist);
		}
		return first[0];
	}

	/** Fixed descendants paint in their original stacking context. Footnotes have already been collected. */
	private static boolean hasPageBoundDescendant(AbsoluteBlockBox box) {
		final Deque<IBox> children = new java.util.ArrayDeque<>();
		box.forEachAssignmentChild(children::push);
		while (!children.isEmpty()) {
			final IBox child = children.pop();
			if ((child instanceof IAbsoluteBox absolute && absolute.getAbsolutePos().isFixed())
					|| (child.getParams() != null && child.getParams().footnoteId >= 0)) {
				return true;
			}
			child.forEachAssignmentChild(children::push);
		}
		return false;
	}

	// The contents of an absolute or fixed box on elimparcial.com stay on the sheet chosen for their parent (2026-12-20).
	void enterAbsolute(Deque<DrawStep> worklist) {
		if (this.flowTransform != null) {
			final AffineTransform flow = this.flowTransform;
			this.flowTransform = null;
			worklist.push(w -> this.flowTransform = flow);
		}
	}

	private void drawPendingAbsolutes(Drawer drawer, Visitor visitor) {
		final List<PendingAbsolute> pending = this.pendingAbsolutes;
		this.pendingAbsolutes = null;
		final WritingMode flow = this.params.flow;
		final double extent = this.getInnerPageExtent(flow);
		final List<Rectangle2D> taken = new ArrayList<>();
		for (PendingAbsolute item : pending) {
			if (item.remaining >= extent && extent > 0) {
				if (this.pendingAbsolutes == null) {
					this.pendingAbsolutes = new ArrayList<>();
				}
				this.pendingAbsolutes.add(item.advance(extent));
				continue;
			}
			final double shift = this.blockStart() + LayoutUtils.pageAxisSign(flow) * item.remaining - item.start;
			final double dx = flow.isVertical() ? shift : 0;
			final double dy = flow.isVertical() ? 0 : shift;
			if (item.box instanceof AbsoluteBlockBox block) {
				double room = extent;
				boolean waits = this.lastOfFlow;
				if (item.rest) {
					final Rectangle2D place = block.inkedArea(item.x + dx, item.y + dy, flow, extent);
					room = Math.min(room, this.textStart(place));
					for (final Rectangle2D rest : taken) {
						// A rest before it only makes it wait. Text ends it at the end of the page before, unless none follows
						if (place.intersects(rest) && this.fromPageStart(rest) < room) {
							room = this.fromPageStart(rest);
							waits = true;
						}
					}
				}
				if (this.continueAbsolute(block, item.x + dx, item.y + dy, item.z, item.lineClip, item.rest,
						item.unfinished, room, waits)) {
					continue;
				}
				if (item.unfinished) {
					block.finishRest();
				}
				if (item.rest) {
					taken.add(block.inkedArea(item.x + dx, item.y + dy, flow, extent));
				}
			}
			Drawer target = drawer;
			if (item.z != 0) {
				target = new Drawer(item.z);
				drawer.visitDrawer(target);
			}
			Shape clip = this.viewportOverflowClip;
			if (item.lineClip != null) {
				// Keep the ancestor's line-axis bounds, spanning the destination sheet on the page axis.
				final AxisClip c = item.lineClip;
				clip = ClipShapes.intersect(clip, flow.isVertical()
						? new Rectangle2D.Double(-this.frame.margin.left - this.bleed, c.y, this.getWidth() + 2 * this.bleed, c.height)
						: new Rectangle2D.Double(c.x, -this.frame.margin.top - this.bleed, c.width, this.getHeight() + 2 * this.bleed));
			}
			item.box.draw(this, target, visitor, clip, new AffineTransform(), 0, 0, item.x + dx, item.y + dy);
		}
	}

	/**
	 * The visual size.
	 */
	protected double visualWidth = 0, visualHeight = 0;

	/** The bottom footnote band. Preserves sheet margins and outer size, reducing only the body text's inner size. */
	private double footInset = 0;
	private double footAreaPageHeight, footAreaVisualHeight;

	/** Called once at page start, before determining child dimensions. */
	public void reserveFootArea(final double inset) {
		assert this.footInset == 0;
		if (inset == 0) {
			return;
		}
		assert inset > 0 && inset <= this.height;
		// Save the original outer size rather than adding back the subtracted amount, avoiding rounding errors too.
		this.footAreaPageHeight = super.getHeight();
		this.footAreaVisualHeight = this.getVisualHeight();
		this.footInset = inset;
		this.height -= inset;
		this.visualHeight -= inset;
	}

	public double getFootInset() {
		return this.footInset;
	}

	/**
	 * What the page break that ended this page kept whole past its cut line (2026-10-08; null if nothing could be).
	 * Notes are attached when the page is finished, which can be after later breaks.
	 */
	private net.zamasoft.foliojet.layout.box.content.BreakMode.PageEndUse pageEndUse;

	public void setPageEndUse(final net.zamasoft.foliojet.layout.box.content.BreakMode.PageEndUse pageEndUse) {
		this.pageEndUse = pageEndUse;
	}

	public net.zamasoft.foliojet.layout.box.content.BreakMode.PageEndUse getPageEndUse() {
		return this.pageEndUse;
	}

	/**
	 * The top footnote band (headnotes, 2026-09-11).
	 *
	 * <p>
	 * A bottom band needs only to <b>reduce the type area's height</b>: body text still starts
	 * at the top but becomes shorter, and notes can sit below the reduced area.
	 * A top band must additionally <b>lower the body text start by the band size</b>.
	 * </p>
	 *
	 * <p>
	 * Do this by <b>increasing the type area's padding-top</b>. {@code getFrameTop()} is the content
	 * origin's position, so body text lines now start below the band. Reduce the inner size by
	 * the same amount; {@code getHeight()} ({@code = height + frame.getFrameHeight()})
	 * and {@code getVisualHeight()} therefore <b>remain unchanged</b>. Sheet outer size and margins
	 * are preserved, with no need to save the original size as for the bottom band.
	 * </p>
	 *
	 * <p>
	 * Place notes above the content origin, at <b>negative line-axis positions</b>
	 * ({@code RootBuilder} lays them out starting at {@code lineAxis = -inset}).
	 * This mirrors the bottom band's placement below the inner size, outside on the positive side.
	 * </p>
	 */
	public void reserveHeadArea(final double inset) {
		assert this.headInset == 0;
		if (inset == 0) {
			return;
		}
		assert inset > 0 && inset <= this.height;
		this.headInset = inset;
		this.height -= inset;
		this.visualHeight -= inset;
		this.frame.padding.top += inset;
	}

	/** The top footnote band. The body content origin has been lowered by this amount. */
	private double headInset = 0;

	public double getHeadInset() {
		return this.headInset;
	}

	@Override
	public final double getHeight() {
		if (this.footInset != 0) {
			return this.footAreaPageHeight;
		}
		return super.getHeight();
	}

	private boolean replayPage;
	private double replayX, replayY;

	/**
	 * The placement origin of an independent mini-page. Moves the fixed-position reference here too;
	 * does not clip by margins.
	 */
	public void setReplayOrigin(final double x, final double y) {
		this.replayPage = true;
		this.replayX = x;
		this.replayY = y;
	}

	public boolean isReplayPage() {
		return this.replayPage;
	}

	public PageBox(BlockParams params, UserAgent ua) {
		this(params, ua, Background.NULL_BACKGROUND);
	}

	public PageBox(BlockParams params, UserAgent ua, Container container) {
		this(params, ua, Background.NULL_BACKGROUND, container);
	}

	public PageBox(BlockParams params, UserAgent ua, Background pageBackground) {
		this(params, ua, pageBackground, new FlowContainer());
	}

	private PageBox(BlockParams params, UserAgent ua, Background pageBackground, Container container) {
		super(params, params.size, params.minSize, new AbsoluteRectFrame(params.frame), container);
		assert !this.size.getWidthType().needsReference();
		assert !this.size.getHeightType().needsReference();

		this.ua = ua;
		this.pageBackground = pageBackground == null ? Background.NULL_BACKGROUND : pageBackground;

		double lineWidth;
		switch (params.flow) {
		case WritingMode.TB:
			// Horizontal writing
			assert this.size.getWidthType() == LengthType.ABSOLUTE;
			lineWidth = this.size.getWidth();
			break;
		case WritingMode.LR:
		case WritingMode.RL:
			// Vertical writing
			assert this.size.getHeightType() == LengthType.ABSOLUTE;
			lineWidth = this.size.getHeight();
			break;
		default:
			throw new IllegalStateException();
		}

		RectFrame frame = this.frame.frame;
		{
			Insets insets = frame.margin;
			double top, right, bottom, left;
			switch (insets.getTopType()) {
			case ABSOLUTE:
				top = insets.getTop();
				break;
			case RELATIVE:
				top = insets.getTop() * lineWidth;
				break;
			case MIXED:
				top = insets.getTop() + insets.getTopRatio() * lineWidth;
				break;
			case AUTO:
				top = 0;
				break;
			default:
				throw new IllegalStateException();
			}
			switch (insets.getBottomType()) {
			case ABSOLUTE:
				bottom = insets.getBottom();
				break;
			case RELATIVE:
				bottom = insets.getBottom() * lineWidth;
				break;
			case MIXED:
				bottom = insets.getBottom() + insets.getBottomRatio() * lineWidth;
				break;
			case AUTO:
				bottom = 0;
				break;
			default:
				throw new IllegalStateException();
			}
			switch (insets.getLeftType()) {
			case ABSOLUTE:
				left = insets.getLeft();
				break;
			case RELATIVE:
				left = insets.getLeft() * lineWidth;
				break;
			case MIXED:
				left = insets.getLeft() + insets.getLeftRatio() * lineWidth;
				break;
			case AUTO:
				left = 0;
				break;
			default:
				throw new IllegalStateException();
			}
			switch (insets.getRightType()) {
			case ABSOLUTE:
				right = insets.getRight();
				break;
			case RELATIVE:
				right = insets.getRight() * lineWidth;
				break;
			case MIXED:
				right = insets.getRight() + insets.getRightRatio() * lineWidth;
				break;
			case AUTO:
				right = 0;
				break;
			default:
				throw new IllegalStateException();
			}
			this.frame.margin.top = top;
			this.frame.margin.right = right;
			this.frame.margin.bottom = bottom;
			this.frame.margin.left = left;
			// Padding (`@page` padding, 2026-09-03). Resolve to absolute lengths by the same rules as margins
			// (previously left unresolved at 0, so only borders were drawn).
			final double[] padding = resolveInsets(frame.padding, lineWidth);
			this.frame.padding.top = Math.max(0, padding[0]);
			this.frame.padding.right = Math.max(0, padding[1]);
			this.frame.padding.bottom = Math.max(0, padding[2]);
			this.frame.padding.left = Math.max(0, padding[3]);
			if (this.size.getWidthType() == LengthType.ABSOLUTE) {
				this.visualWidth = this.width = this.size.getWidth() - this.frame.getFrameWidth();
			}
			if (this.size.getHeightType() == LengthType.ABSOLUTE) {
				this.visualHeight = this.height = this.size.getHeight() - this.frame.getFrameHeight();
			}
			// Slides (2026-10-23): an auto block size starts at the page's least size and grows with the content
			// (setPageAxis). Only slides pass a nonzero least size; output.auto-height starts from nothing.
			if (this.size.getHeightType() == LengthType.AUTO && this.minSize.getHeight() > 0) {
				this.minPageAxis = Math.max(0, this.minSize.getHeight() - this.frame.getFrameHeight());
				this.visualHeight = this.height = this.minPageAxis;
			}
			if (this.size.getWidthType() == LengthType.AUTO && this.minSize.getWidth() > 0) {
				this.minPageAxis = Math.max(0, this.minSize.getWidth() - this.frame.getFrameWidth());
				this.visualWidth = this.width = this.minPageAxis;
			}
		}
	}

	public final BoxType getType() {
		return BoxType.PAGE;
	}

	public final Pos getPos() {
		return PagePos.POS;
	}

	public final UserAgent getUserAgent() {
		return this.ua;
	}

	/**
	 * Elements whose tagged-PDF structure element is currently open
	 * (identity-keyed: pseudo/anonymous singletons and non-StructureElement
	 * values).
	 */
	private final java.util.Set<Object> openStructElements = java.util.Collections
			.newSetFromMap(new java.util.IdentityHashMap<>());

	/**
	 * Real source elements (elementKey &gt;= 0) whose structure element is
	 * currently open, deduplicated by their logical identity (elementKey).
	 *
	 * <p>
	 * Since 2026-07-24: In TwoPass range binding, live ancestor boxes
	 * (holding {@code CSSElement}) and replayed descendant boxes (holding {@code StructureToken})
	 * may refer to the same logical element: for example, a {@code <li>}'s principal box (live)
	 * and marker box (range replay). Previously, they were identified by sharing the same
	 * {@code CSSElement} instance. Reference identity cannot express sharing across replay boundaries,
	 * so real elements use {@code elementKey} (a document-order serial number = logical identity)
	 * to prevent duplicate opens. Live boxes for the same logical element always share the same
	 * instance (fragments share params), so this change does not affect live behavior.
	 * </p>
	 */
	private final java.util.Set<Long> openStructKeys = new java.util.HashSet<>();

	/**
	 * The declaration target for tagged-PDF structure (2026-07-30).
	 * PageSequence.drawPage sets it before display-list construction.
	 * Remains null for untagged or non-PDF output (declare is not called and null references
	 * propagate, equivalent to the previous no-op).
	 */
	private net.zamasoft.pdfg2d.pdf.PDFPageOutput structOut = null;

	/**
	 * The cross-page structure-element registry (2026-07-30).
	 * {@code PageSequence} holds it per document and passes it here for each page.
	 * Null for untagged output.
	 */
	private TaggedStructureContext structContext = null;

	/**
	 * The depth while drawing repeated content (repeated table headers/footers;
	 * 2026-07-30). While positive, {@link #beginStruct} bypasses the cross-page
	 * registry: repetition redisplays the same element rather than continuing it, so merging
	 * would duplicate the same content in one StructElem for every page.
	 * Keep independent per-page declarations as before (making repetitions artifacts instead
	 * remains an option).
	 */
	private int structRepetitionDepth = 0;

	/**
	 * Text roles of the boxes being drawn, innermost first ({@link #pushTextRole}): a margin box, a footnote body,
	 * an emphasis mark. A drawable takes the innermost one when it is made ({@code AbstractDrawable}) and opens it
	 * around its drawing, so output that exposes text to reading aids (Paged SVG) can tell such text from the body.
	 * Null until the first push.
	 */
	private java.util.ArrayDeque<TextRole> textRoles;

	/** Makes {@code role} the innermost text role until the matching {@link #popTextRole}. */
	public void pushTextRole(final TextRole role) {
		if (this.textRoles == null) {
			this.textRoles = new java.util.ArrayDeque<>();
		}
		this.textRoles.push(role);
	}

	/** The matching end for {@link #pushTextRole}. */
	public void popTextRole() {
		this.textRoles.pop();
	}

	/** The innermost text role of the boxes being drawn, or null for body text. */
	public TextRole textRole() {
		return this.textRoles == null ? null : this.textRoles.peek();
	}

	/** Document-order structure nesting (a stack of declared refs). */
	private final java.util.ArrayDeque<net.zamasoft.pdfg2d.pdf.StructureRef> structStack = new java.util.ArrayDeque<>();

	public void setStructOutput(final net.zamasoft.pdfg2d.pdf.PDFPageOutput structOut,
			final TaggedStructureContext structContext) {
		this.structOut = structOut;
		this.structContext = structContext;
	}

	/** Begins a repeated-content section (repeated header/footer; from a worklist step). */
	public void pushStructRepetition() {
		++this.structRepetitionDepth;
	}

	/** The matching end for {@link #pushStructRepetition}. */
	public void popStructRepetition() {
		--this.structRepetitionDepth;
	}

	/** The current structure parent (stack top; empty/sentinel means null, directly under StructTreeRoot). */
	private net.zamasoft.pdfg2d.pdf.StructureRef structParent() {
		final var top = this.structStack.peek();
		return top == NULL_STRUCT ? null : top;
	}

	/** Wrap in a sentinel because structStack (ArrayDeque) cannot hold null. */
	private net.zamasoft.pdfg2d.pdf.StructureRef declareStruct(final String role, final String scope) {
		if (this.structOut == null) {
			return null;
		}
		return this.structOut.declareStructElement(this.structParent(), role, scope);
	}

	/** Sentinel because ArrayDeque disallows null entries (placeholder for untagged output). */
	private static final net.zamasoft.pdfg2d.pdf.StructureRef NULL_STRUCT = new net.zamasoft.pdfg2d.pdf.StructureRef() {
	};

	/** Marks the element's structure open; false when it already is. */
	private boolean openStruct(final Object element) {
		if (element instanceof net.zamasoft.foliojet.css.StructureElement se && se.elementKey() >= 0) {
			return this.openStructKeys.add(se.elementKey());
		}
		return this.openStructElements.add(element);
	}

	/** Clears the element's open mark ({@code openStruct}'s counterpart). */
	private void closeStruct(final Object element) {
		if (element instanceof net.zamasoft.foliojet.css.StructureElement se && se.elementKey() >= 0) {
			this.openStructKeys.remove(se.elementKey());
			return;
		}
		this.openStructElements.remove(element);
	}

	/**
	 * Inserts tagged-PDF structure begin markers for a box's element and
	 * returns how many were opened (0 when tagging is off, the element is not
	 * mappable, or the same element is already open — the outer box owns it).
	 * A list item additionally opens an {@code LBody} wrapper.
	 *
	 * @param drawer  the drawer to add markers to
	 * @param element the box's element
	 * @param x       the box x position
	 * @param y       the box y position
	 * @return the number of structure elements opened (to pass to
	 *         {@link #endStruct})
	 */
	public int beginStruct(final Drawer drawer, final Object element, final double x, final double y) {
		if (drawer.isArtifact()) {
			// 2026-07-25 (rescue splitting): An artifact drawer
			// (a continuation fragment of rescue splitting) is visually content but semantically belongs
			// to the head fragment. Only the head fragment opens structure elements once,
			// so bypass this here (elementKey dedup uses a separate set per page
			// and cannot suppress continuation fragments).
			return 0;
		}
		final String role = net.zamasoft.foliojet.ua.props.TaggedPdf.roleIfActive(this.ua, element);
		if (role == null || !this.openStruct(element)) {
			return 0;
		}
		// 2026-07-30: Continuation fragments reuse the StructureRef declared
		// at first occurrence, giving one StructElem per logical element (content MCIDs
		// span pages via pdfg2d's /Type /MCR /Pg). Repetitions
		// (structRepetitionDepth>0) and anonymous/pseudo-elements (elementKey<0) are excluded;
		// declare them per page as before.
		final long elementKey = this.structRepetitionDepth == 0 && this.structContext != null
				&& element instanceof net.zamasoft.foliojet.css.StructureElement se ? se.elementKey() : -1;
		final String scope = role.equals("TH") ? net.zamasoft.foliojet.ua.props.TaggedPdf.headerScope(element) : null;
		if (elementKey >= 0) {
			final TaggedStructureContext.Binding binding = this.structContext.lookup(elementKey);
			if (binding != null) {
				if (java.util.Objects.equals(binding.role(), role)
						&& java.util.Objects.equals(binding.scope(), scope)
						&& binding.parent() == this.structParent()) {
					// Continuation: Append content to the existing ref without redeclaring.
					for (final var ref : binding.refs()) {
						this.structStack.push(ref == null ? NULL_STRUCT : ref);
					}
					drawer.setCurrentStructRef(binding.contentRef());
					return binding.refs().length;
				}
				// A role/scope/parent mismatch: Redeclaring a changed structure splits one element into
				// several StructElems again and should be an invariant violation. However, the absolute no-crash requirement
				// takes precedence, so warn and fall back to a new declaration as before (old behavior).
				java.util.logging.Logger.getLogger(PageBox.class.getName())
						.warning("tagged-PDF continuation mismatch for elementKey=" + elementKey + ": declared=("
								+ binding.role() + "," + binding.scope() + ") now=(" + role + "," + scope
								+ "); falling back to a fresh StructElem (element split across pages)");
			}
		}
		// 2026-07-30: Declare structure immediately in this document-order traversal, and route drawing
		// to the reference held by PaintCommand. Even if z-index puts it in a different
		// stacking context, the logical /K order is already settled here.
		final var parent = this.structParent();
		final var ref = this.declareStruct(role, scope);
		this.structStack.push(ref == null ? NULL_STRUCT : ref);
		drawer.setCurrentStructRef(ref);
		if (role.equals("LI")) {
			// PDF/UA: an LI's content must sit in an LBody.
			final var lbody = this.declareStruct("LBody", null);
			this.structStack.push(lbody == null ? NULL_STRUCT : lbody);
			drawer.setCurrentStructRef(lbody);
			if (elementKey >= 0 && ref != null) {
				this.structContext.register(elementKey, new TaggedStructureContext.Binding(
						new net.zamasoft.pdfg2d.pdf.StructureRef[] { ref, lbody }, role, scope, parent));
			}
			return 2;
		}
		if (elementKey >= 0 && ref != null) {
			this.structContext.register(elementKey, new TaggedStructureContext.Binding(
					new net.zamasoft.pdfg2d.pdf.StructureRef[] { ref }, role, scope, parent));
		}
		return 1;
	}

	/**
	 * Closes the structure elements opened by a matching {@link #beginStruct}.
	 *
	 * @param drawer  the drawer to add markers to
	 * @param element the box's element
	 * @param count   the value returned by {@link #beginStruct}
	 * @param x       the box x position
	 * @param y       the box y position
	 */
	public void endStruct(final Drawer drawer, final Object element, final int count, final double x, final double y) {
		if (count == 0) {
			return;
		}
		for (int i = 0; i < count; ++i) {
			if (!this.structStack.isEmpty()) {
				this.structStack.pop();
			}
		}
		this.closeStruct(element);
		drawer.setCurrentStructRef(this.structParent());
	}

	public final boolean isSpecifiedPageSize() {
		return false;
	}

	/**
	 * Whether this page <b>started with a forced page break</b> (added 2026-07-28).
	 *
	 * <p>
	 * {@code page-break-before/after: always|left|right} explicitly requests a page even if blank.
	 * The rule omitting pages that paint nothing (css-break-3 §4.4, {@code StyleBuilder.drawPage})
	 * does not apply to pages with this marker.
	 * </p>
	 */
	private boolean forcedBreakOrigin = false;

	/**
	 * Records that this page started with a forced page break
	 * (for {@code RootBuilder.pageBreak} only).
	 */
	public final void markForcedBreakOrigin() {
		this.forcedBreakOrigin = true;
	}

	/**
	 * Returns true if this page started with a forced page break.
	 */
	public final boolean isForcedBreakOrigin() {
		return this.forcedBreakOrigin;
	}

	/**
	 * Marks closure due to a page-name transition at page start (named pages).
	 * If marked and nothing is painted, omit the page regardless of running-header declarations
	 * or {@link #isForcedBreakOrigin()}. This is equivalent to replacing an unfinalized page:
	 * discard the page with the old name and recreate it with the new one.
	 */
	private boolean namedTransitionClosed = false;

	/** Whether nothing had been placed on this page when a page-name transition closed it (2026-10-24). */
	private boolean namedTransitionUnplaced = false;

	/**
	 * Records closure due to a page-name transition (for {@code RootBuilder.pageBreak} only).
	 *
	 * @param placed whether anything had been placed on this page ({@code BreakableBuilder.placedOnPage})
	 */
	public final void markNamedTransitionClosed(final boolean placed) {
		this.namedTransitionClosed = true;
		this.namedTransitionUnplaced = !placed;
	}

	/**
	 * Whether a page-name transition only renames this page, so it is not output: it paints nothing, or nothing
	 * had been placed on it and only its own decoration (the {@code @page} background and frame of the old name)
	 * paints (2026-10-24: a named first element under an {@code @page} background gave a blank first page). A page
	 * that holds a placed box keeps its decoration: an empty block of definite height under {@code @page :first}
	 * is a cover.
	 */
	public final boolean isRenamedByNamedTransition() {
		if (!this.namedTransitionClosed) {
			return false;
		}
		return this.namedTransitionUnplaced ? !this.paintsContent() : !this.paintsAnything();
	}

	/** Whether body content or fixed content paints, leaving out the page's own background and frame. */
	private boolean paintsContent() {
		return (this.fixeds != null && !this.fixeds.isEmpty()) || (this.toAddFixeds != null && !this.toAddFixeds.isEmpty())
				|| this.container.paintsAnything();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Besides body text, a page holds <b>fixed-position content</b> ({@code position:fixed}).
	 * It is registered while drawing a preceding page and drawn on every subsequent page,
	 * so container traversal cannot find it.
	 * </p>
	 */
	@Override
	public boolean paintsAnything() {
		return this.pageBackground.isVisible() || this.frame.isVisible() || this.paintsContent();
	}

	@Override
	public double paintedPageExtent(final WritingMode flow) {
		return this.pageBackground.isVisible() ? this.getPageExtent(flow) : super.paintedPageExtent(flow);
	}

	public final void addFloating(IFloatBox box, double lineAxis, double pageAxis) {
		throw new UnsupportedOperationException();
	}

	public final void setPageAxis(final double newSize) {
		assert !LayoutUtils.isNone(newSize);
		final BlockParams params = this.getBlockParams();
		switch (params.flow) {
		case WritingMode.TB: {
			// Horizontal writing
			this.visualHeight = Math.max(this.visualHeight, newSize);
			if (this.size.getHeightType() != LengthType.AUTO || newSize <= this.height) {
				return;
			}
			this.height = Math.max(this.minPageAxis, newSize);
			this.height = Math.min(this.maxPageAxis, this.height);
		}
			break;
		case WritingMode.LR:
		case WritingMode.RL: {
			// Vertical writing
			this.visualWidth = Math.max(this.visualWidth, newSize);
			if (this.size.getWidthType() != LengthType.AUTO || newSize <= this.width) {
				return;
			}
			this.width = Math.max(this.minPageAxis, newSize);
			this.width = Math.min(this.maxPageAxis, this.width);
		}
			break;
		default:
			throw new IllegalStateException();
		}
	}
	
	public double getVisualWidth() {
		return this.visualWidth + this.frame.getFrameWidth();
	}

	public double getVisualHeight() {
		if (this.footInset != 0) {
			return this.footAreaVisualHeight;
		}
		return this.visualHeight + this.frame.getFrameHeight();
	}

	public final void addFixed(Drawer drawer, Visitor visitor, IAbsoluteBox box, double x, double y) {
		AbsolutePos pos = box.getAbsolutePos();
		final Fixed previous = this.repeatedFixeds == null ? null : this.repeatedFixeds.remove(box);
		if (previous != null) {
			x = previous.x;
			y = previous.y;
		}
		if (pos.location.getLeftType() != LengthType.AUTO || pos.location.getRightType() != LengthType.AUTO) {
			x = this.replayX;
		}
		if (pos.location.getTopType() != LengthType.AUTO || pos.location.getBottomType() != LengthType.AUTO) {
			y = this.replayY;
		}
		box.finishLayout(this);
		// The stacking level of the context the box was first registered in; a later page registers it again from a
		// continuation drawn at another level (see Fixed#z). Only a negative level is kept: it is what puts the box behind
		// the content, and other levels draw as before (codex review: a kept positive level loses the document order
		// among its peers, and the nesting of the contexts is not kept either)
		int z = this.ua.getDocumentContext().fixedContextZ(box, drawer.getContextZ());
		if (z >= 0) {
			z = drawer.getContextZ();
		}
		Fixed fixed = new Fixed(box, x, y, z);
		if (this.toAddFixeds == null) {
			this.toAddFixeds = new ArrayList<Fixed>();
		}
		this.toAddFixeds.add(fixed);

		x = this.replayX + this.offsetX + this.frame.getFrameLeft() - this.frame.margin.left;
		y = this.replayY + this.offsetY + this.frame.getFrameTop() - this.frame.margin.top;
		Drawer target = drawer;
		if (z != drawer.getContextZ()) {
			target = new Drawer(z);
			drawer.visitDrawer(target);
		}
		fixed.box.draw(this, target, visitor, null, new AffineTransform(), x, y, fixed.x, fixed.y);
	}

	public final boolean isContextBox() {
		return true;
	}

	public final SplitResult split(double pageLimit, BreakMode mode, byte flags) {
		throw new UnsupportedOperationException();
	}

	public net.zamasoft.foliojet.layout.fragment.FragmentRecipe fragmentRecipe() {
		final BlockParams params = this.getBlockParams();
		final net.zamasoft.foliojet.ua.UserAgent ua = this.ua;
		final Background pageBackground = this.pageBackground;
		return (state, container) -> new PageBox(params, ua, pageBackground, container);
	}

	/** Resolves margin/padding values against line width to absolute lengths (top, right, bottom, left). AUTO is 0. */
	private static double[] resolveInsets(final Insets insets, final double lineWidth) {
		final double[] out = new double[4];
		final LengthType[] types = { insets.getTopType(), insets.getRightType(), insets.getBottomType(),
				insets.getLeftType() };
		final double[] values = { insets.getTop(), insets.getRight(), insets.getBottom(), insets.getLeft() };
		final double[] ratios = { insets.getTopRatio(), insets.getRightRatio(), insets.getBottomRatio(),
				insets.getLeftRatio() };
		for (int i = 0; i < 4; ++i) {
			out[i] = switch (types[i]) {
			case ABSOLUTE -> values[i];
			case RELATIVE -> values[i] * lineWidth;
			case MIXED -> values[i] + ratios[i] * lineWidth;
			case AUTO -> 0;
			default -> throw new IllegalStateException();
			};
		}
		return out;
	}

	/** The viewport clip while collecting document flow, excluding page decorations and margin boxes. */
	private java.awt.Shape viewportOverflowClip;

	public final java.awt.Shape getViewportOverflowClip() {
		return this.viewportOverflowClip;
	}

	// The clip of the nearest containing block in the current draw walk, in page space (2026-12-07, round 18): an
	// absolutely positioned box in a static wrapper took the viewport's clip instead, so the closed LANGUAGE menu of
	// ibkr-stock-commissions, a white panel shifted off the page by its containing block's transform, covered the prices
	// on every page. Each containing block sets it and restores it once its descendants are drawn; every walk starts at
	// one (the page, a fixed box). Flow boxes' own overflow clips stay out of it.
	private java.awt.Shape containingBlockClip;

	public final java.awt.Shape getContainingBlockClip() {
		return this.containingBlockClip;
	}

	public final java.awt.Shape setContainingBlockClip(final java.awt.Shape clip) {
		final java.awt.Shape previous = this.containingBlockClip;
		this.containingBlockClip = clip;
		return previous;
	}

	/** Clips fixed blocks and replaced elements to the same page-space initial containing block. */
	public final java.awt.Shape clipToFixedViewport(final java.awt.Shape clip) {
		if (this.isReplayPage()) {
			return clip;
		}
		final java.awt.geom.Rectangle2D.Double icb = new java.awt.geom.Rectangle2D.Double(
				this.frame.getFrameLeft() - this.frame.margin.left, this.frame.getFrameTop() - this.frame.margin.top,
				this.getInnerWidth(), this.getInnerHeight() + this.getFootInset());
		return net.zamasoft.foliojet.layout.util.ClipShapes.intersect(icb, clip);
	}

	public final void drawFlow(Drawer drawer, Visitor visitor) {
		this.drawFlow(drawer, visitor, false);
	}

	/** Draws document overflow through the page area's line axis, never through an element's page-axis extent. */
	public final void drawFlow(Drawer drawer, Visitor visitor, final boolean clipViewportOverflow) {
		double x = -this.frame.margin.left;
		double y = -this.frame.margin.top;
		if (this.pageBackground.isVisible()) {
			// PageSequence translates the GC by the margins, so these coordinates are the sheet origin.
			// Unlike frame.draw, draw the @page background across the entire sheet without subtracting margins.
			// If bleed is present, extend beyond the trim line by that width (2026-09-02;
			// previously stopped at the trim line, leaving a white band at the cut edge).
			final double b = this.bleed;
			drawer.visitDrawable(new BackgroundBorderDrawable(this, null, 1f, new AffineTransform(),
					this.pageBackground, null, null, this.getWidth() + b * 2, this.getHeight() + b * 2), x - b, y - b);
		}
		if (clipViewportOverflow && !this.isReplayPage()) {
			// Match position:fixed's ICB on the line axis, in page space (unaffected by element transforms).
			// The other axis spans the whole sheet with its bleed, which is all that can show. Not a huge band: PDF
			// output clamps every number to +-32767, so a +-1e8 rectangle became [-32767, 0] and hid the whole
			// page (2026-12-07, round 17: musashi.ed.jp's body with overflow-x: hidden printed blank pages).
			// Footnote bands are part of the type area: a top band lowered the content origin by its extent
			// (reserveHeadArea), a bottom one shortened the inner height (2026-12-07: a vertical body's headnotes
			// were cut off).
			final double b = this.bleed;
			this.viewportOverflowClip = this.getBlockParams().flow.isVertical()
					? new java.awt.geom.Rectangle2D.Double(x - b,
							this.frame.getFrameTop() - this.frame.margin.top - this.getHeadInset(),
							this.getWidth() + b * 2,
							this.getHeadInset() + this.getInnerHeight() + this.getFootInset())
					: new java.awt.geom.Rectangle2D.Double(this.frame.getFrameLeft() - this.frame.margin.left,
							y - b, this.getInnerWidth(), this.getHeight() + b * 2);
			this.viewportOverflowClip = new AxisClip(this.viewportOverflowClip.getBounds2D(),
					this.params.flow.isVertical() ? BlockParams.OVERFLOW_Y : BlockParams.OVERFLOW_X);
		}
		try {
			final java.util.Deque<net.zamasoft.foliojet.layout.box.FramesStep> frames = new java.util.ArrayDeque<>();
			this.pushFramesSteps(this, drawer, null, new AffineTransform(), x, y, frames);
			// The page drawer is the root stacking context: children with a negative z-index go above the canvas
			// background (the html/body background promoted to the page) and below the in-flow content (CSS 2.1
			// Appendix E). Without the marker they were drawn first and the canvas background covered them (2026-12-06,
			// round 17: a `::before { z-index: -1 }` dark panel behind white text vanished)
			// Mark after the page step, before running descendant frame steps. frames() also collected their
			// backgrounds, so a negative white layer covered an in-flow black panel (2026-12-07).
			drawer.markOwnDecorationEnd();
			while (!frames.isEmpty()) {
				frames.pop().run(frames);
			}
			if (this.pendingAbsolutes != null) {
				this.drawPendingAbsolutes(drawer, visitor);
			}
			this.flowTransform = new AffineTransform();
			this.draw(this, drawer, visitor, this.viewportOverflowClip, this.flowTransform, x, y, x, y);
		} finally {
			this.flowTransform = null;
			// Margin boxes and independent replays must not inherit the document viewport clip.
			this.viewportOverflowClip = null;
		}
	}

	/**
	 * The page-axis position of the footnote separator rule (2026-07-31).
	 * Uses logical container coordinates originating at the type area's inner edge, the same coordinate
	 * system as (0,pageAxis) passed by RootBuilder to addFloating. -1 on pages without footnotes.
	 */
	private double footnoteSeparatorAxis = -1;
	private record ColumnFootnoteSeparator(Object owner, WritingMode flow, double lineOrigin, double pageOrigin,
			double lineSize, double pageAxis) { }
	private java.util.List<ColumnFootnoteSeparator> columnFootnoteSeparators;

	public void addColumnFootnoteSeparator(final Object owner, final WritingMode flow, final double lineOrigin,
			final double pageOrigin, final double lineSize, final double pageAxis) {
		if (this.columnFootnoteSeparators == null) this.columnFootnoteSeparators = new ArrayList<>();
		this.columnFootnoteSeparators.add(new ColumnFootnoteSeparator(owner, flow, lineOrigin, pageOrigin, lineSize, pageAxis));
	}

	/** Removes rules of multi-column layouts whose column footnotes were collected before balancing. */
	public void removeColumnFootnoteSeparators(final Object owner) {
		if (this.columnFootnoteSeparators != null) this.columnFootnoteSeparators.removeIf(separator -> separator.owner() == owner);
	}

	public void setFootnoteSeparatorAxis(final double pageAxis) {
		this.footnoteSeparatorAxis = pageAxis;
	}

	/**
	 * The rule position of a sheet-edge band (along the line axis from the body text's inner-edge origin)
	 * and the area's orientation.
	 *
	 * <p>
	 * For a top band, this is above the content origin, hence <b>negative</b> (2026-09-11).
	 * Use {@code NaN} for unset: using a negative sentinel silently hid headnote rules.
	 * </p>
	 */
	private double footnoteSeparatorLineAxis = Double.NaN;
	private WritingMode footnoteSeparatorFlow;

	public void setFootnoteSeparatorLineAxis(final double lineAxis, final WritingMode flow) {
		this.footnoteSeparatorLineAxis = lineAxis;
		this.footnoteSeparatorFlow = flow;
	}


	/**
	 * Draws footnote separator rules (after flow and before fixed in {@code PageSequence.drawPage}).
	 * They are decoration, so use artifacts (exclude them from tagged-PDF structure elements).
	 * The page frame contains only margins, so the body container origin is (0,0).
	 */
	public void drawFootnoteSeparator(final Drawer drawer) {
		// @footnote border-top (2026-10-04): If specified, span the area's full width using its thickness
		// and color; draw nothing if thickness is 0. If unspecified, use the UA default rule.
		final net.zamasoft.foliojet.ua.FootnoteArea.Separator spec = this.getUserAgent().getUAContext()
				.getFootnoteArea().separator;
		final double thickness = spec == null ? net.zamasoft.foliojet.ua.FootnoteArea.DEFAULT_SEPARATOR_THICKNESS
				: spec.thickness();
		if (!(thickness > 0)) {
			return;
		}
		final double ratio = spec == null ? 1.0 / 3 : 1;
		final net.zamasoft.pdfg2d.gc.paint.Color color = spec == null || spec.color() == null
				? net.zamasoft.pdfg2d.gc.paint.GrayColor.BLACK
				: spec.color();
		if (this.columnFootnoteSeparators != null) {
			for (final ColumnFootnoteSeparator separator : this.columnFootnoteSeparators) {
				final double length = separator.lineSize() * ratio;
				final double axis = separator.pageOrigin() + separator.pageAxis() - thickness / 2;
				final java.awt.geom.Rectangle2D.Double rect;
				if (!separator.flow().isVertical()) {
					rect = new java.awt.geom.Rectangle2D.Double(separator.lineOrigin(), axis, length, thickness);
				} else {
					final double x = separator.flow() == WritingMode.RL
							? this.getInnerWidth() - axis - thickness : axis;
					rect = new java.awt.geom.Rectangle2D.Double(x, separator.lineOrigin(), thickness, length);
				}
				drawer.artifactView().visitDrawable(new FootnoteSeparatorDrawable(this, rect, color), rect.x, rect.y);
			}
		}
		if (!Double.isNaN(this.footnoteSeparatorLineAxis)) {
			final double length = this.getInnerWidth() * ratio;
			final double x = this.frame.getFrameLeft() - this.frame.margin.left
					+ (this.footnoteSeparatorFlow == WritingMode.RL ? this.getInnerWidth() - length : 0);
			final double y = this.frame.getFrameTop() - this.frame.margin.top
					+ this.footnoteSeparatorLineAxis - thickness / 2;
			final java.awt.geom.Rectangle2D.Double rect = new java.awt.geom.Rectangle2D.Double(
					x, y, length, thickness);
			drawer.artifactView().visitDrawable(new FootnoteSeparatorDrawable(this, rect, color), rect.x, rect.y);
			return;
		}
		if (this.footnoteSeparatorAxis < 0) {
			return;
		}
		final BlockParams params = this.getBlockParams();
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = params.flow;
		final double length = this.getInnerLineExtent(flow) * ratio;
		final double axis = this.footnoteSeparatorAxis - thickness / 2;
		final java.awt.geom.Rectangle2D.Double rect;
		if (!flow.isVertical()) {
			// TB: A horizontal line near the type area bottom (from the line-axis start; default 1/3).
			rect = new java.awt.geom.Rectangle2D.Double(0, axis, length, thickness);
		} else if (flow == net.zamasoft.foliojet.layout.box.params.WritingMode.RL) {
			// vertical-rl: A vertical line on the block-end = left side.
			rect = new java.awt.geom.Rectangle2D.Double(
					this.getInnerPageExtent(flow) - axis - thickness, 0,
					thickness, length);
		} else {
			// vertical-lr: A vertical line on the block-end = right side.
			rect = new java.awt.geom.Rectangle2D.Double(axis, 0, thickness, length);
		}
		drawer.artifactView().visitDrawable(new FootnoteSeparatorDrawable(this, rect, color), rect.x, rect.y);
	}

	/** The separator-rule drawable (decoration; excluded from structure elements). */
	private static final class FootnoteSeparatorDrawable
			extends net.zamasoft.foliojet.layout.draw.AbstractDrawable {
		private final java.awt.geom.Rectangle2D.Double rect;

		private final net.zamasoft.pdfg2d.gc.paint.Color color;

		FootnoteSeparatorDrawable(final PageBox pageBox, final java.awt.geom.Rectangle2D.Double rect,
				final net.zamasoft.pdfg2d.gc.paint.Color color) {
			super(pageBox, null, 1f, new AffineTransform());
			this.rect = rect;
			this.color = color;
		}

		@Override
		public void innerDraw(final net.zamasoft.pdfg2d.gc.GC gc, final double x, final double y)
				throws net.zamasoft.pdfg2d.gc.GraphicsException {
			try (final var state = gc.begin()) {
				gc.setFillPaint(this.color);
				gc.fill(new java.awt.geom.Rectangle2D.Double(x, y, this.rect.width, this.rect.height));
			}
		}

		@Override
		public String describe() {
			return String.format(java.util.Locale.ROOT, "FootnoteSeparator[w=%.2f h=%.2f]", this.rect.width,
					this.rect.height);
		}
	}

	public final void drawFixed(Drawer drawer, Visitor visitor) {
		double x = this.offsetX + this.frame.getFrameLeft() - this.frame.margin.left;
		double y = this.offsetY + this.frame.getFrameTop() - this.frame.margin.top;
		if (this.fixeds != null) {
			for (int i = 0; i < this.fixeds.size(); ++i) {
				Fixed c = (Fixed) this.fixeds.get(i);
				Drawer target = drawer;
				if (c.z < 0) {
					target = new Drawer(c.z);
					drawer.visitDrawer(target);
				}
				c.box.draw(this, target, visitor, null, new AffineTransform(), x, y, c.x, c.y);
			}
		}
		if (this.toAddFixeds != null && !this.toAddFixeds.isEmpty()) {
			if (this.fixeds == null) {
				this.fixeds = new ArrayList<Fixed>();
			}
			this.fixeds.addAll(this.toAddFixeds);
			this.toAddFixeds.clear();
		}
	}

	public final void restyle(BlockBuilder builder, net.zamasoft.foliojet.layout.fragment.OpenShape shape) {
		if (this.fixeds == null) {
			return;
		}
		for (int i = 0; i < this.fixeds.size(); ++i) {
			Fixed fixed = (Fixed) this.fixeds.get(i);
			if (builder.getRootBox() instanceof PageBox page) {
				if (page.repeatedFixeds == null) {
					page.repeatedFixeds = new java.util.IdentityHashMap<>();
				}
				page.repeatedFixeds.put(fixed.box, fixed);
			}
			builder.addBound(fixed.box);
		}
	}
}
