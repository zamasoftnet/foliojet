package net.zamasoft.foliojet.css.property;


import java.util.HashMap;
import java.util.Map;

import net.zamasoft.foliojet.css.impl.property.background.BackgroundAttachment;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundColor;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundImage;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundPosition;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundRepeat;
import net.zamasoft.foliojet.css.impl.property.table.BorderCollapse;
import net.zamasoft.foliojet.css.impl.property.table.BorderSpacing;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.impl.property.box.CSSFloat;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontFamily;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontStyle;
import net.zamasoft.foliojet.css.impl.property.box.CSSPosition;
import net.zamasoft.foliojet.css.impl.property.table.CaptionSide;
import net.zamasoft.foliojet.css.impl.property.box.Clear;
import net.zamasoft.foliojet.css.impl.property.box.Clip;
import net.zamasoft.foliojet.css.impl.property.content.Content;
import net.zamasoft.foliojet.css.impl.property.content.CounterIncrement;
import net.zamasoft.foliojet.css.impl.property.content.CounterReset;
import net.zamasoft.foliojet.css.impl.property.content.CounterSet;
import net.zamasoft.foliojet.css.impl.property.content.StringSet;
import net.zamasoft.foliojet.css.impl.property.text.Direction;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.table.EmptyCells;
import net.zamasoft.foliojet.css.impl.property.font.FontSize;
import net.zamasoft.foliojet.css.impl.property.font.FontVariant;
import net.zamasoft.foliojet.css.impl.property.font.FontWeight;
import net.zamasoft.foliojet.css.impl.property.box.Height;
import net.zamasoft.foliojet.css.impl.property.box.InlineSize;
import net.zamasoft.foliojet.css.impl.property.box.BlockSize;
import net.zamasoft.foliojet.css.impl.property.box.MinInlineSize;
import net.zamasoft.foliojet.css.impl.property.box.MaxInlineSize;
import net.zamasoft.foliojet.css.impl.property.box.MinBlockSize;
import net.zamasoft.foliojet.css.impl.property.box.MaxBlockSize;
import net.zamasoft.foliojet.css.impl.property.text.Hyphens;
import net.zamasoft.foliojet.css.impl.property.text.LetterSpacing;
import net.zamasoft.foliojet.css.impl.property.font.LineHeight;
import net.zamasoft.foliojet.css.impl.property.content.ListStyleImage;
import net.zamasoft.foliojet.css.impl.property.content.ListStylePosition;
import net.zamasoft.foliojet.css.impl.property.content.ListStyleType;
import net.zamasoft.foliojet.css.impl.property.box.MaxHeight;
import net.zamasoft.foliojet.css.impl.property.box.MaxWidth;
import net.zamasoft.foliojet.css.impl.property.box.MinHeight;
import net.zamasoft.foliojet.css.impl.property.box.MinWidth;
import net.zamasoft.foliojet.css.impl.property.page.Orphans;
import net.zamasoft.foliojet.css.impl.property.box.Overflow;
import net.zamasoft.foliojet.css.impl.property.page.PageBreakAfter;
import net.zamasoft.foliojet.css.impl.property.page.PageBreakBefore;
import net.zamasoft.foliojet.css.impl.property.page.PageBreakInside;
import net.zamasoft.foliojet.css.impl.property.content.Quotes;
import net.zamasoft.foliojet.css.impl.property.table.TableLayout;
import net.zamasoft.foliojet.css.impl.property.text.TextAlign;
import net.zamasoft.foliojet.css.impl.property.text.TextDecoration;
import net.zamasoft.foliojet.css.impl.property.text.TextIndent;
import net.zamasoft.foliojet.css.impl.property.text.TextTransform;
import net.zamasoft.foliojet.css.impl.property.text.TextOrientation;
import net.zamasoft.foliojet.css.impl.property.text.UnicodeBidi;
import net.zamasoft.foliojet.css.impl.property.box.VerticalAlign;
import net.zamasoft.foliojet.css.impl.property.box.ContentVisibility;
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
import net.zamasoft.foliojet.css.impl.property.text.WritingModeVariant;
import net.zamasoft.foliojet.css.impl.property.shorthand.BoxSidesShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BorderRadiusShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.WritingModeStandard;
import net.zamasoft.foliojet.css.impl.property.box.BoxSizing;
import net.zamasoft.foliojet.css.impl.property.font.CSSUnicodeRange;
import net.zamasoft.foliojet.css.impl.property.column.ColumnCount;
import net.zamasoft.foliojet.css.impl.property.column.ColumnFill;
import net.zamasoft.foliojet.css.impl.property.column.ColumnGap;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleColor;
import net.zamasoft.foliojet.css.impl.property.shorthand.ColumnRuleShorthand;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleStyle;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleWidth;
import net.zamasoft.foliojet.css.impl.property.column.ColumnSpan;
import net.zamasoft.foliojet.css.impl.property.column.ColumnWidth;
import net.zamasoft.foliojet.css.impl.property.container.ContainerName;
import net.zamasoft.foliojet.css.impl.property.container.ContainerType;
import net.zamasoft.foliojet.css.impl.property.shorthand.ContainerShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.ColumnsShorthand;
import net.zamasoft.foliojet.css.impl.property.box.Opacity;
import net.zamasoft.foliojet.css.impl.property.font.Src;
import net.zamasoft.foliojet.css.impl.property.text.PaintOrder;
import net.zamasoft.foliojet.css.impl.property.text.TextAlignLast;
import net.zamasoft.foliojet.css.impl.property.text.TextJustify;
import net.zamasoft.foliojet.css.impl.property.shorthand.TextCombineShorthand;
import net.zamasoft.foliojet.css.impl.property.text.TextEmphasisColor;
import net.zamasoft.foliojet.css.impl.property.text.TextEmphasisPosition;
import net.zamasoft.foliojet.css.impl.property.shorthand.TextEmphasisShorthand;
import net.zamasoft.foliojet.css.impl.property.text.TextEmphasisStyle;
import net.zamasoft.foliojet.css.impl.property.text.TextFillColor;
import net.zamasoft.foliojet.css.impl.property.text.TextShadow;
import net.zamasoft.foliojet.css.impl.property.text.TextStrokeColor;
import net.zamasoft.foliojet.css.impl.property.shorthand.TextStrokeShorthand;
import net.zamasoft.foliojet.css.impl.property.text.TextStrokeWidth;
import net.zamasoft.foliojet.css.impl.property.box.Transform;
import net.zamasoft.foliojet.css.impl.property.box.TransformOrigin;
import net.zamasoft.foliojet.css.impl.property.text.WordBreak;
import net.zamasoft.foliojet.css.impl.property.text.TextWrapStyle;
import net.zamasoft.foliojet.css.impl.property.shorthand.TextWrapShorthand;
import net.zamasoft.foliojet.css.impl.property.text.WordWrap;
import net.zamasoft.foliojet.css.impl.property.ext.CSSJBreakCharacters;
import net.zamasoft.foliojet.css.impl.property.ext.CSSJFontPolicy;
import net.zamasoft.foliojet.css.impl.property.ext.CSSJNoBreakCharacters;
import net.zamasoft.foliojet.css.impl.property.ext.CSSJRuby;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJAutoWidth;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJHtmlAlign;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJHtmlCellPadding;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJHtmlTableBorder;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJInternalImage;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJInternalLink;
import net.zamasoft.foliojet.css.impl.property.shorthand.BackgroundShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BorderBottomShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BorderLeftShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BorderRightShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BorderShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BorderTopShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.FontShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.ListStyleShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.OverflowShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.WritingModeShorthand;
import net.zamasoft.foliojet.css.impl.property.border.BorderWidth;
import net.zamasoft.foliojet.css.impl.property.border.BorderStyle;
import net.zamasoft.foliojet.css.impl.property.border.BorderRadius;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.MaskImage;
import net.zamasoft.foliojet.css.impl.property.border.BorderColor;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.page.PageBleed;
import net.zamasoft.foliojet.css.impl.property.page.PageMarks;
import net.zamasoft.foliojet.css.impl.property.page.PageSize;

