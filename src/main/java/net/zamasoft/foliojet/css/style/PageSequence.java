package net.zamasoft.foliojet.css.style;

import java.awt.geom.AffineTransform;
import java.util.function.Consumer;

import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.Declaration;
import net.zamasoft.foliojet.css.StyleContext;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.page.PageBleed;
import net.zamasoft.foliojet.css.impl.property.page.PageMarks;
import net.zamasoft.foliojet.css.impl.property.page.PageSize;
import net.zamasoft.foliojet.css.impl.property.box.Side;
import net.zamasoft.foliojet.css.impl.property.content.CounterIncrement;
import net.zamasoft.foliojet.css.impl.property.content.CounterReset;
import net.zamasoft.foliojet.css.lang.LanguageProfile;
import net.zamasoft.foliojet.css.lang.LanguageProfileBundle;
import net.zamasoft.foliojet.css.util.BoxValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.CounterSetValue;
import net.zamasoft.foliojet.css.value.PageSizeValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.DocumentBuilder;
import net.zamasoft.foliojet.layout.box.impl.PageBox;
import net.zamasoft.foliojet.layout.box.params.Background;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.OverflowMode;
import net.zamasoft.foliojet.layout.box.params.PageBreakMode;
import net.zamasoft.foliojet.layout.box.params.RectBorder;
import net.zamasoft.foliojet.layout.box.params.RectFrame;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.imposition.Imposition;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.foliojet.ua.impl.Impositions;
import net.zamasoft.foliojet.layout.visitor.Visitor;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.AbortException;
import net.zamasoft.foliojet.ua.PassContext;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.props.OutputPageLimitAbort;
import net.zamasoft.foliojet.ua.props.UAProps;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;

/**
 * Page lifecycle: page creation, {@code @page} styles and counters, blank-page checks
 * and rollback, drawing, and completion of imposition (split out of StyleBuilder on
 * 2026-07-30).
 *
 * <p>
 * <b>Order is the contract</b>: {@code nextPage} runs
 * imposition.nextPageSide →
 * {@code @page} declaration and counter application; {@code drawPage} runs
 * blank-page check (rollback) → imposition.nextPage → flow → fixed →
 * margin boxes → DisplayListDumper → drawer.draw → closePage.
 * </p>
 */
final class PageSequence {
	private final UserAgent ua;
	private final StyleContext styleContext;
	private final Imposition imposition;
	private final DocumentBuilder doc;
	private final AbsoluteLengthValue[] margins;

	/** Current body page, used to determine width before constructing footnotes. */
	private PageBox currentPage;

	PageBox getCurrentPage() {
		return this.currentPage;
	}

	/**
	 * Warning for the reserved counter ({@code pages}). Delegates both checking and
	 * warning to StyleBuilder to share the once-per-document flag with author-side
	 * counter processing (StyleBuilder).
	 */
	private final Consumer<String> reservedCounterWarner;

	private CSSElement pageElement = null;
	private CSSElement firstPageElement;
	private int pageNumber = 0;

	/** The page number before this document's first page: the pages of the documents before it in this output. */
	private final int startPageNumber;

	/**
	 * The page group of this document (CSS GCPM 3 §3.2, 2026-10-28): the {@code page} of its html, or of its body. A
	 * document starts on a new page, so its root or body with a page name makes a group of all its pages; groups made
	 * by elements inside the body are not read.
	 */
	private String pageGroup = null;

	private boolean bodyPageGroup = false;

	/**
	 * The number of the group's first page: the first page of the document with the group's name (0 before it). Pages
	 * before it (an html::before ahead of the body's name) are not in the group; pages after it are, whatever their
	 * names (GCPM 3's broadside example).
	 */
	private int pageGroupStart = 0;

	/** Where the current page is ({@link #nextPage}), for its margin boxes when it is drawn. */
	private net.zamasoft.foliojet.css.PagePosition currentPosition = net.zamasoft.foliojet.css.PagePosition.NONE;

	int getPageNumber() {
		return this.pageNumber;
	}
	private int maxPageNumber = Integer.MAX_VALUE;

	/**
	 * Number of pages actually output (2026-07-28, css-break-3 §4.4).
	 */
	private int emittedPages = 0;

	/**
	 * Cross-page registry of tagged PDF structure elements
	 * (2026-07-30). One per document (this PageSequence), wired to each page's PageBox.
	 * Harmless for untagged/non-PDF output, where no lookup occurs.
	 */
	private final net.zamasoft.foliojet.layout.box.impl.TaggedStructureContext structContext = new net.zamasoft.foliojet.layout.box.impl.TaggedStructureContext();

	/**
	 * Previous page side, retained to restore the side of a discarded page
	 * ({@link #nextPage()} advances it with {@code imposition.nextPageSide()}).
	 */
	private CSSElement previousPageSide = null;

	/** Amount added by {@code @page} counter-increment on this page. */
	private Value[] appliedPageIncrements = null;

