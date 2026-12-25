package net.zamasoft.foliojet.css;

import java.awt.Font;
import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.helger.css.decl.CSSDeclaration;
import com.helger.css.decl.CSSFontFaceRule;
import com.helger.css.decl.CSSImportRule;
import com.helger.css.decl.CSSKeyframesBlock;
import com.helger.css.decl.CSSKeyframesRule;
import com.helger.css.decl.CSSLayerRule;
import com.helger.css.decl.CSSMediaExpression;
import com.helger.css.decl.CSSMediaQuery;
import com.helger.css.decl.CSSMediaRule;
import com.helger.css.decl.CSSPageMarginBlock;
import com.helger.css.decl.CSSPageRule;
import com.helger.css.decl.CSSSelector;
import com.helger.css.decl.CSSStyleRule;
import com.helger.css.decl.CSSUnknownRule;
import com.helger.css.decl.CSSSupportsConditionDeclaration;
import com.helger.css.decl.CSSSupportsConditionNegation;
import com.helger.css.decl.CSSSupportsConditionNested;
import com.helger.css.decl.CSSSupportsRule;
import com.helger.css.decl.CascadingStyleSheet;
import com.helger.css.decl.ECSSSupportsConditionOperator;
import com.helger.css.decl.ICSSPageRuleMember;
import com.helger.css.decl.ICSSSupportsConditionMember;
import com.helger.css.decl.ICSSTopLevelRule;
import com.helger.css.reader.CSSReader;

import net.zamasoft.foliojet.css.counterstyle.CounterStyleDef;
import net.zamasoft.foliojet.css.counterstyle.CounterStyleParser;
import net.zamasoft.foliojet.css.font.FontFeatureValues;
import net.zamasoft.foliojet.css.font.FontPaletteValues;
import net.zamasoft.foliojet.css.font.FontPaletteValues.BasePalette;
import com.helger.css.writer.CSSWriterSettings;

import net.zamasoft.foliojet.css.parser.CSSException;
import net.zamasoft.foliojet.css.parser.InputSource;
import net.zamasoft.foliojet.css.parser.SelectorConverter;
import net.zamasoft.foliojet.css.parser.AtRulePreludeRewriter;
import net.zamasoft.foliojet.css.parser.AttributeValueQuoter;
import net.zamasoft.foliojet.css.property.ElementPropertySet;
import net.zamasoft.foliojet.css.property.FontFacePropertySet;
import net.zamasoft.foliojet.css.property.PagePropertySet;
import net.zamasoft.foliojet.css.selector.Selector;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.Tokens;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontFamily;
import net.zamasoft.foliojet.css.impl.property.font.CSSFontStyle;
import net.zamasoft.foliojet.css.impl.property.font.FontWeight;
import net.zamasoft.foliojet.css.impl.property.font.CSSUnicodeRange;
import net.zamasoft.foliojet.css.impl.property.font.Src;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.props.UAProps;
import net.zamasoft.foliojet.xml.util.XMLUtils;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.util.URIHelper;
import net.zamasoft.pdfg2d.gc.font.FontFace;
import net.zamasoft.pdfg2d.gc.font.FontManager;

/**
 * Builds CSSStyleSheet directly from a stylesheet parsed by ph-css.
 *
 * @author MIYABE Tatsuhiko
 */
public class CSSStyleSheetBuilder {
	private static final Logger LOG = Logger.getLogger(CSSStyleSheetBuilder.class.getName());

	private static final int MAX_DEPTH = 10;

	/**
	 * The most style sheets one document imports with {@code @import}, all levels together.
	 *
	 * <p>
	 * The depth limit and the loop check look at the ancestors of an import only. A sheet that is imported several
	 * times is read and added every time, as the cascade asks (its rules come again, later), so sheets that import
	 * the next one three times each over the ten levels allowed asked for 3<sup>10</sup> readings of the last
	 * one. Real style sheets import a few dozen sheets at most.
	 * </p>
	 */
	private static final int MAX_IMPORTS = 1000;

	private final UserAgent ua;

	/** Stack of stylesheet URIs (import depth and cycle detection). */
	private final List<URI> uriStack = new ArrayList<URI>();

	/** The number of style sheets imported so far ({@link #MAX_IMPORTS}). */
	private int imports = 0;

	private CSSStyleSheet cssStyleSheet;

	/** Cascade origin of rules to add. Defaults to the document (author) stylesheet. */
	private Origin origin = Origin.AUTHOR;

	public CSSStyleSheetBuilder(UserAgent ua) {
		this.ua = ua;
	}

	public void setCSSStyleSheet(CSSStyleSheet cssStyleSheet) {
		this.cssStyleSheet = cssStyleSheet;
	}

	/**
	 * Sets the cascade origin for rules to be parsed by {@link #parse(InputSource)}.
	 * Switch this before and after loading the user agent default stylesheet.
	 *
	 * @param origin
	 */
	public void setOrigin(Origin origin) {
		this.origin = origin;
	}

	/**
	 * Parses a stylesheet and adds it to the CSSStyleSheet under construction.
	 */
	public void parse(InputSource source) throws IOException, CSSException {
		this.parse(source, Rule.NO_LAYER);
	}

	/** @param layer the layer an {@code @import ... layer} puts the stylesheet in, {@link Rule#NO_LAYER} otherwise */
	private void parse(final InputSource source, final int layer) throws IOException, CSSException {
		final String css = read(source.getReader());
		// A later pass skips the rules this source added in an earlier pass (CSSStyleSheet.beginPass)
		this.cssStyleSheet.beginSource(source.getURI() + '\n' + sha256(css));
		this.addRules(this.toSheet(css), source.getURI(), source.getEncoding(), layer);
	}

	/** A style sheet bundled with the engine as parsed. Nothing writes to it, so conversions can share it. */
	private record Bundled(String uri, String key, CascadingStyleSheet sheet) {
	}

	private static final Map<String, Bundled> BUNDLED = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * Adds a style sheet bundled with the engine (2026-10-31). Its rules are added for every pass of every conversion
	 * and of every chapter of a book, and reading its text was a large part of the time of a small document. It must not
	 * depend on the conversion when read: no {@code @supports selector()}.
	 *
	 * @param resource the name, relative to this class
	 */
	public void parseBundled(final String resource) throws IOException, CSSException {
		Bundled bundled = BUNDLED.get(resource);
		if (bundled == null) {
			try (Reader reader = new java.io.InputStreamReader(CSSStyleSheetBuilder.class.getResourceAsStream(resource),
					java.nio.charset.StandardCharsets.UTF_8)) {
				final String css = read(reader);
				final String uri = "net/zamasoft/foliojet/css/" + resource;
				bundled = new Bundled(uri, uri + '\n' + sha256(css), this.toSheet(css));
			}
			BUNDLED.put(resource, bundled);
		}
		this.cssStyleSheet.beginSource(bundled.key());
		this.addRules(bundled.sheet(), bundled.uri(), "UTF-8", Rule.NO_LAYER);
	}

	private CascadingStyleSheet toSheet(String css) throws CSSException {
		css = css.replace("{literal}", "").replace("{/literal}", "");
		// A byte order mark is no part of the text, as in browsers (2026-12-09, real-site round 24, irfca.org: the
		// stylesheet began with one, the @font-face of the upright Inter after it was invalid, and every word was set in
		// the italic face)
		if (!css.isEmpty() && css.charAt(0) == '\uFEFF') {
			css = css.substring(1);
		}
		// Implicitly close an unclosed comment at the end (see DeclarationParser;
		// ph-css lexical analysis cannot recover here and discards the entire sheet).
		css = DeclarationParser.closeUnterminatedComment(css);
		// A // starts no comment in CSS, but ph-css reads one: drop what a browser drops after it (see LineCommentRemover)
		css = net.zamasoft.foliojet.css.parser.LineCommentRemover.remove(css);
		// Digits outside ASCII (opacity: 0.７), on which ph-css drops the whole stylesheet (see NonAsciiDigitEscaper;
		// style attributes go through it too)
		css = net.zamasoft.foliojet.css.parser.NonAsciiDigitEscaper.escape(css);
		// Unknown at-rules without a block (Tailwind's @apply): ph-css loses the rest of the stylesheet after one (see
		// BlocklessAtRuleRemover); first, so that the rewriters below never see them
		css = net.zamasoft.foliojet.css.parser.BlocklessAtRuleRemover.remove(css);
		// A declaration such as "; !important;" makes ph-css lose the end of the enclosing @media block (see
		// JunkDeclarationRemover)
		css = net.zamasoft.foliojet.css.parser.JunkDeclarationRemover.remove(css);
		// url(none), on which ph-css throws and ends the conversion (see NoneUrlRewriter; style attributes go through
		// it too)
		css = net.zamasoft.foliojet.css.parser.NoneUrlRewriter.rewrite(css);
		// Unquoted attribute values that ph-css lexes as keywords ([data-active=false]) drop the rule; before the
		// preludes, so that selector() conditions see them quoted too.
		// ::placeholder and :placeholder-shown as the selectors of an empty field showing its placeholder (they matched
		// nothing; see PlaceholderSelectorRewriter); before the quoter, which reads what it writes
		css = net.zamasoft.foliojet.css.parser.PlaceholderSelectorRewriter.rewrite(css);
		// Custom properties named with a digit first (--100dvh): ph-css drops the rest of the block after one (see
		// CustomPropertyNameRewriter; style attributes go through it too, DeclarationParser.parseInline)
		css = net.zamasoft.foliojet.css.parser.CustomPropertyNameRewriter.rewrite(css);
		// The empty value of a custom property (--x: ;), which ph-css drops (see EmptyCustomPropertyRewriter; style
		// attributes go through it too)
		css = net.zamasoft.foliojet.css.parser.EmptyCustomPropertyRewriter.rewrite(css);
		// Sums and products as arguments of min()/max()/clamp(): ph-css reads them only inside calc() and drops the
		// declaration (see MathFunctionArgumentRewriter; style attributes go through it too)
		css = net.zamasoft.foliojet.css.parser.MathFunctionArgumentRewriter.rewrite(css);
		// A value holding * or another delimiter outside parentheses: ph-css loses the rest of the block and the end of
		// the enclosing @layer with it (see DelimiterValueRewriter; style attributes go through it too)
		css = net.zamasoft.foliojet.css.parser.DelimiterValueRewriter.rewrite(css);
		css = AttributeValueQuoter.quote(css);
		// @media/@supports/@container/@layer nested in style rules: ph-css reads them empty and loses the rest of the
		// rule (see NestedAtRuleHoister); before the preludes, so that the lifted ones are rewritten too
		css = net.zamasoft.foliojet.css.parser.NestedAtRuleHoister.hoist(css);
		// An unreadable @supports condition can cost the rest of the stylesheet (see AtRulePreludeRewriter).
		css = AtRulePreludeRewriter.rewrite(css, this::isSelectorSupported, CSSStyleSheetBuilder::isDeclarationReadable);
		CascadingStyleSheet sheet = CSSReader.readFromStringReader(css, DeclarationParser.settings());
		if (sheet == null) {
			throw new CSSException("スタイルシートを解析できません");
		}
		return sheet;
	}

