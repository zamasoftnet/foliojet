package net.zamasoft.foliojet.layout.box.params;

/**
 * Positioning parameters.
 * 
 * @author MIYABE Tatsuhiko
 * @version $Id: AbstractStaticPos.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public abstract class AbstractStaticPos implements Pos {
	/**
	 * Relative positioning settings.
	 */
	public Offset offset = null;

	/**
	 * Physical percentage bases captured from the containing block at layout time. Null until captured;
	 * an indefinite page axis is stored as zero. Immutable and shared by continuation fragments.
	 */
	public Dimension relativeOffsetBase = null;

	/** True only for a neutral item wrapper whose immediate child uses these same bases. */
	public boolean relativeOffsetWrapper = false;

	public String toString() {
		return super.toString() + "[offset=" + this.offset + "]";
	}
}
