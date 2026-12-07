package net.zamasoft.foliojet.css.value;

/**
 * @author MIYABE Tatsuhiko
 */
public enum DisplayValue implements Value {
	NONE_VALUE(DisplayValue.NONE),

	BLOCK_VALUE(DisplayValue.BLOCK),

	INLINE_VALUE(DisplayValue.INLINE),

	INLINE_BLOCK_VALUE(DisplayValue.INLINE_BLOCK),

	LIST_ITEM_VALUE(DisplayValue.LIST_ITEM),

	TABLE_VALUE(DisplayValue.TABLE),

	INLINE_TABLE_VALUE(DisplayValue.INLINE_TABLE),

	TABLE_ROW_GROUP_VALUE(DisplayValue.TABLE_ROW_GROUP),

	TABLE_COLUMN_VALUE(DisplayValue.TABLE_COLUMN),

	TABLE_COLUMN_GROUP_VALUE(DisplayValue.TABLE_COLUMN_GROUP),

	TABLE_HEADER_GROUP_VALUE(DisplayValue.TABLE_HEADER_GROUP),

	TABLE_FOOTER_GROUP_VALUE(DisplayValue.TABLE_FOOTER_GROUP),

	TABLE_ROW_VALUE(DisplayValue.TABLE_ROW),

	TABLE_CELL_VALUE(DisplayValue.TABLE_CELL),

	TABLE_CAPTION_VALUE(DisplayValue.TABLE_CAPTION),

	GRID_VALUE(DisplayValue.GRID),

	FLEX_VALUE(DisplayValue.FLEX),

	CONTENTS_VALUE(DisplayValue.CONTENTS),

	/**
	 * {@code display: flow-root} (css-display-3, 2026-08-29). The box type is the same as
	 * block; only the creation of an independent BFC differs. It shares the BLOCK type code,
	 * and {@code BlockParams.flowRoot} carries whether it establishes a BFC.
	 */
	FLOW_ROOT_VALUE(DisplayValue.BLOCK),

	/**
	 * {@code display: inline-flex} (2026-12-07). Laid out as a block-level flex container (the approximation in
	 * {@code Display}): it shares the FLEX type code, and its auto inline size in the flow is fit-content
	 * ({@code CSSJAutoWidth.fitContent}), as an inline-level box's is, not the line's.
	 */
	INLINE_FLEX_VALUE(DisplayValue.FLEX);
	public static final byte NONE = 0;

	public static final byte BLOCK = 1;

	public static final byte INLINE = 2;

	public static final byte INLINE_BLOCK = 3;

	public static final byte LIST_ITEM = 4;

	// 5 is unused: formerly RUN_IN (removed in 4).

	public static final byte TABLE = 6;

	public static final byte INLINE_TABLE = 7;

	public static final byte TABLE_ROW_GROUP = 8;

	public static final byte TABLE_COLUMN = 9;

	public static final byte TABLE_COLUMN_GROUP = 10;

	public static final byte TABLE_HEADER_GROUP = 11;

	public static final byte TABLE_FOOTER_GROUP = 12;

	public static final byte TABLE_ROW = 13;

	public static final byte TABLE_CELL = 14;

	public static final byte TABLE_CAPTION = 15;

	/** CSS Grid (2026-07-31; rows split across pages since 2026-08-10). */
	public static final byte GRID = 16;

	public static final byte FLEX = 17;

	/**
	 * CSS Display 3 §2.5. Does not create a box for the element itself; its children flow
	 * directly into the parent box (2026-08-07; widely used for layout wrappers on modern sites such as MDN).
	 */
	public static final byte CONTENTS = 18;

	/** Whether the display is a row group: table-row-group, table-header-group or table-footer-group. */
	public static boolean isRowGroup(final int display) {
		return display == TABLE_ROW_GROUP || display == TABLE_HEADER_GROUP || display == TABLE_FOOTER_GROUP;
	}

	/** Whether the display makes a table box: table or inline-table. */
	public static boolean isTable(final int display) {
		return display == TABLE || display == INLINE_TABLE;
	}

	/**
	 * Whether the display is a tabular container (CSS 2.1 §17.2.1): a table, a row group or a row, whose other
	 * children get an anonymous cell and whose captions stay captions.
	 */
	public static boolean isTabularContainer(final int display) {
		return isTable(display) || isRowGroup(display) || display == TABLE_ROW;
	}

	private final byte display;

	private DisplayValue(byte display) {
		this.display = display;
	}

	public byte getDisplay() {
		return this.display;
	}

	public String toString() {
		switch (this.display) {
		case NONE:
			return "none";
		case BLOCK:
			return "block";
		case INLINE:
			return "inline";
		case INLINE_BLOCK:
			return "inline-block";
		case LIST_ITEM:
			return "list-item";
		case TABLE:
			return "table";
		case INLINE_TABLE:
			return "inline-table";
		case TABLE_ROW_GROUP:
			return "table-row-group";
		case TABLE_COLUMN:
			return "table-column";
		case TABLE_COLUMN_GROUP:
			return "table-column-group";
		case TABLE_HEADER_GROUP:
			return "table-header-group";
		case TABLE_FOOTER_GROUP:
			return "table-footer-group";
		case TABLE_ROW:
			return "table-row";
		case TABLE_CELL:
			return "table-cell";
		case TABLE_CAPTION:
			return "table-caption";

		case GRID:
			return "grid";
		case FLEX:
			return "flex";
		case CONTENTS:
			return "contents";
		default:
			throw new IllegalStateException();
		}
	}
}