package net.zamasoft.foliojet.layout.builder;

import net.zamasoft.foliojet.layout.box.params.WritingMode;

import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.IFloatBox;

public interface LayoutContext extends LayoutStack {
	/**
	 * A placed float.
	 * 
	 * @author MIYABE Tatsuhiko
	 * @version $Id: LayoutContext.java 1552 2018-04-26 01:43:24Z miyabe $
	 */
	public static class Floating {
		public final IFloatBox box;
		public final double lineStart, pageStart, lineEnd, pageEnd;

		public Floating(IFloatBox box, double lineStart, double pageStart, WritingMode progression) {
			this(box, lineStart, pageStart, lineStart + box.getLineExtent(progression),
					pageStart + box.getPageExtent(progression));
		}

		private Floating(final IFloatBox box, final double lineStart, final double pageStart,
				final double lineEnd, final double pageEnd) {
			this.box = box;
			this.lineStart = lineStart;
			this.pageStart = pageStart;
			this.lineEnd = lineEnd;
			this.pageEnd = pageEnd;
		}

		/**
		 * Returns an immutable value with only the page-axis range translated, preserving the box
		 * and line-axis range.
		 *
		 * @param dy translation along the page axis
		 * @return translated float-registry entry
		 */
		public Floating shiftedPageAxis(final double dy) {
			return new Floating(this.box, this.lineStart, this.pageStart + dy, this.lineEnd, this.pageEnd + dy);
		}
	}

	/**
	 * A normal-flow box.
	 * 
	 * @author MIYABE Tatsuhiko
	 * @version $Id: LayoutContext.java 1552 2018-04-26 01:43:24Z miyabe $
	 */
	public static class Flow {
		public final AbstractContainerBox box;
		/** Position of the box's inner edge. */
		public final double lineAxis, pageAxis;
		/**
		 * Amount added to the line-direction cursor when pushing this flow (2026-08-05).
		 *
		 * <p>
		 * <b>Stored to use the same value when pushing and popping.</b> Reading {@code frame.getFrameLeft()}
		 * again on pop can include values <b>resolved inside the flow</b>, such as auto margins. This differs
		 * from the amount pushed and permanently shifts the line-direction cursor by the difference.
		 * This caused the defect where a float immediately after a {@code margin: auto} table jumped
		 * outside the sheet's left edge.
		 * </p>
		 */
		public final double frameHead;

		/**
		 * The room floats left this box in its container's line, as an offset from the container's line start and a
		 * length; {@code bandExtent} is NONE when the box has the whole line (2026-12-24). The wrapper of a table
		 * aligns the table in this room once the table's size is known ({@code FlowBlockBox.shrinkToFit}).
		 */
		public double bandOffset, bandExtent = net.zamasoft.foliojet.layout.util.LayoutUtils.NONE;

		/**
		 * Line-count state when this flow's box has {@code line-clamp}
		 * (2026-08-29; lazily created by {@link LineClampState#find}). The flow lives only while the box
		 * is being laid out, so recreating the box for page continuation restarts the count (known limitation).
		 */
		public LineClampState lineClamp;

		/**
		 * Whether this flow's box is an item of a column flex container laid out in normal flow (F0+, 2026-10-08;
		 * {@code BlockBuilder.startFlowBlock}). Such an item seals its margins and floats, like a box establishing
		 * an independent formatting context, at both ends.
		 */
		public boolean flexItem;

		/**
		 * Whether an item has been placed in this flow of a column flex container laid out in normal flow (F0+,
		 * 2026-10-08): the next item starts after the main-axis gap ({@code row-gap}). A new fragment starts a new flow,
		 * so a gap at a break is dropped (css-align-3 §8.1).
		 */
		public boolean flexItemPlaced;

		/**
		 * Whether the last item placed in this flow is anonymous (text directly in the container): a text block that
		 * follows continues that item, without a gap.
		 */
		public boolean flexTextPlaced;

		/**
		 * Whether nothing separates this box's top from its first child's (no border, padding or independent
		 * formatting context; 2026-11-28): the child's top margin can collapse through it (CSS 2.1 §8.3.1).
		 */
		public boolean topOpen;

		/** The pending margins left when this flow was opened, to tell that nothing came into it since. */
		public double openPositiveMargin, openNegativeMargin;

		/** Whether this box's top margin collapsed through its parent's open top when it was opened. */
		public boolean throughParent;

		/** Opened first in a chain of first children on a resumed page, including continued ancestors. */
		public boolean firstOnResumedPage;

		/**
		 * How much the margins of its first children added as they collapsed through this box's open top: Chrome moves
		 * the box down by it; here the box holds it inside, and a box of a set size ends that much later.
		 */
		public double collapsedThrough;

		/**
		 * How far relative offsets and translations move this box along the page axis when it is drawn: its own and
		 * those of the open boxes around it, up to a multi-column box (2026-12-25; {@code RootBuilder.getPageLimit}).
		 */
		public double drawnShift;

		/** Whether this box is a multi-column box or lies in one: a relative offset in a column stays in the column. */
		public boolean columns;

		public Flow(AbstractContainerBox container, double lineAxis, double pageAxis) {
			this(container, lineAxis, pageAxis, 0);
		}

		public Flow(AbstractContainerBox container, double lineAxis, double pageAxis, double frameHead) {
			this.box = container;
			this.lineAxis = lineAxis;
			this.pageAxis = pageAxis;
			this.frameHead = frameHead;
		}

		/**
		 * Returns a flow with only its page-axis position translated, preserving the box, line-axis position,
		 * frame amount at push time, and mutable {@code line-clamp} state.
		 *
		 * @param dy translation along the page axis
		 * @return translated flow
		 */
		public Flow shiftedPageAxis(final double dy) {
			final Flow shifted = new Flow(this.box, this.lineAxis, this.pageAxis + dy, this.frameHead);
			shifted.lineClamp = this.lineClamp;
			shifted.flexItem = this.flexItem;
			shifted.flexItemPlaced = this.flexItemPlaced;
			shifted.flexTextPlaced = this.flexTextPlaced;
			shifted.topOpen = this.topOpen;
			shifted.openPositiveMargin = this.openPositiveMargin;
			shifted.openNegativeMargin = this.openNegativeMargin;
			shifted.throughParent = this.throughParent;
			shifted.firstOnResumedPage = this.firstOnResumedPage;
			shifted.collapsedThrough = this.collapsedThrough;
			shifted.drawnShift = this.drawnShift;
			shifted.columns = this.columns;
			return shifted;
		}
	}

	public int getFlowCount();

	public Flow getFlow(int index);
}
