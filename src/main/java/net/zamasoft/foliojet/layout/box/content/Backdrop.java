package net.zamasoft.foliojet.layout.box.content;

import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IFramedBox;
import net.zamasoft.foliojet.layout.box.content.Absolutes.Absolute;
import net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox;
import net.zamasoft.foliojet.layout.box.impl.AbsoluteReplacedBox;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.Fiducial;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * The layers a block lays over its whole area with absolutely positioned boxes: a photo of {@code width: 100%; height:
 * 100%}, the shade over it, the {@code ::before} of {@code inset: 0} that colours a section. An absolutely positioned
 * box stays on the page its block started on, so when a page break cut the block, the light text of its rest stood on
 * white paper (vestwell.com, trunkbaseddevelopment.com, clashofclans.com). The rest of the block gets its own copy of
 * the layer, as large as that rest (2026-12-25, measured round 120 of COPPER 4). Browsers slice one layer instead: a
 * photo is cropped anew here on each page, and a gradient starts anew. Text in the layer is not repeated.
 *
 * @author MIYABE Tatsuhiko
 */
public final class Backdrop {
	private Backdrop() {
		// unused
	}

	/** Gives the next fragment of the containing block, if a page break cut it, its copy of a box finished in a line. */
	public static void continueLayer(final IAbsoluteBox box, final IFramedBox containingBlock) {
		continueLayer(unplaced(box), containingBlock, null);
	}

	/** @param owner the container {@code layer} is registered in */
	static void continueLayer(final Absolute layer, final IFramedBox containingBlock, final FlowContainer owner) {
		if (containingBlock instanceof AbstractContainerBox block
				&& block.getContainer() instanceof FlowContainer content && content.getRest() != null) {
			final Absolute next = next(content == owner ? layer : unplaced(layer.box), block.getBlockParams().flow);
			if (next != null) {
				content.getRest().addBackdrop(next);
			}
		}
	}

	/**
	 * A box whose static position is of a line or an inner block, not of its containing block. Along the lines it is
	 * taken to be the start of the content, where a {@code ::before} is.
	 */
	private static Absolute unplaced(final IAbsoluteBox box) {
		return new Absolute(box, LayoutUtils.NONE, LayoutUtils.NONE);
	}

	/** The copy of a layer for the next fragment of its containing block, or null for a box that is not one. */
	private static Absolute next(final Absolute layer, final WritingMode flow) {
		final IAbsoluteBox box = layer.box;
		final AbsolutePos pos = box.getAbsolutePos();
		final Params params = box.getParams();
		if (pos.fiducial != Fiducial.CONTEXT || pos.fixedInContext || pos.inlineContainingBlock
				|| params.zIndexType == Params.Z_INDEX_SPECIFIED && params.zIndexValue > 0
						&& box instanceof AbstractContainerBox cover && isOpaque(cover)) {
			// (An opaque one in front of the text is a loading screen, not a layer of the block)
			return null;
		}
		final Dimension size = box instanceof AbstractReplacedBox image ? image.getReplacedParams().size
				: ((AbsoluteBlockBox) box).getBlockParams().size;
		final Sides inset = new Sides(pos.location, flow);
		if (isFull(size, flow)) {
			final boolean starts = inset.isAuto(inset.pageStart)
					? inset.isAuto(inset.pageEnd()) && startsBlock(layer, flow)
					: inset.length[inset.pageStart] <= 0 && inset.ratio[inset.pageStart] <= 0;
			if (!starts) {
				return null;
			}
			inset.auto(inset.pageEnd());
		} else if (box instanceof AbstractReplacedBox || size.getPageType(flow) != LengthType.AUTO
				|| inset.isAuto(inset.pageStart) || inset.isAuto(inset.pageEnd())) {
			return null;
		}
		// From the start of the fragment on; between two insets, to the one it keeps from the end
		inset.zero(inset.pageStart);
		final IAbsoluteBox next = box instanceof AbstractReplacedBox image
				? new AbsoluteReplacedBox(image.getReplacedParams(), at(inset.toInsets()))
				: copy((AbsoluteBlockBox) box, ((AbsoluteBlockBox) box).getBlockParams(), at(inset.toInsets()));
		return next == null ? null : new Absolute(next, LayoutUtils.isNone(layer.x) ? 0 : layer.x,
				LayoutUtils.isNone(layer.y) ? 0 : layer.y, layer.fromRight, layer.fromBottom);
	}

	private static boolean isOpaque(final AbstractContainerBox box) {
		return box.getParams().opacity >= 1 && box.getFrame().frame.background.getBackgroundPaint() instanceof ColorValue color && color.getAlpha() >= 1;
	}

	/** The four insets by index, top, right, bottom, left, and which of them the axes start at. */
	private static final class Sides {
		final double[] length, ratio;
		final LengthType[] type;
		final int pageStart, lineStart;

