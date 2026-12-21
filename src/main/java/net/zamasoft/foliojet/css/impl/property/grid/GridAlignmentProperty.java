package net.zamasoft.foliojet.css.impl.property.grid;

import java.net.URI;
import java.util.List;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.CompositeProperty.Entry;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.BoxAlignmentValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * Box Alignment properties (2026-07-31). Subset:
 * <ul>
 * <li>justify-items / align-items: normal | start | center | end | stretch (default normal)</li>
 * <li>justify-self / align-self: auto + the above (default auto)</li>
 * <li>justify-content / align-content: normal | start | center | end | stretch (default normal)</li>
 * </ul>
 * 2026-08-29 (about 300 occurrences on 22 of 50 real sites were rejected): maps baseline variants
 * ({@code baseline}/{@code first baseline}/{@code last baseline}) to {@code flex-start},
 * {@code self-start}/{@code self-end} to {@code start}/{@code end},
 * and keeps physical sides for justify-content until the writing direction is known.
 * Preserve safe item alignment for the overflowing inline flex row in rv3/c4a (2026-12-20).
 *
 * @author MIYABE Tatsuhiko
 */
public class GridAlignmentProperty extends AbstractPrimitivePropertyInfo {

	private static final List<BoxAlignmentValue> ITEMS_VALUES = List.of(BoxAlignmentValue.NORMAL,
			BoxAlignmentValue.START, BoxAlignmentValue.CENTER, BoxAlignmentValue.END, BoxAlignmentValue.STRETCH,
			BoxAlignmentValue.FLEX_START, BoxAlignmentValue.FLEX_END);

	private static final List<BoxAlignmentValue> SELF_VALUES = List.of(BoxAlignmentValue.AUTO,
			BoxAlignmentValue.NORMAL, BoxAlignmentValue.START, BoxAlignmentValue.CENTER, BoxAlignmentValue.END,
			BoxAlignmentValue.STRETCH, BoxAlignmentValue.FLEX_START, BoxAlignmentValue.FLEX_END);

	/** Content properties (justify-content/align-content) also accept space-*. */
	private static final List<BoxAlignmentValue> CONTENT_VALUES = List.of(BoxAlignmentValue.NORMAL,
			BoxAlignmentValue.START, BoxAlignmentValue.CENTER, BoxAlignmentValue.END, BoxAlignmentValue.STRETCH,
			BoxAlignmentValue.FLEX_START, BoxAlignmentValue.FLEX_END, BoxAlignmentValue.SPACE_BETWEEN,
			BoxAlignmentValue.SPACE_AROUND, BoxAlignmentValue.SPACE_EVENLY);

	public static final GridAlignmentProperty JUSTIFY_ITEMS = new GridAlignmentProperty("justify-items",
			ITEMS_VALUES, BoxAlignmentValue.NORMAL);

	public static final GridAlignmentProperty ALIGN_ITEMS = new GridAlignmentProperty("align-items", ITEMS_VALUES,
			BoxAlignmentValue.NORMAL);

	public static final GridAlignmentProperty JUSTIFY_SELF = new GridAlignmentProperty("justify-self", SELF_VALUES,
			BoxAlignmentValue.AUTO);

	public static final GridAlignmentProperty ALIGN_SELF = new GridAlignmentProperty("align-self", SELF_VALUES,
			BoxAlignmentValue.AUTO);

	public static final GridAlignmentProperty JUSTIFY_CONTENT = new GridAlignmentProperty("justify-content",
			CONTENT_VALUES, BoxAlignmentValue.NORMAL);

	public static final GridAlignmentProperty ALIGN_CONTENT = new GridAlignmentProperty("align-content",
			CONTENT_VALUES, BoxAlignmentValue.NORMAL);

	public static BoxAlignmentValue get(CSSStyle style, PrimitivePropertyInfo info) {
		return (BoxAlignmentValue) style.get(info);
	}

	private final List<BoxAlignmentValue> accepted;

	private final BoxAlignmentValue defaultValue;

