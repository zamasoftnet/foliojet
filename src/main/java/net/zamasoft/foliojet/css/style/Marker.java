package net.zamasoft.foliojet.css.style;

import net.zamasoft.foliojet.layout.box.impl.InlineBlockBox;
import net.zamasoft.foliojet.layout.box.impl.InlineReplacedBox;

/**
 * Marker output information.
 *
 * @author MIYABE Tatsuhiko
 */
class Marker {
	InlineBlockBox box = null;
	char[] text = null;
	InlineReplacedBox imageBox = null;
	/**
	 * Whether the list item owning an outside marker is in vertical writing (2026-10-08). The marker is settled before
	 * a child whose writing mode is orthogonal to it ({@code StyleEventMachine.settleMarkerBeforeTable}).
	 */
	boolean ownerVertical = false;
	/**
	 * The style of the list item owning an outside marker (2026-12-10): the marker comes out with the first line,
	 * which may be in a block inside the list item ({@code StyleEventMachine.marker}).
	 */
	net.zamasoft.foliojet.css.CSSStyle ownerStyle = null;
	/** Where the marker text goes when the list item's string-set takes content() (2026-10-23). */
	net.zamasoft.foliojet.ua.PendingStringSet.Capture capture = null;
}
