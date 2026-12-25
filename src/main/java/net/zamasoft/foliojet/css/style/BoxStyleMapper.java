package net.zamasoft.foliojet.css.style;

import net.zamasoft.foliojet.layout.box.params.Fiducial;
import net.zamasoft.foliojet.layout.box.params.FlexContentAlignment;

import net.zamasoft.foliojet.layout.box.params.AutoPosition;

import net.zamasoft.foliojet.layout.box.params.RowGroupType;

import net.zamasoft.foliojet.layout.box.params.CaptionSideMode;

import net.zamasoft.foliojet.layout.box.params.Align;

import net.zamasoft.foliojet.layout.box.params.FloatSide;

import net.zamasoft.foliojet.layout.box.params.OverflowMode;

import net.zamasoft.foliojet.layout.box.params.PageBreakMode;



import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.List;

import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.Declaration;
import net.zamasoft.foliojet.css.StyleContext;
import net.zamasoft.foliojet.css.lang.LanguageProfile;
import net.zamasoft.foliojet.css.lang.LanguageProfileBundle;
import net.zamasoft.foliojet.css.lang.WordHyphenatorBundle;
import net.zamasoft.foliojet.css.util.BoxValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.AttrValue;
import net.zamasoft.foliojet.css.value.CSSFloatValue;
import net.zamasoft.foliojet.css.value.CaptionSideValue;
import net.zamasoft.foliojet.css.value.CalcLengthValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.css3.WordBreakValue;
import net.zamasoft.foliojet.css.value.PageBreakValue;
import net.zamasoft.foliojet.css.value.PaintValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.PositionValue;
import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.css.value.StringValue;
import net.zamasoft.foliojet.css.value.URIValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.VisibilityValue;
import net.zamasoft.foliojet.css.value.ext.CSSJRubyValue;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundAttachment;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundColor;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundImage;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundPosition;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundRepeat;
import net.zamasoft.foliojet.css.impl.property.table.BorderCollapse;
import net.zamasoft.foliojet.css.impl.property.table.BorderSpacing;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.impl.property.box.CSSFloat;
import net.zamasoft.foliojet.css.impl.property.box.CSSPosition;
import net.zamasoft.foliojet.css.impl.property.table.CaptionSide;
import net.zamasoft.foliojet.css.impl.property.box.Clear;
import net.zamasoft.foliojet.css.impl.property.text.Direction;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.table.EmptyCells;
import net.zamasoft.foliojet.css.impl.property.box.Height;
import net.zamasoft.foliojet.css.impl.property.text.HyphenateCharacter;
import net.zamasoft.foliojet.css.impl.property.text.Hyphens;
import net.zamasoft.foliojet.css.impl.property.text.LetterSpacing;
import net.zamasoft.foliojet.css.impl.property.font.LineHeight;
import net.zamasoft.foliojet.css.impl.property.box.MaxHeight;
import net.zamasoft.foliojet.css.impl.property.box.MaxWidth;
import net.zamasoft.foliojet.css.impl.property.box.MinHeight;
import net.zamasoft.foliojet.css.impl.property.box.MinWidth;
import net.zamasoft.foliojet.css.impl.property.page.Orphans;
import net.zamasoft.foliojet.css.impl.property.box.MaskImage;
import net.zamasoft.foliojet.css.impl.property.box.MixBlendMode;
import net.zamasoft.foliojet.css.impl.property.box.Overflow;
import net.zamasoft.foliojet.css.impl.property.page.PageBreakAfter;
import net.zamasoft.foliojet.css.impl.property.page.PageBreakBefore;
import net.zamasoft.foliojet.css.impl.property.page.PageBreakInside;
import net.zamasoft.foliojet.css.impl.property.table.TableLayout;
import net.zamasoft.foliojet.css.impl.property.text.TextAlign;
import net.zamasoft.foliojet.css.impl.property.text.TextDecoration;
import net.zamasoft.foliojet.css.impl.property.text.TextIndent;
import net.zamasoft.foliojet.css.impl.property.text.TextTransform;
import net.zamasoft.foliojet.css.impl.property.box.VerticalAlign;
import net.zamasoft.foliojet.css.impl.property.box.Visibility;
import net.zamasoft.foliojet.css.impl.property.text.WhiteSpace;
import net.zamasoft.foliojet.css.impl.property.page.Widows;
import net.zamasoft.foliojet.css.impl.property.box.Width;
import net.zamasoft.foliojet.css.impl.property.text.WordSpacing;
import net.zamasoft.foliojet.css.impl.property.box.ZIndex;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundBlendMode;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundClip;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundOrigin;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundSize;
import net.zamasoft.foliojet.css.impl.property.text.BlockFlow;
import net.zamasoft.foliojet.css.impl.property.box.BoxSizing;
import net.zamasoft.foliojet.css.impl.property.box.ObjectFit;
import net.zamasoft.foliojet.css.impl.property.box.ObjectPosition;
import net.zamasoft.foliojet.css.impl.property.column.ColumnCount;
import net.zamasoft.foliojet.css.impl.property.column.ColumnFill;
import net.zamasoft.foliojet.css.impl.property.column.ColumnGap;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleColor;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleStyle;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleWidth;
import net.zamasoft.foliojet.css.impl.property.column.ColumnSpan;
import net.zamasoft.foliojet.css.impl.property.column.ColumnWidth;
import net.zamasoft.foliojet.css.impl.property.box.Opacity;
import net.zamasoft.foliojet.css.impl.property.text.PaintOrder;
import net.zamasoft.foliojet.css.impl.property.text.TextAlignLast;
import net.zamasoft.foliojet.css.impl.property.text.TextFillColor;
import net.zamasoft.foliojet.css.impl.property.text.TextShadow;
import net.zamasoft.foliojet.css.impl.property.text.TextStrokeColor;
import net.zamasoft.foliojet.css.impl.property.text.TextStrokeWidth;
import net.zamasoft.foliojet.css.impl.property.box.Transform;
import net.zamasoft.foliojet.css.impl.property.box.TransformOrigin;
import net.zamasoft.foliojet.css.impl.property.text.TextWrapStyle;
import net.zamasoft.foliojet.css.impl.property.text.WordWrap;
import net.zamasoft.foliojet.css.impl.property.ext.CSSJRuby;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.params.LayoutFontStyle;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.AbstractLineParams;
import net.zamasoft.foliojet.layout.box.params.AbstractStaticPos;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.box.params.Background;
import net.zamasoft.foliojet.layout.box.params.BackgroundFit;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Border;
import net.zamasoft.foliojet.layout.box.params.Columns;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.FirstLineParams;
import net.zamasoft.foliojet.layout.box.params.FloatPos;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.InlineParams;
import net.zamasoft.foliojet.layout.box.params.InlinePos;
import net.zamasoft.foliojet.layout.box.params.InnerTableParams;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.Offset;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.RectBorder;
import net.zamasoft.foliojet.layout.box.params.RectBorder.Radius;
import net.zamasoft.foliojet.layout.box.params.RectFrame;
import net.zamasoft.foliojet.layout.box.params.ReplacedParams;
import net.zamasoft.foliojet.layout.box.params.TableCaptionPos;
import net.zamasoft.foliojet.layout.box.params.TableCellPos;
import net.zamasoft.foliojet.layout.box.params.TableColumnPos;
import net.zamasoft.foliojet.layout.box.params.TableParams;
import net.zamasoft.foliojet.layout.box.params.TableRowGroupPos;
import net.zamasoft.foliojet.layout.box.params.TableRowPos;

import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.props.UAProps;
import net.zamasoft.foliojet.xml.vocab.XHTML;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.paint.BlendMode;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.impl.property.border.BorderWidth;
import net.zamasoft.foliojet.css.impl.property.border.BorderStyle;
import net.zamasoft.foliojet.css.impl.property.border.BorderRadius;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.border.BorderColor;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.border.Corner;
import net.zamasoft.foliojet.css.impl.property.box.Side;
import net.zamasoft.foliojet.ua.AbsoluteFontSize;

/**
 * Maps computed CSS values to Params / Pos / RectFrame / Background / RectBorder
 * (split out of StyleBuilder on 2026-07-30).
 *
 * <p>
 * Holds no state (only ua/styleContext references). Receives the call-time context
 * (currentStyle/rightSide/inBody) as arguments.
 * </p>
 */
final class BoxStyleMapper {
	/**
	 * Upper bound for {@code colspan}, as defined by the HTML Standard (matching browsers).
	 *
	 * <p>
	 * Without a bound, one cell with {@code colspan="2147483647"} makes
	 * {@code IncrementalTableBuilder} add about 2.1 billion entries, exhausting memory
	 * before completion (2026-07-25).
	 * Negative, zero, and nonnumeric values were already normalized, but <b>huge positive
	 * values alone passed through</b>. Align the bound with the HTML Standard under the
	 * criterion of whether an equivalent exists in worldwide standards.
	 * </p>
	 */
	private static final int MAX_COLSPAN = 1000;

	/**
	 * Upper bound for {@code rowspan}, as defined by the HTML Standard (matching browsers).
	 *
	 * <p>
	 * Without a bound, {@code rowspan="2147483647"} makes
	 * {@code borderRow + rowspan - 1} in {@code CollapsedBorderRules.streamSpacing}
	 * <b>overflow int to a negative value</b>, causing {@code IndexOutOfBoundsException}
	 * in {@code List.get(negative value)} (2026-07-25).
	 * </p>
	 */
	private static final int MAX_ROWSPAN = 65534;

	/**
	 * Upper bound for the {@code span} of {@code <col>} and {@code <colgroup>}, as defined by the HTML Standard.
	 *
	 * <p>
	 * The table builders allocate one column entry per spanned column, so without a bound
	 * {@code <col span="2147483647">} asks for an array of that length and the conversion ends with
	 * {@code OutOfMemoryError}.
	 * </p>
	 */
	private static final int MAX_COLUMN_SPAN = 1000;

	private final UserAgent ua;
	private final StyleContext styleContext;

	BoxStyleMapper(final UserAgent ua, final StyleContext styleContext) {
		this.ua = ua;
		this.styleContext = styleContext;
	}

	/**
	 * Sets up positioning that permits relative positioning.
	 *
	 * @param pos
	 * @param style
	 */
	void setupStaticPos(final AbstractStaticPos pos, final CSSStyle style) {
		final byte position = CSSPosition.get(style);
		if (position == PositionValue.STICKY) {
			pos.offset = Offset.ZERO_OFFSET;
		} else if (position != PositionValue.STATIC) {
			pos.offset = this.createRelativeOffset(style);
		}
		// Named pages: carry the used value of page (nearest non-auto ancestor)
		// to block-level positioning (input for page-name boundary detection).
		if (pos instanceof net.zamasoft.foliojet.layout.box.params.AbstractBlockLevelPos blockLevel) {
			blockLevel.pageName = net.zamasoft.foliojet.css.impl.property.page.PageProperty.getUsed(style);
		}
	}