	private void addRules(final CascadingStyleSheet sheet, final String sourceUri, final String encoding,
			final int layer) throws IOException, CSSException {
		final URI uri = URI.create(sourceUri);
		this.uriStack.add(uri);
		try {
			// The @layer statements written among the imports (the only rules allowed there) fix the order of the
			// layers before the imports that come after them: "@layer a, b; @import 'b.css' layer(b);" puts a first.
			// ph-css keeps the imports apart from the other rules; their source positions give the order back. The
			// statements are read again in their place below, which leaves the order as it is.
			final List<CSSImportRule> imports = sheet.getAllImportRules();
			int statement = 0;
			for (CSSImportRule importRule : imports) {
				for (; statement < sheet.getRuleCount(); ++statement) {
					if (!(sheet.getRuleAtIndex(statement) instanceof CSSLayerRule layerRule)
							|| !layerRule.getAllRules().isEmpty() || !before(layerRule, importRule)) {
						break;
					}
					this.layer(layerRule, uri, true, layer, null);
				}
				this.importRule(importRule, uri, encoding, layer);
			}
			for (ICSSTopLevelRule rule : sheet.getAllRules()) {
				this.rule(rule, uri, true, layer, null);
			}
		} finally {
			this.uriStack.remove(this.uriStack.size() - 1);
		}
	}

	/** Whether {@code a} starts before {@code b} in the source (false when either position is unknown). */
	private static boolean before(final com.helger.css.ICSSSourceLocationAware a,
			final com.helger.css.ICSSSourceLocationAware b) {
		final com.helger.css.CSSSourceLocation la = a.getSourceLocation(), lb = b.getSourceLocation();
		if (la == null || lb == null) {
			return false;
		}
		return la.getFirstTokenBeginLineNumber() < lb.getFirstTokenBeginLineNumber()
				|| la.getFirstTokenBeginLineNumber() == lb.getFirstTokenBeginLineNumber()
						&& la.getFirstTokenBeginColumnNumber() < lb.getFirstTokenBeginColumnNumber();
	}

	/**
	 * One {@code @import}. Its {@code layer}/{@code layer(name)} and {@code supports()} arrive as one more media query
	 * ({@link AtRulePreludeRewriter#rewriteImport}): the stylesheet goes into that layer of the importing one's layer
	 * (CSS Cascade 5 §2.1), and only when the condition holds.
	 */
	private void importRule(final CSSImportRule importRule, final URI uri, final String encoding, final int parent) {
		String layerName = null;
		String supports = null;
		for (final CSSMediaQuery query : importRule.getAllMediaQueries()) {
			for (final CSSMediaExpression expression : query.getAllMediaExpressions()) {
				final String value = expression.getValue() == null ? null
						: expression.getValue().getAsCSSString(MEDIA_WRITER_SETTINGS, 0);
				if (AtRulePreludeRewriter.IMPORT_LAYER.equalsIgnoreCase(expression.getFeature())) {
					layerName = AtRulePreludeRewriter.decodeImportValue(value);
				} else if (AtRulePreludeRewriter.IMPORT_SUPPORTS.equalsIgnoreCase(expression.getFeature())) {
					supports = AtRulePreludeRewriter.decodeImportValue(value);
					if (supports == null) {
						return;
					}
				}
			}
		}
		// The media queries as @media evaluates them, without the one rewriteImport added
		final List<CSSMediaQuery> queries = new ArrayList<>();
		for (final CSSMediaQuery query : importRule.getAllMediaQueries()) {
			if (query.getMedium() != null || query.getAllMediaExpressions().stream()
					.noneMatch(e -> e.getFeature() != null && e.getFeature().startsWith("-foliojet-import-"))) {
				queries.add(query);
			}
		}
		if (!this.mediaMatches(queries) || supports != null && !this.importSupported(supports, uri)) {
			return;
		}
		int layer = parent;
		if (layerName != null) {
			layer = layerName.isEmpty() ? this.cssStyleSheet.registerAnonymousLayer(parent)
					: this.cssStyleSheet.registerNamedLayer(parent,
							// dots separate the names, escaped or not, as in @layer (AtRulePreludeRewriter#layerNamePath)
							AtRulePreludeRewriter.layerNamePath(layerName.replaceAll("(?<!\\\\)\\.", "\\\\.")));
		}
		this.importStyle(importRule.getLocationString(), uri, encoding, layer);
	}

