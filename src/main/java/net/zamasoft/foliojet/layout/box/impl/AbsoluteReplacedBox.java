package net.zamasoft.foliojet.layout.box.impl;

import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.IFramedBox;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.Pos;
import net.zamasoft.foliojet.layout.box.params.ReplacedParams;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.foliojet.layout.sizing.AbsoluteSizing;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * Implementation of an image box.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: AbsoluteReplacedBox.java 1561 2018-07-04 11:44:21Z miyabe $
 */
public class AbsoluteReplacedBox extends AbstractReplacedBox implements IAbsoluteBox {
	protected final AbsolutePos pos;

	public AbsoluteReplacedBox(final ReplacedParams params, final AbsolutePos pos) {
		super(params);
		this.pos = pos;
	}

	public final Pos getPos() {
		return this.pos;
	}

	public final AbsolutePos getAbsolutePos() {
		return this.pos;
	}

	private AbstractBlockBox tableBlock;

	public final AbstractBlockBox getTableBlock() {
		return this.tableBlock;
	}

	public final void setTableBlock(final AbstractBlockBox tableBlock) {
		this.tableBlock = tableBlock;
	}

	public final void finishLayoutSelf(IFramedBox containerBox) {
		//
		// ■ Calculate width and height
		//
		double cWidth = containerBox.getInnerWidth() + containerBox.getFrame().padding.getFrameWidth();
		double cHeight = containerBox.getInnerHeight() + containerBox.getFrame().padding.getFrameHeight();

		final Params container = containerBox.getParams();
		final AbsoluteSizing.Axis horizontalAxis = AbsoluteSizing.Axis.of(container, true);
		final AbsoluteSizing.Axis verticalAxis = AbsoluteSizing.Axis.of(container, false);

		// Percentages of the margins and padding are of the containing block's size along its own lines
		// (2026-12-24: they kept what the line of the static position gave when the box was registered).
		this.calculateFrame(horizontalAxis.block() ? cHeight : cWidth);
		this.calculateSize(cWidth, cHeight, cWidth, cHeight);
		Insets margin = this.frame.frame.margin;
		AbsoluteInsets amargin = this.frame.margin;

		//
		// ■ Calculate the position and the auto margins: the rule of AbsoluteBlockBox for a size already known
		// (2026-12-24: the copy here counted margin-top twice from bottom, centred a box too wide for two auto
		// margins and always kept the left and top insets of an over-constrained box).
		//
		final AbsoluteSizing.Result horizontal = AbsoluteSizing.place(cWidth, this.width,
				LayoutUtils.computeInsetsLeft(this.pos.location, cWidth),
				LayoutUtils.computeInsetsRight(this.pos.location, cWidth),
				margin.getLeftType() == LengthType.AUTO ? LayoutUtils.NONE : amargin.left,
				margin.getRightType() == LengthType.AUTO ? LayoutUtils.NONE : amargin.right,
				this.frame.getBorderWidth(), horizontalAxis);
		this.offsetX = horizontal.insetStart();
		amargin.left = horizontal.marginStart();
		amargin.right = horizontal.marginEnd();

		final AbsoluteSizing.Result vertical = AbsoluteSizing.place(cHeight, this.height,
				LayoutUtils.computeInsetsTop(this.pos.location, cHeight),
				LayoutUtils.computeInsetsBottom(this.pos.location, cHeight),
				margin.getTopType() == LengthType.AUTO ? LayoutUtils.NONE : amargin.top,
				margin.getBottomType() == LengthType.AUTO ? LayoutUtils.NONE : amargin.bottom,
				this.frame.getBorderHeight(), verticalAxis);
		this.offsetY = vertical.insetStart();
		amargin.top = vertical.marginStart();
		amargin.bottom = vertical.marginEnd();

		assert !LayoutUtils.isNone(this.width);
		assert !LayoutUtils.isNone(this.height);
		assert !LayoutUtils.isNone(this.offsetX) : "Undefined offsetX";
		assert !LayoutUtils.isNone(this.offsetY) : "Undefined offsetY";
	}

}