	/**
	 * Sets up inline positioning.
	 *
	 * @param pos
	 * @param style
	 */
	void setupInlinePos(InlinePos pos, CSSStyle style) {
		this.setupStaticPos(pos, style);
		pos.verticalAlign = VerticalAlign.getForInline(style);
		pos.lineHeight = LineHeight.get(style);
	}

	/**
	 * Sets up absolute positioning.
	 *
	 * @param pos
	 * @param style
	 */
	void setupAbsolutePos(AbsolutePos pos, CSSStyle style) {
		Value top = Inset.get(style, Side.TOP);
		Value right = Inset.get(style, Side.RIGHT);
		Value bottom = Inset.get(style, Side.BOTTOM);
		Value left = Inset.get(style, Side.LEFT);
		pos.location = BoxValueUtils.toInsets(top, right, bottom, left);
		final boolean item = StaticAlignment.set(pos, style);

		switch (CSSPosition.get(style)) {
		case PositionValue.FIXED:
			if (!hasFixedHoldingAncestor(style)) {
				pos.fiducial = Fiducial.ALL_PAGE;
				pos.autoPosition = AutoPosition.BLOCK;
				break;
			}
			pos.fixedInContext = true;
			// An ancestor with a transform is the containing block of a fixed-position descendant (CSS Transforms 1
			// §2): the box is positioned in it as an absolutely positioned one, once, not on every page against the
			// paper. Until 2026-11-25 it was fixed to the paper, so a submenu of an off-canvas navigation drawer
			// (`position:fixed; transform:translateX(100%)`, go.dev) was drawn on every page over the text, while the
			// drawer itself was moved off the paper (a test with real web documents, copperpdf4
			// docs/history/2026-11-25-realweb-test.md). An ancestor with a clip-path is taken the same way
			// (2026-11-26): the clip-path clips the fixed-position box too (Chrome), and positioned as an absolute one
			// the box is drawn inside the clip. Fixed to the paper, the image of a "fixed" banner of Shopify's Dawn
			// theme (`clip-path: inset(0)` around an img of `position:fixed; height:100vh`) covered the page.
			// fall through
		case PositionValue.ABSOLUTE:
			pos.fiducial = Fiducial.CONTEXT;
			switch (Display.get(style)) {
			case DisplayValue.INLINE_BLOCK:
			case DisplayValue.INLINE_TABLE:
				// (a child of a flex or grid container is a block)
				pos.autoPosition = item ? AutoPosition.BLOCK : AutoPosition.INLINE;
				break;

			default:
				// The display of an absolutely positioned element is blockified (CSS Display 3
				// §2.7). All values except inline-block/inline-table reach here, and the static
				// position is determined as a block.
				// **Enumerating known values and throwing for the rest caused crashes whenever
				// a display value was added later** (discovered on 2026-08-02 in a real document
				// with position:absolute + display:flex).
				// Replace enumeration with the blockification rule itself.
				pos.autoPosition = AutoPosition.BLOCK;
				break;
			}
			// A relatively positioned inline is the containing block of a block-level absolute box in it only on the
			// inline route: the block route registers the box with the flow, which reaches the block ancestors alone,
			// so a positioned ::before { display: block; inset: ... } of a highlighted word (Tailwind CSS's
			// before:block before:absolute) was sized and placed on the whole page (2026-12-07). The route also
			// decides the static position, so this is taken only when neither axis uses it.
			if (pos.autoPosition == AutoPosition.BLOCK && CSSPosition.get(style) == PositionValue.ABSOLUTE
					&& (pos.location.getTopType() != LengthType.AUTO || pos.location.getBottomType() != LengthType.AUTO)
					&& (pos.location.getLeftType() != LengthType.AUTO || pos.location.getRightType() != LengthType.AUTO)
					&& isInRelativeInline(style)) {
				pos.autoPosition = AutoPosition.INLINE;
			}
			pos.inlineContainingBlock = pos.autoPosition == AutoPosition.INLINE
					&& CSSPosition.get(style) == PositionValue.ABSOLUTE && isInRelativeInline(style);
			break;
		}
	}

	/**
	 * Whether the nearest positioned ancestor is a relatively positioned inline reached through inlines only (an
	 * absolutely positioned inline has become an inline-block and does not count).
	 */
	private static boolean isInRelativeInline(final CSSStyle style) {
		for (CSSStyle s = style.getParentStyle(); s != null; s = s.getParentStyle()) {
			if (Display.get(s) != DisplayValue.INLINE) {
				return false;
			}
			final byte position = CSSPosition.get(s);
			if (position != PositionValue.STATIC) {
				return position == PositionValue.RELATIVE;
			}
		}
		return false;
	}

