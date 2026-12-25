package net.zamasoft.foliojet.layout.segment;

import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.AutoPosition;
import net.zamasoft.foliojet.layout.box.params.Fiducial;
import net.zamasoft.foliojet.layout.box.params.Insets;

/**
 * A template that freezes the contents of {@link AbsolutePos}
 * (absolute-positioning parameters used by {@link ReplacedRecipe
 * .Absolute}) and materializes an independent, fresh {@code AbsolutePos} on each call
 * (introduced 2026-07-22 for replaced-element support).
 *
 * <p>
 * {@code AbsolutePos} directly implements {@code Pos}
 * (does not extend {@code AbstractStaticPos} and has no {@code offset} ).
 * Its only fields are {@code location} ({@code Insets}, effectively immutable with only final fields),
 * {@code autoPosition} /{@code fiducial} (enums), {@code inlineContainingBlock}, {@code fixedInContext} and
 * {@code alignX}/{@code alignY}. It is also used by
 * {@link BoxRecipe.Absolute}: a field it drops is lost in replays (2026-12-07: inlineContainingBlock was not
 * copied, so an icon of `right: 0` in a relatively positioned link of a flex item went to the enclosing block's
 * right edge).
 * Unlike the {@code FlowPos} family, it has no shared ancestor {@code *Fields} helper,
 * so it is self-contained (replaced with an immutable record later on 2026-07-22).
 * </p>
 */
public record AbsolutePosTemplate(Insets location, AutoPosition autoPosition, Fiducial fiducial,
		boolean inlineContainingBlock, boolean fixedInContext, double alignX, double alignY) {
	public static AbsolutePosTemplate freeze(final AbsolutePos source) {
		return new AbsolutePosTemplate(source.location, source.autoPosition, source.fiducial,
				source.inlineContainingBlock, source.fixedInContext, source.alignX, source.alignY);
	}

	/** Returns a fresh {@code AbsolutePos} on each call (multiple calls do not affect one another). */
	public AbsolutePos materialize() {
		final AbsolutePos pos = new AbsolutePos();
		pos.location = this.location;
		pos.autoPosition = this.autoPosition;
		pos.fiducial = this.fiducial;
		pos.inlineContainingBlock = this.inlineContainingBlock;
		pos.fixedInContext = this.fixedInContext;
		pos.alignX = this.alignX;
		pos.alignY = this.alignY;
		return pos;
	}
}