	/** Whether the page counter was automatically incremented for this page (css-page-3 §6.1). */
	private boolean appliedAutoPageIncrement = false;

	/** Root page background (promoted from HTML/BODY). */
	private Background background = null;

	/** Layout direction (determined from HTML/BODY writing-mode). */
	private WritingMode progression = WritingMode.TB;

	/**
	 * The root's direction and sideways variant (HTML/BODY, as {@link #progression}). The page box is the containing
	 * block of the root, of fixed boxes and of absolutely positioned boxes without a positioned ancestor, and its
	 * start sides are the root's (2026-12-24: it was always left to right, so in a right-to-left document an
	 * over-constrained fixed header kept its left inset and a root of a set width stood at the left; Chrome takes
	 * the body's direction, else the root element's, for the viewport).
	 */
	private byte direction = net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_LTR;
	private net.zamasoft.foliojet.layout.box.params.WritingModeVariant writingModeVariant = net.zamasoft.foliojet.layout.box.params.WritingModeVariant.NORMAL;

	PageSequence(final UserAgent ua, final StyleContext styleContext, final Imposition imposition,
			final DocumentBuilder doc, final Consumer<String> reservedCounterWarner) {
		this.ua = ua;
		this.styleContext = styleContext;
		this.imposition = imposition;
		this.doc = doc;
		this.reservedCounterWarner = reservedCounterWarner;
		this.pageNumber = ua.getPassContext().getPageNumber();
		this.startPageNumber = this.pageNumber;

		// Page width
		{
			String s = UAProps.OUTPUT_PAGE_WIDTH.getString(ua);
			AbsoluteLengthValue length = ValueUtils.toAbsoluteLength(this.ua, false, s);
			if (length != null) {
				double l = length.getLength();
				this.imposition.setPageWidth(l);
				if (this.imposition.getNote() != null) {
					this.imposition.setNote(this.imposition.getNote() + " / width " + s);
				}
			} else {
				this.ua.message(MessageCodes.WARN_BAD_IO_PROPERTY, UAProps.OUTPUT_PAGE_WIDTH.name, s);
			}
		}

		// Page height
		{
			String s = UAProps.OUTPUT_PAGE_HEIGHT.getString(ua);
			AbsoluteLengthValue length = ValueUtils.toAbsoluteLength(this.ua, false, s);
			if (length != null) {
				double l = length.getLength();
				this.imposition.setPageHeight(l);
				if (this.imposition.getNote() != null) {
					this.imposition.setNote(this.imposition.getNote() + " / height " + s);
				}
			} else {
				this.ua.message(MessageCodes.WARN_BAD_IO_PROPERTY, UAProps.OUTPUT_PAGE_HEIGHT.name, s);
			}
		}
		Impositions.setupImposition(this.ua, this.imposition);

		// Margins
		{
			// Read once for the pages and for the page area media queries measure (2026-10-11)
			this.margins = net.zamasoft.foliojet.css.util.ConfiguredPage.margins(ua, true);
		}

		// Maximum page count
		this.maxPageNumber = ua.getPageLimit();
	}

	CSSElement getPageElement() {
		return this.pageElement;
	}

	WritingMode getProgression() {
		return this.progression;
	}

	void setProgression(final WritingMode progression) {
		this.progression = progression;
		if (this.ua instanceof net.zamasoft.foliojet.ua.impl.AbstractUserAgent aua) {
			// Allow the output side (page-split SVG manifest) to record page progression direction
			aua.setPageProgression(progression);
		}
	}

	void setInlineProgression(final byte direction,
			final net.zamasoft.foliojet.layout.box.params.WritingModeVariant writingModeVariant) {
		this.direction = direction;
		this.writingModeVariant = writingModeVariant;
	}

	/**
	 * Promotes the HTML/BODY background to the root page background.
	 *
	 * @return true if promoted (the caller sets the element's background to NULL)
	 */
	boolean promoteRootBackground(final Background background) {
		if (this.background == null && background != Background.NULL_BACKGROUND) {
			this.background = background;
			return true;
		}
		return false;
	}

	/** Whether document overflow clips the viewport's line axis, independently of any element's box. */
	private boolean clipViewportOverflow;

	/** The first HTML body child considered for propagation; retained to make repeated mapping idempotent. */
	private CSSElement overflowBody;