		Sides(final Insets insets, final WritingMode flow) {
			this.length = new double[] { insets.getTop(), insets.getRight(), insets.getBottom(), insets.getLeft() };
			this.ratio = new double[] { insets.getTopRatio(), insets.getRightRatio(), insets.getBottomRatio(),
					insets.getLeftRatio() };
			this.type = new LengthType[] { insets.getTopType(), insets.getRightType(), insets.getBottomType(),
					insets.getLeftType() };
			this.pageStart = flow == WritingMode.TB ? 0 : flow == WritingMode.RL ? 1 : 3;
			this.lineStart = flow == WritingMode.TB ? 3 : 0;
		}

		int pageEnd() {
			return (this.pageStart + 2) % 4;
		}

		boolean isAuto(final int side) {
			return this.type[side] == LengthType.AUTO;
		}

		void zero(final int side) {
			this.length[side] = this.ratio[side] = 0;
			this.type[side] = LengthType.ABSOLUTE;
		}

		void auto(final int side) {
			this.length[side] = this.ratio[side] = 0;
			this.type[side] = LengthType.AUTO;
		}

		Insets toInsets() {
			return Insets.create(this.length[0], this.ratio[0], this.length[1], this.ratio[1], this.length[2],
					this.ratio[2], this.length[3], this.ratio[3], this.type[0], this.type[1], this.type[2], this.type[3]);
		}
	}

	/** Whether the static position of the box is the start of its containing block along the page axis. */
	private static boolean startsBlock(final Absolute layer, final WritingMode flow) {
		final double page = flow == WritingMode.TB ? layer.y : layer.x;
		return !LayoutUtils.isNone(page) && page <= 0 && (flow != WritingMode.RL || layer.fromRight);
	}

	private static double ratio(final LengthType type, final double length, final double ratio) {
		return type == LengthType.RELATIVE ? length : type == LengthType.MIXED && length >= 0 ? ratio : 0;
	}

	private static boolean isFull(final Dimension size, final WritingMode flow) {
		return ratio(size.getPageType(flow), size.getPageLength(flow), size.getPageRatio(flow)) >= 1;
	}

	private static AbsolutePos at(final Insets location) {
		final AbsolutePos pos = new AbsolutePos();
		pos.location = location;
		return pos;
	}

	/** The box with its background and the pictures and boxes that fill it, or null when nothing of it shows. */
	private static AbsoluteBlockBox copy(final AbstractContainerBox box, final BlockParams params,
			final AbsolutePos pos) {
		final AbsoluteBlockBox copy = new AbsoluteBlockBox(params, pos);
		copy.setEmpty();
		final boolean[] shows = { box.getFrame().isVisible() };
		if (box.getContainer() instanceof FlowContainer content) {
			content.forEachAbsolute(child -> {
				shows[0] |= add(copy, next(child, params.flow));
			});
			content.forEachInFlow(child -> shows[0] |= fill(copy, child, params));
		}
		return shows[0] ? copy : null;
	}

	private static boolean add(final AbsoluteBlockBox copy, final Absolute layer) {
		if (layer != null) {
			copy.getContainer().addAbsolute(layer.box, layer.x, layer.y, layer.fromRight, layer.fromBottom);
		}
		return layer != null;
	}

	/** Puts a child in the flow that is as large as the layer into its copy. */
	private static boolean fill(final AbsoluteBlockBox copy, final IBox child, final BlockParams owner) {
		final WritingMode flow = owner.flow;
		final Sides corner = new Sides(Insets.AUTO_INSETS, flow);
		corner.zero(corner.pageStart);
		corner.zero(corner.lineStart);
		if (child instanceof AbstractReplacedBox image) {
			if (!isFull(image.getReplacedParams().size, flow)) {
				return false;
			}
			copy.addAbsolute(new AbsoluteReplacedBox(image.getReplacedParams(), at(corner.toInsets())), 0, 0);
			return true;
		}
		if (child instanceof AbstractContainerBox block) {
			if ((block.getParams().element == null || block.getParams().element.equals(owner.element))
					&& block.getContainer() instanceof FlowContainer content) {
				// The wrapper of a flex or grid item, or the formatting context of an absolutely positioned container
				final boolean[] shows = { false };
				content.forEachInFlow(inner -> shows[0] |= fill(copy, inner, owner));
				return shows[0];
			}
			if (!isFull(block.getBlockParams().size, flow)) {
				return false;
			}
			final AbsoluteBlockBox inner = copy(block, block.getBlockParams(), at(corner.toInsets()));
			if (inner != null) {
				copy.addAbsolute(inner, 0, 0);
			}
			return inner != null;
		}
		// Lines: the picture is an inline image
		final boolean[] shows = { false };
		child.forEachAssignmentChild(inner -> {
			if (inner instanceof IAbsoluteBox absolute) {
				shows[0] |= add(copy, next(unplaced(absolute), flow));
			} else {
				shows[0] |= fill(copy, inner, owner);
			}
		});
		return shows[0];
	}
}
