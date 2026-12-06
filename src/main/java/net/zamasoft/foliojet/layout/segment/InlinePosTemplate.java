package net.zamasoft.foliojet.layout.segment;

import net.zamasoft.foliojet.layout.box.content.VerticalAlignPolicy;
import net.zamasoft.foliojet.layout.box.params.InlinePos;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.Offset;

/**
 * A template that freezes the contents of {@link InlinePos}
 * (positioning parameters used by {@link BoxKind#INLINE} )
 * and materializes an independent, fresh {@code InlinePos} on each call
 * (introduced 2026-07-22).
 *
 * <p>
 * Retains {@code offset} (from ancestor {@code AbstractStaticPos} , a confirmed immutable value class)
 * and {@code lineHeight} (primitive) unchanged. The captured {@code relativeOffsetBase} is also immutable;
 * a null base remains unresolved until layout in the destination containing block.
 * {@code verticalAlign} ({@code VerticalAlignPolicy}) is a stateless policy object representing behavior
 * (the {@code CSSVerticalAlignPolicy} implementation is used as shared singletons such as `BASELINE_POLICY`).
 * Treats it as a shareable immutable service, like {@code FontManager} , and retains the reference without
 * copying (replaced with an immutable record later on 2026-07-22).
 * </p>
 */
public record InlinePosTemplate(Offset offset, VerticalAlignPolicy verticalAlign, double lineHeight,
		Dimension relativeOffsetBase, boolean relativeOffsetWrapper) {
	public static InlinePosTemplate freeze(final InlinePos source) {
		return new InlinePosTemplate(source.offset, source.verticalAlign, source.lineHeight, source.relativeOffsetBase,
				source.relativeOffsetWrapper);
	}

	/** Returns a fresh {@code InlinePos} on each call (multiple calls do not affect one another). */
	public InlinePos materialize() {
		final InlinePos pos = new InlinePos();
		pos.offset = this.offset;
		pos.relativeOffsetBase = this.relativeOffsetBase;
		pos.relativeOffsetWrapper = this.relativeOffsetWrapper;
		pos.verticalAlign = this.verticalAlign;
		pos.lineHeight = this.lineHeight;
		return pos;
	}
}
