package net.zamasoft.foliojet.css.style;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;

import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.impl.FlexBox;
import net.zamasoft.foliojet.layout.box.impl.TableBox;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.builder.impl.FlexBuilderLifecycle;

/**
 * Puts the items of a flex container that is laid out as it streams ({@link FlexBuilderLifecycle#eligible}: a column
 * whose height its items make) in the order of their {@code order} (2026-12-25, measured rounds 121 to 123 of COPPER 4:
 * the cards of spoke.com, a download section of tampermonkey.net). The retained containers sort their items themselves;
 * here an item goes to the layout as soon as it is read, so the items of a positive {@code order} are held back and
 * follow the others at the end of the container.
 *
 * <p>
 * An item of a negative {@code order} has to come before items that have already gone to the layout. When the document
 * has such a declaration ({@code wholeColumns}), all the items of a column are held to its end. What is held is
 * limited to {@link #LIMIT}: beyond it a column of the whole page streams on, first its items of positive {@code order}
 * still held, then without any order.
 * </p>
 */
final class ColumnItemOrder {
	/** The most to hold (bytes, estimated). */
	static final long LIMIT = 2L << 20;

	/** The estimated size of a held box. */
	private static final int BOX = 256;

	/** The calls of an item (or of text directly in the container) held back. */
	private static final class Item {
		final int order;
		final List<Runnable> calls = new ArrayList<>();
		long size;

		Item(final int order) {
			this.order = order;
		}
	}

	private static final class Column {
		/** The number of open boxes in the container, itself included. */
		final int depth;
		final List<Item> held = new ArrayList<>();
		long size;
		/** The lowest order that is held. */
		int from;

		Column(final int depth, final int from) {
			this.depth = depth;
			this.from = from;
		}
	}

	private static final int NONE = Integer.MAX_VALUE;

	private final BooleanSupplier wholeColumns;

	private final Deque<Column> columns = new ArrayDeque<>();

	/** The number of open boxes that have gone to the layout. */
	private int depth;

	/** The item being held and the number of its open boxes; null when calls go to the layout. */
	private Item item;
	private int itemDepth;

	ColumnItemOrder(final BooleanSupplier wholeColumns) {
		this.wholeColumns = wholeColumns;
	}

	private static int order(final IBox box) {
		// The position of a table is that of the block around it
		final IBox item = box instanceof TableBox table ? table.getBlockBox() : box;
		return item.getPos() instanceof FlowPos pos ? Math.min(pos.flexItem.order(), NONE - 1) : 0;
	}

	/** Whether a call directly in a container is held as an item of its own. */
	private boolean begins(final int order) {
		final Column column = this.columns.peek();
		if (column == null || column.depth != this.depth || order < column.from) {
			return false;
		}
		this.item = new Item(order);
		this.itemDepth = 0;
		return true;
	}

	private void hold(final Runnable call, final long size) {
		this.item.calls.add(call);
		this.item.size += size;
		final Column column = this.columns.peek();
		column.size += size;
		if (this.itemDepth == 0) {
			column.held.add(this.item);
			this.item = null;
		}
		if (column.size > LIMIT) {
			this.overflow(column);
		}
	}

	/** Lets items go: those of no positive order first, then all of them. */
	private void overflow(final Column column) {
		do {
			column.from = column.from <= 0 ? 1 : NONE;
			release(column, column.from);
			final Item open = this.item;
			if (open != null && open.order < column.from) {
				// The item being read: the rest of it follows directly
				this.item = null;
				column.size -= open.size;
				run(column, List.of(open));
			}
		} while (column.size > LIMIT && column.from != NONE);
	}

	/** Sends the held items with an order below {@code to} to the layout, in order. */
	private static void release(final Column column, final int to) {
		final List<Item> going = new ArrayList<>();
		for (final Item item : column.held) {
			if (item.order < to) {
				going.add(item);
				column.size -= item.size;
			}
		}
		column.held.removeAll(going);
		going.sort(Comparator.comparingInt(item -> item.order));
		run(column, going);
	}

	private static void run(final Column column, final List<Item> items) {
		final int from = column.from;
		column.from = NONE;
		for (final Item item : items) {
			item.calls.forEach(Runnable::run);
		}
		column.from = from;
	}

	/** @return whether the start of a box is held; {@code call} starts it later */
	boolean holdsStart(final IBox box, final Runnable call) {
		if (this.item != null || this.begins(order(box))) {
			++this.itemDepth;
			this.hold(call, BOX);
			return true;
		}
		++this.depth;
		if (box instanceof FlexBox flex && !FlexBuilderLifecycle.eligible(flex)) {
			this.columns.push(new Column(this.depth, this.wholeColumns.getAsBoolean() ? Integer.MIN_VALUE : 1));
		}
		return false;
	}

	/** @return whether the end of a box is held. The items held of a container go to the layout before its end. */
	boolean holdsEnd(final Runnable call) {
		if (this.item != null) {
			--this.itemDepth;
			this.hold(call, 0);
			return true;
		}
		final Column column = this.columns.peek();
		if (column != null && column.depth == this.depth) {
			release(column, NONE);
			this.columns.pop();
		}
		--this.depth;
		return false;
	}

	/** @return whether anything else (text, a replaced element or a mark) is held; {@code box} is its box or null */
	boolean holds(final IBox box, final Runnable call, final long size) {
		if (this.item == null && !this.begins(box == null ? 0 : order(box))) {
			return false;
		}
		this.hold(call, size + (box == null ? 0 : BOX));
		return true;
	}

	/** Whether a call made now would be held, for text, whose buffer must be copied then. */
	boolean isHolding() {
		if (this.item != null) {
			return true;
		}
		final Column column = this.columns.peek();
		return column != null && column.depth == this.depth && column.from <= 0;
	}
}