	/**
	 * Whether an ancestor has a transform ({@code transform} other than {@code none}, or {@code translate},
	 * {@code rotate} or {@code scale}), which makes it the containing block of fixed-position descendants, or a
	 * {@code clip-path}, which clips them.
	 */
	private static boolean hasFixedHoldingAncestor(final CSSStyle style) {
		for (CSSStyle s = style.getParentStyle(); s != null; s = s.getParentStyle()) {
			if (net.zamasoft.foliojet.css.impl.property.box.ClipPath
					.get(s) instanceof net.zamasoft.foliojet.css.impl.property.box.ClipPath.ClipPathValue
					|| !((net.zamasoft.foliojet.css.value.css3.TransformValue) s.get(Transform.INFO)).isStill()
					|| !net.zamasoft.foliojet.css.impl.property.box.Translate.get(s).isStill()
					|| !net.zamasoft.foliojet.css.impl.property.box.Rotate.get(s).isStill()
					|| !net.zamasoft.foliojet.css.impl.property.box.Scale.get(s).isStill()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Sets up normal flow positioning.
	 *
	 * @param pos
	 * @param style
	 */
	void setupFlowPos(FlowPos pos, CSSStyle style, boolean rightSide) {
		this.setupStaticPos(pos, style);
		pos.clear = Clear.get(style);
		pos.pageBreakBefore = this.toPageBreak(PageBreakBefore.get(style), rightSide);
		pos.pageBreakAfter = this.toPageBreak(PageBreakAfter.get(style), rightSide);
		pos.columnSpan = ColumnSpan.get(style);
		final int order = net.zamasoft.foliojet.css.impl.property.flex.OrderProperty.get(style);
		// Grid and flex share order and each keep a singleton for the default item settings.
		pos.gridItem = net.zamasoft.foliojet.layout.box.params.GridItemSpec.of(
				net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.COLUMN_START),
				net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.COLUMN_END),
				net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.ROW_START),
				net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.ROW_END),
				toBoxAlignment(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.JUSTIFY_SELF)),
				toBoxAlignment(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_SELF)), order);
		// Flex: three flex values + whether min is auto, to restore automatic minimum
		// size, plus align-self and order (read only when becoming a direct Flex item; share
		// a singleton for all defaults).
		pos.flexItem = net.zamasoft.foliojet.layout.box.params.FlexItemSpec.of(
				net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.get(style,
						net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.GROW),
				net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.get(style,
						net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.SHRINK),
				net.zamasoft.foliojet.css.impl.property.flex.FlexBasisProperty.get(style),
				toFlexItemAlignment(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_SELF),
						net.zamasoft.foliojet.layout.box.params.BoxAlignment.AUTO),
				// 2026-12-24: the value alone decides (auto is the initial value too). Asking "was it declared"
				// took min-width: initial, unset and all: unset for a length, and the item shrank below its content.
				order, net.zamasoft.foliojet.css.impl.property.box.LogicalSide.minSizeIsAuto(style, false),
				net.zamasoft.foliojet.css.impl.property.box.LogicalSide.minSizeIsAuto(style, true));
	}

	/**
	 * Sets up float positioning.
	 *
	 * @param pos
	 * @param style
	 */
	void setupFloatPos(FloatPos pos, CSSStyle style, boolean rightSide) {
		this.setupStaticPos(pos, style);
		byte floating = CSSFloat.get(style);
		switch (floating) {
		case CSSFloatValue.LEFT:
		case CSSFloatValue.START:
			pos.floating = FloatSide.START;
			break;

		case CSSFloatValue.RIGHT:
		case CSSFloatValue.END:
			pos.floating = FloatSide.END;
			break;

		default:
			throw new IllegalStateException();
		}
		pos.clear = Clear.get(style);
		pos.pageBreakBefore = this.toPageBreak(PageBreakBefore.get(style), rightSide);
		pos.pageBreakAfter = this.toPageBreak(PageBreakAfter.get(style), rightSide);
		// shape-outside (css-shapes-1, 2026-08-29). Applies only to left/right floats
		// (footnotes and page floats use other Pos types and do not reach here).
		pos.shapeOutside = net.zamasoft.foliojet.css.impl.property.box.ShapeOutside.toParams(style);
	}

	/**
	 * Sets up Grid container parameters.
	 */
	void setupGridParams(net.zamasoft.foliojet.layout.box.params.GridParams params, CSSStyle style,
			CSSStyle parentStyle, boolean inBody, PageSequence pageSequence) {
		this.setupBlockParams(params, style, parentStyle, inBody, pageSequence);
		final net.zamasoft.foliojet.css.value.GridTrackListValue columns = net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks
				.getColumns(style);
		final net.zamasoft.foliojet.css.value.GridTrackListValue rows = net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks
				.getRows(style);
		params.templateColumns = columns.getTracks();
		params.templateRows = rows.getTracks();
		// 2026-08-29: line names, areas, implicit tracks, auto-flow
		params.columnLineNames = columns.getLineNames();
		params.rowLineNames = rows.getLineNames();
		// subgrid (css-grid-2, 2026-08-29): tracks are empty; carry only the line-name sequence
		params.columnsSubgrid = columns.isSubgrid();
		params.rowsSubgrid = rows.isSubgrid();
		params.templateAreas = net.zamasoft.foliojet.css.impl.property.grid.GridTemplateAreas.get(style);
		params.autoColumns = net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks
				.get(style, net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks.AUTO_COLUMNS).getTracks();
		params.autoRows = net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks
				.get(style, net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks.AUTO_ROWS).getTracks();
		final net.zamasoft.foliojet.css.value.GridAutoFlowValue autoFlow = net.zamasoft.foliojet.css.impl.property.grid.GridAutoFlow
				.get(style);
		params.autoFlowColumn = autoFlow.isColumn();
		params.autoFlowDense = autoFlow.isDense();
		params.rowGap = net.zamasoft.foliojet.css.impl.property.grid.RowGap.get(style);
		params.rowGapNormal = net.zamasoft.foliojet.css.impl.property.grid.RowGap.isNormal(style);
		params.columnGap = net.zamasoft.foliojet.css.impl.property.column.ColumnGap.getForGrid(style);
		params.columnGapRatio = net.zamasoft.foliojet.css.impl.property.column.ColumnGap.getRatio(style);
		params.columnGapNormal = net.zamasoft.foliojet.css.impl.property.column.ColumnGap.isNormal(style);
		// Four container alignment values (resolve used values at bind time for replay determinism)
		params.justifyItems = toBoxAlignment(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty
				.get(style, net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.JUSTIFY_ITEMS));
		params.alignItems = toBoxAlignment(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty
				.get(style, net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_ITEMS));
		params.justifyContent = toBoxAlignment(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty
				.get(style, net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.JUSTIFY_CONTENT));
		params.alignContent = toBoxAlignment(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty
				.get(style, net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_CONTENT));
	}

	void setupFlexParams(net.zamasoft.foliojet.layout.box.params.FlexParams params, CSSStyle style,
			CSSStyle parentStyle, boolean inBody, PageSequence pageSequence) {
		this.setupBlockParams(params, style, parentStyle, inBody, pageSequence);
		// Direction/wrap
		params.flexDirection = switch (net.zamasoft.foliojet.css.impl.property.flex.FlexDirectionProperty.get(style)) {
		case ROW -> net.zamasoft.foliojet.layout.box.params.FlexDirection.ROW;
		case ROW_REVERSE -> net.zamasoft.foliojet.layout.box.params.FlexDirection.ROW_REVERSE;
		case COLUMN -> net.zamasoft.foliojet.layout.box.params.FlexDirection.COLUMN;
		case COLUMN_REVERSE -> net.zamasoft.foliojet.layout.box.params.FlexDirection.COLUMN_REVERSE;
		};
		params.flexWrap = switch (net.zamasoft.foliojet.css.impl.property.flex.FlexWrapProperty.get(style)) {
		case NOWRAP -> net.zamasoft.foliojet.layout.box.params.FlexWrap.NOWRAP;
		case WRAP -> net.zamasoft.foliojet.layout.box.params.FlexWrap.WRAP;
		case WRAP_REVERSE -> net.zamasoft.foliojet.layout.box.params.FlexWrap.WRAP_REVERSE;
		};
		// Share row-gap/column-gap with Grid (including the gap shorthand)
		params.rowGap = net.zamasoft.foliojet.css.impl.property.grid.RowGap.get(style);
		params.columnGap = net.zamasoft.foliojet.css.impl.property.column.ColumnGap.getForGrid(style);
		params.columnGapRatio = net.zamasoft.foliojet.css.impl.property.column.ColumnGap.getRatio(style);
		// Alignment (properties shared with Grid; Flex defaults: align-items=stretch,
		// content properties=normal)
		params.justifyContent = toFlexJustify(
				net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.JUSTIFY_CONTENT),
				params.flexDirection.isReverse(), params.flexDirection.isRow() && !params.flow.isVertical()
						&& params.direction == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL);
		params.alignItems = toFlexItemAlignment(
				net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_ITEMS),
				net.zamasoft.foliojet.layout.box.params.BoxAlignment.STRETCH);
		// In rv3/c4b wrap-reverse places flex-end at the physical start of the cross axis (2026-12-20).
		final var content = net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.get(style,
				net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_CONTENT);
		params.alignContent = toFlexContentAlignment(content,
				params.flexWrap == net.zamasoft.foliojet.layout.box.params.FlexWrap.WRAP_REVERSE, false);
		// A page-axis size not of an absolute length that is definite all the same, from the styles alone so that
		// recording and replay agree (2026-12-11, PageDefinite; FlexBuilderLifecycle.retainsIndefiniteColumn)
		params.pageDefiniteByStyle = params.size
				.getPageType(params.flow) != net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE
				&& PageDefinite.definite(style);
	}

	/**
	 * Flex mapping for justify-content. On a reversed main axis,
	 * flex-start/normal/stretch (all equivalent to flex-start) map to physical END.
	 * Plain start/end follow the writing direction and are not reversed (start and flex-start
	 * cannot be treated as equivalent).
	 */
	private static FlexContentAlignment toFlexJustify(
			final net.zamasoft.foliojet.css.value.BoxAlignmentValue value, final boolean reversed, final boolean rtl) {
		final FlexContentAlignment alignment = toFlexContentAlignment(value, reversed, rtl);
		if (reversed && (alignment == FlexContentAlignment.NORMAL || alignment == FlexContentAlignment.STRETCH)) {
			return FlexContentAlignment.END;
		}
		return alignment;
	}

	/** Reverse flex-relative edges before applying the safe overflow fallback on either axis. */
	private static FlexContentAlignment toFlexContentAlignment(
			final net.zamasoft.foliojet.css.value.BoxAlignmentValue value, final boolean reversed, final boolean rtl) {
		return switch (value) {
		case AUTO, NORMAL -> FlexContentAlignment.NORMAL;
		case FLEX_START -> reversed ? FlexContentAlignment.END : FlexContentAlignment.START;
		case FLEX_END -> reversed ? FlexContentAlignment.START : FlexContentAlignment.END;
		case SAFE_FLEX_START -> reversed ? FlexContentAlignment.SAFE_END : FlexContentAlignment.START;
		case SAFE_FLEX_END -> reversed ? FlexContentAlignment.START : FlexContentAlignment.SAFE_END;
		// FlexBuilder mirrors horizontal RTL rows after distribution, including row-reverse.
		case LEFT -> rtl ? FlexContentAlignment.END : FlexContentAlignment.START;
		case SAFE_LEFT -> rtl ? FlexContentAlignment.SAFE_END : FlexContentAlignment.START;
		case RIGHT -> rtl ? FlexContentAlignment.START : FlexContentAlignment.END;
		case SAFE_RIGHT -> rtl ? FlexContentAlignment.START : FlexContentAlignment.SAFE_END;
		case START, SAFE_START -> FlexContentAlignment.START;
		case END -> FlexContentAlignment.END;
		case SAFE_END -> FlexContentAlignment.SAFE_END;
		case CENTER -> FlexContentAlignment.CENTER;
		case SAFE_CENTER -> FlexContentAlignment.SAFE_CENTER;
		case STRETCH -> FlexContentAlignment.STRETCH;
		case SPACE_BETWEEN -> FlexContentAlignment.SPACE_BETWEEN;
		case SPACE_AROUND -> FlexContentAlignment.SPACE_AROUND;
		case SPACE_EVENLY -> FlexContentAlignment.SPACE_EVENLY;
		};
	}

	/** Flex mapping for self-alignment values (normal to the contextual default, flex-start/end to start/end). */
	private static net.zamasoft.foliojet.layout.box.params.BoxAlignment toFlexItemAlignment(
			final net.zamasoft.foliojet.css.value.BoxAlignmentValue value,
			final net.zamasoft.foliojet.layout.box.params.BoxAlignment normal) {
		return switch (value) {
		case AUTO -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.AUTO;
		case NORMAL -> normal;
		case SAFE_END, SAFE_FLEX_END -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.SAFE_END;
		case SAFE_CENTER -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.SAFE_CENTER;
		case FLEX_START, START, SAFE_START -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.START;
		case FLEX_END, END -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.END;
		case CENTER -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.CENTER;
		case STRETCH -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.STRETCH;
		default -> normal;
		};
	}

	/** CSS values to layout values (matching names). */
	private static net.zamasoft.foliojet.layout.box.params.BoxAlignment toBoxAlignment(
			final net.zamasoft.foliojet.css.value.BoxAlignmentValue value) {
		// Grid fallback for the flex values: flex-start/end map to start/end;
		// space-* falls back to NORMAL because Grid does not support it (CSS properties
		// are display-independent and also reach Grid).
		return switch (value) {
		case FLEX_START, SAFE_START, SAFE_FLEX_START, LEFT, SAFE_LEFT -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.START;
		case FLEX_END, SAFE_END, SAFE_FLEX_END, RIGHT, SAFE_RIGHT -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.END;
		case SAFE_CENTER -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.CENTER;
		case SPACE_BETWEEN, SPACE_AROUND, SPACE_EVENLY ->
			net.zamasoft.foliojet.layout.box.params.BoxAlignment.NORMAL;
		default -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.valueOf(value.name());
		};
	}

	/**
	 * Computed values of {@code bookmark-level} and {@code bookmark-label} (2026-10-04).
	 * Null if both are defaults. Resolves {@code attr()} from element attributes here;
	 * leaves {@code content()} as a null component (element text at bookmark creation time).
	 * Counters and the parts of {@code content()} are filled in after the element's counter-increment
	 * ({@code StyleEventMachine.applyBookmarkLabel}, 2026-10-23).
	 */
	private static net.zamasoft.foliojet.layout.box.params.BookmarkSpec bookmark(final CSSStyle style) {
		final CSSElement ce = style.getCSSElement();
		if (ce == null || ce.isPseudoElement()) {
			return null;
		}
		final int level = net.zamasoft.foliojet.css.impl.property.content.BookmarkLevel.get(style);
		final Value[] parts = net.zamasoft.foliojet.css.impl.property.content.BookmarkLabel.get(style);
		if (level == net.zamasoft.foliojet.layout.box.params.BookmarkSpec.LEVEL_AUTO && parts == null) {
			return null;
		}
		Object[] label = null;
		if (parts != null) {
			// Shared with the style: applyBookmarkLabel fills in the rest after the box is made (CSSStyle.bookmarkLabel).
			label = style.bookmarkLabel;
			if (label == null) {
				label = style.bookmarkLabel = new Object[parts.length];
				for (int i = 0; i < parts.length; ++i) {
					final Value part = parts[i];
					if (part instanceof net.zamasoft.foliojet.css.value.StringValue str) {
						label[i] = str.getString();
					} else if (part instanceof net.zamasoft.foliojet.css.value.AttrValue attr) {
						final String value = ce.atts == null ? null : ce.atts.getValue(attr.getName());
						label[i] = value == null ? "" : value;
					}
					// content(), counters: leave null (applyBookmarkLabel)
				}
			}
		}
		return new net.zamasoft.foliojet.layout.box.params.BookmarkSpec(level, label);
	}

	void setupParams(Params params, CSSStyle style) {
		params.element = style.getCSSElement();
		params.footnoteId = style.footnoteId;
		params.bookmark = bookmark(style);
		if (Visibility.get(style) == VisibilityValue.VISIBLE) {
			params.opacity = Opacity.get(style);
		} else {
			params.opacity = 0f;
		}
		final var blend = MixBlendMode.getValue(style);
		params.blendMode = blend.fallback();
		params.inheritedBlendMode = blend.mode() != blend.fallback();
		params.filter = net.zamasoft.foliojet.css.impl.property.box.Filter.get(style);
		this.setupTransform(params, style);
		params.transformOrigin = TransformOrigin.get(style);
		params.zoom = net.zamasoft.foliojet.css.impl.property.box.Zoom.get(style);
		params.zIndexType = ZIndex.getType(style);
		if (params.zIndexType == Params.Z_INDEX_SPECIFIED) {
			params.zIndexValue = ZIndex.getValue(style);
		} else if (params.filter.own().needsGroup() || blend.mode() != BlendMode.NORMAL) {
			// Filters and non-normal blend modes create a stacking context even on static boxes (2026-12-20).
			params.zIndexType = Params.Z_INDEX_SPECIFIED;
			params.zIndexValue = 0;
		} else if ((net.zamasoft.foliojet.css.impl.property.box.Isolation.isIsolate(style)
				|| !(params instanceof InlineParams) && isPaintedApart(style)) && !isTablePart(style)) {
			// compositing-1 §3: isolation: isolate creates a stacking context (see Isolation). Not on a cell, row or
			// row group, whose floats are drawn outside their own drawer: they went behind the cell's background
			// (codex review, 2026-12-09)
			params.zIndexType = Params.Z_INDEX_SPECIFIED;
			params.zIndexValue = 0;
		}
	}

	/**
	 * Whether the element has a transform, an opacity or a clip-path of its own, which make a stacking context: it is
	 * painted over the positioned boxes before it (2026-12-25, measured round 95, labusinessjournal.com: the theme puts a
	 * white absolute layer in front of each block and raises the block's contents with {@code transform: translateZ(0)};
	 * they were behind the layer). Inline boxes are left out: a transform does not apply to them, and their text stays
	 * with the line.
	 */
	private static boolean isPaintedApart(final CSSStyle style) {
		final net.zamasoft.foliojet.css.value.css3.TransformValue none = net.zamasoft.foliojet.css.value.css3.TransformValue.IDENTITY_TRANSFORM_VALUE;
		final CSSStyle parent = style.getParentStyle();
		return style.get(Transform.INFO) != none
				|| net.zamasoft.foliojet.css.impl.property.box.Translate.get(style) != none
				|| net.zamasoft.foliojet.css.impl.property.box.Rotate.get(style) != none
				|| net.zamasoft.foliojet.css.impl.property.box.Scale.get(style) != none
				|| Opacity.get(style) < (parent == null ? 1 : Opacity.get(parent))
				|| net.zamasoft.foliojet.css.impl.property.box.ClipPath
						.get(style) instanceof net.zamasoft.foliojet.css.impl.property.box.ClipPath.ClipPathValue;
	}

	private static boolean isTablePart(final CSSStyle style) {
		final byte display = Display.get(style);
		return display == DisplayValue.TABLE_CELL || display == DisplayValue.TABLE_ROW
				|| DisplayValue.isRowGroup(display);
	}

	/**
	 * Composes individual transform properties and {@code transform} (css-transforms-2
	 * §7.3, 2026-08-29). Order: translate → rotate → scale → transform,
	 * i.e. matrix P·M (P=T·R·S; M is {@code transform}).
	 *
	 * <p>
	 * The percentage components of {@code transform} (four W/H coefficients,
	 * {@code TransformValue}) are a translation added outside M, so premultiplication by P
	 * maps them through P_lin (P·(M+v) = P·M + P_lin·v).
	 * T is a pure translation, so P_lin = R·S. The percentages in {@code translate}
	 * itself come first (preceded by identity), so add W→x and H→y directly.
	 * </p>
	 */
	private void setupTransform(final Params params, final CSSStyle style) {
		final AffineTransform ct = Transform.get(style);
		double txRatio = Transform.getTxRatio(style);
		double tyRatio = Transform.getTyRatio(style);
		double txRatioH = Transform.getTxRatioH(style);
		double tyRatioW = Transform.getTyRatioW(style);
		final net.zamasoft.foliojet.css.value.css3.TransformValue translate = net.zamasoft.foliojet.css.impl.property.box.Translate
				.get(style);
		final net.zamasoft.foliojet.css.value.css3.TransformValue rotate = net.zamasoft.foliojet.css.impl.property.box.Rotate
				.get(style);
		final net.zamasoft.foliojet.css.value.css3.TransformValue scale = net.zamasoft.foliojet.css.impl.property.box.Scale
				.get(style);
		if (translate.isStill() && rotate.isStill() && scale.isStill()) {
			params.transform = ct;
			params.transformTxRatio = txRatio;
			params.transformTyRatio = tyRatio;
			params.transformTxRatioH = txRatioH;
			params.transformTyRatioW = tyRatioW;
			return;
		}
		final AffineTransform pre = new AffineTransform(translate.getTransform());
		pre.concatenate(rotate.getTransform());
		pre.concatenate(scale.getTransform());
		// Map transform coefficient vectors (W→(x,y), H→(x,y)) through P_lin
		final double m00 = pre.getScaleX(), m10 = pre.getShearY(), m01 = pre.getShearX(), m11 = pre.getScaleY();
		final double wx = m00 * txRatio + m01 * tyRatioW;
		final double wy = m10 * txRatio + m11 * tyRatioW;
		final double hx = m00 * txRatioH + m01 * tyRatio;
		final double hy = m10 * txRatioH + m11 * tyRatio;
		txRatio = wx + translate.getTxRatio();
		tyRatioW = wy;
		txRatioH = hx;
		tyRatio = hy + translate.getTyRatio();
		pre.concatenate(ct);
		params.transform = pre;
		params.transformTxRatio = txRatio;
		params.transformTyRatio = tyRatio;
		params.transformTxRatioH = txRatioH;
		params.transformTyRatioW = tyRatioW;
	}

	/**
	 * Sets up text box parameters.
	 *
	 * @param params
	 * @param style
	 */
	void setupTextParams(AbstractTextParams params, CSSStyle style) {
		this.setupParams(params, style);
		this.setupText(params, style);
	}

	/**
	 * The text properties alone, without the effects of the box itself ({@link #setupParams}). Split out on
	 * 2026-12-24 for the page-margin boxes, on which opacity, transform, filter and the like do nothing.
	 */
	void setupText(AbstractTextParams params, CSSStyle style) {
		params.whiteSpace = WhiteSpace.get(style);
		params.wordWrap = WordWrap.get(style);
		if (net.zamasoft.foliojet.css.impl.property.text.WordBreak.get(style) == WordBreakValue.BREAK_WORD) {
			// css-text-3 §5.2: break-word = normal + overflow-wrap:anywhere (2026-08-29)
			params.wordWrap = AbstractTextParams.WORD_WRAP_ANYWHERE;
		}
		params.textWrapStyle = TextWrapStyle.get(style);
		params.textJustify = net.zamasoft.foliojet.css.impl.property.text.TextJustify.get(style);
		params.strictLineBox = this.ua.getDocumentContext()
				.getCompatibleMode() == net.zamasoft.foliojet.ua.CompatibleMode.STRICT;
		// tab-size (css-text-3, 2026-08-29). Multiply a factor by the space width (TextBuilder).
		params.tabSize = net.zamasoft.foliojet.css.impl.property.text.TabSize.get(style);
		params.tabSizeIsMultiple = net.zamasoft.foliojet.css.impl.property.text.TabSize.isMultiple(style);
		params.color = TextFillColor.get(style);
		params.decoration = TextDecoration.get(style);
		params.decorationThickness = 1.0 / style.getUserAgent().getFontSize(AbsoluteFontSize.MEDIUM) / 2.0;
		params.decorationColor = net.zamasoft.foliojet.css.impl.property.text.TextDecorationColor.get(style);
		// Line style, thickness, and underline position (wired to drawing on 2026-08-29; treat from-font as auto)
		params.decorationStyle = net.zamasoft.foliojet.css.impl.property.text.TextDecorationAux.getStyle(style);
		params.decorationThicknessLength = net.zamasoft.foliojet.css.impl.property.text.TextDecorationAux
				.getThickness(style);
		params.underlineOffset = net.zamasoft.foliojet.css.impl.property.text.TextDecorationAux
				.getUnderlineOffset(style);
		params.underlinePosition = net.zamasoft.foliojet.css.impl.property.text.TextUnderlinePosition.get(style);
		params.textStrokeWidth = TextStrokeWidth.get(style);
		params.textStrokeColor = TextStrokeColor.get(style);
		final net.zamasoft.foliojet.css.value.PaintOrderValue paintOrder = PaintOrder.get(style);
		params.strokeBeforeFill = paintOrder.isStrokeBeforeFill();
		params.textShadows = TextShadow.get(style);
		params.letterSpacing = LetterSpacing.get(style);
		params.wordSpacing = WordSpacing.get(style);
		params.textTransform = TextTransform.get(style);
		// Japanese text spacing (text-autospace): effective flags
		params.textAutospace = net.zamasoft.foliojet.css.impl.property.text.TextAutospace.getFlags(style);
		// Japanese text spacing (text-spacing-trim): space-all disables punctuation trimming; trim-start removes line-start spacing
		params.textSpacingTrimOff = net.zamasoft.foliojet.css.impl.property.text.TextSpacingTrim.isSpaceAll(style);
		params.textSpacingTrimStart = net.zamasoft.foliojet.css.impl.property.text.TextSpacingTrim
				.trimsLineStart(style);
		params.textSpacingTrimEnd = net.zamasoft.foliojet.css.impl.property.text.TextSpacingTrim.trimsLineEnd(style);
		params.textSpacingSpaceFirst = net.zamasoft.foliojet.css.impl.property.text.TextSpacingTrim
				.spacesFirstLine(style);
		// Tate-chu-yoko type (only all is compressed to 1em width; 2026-08-11)
		params.textCombine = net.zamasoft.foliojet.css.impl.property.text.TextCombineMode.get(style);
		// Japanese text spacing: hanging punctuation at line ends
		params.hangingPunctuationEnd = net.zamasoft.foliojet.css.impl.property.text.HangingPunctuation
				.isAllowEnd(style);
		params.hangingPunctuationFirst = net.zamasoft.foliojet.css.impl.property.text.HangingPunctuation
				.hangsFirst(style);
		params.hangingPunctuationForceEnd = net.zamasoft.foliojet.css.impl.property.text.HangingPunctuation
				.isForceEnd(style);
		params.rubyAlign = net.zamasoft.foliojet.css.impl.property.text.RubyAlign.get(style);
		params.rubyMerge = net.zamasoft.foliojet.css.impl.property.text.RubyMerge.get(style);
		params.rubyOverhang = net.zamasoft.foliojet.css.impl.property.text.RubyOverhang
				.get(style) == net.zamasoft.foliojet.css.value.RubyOverhangValue.AUTO;
		params.rubyPosition = net.zamasoft.foliojet.css.impl.property.text.RubyPosition.get(style);
		params.warichu = net.zamasoft.foliojet.css.impl.property.ext.CSSJWarichu.isEnabled(style);
		params.fontStyle = LayoutFontStyle.withPaintOrder(style.getFontStyle(),
				paintOrder.isNormal() ? null : paintOrder.toString());
		params.fontManager = this.ua.getFontManager();
		final LanguageProfile lang = LanguageProfileBundle
				.getLanguageProfile(style.getLang());
		params.lineBreakRules = lang.getTextBreakingRules(style);
		params.hyphens = Hyphens.get(style);
		params.hyphenateCharacter = HyphenateCharacter.get(style);
		if (params.hyphens == AbstractTextParams.HYPHENS_AUTO) {
			params.hyphenator = WordHyphenatorBundle.getHyphenator(style.getLang());
		}
		params.direction = Direction.get(style);
		params.unicodeBidi = net.zamasoft.foliojet.css.impl.property.text.UnicodeBidi.get(style);
		params.bidiSemanticAlias = UAProps.OUTPUT_PDF_BIDI_ACTUAL_TEXT.getBoolean(this.ua);
		params.flow = BlockFlow.get(style);
		params.writingModeVariant = net.zamasoft.foliojet.css.impl.property.text.WritingModeVariant.get(style);
		// Carry the ruby role marker in params to the text processing layer
		// (StyledTextUnitizer; annotated-text approach, specification decision on 2026-07-25).
		switch (CSSJRuby.get(style)) {
		case CSSJRubyValue.RUBY:
			params.rubyRole = AbstractTextParams.RUBY_CONTAINER;
			break;
		case CSSJRubyValue.RB:
			params.rubyRole = AbstractTextParams.RUBY_BASE;
			break;
		case CSSJRubyValue.RT:
			params.rubyRole = AbstractTextParams.RUBY_TEXT;
			break;
		case CSSJRubyValue.RTC:
			params.rubyRole = AbstractTextParams.RUBY_TEXT_CONTAINER;
			break;
		default:
			break;
		}
	}

	/**
	 * Sets up replaced box parameters.
	 *
	 * @param src
	 * @param params
	 * @param style
	 */
	void setupReplacedParams(Image image, ReplacedParams params, CSSStyle style, boolean inBody, PageSequence pageSequence) {
		this.setupTextParams(params, style);
		params.image = image;

		params.size = BoxValueUtils.toDimension(Width.get(style), Height.get(style));
		params.minSize = BoxValueUtils.toMinDimension(MinWidth.get(style), MinHeight.get(style));
		params.maxSize = BoxValueUtils.toDimension(MaxWidth.get(style), MaxHeight.get(style));
		params.boxSizing = BoxSizing.get(style);
		params.objectFit = ObjectFit.get(style);
		params.objectPosition = ObjectPosition.get(style);
		params.overflow = Overflow.get(style);
		// clip-path (2026-08-29). Pass the same shapes used for blocks to replaced elements.
		// Previously only BlockParams held them, so they were silently ignored on <img>.
		params.clipPath = net.zamasoft.foliojet.css.impl.property.box.ClipPath
				.toShape(net.zamasoft.foliojet.css.impl.property.box.ClipPath.get(style));
		if (params.clipPath == null) {
			// CSS 2.1's clip on an absolutely positioned box (2026-11-28)
			params.clipPath = net.zamasoft.foliojet.css.impl.property.box.Clip.toShape(style);
		}
		// aspect-ratio (2026-08-29). With auto, prefer the intrinsic ratio (AbstractReplacedBox).
		final net.zamasoft.foliojet.css.value.AspectRatioValue aspectRatio = net.zamasoft.foliojet.css.impl.property.box.AspectRatio
				.get(style);
		params.aspectRatio = aspectRatio.getRatio();
		params.aspectRatioAuto = aspectRatio.isAuto();

		params.frame = this.createRectFrame(style, inBody, pageSequence);
		params.color = CSSColor.get(style);
		params.lineHeight = LineHeight.get(style);
	}

	/**
	 * Sets up line box parameters.
	 *
	 * @param params
	 * @param style
	 */
	void setupAbstractLineParams(AbstractLineParams params, CSSStyle style) {
		this.setupTextParams(params, style);
		this.setupLine(params, style);
	}

	/** The properties of a block's lines alone (see {@link #setupText}). */
	void setupLine(AbstractLineParams params, CSSStyle style) {
		params.textIndent = TextIndent.get(style);
		params.textAlign = TextAlign.get(style);
		params.textAlignLast = TextAlignLast.get(style);
		params.lineHeight = LineHeight.get(style);
	}

	/**
	 * Sets up line box parameters.
	 *
	 * @param params
	 * @param style
	 */
	void setupLineParams(FirstLineParams params, CSSStyle style) {
		this.setupAbstractLineParams(params, style);
		if (style.getCSSElement() == CSSElement.FIRST_LINE) {
			params.background = createBackground(style);
		}
	}

	void setupBlockParams(BlockParams params, CSSStyle style, CSSStyle currentStyle, boolean inBody, PageSequence pageSequence) {
		this.setupAbstractLineParams(params, style);
		params.subtreeOpacityZero = Opacity.get(style) == 0f;
		params.pageBreakInside = PageBreakInside.get(style);
		params.orphans = (byte) Math.min(Byte.MAX_VALUE, Orphans.get(style));
		params.widows = (byte) Math.min(Byte.MAX_VALUE, Widows.get(style));

		// :first-line
		this.styleContext.startElement(CSSElement.FIRST_LINE);
		final Declaration declaration = this.styleContext.merge(null);
		this.styleContext.endElement();
		if (declaration != null) {
			CSSStyle firstLineStyle = CSSStyle.getCSSStyle(this.ua, currentStyle, CSSElement.FIRST_LINE);
			declaration.applyProperties(firstLineStyle);
			if (Display.get(firstLineStyle) != DisplayValue.NONE) {
				params.firstLineStyle = new FirstLineParams();
				this.setupLineParams(params.firstLineStyle, firstLineStyle);
			}
		}

		// A button's auto inline size is fit-content in the flow (CSSJAutoWidth.fitContent, 2026-10-11)
		final boolean fitContent = net.zamasoft.foliojet.css.impl.property.internal.CSSJAutoWidth.fitContent(style);
		params.size = BoxValueUtils.toDimension(Width.get(style), Height.get(style));
		params.minSize = BoxValueUtils.toMinDimension(MinWidth.get(style), MinHeight.get(style));
		params.maxSize = BoxValueUtils.toDimension(MaxWidth.get(style), MaxHeight.get(style));
		{
			// A form control's natural inline size (-cssj-auto-width: input size, textarea cols), which an auto width (the
			// height in vertical writing, 2026-10-11) computes to. Kept for a cyclic percentage, which counts as it in
			// max-content sizes (2026-10-09, CyclicPercent).
			if (!net.zamasoft.foliojet.css.impl.property.box.FieldSizing.isContent(style)
					&& net.zamasoft.foliojet.css.impl.property.internal.CSSJAutoWidth
							.get(style) instanceof net.zamasoft.foliojet.css.value.AbsoluteLengthValue natural) {
				params.naturalLineSize = Math.max(0, natural.getLength());
			}
		}
		{
			// Carry intrinsic size keywords (2026-08-29) separately only for the inline axis.
			// On the block axis, max-content/min-content/fit-content mean content height (=auto),
			// or 0/none for min/max, respectively, as specified. Converting to AUTO
			// on the Dimension side (BoxValueUtils.lengthType) is therefore sufficient.
			final boolean vertical = params.flow.isVertical();
			final Value line = vertical ? Height.get(style) : Width.get(style);
			params.intrinsicLine = BoxValueUtils
					.toIntrinsicSize(fitContent && line == KeywordValue.AUTO ? KeywordValue.FIT_CONTENT : line);
			params.intrinsicMinLine = BoxValueUtils
					.toIntrinsicSize(vertical ? MinHeight.get(style) : MinWidth.get(style));
			params.intrinsicMaxLine = BoxValueUtils
					.toIntrinsicSize(vertical ? MaxHeight.get(style) : MaxWidth.get(style));
		}
		params.boxSizing = BoxSizing.get(style);
		// aspect-ratio (2026-08-29). Specifying auto alongside it has no meaning for non-replaced boxes.
		params.aspectRatio = net.zamasoft.foliojet.css.impl.property.box.AspectRatio.get(style).getRatio();

		params.overflow = Overflow.get(style);
		params.overflowAxes = Overflow.clipAxes(style);
		if (pageSequence != null && pageSequence.promoteViewportOverflow(style, params.overflow)) {
			// Keep computed CSS values for inheritance and root/body selection; only the used value changes.
			params.overflow = OverflowMode.VISIBLE;
		}
		params.flowRoot = style.get(Display.INFO) == DisplayValue.FLOW_ROOT_VALUE;
		// On cntraveler.com the last visible line includes nested block offsets unknown at style time (2026-12-20).
		final int lineClamp = net.zamasoft.foliojet.css.impl.property.box.LineClamp.get(style);
		if (lineClamp > 0) {
			params.lineClamp = lineClamp;
			if (params.overflow == net.zamasoft.foliojet.layout.box.params.OverflowMode.VISIBLE) {
				params.overflow = net.zamasoft.foliojet.layout.box.params.OverflowMode.HIDDEN;
			}
			params.overflowAxes = net.zamasoft.foliojet.layout.box.params.BlockParams.OVERFLOW_BOTH;
		}
		params.textOverflow = net.zamasoft.foliojet.css.impl.property.text.TextOverflow.get(style);
		params.blockAlignContent = toBlockContentAlignment(
				net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.get(style,
						net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_CONTENT));
		params.paintClip = MaskImage.isClip(style);
		params.clipPath = net.zamasoft.foliojet.css.impl.property.box.ClipPath
				.toShape(net.zamasoft.foliojet.css.impl.property.box.ClipPath.get(style));
		if (params.clipPath == null) {
			// CSS 2.1's clip on an absolutely positioned box (2026-11-28)
			params.clipPath = net.zamasoft.foliojet.css.impl.property.box.Clip.toShape(style);
		}
		params.frame = this.createRectFrame(style, inBody, pageSequence);

		byte columnCount = (byte) Math.min(Byte.MAX_VALUE, ColumnCount.get(style));
		double columnWidth = ColumnWidth.get(style);
		if (columnCount >= 2 || !LayoutUtils.isNone(columnWidth)) {
			params.columns = new Columns(columnCount, columnWidth, ColumnGap.get(style),
					Border.create(ColumnRuleStyle.get(style), ColumnRuleWidth.get(style), ColumnRuleColor.get(style)),
					ColumnFill.get(style));
		}
	}

	/**
	 * The align-content used value for a normal block. CSS Align §5.1.1 treats all content
	 * as a single alignment subject, so content-distribution values reduce to their
	 * respective fallbacks.
	 */
	private static net.zamasoft.foliojet.layout.box.params.BoxAlignment toBlockContentAlignment(
			final net.zamasoft.foliojet.css.value.BoxAlignmentValue value) {
		return switch (value) {
		case CENTER, SAFE_CENTER, SPACE_AROUND, SPACE_EVENLY ->
			net.zamasoft.foliojet.layout.box.params.BoxAlignment.CENTER;
		case END, FLEX_END, SAFE_END, SAFE_FLEX_END, RIGHT, SAFE_RIGHT -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.END;
		case START, FLEX_START, SAFE_START, SAFE_FLEX_START, LEFT, SAFE_LEFT -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.START;
		case AUTO, NORMAL -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.NORMAL;
		case STRETCH, SPACE_BETWEEN -> net.zamasoft.foliojet.layout.box.params.BoxAlignment.START;
		};
	}

	/**
	 * Sets up inline box parameters.
	 *
	 * @param params
	 * @param style
	 */
	void setupInlineParams(InlineParams params, CSSStyle style, boolean inBody, PageSequence pageSequence) {
		this.setupTextParams(params, style);
		params.subtreeOpacityZero = Opacity.get(style) == 0f;
		params.frame = this.createRectFrame(style, inBody, pageSequence);
	}

	/**
	 * Sets up table box parameters.
	 *
	 * @param params
	 * @param style
	 */
	void setupTableParams(TableParams params, CSSStyle style, CSSStyle currentStyle, boolean inBody, PageSequence pageSequence) {
		this.setupBlockParams(params, style, currentStyle, inBody, pageSequence);
		// Kept physical. The first value is the spacing in the inline direction and the second in the block direction, as
		// in Chrome (2026-10-27: taken as horizontal and vertical, a vertical table with border-spacing: 2pt 20pt had its
		// cells 20pt apart and its rows 2pt; found by the sweep's writing-mode mirror check)
		final boolean vertical = params.flow.isVertical();
		params.borderSpacingH = vertical ? BorderSpacing.getVertical(style) : BorderSpacing.getHorizontal(style);
		params.borderSpacingV = vertical ? BorderSpacing.getHorizontal(style) : BorderSpacing.getVertical(style);
		params.borderCollapse = BorderCollapse.get(style);
		params.layout = TableLayout.get(style);
	}

	void setupInnerTableParams(InnerTableParams params, CSSStyle style) {
		this.setupParams(params, style);
		params.background = createBackground(style);
		params.border = createRectBorder(style);
		params.pageBreakInside = PageBreakInside.get(style);
	}

	/**
	 * Sets up table caption positioning.
	 *
	 * @param pos
	 * @param style
	 */
	void setupTableCaptionPos(TableCaptionPos pos, CSSStyle style, boolean rightSide) {
		this.setupFlowPos(pos, style, rightSide);
		switch (CaptionSide.get(style)) {
		case CaptionSideValue.CAPTION_SIDE_TOP:
		case CaptionSideValue.CAPTION_SIDE_BEFORE:
			pos.captionSide = CaptionSideMode.BEFORE;
			break;
		case CaptionSideValue.CAPTION_SIDE_BOTTOM:
		case CaptionSideValue.CAPTION_SIDE_AFTER:
			pos.captionSide = CaptionSideMode.AFTER;
			break;
		default:
			throw new IllegalStateException();
		}
	}

	void setupTableRowGroup(InnerTableParams params, TableRowGroupPos pos, CSSStyle style, RowGroupType rowGroupType, boolean rightSide) {
		this.setupInnerTableParams(params, style);
		if (BlockFlow.get(style.getParentStyle()).isVertical()) {
			params.size = Width.getLength(style);
			params.minSize = MinWidth.getLength(style);
			params.maxSize = MaxWidth.getLength(style);
		} else {
			params.size = Height.getLength(style);
			params.minSize = MinHeight.getLength(style);
			params.maxSize = MaxHeight.getLength(style);
		}
		pos.rowGroupType = rowGroupType;
		pos.pageBreakBefore = this.toPageBreak(PageBreakBefore.get(style), rightSide);
		pos.pageBreakAfter = this.toPageBreak(PageBreakAfter.get(style), rightSide);
	}

	void setupTableColumn(InnerTableParams params, TableColumnPos pos, CSSStyle style) {
		this.setupInnerTableParams(params, style);
		if (BlockFlow.get(style.getParentStyle()).isVertical()) {
			params.size = Height.getLength(style);
			params.minSize = MinHeight.getLength(style);
			params.maxSize = MaxHeight.getLength(style);
		} else {
			params.size = Width.getLength(style);
			params.minSize = MinWidth.getLength(style);
			params.maxSize = MaxWidth.getLength(style);
		}

		CSSElement ce = style.getCSSElement();
		if (ce.atts == null) {
			return;
		}
		String span = ce.atts.getValue(XHTML.SPAN_ATTR.lName);
		if (span == null) {
			return;
		}
		try {
			pos.span = Integer.parseInt(span);
			if (pos.span <= 0) {
				pos.span = 1;
			} else if (pos.span > MAX_COLUMN_SPAN) {
				pos.span = MAX_COLUMN_SPAN;
			}
		} catch (NumberFormatException e) {
			pos.span = 1;
		}
	}

	void setupTableRow(InnerTableParams params, TableRowPos pos, CSSStyle style, boolean rightSide) {
		this.setupInnerTableParams(params, style);
		if (BlockFlow.get(style.getParentStyle()).isVertical()) {
			params.size = Width.getLength(style);
			params.minSize = MinWidth.getLength(style);
			params.maxSize = MaxWidth.getLength(style);
		} else {
			params.size = Height.getLength(style);
			params.minSize = MinHeight.getLength(style);
			params.maxSize = MaxHeight.getLength(style);
		}
		pos.pageBreakBefore = this.toPageBreak(PageBreakBefore.get(style), rightSide);
		pos.pageBreakAfter = this.toPageBreak(PageBreakAfter.get(style), rightSide);
	}

	void setupTableCellPos(TableCellPos pos, CSSStyle style, boolean rightSide) {
		this.setupStaticPos(pos, style);
		pos.emptyCells = EmptyCells.get(style);
		pos.verticalAlign = VerticalAlign.getForTableCell(style);
		// Detect author opt-out from avoid-like behavior between rows spanned by rowspan (manual 4550)
		// (see TableCellPos.breakInsideDeclaredAuto)
		pos.breakInsideDeclaredAuto = style.isDeclared(PageBreakInside.INFO)
				&& PageBreakInside.get(style) == net.zamasoft.foliojet.layout.box.params.PageBreakMode.AUTO;

		CSSElement ce = style.getCSSElement();
		if (ce.atts != null) {
			String colspan = ce.atts.getValue(XHTML.COLSPAN_ATTR.lName);
			if (colspan != null) {
				try {
					pos.colspan = Integer.parseInt(colspan);
					if (pos.colspan <= 0) {
						pos.colspan = 1;
					} else if (pos.colspan > MAX_COLSPAN) {
						pos.colspan = MAX_COLSPAN;
					}
				} catch (NumberFormatException e) {
					pos.colspan = 1;
				}
			}
			String rowspan = ce.atts.getValue(XHTML.ROWSPAN_ATTR.lName);
			if (rowspan != null) {
				try {
					pos.rowspan = Integer.parseInt(rowspan);
					if (pos.rowspan <= 0) {
						pos.rowspan = 1;
					} else if (pos.rowspan > MAX_ROWSPAN) {
						pos.rowspan = MAX_ROWSPAN;
					}
				} catch (NumberFormatException e) {
					pos.rowspan = 1;
				}
			}
		}
		pos.pageBreakBefore = this.toPageBreak(PageBreakBefore.get(style), rightSide);
		pos.pageBreakAfter = this.toPageBreak(PageBreakAfter.get(style), rightSide);
		final byte position = CSSPosition.get(style);
		if (position == PositionValue.STICKY) {
			pos.offset = Offset.ZERO_OFFSET;
		} else if (position != PositionValue.STATIC) {
			pos.offset = this.createRelativeOffset(style);
		}
	}

	/**
	 * Builds the background.
	 *
	 * @param style
	 * @return
	 */
	static Background createBackground(CSSStyle style) {
		return MaskImage.maskBackground(style, createUnmaskedBackground(style));
	}

	private static Background createUnmaskedBackground(CSSStyle style) {
		Image maskImage = MaskImage.getImage(style);
		CSSStyle maskStyle = style;
		PaintValue backgroundPaint = BackgroundColor.get(style);
		// background-image layers (multilayer support added on 2026-08-29). First is frontmost.
		// Stack gradients as paint (PaintLayer) and url() as images over the background color
		// from last to first; colors/images below show through translucent gradients.
		final net.zamasoft.foliojet.css.value.Value[] values = BackgroundImage.getLayers(style);
		// A failed URL mask is transparent black. A solid fill here turned the wordmarks
		// on simplify.jobs into white bars (2026-12-19). Leave ancestor masks to the code below.
		if (maskImage == null && values.length == 0 && style.get(MaskImage.INFO) instanceof URIValue) {
			return Background.NULL_BACKGROUND;
		}
		final java.util.List<Background.Layer> layers = new java.util.ArrayList<Background.Layer>(values.length);
		final java.util.List<Integer> sourceLayerIndexes = new java.util.ArrayList<Integer>(values.length);
		for (int layerIndex = 0; layerIndex < values.length; ++layerIndex) {
			final net.zamasoft.foliojet.css.value.Value value = values[layerIndex];
			if (value instanceof PaintValue paint) {
				// Placed by background-size, -position and -repeat as an image of no intrinsic size (2026-12-01)
				layers.add(new Background.PaintLayer(paint, BackgroundRepeat.get(style, layerIndex),
						BackgroundPosition.get(style, layerIndex),
						net.zamasoft.foliojet.css.impl.property.background.BackgroundSize.getWithoutIntrinsic(style,
								layerIndex)));
				sourceLayerIndexes.add(layerIndex);
			} else if (value instanceof net.zamasoft.foliojet.css.value.URIValue uri) {
				final Image image = BackgroundImage.load(style, uri);
				if (image != null) {
					layers.add(net.zamasoft.foliojet.layout.box.params.BackgroundImage.create(image,
							BackgroundRepeat.get(style, layerIndex), BackgroundAttachment.get(style),
							BackgroundPosition.get(style, layerIndex), BackgroundSize.get(style, image, layerIndex),
							BackgroundSize.getFit(style, image, layerIndex)));
					sourceLayerIndexes.add(layerIndex);
				}
			}
		}
		if (maskImage == null && layers.isEmpty() && backgroundPaint instanceof ColorValue color
				&& color.getColor().getAlpha() > 0 && !(style.get(MaskImage.INFO) instanceof URIValue)) {
			// Inside an element with a URL mask, a background color is cut out by that mask too (2026-12-02): the
			// ancestor's mask tinted with this color, its size and repeat from the ancestor, laid from this box.
			// Exact when this box starts where the ancestor's mask does, as a rating bar inside masked stars
			// (IKEA); a box placed further in has the mask's tiles shifted by that much.
			final CSSStyle ancestor = MaskImage.getMaskingAncestor(style);
			if (ancestor != null) {
				maskImage = MaskImage.getImage(ancestor, style);
				maskStyle = ancestor;
			}
		}
		net.zamasoft.foliojet.layout.box.params.BackgroundImage backgroundImage;
		if (!layers.isEmpty()) {
			final byte[] declaredOrigins = BackgroundOrigin.get(style);
			final net.zamasoft.pdfg2d.gc.paint.BlendMode[] declaredBlendModes = BackgroundBlendMode.get(style);
			final byte[] origins = new byte[layers.size()];
			final net.zamasoft.pdfg2d.gc.paint.BlendMode[] blendModes = new net.zamasoft.pdfg2d.gc.paint.BlendMode[layers
					.size()];
			for (int i = 0; i < sourceLayerIndexes.size(); ++i) {
				final int source = sourceLayerIndexes.get(i);
				origins[i] = declaredOrigins[source % declaredOrigins.length];
				blendModes[i] = declaredBlendModes[source % declaredBlendModes.length];
			}
			return Background.create(backgroundPaint, layers.toArray(new Background.Layer[layers.size()]),
					BackgroundClip.get(style), origins, blendModes);
		} else if (maskImage != null) {
			// The SVG or raster mask already carries the background color. Draw it alone.
			// Honor mask-size/position/repeat when specified
			// (2026-08-29). Otherwise, continue filling the box without repetition,
			// which fits icon cutout examples better than the specified defaults (intrinsic size,
			// repeat); an approximation verified on MDN and elsewhere.
			final boolean declared = !net.zamasoft.foliojet.css.impl.property.box.MaskSize.isDefault(maskStyle)
					|| !net.zamasoft.foliojet.css.impl.property.box.MaskPosition.isDefault(maskStyle)
					|| !net.zamasoft.foliojet.css.impl.property.box.MaskRepeat.isDefault(maskStyle);
			if (declared) {
				backgroundImage = net.zamasoft.foliojet.layout.box.params.BackgroundImage.create(maskImage,
						net.zamasoft.foliojet.css.impl.property.box.MaskRepeat.get(maskStyle),
						net.zamasoft.foliojet.layout.box.params.BackgroundImage.ATTACHMENT_SCROLL,
						net.zamasoft.foliojet.css.impl.property.box.MaskPosition.get(maskStyle),
						net.zamasoft.foliojet.css.impl.property.box.MaskSize.get(maskStyle, maskImage),
						net.zamasoft.foliojet.css.impl.property.box.MaskSize.getFit(maskStyle, maskImage));
			} else {
				backgroundImage = net.zamasoft.foliojet.layout.box.params.BackgroundImage.create(maskImage,
						net.zamasoft.foliojet.layout.box.params.BackgroundImage.REPEAT_NO,
						net.zamasoft.foliojet.layout.box.params.BackgroundImage.ATTACHMENT_SCROLL,
						BackgroundPosition.get(maskStyle), BackgroundSize.get(maskStyle, maskImage),
						BackgroundFit.COVER);
			}
			backgroundPaint = null;
		} else {
			backgroundImage = null;
		}
		if (maskImage != null && maskStyle != style) {
			// The ancestor's mask-clip and mask-origin name the ancestor's boxes, not this one
			return Background.create(null, backgroundImage, BackgroundClip.get(style));
		}
		if (maskImage != null) {
			byte clip = BackgroundClip.get(style);
			final net.zamasoft.foliojet.css.impl.property.box.MaskClip.ClipValue maskClip = net.zamasoft.foliojet.css.impl.property.box.MaskClip
					.get(style);
			if (maskClip != net.zamasoft.foliojet.css.impl.property.box.MaskClip.ClipValue.BORDER_BOX
					&& maskClip.isPaintSupported()) {
				clip = maskClip.getBackgroundClip();
			}
			final net.zamasoft.foliojet.css.impl.property.box.MaskOrigin.OriginValue maskOrigin = net.zamasoft.foliojet.css.impl.property.box.MaskOrigin
					.get(style);
			if (maskOrigin != net.zamasoft.foliojet.css.impl.property.box.MaskOrigin.OriginValue.BORDER_BOX
					&& maskOrigin.isPaintSupported()) {
				return Background.create(backgroundPaint, backgroundImage, clip,
						new byte[] { maskOrigin.getBackgroundOrigin() });
			}
			// For the initial mask-origin value, retain the previous positioning path and preserve existing output.
			return Background.create(backgroundPaint, backgroundImage, clip);
		}
		return Background.create(backgroundPaint, backgroundImage, BackgroundClip.get(style));
	}

	/**
	 * Builds the rectangular border.
	 *
	 * @param style
	 * @return
	 */
	static RectBorder createRectBorder(CSSStyle style) {
		final Border top = Border.create(BorderStyle.get(style, Side.TOP), BorderWidth.get(style, Side.TOP),
				BorderColor.get(style, Side.TOP));
		final Border right = Border.create(BorderStyle.get(style, Side.RIGHT), BorderWidth.get(style, Side.RIGHT),
				BorderColor.get(style, Side.RIGHT));
		final Border bottom = Border.create(BorderStyle.get(style, Side.BOTTOM), BorderWidth.get(style, Side.BOTTOM),
				BorderColor.get(style, Side.BOTTOM));
		final Border left = Border.create(BorderStyle.get(style, Side.LEFT), BorderWidth.get(style, Side.LEFT),
				BorderColor.get(style, Side.LEFT));

		final Radius topLeft = BorderRadius.get(style, Corner.TOP_LEFT);
		final Radius topRight = BorderRadius.get(style, Corner.TOP_RIGHT);
		final Radius bottomLeft = BorderRadius.get(style, Corner.BOTTOM_LEFT);
		final Radius bottomRight = BorderRadius.get(style, Corner.BOTTOM_RIGHT);

		final net.zamasoft.foliojet.layout.box.params.BorderImage borderImage = createBorderImage(style);
		final RectBorder border = RectBorder.create(top, right, bottom, left, topLeft, topRight, bottomLeft,
				bottomRight, borderImage);
		return border;
	}

	/** Maps computed border-image values to parameters with units for the drawing layer. */
	private static net.zamasoft.foliojet.layout.box.params.BorderImage createBorderImage(CSSStyle style) {
		final Value declaredSource = net.zamasoft.foliojet.css.impl.property.border.BorderImageSource.get(style);
		final net.zamasoft.foliojet.layout.box.params.BorderImage.Source source;
		if (declaredSource instanceof URIValue uri) {
			final Image image = BackgroundImage.load(style, uri);
			if (image == null) {
				return null;
			}
			source = new net.zamasoft.foliojet.layout.box.params.BorderImage.ImageSource(image);
		} else if (declaredSource instanceof PaintValue paint) {
			source = new net.zamasoft.foliojet.layout.box.params.BorderImage.PaintSource(paint);
		} else {
			// none. Keeping this null leaves the existing border parameters and drawing path
			// completely unchanged.
			return null;
		}

		final net.zamasoft.foliojet.css.value.BorderImageSliceValue slice = net.zamasoft.foliojet.css.impl.property.border.BorderImageSlice
				.get(style);
		final net.zamasoft.foliojet.css.value.BorderImageWidthValue width = net.zamasoft.foliojet.css.impl.property.border.BorderImageWidth
				.get(style);
		final net.zamasoft.foliojet.css.value.BorderImageOutsetValue outset = net.zamasoft.foliojet.css.impl.property.border.BorderImageOutset
				.get(style);
		final net.zamasoft.foliojet.css.value.BorderImageRepeatValue repeat = net.zamasoft.foliojet.css.impl.property.border.BorderImageRepeat
				.get(style);
		return new net.zamasoft.foliojet.layout.box.params.BorderImage(source,
				borderImageSliceQuad(style, slice.top(), slice.right(), slice.bottom(), slice.left()), slice.fill(),
				borderImageQuad(width.top(), width.right(), width.bottom(), width.left()),
				borderImageQuad(outset.top(), outset.right(), outset.bottom(), outset.left()),
				borderImageRepeat(repeat.horizontal()), borderImageRepeat(repeat.vertical()));
	}

	/**
	 * The four {@code border-image-slice} values.
	 *
	 * <p>
	 * Numbers are <b>image pixel counts</b>, so convert them to pt here: the drawing layer
	 * can only compare against {@code Image#getWidth()} (pt) and does not know the UA resolution.
	 * After conversion, treat them uniformly with percentages as positions in image coordinates.
	 */
	private static net.zamasoft.foliojet.layout.box.params.BorderImage.Quad borderImageSliceQuad(CSSStyle style,
			Value top, Value right, Value bottom, Value left) {
		return new net.zamasoft.foliojet.layout.box.params.BorderImage.Quad(borderImageSlice(style, top),
				borderImageSlice(style, right), borderImageSlice(style, bottom), borderImageSlice(style, left));
	}

	private static net.zamasoft.foliojet.layout.box.params.BorderImage.Component borderImageSlice(CSSStyle style,
			Value value) {
		if (value instanceof net.zamasoft.foliojet.css.value.RealValue number) {
			return net.zamasoft.foliojet.layout.box.params.BorderImage.Component
					.absolute(net.zamasoft.foliojet.css.util.LengthUtils.convert(style.getUserAgent(),
							number.getReal(), net.zamasoft.foliojet.css.token.Unit.PX,
							net.zamasoft.foliojet.css.token.Unit.PT));
		}
		return borderImageComponent(value);
	}

	private static net.zamasoft.foliojet.layout.box.params.BorderImage.Quad borderImageQuad(Value top, Value right,
			Value bottom, Value left) {
		return new net.zamasoft.foliojet.layout.box.params.BorderImage.Quad(borderImageComponent(top),
				borderImageComponent(right), borderImageComponent(bottom), borderImageComponent(left));
	}

	private static net.zamasoft.foliojet.layout.box.params.BorderImage.Component borderImageComponent(Value value) {
		if (value instanceof net.zamasoft.foliojet.css.value.RealValue number) {
			return net.zamasoft.foliojet.layout.box.params.BorderImage.Component.number(number.getReal());
		}
		if (value instanceof AbsoluteLengthValue length) {
			return net.zamasoft.foliojet.layout.box.params.BorderImage.Component.absolute(length.getLength());
		}
		if (value instanceof PercentageValue percentage) {
			return net.zamasoft.foliojet.layout.box.params.BorderImage.Component.relative(percentage.getRatio());
		}
		if (value instanceof CalcLengthValue calc) {
			return net.zamasoft.foliojet.layout.box.params.BorderImage.Component.mixed(calc.getAbsolute(),
					calc.getRatio());
		}
		if (value == KeywordValue.AUTO) {
			return net.zamasoft.foliojet.layout.box.params.BorderImage.Component.auto();
		}
		throw new IllegalStateException(String.valueOf(value));
	}

	private static net.zamasoft.foliojet.layout.box.params.BorderImage.Repeat borderImageRepeat(
			net.zamasoft.foliojet.css.value.BorderImageRepeatValue.Mode repeat) {
		return switch (repeat) {
		case STRETCH -> net.zamasoft.foliojet.layout.box.params.BorderImage.Repeat.STRETCH;
		case REPEAT -> net.zamasoft.foliojet.layout.box.params.BorderImage.Repeat.REPEAT;
		case ROUND -> net.zamasoft.foliojet.layout.box.params.BorderImage.Repeat.ROUND;
		case SPACE -> net.zamasoft.foliojet.layout.box.params.BorderImage.Repeat.SPACE;
		};
	}

	/**
	 * Builds the rectangular frame.
	 *
	 * @param style
	 * @return
	 */
	RectFrame createRectFrame(CSSStyle style, boolean inBody, PageSequence pageSequence) {
		RectBorder border = createRectBorder(style);
		Background background = createBackground(style);

		// HTML/BODY tags
		if (!inBody) {
			CSSElement ce = style.getCSSElement();
			if (XHTML.HTML_ELEM.equalsElement(ce) || XHTML.BODY_ELEM.equalsElement(ce)) {
				// Background handling
				// This is closer to KHTML than to IE, Opera, or Firefox.
				if (pageSequence.promoteRootBackground(background)) {
					background = Background.NULL_BACKGROUND;
				}
				pageSequence.setProgression(BlockFlow.get(style));
			}
		}
		{
			// The document's page group, for @page :nth(An+B of name) (2026-10-28). Outside the check above: an html::before
			// laid out before the body already put the builder in the body
			final CSSElement ce = style.getCSSElement();
			if (pageSequence != null && (XHTML.HTML_ELEM.equalsElement(ce) || XHTML.BODY_ELEM.equalsElement(ce))) {
				pageSequence.setDocumentPageGroup(XHTML.BODY_ELEM.equalsElement(ce),
						net.zamasoft.foliojet.css.impl.property.page.PageProperty.getUsed(style));
			}
		}

		// Margins
		final Insets margin;
		{
			Value top = Margin.get(style, Side.TOP);
			Value right = Margin.get(style, Side.RIGHT);
			Value bottom = Margin.get(style, Side.BOTTOM);
			Value left = Margin.get(style, Side.LEFT);
			margin = BoxValueUtils.toInsets(top, right, bottom, left);
		}

		// Padding
		final Insets padding;
		{
			Value top = Padding.get(style, Side.TOP);
			Value right = Padding.get(style, Side.RIGHT);
			Value bottom = Padding.get(style, Side.BOTTOM);
			Value left = Padding.get(style, Side.LEFT);
			padding = BoxValueUtils.toInsets(top, right, bottom, left);
		}
		RectFrame frame = RectFrame.create(margin, border, background, padding,
				net.zamasoft.foliojet.css.impl.property.box.BoxShadow.get(style), createOutline(style));
		if (net.zamasoft.foliojet.css.impl.property.box.BoxDecorationBreak.isClone(style)) {
			frame = frame.cloningAtBreaks();
		}
		return frame;
	}

	/**
	 * Builds the outline (2026-08-29). Null if invisible.
	 */
	static net.zamasoft.foliojet.layout.box.params.Outline createOutline(CSSStyle style) {
		return net.zamasoft.foliojet.layout.box.params.Outline.create(
				net.zamasoft.foliojet.css.impl.property.border.OutlineStyle.get(style),
				net.zamasoft.foliojet.css.impl.property.border.OutlineWidth.get(style),
				net.zamasoft.foliojet.css.impl.property.border.OutlineColor.get(style),
				net.zamasoft.foliojet.css.impl.property.border.OutlineOffset.get(style));
	}

	/**
	 * Builds the relative position.
	 *
	 * @param style
	 * @return
	 */
	Offset createRelativeOffset(CSSStyle style) {
		Value top = Inset.get(style, Side.TOP);
		Value right = Inset.get(style, Side.RIGHT);
		Value bottom = Inset.get(style, Side.BOTTOM);
		Value left = Inset.get(style, Side.LEFT);

		final double x, xRatio, y, yRatio;
		final LengthType xType, yType;

		if (top instanceof AbsoluteLengthValue length) {
			yType = LengthType.ABSOLUTE;
			y = length.getLength();
			yRatio = 0;
		} else if (top instanceof PercentageValue percentage) {
			yType = LengthType.RELATIVE;
			y = percentage.getRatio();
			yRatio = 0;
		} else if (top instanceof CalcLengthValue calc) {
			yType = LengthType.MIXED;
			y = calc.getAbsolute();
			yRatio = calc.getRatio();
		} else if (top == KeywordValue.AUTO) {
			if (bottom instanceof AbsoluteLengthValue length) {
				yType = LengthType.ABSOLUTE;
				y = -length.getLength();
				yRatio = 0;
			} else if (bottom instanceof PercentageValue percentage) {
				yType = LengthType.RELATIVE;
				y = -percentage.getRatio();
				yRatio = 0;
			} else if (bottom instanceof CalcLengthValue calc) {
				yType = LengthType.MIXED;
				y = -calc.getAbsolute();
				yRatio = -calc.getRatio();
			} else if (bottom == KeywordValue.AUTO) {
				yType = LengthType.AUTO;
				y = 0;
				yRatio = 0;
			} else {
				throw new IllegalStateException(String.valueOf(bottom));
			}
		} else {
			throw new IllegalStateException(String.valueOf(top));
		}

		if (left instanceof AbsoluteLengthValue length) {
			xType = LengthType.ABSOLUTE;
			x = length.getLength();
			xRatio = 0;
		} else if (left instanceof PercentageValue percentage) {
			xType = LengthType.RELATIVE;
			x = percentage.getRatio();
			xRatio = 0;
		} else if (left instanceof CalcLengthValue calc) {
			xType = LengthType.MIXED;
			x = calc.getAbsolute();
			xRatio = calc.getRatio();
		} else if (left == KeywordValue.AUTO) {
			if (right instanceof AbsoluteLengthValue length) {
				xType = LengthType.ABSOLUTE;
				x = -length.getLength();
				xRatio = 0;
			} else if (right instanceof PercentageValue percentage) {
				xType = LengthType.RELATIVE;
				x = -percentage.getRatio();
				xRatio = 0;
			} else if (right instanceof CalcLengthValue calc) {
				xType = LengthType.MIXED;
				x = -calc.getAbsolute();
				xRatio = -calc.getRatio();
			} else if (right == KeywordValue.AUTO) {
				xType = LengthType.AUTO;
				x = 0;
				xRatio = 0;
			} else {
				throw new IllegalStateException(String.valueOf(right));
			}
		} else {
			throw new IllegalStateException(String.valueOf(left));
		}

		return Offset.create(x, xRatio, y, yRatio, xType, yType);
	}

	PageBreakMode toPageBreak(byte pageBreak, boolean rightSide) {
		switch (pageBreak) {
		case PageBreakValue.PAGE_BREAK_AUTO:
			return PageBreakMode.AUTO;
		case PageBreakValue.PAGE_BREAK_AVOID:
			return PageBreakMode.AVOID;
		case PageBreakValue.PAGE_BREAK_ALWAYS:
			return PageBreakMode.PAGE;
		case PageBreakValue.PAGE_BREAK_LEFT:
			// 2026-07-20: use only rightSide after removal of -cssj-direction-mode
			if (rightSide) {
				return PageBreakMode.RECTO;
			}
			return PageBreakMode.VERSO;
		case PageBreakValue.PAGE_BREAK_RIGHT:
			if (rightSide) {
				return PageBreakMode.VERSO;
			}
			return PageBreakMode.RECTO;
		case PageBreakValue.PAGE_BREAK_IF_LEFT:
			if (rightSide) {
				return PageBreakMode.IF_RECTO;
			}
			return PageBreakMode.IF_VERSO;
		case PageBreakValue.PAGE_BREAK_IF_RIGHT:
			if (rightSide) {
				return PageBreakMode.IF_VERSO;
			}
			return PageBreakMode.IF_RECTO;
		case PageBreakValue.PAGE_BREAK_PAGE:
			return PageBreakMode.PAGE;
		case PageBreakValue.PAGE_BREAK_COLUMN:
			return PageBreakMode.COLUMN;
		// case PageBreakValue.PAGE_BREAK_AVOID_PAGE:
		// return Types.PAGE_BREAK_AVOID_PAGE;
		// case PageBreakValue.PAGE_BREAK_AVOID_COLUMN:
		// return Types.PAGE_BREAK_AVOID_COLUMN;
		case PageBreakValue.PAGE_BREAK_VERSO:
			return PageBreakMode.VERSO;
		case PageBreakValue.PAGE_BREAK_RECTO:
			return PageBreakMode.RECTO;
		case PageBreakValue.PAGE_BREAK_IF_VERSO:
			return PageBreakMode.IF_VERSO;
		case PageBreakValue.PAGE_BREAK_IF_RECTO:
			return PageBreakMode.IF_RECTO;
		default:
			throw new IllegalStateException();
		}

	}

}
