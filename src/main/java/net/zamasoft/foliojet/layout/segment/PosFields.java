package net.zamasoft.foliojet.layout.segment;

import net.zamasoft.foliojet.layout.box.params.AbstractStaticPos;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.Offset;

/**
 * Freeze/materialize processing for the relative offset and its captured bases in {@code AbstractStaticPos}
 * (introduced 2026-07-22; package-private, composed by {@link BlockLevelPosFields} ).
 *
 * <p>
 * {@code offset} and {@code relativeOffsetBase} need no copies: Offset and Dimension are immutable.
 * Null bases are retained so measurement/recording cannot pin the actual layout to a provisional size.
 * </p>
 */
record PosFields(Offset offset, Dimension relativeOffsetBase, boolean relativeOffsetWrapper) {
	static PosFields freeze(final AbstractStaticPos source) {
		return new PosFields(source.offset, source.relativeOffsetBase, source.relativeOffsetWrapper);
	}

	void materializeInto(final AbstractStaticPos target) {
		target.offset = this.offset;
		target.relativeOffsetBase = this.relativeOffsetBase;
		target.relativeOffsetWrapper = this.relativeOffsetWrapper;
	}
}
