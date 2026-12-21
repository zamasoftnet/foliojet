package net.zamasoft.foliojet.layout.draw;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import net.zamasoft.foliojet.css.value.css3.FilterValue;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.util.AbstractDelegatingGC;
import net.zamasoft.foliojet.layout.util.DelegatingGC;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.image.GroupImageGC;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.paint.BlendMode;

/**
 * Tracks filters, blend modes and opacity applied by enclosing element layers (2026-12-20).
 */
public final class FilterScope extends AbstractDelegatingGC implements GroupImageGC {
	private final GroupImageGC group;
	private final Grouped grouped;

	/** Effects already handled by enclosing layers, shared by text planning and painting (2026-12-20). */
	record Grouped(Set<FilterValue> filters, Params blendOwner, float opacity) {
		static final Grouped NONE = new Grouped(Collections.emptySet(), null, 1f);

		Grouped enter(final FilterValue filter, final Params owner) {
			Set<FilterValue> enclosing = this.filters;
			if (!filter.isNone()) {
				enclosing = Collections.newSetFromMap(new IdentityHashMap<>());
				enclosing.addAll(this.filters);
				enclosing.add(filter);
			}
			if (owner == null) {
				return new Grouped(enclosing, this.blendOwner, this.opacity);
			}
			// A hidden box can have visible descendants, so its visibility must not zero the layer (2026-12-20).
			return new Grouped(enclosing, owner, owner.opacity == 0 ? this.opacity : owner.opacity);
		}

		BlendMode remainingBlend(final BlendMode mode) {
			return this.blendOwner != null && mode == this.blendOwner.blendMode ? BlendMode.NORMAL : mode;
		}

		// Opacity.get has already multiplied in all ancestors (2026-12-20).
		float remainingOpacity(final float cumulative) {
			return this.opacity > 0 ? Math.min(1f, cumulative / this.opacity) : 0;
		}
	}

	public FilterScope(final GroupImageGC group, final FilterScope outer, final FilterValue filter) {
		this(group, (outer == null ? Grouped.NONE : outer.grouped).enter(filter, null));
	}

	FilterScope(final GroupImageGC group, final Grouped grouped) {
		super(group);
		this.group = group;
		this.grouped = grouped;
	}

	static Grouped grouped(GC gc) {
		while (gc != null) {
			if (gc instanceof FilterScope scope) {
				return scope.grouped;
			}
			gc = gc instanceof DelegatingGC d ? d.delegate() : null;
		}
		return Grouped.NONE;
	}

	public static FilterValue effective(final GC gc, final FilterValue filter) {
		return filter.excluding(grouped(gc).filters);
	}

	@Override
	public Image finish() throws GraphicsException {
		return this.group.finish();
	}
}