	protected GridAlignmentProperty(final String name, final List<BoxAlignmentValue> accepted,
			final BoxAlignmentValue defaultValue) {
		super(name);
		this.accepted = accepted;
		this.defaultValue = defaultValue;
	}

	public Value getDefault(CSSStyle style) {
		return this.defaultValue;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return value;
	}

	@Override
	protected Entry parseEntry(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final BoxAlignmentValue alignment = this.parseAlignment(tokens);
		final BoxAlignmentValue keyword = keyword(alignment);
		if (keyword == alignment) {
			return new Entry(this, keyword);
		}
		return new Entry(this, keyword) {
			@Override
			protected Value appliedValue() {
				return alignment;
			}
		};
	}

	private static BoxAlignmentValue keyword(BoxAlignmentValue alignment) {
		return switch (alignment) {
		case SAFE_START, LEFT, SAFE_LEFT -> BoxAlignmentValue.START;
		case RIGHT, SAFE_RIGHT -> BoxAlignmentValue.END;
		case SAFE_CENTER -> BoxAlignmentValue.CENTER;
		case SAFE_END -> BoxAlignmentValue.END;
		case SAFE_FLEX_START -> BoxAlignmentValue.FLEX_START;
		case SAFE_FLEX_END -> BoxAlignmentValue.FLEX_END;
		default -> alignment;
		};
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		return keyword(this.parseAlignment(tokens));
	}

	private BoxAlignmentValue parseAlignment(TokenStream tokens) throws PropertyException {
		final BoxAlignmentValue value = this.eatValue(tokens);
		if (value == null || tokens.hasNext()) {
			throw new PropertyException();
		}
		return value;
	}

	/**
	 * Consumes and returns an accepted keyword at the start of the stream
	 * (for place-* shorthands, 2026-08-09). Returns null if absent.
	 */
	public BoxAlignmentValue eatValue(final TokenStream tokens) {
		final int mark = tokens.position();
		final boolean safe = tokens.eat("safe");
		final boolean overflow = safe || tokens.eat("unsafe");
		final boolean content = this == ALIGN_CONTENT || this == JUSTIFY_CONTENT;
		for (final BoxAlignmentValue value : this.accepted) {
			if (tokens.eat(value.toString())) {
				if (safe && (this == ALIGN_ITEMS || this == ALIGN_SELF || content)) {
					return switch (value) {
					case CENTER -> BoxAlignmentValue.SAFE_CENTER;
					case END -> BoxAlignmentValue.SAFE_END;
					// Reversing a flex axis can turn flex-start into end.
					case FLEX_START -> content ? BoxAlignmentValue.SAFE_FLEX_START : value;
					case FLEX_END -> BoxAlignmentValue.SAFE_FLEX_END;
					default -> value;
					};
				}
				return value;
			}
		}
		// <baseline-position>: [first|last]? baseline → flex-start approximation.
		if (!overflow) {
			final boolean firstLast = tokens.eat("first") || tokens.eat("last");
			if (tokens.eat("baseline")) {
				return BoxAlignmentValue.FLEX_START;
			}
			if (firstLast) {
				tokens.rewind(mark);
				return null;
			}
		}
		if (tokens.eat("self-start")) {
			return safe ? BoxAlignmentValue.SAFE_START : BoxAlignmentValue.START;
		}
		if (tokens.eat("self-end")) {
			return safe ? BoxAlignmentValue.SAFE_END : BoxAlignmentValue.END;
		}
		if (this.getName().startsWith("justify-")) {
			if (tokens.eat("left")) {
				return this != JUSTIFY_CONTENT ? BoxAlignmentValue.START
						: safe ? BoxAlignmentValue.SAFE_LEFT : BoxAlignmentValue.LEFT;
			}
			if (tokens.eat("right")) {
				return this != JUSTIFY_CONTENT ? BoxAlignmentValue.END
						: safe ? BoxAlignmentValue.SAFE_RIGHT : BoxAlignmentValue.RIGHT;
			}
		}
		tokens.rewind(mark);
		return null;
	}
}
