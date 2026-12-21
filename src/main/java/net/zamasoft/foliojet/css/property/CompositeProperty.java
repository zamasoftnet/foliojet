package net.zamasoft.foliojet.css.property;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.value.Value;

/**
 * A combination of multiple properties.
 *
 * <p>
 * Used to implement shorthand properties.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public class CompositeProperty implements Property {
	private final String name;
	private final URI uri;
	private final boolean important;
	private final Entry[] entries;

	public static class Entry {
		private final PrimitivePropertyInfo info;
		private final Value value;

		public Entry(PrimitivePropertyInfo info, Value value) {
			this.info = info;
			this.value = value;
		}

		public PrimitivePropertyInfo getPrimitivePropertyInfo() {
			return this.info;
		}

		public Value getValue() {
			return this.value;
		}

		// Preserve overflow modifiers at cascade time without changing the alignment keyword in rv3/c4a (2026-12-20).
		protected Value appliedValue() {
			return this.value;
		}

		public String toString() {
			return this.info + "=" + this.value;
		}
	}

	protected CompositeProperty(String name, Entry[] entries, URI uri, boolean important) {
		this.name = name;
		this.entries = entries;
		this.uri = uri;
		this.important = important;
	}

	public String getName() {
		return this.name;
	}

	/** Expanded primitive properties and values (for testing and inspection, 2026-08-29). */
	public Entry[] getEntries() {
		return this.entries.clone();
	}

	public URI getURI() {
		return this.uri;
	}

	public boolean isImportant() {
		return this.important;
	}

	/**
	 * Applies the property.
	 */
	@Override
	public boolean mayApply(final PrimitivePropertyInfo info) {
		for (final Entry entry : this.entries) {
			if (entry.info == info) {
				return true;
			}
		}
		return false;
	}

	public void applyProperty(CSSStyle style) {
		for (int i = 0; i < this.entries.length; ++i) {
			Entry entry = this.entries[i];
			PrimitivePropertyInfo info = entry.getPrimitivePropertyInfo();
			style.set(info.getEffectiveInfo(style), entry.appliedValue(),
					this.important ? CSSStyle.MODE_IMPORTANT : CSSStyle.MODE_NORMAL);
		}
	}

	public String toString() {
		StringBuilder buff = new StringBuilder(this.name + ":");
		for (int i = 0; i < this.entries.length; ++i) {
			Entry entry = this.entries[i];
			buff.append(' ');
			buff.append(entry.getValue());
		}
		buff.append((this.important ? " !" : "") + " [uri=" + this.uri + "]");
		return buff.toString();
	}
}