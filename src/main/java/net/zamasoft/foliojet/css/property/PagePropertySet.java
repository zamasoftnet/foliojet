package net.zamasoft.foliojet.css.property;

import net.zamasoft.foliojet.css.impl.property.background.BackgroundAttachment;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundColor;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundImage;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundPosition;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundRepeat;
import net.zamasoft.foliojet.css.impl.property.content.CounterIncrement;
import net.zamasoft.foliojet.css.impl.property.content.CounterReset;
import net.zamasoft.foliojet.css.impl.property.content.Quotes;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontFamily;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontStyle;
import net.zamasoft.foliojet.css.impl.property.font.FontSize;
import net.zamasoft.foliojet.css.impl.property.font.FontVariant;
import net.zamasoft.foliojet.css.impl.property.font.FontWeight;
import net.zamasoft.foliojet.css.impl.property.font.LineHeight;
import net.zamasoft.foliojet.css.impl.property.shorthand.FontShorthand;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.impl.property.text.Direction;
import net.zamasoft.foliojet.css.impl.property.text.LetterSpacing;
import net.zamasoft.foliojet.css.impl.property.text.TextAlign;
import net.zamasoft.foliojet.css.impl.property.text.TextIndent;
import net.zamasoft.foliojet.css.impl.property.text.TextTransform;
import net.zamasoft.foliojet.css.impl.property.text.WhiteSpace;
import net.zamasoft.foliojet.css.impl.property.text.WordSpacing;
import net.zamasoft.foliojet.css.impl.property.box.Visibility;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundSize;
import net.zamasoft.foliojet.css.impl.property.shorthand.BoxSidesShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BackgroundShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BorderShorthand;
import net.zamasoft.foliojet.css.impl.property.shorthand.BorderSideShorthand;
import net.zamasoft.foliojet.css.impl.property.border.BorderWidth;
import net.zamasoft.foliojet.css.impl.property.border.BorderStyle;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.border.BorderColor;
import net.zamasoft.foliojet.css.impl.property.page.PageBleed;
import net.zamasoft.foliojet.css.impl.property.page.PageMarks;
import net.zamasoft.foliojet.css.impl.property.page.PageSize;

/**
 * @author MIYABE Tatsuhiko
 */
public final class PagePropertySet extends PropertySet {
	private static final PropertySet INSTANCE = new PagePropertySet();

	private PagePropertySet() {
		put(BoxSidesShorthand.MARGIN, Margin.TOP, Margin.LEFT, Margin.RIGHT, Margin.BOTTOM);
		put(BorderShorthand.INFO, BorderSideShorthand.TOP, BorderSideShorthand.LEFT, BorderSideShorthand.RIGHT,
				BorderSideShorthand.BOTTOM);
		put(BoxSidesShorthand.BORDER_COLOR, BorderColor.TOP, BorderColor.LEFT, BorderColor.RIGHT,
				BorderColor.BOTTOM);
		put(BoxSidesShorthand.BORDER_STYLE, BorderStyle.TOP, BorderStyle.LEFT, BorderStyle.RIGHT,
				BorderStyle.BOTTOM);
		put(BoxSidesShorthand.BORDER_WIDTH, BorderWidth.TOP, BorderWidth.LEFT, BorderWidth.RIGHT,
				BorderWidth.BOTTOM);
		put(BoxSidesShorthand.PADDING, Padding.TOP, Padding.LEFT, Padding.RIGHT, Padding.BOTTOM);
		// Associate only the representative (first component) of a composite property with its name
		put(BackgroundShorthand.INFO, BackgroundColor.INFO, BackgroundImage.INFO, BackgroundRepeat.INFO,
				BackgroundAttachment.INFO, BackgroundPosition.INFO_X);
		put(CounterIncrement.INFO, CounterReset.INFO);
		// 2026-12-24: the inherited properties of the page context (css-page-3, page properties), which the page-margin boxes
		// inherit, as in Chrome 160. They were all "unsupported" here: only a margin box's own rule could set them.
		put(CSSColor.INFO, Direction.INFO, Visibility.INFO, Quotes.INFO);
		put(FontShorthand.INFO, CSSFontFamily.INFO, FontSize.INFO, CSSFontStyle.INFO, FontVariant.INFO, FontWeight.INFO,
				LineHeight.INFO);
		put(LetterSpacing.INFO, WordSpacing.INFO, TextAlign.INFO, TextIndent.INFO, TextTransform.INFO, WhiteSpace.INFO);
		put(BackgroundSize.INFO_WIDTH);
		// Page size, marks and bleed
		put(PageSize.INFO);
		put(PageMarks.INFO);
		put(PageBleed.INFO);
	}

	public static PropertySet getInstance() {
		return INSTANCE;
	}
}