/**
 * @author MIYABE Tatsuhiko
 */
public final class ElementPropertySet extends PropertySet {
	private static final Map<PrimitivePropertyInfo, Short> CODES = new HashMap<PrimitivePropertyInfo, Short>();

	private static short CODE_SIZE = 0;

	public static int getCodeSize() {
		return CODE_SIZE;
	}

	/** Registered primitive properties used to copy computed style values. */
	public static java.util.Set<PrimitivePropertyInfo> getPrimitiveProperties() {
		return PRIMITIVE_PROPERTIES;
	}

	public static short getCode(PrimitivePropertyInfo info) {
		Short s = (Short) CODES.get(info);
		if (s == null) {
			return -1;
		}
		return s.shortValue();
	}

	private void reg(PrimitivePropertyInfo info) {
		put(info);
		regCode(info);
	}

	/**
	 * Registers the second and subsequent components of a composite property.
	 * Only the representative (first component) is associated with the name; the others receive cascade codes only.
	 */
	private void regCode(PrimitivePropertyInfo info) {
		CODES.put(info, (short) CODE_SIZE++);
	}

	private ElementPropertySet() {
		reg(Display.INFO);
		reg(CSSPosition.INFO);
		reg(CSSFloat.INFO);
		reg(Clear.INFO);
		reg(CSSColor.INFO);
		reg(Inset.TOP);
		reg(Inset.LEFT);
		reg(Inset.BOTTOM);
		reg(Inset.RIGHT);
		reg(Inset.BLOCK_START);
		reg(Inset.BLOCK_END);
		reg(Inset.INLINE_START);
		reg(Inset.INLINE_END);
		reg(Width.INFO);
		reg(Height.INFO);
		reg(InlineSize.INFO);
		reg(BlockSize.INFO);
		reg(LineHeight.INFO);
		reg(MinWidth.INFO);
		reg(MaxWidth.INFO);
		reg(MinHeight.INFO);
		reg(MaxHeight.INFO);
		reg(MinInlineSize.INFO);
		reg(MaxInlineSize.INFO);
		reg(MinBlockSize.INFO);
		reg(MaxBlockSize.INFO);
		reg(BorderColor.TOP);
		reg(BorderColor.LEFT);
		reg(BorderColor.RIGHT);
		reg(BorderColor.BOTTOM);
		reg(BorderStyle.TOP);
		reg(BorderStyle.LEFT);
		reg(BorderStyle.RIGHT);
		reg(BorderStyle.BOTTOM);
		reg(BorderWidth.TOP);
		reg(BorderWidth.LEFT);
		reg(BorderWidth.RIGHT);
		reg(BorderWidth.BOTTOM);
		reg(net.zamasoft.foliojet.css.impl.property.border.BorderImageSource.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.border.BorderImageSlice.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.border.BorderImageWidth.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.border.BorderImageOutset.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.border.BorderImageRepeat.INFO);
		reg(Margin.TOP);
		reg(Margin.LEFT);
		reg(Margin.RIGHT);
		reg(Margin.BOTTOM);
		reg(Margin.BLOCK_START);
		reg(Margin.BLOCK_END);
		reg(Margin.INLINE_START);
		reg(Margin.INLINE_END);
		reg(Padding.TOP);
		reg(Padding.LEFT);
		reg(Padding.RIGHT);
		reg(Padding.BOTTOM);
		reg(Padding.BLOCK_START);
		reg(Padding.BLOCK_END);
		reg(Padding.INLINE_START);
		reg(Padding.INLINE_END);
		reg(VerticalAlign.INFO);
		reg(ZIndex.INFO);
		reg(Visibility.INFO);
		reg(ContentVisibility.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.Appearance.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.ForcedColorAdjust.INFO);
		reg(Overflow.INFO_X);
		reg(Overflow.INFO_Y);
		// Logical axes (css-overflow-3, 2026-08-30)
		reg(Overflow.INFO_BLOCK);
		reg(Overflow.INFO_INLINE);
		reg(Clip.INFO);
		reg(MaskImage.INFO);
		// The mask longhands and shorthand. Keeping only mask-image and dropping
		// the others can produce the opposite of the intended appearance.
		reg(net.zamasoft.foliojet.css.impl.property.box.MaskPosition.INFO_X);
		regCode(net.zamasoft.foliojet.css.impl.property.box.MaskPosition.INFO_Y);
		reg(net.zamasoft.foliojet.css.impl.property.box.MaskSize.INFO_WIDTH);
		regCode(net.zamasoft.foliojet.css.impl.property.box.MaskSize.INFO_HEIGHT);
		reg(net.zamasoft.foliojet.css.impl.property.box.MaskRepeat.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.MaskOrigin.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.MaskClip.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.MaskMode.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.MaskComposite.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.MaskShorthand.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.ClipPath.INFO);
		// css-shapes-1(2026-08-29)
		reg(net.zamasoft.foliojet.css.impl.property.box.ShapeOutside.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.ShapeMargin.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.ShapeImageThreshold.INFO);
		reg(CSSFontFamily.INFO);
		reg(CSSFontStyle.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontVariantCaps.INFO);
		reg(FontWeight.INFO);
		reg(FontSize.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontFeatureSettings.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontVariantLigatures.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontVariantAlternates.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontVariantEastAsian.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontVariantNumeric.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontPalette.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontSynthesisWeight.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontSynthesisStyle.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontSynthesisSmallCaps.INFO);
		// Grid G0(consult-codex-2026-07-31-grid.txt)
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks.COLUMNS);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks.ROWS);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.COLUMN_START);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.COLUMN_END);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.ROW_START);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridPlacement.ROW_END);
		reg(net.zamasoft.foliojet.css.impl.property.grid.RowGap.INFO);
		// Grid extensions (2026-08-29, 50-site sweep): grid-template-areas,
		// grid-auto-flow, grid-auto-columns/rows, aspect-ratio
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridTemplateAreas.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridAutoFlow.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks.AUTO_COLUMNS);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks.AUTO_ROWS);
		reg(net.zamasoft.foliojet.css.impl.property.box.AspectRatio.INFO);
		// Grid G5a(consult-codex-2026-07-31-grid-g5.txt)
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.JUSTIFY_ITEMS);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_ITEMS);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.JUSTIFY_SELF);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_SELF);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.JUSTIFY_CONTENT);
		reg(net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_CONTENT);
		// Flex F1a(consult-codex-2026-08-02-flexbox.txt)
		reg(net.zamasoft.foliojet.css.impl.property.flex.FlexDirectionProperty.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.flex.FlexWrapProperty.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.GROW);
		reg(net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.SHRINK);
		reg(net.zamasoft.foliojet.css.impl.property.flex.FlexBasisProperty.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.flex.OrderProperty.INFO);
		reg(TextIndent.INFO);
		reg(TextAlign.INFO);
		// text-decoration-line (separated from the shorthand on 2026-08-29), color, and related settings
		reg(TextDecoration.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.TextDecorationColor.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.TextDecorationAux.STYLE);
		reg(net.zamasoft.foliojet.css.impl.property.text.TextDecorationAux.THICKNESS);
		reg(net.zamasoft.foliojet.css.impl.property.text.TextDecorationAux.UNDERLINE_OFFSET);
		reg(net.zamasoft.foliojet.css.impl.property.text.TextUnderlinePosition.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.TextDecorationShorthand.INFO);
		reg(LetterSpacing.INFO);
		// Japanese text spacing A1/T1b (consult-codex-2026-07-31-text-spacing.txt)
		reg(net.zamasoft.foliojet.css.impl.property.text.TextAutospace.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.TextSpacingTrim.INFO);
		// Tate-chu-yoko type (internal: set by TextCombineShorthand)
		reg(net.zamasoft.foliojet.css.impl.property.text.TextCombineMode.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.HangingPunctuation.INFO);
		// Named pages N1b (consult-codex-2026-07-31-named-pages.txt)
		reg(net.zamasoft.foliojet.css.impl.property.page.PageProperty.INFO);
		reg(WordSpacing.INFO);
		reg(TextTransform.INFO);
		reg(UnicodeBidi.INFO);
		reg(WhiteSpace.INFO);
		reg(Direction.INFO);
		reg(BackgroundColor.INFO);
		reg(BackgroundImage.INFO);
		reg(BackgroundRepeat.INFO);
		reg(BackgroundAttachment.INFO);
		reg(BackgroundPosition.INFO_X);
		regCode(BackgroundPosition.INFO_Y);
		reg(net.zamasoft.foliojet.css.impl.property.background.BackgroundPositionX.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.background.BackgroundPositionY.INFO);
		reg(Content.INFO);
		reg(Quotes.INFO);
		reg(CounterReset.INFO);
		reg(CounterSet.INFO);
		reg(CounterIncrement.INFO);
		reg(StringSet.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.content.BookmarkLevel.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.content.BookmarkLabel.INFO);
		reg(ListStyleType.INFO);
		reg(ListStylePosition.INFO);
		reg(ListStyleImage.INFO);
		reg(CaptionSide.INFO);
		reg(TableLayout.INFO);
		reg(BorderCollapse.INFO);
		reg(EmptyCells.INFO);
		reg(BorderSpacing.INFO_H);
		regCode(BorderSpacing.INFO_V);
		reg(PageBreakBefore.INFO);
		reg(PageBreakAfter.INFO);
		reg(PageBreakInside.INFO);
		reg(Orphans.INFO);
		reg(Widows.INFO);

		// font-face
		reg(Src.INFO);
		reg(CSSUnicodeRange.INFO);

		// shorthand
		put(BorderShorthand.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.FontSynthesisShorthand.INFO);
		put(BorderTopShorthand.INFO);
		put(BorderLeftShorthand.INFO);
		put(BorderRightShorthand.INFO);
		put(BorderBottomShorthand.INFO);
		put(BoxSidesShorthand.BORDER_COLOR);
		put(BoxSidesShorthand.BORDER_STYLE);
		put(BoxSidesShorthand.BORDER_WIDTH);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.BorderImageShorthand.INFO);
		put(BoxSidesShorthand.MARGIN);
		put(BoxSidesShorthand.INSET);
		put(BoxSidesShorthand.PADDING);
		put(OverflowShorthand.INFO);
		put(FontShorthand.INFO);
		put(FontVariant.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.GridLineShorthand.COLUMN);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.GridLineShorthand.ROW);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.GridAreaShorthand.INFO);
		// grid-template / grid(2026-08-29)
		put(net.zamasoft.foliojet.css.impl.property.shorthand.GridTemplateShorthand.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.GridShorthand.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.FlexShorthand.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.FlexFlowShorthand.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.GapShorthand.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.PlaceShorthand.ITEMS);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.PlaceShorthand.SELF);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.PlaceShorthand.CONTENT);
		put(BackgroundShorthand.INFO);
		put(ListStyleShorthand.INFO);

		// Compatibility
		alias("windows", Widows.INFO);
		// Official css-break-3 names (page-break-* are legacy css2 names). The value parser
		// already accepts Level 3 values such as page/column/recto/verso (2026-08-22).
		alias("break-before", PageBreakBefore.INFO);
		alias("break-after", PageBreakAfter.INFO);
		alias("break-inside", PageBreakInside.INFO);

		// CSS3
		reg(BackgroundBlendMode.INFO);
		reg(BackgroundClip.INFO);
		reg(BackgroundOrigin.INFO);
		reg(BackgroundSize.INFO_WIDTH);
		regCode(BackgroundSize.INFO_HEIGHT);
		reg(BlockFlow.INFO);
		reg(WritingModeVariant.INFO);
		reg(TextOrientation.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.RubyAlign.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.RubyMerge.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.RubyOverhang.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.RubyPosition.INFO);
		reg(BoxSizing.INFO);
		// CSS Images 3: fitting the content of replaced elements (2026-08-27)
		reg(net.zamasoft.foliojet.css.impl.property.box.ObjectFit.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.ObjectPosition.INFO_X);
		regCode(net.zamasoft.foliojet.css.impl.property.box.ObjectPosition.INFO_Y);
		reg(TextAlignLast.INFO);
		reg(TextJustify.INFO);
		put(WritingModeShorthand.INFO);
		put(WritingModeStandard.INFO);
		reg(WordWrap.INFO);
		reg(WordBreak.INFO);
		reg(TextWrapStyle.INFO);
		put(TextWrapShorthand.INFO);
		reg(Hyphens.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.HyphenateCharacter.INFO);
		// line-break / tab-size (css-text-3), font-stretch (font-width in css-fonts-4),
		// individual transforms translate/rotate/scale (css-transforms-2),
		// zoom (css-viewport). 2026-08-29
		reg(net.zamasoft.foliojet.css.impl.property.text.LineBreak.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.TabSize.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.font.FontStretch.INFO);
		alias("font-width", net.zamasoft.foliojet.css.impl.property.font.FontStretch.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.Translate.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.Rotate.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.Scale.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.Zoom.INFO);
		reg(ColumnCount.INFO);
		reg(ColumnWidth.INFO);
		reg(ColumnGap.INFO);
		reg(ColumnRuleStyle.INFO);
		reg(ColumnRuleColor.INFO);
		reg(ColumnRuleWidth.INFO);
		reg(ColumnFill.INFO);
		reg(ColumnSpan.INFO);
		put(ColumnRuleShorthand.INFO);
		put(ColumnsShorthand.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.image.ImageOrientation.INFO);
		reg(TextEmphasisStyle.INFO);
		reg(TextEmphasisColor.INFO);
		reg(TextEmphasisPosition.INFO);
		reg(Opacity.INFO);
		// mix-blend-mode/isolation (compositing-1) and text-overflow (css-overflow-3), 2026-08-29
		reg(net.zamasoft.foliojet.css.impl.property.box.MixBlendMode.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.Isolation.INFO);
		// box-decoration-break (css-break-3), 2026-11-15
		reg(net.zamasoft.foliojet.css.impl.property.box.BoxDecorationBreak.INFO);
		// filter (filter-effects-1), 2026-08-29
		reg(net.zamasoft.foliojet.css.impl.property.box.Filter.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.TextOverflow.INFO);
		// @container G2 (2026-08-15 stage 2, development record)
		reg(ContainerType.INFO);
		reg(ContainerName.INFO);
		put(ContainerShorthand.INFO);
		reg(BorderRadius.BOTTOM_RIGHT);
		reg(BorderRadius.TOP_LEFT);
		reg(BorderRadius.TOP_RIGHT);
		reg(BorderRadius.BOTTOM_LEFT);
		put(BorderRadiusShorthand.INFO);
		// box-shadow / outline(2026-08-29)
		reg(net.zamasoft.foliojet.css.impl.property.box.BoxShadow.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.border.OutlineWidth.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.border.OutlineStyle.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.border.OutlineColor.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.border.OutlineOffset.INFO);
		put(net.zamasoft.foliojet.css.impl.property.shorthand.OutlineShorthand.INFO);
		put(TextEmphasisShorthand.INFO);
		alias("text-emphasis", TextEmphasisShorthand.INFO);
		alias("text-emphasis-style", TextEmphasisStyle.INFO);
		alias("text-emphasis-color", TextEmphasisColor.INFO);
		put(TextCombineShorthand.INFO);
		reg(Transform.INFO);
		reg(TransformOrigin.INFO_X);
		regCode(TransformOrigin.INFO_Y);
		reg(TextStrokeWidth.INFO);
		reg(TextStrokeColor.INFO);
		reg(TextFillColor.INFO);
		reg(PaintOrder.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.text.InitialLetter.INFO);
		// font-variation-settings: applies only as an @font-face descriptor
		// (FontVariationSettings Javadoc). Register it on elements to assign a cascade
		// code (pitfall: CSSStyle.set silently drops it if no code exists).
		reg(net.zamasoft.foliojet.css.impl.property.font.FontVariationSettings.INFO);
		put(TextStrokeShorthand.INFO);
		reg(TextShadow.INFO);

		alias("-webkit-transform", Transform.INFO);
		alias("-webkit-appearance", net.zamasoft.foliojet.css.impl.property.box.Appearance.INFO);
		alias("-moz-appearance", net.zamasoft.foliojet.css.impl.property.box.Appearance.INFO);
		alias("-webkit-filter", net.zamasoft.foliojet.css.impl.property.box.Filter.INFO);
		alias("-webkit-transform-origin", TransformOrigin.INFO_X);
		alias("-moz-transform", Transform.INFO);
		alias("-moz-transform-origin", TransformOrigin.INFO_X);

		alias("-webkit-text-stroke-width", TextStrokeWidth.INFO);
		alias("-webkit-text-stroke-color", TextStrokeColor.INFO);
		alias("-webkit-text-fill-color", TextFillColor.INFO);
		alias("-webkit-text-stroke", TextStrokeShorthand.INFO);
		alias("-webkit-text-decoration", net.zamasoft.foliojet.css.impl.property.shorthand.TextDecorationShorthand.INFO);
		alias("-webkit-text-decoration-line", TextDecoration.INFO);
		alias("-webkit-text-decoration-color", net.zamasoft.foliojet.css.impl.property.text.TextDecorationColor.INFO);
		alias("-webkit-text-decoration-style", net.zamasoft.foliojet.css.impl.property.text.TextDecorationAux.STYLE);
		alias("-webkit-text-underline-position", net.zamasoft.foliojet.css.impl.property.text.TextUnderlinePosition.INFO);
		alias("-webkit-background-clip", BackgroundClip.INFO);
		alias("-webkit-mask-image", MaskImage.INFO);
		alias("-webkit-mask-position", net.zamasoft.foliojet.css.impl.property.box.MaskPosition.INFO_X);
		alias("-webkit-mask-size", net.zamasoft.foliojet.css.impl.property.box.MaskSize.INFO_WIDTH);
		alias("-webkit-mask-repeat", net.zamasoft.foliojet.css.impl.property.box.MaskRepeat.INFO);
		alias("-webkit-mask", net.zamasoft.foliojet.css.impl.property.shorthand.MaskShorthand.INFO);
		alias("-webkit-clip-path", net.zamasoft.foliojet.css.impl.property.box.ClipPath.INFO);
		alias("-webkit-shape-outside", net.zamasoft.foliojet.css.impl.property.box.ShapeOutside.INFO);
		alias("-webkit-shape-margin", net.zamasoft.foliojet.css.impl.property.box.ShapeMargin.INFO);
		alias("-webkit-shape-image-threshold",
				net.zamasoft.foliojet.css.impl.property.box.ShapeImageThreshold.INFO);

		// Vendor-prefixed multi-column layout (2026-08-29). Standard names are implemented;
		// real sites also specify -webkit-/-moz- for backward compatibility. Accept aliases only.
		for (final String prefix : new String[] { "-webkit-", "-moz-" }) {
			alias(prefix + "column-count", ColumnCount.INFO);
			alias(prefix + "column-width", ColumnWidth.INFO);
			alias(prefix + "column-gap", ColumnGap.INFO);
			alias(prefix + "column-rule-style", ColumnRuleStyle.INFO);
			alias(prefix + "column-rule-color", ColumnRuleColor.INFO);
			alias(prefix + "column-rule-width", ColumnRuleWidth.INFO);
			alias(prefix + "column-fill", ColumnFill.INFO);
			alias(prefix + "column-span", ColumnSpan.INFO);
			alias(prefix + "column-rule", ColumnRuleShorthand.INFO);
			alias(prefix + "columns", ColumnsShorthand.INFO);
			// Legacy -webkit-column-break-* preceded break-*. The value sets are identical.
			alias(prefix + "column-break-before", PageBreakBefore.INFO);
			alias(prefix + "column-break-after", PageBreakAfter.INFO);
			alias(prefix + "column-break-inside", PageBreakInside.INFO);
		}
		// Logical shorthands (2026-08-29)
		for (final net.zamasoft.foliojet.css.property.ShorthandPropertyInfo info : //
				net.zamasoft.foliojet.css.impl.property.shorthand.LogicalBoxShorthand.all()) {
			put(info);
		}
		reg(net.zamasoft.foliojet.css.impl.property.font.FontKerning.INFO);
		// -webkit-line-clamp / line-clamp (2026-08-29, 24 real sites).
		// Approximate with a height limit + overflow:hidden (see BoxStyleMapper).
		reg(net.zamasoft.foliojet.css.impl.property.box.LineClamp.INFO);
		alias("-webkit-line-clamp", net.zamasoft.foliojet.css.impl.property.box.LineClamp.INFO);
		// all (css-cascade-4). Accepts only CSS-wide keywords and distributes them to all longhands.
		put(net.zamasoft.foliojet.css.impl.property.shorthand.AllShorthand.INFO);
		// Logical border shorthands such as border-inline-start (2026-08-29)
		for (final net.zamasoft.foliojet.css.property.ShorthandPropertyInfo info : //
				net.zamasoft.foliojet.css.impl.property.shorthand.LogicalBorderShorthand.all()) {
			put(info);
		}
		// Shorthands for both logical borders, such as border-block / border-inline (2026-08-30)
		for (final net.zamasoft.foliojet.css.property.ShorthandPropertyInfo info : //
				net.zamasoft.foliojet.css.impl.property.shorthand.LogicalBorderAxisShorthand.all()) {
			put(info);
		}
		// Vendor-prefixed aliases (2026-08-29, observations from 50 sites). Standard names
		// are implemented; sites also specify prefixes for backward compatibility. Accept aliases only.
		alias("-webkit-box-sizing", BoxSizing.INFO);
		alias("-webkit-box-decoration-break", net.zamasoft.foliojet.css.impl.property.box.BoxDecorationBreak.INFO);
		alias("-moz-box-sizing", BoxSizing.INFO);
		alias("-ms-transform", Transform.INFO);
		alias("-o-transform", Transform.INFO);
		alias("-ms-transform-origin", TransformOrigin.INFO_X);
		alias("-o-transform-origin", TransformOrigin.INFO_X);
		alias("-o-object-fit", net.zamasoft.foliojet.css.impl.property.box.ObjectFit.INFO);
		alias("-o-object-position", net.zamasoft.foliojet.css.impl.property.box.ObjectPosition.INFO_X);
		alias("-webkit-text-decoration", TextDecoration.INFO);
		alias("-webkit-border-radius", BorderRadiusShorthand.INFO);
		alias("-moz-border-radius", BorderRadiusShorthand.INFO);
		alias("-webkit-background-size", BackgroundSize.INFO_WIDTH);
		alias("-moz-background-size", BackgroundSize.INFO_WIDTH);
		alias("-webkit-hyphens", Hyphens.INFO);
		alias("-moz-hyphens", Hyphens.INFO);
		alias("-ms-hyphens", Hyphens.INFO);
		alias("-webkit-font-feature-settings", net.zamasoft.foliojet.css.impl.property.font.FontFeatureSettings.INFO);
		alias("-moz-font-feature-settings", net.zamasoft.foliojet.css.impl.property.font.FontFeatureSettings.INFO);
		alias("-moz-opacity", Opacity.INFO);
		alias("-webkit-padding-start", Padding.INLINE_START);
		alias("-webkit-padding-end", Padding.INLINE_END);
		alias("-webkit-margin-start", Margin.INLINE_START);
		alias("-webkit-margin-end", Margin.INLINE_END);
		alias("-webkit-margin-before", Margin.BLOCK_START);
		alias("-webkit-margin-after", Margin.BLOCK_END);
		alias("-webkit-padding-before", Padding.BLOCK_START);
		alias("-webkit-padding-after", Padding.BLOCK_END);
		// Flexbox (2012 -webkit-/-ms- prefixes; the value sets match the standard)
		alias("-webkit-flex-direction", net.zamasoft.foliojet.css.impl.property.flex.FlexDirectionProperty.INFO);
		alias("-ms-flex-direction", net.zamasoft.foliojet.css.impl.property.flex.FlexDirectionProperty.INFO);
		alias("-webkit-flex-wrap", net.zamasoft.foliojet.css.impl.property.flex.FlexWrapProperty.INFO);
		alias("-ms-flex-wrap", net.zamasoft.foliojet.css.impl.property.flex.FlexWrapProperty.INFO);
		alias("-webkit-flex-grow", net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.GROW);
		alias("-ms-flex-positive", net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.GROW);
		alias("-webkit-flex-shrink", net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.SHRINK);
		alias("-ms-flex-negative", net.zamasoft.foliojet.css.impl.property.flex.FlexFactor.SHRINK);
		alias("-webkit-flex-basis", net.zamasoft.foliojet.css.impl.property.flex.FlexBasisProperty.INFO);
		alias("-ms-flex-preferred-size", net.zamasoft.foliojet.css.impl.property.flex.FlexBasisProperty.INFO);
		alias("-webkit-order", net.zamasoft.foliojet.css.impl.property.flex.OrderProperty.INFO);
		alias("-ms-flex-order", net.zamasoft.foliojet.css.impl.property.flex.OrderProperty.INFO);
		alias("-webkit-flex", net.zamasoft.foliojet.css.impl.property.shorthand.FlexShorthand.INFO);
		alias("-ms-flex", net.zamasoft.foliojet.css.impl.property.shorthand.FlexShorthand.INFO);
		alias("-webkit-flex-flow", net.zamasoft.foliojet.css.impl.property.shorthand.FlexFlowShorthand.INFO);
		alias("-ms-flex-flow", net.zamasoft.foliojet.css.impl.property.shorthand.FlexFlowShorthand.INFO);
		alias("-webkit-justify-content", net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.JUSTIFY_CONTENT);
		alias("-webkit-align-items", net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_ITEMS);
		alias("-webkit-align-self", net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_SELF);
		alias("-webkit-align-content", net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty.ALIGN_CONTENT);
		// -ms-flex-pack/-ms-flex-align, etc. (2011 version) use different value names
		// (start/end/justify/distribute), so translate them to the standard names (2026-08-29).
		for (final net.zamasoft.foliojet.css.impl.property.flex.LegacyFlexAlignmentAlias info : //
				net.zamasoft.foliojet.css.impl.property.flex.LegacyFlexAlignmentAlias.all()) {
			put(info);
		}
		// Flow-relative corner radii (css-logical-1): their physical corner follows writing-mode and direction
		// (2026-10-08; before, aliases of the horizontal ltr corners)
		reg(BorderRadius.START_START);
		reg(BorderRadius.START_END);
		reg(BorderRadius.END_START);
		reg(BorderRadius.END_END);

		alias("oeb-column-number", ColumnCount.INFO);
		alias("-epub-writing-mode", WritingModeStandard.INFO);
		alias("-epub-text-align-last", TextAlignLast.INFO);
		alias("-epub-text-emphasis-style", TextEmphasisStyle.INFO);
		alias("-epub-text-emphasis-color", TextEmphasisColor.INFO);
		alias("-epub-text-emphasis", TextEmphasisShorthand.INFO);
		alias("-epub-text-combine", TextCombineShorthand.INFO);
		alias("-epub-column-count", ColumnCount.INFO);
		alias("-epub-column-width", ColumnWidth.INFO);
		alias("-epub-column-gap", ColumnGap.INFO);
		alias("-epub-column-rule-style", ColumnRuleStyle.INFO);
		alias("-epub-column-rule-color", ColumnRuleColor.INFO);
		alias("-epub-column-rule-width", ColumnRuleWidth.INFO);
		alias("-epub-column-fill", ColumnFill.INFO);
		alias("-epub-column-span", ColumnSpan.INFO);
		alias("-epub-column-rule", ColumnRuleShorthand.INFO);
		alias("-epub-columns", ColumnsShorthand.INFO);
		// The rest of the EPUB 3 prefixed names (2026-10-08). Without -epub-text-orientation the Electronic Book
		// Publishing Association template's .upright left characters sideways in vertical writing.
		alias("-epub-text-orientation", TextOrientation.INFO);
		alias("-epub-line-break", net.zamasoft.foliojet.css.impl.property.text.LineBreak.INFO);
		alias("-epub-word-break", WordBreak.INFO);
		alias("-epub-hyphens", Hyphens.INFO);
		alias("-epub-text-transform", TextTransform.INFO);
		alias("-epub-text-emphasis-position", TextEmphasisPosition.INFO);
		alias("-epub-text-underline-position",
				net.zamasoft.foliojet.css.impl.property.text.TextUnderlinePosition.INFO);
		alias("-epub-ruby-position", net.zamasoft.foliojet.css.impl.property.text.RubyPosition.INFO);
		// text-combine-horizontal: the earlier name of text-combine-upright
		alias("-epub-text-combine-horizontal", TextCombineShorthand.INFO);
		alias("text-combine-horizontal", TextCombineShorthand.INFO);
		// The -webkit- names that Chrome still accepts for these (2026-10-08, CSS.supports in Chrome 154). E-book
		// style sheets write them next to the -epub- and standard names; an EPUB with 150 items logged 4950
		// "unsupported" warnings. -webkit-text-combine-upright, -webkit-word-break and -webkit-text-align-last are not
		// in Chrome and stay unsupported.
		alias("-webkit-writing-mode", WritingModeStandard.INFO);
		alias("-webkit-text-orientation", TextOrientation.INFO);
		alias("-webkit-text-emphasis-style", TextEmphasisStyle.INFO);
		alias("-webkit-text-emphasis-color", TextEmphasisColor.INFO);
		alias("-webkit-text-emphasis", TextEmphasisShorthand.INFO);
		alias("-webkit-text-emphasis-position", TextEmphasisPosition.INFO);
		alias("-webkit-line-break", net.zamasoft.foliojet.css.impl.property.text.LineBreak.INFO);
		alias("-webkit-text-combine", TextCombineShorthand.INFO);
		alias("-webkit-ruby-position", net.zamasoft.foliojet.css.impl.property.text.RubyPosition.INFO);

		alias("transform", Transform.INFO);
		alias("transform-origin", TransformOrigin.INFO_X);
		alias("background-size", BackgroundSize.INFO_WIDTH);
		alias("block-flow", BlockFlow.INFO);
		alias("text-align-last", TextAlignLast.INFO);
		alias("writing-mode", WritingModeStandard.INFO);
		alias("word-wrap", WordWrap.INFO);
		alias("overflow-wrap", WordWrap.INFO);
		alias("text-combine-upright", TextCombineShorthand.INFO);
		alias("column-count", ColumnCount.INFO);
		alias("column-width", ColumnWidth.INFO);
		alias("column-gap", ColumnGap.INFO);
		alias("column-rule-style", ColumnRuleStyle.INFO);
		alias("column-rule-color", ColumnRuleColor.INFO);
		alias("column-rule-width", ColumnRuleWidth.INFO);
		alias("column-fill", ColumnFill.INFO);
		alias("column-span", ColumnSpan.INFO);
		alias("column-rule", ColumnRuleShorthand.INFO);
		// Legacy prefixed gap (2026-08-29, 59/51/51 occurrences in the 50-site sweep).
		// Legacy aliases from css-align-3 §8.4: treat grid-*-gap as the corresponding
		// gap/column-gap/row-gap declaration.
		alias("grid-gap", net.zamasoft.foliojet.css.impl.property.shorthand.GapShorthand.INFO);
		alias("grid-column-gap", ColumnGap.INFO);
		alias("grid-row-gap", net.zamasoft.foliojet.css.impl.property.grid.RowGap.INFO);
		alias("columns", ColumnsShorthand.INFO);

		// Logical border properties (2026-08-03). The 12 border-block-start-* and related properties.
		for (net.zamasoft.foliojet.css.impl.property.border.LogicalBorder info : //
				net.zamasoft.foliojet.css.impl.property.border.LogicalBorder.all()) {
			reg(info);
		}

		// Extensions
		reg(CSSJFontPolicy.INFO);
		reg(CSSJRuby.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.ext.CSSJWarichu.INFO);
		reg(CSSJBreakCharacters.INFO);
		reg(CSSJNoBreakCharacters.INFO);

		reg(CSSJAutoWidth.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.internal.CSSJInternalAutoBlockSize.INFO);
		reg(net.zamasoft.foliojet.css.impl.property.box.FieldSizing.INFO);
		reg(CSSJHtmlAlign.INFO);
		reg(CSSJHtmlCellPadding.INFO);
		reg(CSSJHtmlTableBorder.INFO);
		reg(CSSJInternalImage.INFO);
		reg(CSSJInternalLink.INFO);

		// @page-only properties: assign cascade codes only (limit name resolution to
		// PagePropertySet; do not accept size on elements).
		regCode(PageSize.INFO);
		regCode(PageMarks.INFO);
		regCode(PageBleed.INFO);
	}

	private static final PropertySet INSTANCE = new ElementPropertySet();
	private static final java.util.Set<PrimitivePropertyInfo> PRIMITIVE_PROPERTIES = java.util.Set.copyOf(CODES.keySet());

	public static PropertySet getInstance() {
		return INSTANCE;
	}
}