	/**
	 * CSS Overflow 3 section 3.3: the root's overflow belongs to the viewport. If an HTML root is visible on both
	 * axes, use its first HTML body child's overflow instead. The source element gets used overflow: visible.
	 * Test only the element and its immediate parent, without a tree walk or a change to computed CSS values.
	 */
	boolean promoteViewportOverflow(final CSSStyle style, final OverflowMode overflow) {
		final CSSElement element = style.getCSSElement();
		if (style.isAnonStyle() || element == null || element.isPseudoElement()) {
			return false;
		}
		// PC_ROOT also marks nested html elements in XML input; use the document's actual root identity.
		final CSSStyle root = this.ua.getDocumentContext().getRootStyle();
		if (root == null) {
			return false;
		}
		if (element != root.getCSSElement()) {
			final CSSStyle parent = style.getParentStyle();
			if (!net.zamasoft.foliojet.xml.vocab.XHTML.BODY_ELEM.equalsElement(element) || parent == null
					|| parent.isAnonStyle() || parent.getCSSElement() != root.getCSSElement()
					|| !net.zamasoft.foliojet.xml.vocab.XHTML.HTML_ELEM.equalsElement(root.getCSSElement())
					|| net.zamasoft.foliojet.css.impl.property.box.Overflow.get(root) != OverflowMode.VISIBLE) {
				return false;
			}
			if (this.overflowBody == null) {
				this.overflowBody = element;
			} else if (this.overflowBody != element) {
				return false;
			}
		}
		if (overflow == OverflowMode.VISIBLE) {
			return false;
		}
		this.clipViewportOverflow = true;
		return true;
	}

	PageBreakMode getPageSide() {
		if (this.pageElement.isPseudoClass(CSSElement.PC_EVEN)) {
			return PageBreakMode.VERSO;
		}
		if (this.pageElement.isPseudoClass(CSSElement.PC_ODD)) {
			return PageBreakMode.RECTO;
		}
		return PageBreakMode.AUTO;
	}

	/**
	 * Page name from the next generated page onward (named pages; null=unnamed).
	 * Boundary resolution (BreakableBuilder) sets it before a page break. Capture the
	 * finalized value in {@link #pageName} at nextPage() so it does not affect resolution
	 * for a page already generated.
	 */
	private String pendingPageName;

	/** Name of the current (already generated) page (for declarations, running headers, and blank-page checks). */
	private String pageName;

	/** Document default size for size:auto (captured at the first nextPage). */
	private double defaultPageWidth = -1, defaultPageHeight = -1;

	void setPageName(final String pageName) {
		this.pendingPageName = pageName;
	}

	String getPageName() {
		// Boundary comparison target = page name of content about to be placed = pending
		return this.pendingPageName;
	}

	/**
	 * The style of the page context.
	 *
	 * <p>
	 * 2026-12-24: the page-margin boxes inherit from it. It took only box properties, and a margin box began from
	 * the initial values: {@code @page { font: 12px serif }} was "unsupported" and the margin boxes kept 16px.
	 * </p>
	 *
	 * <p>
	 * It does not inherit from the root element, except custom properties. css-page-3 and Chrome have it inherit
	 * everything, the writing mode too: the folios of a vertical book ({@code html { writing-mode: vertical-rl }})
	 * would lie on their side unless every margin box said {@code horizontal-tb}, and the book templates here count
	 * on horizontal ones.
	 * </p>
	 *
	 * @param blank as for {@link StyleContext#pageMarginBoxes(CSSElement, String, boolean)}
	 */
	private CSSStyle pageStyle(final CSSElement element, final String name, final boolean blank) {
		Declaration declaration = this.styleContext.pageContext(element, name, blank);
		CSSStyle pageStyle = CSSStyle.getCSSStyle(this.ua, null, element);
		pageStyle.setCustomPropertyFallback(this.ua.getDocumentContext().getRootStyle());

		// Default margins
		if (this.margins != null) {
			// Top, right, bottom and left (ConfiguredPage.margins)
			pageStyle.set(Margin.TOP, this.margins[0]);
			pageStyle.set(Margin.RIGHT, this.margins[1]);
			pageStyle.set(Margin.BOTTOM, this.margins[2]);
			pageStyle.set(Margin.LEFT, this.margins[3]);
		}

		declaration.applyProperties(pageStyle);
		return pageStyle;
	}

	private BlockParams pageParams(final CSSStyle pageStyle) {
		final BlockParams params = new BlockParams();
		params.flow = this.progression;
		params.direction = this.direction;
		params.writingModeVariant = this.writingModeVariant;
		params.fontStyle = pageStyle.getFontStyle();
		params.fontManager = this.ua.getFontManager();
		final LanguageProfile lang = LanguageProfileBundle.getLanguageProfile(pageStyle.getCSSElement().lang);
		params.lineBreakRules = lang.getTextBreakingRules(pageStyle);
		return params;
	}

	private Dimension pageSize(final CSSStyle pageStyle) {
		final PageSizeValue pageSize = PageSize.get(pageStyle);
		final double[] resolvedSize = pageSize.resolve(this.defaultPageWidth, this.defaultPageHeight);
		double width = resolvedSize[0];
		double height = resolvedSize[1];

		if ((this.doc.getPageMode() & (DocumentBuilder.PAGE_MODE_CONTINUOUS | DocumentBuilder.PAGE_MODE_SLIDES)) != 0) {
			// The block axis grows. Follow the page's writing mode (params.flow), not the binding side (2026-10-24):
			// vertical-lr is bound on the left and output.print-mode can bind either side, and a vertical page given an
			// auto height broke PageBox, which takes its line from the height.
			if (this.progression == WritingMode.TB) {
				// Horizontal writing
				return Dimension.create(width, height, LengthType.ABSOLUTE, LengthType.AUTO);
			} else {
				// Vertical writing
				return Dimension.create(width, height, LengthType.AUTO, LengthType.ABSOLUTE);
			}
		} else {
			return Dimension.create(width, height, LengthType.ABSOLUTE, LengthType.ABSOLUTE);
		}
	}

