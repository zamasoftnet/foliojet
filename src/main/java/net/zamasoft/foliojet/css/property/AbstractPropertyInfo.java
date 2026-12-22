package net.zamasoft.foliojet.css.property;

import net.zamasoft.foliojet.css.token.TokenStream;

/**
 * @author MIYABE Tatsuhiko
 */
public abstract class AbstractPropertyInfo implements PropertyInfo {
	private final String name;

	protected AbstractPropertyInfo(String name) {
		this.name = name;
	}

	public String getName() {
		return this.name;
	}

	protected static void requireEnd(TokenStream tokens) throws PropertyException {
		// 2026-12-22, measured round 113 of COPPER 4: on jbl.com.ar, accepting just the 44 in
		// line-height:44/36 produced 1760px lines. Reject the whole declaration so the earlier value wins.
		if (tokens.hasNext()) {
			throw new PropertyException();
		}
	}

	public String toString() {
		return this.name;
	}
}