	/** Whether any of the queries applies, as @media evaluates them; true for none (a list for all media). */
	private boolean mediaMatches(final List<CSSMediaQuery> queries) {
		if (queries.isEmpty()) {
			return true;
		}
		for (final CSSMediaQuery query : queries) {
			if (this.evaluateMediaQuery(query)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a media query list written in a {@code media} attribute (of a link or style element) applies, as
	 * {@code @media} evaluates it (2026-11-25). Before, only the names of media types were looked for in the text, so a
	 * query of features alone ({@code media="(max-width: 767px)"}, Toyo Keizai's stylesheets for phones and PCs) never
	 * applied and the page printed without its stylesheets, and {@code not print} applied.
	 *
	 * @param media the attribute's value, null when there is none (all media)
	 */
	public boolean mediaMatches(final String media) {
		if (media == null || media.isBlank()) {
			return true;
		}
		try {
			final CascadingStyleSheet sheet = this.toSheet("@media " + media + " {}");
			if (sheet.getRuleCount() == 1 && sheet.getRuleAtIndex(0) instanceof CSSMediaRule mediaRule) {
				return this.mediaMatches(mediaRule.getAllMediaQueries());
			}
		} catch (final CSSException e) {
			// not a media query list
		}
		// Media type names separated by spaces, as older documents and the stylesheet processing instruction write
		// them ("print screen"); anything else that does not parse is a query that is not true (Media Queries 4 §3.2)
		return MEDIA_TYPE_NAMES.matcher(media).matches() && this.ua.is(media.toLowerCase(java.util.Locale.ROOT));
	}

	private static final java.util.regex.Pattern MEDIA_TYPE_NAMES = java.util.regex.Pattern
			.compile("\\s*[A-Za-z][-A-Za-z0-9]*(?:[\\s,]+[A-Za-z][-A-Za-z0-9]*)*\\s*");

	/** Whether the condition of an {@code @import}'s {@code supports()} (a declaration or a condition) holds. */
	private boolean importSupported(final String condition, final URI uri) {
		// A declaration ("display: grid") needs parentheses; a condition ("(a: b) and (c: d)", "selector(...)") has them
		int depth = 0;
		boolean declaration = false;
		for (int i = 0; i < condition.length(); ++i) {
			final char c = condition.charAt(i);
			if (c == '(') {
				++depth;
			} else if (c == ')') {
				--depth;
			} else if (c == ':' && depth == 0) {
				declaration = true;
				break;
			}
		}
		try {
			final CascadingStyleSheet sheet = this
					.toSheet("@supports " + (declaration ? "(" + condition + ")" : condition) + " {}");
			return sheet.getRuleCount() == 1 && sheet.getRuleAtIndex(0) instanceof CSSSupportsRule rule
					&& this.evaluateSupports(rule.getAllSupportConditionMembers(), uri, 0);
		} catch (final CSSException e) {
			return false;
		}
	}

	private void rule(ICSSTopLevelRule rule, URI uri, boolean mediaOk, int layer,
			net.zamasoft.foliojet.css.container.ContainerQuery containerQuery) {
		if (rule instanceof CSSStyleRule styleRule) {
			if (!mediaOk) {
				return;
			}
			this.styleRule(styleRule, uri, layer, null, containerQuery);
		} else if (rule instanceof CSSMediaRule mediaRule) {
			boolean ok = false;
			for (CSSMediaQuery query : mediaRule.getAllMediaQueries()) {
				if (this.evaluateMediaQuery(query)) {
					ok = true;
					break;
				}
			}
			// Propagate a non-matching outer @media/@supports inward (fixed on 2026-07-19:
			// previously, only the inner condition determined the result, so an inner @media
			// that matched independently was applied even when the outer condition did not match).
			for (ICSSTopLevelRule inner : mediaRule.getAllRules()) {
				this.rule(inner, uri, mediaOk && ok, layer, containerQuery);
			}
		} else if (rule instanceof CSSSupportsRule supportsRule) {
			boolean ok = this.evaluateSupports(supportsRule.getAllSupportConditionMembers(), uri, 0);
			for (ICSSTopLevelRule inner : supportsRule.getAllRules()) {
				this.rule(inner, uri, mediaOk && ok, layer, containerQuery);
			}
		} else if (rule instanceof CSSPageRule pageRule) {
			this.page(pageRule, uri, mediaOk);
		} else if (rule instanceof CSSFontFaceRule fontFaceRule) {
			// Preserve previous behavior: register @font-face regardless of media.
			this.fontFace(fontFaceRule, uri);
		} else if (rule instanceof CSSLayerRule layerRule) {
			this.layer(layerRule, uri, mediaOk, layer, containerQuery);
		} else if (rule instanceof CSSKeyframesRule keyframesRule) {
			if (mediaOk) {
				this.keyframes(keyframesRule, uri);
			}
		} else if (rule instanceof CSSUnknownRule unknownRule) {
			// ph-css passes at-rules without dedicated support as name, arguments, and body.
			final String decl = unknownRule.getDeclaration();
			if (mediaOk && "@counter-style".equalsIgnoreCase(decl)) {
				this.counterStyle(unknownRule);
			} else if (mediaOk && "@container".equalsIgnoreCase(decl)) {
				this.container(unknownRule, uri, mediaOk, layer);
			} else if (mediaOk && "@font-feature-values".equalsIgnoreCase(decl)) {
				this.fontFeatureValues(unknownRule);
			} else if (mediaOk && "@font-palette-values".equalsIgnoreCase(decl)) {
				this.fontPaletteValues(unknownRule);
			} else if (mediaOk && "@footnote".equalsIgnoreCase(decl)) {
				// Leniently accept top-level declarations in addition to the specified location inside @page.
				final CSSStyleRule holder = declarationHolder(unknownRule.getBody());
				if (holder != null) {
					this.footnoteArea(holder.getAllDeclarations(), uri);
				}
			}
		}
		// Ignore others (@namespace and unknown at-rules).
	}

	/**
	 * Keeps the {@code from} and {@code to} keyframes of an {@code @keyframes} rule for the end state of the animations
	 * (2026-12-14, measured round 2: rungolf's hero lines are {@code opacity: 0} revealed by
	 * {@code animation: slideInFromLeft 1.5s ease-out .5s forwards}, and were missing; a browser shows them once the
	 * page has settled). A keyframe ignores {@code !important} declarations (css-animations-1 §4). The keyframes
	 * between are not kept: no end state of a whole number of runs is there.
	 */
	private void keyframes(final CSSKeyframesRule rule, final URI uri) {
		Declaration from = null, to = null;
		for (final CSSKeyframesBlock block : rule.getAllBlocks()) {
			boolean atFrom = false, atTo = false;
			for (final String selector : block.getAllKeyframesSelectors()) {
				final String offset = selector.trim().toLowerCase(Locale.ROOT);
				atFrom |= offset.equals("from") || isPercentage(offset, 0);
				atTo |= offset.equals("to") || isPercentage(offset, 100);
			}
			if (!atFrom && !atTo) {
				continue;
			}
			final List<CSSDeclaration> declarations = new ArrayList<CSSDeclaration>();
			for (final CSSDeclaration declaration : block.getAllDeclarations()) {
				if (!declaration.isImportant()) {
					declarations.add(declaration);
				}
			}
			final Declaration declaration = DeclarationParser.convert(declarations, null,
					ElementPropertySet.getInstance(), this.ua, uri);
			if (atFrom) {
				from = from == null ? new Declaration() : from;
				from.merge(declaration);
			}
			if (atTo) {
				to = to == null ? new Declaration() : to;
				to.merge(declaration);
			}
		}
		String name = rule.getAnimationName();
		if (name.length() >= 2 && (name.charAt(0) == '"' || name.charAt(0) == '\'')
				&& name.charAt(name.length() - 1) == name.charAt(0)) {
			name = name.substring(1, name.length() - 1);
		}
		this.cssStyleSheet.addKeyframes(name, new CSSStyleSheet.Keyframes(from, to));
	}

	/** Whether a keyframe selector is the percentage {@code value}. */
	private static boolean isPercentage(final String offset, final double value) {
		if (!offset.endsWith("%")) {
			return false;
		}
		try {
			return Double.parseDouble(offset.substring(0, offset.length() - 1)) == value;
		} catch (final NumberFormatException e) {
			return false;
		}
	}

	/** Applies supported @footnote descriptors to the document-wide area. */
	private void footnoteArea(final List<CSSDeclaration> declarations, final URI uri) {
		net.zamasoft.foliojet.ua.FootnoteArea area = this.ua.getUAContext().getFootnoteArea();
		final List<CSSDeclaration> separator = new ArrayList<CSSDeclaration>();
		for (final CSSDeclaration declaration : declarations) {
			final String property = declaration.getProperty().toLowerCase(Locale.ROOT);
			final List<CssToken> tokens = Tokens.fromExpression(declaration.getExpression());
			final String value = tokens.size() == 1 && tokens.get(0) instanceof CssToken.Ident ident
					? ident.lower() : "";
			boolean supported = true;
			switch (property) {
			case "height":
			case "min-height":
				if ("height".equals(property) && "auto".equals(value)) {
					area = area.withHeight(null);
					break;
				}
				final net.zamasoft.foliojet.css.value.LengthValue length = tokens.size() == 1
						? ValueUtils.toLength(this.ua, tokens.get(0)) : null;
				if (length == null || length.isNegative()) {
					supported = false;
					break;
				}
				// The document-wide area has no element style. Resolve relative lengths with the UA default font.
				final double points = length.toAbsoluteLength(CSSStyle.getCSSStyle(this.ua, null, CSSElement.BEFORE))
						.getLength();
				if (!Double.isFinite(points) || points < 0) {
					supported = false;
				} else {
					area = "height".equals(property) ? area.withHeight(points) : area.withMinHeight(points);
				}
				break;
			case "margin-top":
			case "padding-top": {
				// Space around the separator (2026-10-15): the margin above the line, the padding
				// below it. Absolute lengths only, resolved like height.
				final net.zamasoft.foliojet.css.value.LengthValue space = tokens.size() == 1
						? ValueUtils.toLength(this.ua, tokens.get(0)) : null;
				final double spacePoints = space == null || space.isNegative() ? Double.NaN
						: space.toAbsoluteLength(CSSStyle.getCSSStyle(this.ua, null, CSSElement.BEFORE)).getLength();
				if (!Double.isFinite(spacePoints) || spacePoints < 0) {
					supported = false;
				} else {
					area = "margin-top".equals(property) ? area.withMarginTop(spacePoints)
							: area.withPaddingTop(spacePoints);
				}
				break;
			}
			case "float":
				if ("bottom".equals(value)) {
					area = area.withPosition(net.zamasoft.foliojet.ua.FootnoteArea.Position.BOTTOM);
				} else if ("top".equals(value)) {
					// Top band (headnotes, 2026-09-11). Works only on pages with vertical writing;
					// there is no path yet to reserve a band at block-start on pages with horizontal writing.
					area = area.withPosition(net.zamasoft.foliojet.ua.FootnoteArea.Position.TOP);
				} else {
					area = area.withPosition(net.zamasoft.foliojet.ua.FootnoteArea.Position.BLOCK_END);
					supported = "block-end".equals(value);
				}
				break;
			case "writing-mode":
				final net.zamasoft.foliojet.layout.box.params.WritingMode flow = switch (value) {
				case "horizontal-tb" -> net.zamasoft.foliojet.layout.box.params.WritingMode.TB;
				case "vertical-rl" -> net.zamasoft.foliojet.layout.box.params.WritingMode.RL;
				case "vertical-lr" -> net.zamasoft.foliojet.layout.box.params.WritingMode.LR;
				default -> null;
				};
				if (flow != null) {
					area = area.withFlow(flow);
				} else {
					supported = false;
				}
				break;
			case "border-top":
			case "border-top-width":
			case "border-top-style":
			case "border-top-color":
				// Separator from the body text (2026-10-04). Interpret values as for elements and compute them together later.
				separator.add(declaration);
				break;
			default:
				supported = false;
				break;
			}
			if (!supported) {
				this.ua.message(MessageCodes.WARN_BAD_CSS_SYNTAX, uri.toString(),
						"未対応の脚注領域の記述子です: " + property + ": "
								+ declaration.getExpression().getAsCSSString(MEDIA_WRITER_SETTINGS, 0));
			}
		}
		if (!separator.isEmpty()) {
			// Compute border-top shorthand and longhand values using the same rules as elements;
			// use the computed width (0 if style is none) and color for the separator.
			final Declaration declaration = DeclarationParser.convert(separator, null,
					ElementPropertySet.getInstance(), this.ua, uri);
			final CSSStyle style = CSSStyle.getCSSStyle(this.ua, null, CSSElement.BEFORE);
			if (declaration != null) {
				declaration.applyProperties(style);
			}
			final net.zamasoft.foliojet.css.impl.property.box.Side top = net.zamasoft.foliojet.css.impl.property.box.Side.TOP;
			final short borderStyle = net.zamasoft.foliojet.css.impl.property.border.BorderStyle.get(style, top);
			// The width value does not account for line style (returns medium even for none), so set it to 0 here.
			final boolean visible = borderStyle != net.zamasoft.foliojet.css.value.BorderStyleValue.NONE
					&& borderStyle != net.zamasoft.foliojet.css.value.BorderStyleValue.HIDDEN;
			area = area.withSeparator(new net.zamasoft.foliojet.ua.FootnoteArea.Separator(
					visible ? net.zamasoft.foliojet.css.impl.property.border.BorderWidth.get(style, top) : 0,
					net.zamasoft.foliojet.css.impl.property.border.BorderColor.get(style,
							net.zamasoft.foliojet.css.impl.property.box.Side.TOP)));
		}
		this.ua.getUAContext().setFootnoteArea(area);
	}

	/**
	 * Author-defined counter styles ({@code @counter-style}, 2026-08-02;
	 * ranked fifth in PLAN §2. Supports Japanese needs such as kanji numerals and iroha, and CSS input from the Web).
	 *
	 * <p>
	 * ph-css passes this rule as {@link CSSUnknownRule} (strings for name, arguments, and body),
	 * so wrap the body in a dummy rule, parse it again, and pass the declaration sequence
	 * to {@link CounterStyleParser}. The registry resides in {@code UAContext};
	 * {@code list-style-type: <name>} only looks up a code by name,
	 * so it does not depend on rule source order.
	 * </p>
	 */
	private void counterStyle(final CSSUnknownRule rule) {
		final String name = rule.getParameterList();
		if (name == null || name.trim().isEmpty()) {
			return;
		}
		final String body = rule.getBody();
		if (body == null) {
			return;
		}
		final CascadingStyleSheet sheet = CSSReader.readFromStringReader("*{" + body + "}",
				DeclarationParser.settings());
		if (sheet == null || sheet.getRuleCount() != 1
				|| !(sheet.getRuleAtIndex(0) instanceof CSSStyleRule holder)) {
			return;
		}
		final List<String[]> descriptors = new ArrayList<>();
		for (final CSSDeclaration declaration : holder.getAllDeclarations()) {
			descriptors.add(new String[] { declaration.getProperty(),
					declaration.getExpression().getAsCSSString(MEDIA_WRITER_SETTINGS, 0) });
		}
		final CounterStyleDef def = CounterStyleParser.parse(descriptors);
		if (def != null) {
			this.ua.getUAContext().getCounterStyles().define(name.trim(), def);
		}
	}

	/** Registers {@code @font-feature-values} in the document's name table. */
	private void fontFeatureValues(final CSSUnknownRule rule) {
		final List<String> families = parseNamedFontFamilies(rule.getParameterList());
		final String body = rule.getBody();
		if (families == null || body == null) {
			return;
		}
		final CascadingStyleSheet inner = CSSReader.readFromStringReader(body, DeclarationParser.settings());
		if (inner == null) {
			return;
		}
		final FontFeatureValues definitions = this.ua.getUAContext().getFontFeatureValues();
		for (final ICSSTopLevelRule member : inner.getAllRules()) {
			if (!(member instanceof CSSUnknownRule block)) {
				continue;
			}
			String blockName = block.getDeclaration();
			if (blockName == null) {
				continue;
			}
			blockName = blockName.startsWith("@") ? blockName.substring(1) : blockName;
			final FontFeatureValues.Type type = FontFeatureValues.Type.fromCssName(blockName);
			final String blockBody = block.getBody();
			final CSSStyleRule holder = type == null ? null : declarationHolder(blockBody);
			if (holder == null) {
				continue;
			}
			for (final CSSDeclaration declaration : holder.getAllDeclarations()) {
				final String featureName = originalDeclarationName(blockBody, declaration);
				if (declaration.isImportant() || isReservedFeatureName(featureName)) {
					continue;
				}
				final int[] indexes = parseFeatureIndexes(type, Tokens.fromExpression(declaration.getExpression()));
				if (indexes != null) {
					definitions.define(families, type, featureName, indexes);
				}
			}
		}
	}

	/**
	 * Parses and registers {@code @font-palette-values}. The resolved result is
	 * accessible from {@code font-palette}, but does not affect rendering.
	 */
	private void fontPaletteValues(final CSSUnknownRule rule) {
		final String name = parseDashedIdent(rule.getParameterList());
		final CSSStyleRule holder = name == null ? null : declarationHolder(rule.getBody());
		if (holder == null) {
			return;
		}
		List<String> families = null;
		BasePalette basePalette = BasePalette.index(0);
		Map<Integer, ColorValue> overrideColors = Map.of();
		for (final CSSDeclaration declaration : holder.getAllDeclarations()) {
			if (declaration.isImportant()) {
				continue;
			}
			final List<CssToken> tokens = Tokens.fromExpression(declaration.getExpression());
			switch (declaration.getProperty().toLowerCase(Locale.ROOT)) {
			case "font-family": {
				final List<String> parsed = parseNamedFontFamilies(tokens);
				if (parsed != null) {
					families = parsed;
				}
				break;
			}
			case "base-palette": {
				final BasePalette parsed = parseBasePalette(tokens);
				if (parsed != null) {
					basePalette = parsed;
				}
				break;
			}
			case "override-colors": {
				final Map<Integer, ColorValue> parsed = this.parseOverrideColors(tokens);
				if (parsed != null) {
					overrideColors = parsed;
				}
				break;
			}
			default:
				break;
			}
		}
		if (families != null) {
			this.ua.getUAContext().getFontPaletteValues().define(name,
					new FontPaletteValues.Definition(families, basePalette, overrideColors));
		}
	}

	private static CSSStyleRule declarationHolder(final String body) {
		if (body == null) {
			return null;
		}
		final CascadingStyleSheet sheet = CSSReader.readFromStringReader("*{" + body + "}",
				DeclarationParser.settings());
		return sheet != null && sheet.getRuleCount() == 1
				&& sheet.getRuleAtIndex(0) instanceof CSSStyleRule holder ? holder : null;
	}

	private static List<String> parseNamedFontFamilies(final String text) {
		if (text == null || text.trim().isEmpty()) {
			return null;
		}
		final CSSStyleRule holder = declarationHolder("font-family:" + text + ";");
		if (holder == null || holder.getAllDeclarations().size() != 1) {
			return null;
		}
		final CSSDeclaration declaration = holder.getAllDeclarations().get(0);
		return "font-family".equalsIgnoreCase(declaration.getProperty())
				? parseNamedFontFamilies(Tokens.fromExpression(declaration.getExpression())) : null;
	}

	private static List<String> parseNamedFontFamilies(final List<CssToken> tokens) {
		final List<List<CssToken>> groups = splitStrictComma(tokens);
		if (groups == null) {
			return null;
		}
		final List<String> families = new ArrayList<>(groups.size());
		for (final List<CssToken> group : groups) {
			if (group.size() == 1 && group.get(0) instanceof CssToken.Str str) {
				if (str.value().isEmpty()) {
					return null;
				}
				families.add(str.value());
				continue;
			}
			final StringBuilder family = new StringBuilder();
			for (final CssToken token : group) {
				if (!(token instanceof CssToken.Ident ident)) {
					return null;
				}
				if (family.length() > 0) {
					family.append(' ');
				}
				family.append(ident.name());
			}
			if (group.size() == 1 && isGenericFamily(family.toString())) {
				return null;
			}
			families.add(family.toString());
		}
		return families.isEmpty() ? null : List.copyOf(families);
	}

	private static boolean isGenericFamily(final String name) {
		return switch (name.toLowerCase(Locale.ROOT)) {
		case "serif", "sans-serif", "cursive", "fantasy", "monospace", "system-ui", "emoji", "math",
				"fangsong", "ui-serif", "ui-sans-serif", "ui-monospace", "ui-rounded" -> true;
		default -> false;
		};
	}

	private static boolean isReservedFeatureName(final String name) {
		return switch (name.toLowerCase(Locale.ROOT)) {
		case "initial", "inherit", "unset", "default", "revert", "revert-layer" -> true;
		default -> false;
		};
	}

	/** Restores declaration names lowercased by ph-css, preserving case from their original source positions. */
	private static String originalDeclarationName(final String body, final CSSDeclaration declaration) {
		final com.helger.css.CSSSourceLocation location = declaration.getSourceLocation();
		if (location == null || !location.hasFirstTokenArea()) {
			return declaration.getProperty();
		}
		final String wrapped = "*{" + body + "}";
		final int start = sourceOffset(wrapped, location.getFirstTokenBeginLineNumber(),
				location.getFirstTokenBeginColumnNumber());
		final int end = sourceOffset(wrapped, location.getFirstTokenEndLineNumber(),
				location.getFirstTokenEndColumnNumber()) + 1;
		if (start < 0 || end <= start || end > wrapped.length()) {
			return declaration.getProperty();
		}
		return Tokens.unescape(wrapped.substring(start, end));
	}

	private static int sourceOffset(final String source, final int line, final int column) {
		if (line < 1 || column < 1) {
			return -1;
		}
		int offset = 0;
		for (int currentLine = 1; currentLine < line; ++currentLine) {
			offset = source.indexOf('\n', offset);
			if (offset < 0) {
				return -1;
			}
			++offset;
		}
		final int result = offset + column - 1;
		return result <= source.length() ? result : -1;
	}

	private static int[] parseFeatureIndexes(final FontFeatureValues.Type type, final List<CssToken> tokens) {
		final int[] indexes = new int[tokens.size()];
		for (int i = 0; i < tokens.size(); ++i) {
			if (!(tokens.get(i) instanceof CssToken.Num num) || !num.integer() || num.value() < 0
					|| num.value() > Integer.MAX_VALUE) {
				return null;
			}
			indexes[i] = num.intValue();
		}
		return switch (type) {
		case STYLESET -> indexes.length > 0 && java.util.Arrays.stream(indexes).allMatch(index -> index <= 20)
				? indexes : null;
		case CHARACTER_VARIANT -> indexes.length >= 1 && indexes.length <= 2 && indexes[0] <= 99 ? indexes : null;
		default -> indexes.length == 1 ? indexes : null;
		};
	}

	private static String parseDashedIdent(final String text) {
		if (text == null) {
			return null;
		}
		final CSSStyleRule holder = declarationHolder("font-palette:" + text + ";");
		if (holder == null || holder.getAllDeclarations().size() != 1) {
			return null;
		}
		final List<CssToken> tokens = Tokens.fromExpression(holder.getAllDeclarations().get(0).getExpression());
		return tokens.size() == 1 && tokens.get(0) instanceof CssToken.Ident ident
				&& ident.name().startsWith("--") && ident.name().length() > 2 ? ident.name() : null;
	}

	private static BasePalette parseBasePalette(final List<CssToken> tokens) {
		if (tokens.size() != 1) {
			return null;
		}
		final CssToken token = tokens.get(0);
		if (token instanceof CssToken.Ident ident) {
			if (ident.is("light")) {
				return BasePalette.light();
			}
			if (ident.is("dark")) {
				return BasePalette.dark();
			}
			return null;
		}
		if (token instanceof CssToken.Num num && num.integer() && num.value() >= 0
				&& num.value() <= Integer.MAX_VALUE) {
			return BasePalette.index(num.intValue());
		}
		return null;
	}

	private Map<Integer, ColorValue> parseOverrideColors(final List<CssToken> tokens) {
		final List<List<CssToken>> groups = splitStrictComma(tokens);
		if (groups == null) {
			return null;
		}
		final Map<Integer, ColorValue> colors = new LinkedHashMap<>();
		for (final List<CssToken> group : groups) {
			if (group.size() != 2 || !(group.get(0) instanceof CssToken.Num index) || !index.integer()
					|| index.value() < 0 || index.value() > Integer.MAX_VALUE) {
				return null;
			}
			final ColorValue color = ColorValueUtils.toColor(this.ua, group.get(1));
			if (color == null) {
				return null;
			}
			colors.put(index.intValue(), color);
		}
		return colors.isEmpty() ? null : colors;
	}

	private static List<List<CssToken>> splitStrictComma(final List<CssToken> tokens) {
		if (tokens.isEmpty()) {
			return null;
		}
		final List<List<CssToken>> groups = new ArrayList<>();
		List<CssToken> group = new ArrayList<>();
		for (final CssToken token : tokens) {
			if (token == CssToken.Op.COMMA) {
				if (group.isEmpty()) {
					return null;
				}
				groups.add(group);
				group = new ArrayList<>();
			} else {
				group.add(token);
			}
		}
		if (group.isEmpty()) {
			return null;
		}
		groups.add(group);
		return groups;
	}

	/**
	 * A {@code @container} query (2026-08-15;
	 * development record §6).
	 *
	 * <p>
	 * As with {@code @counter-style}, ph-css passes this rule as {@link CSSUnknownRule}
	 * (strings for name, arguments, and body). However, the body differs:
	 * it is a <b>sequence of rules</b> (nested style rules), not declarations,
	 * so parse body directly as an independent stylesheet
	 * without wrapping it in {@code "*{" + body + "}"}. Pass the resulting rules
	 * through the same conditional rule registration path as {@code @media}/
	 * {@code @supports} ({@link #rule}).
	 * </p>
	 *
	 * <p>
	 * {@link net.zamasoft.foliojet.css.container.ContainerQuery} parses the conditions and stores them on the rule
	 * as {@link Rule#getContainerQuery}. {@code StyleContext.merge} performs the actual match
	 * (ancestor container lookup, {@code CSSElement.getQueryContainer()}). Here, always pass {@code mediaOk}
	 * through unchanged and <b>only register</b> the rules.
	 * </p>
	 *
	 * <p>
	 * For nested {@code @container} (an inner @container enclosed in an outer one),
	 * the inner condition overwrites the outer condition rather than retaining it.
	 * This simplification reflects the lack of a composition rule in the specification
	 * and of examples in the real corpus (each rule can hold only one {@code ContainerQuery}).
	 * </p>
	 */
	private void container(final CSSUnknownRule rule, final URI uri, final boolean mediaOk, final int layer) {
		final String body = rule.getBody();
		if (body == null) {
			return;
		}
		final CascadingStyleSheet sheet = CSSReader.readFromStringReader(body, DeclarationParser.settings());
		if (sheet == null) {
			return;
		}
		final net.zamasoft.foliojet.css.container.ContainerQuery query = net.zamasoft.foliojet.css.container.ContainerQuery
				.parse(rule.getParameterList(), this.ua);
		for (final ICSSTopLevelRule inner : sheet.getAllRules()) {
			this.rule(inner, uri, mediaOk, layer, query);
		}
	}

	/**
	 * A style rule (CSS Nesting support, 2026-08-02; ranked fourth in PLAN §2).
	 * Flattens the nested AST from ph-css 8.2.
	 *
	 * <p>
	 * Nested selectors join their parent by **text substitution**: replace {@code &} with the parent
	 * selector string; without {@code &}, use a descendant combinator ({@code parent child}). If the parent is
	 * a selector list, expand its Cartesian product. Unlike the specified {@code :is()} desugaring, specificity
	 * is evaluated per branch (the same behavior as preprocessors such as Sass; a documented
	 * simplification). Declarations after nesting (CSSNestedDeclarations) are registered in source order
	 * as additional rules with the same selector, preserving cascade order. Conditional rules
	 * nested inside rules (@media, etc.) are lifted out of them before parsing
	 * ({@link net.zamasoft.foliojet.css.parser.NestedAtRuleHoister}, 2026-11-28), so none arrive here.
	 * </p>
	 */
	private void styleRule(final CSSStyleRule styleRule, final URI uri, final int layer,
			final List<String> parentSelectorTexts,
			final net.zamasoft.foliojet.css.container.ContainerQuery containerQuery) {
		// Combined selector strings (always computed for nested recursion)
		final List<String> selfTexts;
		if (parentSelectorTexts == null) {
			selfTexts = new ArrayList<>();
			for (final CSSSelector selector : styleRule.getAllSelectors()) {
				selfTexts.add(selector.getAsCSSString());
			}
		} else {
			selfTexts = combineNestedSelectors(parentSelectorTexts, styleRule.getAllSelectors());
			if (selfTexts == null) {
				// Over the expansion budget: drop this nested rule (and the rules nested in it, which
				// expand from its selectors); its parent and siblings stay.
				this.ua.message(MessageCodes.WARN_BAD_CSS_SYNTAX, uri.toString(),
						"nested rule ignored: its selectors expand to more than " + MAX_NESTED_SELECTOR_CHARS
								+ " characters");
				return;
			}
		}
		final List<Selector> selectors;
		try {
			if (parentSelectorTexts == null) {
				selectors = SelectorConverter.convertList(styleRule.getAllSelectors());
			} else {
				selectors = this.parseSelectorTexts(selfTexts);
			}
		} catch (final CSSException e) {
			// Ignore rules containing unparseable selectors, including their nested rules.
			return;
		}
		if (selectors == null) {
			return;
		}
		if (styleRule.hasDeclarations()) {
			final Declaration declaration = DeclarationParser.convert(styleRule.getAllDeclarations(), null,
					ElementPropertySet.getInstance(), this.ua, uri, this.origin);
			this.cssStyleSheet.addRule(selectors, declaration, this.origin, layer, containerQuery);
			this.collectSVGStyleRule(selfTexts, styleRule.getAllDeclarations(), containerQuery != null);
		}
		for (final com.helger.css.decl.ICSSNestedRule nested : styleRule.getAllRules()) {
			if (nested instanceof CSSStyleRule nestedStyle) {
				this.styleRule(nestedStyle, uri, layer, selfTexts, containerQuery);
			} else if (nested instanceof com.helger.css.decl.CSSNestedDeclarations nestedDecls) {
				// Declarations after nested rules: append in order with the same selector.
				if (nestedDecls.hasDeclarations()) {
					final Declaration declaration = DeclarationParser.convert(nestedDecls.getAllDeclarations(),
							null, ElementPropertySet.getInstance(), this.ua, uri, this.origin);
					this.cssStyleSheet.addRule(selectors, declaration, this.origin, layer, containerQuery);
					this.collectSVGStyleRule(selfTexts, nestedDecls.getAllDeclarations(), containerQuery != null);
				}
			}
			// @media/@supports, etc. inside rules were lifted before parsing (NestedAtRuleHoister).
		}
	}

	/**
	 * Collects a subset of author CSS for inline SVG (2026-08-07).
	 * Inline SVG renders as a separate Batik document, so the HTML document's stylesheet
	 * does not reach it (icon systems that set fill/stroke through CSS classes
	 * turn entirely black). Collect only rules containing SVG presentation declarations
	 * into {@link net.zamasoft.foliojet.ua.DocumentContext},
	 * then inject &lt;style&gt; into the SVG document so Batik can apply the cascade.
	 *
	 * <p>
	 * Pass simple selectors and unqualified attribute selectors. SVGAttributeSelectors resolves
	 * attribute conditions, :not(), :is(), :where() and class names Batik does not read on the completed DOM before
	 * injection. Batik reads the remaining selectors. Other pseudo-classes remain excluded. HTML ancestors do not exist
	 * inside the SVG document: SVGHostSelectors adds the selectors without them where they match.
	 * Resolve var() at injection in the host element context.
	 * </p>
	 */
	private void collectSVGStyleRule(final List<String> selectorTexts,
			final Iterable<CSSDeclaration> declarations, final boolean conditional) {
		if (this.origin != Origin.AUTHOR) {
			return;
		}
		List<SVGAuthorCss.Decl> decls = null;
		boolean hasCore = false, hasFont = false;
		for (final CSSDeclaration d : declarations) {
			final String prop = d.getProperty().toLowerCase(java.util.Locale.ROOT);
			final boolean core = SVG_PAINT_PROPS.contains(prop);
			if (!core && !SVG_AUX_PROPS.contains(prop)) {
				continue;
			}
			hasCore |= core;
			hasFont |= prop.startsWith("font");
			// Keep values as raw token sequences. var() cannot resolve here
			// (it needs the element context), so defer until injection (see SVGAuthorCss).
			final List<CssToken> tokens = Tokens.fromExpression(d.getExpression());
			if (tokens.isEmpty()) {
				continue;
			}
			if (decls == null) {
				decls = new ArrayList<SVGAuthorCss.Decl>();
			}
			decls.add(new SVGAuthorCss.Decl(prop, tokens, d.isImportant()));
		}
		if (decls == null || !hasCore && !hasFont) {
			// Do not import rules that contain no SVG-specific rendering properties.
			// color/display/font properties are general HTML properties; collecting rules with only these
			// would import thousands of rules on real sites (6,234 on qiita), bloating injection
			// and increasing the chance of encountering values Batik cannot parse (such as display:flex).
			// A rule of font properties is kept apart, for an svg that holds text of its classes only (SVGAuthorCss).
			return;
		}
		StringBuilder sels = null;
		for (final String text : selectorTexts) {
			final String t = text.trim();
			if (t.isEmpty() || !SVGAttributeSelectors.accepts(t)) {
				continue;
			}
			if (sels == null) {
				sels = new StringBuilder();
			} else {
				sels.append(',');
			}
			sels.append(t);
		}
		if (sels == null) {
			return;
		}
		this.ua.getDocumentContext().getSVGAuthorCss()
				.addRule(new SVGAuthorCss.Rule(sels.toString(), decls, conditional, !hasCore));
	}

	/**
	 * SVG-specific rendering properties to import into inline SVG. Accept a rule
	 * if it contains at least one property in this set (see collectSVGStyleRule).
	 */
	private static final java.util.Set<String> SVG_PAINT_PROPS = java.util.Set.of( //
			"fill", "fill-opacity", "fill-rule", //
			"stroke", "stroke-width", "stroke-opacity", "stroke-linecap", "stroke-linejoin", //
			"stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset", //
			"stop-color", "stop-opacity", "opacity", //
			"clip-path", "clip-rule", "mask", "filter", //
			"marker-start", "marker-mid", "marker-end", //
			"text-anchor", "dominant-baseline", "baseline-shift");

	/**
	 * General HTML properties carried along only with accepted rules (for inheritance,
	 * currentColor, and visibility).
	 */
	private static final java.util.Set<String> SVG_AUX_PROPS = java.util.Set.of( //
			"color", "display", "visibility", //
			"font", "font-family", "font-size", "font-weight", "font-style", //
			"letter-spacing", "word-spacing");

	/**
	 * Budget for the selectors of one nested rule after expansion: the total length of the combined selector
	 * texts, in characters.
	 *
	 * <p>
	 * A nested selector list multiplies its parent's list ({@code .a, .b { .c, .d {} }} has four), and every
	 * {@code &} copies the parent's text, so a few bytes per nesting level double the number or the length of the
	 * selectors: thirty levels of {@code &, & {}} or of {@code & & {}} asked for 2<sup>30</sup> of them and ended the
	 * conversion with {@code OutOfMemoryError}. Hand-written nesting stays far below this (a list of ten selectors
	 * nested three deep in lists of five is about 1,250 selectors of some 30 characters).
	 * </p>
	 */
	private static final int MAX_NESTED_SELECTOR_CHARS = 1 << 16;

	/**
	 * The selectors of a nested rule joined to each of its parent's selectors, in the order of the rule's own
	 * list. Identical results are kept once (a selector list matches the same elements with or without a
	 * repeated member).
	 *
	 * @return the combined selector texts, or null if they exceed {@link #MAX_NESTED_SELECTOR_CHARS}
	 */
	private static List<String> combineNestedSelectors(final List<String> parents,
			final Iterable<CSSSelector> children) {
		final java.util.Set<String> combined = new java.util.LinkedHashSet<>();
		long budget = MAX_NESTED_SELECTOR_CHARS;
		for (final CSSSelector selector : children) {
			final String child = selector.getAsCSSString().trim();
			long references = 0;
			for (int i = nestingSelector(child, 0); i >= 0; i = nestingSelector(child, i + 1)) {
				++references;
			}
			for (final String parent : parents) {
				// The length of the combined text, known before it is built. Every pair is charged, also
				// one that repeats an earlier result, so the budget bounds the work as well as the output.
				final long length = references > 0 ? child.length() + references * (parent.length() - 1L)
						: parent.length() + 1L + child.length();
				budget -= Math.max(1L, length);
				if (budget < 0) {
					return null;
				}
				combined.add(combineNestedSelector(parent, child));
			}
		}
		return new ArrayList<>(combined);
	}

	/** Combines nested selectors ({@code &}=parent substitution; otherwise a descendant combinator). */
	private static String combineNestedSelector(final String parent, final String child) {
		final String trimmed = child.trim();
		int at = nestingSelector(trimmed, 0);
		if (at < 0) {
			return parent + " " + trimmed;
		}
		final StringBuilder combined = new StringBuilder();
		int from = 0;
		for (; at >= 0; at = nestingSelector(trimmed, from)) {
			combined.append(trimmed, from, at).append(parent);
			from = at + 1;
		}
		return combined.append(trimmed, from, trimmed.length()).toString();
	}

	/**
	 * The index of the next nesting selector ({@code &}) of a selector at or after {@code from} (outside a string),
	 * -1 if there is none. 2026-12-24: an ampersand in a string or after a backslash is text;
	 * {@code .x { a[href*="&p="] {} }} became {@code a[href*=".xp="]} and matched nothing.
	 */
	private static int nestingSelector(final String selector, final int from) {
		final int length = selector.length();
		for (int i = from; i < length; ++i) {
			final char c = selector.charAt(i);
			if (c == '&') {
				return i;
			}
			if (c == '\\') {
				++i;
			} else if (c == '"' || c == '\'') {
				for (++i; i < length && selector.charAt(i) != c; ++i) {
					if (selector.charAt(i) == '\\') {
						++i;
					}
				}
			}
		}
		return -1;
	}

	/** Reparses combined selector strings (null if unparseable). */
	private List<Selector> parseSelectorTexts(final List<String> texts) throws CSSException {
		final CascadingStyleSheet sheet = CSSReader
				.readFromStringReader(String.join(",", texts) + "{}", DeclarationParser.settings());
		if (sheet == null || sheet.getRuleCount() != 1
				|| !(sheet.getRuleAtIndex(0) instanceof CSSStyleRule reparsed)) {
			return null;
		}
		return SelectorConverter.convertList(reparsed.getAllSelectors());
	}

	/**
	 * Handles {@code @layer} (CSS Cascade Layers, added on 2026-07-21).
	 * Supports both block form ({@code @layer name { ... }} or anonymous {@code @layer { ... }})
	 * and statement form ({@code @layer a, b, c;}, which fixes only layer order
	 * without accompanying rules). A dotted name ({@code @layer a.b}) and a layer nested in another
	 * ({@code @layer a { @layer b { ... } }}) both name the sublayer b of a; {@link CSSStyleSheet} keeps the
	 * layers as a tree and orders them as CSS Cascade 5 §6.4 does (sublayers before their parent's own rules).
	 * The dots reach here escaped ({@link AtRulePreludeRewriter}). {@code !important} reverses the order
	 * ({@link Rule#getLayer()}).
	 *
	 * @param parent the enclosing layer, {@link Rule#NO_LAYER} at the top level
	 */
	private void layer(CSSLayerRule layerRule, URI uri, boolean mediaOk, int parent,
			net.zamasoft.foliojet.css.container.ContainerQuery containerQuery) {
		final List<String> names = layerRule.getAllSelectors();
		if (layerRule.getAllRules().isEmpty()) {
			// Statement form (@layer a, b;) or empty block (@layer a {}):
			// fix layer order without adding rules.
			for (String name : names) {
				this.cssStyleSheet.registerNamedLayer(parent, AtRulePreludeRewriter.layerNamePath(name));
			}
			return;
		}
		// Block form: should have zero names (anonymous) or one name (named).
		final int childLayer;
		if (names.isEmpty()) {
			childLayer = this.cssStyleSheet.registerAnonymousLayer(parent);
		} else {
			childLayer = this.cssStyleSheet.registerNamedLayer(parent,
					AtRulePreludeRewriter.layerNamePath(names.get(0)));
		}
		for (ICSSTopLevelRule inner : layerRule.getAllRules()) {
			this.rule(inner, uri, mediaOk, childLayer, containerQuery);
		}
	}

	/**
	 * Evaluates one @media query (media type plus feature expressions, implicitly ANDed).
	 * If `not` is present, invert the entire result (SPEC Media Queries).
	 */
	private boolean evaluateMediaQuery(CSSMediaQuery query) {
		String medium = query.getMedium();
		// A query without a media type is for all media, whatever output.media_types lists (2026-11-25)
		boolean result = medium == null || this.ua.is(medium.toLowerCase(java.util.Locale.ROOT));
		if (result) {
			for (CSSMediaExpression expression : query.getAllMediaExpressions()) {
				if (!this.evaluateMediaExpression(expression)) {
					result = false;
					break;
				}
			}
		}
		return query.isNot() ? !result : result;
	}

	private static final CSSWriterSettings MEDIA_WRITER_SETTINGS = new CSSWriterSettings();

	/**
	 * The user preference media features and the values they have: Chrome's defaults, the light scheme of paper, and
	 * reduced motion: nothing moves on paper (2026-12-09, real-site round 33: Shopify's Dawn theme fades its sections in
	 * from opacity .01 under (prefers-reduced-motion: no-preference) with an animation COPPER does not run, and the
	 * whole bonsai guide of kaizenbonsai.com printed all but invisible; the reduce branch is the still page).
	 */
	private static final java.util.Map<String, String> USER_PREFERENCES = java.util.Map.of( //
			"prefers-reduced-motion", "reduce", //
			"prefers-reduced-transparency", "no-preference", //
			"prefers-contrast", "no-preference", //
			"prefers-reduced-data", "no-preference", //
			"forced-colors", "none", //
			"inverted-colors", "none", //
			"prefers-color-scheme", "light");

	/**
	 * Evaluates media feature expressions (such as `(min-width: 400px)`). Page dimensions
	 * are statically determined by `output.page-width`/`output.page-height` less `output.page-margins`
	 * before document parsing, so evaluation needs no lookahead and works in 1P: the page area of the configured
	 * paper, as viewport units take it and as Chrome's print measures its print settings' paper and margins, not the
	 * document's {@code @page} (2026-10-11). It was the whole paper: on A4 (page area 698px) furo's
	 * {@code @media (max-width: 48em)} never held, and its main column stayed 46em wide.
	 * <p>
	 * ph-css 8.2.1 can parse only up to the equivalent of Media Queries Level 3.
	 * (Rules using Level 4's `or` combinator or `not (...)` without enclosing parentheses
	 * are ignored during parsing. See the support table.) The range syntax such as
	 * `(width &gt;= 400px)` arrives rewritten into Level 3 features and the strict
	 * `-foliojet-gt-`/`-foliojet-lt-` ones (2026-10-09, {@link AtRulePreludeRewriter}).
	 * </p>
	 */
	private boolean evaluateMediaExpression(CSSMediaExpression expression) {
		String feature = expression.getFeature();
		if (feature == null) {
			return false;
		}
		feature = feature.toLowerCase(java.util.Locale.ROOT);
		if (feature.equals("orientation")) {
			String value = expression.getValue() != null
					? expression.getValue().getAsCSSString(MEDIA_WRITER_SETTINGS, 0).trim().toLowerCase(java.util.Locale.ROOT)
					: null;
			boolean landscape = this.resolvePageWidth() > this.resolvePageHeight();
			if ("landscape".equals(value)) {
				return landscape;
			}
			if ("portrait".equals(value)) {
				return !landscape;
			}
			return false;
		}
		if (feature.equals("overflow-block")) {
			final String overflow = this.overflowBlock();
			if (expression.getValue() == null) {
				return !overflow.equals("none");
			}
			return overflow.equals(expression.getValue().getAsCSSString(MEDIA_WRITER_SETTINGS, 0).trim()
					.toLowerCase(java.util.Locale.ROOT));
		}
		if (feature.equals("scripting")) {
			// No script runs (Media Queries 5): (scripting: none) holds, (scripting) alone and the other values do
			// not. Sites show under it what their script would build (2026-11-28: the Kotlin docs, JetBrains
			// Writerside, keep the article display:none until a script or an 8 s animation reveals it; Chrome with
			// scripts off printed it, COPPER printed an empty page)
			return expression.getValue() != null && "none".equals(expression.getValue()
					.getAsCSSString(MEDIA_WRITER_SETTINGS, 0).trim().toLowerCase(java.util.Locale.ROOT));
		}
		final String preference = USER_PREFERENCES.get(feature);
		if (preference != null) {
			// The user preference features (Media Queries 5) answer Chrome's defaults (2026-11-28: WIRED hides its
			// navigation drawer under (prefers-reduced-motion: no-preference) and (... reduce); matching neither, the
			// drawer covered the article on every page). Alone, a feature holds unless its value is none or
			// no-preference; light is the paper's colour scheme.
			if (expression.getValue() == null) {
				return !preference.equals("none") && !preference.equals("no-preference");
			}
			return preference.equals(expression.getValue().getAsCSSString(MEDIA_WRITER_SETTINGS, 0).trim()
					.toLowerCase(java.util.Locale.ROOT));
		}
		final int colorDevice = colorDevice(feature);
		if (colorDevice >= 0 || feature.equals("color-gamut")) {
			return this.evaluateColorFeature(feature, colorDevice, expression);
		}
		if (expression.getValue() == null) {
			// Other boolean context queries without values are unsupported.
			return false;
		}
		String valueText = expression.getValue().getAsCSSString(MEDIA_WRITER_SETTINGS, 0);
		if (feature.endsWith("aspect-ratio") && !feature.contains("device")) {
			return this.evaluateAspectRatio(feature, valueText);
		}
		final AbsoluteLengthValue value = this.mediaLength(expression.getValue());
		if (value == null) {
			return false;
		}
		double length = value.getLength();
		switch (feature) {
		case "width":
			return length == this.resolvePageWidth();
		case "min-width":
			return this.resolvePageWidth() >= length;
		case "max-width":
			return this.resolvePageWidth() <= length;
		case "height":
			return length == this.resolvePageHeight();
		case "min-height":
			return this.resolvePageHeight() >= length;
		case "max-height":
			return this.resolvePageHeight() <= length;
		// The strict comparisons of the range syntax (width > 400px), rewritten by AtRulePreludeRewriter.
		case AtRulePreludeRewriter.MEDIA_GT + "width":
			return this.resolvePageWidth() > length;
		case AtRulePreludeRewriter.MEDIA_LT + "width":
			return this.resolvePageWidth() < length;
		case AtRulePreludeRewriter.MEDIA_GT + "height":
			return this.resolvePageHeight() > length;
		case AtRulePreludeRewriter.MEDIA_LT + "height":
			return this.resolvePageHeight() < length;
		default:
			// Conservatively treat unsupported features as non-matching.
			return false;
		}
	}

	/**
	 * The value Chrome answers for a colour media feature (Media Queries 4 §6), with or without its min-/max- prefix: 8
	 * bits per colour component, no colour map and no monochrome; -1 for any other feature.
	 */
	private static int colorDevice(final String feature) {
		final String base = feature.startsWith("min-") || feature.startsWith("max-") ? feature.substring(4) : feature;
		return switch (base) {
		case "color" -> 8;
		case "color-index", "monochrome" -> 0;
		default -> -1;
		};
	}

	/**
	 * Evaluates the colour media features as Chrome answers them (2026-12-13, measured round 1: formel1.de prints the
	 * addresses of its links after them under print and withdraws them under print and (color); with (color) unmatched,
	 * 73 addresses ran over the race results and off the paper). Alone, color holds and color-index and monochrome do
	 * not; color-gamut holds alone and for srgb.
	 */
	private boolean evaluateColorFeature(final String feature, final int device, final CSSMediaExpression expression) {
		final String value = expression.getValue() == null ? null
				: expression.getValue().getAsCSSString(MEDIA_WRITER_SETTINGS, 0).trim().toLowerCase(java.util.Locale.ROOT);
		if (device < 0) {
			// color-gamut: srgb, and the boolean form, which asks for at least srgb (codex review)
			return value == null || "srgb".equals(value);
		}
		if (value == null) {
			// A min-/max- feature needs its value (Media Queries 4 §2.4.3)
			return device != 0 && !feature.startsWith("min-") && !feature.startsWith("max-");
		}
		final int n;
		try {
			n = Integer.parseInt(value);
		} catch (final NumberFormatException e) {
			return false;
		}
		if (feature.startsWith("min-")) {
			return device >= n;
		}
		if (feature.startsWith("max-")) {
			return device <= n;
		}
		return device == n;
	}

	/**
	 * The value of the overflow-block media feature (2026-10-23): {@code optional-paged} for slides, the value that
	 * Media Queries 4 dropped for want of a user agent ({@link UAProps#slides}); {@code scroll} for one page as tall as
	 * its content (output.auto-height); {@code none} where nothing past the page is shown (output.no-page-break);
	 * {@code paged} otherwise.
	 */
	private String overflowBlock() {
		if (UAProps.slides(this.ua)) {
			return "optional-paged";
		}
		if (UAProps.OUTPUT_AUTO_HEIGHT.getBoolean(this.ua)) {
			return "scroll";
		}
		if (UAProps.OUTPUT_NO_PAGE_BREAK.getBoolean(this.ua)) {
			return "none";
		}
		return "paged";
	}

	/**
	 * Evaluates aspect-ratio, min-/max-aspect-ratio and their strict range forms against the page's width / height
	 * (2026-10-09). The value is a ratio ({@code 16/9}) or a number ({@code 1.5}).
	 */
	private boolean evaluateAspectRatio(final String feature, final String valueText) {
		final String text = valueText.replaceAll("\\s+", "");
		final int slash = text.indexOf('/');
		final double a, b;
		try {
			a = Double.parseDouble(slash == -1 ? text : text.substring(0, slash));
			b = slash == -1 ? 1 : Double.parseDouble(text.substring(slash + 1));
		} catch (NumberFormatException e) {
			return false;
		}
		final double width = this.resolvePageWidth(), height = this.resolvePageHeight();
		if (!(a > 0) || !(b > 0) || !(height > 0)) {
			return false;
		}
		// Compare width / height with a / b without dividing (width * b against height * a).
		final double left = width * b, right = height * a;
		final double epsilon = 1e-9 * Math.max(left, right);
		final int cmp = Math.abs(left - right) <= epsilon ? 0 : Double.compare(left, right);
		switch (feature) {
		case "aspect-ratio":
			return cmp == 0;
		case "min-aspect-ratio":
			return cmp >= 0;
		case "max-aspect-ratio":
			return cmp <= 0;
		case AtRulePreludeRewriter.MEDIA_GT + "aspect-ratio":
			return cmp > 0;
		case AtRulePreludeRewriter.MEDIA_LT + "aspect-ratio":
			return cmp < 0;
		default:
			return false;
		}
	}

	/**
	 * Resolves em/rem in media queries. Media queries have no element context,
	 * so both units can resolve statically against the <b>initial font size</b>
	 * (medium; Media Queries Level 3 §6). Real sites sometimes
	 * use rem, as in {@code (min-width: 70rem)}; rejecting it here
	 * makes the entire @media fail (observed in a defect where the sidebar
	 * on 5ch.io stayed display:none and disappeared entirely). ex/ch still
	 * require font metrics and remain unsupported (return null).
	 */
	private AbsoluteLengthValue mediaFontRelativeLength(String valueText) {
		String text = valueText.trim().toLowerCase(java.util.Locale.ROOT);
		String number;
		if (text.endsWith("rem")) {
			number = text.substring(0, text.length() - 3);
		} else if (text.endsWith("em")) {
			number = text.substring(0, text.length() - 2);
		} else {
			return null;
		}
		final double ratio;
		try {
			ratio = Double.parseDouble(number.trim());
		} catch (NumberFormatException e) {
			return null;
		}
		return AbsoluteLengthValue.create(this.ua,
				ratio * this.ua.getFontSize(net.zamasoft.foliojet.ua.AbsoluteFontSize.MEDIUM));
	}

	/**
	 * A calc(), min(), max() or clamp() of lengths in a media query (2026-11-29), its em and rem at the initial font
	 * size as {@link #mediaFontRelativeLength}. Such a query never held: Primer (GitHub) lays its pages out narrow under
	 * {@code (width <= calc(48rem - .02px))}, and the repository page printed its side pane before the files.
	 */
	private AbsoluteLengthValue mediaCalcLength(final com.helger.css.decl.CSSExpression expression) {
		final java.util.List<net.zamasoft.foliojet.css.token.CssToken> tokens = net.zamasoft.foliojet.css.token.Tokens
				.fromExpression(expression);
		if (tokens.size() != 1) {
			return null;
		}
		if (tokens.get(0) instanceof net.zamasoft.foliojet.css.token.CssToken.Dim) {
			// viewport units on the page area, as everywhere else (2026-12-07, for the lengths of sizes)
			return ValueUtils.toAbsoluteLength(this.ua, tokens.get(0));
		}
		final net.zamasoft.foliojet.css.value.Value value = net.zamasoft.foliojet.css.util.CalcValueUtils
				.toCalc(this.ua, tokens.get(0));
		if (value instanceof AbsoluteLengthValue length) {
			return length;
		}
		if (value instanceof net.zamasoft.foliojet.css.value.CalcFontRelativeValue relative) {
			return AbsoluteLengthValue.create(this.ua, relative.approximateAbsolute(this.ua));
		}
		return null;
	}

	/** A media feature's length: absolute units, em and rem at the initial font size, viewport units, math functions. */
	private AbsoluteLengthValue mediaLength(final com.helger.css.decl.CSSExpression expression) {
		final String valueText = expression.getAsCSSString(MEDIA_WRITER_SETTINGS, 0);
		AbsoluteLengthValue value = ValueUtils.toAbsoluteLength(this.ua, false, valueText);
		if (value == null) {
			value = this.mediaFontRelativeLength(valueText);
		}
		if (value == null) {
			value = this.mediaCalcLength(expression);
		}
		return value;
	}

	/**
	 * The source size an img's {@code sizes} attribute gives, in this user agent's units (HTML §4.8.4.3.10,
	 * 2026-12-07): the length of the first entry whose media condition holds as {@code @media} evaluates it, read as a
	 * media feature's length is; 100vw when there is no attribute or no entry holds. {@code auto} is passed over: it
	 * asks for the laid-out width, which is not known when the image is chosen.
	 *
	 * @param sizes the attribute's value, or null
	 * @return the source size, or -1 when an entry holds but its length does not parse
	 */
	public double sourceSize(final String sizes) {
		if (sizes != null) {
			for (final String raw : splitTopLevelCommas(sizes)) {
				final String entry = raw.trim();
				final int at = sourceSizeValueStart(entry);
				if (at == -1) {
					continue;
				}
				final String condition = entry.substring(0, at).trim();
				if (!condition.isEmpty() && !this.mediaMatches(condition)) {
					continue;
				}
				final AbsoluteLengthValue length = this.mediaFeatureLength(entry.substring(at).trim());
				return length != null && length.getLength() >= 0 ? length.getLength() : -1;
			}
		}
		return net.zamasoft.foliojet.css.util.ConfiguredPage.contentArea(this.ua)[0];
	}

	/** Splits at the commas outside parentheses (a calc() holds none, but min() and max() do). */
	private static List<String> splitTopLevelCommas(final String text) {
		final List<String> parts = new ArrayList<>();
		int depth = 0, start = 0;
		for (int i = 0; i < text.length(); ++i) {
			final char c = text.charAt(i);
			if (c == '(') {
				++depth;
			} else if (c == ')' && depth > 0) {
				--depth;
			} else if (c == ',' && depth == 0) {
				parts.add(text.substring(start, i));
				start = i + 1;
			}
		}
		parts.add(text.substring(start));
		return parts;
	}

	/**
	 * Where the length at the end of a sizes entry starts: its last word, or a function such as calc(); -1 for none
	 * (an empty entry, auto, or a media condition alone).
	 */
	private static int sourceSizeValueStart(final String entry) {
		if (entry.isEmpty() || entry.equalsIgnoreCase("auto")) {
			return -1;
		}
		int i = entry.length();
		if (entry.charAt(i - 1) == ')') {
			int depth = 0;
			for (--i; i >= 0; --i) {
				final char c = entry.charAt(i);
				if (c == ')') {
					++depth;
				} else if (c == '(' && --depth == 0) {
					break;
				}
			}
			final int open = i;
			while (i > 0 && (Character.isLetter(entry.charAt(i - 1)) || entry.charAt(i - 1) == '-')) {
				--i;
			}
			return open <= 0 || i == open ? -1 : i;
		}
		while (i > 0 && !Character.isWhitespace(entry.charAt(i - 1))) {
			--i;
		}
		return i;
	}

	/** A length as a media feature's value reads it ({@link #mediaLength}), or null. */
	private AbsoluteLengthValue mediaFeatureLength(final String length) {
		try {
			final CascadingStyleSheet sheet = this.toSheet("@media (min-width: " + length + ") {}");
			if (sheet.getRuleCount() == 1 && sheet.getRuleAtIndex(0) instanceof CSSMediaRule rule
					&& rule.getAllMediaQueries().size() == 1
					&& rule.getAllMediaQueries().get(0).getAllMediaExpressions().size() == 1) {
				final CSSMediaExpression expression = rule.getAllMediaQueries().get(0).getAllMediaExpressions().get(0);
				return expression.getValue() == null ? null : this.mediaLength(expression.getValue());
			}
		} catch (final CSSException e) {
			// not a length
		}
		return null;
	}

	private Double pageWidth, pageHeight;

	/** The page area's width that media queries measure (see {@link #evaluateMediaExpression}). */
	private double resolvePageWidth() {
		if (this.pageWidth == null) {
			this.pageWidth = net.zamasoft.foliojet.css.util.ConfiguredPage.contentArea(this.ua)[0];
		}
		return this.pageWidth;
	}

	/** The page area's height that media queries measure (see {@link #evaluateMediaExpression}). */
	private double resolvePageHeight() {
		if (this.pageHeight == null) {
			this.pageHeight = net.zamasoft.foliojet.css.util.ConfiguredPage.contentArea(this.ua)[1];
		}
		return this.pageHeight;
	}

	/** Probe ph-css directly: recovery can return a sheet but swallow the rule after {@code @supports}. */
	private static boolean isDeclarationReadable(final String condition) {
		final CascadingStyleSheet sheet = CSSReader.readFromStringReader(
				"@supports (" + condition + "){a{b:c}} z{b:c}", DeclarationParser.settings());
		return sheet != null && sheet.getRuleCount() == 2
				&& sheet.getRuleAtIndex(0) instanceof CSSSupportsRule rule
				&& rule.getSupportsConditionMemberCount() == 1
				&& rule.getSupportsConditionMemberAtIndex(0) instanceof CSSSupportsConditionDeclaration
				&& sheet.getRuleAtIndex(1) instanceof CSSStyleRule next
				&& next.getSelectorCount() == 1 && "z".equals(next.getSelectorAtIndex(0).getAsCSSString());
	}

	/**
	 * Evaluates @supports conditions (and/or/not and parenthesized nesting). The CSS specification
	 * does not allow and/or to mix at the same level (parentheses are required to mix them),
	 * so a left fold suffices. Nesting depth comes from syntax (levels in handwritten CSS),
	 * so use bounded recursion, as for nested calc() functions.
	 */
	private boolean evaluateSupports(List<ICSSSupportsConditionMember> members, URI uri, int depth) {
		if (depth > MAX_DEPTH || members.isEmpty()) {
			return false;
		}
		Boolean result = null;
		ECSSSupportsConditionOperator pendingOp = null;
		for (ICSSSupportsConditionMember member : members) {
			if (member instanceof ECSSSupportsConditionOperator op) {
				pendingOp = op;
				continue;
			}
			boolean value = this.evaluateSupportsMember(member, uri, depth);
			if (result == null) {
				result = value;
			} else if (pendingOp == ECSSSupportsConditionOperator.OR) {
				result = result || value;
			} else {
				result = result && value;
			}
		}
		return result != null && result;
	}

	private boolean evaluateSupportsMember(ICSSSupportsConditionMember member, URI uri, int depth) {
		if (depth > MAX_DEPTH) {
			return false;
		}
		if (member instanceof CSSSupportsConditionDeclaration declMember) {
			CSSDeclaration declaration = declMember.getDeclaration();
			if (AtRulePreludeRewriter.MARKER.equalsIgnoreCase(declaration.getProperty())) {
				// A function or unreadable declaration evaluated before parsing.
				return "1".equals(declaration.getExpressionAsCSSString().trim());
			}
			List<CssToken> tokens = Tokens.fromExpression(declaration.getExpression());
			return ElementPropertySet.getInstance().supports(declaration.getProperty(), tokens, this.ua, uri);
		}
		if (member instanceof CSSSupportsConditionNegation negation) {
			return !this.evaluateSupportsMember(negation.getSupportsMember(), uri, depth + 1);
		}
		if (member instanceof CSSSupportsConditionNested nested) {
			return this.evaluateSupports(nested.getAllMembers(), uri, depth + 1);
		}
		// Other syntax ph-css 8.2.1 cannot parse is unsupported (non-matching). selector(), font-tech() and
		// font-format() arrive as AtRulePreludeRewriter.MARKER declarations.
		return false;
	}

	/**
	 * Whether one complex selector, the argument of an {@code @supports selector()} condition, is supported: it
	 * parses and every pseudo-class and pseudo-element in it is known (CSS Conditional 4 parses it non-forgivingly).
	 */
	private boolean isSelectorSupported(final String selector) {
		try {
			final List<Selector> selectors = this.parseSelectorTexts(List.of(selector));
			return selectors != null && selectors.size() == 1;
		} catch (final RuntimeException e) {
			// CSSException included
			return false;
		}
	}

	private static List<CSSDeclaration> pageDeclarations(CSSPageRule pageRule) {
		List<CSSDeclaration> declarations = new ArrayList<CSSDeclaration>();
		for (ICSSPageRuleMember member : pageRule.getAllMembers()) {
			if (member instanceof CSSDeclaration declaration) {
				declarations.add(declaration);
			}
			// page() handles page margin boxes (@top-center, etc.) separately.
		}
		return declarations;
	}

	private void page(CSSPageRule pageRule, URI uri, boolean mediaOk) {
		if (!mediaOk) {
			return;
		}
		// Named pages:
		// process every entry in the selector list, converting names plus compound pseudo-pages
		// (chapter:first, etc.) to structured PageRule objects. Unsupported pseudo-pages (:nth(), etc.) invalidate only that selector.
		final List<String> selectors = pageRule.getAllSelectors();
		final List<String> names = new ArrayList<String>();
		final List<Byte> masks = new ArrayList<Byte>();
		final List<List<net.zamasoft.foliojet.css.PageRule.Nth>> nthLists = new ArrayList<>();
		if (selectors.isEmpty()) {
			names.add(null);
			masks.add((byte) 0);
			nthLists.add(List.of());
		} else {
			selector: for (final String selector : selectors) {
				String name = null;
				byte mask = 0;
				final List<net.zamasoft.foliojet.css.PageRule.Nth> nths = new ArrayList<>();
				final String[] parts = selector.split(":", -1);
				if (!parts[0].isEmpty()) {
					name = parts[0];
				}
				for (int i = 1; i < parts.length; ++i) {
					final String pseudo = parts[i];
					if ("first".equalsIgnoreCase(pseudo)) {
						mask |= net.zamasoft.foliojet.css.PageRule.PSEUDO_FIRST;
					} else if ("left".equalsIgnoreCase(pseudo)) {
						mask |= net.zamasoft.foliojet.css.PageRule.PSEUDO_LEFT;
					} else if ("right".equalsIgnoreCase(pseudo)) {
						mask |= net.zamasoft.foliojet.css.PageRule.PSEUDO_RIGHT;
					} else if ("single".equalsIgnoreCase(pseudo)) {
						mask |= net.zamasoft.foliojet.css.PageRule.PSEUDO_SINGLE;
					} else if ("blank".equalsIgnoreCase(pseudo)) {
						mask |= net.zamasoft.foliojet.css.PageRule.PSEUDO_BLANK;
					} else if (AtRulePreludeRewriter.decodePageNth(pseudo) != null) {
						// :nth(An+B [of name]), written by AtRulePreludeRewriter for ph-css (2026-10-28)
						nths.add(AtRulePreludeRewriter.decodePageNth(pseudo));
					} else {
						this.ua.message(MessageCodes.WARN_BAD_CSS_SYNTAX, uri.toString(),
								"未対応のページ擬似クラスです: :" + AtRulePreludeRewriter.unwritePageNth(pseudo));
						continue selector;
					}
				}
				names.add(name);
				masks.add(mask);
				nthLists.add(List.copyOf(nths));
			}
		}
		if (names.isEmpty()) {
			return;
		}
		final Declaration declaration = DeclarationParser.convert(pageDeclarations(pageRule), null,
				PagePropertySet.getInstance(), this.ua, uri);
		for (int s = 0; s < names.size(); ++s) {
			final net.zamasoft.foliojet.css.PageRule rule = this.cssStyleSheet.addPageRule(names.get(s),
					masks.get(s), nthLists.get(s), declaration);

			// Page margin boxes (@top-center, etc., css-page-3 §7)
			for (ICSSPageRuleMember member : pageRule.getAllMembers()) {
				if (member instanceof CSSPageMarginBlock marginBlock) {
					if ("@footnote".equalsIgnoreCase(marginBlock.getPageMarginSymbol())) {
						// There is one area per document. Do not duplicate it for later entries in the selector list.
						if (s == 0) {
							this.footnoteArea(marginBlock.getAllDeclarations(), uri);
						}
						continue;
					}
					final MarginBoxName box = MarginBoxName.fromSymbol(marginBlock.getPageMarginSymbol());
					if (box == null) {
						if (s == 0) {
							this.ua.message(MessageCodes.WARN_BAD_CSS_SYNTAX, uri.toString(),
									"未知のページマージンボックスです: " + marginBlock.getPageMarginSymbol());
						}
						continue;
					}
					Declaration boxDeclaration = DeclarationParser.convert(marginBlock.getAllDeclarations(), null,
							ElementPropertySet.getInstance(), this.ua, uri);
					this.cssStyleSheet.addPageRuleMarginBox(rule, box, boxDeclaration);
				}
			}
		}
	}

	private void fontFace(CSSFontFaceRule fontFaceRule, URI uri) {
		Declaration decl = DeclarationParser.convert(fontFaceRule.getAllDeclarations(), null,
				FontFacePropertySet.getInstance(), this.ua, uri);
		if (decl == null) {
			return;
		}
		CSSStyle style = CSSStyle.getCSSStyle(this.ua, null, null);
		decl.applyProperties(style);
		final URI[] uris = Src.get(style);
		if (uris == null) {
			return;
		}
		final FontFace face = new FontFace();
		face.fontFamily = CSSFontFamily.get(style);
		face.fontWeight = FontWeight.get(style);
		face.fontWeightMax = FontWeight.getMax(style);
		face.fontStyle = CSSFontStyle.get(style);
		face.widthClass = net.zamasoft.foliojet.css.impl.property.font.FontStretch.getWidthClass(style);
		face.unicodeRange = CSSUnicodeRange.get(style);
		face.variationSettings = net.zamasoft.foliojet.css.impl.property.font.FontVariationSettings.get(style);
		// Only a local() source takes its italic and weight from the font: without one, the faces of a family are chosen
		// by their descriptors before any is read (2026-12-07, the MongoDB documentation page read 27 CJK faces, 72MB,
		// and timed out)
		face.mayBeLocal = Arrays.stream(uris).anyMatch(u -> "local-font".equals(u.getScheme()));
		// The sources are tried when a font style first names the family (2026-10-08): a face the document never uses
		// is not fetched or read, and a source that cannot be read is reported only for a face that is used. Reading
		// every face when the style sheet was parsed doubled the time of a page that imports a CJK web font in 61
		// unicode-range files and never uses it (wordpress-docs: 9 -> 18 seconds).
		face.loader = (pending, reader) -> {
			for (final URI srcUri : uris) {
				try {
					Source src = null;
					try {
						if (srcUri.getScheme() != null && srcUri.getScheme().equals("local-font")) {
							final String name = srcUri.getSchemeSpecificPart();
							final Font local = Font.decode(name);
							// Font.decode never fails: a name not installed comes back as the Dialog logical font. Try
							// the next source instead (2026-10-08); once the policy stopped hiding @font-face fonts,
							// local('Meiryo') on a server without Meiryo set Japanese text in Dialog.
							if (local == null || ("Dialog".equals(local.getFamily(java.util.Locale.ROOT))
									&& !"Dialog".equalsIgnoreCase(name))) {
								continue;
							}
							pending.src = null;
							pending.local = local;
						} else {
							src = this.ua.resolve(srcUri);
							if (!src.exists()) {
								continue;
							}
							pending.local = null;
							pending.src = src;
						}
						reader.read(pending);
						return true;
					} finally {
						if (src != null) {
							this.ua.release(src);
						}
					}
				} catch (Exception e) {
					LOG.log(Level.FINE, "Font error", e);
				}
			}
			pending.src = null;
			pending.local = null;
			this.ua.message(MessageCodes.WARN_MISSING_FONT_FILE, Arrays.asList(uris).toString());
			return false;
		};
		try {
			final FontManager fm = this.ua.getFontManager();
			fm.addFontFace(face);
		} catch (Exception e) {
			LOG.log(Level.FINE, "Font error", e);
		}
	}

	private void importStyle(String href, URI baseURI, String encoding, int layer) {
		if (this.uriStack.size() > MAX_DEPTH) {
			this.ua.message(MessageCodes.WARN_DEEP_IMPORT, baseURI.toString(), String.valueOf(MAX_DEPTH));
			return;
		}
		URI uri;
		try {
			uri = URIHelper.resolve(this.ua.getDocumentContext().getEncoding(), baseURI, href);
		} catch (URISyntaxException e) {
			this.ua.message(MessageCodes.WARN_MISSING_CSS_STYLESHEET, href);
			return;
		}
		for (int i = 0; i < this.uriStack.size(); ++i) {
			if (this.uriStack.get(i).equals(uri)) {
				this.ua.message(MessageCodes.WARN_LOOP_IMPORT, baseURI.toString(), uri.toString());
				return;
			}
		}
		if (this.imports >= MAX_IMPORTS) {
			// Reported once: every import after this one is skipped too
			if (this.imports == MAX_IMPORTS) {
				++this.imports;
				this.ua.message(MessageCodes.WARN_BAD_CSS_SYNTAX, baseURI.toString(),
						"@import ignored from here on: more than " + MAX_IMPORTS + " style sheets imported");
			}
			return;
		}
		++this.imports;
		try {
			Source source = this.ua.resolve(uri);
			try {
				// An error page or an HTML page is not a style sheet here either, as for a link (2026-12-10, real-site round 37,
				// attrs.org: an @import answered with an HTML page, whose h2 rule made the headings 33.75pt and white)
				if (CSSProcessor.isErrorPage(this.ua, source)) {
					this.ua.message(MessageCodes.WARN_MISSING_CSS_STYLESHEET, uri.toString());
					return;
				}
				InputSource inputSource = XMLUtils.toCSSInputSource(source, encoding);
				this.parse(inputSource, layer);
			} finally {
				this.ua.release(source);
			}
		} catch (CSSException e) {
			this.ua.message(MessageCodes.WARN_BAD_CSS_SYNTAX, uri.toString(), e.getMessage());
			LOG.log(Level.FINE, "CSS文法エラー", e);
		} catch (IOException e) {
			this.ua.message(MessageCodes.WARN_MISSING_CSS_STYLESHEET, uri.toString());
			LOG.log(Level.FINE, "CSS読み込みエラー", e);
		}
	}

	private static String read(Reader reader) throws IOException {
		StringBuilder builder = new StringBuilder();
		char[] buffer = new char[4096];
		for (int len = reader.read(buffer); len != -1; len = reader.read(buffer)) {
			builder.append(buffer, 0, len);
		}
		return builder.toString();
	}

	/** The SHA-256 of a style sheet's text, in hex (identifies a source across passes). */
	private static String sha256(final String text) {
		try {
			return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
					.digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		} catch (final java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
