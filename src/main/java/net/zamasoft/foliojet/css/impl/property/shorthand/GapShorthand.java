package net.zamasoft.foliojet.css.impl.property.shorthand;

import java.net.URI;

import net.zamasoft.foliojet.css.impl.property.column.ColumnGap;
import net.zamasoft.foliojet.css.impl.property.grid.RowGap;
import net.zamasoft.foliojet.css.property.AbstractShorthandPropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.property.ShorthandPropertyInfo;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.util.GapValueUtils;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * {@code gap} shorthand (Grid G0).
 * {@code <row-gap> [<column-gap>]}; one value applies to both.
 * Only fixed lengths and {@code normal}.
 *
 * @author MIYABE Tatsuhiko
 */
public class GapShorthand extends AbstractShorthandPropertyInfo {
	public static final ShorthandPropertyInfo INFO = new GapShorthand();

	protected GapShorthand() {
		super("gap");
	}

	public void parseValues(TokenStream tokens, UserAgent ua, URI uri, Primitives primitives)
			throws PropertyException {
		final KeywordValue global = tokens.globalKeyword();
		if (global != null) {
			primitives.set(RowGap.INFO, global);
			primitives.set(ColumnGap.INFO, global);
			return;
		}
		final Value row = GapValueUtils.parse(ua, tokens);
		Value column = row;
		if (tokens.hasNext()) {
			column = GapValueUtils.parse(ua, tokens);
		}
		if (tokens.hasNext()) {
			throw new PropertyException();
		}
		primitives.set(RowGap.INFO, row);
		primitives.set(ColumnGap.INFO, column);
	}
}