	/**
	 * A slide's least size (2026-10-23): the page size along the block axis, which is auto ({@link #pageSize}), unless
	 * output.auto-height asks for pages as tall as their content.
	 */
	private Dimension pageMinSize(final CSSStyle pageStyle) {
		if ((this.doc.getPageMode() & DocumentBuilder.PAGE_MODE_SLIDES) == 0 || UAProps.OUTPUT_AUTO_HEIGHT.getBoolean(this.ua)) {
			return Dimension.ZERO_DIMENSION;
		}
		final Dimension size = this.pageSize(pageStyle);
		return Dimension.create(size.getWidth(), size.getHeight(), LengthType.ABSOLUTE, LengthType.ABSOLUTE);
	}

	private Insets pageMargin(final CSSStyle pageStyle) {
		// Margins
		Value marginTop = Margin.get(pageStyle, Side.TOP);
		Value marginRight = Margin.get(pageStyle, Side.RIGHT);
		Value marginBottom = Margin.get(pageStyle, Side.BOTTOM);
		Value marginLeft = Margin.get(pageStyle, Side.LEFT);
		return BoxValueUtils.toInsets(marginTop, marginRight, marginBottom, marginLeft);
	}

	private RectFrame pageFrame(final CSSStyle pageStyle, final Insets margin, final Background background) {
		final RectBorder pageBorder = BoxStyleMapper.createRectBorder(pageStyle);
		final Insets pagePadding = BoxValueUtils.toInsets(Padding.get(pageStyle, Side.TOP),
				Padding.get(pageStyle, Side.RIGHT), Padding.get(pageStyle, Side.BOTTOM), Padding.get(pageStyle, Side.LEFT));
		return RectFrame.create(margin, pageBorder, background, pagePadding);
	}

	private CSSElement footnotePageElement(final int emitted) {
		CSSElement element = this.firstPageElement;
		if (emitted > 0) {
			element = this.imposition.getNextPageSide(element);
			// After the first transition, the side is fixed or alternates. Advance virtual sides using actual rules
			// to handle intermediate EPUB sides and single-side starts. Do not rescan all pages for each query.
			if ((emitted & 1) == 0) element = this.imposition.getNextPageSide(element);
		}
		return element;
	}

	/**
	 * Queries the type area before reservation using only B's name and output page count.
	 * Shares style and size resolution with actual processing, but does not advance
	 * counters, imposition, or the current page. If B discards a blank page, only the generation
	 * advances; the side stays the same.
	 */
	net.zamasoft.foliojet.layout.FootnotePageProbe.PageGeometry footnotePageGeometry(final String name, final int emitted) {
		final CSSElement element = this.footnotePageElement(emitted);
		// A page ahead: the group as it stands, without starting it
		final int ahead = this.startPageNumber + emitted + 1;
		this.styleContext.setPagePosition(this.pageGroupStart == 0 ? new net.zamasoft.foliojet.css.PagePosition(
				ahead + this.ua.getPassContext().getPagesBefore(), 0, null) : this.position(ahead, name));
		final CSSStyle style;
		try {
			style = this.pageStyle(element, name, false);
		} finally {
			this.styleContext.setPagePosition(this.currentPosition);
		}
		final BlockParams params = this.pageParams(style);
		params.size = this.pageSize(style);
		params.minSize = this.pageMinSize(style);
		params.frame = this.pageFrame(style, this.pageMargin(style), Background.NULL_BACKGROUND);
		// Share inner-size calculations for percentage margins/border/padding with PageBox too. Do not draw or register.
		final PageBox geometry = new PageBox(params, this.ua);
		return new net.zamasoft.foliojet.layout.FootnotePageProbe.PageGeometry(
				geometry.getInnerWidth(), geometry.getInnerHeight(), params.flow);
	}

	/**
	 * The document's page group from its html ({@code body} false) or its body element's used {@code page} (2026-10-28):
	 * the body's wins, and is taken once.
	 */
	void setDocumentPageGroup(final boolean body, final String name) {
		if (body) {
			if (!this.bodyPageGroup) {
				this.pageGroup = name;
				this.bodyPageGroup = true;
			}
		} else if (!this.bodyPageGroup) {
			this.pageGroup = name;
		}
	}

