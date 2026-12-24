package net.zamasoft.foliojet.css.impl.property.content;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.counterstyle.CounterStyles;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.AttrValue;
import net.zamasoft.foliojet.css.value.CounterValue;
import net.zamasoft.foliojet.css.value.CountersValue;
import net.zamasoft.foliojet.css.value.LeaderValue;
import net.zamasoft.foliojet.css.value.ListStyleTypeValue;
import net.zamasoft.foliojet.css.value.QuoteValue;
import net.zamasoft.foliojet.css.value.StringFunctionValue;
import net.zamasoft.foliojet.css.value.StringValue;
import net.zamasoft.foliojet.css.value.TargetCounterValue;
import net.zamasoft.foliojet.css.value.TargetTextValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.ValueListValue;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.PageAssignmentState.Mode;
import net.zamasoft.foliojet.css.value.ElementFunctionValue;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;

/**
 * @author MIYABE Tatsuhiko
 */
public class Content extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new Content();

	public static Value[] get(CSSStyle style) {
		Value value = style.get(INFO);
		if (value == KeywordValue.NONE) {
			return null;
		}
		return ((ValueListValue) value).getValues();
	}

	protected Content() {
		super("content");
	}

	public Value getDefault(CSSStyle style) {
		return KeywordValue.NONE;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return value;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		if (tokens.size() == 1 && (tokens.eat("none") || tokens.eat("normal"))) {
			return KeywordValue.NONE;
		}

		ArrayList<Value> values = new ArrayList<Value>();
		while (tokens.hasNext()) {
			// css-content-3: visual content may be followed by `/` and alternative text
			// for speech/accessibility. This is not content generated for visual media.
			// MDN puts a legacy compatibility declaration first and overrides it with modern syntax,
			// so rejecting the slash exposed " (external)" from the legacy declaration in the PDF.
			if (tokens.eatSlash()) {
				if (values.isEmpty()) {
					throw new PropertyException();
				}
				parseAlternativeText(tokens, ua);
				break;
			}
			final CssToken lu = tokens.next();
			if (lu instanceof CssToken.Str str) {// <string>
				values.add(new StringValue(str.value()));
			} else if (ValueUtils.isImage(lu)) {// <uri> | image-set()(2026-08-29)
				try {
					final Value image = ValueUtils.toImage(ua, uri, lu);
					if (image == null) {
						throw new PropertyException();
					}
					values.add(image);
				} catch (URISyntaxException e) {
					ua.message(MessageCodes.WARN_BAD_LINK_URI, ValueUtils.uriText(lu));
				}
			} else if (lu instanceof CssToken.Ident ident) {// quote
				switch (ident.lower()) {
				case "open-quote":
					values.add(QuoteValue.OPEN_QUOTE_VALUE);
					break;
				case "close-quote":
					values.add(QuoteValue.CLOSE_QUOTE_VALUE);
					break;
				case "no-open-quote":
					values.add(QuoteValue.NO_OPEN_QUOTE_VALUE);
					break;
				case "no-close-quote":
					values.add(QuoteValue.NO_CLOSE_QUOTE_VALUE);
					break;
				default:
					throw new PropertyException();
				}
			} else if (lu instanceof CssToken.Func func) {
				if (func.is("counter")) {// <counter>
					values.add(parseCounter(func.argStream(), ua));
				} else if (func.is("counters")) {// <counters>
					values.add(parseCounters(func.argStream(), ua));
				} else if (func.is("attr")) {// attr(x)
					values.add(parseAttr(func.argStream()));
				} else if (func.is("-cssj-page-ref")) {
					values.add(parsePageRef(func.argStream(), ua));
					noteTargetCounter(ua);
				} else if (func.is("target-counter")) {
					values.add(parseTargetCounter(func.argStream(), ua));
					noteTargetCounter(ua);
				} else if (func.is("target-counters")) {
					values.add(parseTargetCounters(func.argStream(), ua));
				} else if (func.is("target-text")) {
					values.add(parseTargetText(func.argStream()));
				} else if (func.is("string")) {
					values.add(parseStringFunc(func.argStream()));
				} else if (func.is("element")) {
					// element() must be the sole value of content.
					if (!values.isEmpty() || tokens.hasNext()) {
						throw new PropertyException();
					}
					final TokenStream params = func.argStream();
					final String name = params.ident();
					if (name == null
							|| java.util.Set.of("none", "default", "initial", "inherit", "unset", "revert", "revert-layer")
									.contains(name.toLowerCase(java.util.Locale.ROOT))) {
						throw new PropertyException();
					}
					values.add(new ElementFunctionValue(name, parseAssignmentMode(params)));
				} else if (func.is("leader")) {
					values.add(parseLeader(func.argStream()));
				} else {
					throw new PropertyException();
				}
			} else {
				throw new PropertyException();
			}
		}
		if (values.isEmpty()) {
			throw new PropertyException();
		}
		return new ValueListValue((Value[]) values.toArray(new Value[values.size()]));
	}

	/**
	 * Validates and consumes {@code / [ <string> | <counter> | <attr()> ]+}.
	 * The current output media are visual, so do not include alternatives in generated boxes.
	 */
	private static void parseAlternativeText(final TokenStream tokens, final UserAgent ua)
			throws PropertyException {
		boolean any = false;
		while (tokens.hasNext()) {
			final CssToken token = tokens.next();
			if (token instanceof CssToken.Str) {
				any = true;
			} else if (token instanceof CssToken.Func func && func.is("counter")) {
				parseCounter(func.argStream(), ua);
				any = true;
			} else if (token instanceof CssToken.Func func && func.is("counters")) {
				parseCounters(func.argStream(), ua);
				any = true;
			} else if (token instanceof CssToken.Func func && func.is("attr")) {
				parseAttr(func.argStream());
				any = true;
			} else {
				throw new PropertyException();
			}
		}
		if (!any) {
			throw new PropertyException();
		}
	}

	private static AttrValue parseAttr(final TokenStream params) throws PropertyException {
		final String name = params.ident();
		if (name == null || params.hasNext()) {
			throw new PropertyException();
		}
		return new AttrValue(name);
	}

	/** package-visible: {@link StringSet} reuses {@code counter()} parsing. */
	static CounterValue parseCounter(TokenStream params, UserAgent ua) throws PropertyException {
		final String id = params.ident();
		if (id == null) {
			throw new PropertyException();
		}
		if (!params.hasNext()) {
			return new CounterValue(id);
		}
		params.eatComma();
		final String listStyle = identOrString(params);
		if (listStyle == null || params.hasNext()) {
			throw new PropertyException();
		}
		return new CounterValue(id, CounterStyles.styleCode(ua, listStyle));
	}

	/** package-visible: {@link StringSet} reuses {@code counters()} parsing. */
	static CountersValue parseCounters(TokenStream params, UserAgent ua) throws PropertyException {
		final String id = params.ident();
		if (id == null) {
			throw new PropertyException();
		}
		params.eatComma();
		final String delimiter = params.string();
		if (delimiter == null) {
			throw new PropertyException();
		}
		if (!params.hasNext()) {
			return new CountersValue(id, delimiter);
		}
		params.eatComma();
		final String listStyle = identOrString(params);
		if (listStyle == null || params.hasNext()) {
			throw new PropertyException();
		}
		return new CountersValue(id, delimiter, CounterStyles.styleValue(ua, listStyle));
	}

	/** {@code string(name[, first|start|last|first-except])} */
	private static StringFunctionValue parseStringFunc(TokenStream params) throws PropertyException {
		final String name = params.ident();
		if (name == null) {
			throw new PropertyException();
		}
		return new StringFunctionValue(name, parseAssignmentMode(params));
	}

	/** Page-local resolution policy shared by string()/element(). */
	private static Mode parseAssignmentMode(final TokenStream params) throws PropertyException {
		Mode mode = Mode.FIRST;
		if (params.hasNext()) {
			if (!params.eatComma()) {
				throw new PropertyException();
			}
			final String modeStr = params.ident();
			if (modeStr == null) {
				throw new PropertyException();
			}
			switch (modeStr.toLowerCase(java.util.Locale.ROOT)) {
			case "first":
				mode = Mode.FIRST;
				break;
			case "start":
				mode = Mode.START;
				break;
			case "last":
				mode = Mode.LAST;
				break;
			case "first-except":
				mode = Mode.FIRST_EXCEPT;
				break;
			default:
				throw new PropertyException();
			}
			if (params.hasNext()) {
				throw new PropertyException();
			}
		}
		return mode;
	}

	/**
	 * {@code leader(dotted|solid|space|<string>)} (css-content-3). Normalizes keywords.
	 * A string that becomes empty after removing line breaks is a syntax error
	 * (to avoid infinite repetition with a zero-length period).
	 */
	private static LeaderValue parseLeader(TokenStream params) throws PropertyException {
		final CssToken first = params.hasNext() ? params.next() : null;
		if (first == null || params.hasNext()) {
			throw new PropertyException();
		}
		if (first instanceof CssToken.Ident ident) {
			switch (ident.lower()) {
			case "dotted":
				return LeaderValue.DOTTED;
			case "solid":
				return LeaderValue.SOLID;
			case "space":
				return LeaderValue.SPACE;
			default:
				throw new PropertyException();
			}
		}
		if (first instanceof CssToken.Str str) {
			final String pattern = str.value().replaceAll("[\\r\\n]", "");
			if (pattern.isEmpty()) {
				throw new PropertyException();
			}
			return new LeaderValue(pattern);
		}
		throw new PropertyException();
	}

	/** Type of the ref/attr() resolution target plus its ID string. */
	private record TargetRef(byte type, String ref) {
	}

	/**
	 * Resolves a reference target (REF for ident/string/url(), ATTR for attr()).
	 * Shared by {@code -cssj-page-ref()}, {@code target-counter()},
	 * {@code target-counters()}, and {@code target-text()}.
	 */
	private static TargetRef parseTargetRef(TokenStream params) throws PropertyException {
		final CssToken first = params.next();
		if (first instanceof CssToken.Ident ident) {
			return new TargetRef(TargetCounterValue.REF, ident.name());
		} else if (first instanceof CssToken.Str str) {
			return new TargetRef(TargetCounterValue.REF, str.value());
		} else if (first instanceof CssToken.Uri uri) {
			return new TargetRef(TargetCounterValue.REF, uri.uri());
		} else if (first instanceof CssToken.Func attr && attr.is("attr")) {
			final TokenStream attrParams = attr.argStream();
			final String ref = attrParams.ident();
			// attr(href url): the css-values-5 type that the GCPM examples and other formatters use (2026-10-08). The
			// attribute is read as a reference either way.
			if (ref != null && attrParams.hasNext() && !attrParams.eat("url")) {
				attrParams.eat("string");
			}
			if (ref == null || attrParams.hasNext()) {
				throw new PropertyException("IDが必要です");
			}
			return new TargetRef(TargetCounterValue.ATTR, ref);
		} else {
			throw new PropertyException("IDが必要です");
		}
	}

	/**
	 * The number may be laid out as a field written later (TargetCounterSlotImage): an output that cannot write
	 * into a finished page (images, page-split SVG) records its pages from here on.
	 *
	 * <p>
	 * 2026-12-24: the field alone was too late a sign when it is made as a page is drawn, in a page-margin box or a
	 * running element; that page had begun unrecorded. The grammar is also parsed without a user agent
	 * (LeaderParserTest).
	 * </p>
	 */
	private static void noteTargetCounter(final UserAgent ua) {
		if (ua != null) {
			ua.getUAContext().noteTargetCounterSlot();
		}
	}

	private static TargetCounterValue parsePageRef(TokenStream params, UserAgent ua) throws PropertyException {
		final TargetRef target = parseTargetRef(params);
		if (!params.eatComma()) {
			throw new PropertyException("カンマが必要です");
		}
		final String counter = identOrString(params);
		if (counter == null) {
			throw new PropertyException("カウンタ名が必要です");
		}
		short numberStyleType = ListStyleTypeValue.DECIMAL;
		String separator = null;
		if (params.hasNext()) {
			if (!params.eatComma()) {
				throw new PropertyException("カンマが必要です");
			}
			final String typeStr = params.ident();
			if (typeStr == null) {
				throw new PropertyException("数字タイプが必要です");
			}
			numberStyleType = CounterStyles.styleCode(ua, typeStr);
			if (params.hasNext()) {
				if (!params.eatComma()) {
					throw new PropertyException("カンマが必要です");
				}
				separator = params.string();
				if (separator == null) {
					throw new PropertyException("区切り文字が必要です");
				}
			}
		}
		return new TargetCounterValue(target.type(), target.ref(), counter, numberStyleType, separator);
	}

	/** {@code target-counter(target, counter-name, counter-style?)} */
	private static TargetCounterValue parseTargetCounter(TokenStream params, UserAgent ua) throws PropertyException {
		final TargetRef target = parseTargetRef(params);
		if (!params.eatComma()) {
			throw new PropertyException("カンマが必要です");
		}
		final String counter = params.ident();
		if (counter == null) {
			throw new PropertyException("カウンタ名が必要です");
		}
		short numberStyleType = ListStyleTypeValue.DECIMAL;
		if (params.hasNext()) {
			if (!params.eatComma()) {
				throw new PropertyException("カンマが必要です");
			}
			final String typeStr = params.ident();
			if (typeStr == null) {
				throw new PropertyException("数字タイプが必要です");
			}
			numberStyleType = CounterStyles.styleCode(ua, typeStr);
		}
		return new TargetCounterValue(target.type(), target.ref(), counter, numberStyleType, null);
	}

	/** {@code target-counters(target, counter-name, separator, counter-style?)} */
	private static TargetCounterValue parseTargetCounters(TokenStream params, UserAgent ua) throws PropertyException {
		final TargetRef target = parseTargetRef(params);
		if (!params.eatComma()) {
			throw new PropertyException("カンマが必要です");
		}
		final String counter = params.ident();
		if (counter == null) {
			throw new PropertyException("カウンタ名が必要です");
		}
		if (!params.eatComma()) {
			throw new PropertyException("カンマが必要です");
		}
		final String separator = params.string();
		if (separator == null) {
			throw new PropertyException("区切り文字が必要です");
		}
		short numberStyleType = ListStyleTypeValue.DECIMAL;
		if (params.hasNext()) {
			if (!params.eatComma()) {
				throw new PropertyException("カンマが必要です");
			}
			final String typeStr = params.ident();
			if (typeStr == null) {
				throw new PropertyException("数字タイプが必要です");
			}
			numberStyleType = CounterStyles.styleCode(ua, typeStr);
		}
		return new TargetCounterValue(target.type(), target.ref(), counter, numberStyleType, separator);
	}

	/**
	 * {@code target-text(target, target-property?)}. In v1, {@code target-property}
	 * supports only the default {@code content} (the specified
	 * {@code before}/{@code after}/{@code first-letter} are unsupported;
	 * see CSS-SUPPORT.md).
	 */
	private static TargetTextValue parseTargetText(TokenStream params) throws PropertyException {
		final TargetRef target = parseTargetRef(params);
		if (params.hasNext()) {
			if (!params.eatComma()) {
				throw new PropertyException("カンマが必要です");
			}
			final String targetProperty = params.ident();
			if (!"content".equals(targetProperty)) {
				throw new PropertyException("target-textはcontentのみ対応です");
			}
		}
		return new TargetTextValue(target.type(), target.ref(), TargetTextValue.CONTENT);
	}

	private static String identOrString(TokenStream params) {
		final CssToken token = params.next();
		if (token instanceof CssToken.Ident ident) {
			return ident.name();
		}
		if (token instanceof CssToken.Str str) {
			return str.value();
		}
		return null;
	}
}
