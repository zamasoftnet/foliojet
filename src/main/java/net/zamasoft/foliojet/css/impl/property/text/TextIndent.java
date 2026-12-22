package net.zamasoft.foliojet.css.impl.property.text;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.Length;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;

/**
 * @author MIYABE Tatsuhiko
 */
public class TextIndent extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new TextIndent();

	public static Length get(CSSStyle style) {
		return net.zamasoft.foliojet.css.util.BoxValueUtils.toLength(style.get(INFO));
	}

	public TextIndent() {
		super("text-indent");
	}

	public Value getDefault(CSSStyle style) {
		return AbsoluteLengthValue.ZERO;
	}

	public boolean isInherited() {
		return true;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return ValueUtils.emExToAbsoluteLength(value, style);
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		// Preserve the length approximation for the optional CSS Text modifiers.
		if (tokens.eat("hanging")) {
			tokens.eat("each-line");
		} else if (tokens.eat("each-line")) {
			tokens.eat("hanging");
		}
		// A math function, as for margins (2026-12-07, round 18: hydroottawa.com hides the names of its social links
		// with text-indent: calc(var(--spacing) * -2499.75); dropped, the names were drawn over the icons)
		final Value calc = net.zamasoft.foliojet.css.util.CalcValueUtils.toCalc(ua, lu);
		if (calc != null) {
			if (net.zamasoft.foliojet.css.util.CalcValueUtils.isLengthPercentage(calc)) {
				return calc;
			}
			throw new PropertyException();
		}
		Value value = ValueUtils.toLength(ua, lu);
		if (value == null) {
			value = ValueUtils.toPercentage(lu);
		}
		if (value != null) {
			return value;
		}
		throw new PropertyException();
	}

}