	/** Where the page of this number and name is: in the output (after an EPUB item's pages before it), in the group. */
	private net.zamasoft.foliojet.css.PagePosition position(final int pageNumber, final String pageName) {
		if (this.pageGroupStart == 0 && this.pageGroup != null && this.pageGroup.equals(pageName)) {
			this.pageGroupStart = pageNumber;
		}
		final boolean inGroup = this.pageGroupStart != 0 && pageNumber >= this.pageGroupStart;
		return new net.zamasoft.foliojet.css.PagePosition(pageNumber + this.ua.getPassContext().getPagesBefore(),
				inGroup ? pageNumber - this.pageGroupStart + 1 : 0, inGroup ? this.pageGroup : null);
	}

	PageBox nextPage() {
		// Named pages: finalize this page's name
		this.pageName = this.pendingPageName;
		// Page style
		// nextPageSide() advances the side (recto/verso). Discarded pages do not consume
		// a side, so remember the value before advancing (discardPage restores it).
		this.previousPageSide = this.ua.getPassContext().getPageSide();
		if (this.previousPageSide == null && this.ua.getPassContext().getPagesBefore() > 0) {
			// The first page of a document that continues a book (an EPUB item laid out on its own, 2026-10-28): take the
			// side of the pages before it, so it is not :first and the sides alternate across the items
			CSSElement side = null;
			for (int i = this.ua.getPassContext().getPagesBefore(); i > 0; --i) {
				side = this.imposition.getNextPageSide(side);
			}
			this.ua.getPassContext().setPageSide(side);
		}
		this.pageElement = this.imposition.nextPageSide();
		if (this.firstPageElement == null) this.firstPageElement = this.pageElement;
		// The number this page gets below (a discarded page gives it back)
		this.currentPosition = this.position(this.pageNumber + 1, this.pageName);
		this.styleContext.setPagePosition(this.currentPosition);
		CSSStyle pageStyle = this.pageStyle(this.pageElement, this.pageName, false);

		// Reset page counters
		Value[] resets = CounterReset.get(pageStyle);
		if (resets != null) {
			for (int i = 0; i < resets.length; ++i) {
				CounterSetValue counterSet = (CounterSetValue) resets[i];
				String name = counterSet.getName();
				if (StyleBuilder.isReservedCounterName(name)) {
					this.reservedCounterWarner.accept(name);
					continue;
				}
				int value = counterSet.getValue();
				this.ua.getPassContext().getCounterScope(0, true).reset(name, value);
			}
		}

		// Increment page counters
		Value[] increments = CounterIncrement.get(pageStyle);
		boolean pageIncremented = false;
		if (increments != null) {
			final PassContext pc = this.ua.getPassContext();
			for (int i = 0; i < increments.length; ++i) {
				CounterSetValue counterSet = (CounterSetValue) increments[i];
				String name = counterSet.getName();
				if (StyleBuilder.isReservedCounterName(name)) {
					this.reservedCounterWarner.accept(name);
					continue;
				}
				int delta = counterSet.getValue();
				pc.getCounterScope(0, true).increment(name, delta);
				pageIncremented |= "page".equals(name);
			}
		}
		if (!pageIncremented) {
			// The page counter automatically increments for each page (css-page-3 §6.1).
			// An explicit page entry in @page counter-increment takes precedence.
			this.ua.getPassContext().getCounterScope(0, true).increment("page", 1);
		}
		// Discarded pages do not consume a number (discardPage restores it in the same order)
		this.appliedPageIncrements = increments;
		this.appliedAutoPageIncrement = !pageIncremented;

		// Apply the root style
		if (this.background == null) {
			this.background = Background.NULL_BACKGROUND;
		}

		final BlockParams params = this.pageParams(pageStyle);

		// Page size (@page size overrides output defaults). Always restore size:auto
		// to the document defaults captured initially: drawPage rewrites the current imposition
		// values to the previous page's size, so using them would leak state.
		if (this.defaultPageWidth <= 0) {
			this.defaultPageWidth = this.imposition.getPageWidth();
			this.defaultPageHeight = this.imposition.getPageHeight();
		}
		// Crop marks and bleed (2026-08-02): override output.marks / output.trims
		// only when explicitly specified in CSS (same approach as size:auto).
		final net.zamasoft.foliojet.css.value.PageMarksValue marks = PageMarks.get(pageStyle);
		if (marks != net.zamasoft.foliojet.css.value.PageMarksValue.UNSPECIFIED) {
			this.imposition.setCrop(marks.isCrop());
			this.imposition.setCross(marks.isCross());
			if ((marks.isCrop() || marks.isCross()) && this.imposition.getTrimTop() == 0
					&& this.imposition.getTrimRight() == 0 && this.imposition.getTrimBottom() == 0
					&& this.imposition.getTrimLeft() == 0) {
				// If output.marks remains none, the cutting margin is zero, so restore the default
				// (1 cm) when CSS declares crop marks (2026-08-29).
				// Marks are drawn in the cutting margin; zero width places them outside the sheet and hides them.
				final double d = net.zamasoft.pdfg2d.pdf.util.PDFUtils.POINTS_PER_CM;
				this.imposition.setTrims(d, d, d, d);
			}
		}
		final double bleed = PageBleed.get(pageStyle);
		// When output.trim-inset is specified, the bleed already lies within the print area.
		// Expanding the cutting margin again with CSS bleed would double it.
		if (bleed >= 0 && this.imposition.getTrimInset() == 0) {
			// Declaring bleed in CSS expresses an intent to draw that far beyond the trim line
			// (user report, 2026-08-29). Set the bleed allowance to the same width so content
			// is not clipped at the trim line. Previously it remained zero,
			// so the bleed area stayed white even when bleed was specified.
			// Do not make the cutting margin narrower than bleed. **Do not narrow it from its current size**
			// either: crop marks are drawn within the cutting margin, farther out than the bleed
			// (PrinterMarks uses twice cuttingMargin). Reducing the cutting margin to the bleed
			// width places crop marks outside the sheet and hides them.
			final double trim = Math.max(bleed, Math.max(Math.max(this.imposition.getTrimTop(),
					this.imposition.getTrimRight()),
					Math.max(this.imposition.getTrimBottom(), this.imposition.getTrimLeft())));
			this.imposition.setTrims(trim, trim, trim, trim);
			this.imposition.setCuttingMargin(bleed);
		}

		params.size = this.pageSize(pageStyle);
		params.minSize = this.pageMinSize(pageStyle);
		params.overflow = OverflowMode.VISIBLE;
		Insets margin = this.pageMargin(pageStyle);

		// Page box background (css-page-3 §3, 2026-09-01). PageBox draws the page-specific
		// background across the whole sheet first, then overlays the canvas background promoted
		// from html/body inside the margins as a normal frame background.
		// Border and padding (css-page-3 §3.1, 2026-09-03): @page border/padding lie inside
		// the margins by the same rules as elements; the type area (page area) lies inside them.
		// Drawn by frames() in PageBox.drawFlow (same path as element frames).
		final Background pageBackground = BoxStyleMapper.createBackground(pageStyle);
		params.frame = this.pageFrame(pageStyle, margin, this.background);

		this.pageNumber++;
		// Negative means unlimited (not just -1; until 2026-10-05, -2 or below aborted immediately)
		if (this.maxPageNumber >= 0 && this.pageNumber > this.maxPageNumber) {
			short code = MessageCodes.ERROR_OUT_OF_PAGE_LIMIT;
			String[] args = new String[] { String.valueOf(this.maxPageNumber) };
			ua.message(code, args);
			if (UAProps.OUTPUT_PAGE_LIMIT_ABORT.get(ua) == OutputPageLimitAbort.NORMAL) {
				throw new AbortException(AbortException.ABORT_NORMAL);
			}
			throw new AbortException(AbortException.ABORT_FORCE);
		}
		this.ua.message(MessageCodes.INFO_PAGE_NUMBER, String.valueOf(this.pageNumber));
		final PageBox pageBox = new PageBox(params, this.ua, pageBackground);
		if (this.currentPage != null) {
			pageBox.takePendingAbsolutes(this.currentPage);
		}
		// Extend the @page background to the bleed. Use the greater of CSS bleed and
		// the bleed allowance determined by imposition (output.cutting-margin, etc.).
		pageBox.setBleed(Math.max(bleed, this.imposition.getCuttingMargin()));
		this.currentPage = pageBox;
		return pageBox;
	}

	/**
	 * Returns whether output can be omitted because this page <b>draws nothing on paper</b>
	 * (added 2026-07-28, css-break-3 §4.4; the full check moved from StyleBuilder).
	 * Checks all five categories: body text, {@code @page} background, fixed positioning,
	 * legacy, and margin box declarations. Does not count crop marks or page numbers.
	 */
	private boolean paintsNothing(final PageBox pageBox, final boolean lastPage, final boolean closedByForcedBreak) {
		if (pageBox.isRenamedByNamedTransition()) {
			// Blank page closed by a page-name transition at page start.
			// Discard even with running header declarations or a forced-break origin: equivalent
			// to replacing an unfinalized page with the old name by one with the new name
			// (destination content always follows a transition break, so the PDF cannot have zero pages).
			return true;
		}
		if (lastPage && (this.emittedPages == 0 || pageBox.hasPendingAbsolutes())) {
			// **Do not create a zero-page PDF**. However, having output no pages yet is not
			// by itself a reason to retain one (2026-07-29): if subsequent pages have content,
			// the initial blank page can be discarded.
			//
			// Previously the first page was always retained, so **documents whose content began
			// on page 2 output a blank page 1**
			// (sweep seeds 597668 / 1954254; observations showed that only page 1 of 3
			// contained nothing but `drawer z=0`).
			//
			// The caller distinguishes `lastPage`: `RootBuilder.pageBreak` finalizes a page
			// at a break, so **there is a following page** (false);
			// `RootBuilder.finish` is the document end (true).
			//
			// From 2026-07-29 to 09-06, `closedByForcedBreak` was also a reason to retain a page
			// (interpreting {@code page-break-before:always} on the first element as an author's
			// request for a sheet before it). **Withdrawn** (2026-09-06, alongside the user report
			// "character boxes for tate-chu-yoko links"): there is no break point at the start of a document;
			// neither Chrome nor Prince creates a blank page (css-break-3 §3.1: page breaks can
			// occur only between boxes). Book CSS specifying {@code break-before: page} on each
			// article's initial section had produced a blank first page every time.
			// Discard an initial page that draws nothing even if it was closed by a forced break
			// (subsequent content prevents a zero-page document).
			return false;
		}
		if (this.emittedPages == 0 && closedByForcedBreak && !pageBox.isForcedBreakOrigin()
				&& !pageBox.paintsAnything()) {
			// Continuation of the withdrawal above (2026-09-06): discard the page preceding a forced
			// break at document start **even with running header/page number declarations** (2026-10-04).
			// Relying on the rule below to draw whenever margin boxes are declared caused a book
			// with running headers and break-before: right on its first h1 to gain a header-only first page
			// and a blank page for side alignment (found in the 時限暗号 (Time-Lock Cipher) book test).
			return true;
		}
		if (pageBox.isForcedBreakOrigin()) {
			// Author-intended blank page
			return false;
		}
		if (pageBox.paintsAnything()) {
			return false;
		}
		// Treat declared page margin boxes (running headers/page numbers) as drawing content
		this.styleContext.setPagePosition(this.currentPosition = this.position(this.pageNumber, this.pageName));
		return this.styleContext.pageMarginBoxes(this.pageElement, this.pageName).isEmpty();
	}

	/**
	 * Cancels a page that draws nothing (added 2026-07-28).
	 *
	 * <p>
	 * <b>Consumes neither a page number nor a side.</b> Reverses only what
	 * {@link #nextPage()} advanced, exactly and in reverse order.
	 * </p>
	 */
	private void discardPage() {
		final PassContext pc = this.ua.getPassContext();
		if (this.appliedAutoPageIncrement) {
			pc.getCounterScope(0, true).increment("page", -1);
		}
		if (this.appliedPageIncrements != null) {
			for (int i = 0; i < this.appliedPageIncrements.length; ++i) {
				final CounterSetValue counterSet = (CounterSetValue) this.appliedPageIncrements[i];
				final String name = counterSet.getName();
				if (StyleBuilder.isReservedCounterName(name)) {
					// nextPage() did not increment it either
					continue;
				}
				pc.getCounterScope(0, true).increment(name, -counterSet.getValue());
			}
		}
		pc.setPageSide(this.previousPageSide);
		--this.pageNumber;
	}

	boolean drawPage(final PageBox pageBox, final boolean lastPage, final boolean closedByForcedBreak)
			throws GraphicsException {
		// Do not output pages that draw nothing (css-break-3 §4.4). Check before
		// imposition.nextPage() (the point at which the PDF page is created):
		// avoid creating the page instead of creating and then canceling it.
		if (lastPage) {
			pageBox.setLastOfFlow();
		}
		if (this.paintsNothing(pageBox, lastPage, closedByForcedBreak)) {
			pageBox.skipEmptyFragment();
			// Discarding a sheet does not lose the assignment source's document order. Finalize empty-element
			// clear/string-set once and inherit it on the next page. Do not draw or register PDF objects.
			final Visitor assignmentVisitor = new net.zamasoft.foliojet.ua.impl.NopVisitor(this.ua);
			for (final var assignment : this.ua.getPassContext().getRunningRegistry().commitPage(pageBox)) {
				assignmentVisitor.visitAssignment(assignment);
			}
			assignmentVisitor.endPage();
			this.discardPage();
			return false;
		}
		// Commit assignment page ownership using the split/transferred tree from RootBuilder.
		final var assignments = this.ua.getPassContext().getRunningRegistry().commitPage(pageBox);
		// Determine page size
		if (UAProps.OUTPUT_EXPAND_WITH_CONTENT.getBoolean(ua)) {
			this.imposition.setPageWidth(pageBox.getVisualWidth());
			this.imposition.setPageHeight(pageBox.getVisualHeight());
		} else {
			this.imposition.setPageWidth(pageBox.getWidth());
			this.imposition.setPageHeight(pageBox.getHeight());
		}
		if (UAProps.OUTPUT_PAPER_WIDTH.getString(ua) == null) {
			this.imposition.fitPaperWidth();
		}
		if (UAProps.OUTPUT_PAPER_HEIGHT.getString(ua) == null) {
			this.imposition.fitPaperHeight();
		}

		if ((this.doc.getPageMode() & DocumentBuilder.PAGE_MODE_CONTINUOUS) != 0) {
			// Report height when it is automatic
			this.ua.message(MessageCodes.INFO_PAGE_HEIGHT, String.valueOf(pageBox.getHeight()));
		}

		// Drawing
		final GC gc = this.imposition.nextPage();

		if (UAProps.OUTPUT_EXPAND_WITH_CONTENT.getBoolean(ua)) {
			if (gc != null && pageBox.getVisualWidth() > pageBox.getWidth()) {
				gc.transform(AffineTransform.getTranslateInstance(pageBox.getVisualWidth() - pageBox.getWidth(), 0));
			}
			this.imposition.setPageWidth(pageBox.getWidth());
			this.imposition.setPageHeight(pageBox.getHeight());
			if (UAProps.OUTPUT_PAPER_WIDTH.getString(ua) == null) {
				this.imposition.fitPaperWidth();
			}
			if (UAProps.OUTPUT_PAPER_HEIGHT.getString(ua) == null) {
				this.imposition.fitPaperHeight();
			}
		}

		final AffineTransform marginT;
		GC.State marginState = null;
		if (gc != null) {
			AbsoluteInsets margin = pageBox.getFrame().margin;
			double xoff = margin.left;
			double yoff = margin.top;
			if (xoff != 0 || yoff != 0) {
				marginT = AffineTransform.getTranslateInstance(xoff, yoff);
			} else {
				marginT = null;
			}
			if (marginT != null) {
				marginState = gc.begin();
				gc.transform(marginT);
			}
		} else {
			marginT = null;
		}

		// Wire the structure declaration destination before building the display list (2026-07-30)
		// (declare during document-order traversal, preserving structure even when drawing follows z-order).
		// Also pass the cross-page registry (this.structContext)
		// so continuation fragments can append content to the StructElem from the first occurrence.
		if (gc instanceof net.zamasoft.pdfg2d.pdf.gc.PDFGC pdfgc
				&& pdfgc.getPDFGraphicsOutput() instanceof net.zamasoft.pdfg2d.pdf.PDFPageOutput structOut) {
			pageBox.setStructOutput(structOut, this.structContext);
		}
		final Visitor visitor = this.ua.getVisitor(gc);
		visitor.startPage();

		final Drawer drawer = new Drawer(0);

		// Flow
		pageBox.drawFlow(drawer, visitor, this.clipViewportOverflow);
		for (final var assignment : assignments) {
			visitor.visitAssignment(assignment);
		}

		if (gc != null) {
			// Footnote separator rule (after flow, before fixed; decorative, so artifact)
			pageBox.drawFootnoteSeparator(drawer);

			// Fixed
			pageBox.drawFixed(drawer, visitor);

			// Page margin boxes (css-page-3: drawn after body text, as specified)
			final var values = new net.zamasoft.foliojet.css.style.running.PageValueSnapshot(
					this.ua, this.pageElement, this.pageName);
			final var running = new net.zamasoft.foliojet.css.style.running.RunningRenderer(this.ua, values);
			// @page :blank (2026-10-04): a page begun by a forced break and closed without
			// drawing anything (e.g. a blank page inserted by left/right page breaks). This is known
			// only now, after content is finalized, so :blank affects only margin boxes.
			final boolean blank = pageBox.isForcedBreakOrigin() && !pageBox.paintsAnything();
			// Again at drawing: the body may have named the group after the page began
			this.styleContext.setPagePosition(this.currentPosition = this.position(this.pageNumber, this.pageName));
			MarginBoxes.draw(this.ua, this.styleContext, this.pageElement, this.pageName,
					() -> this.pageStyle(this.pageElement, this.pageName, blank), pageBox, drawer, visitor, running,
					blank);

		}
		// NopVisitor also finalizes the page state of string-set/named strings.
		visitor.endPage();

		// Execute drawing asynchronously
		// PDF drawing completes very quickly
		if (gc != null) {
			DisplayListDumper.dumpPage(drawer, this.pageNumber);
			// Draw with the approximate-rendering reporting path (2822) installed (2026-08-29)
			drawer.draw(net.zamasoft.foliojet.layout.util.ApproximationGC.wrap(gc, this.ua), pageBox.getWidth(),
					pageBox.getHeight());
			if (marginState != null) {
				marginState.close();
			}
		}
		// Clean up the cross-page registry (discard declarations for elements
		// not continued on this page, bounding retained data by the page's element count).
		this.structContext.endPage();
		this.imposition.closePage();
		++this.emittedPages;
		return true;
	}

	/**
	 * Finishes imposition and saves the page number to the pass context
	 * (called from {@code StyleBuilder.finish()}).
	 */
	void finish() throws GraphicsException {
		while (this.currentPage != null && this.currentPage.hasPendingAbsolutes()) {
			final PageBox previous = this.currentPage;
			final PageBox page = this.nextPage();
			page.prepareAbsolutePage(previous);
			this.drawPage(page, true, false);
		}
		net.zamasoft.foliojet.ua.impl.Impositions.finishDocument(this.ua, this.imposition);
		this.ua.getPassContext().setPageNumber(this.pageNumber);
	}
}
