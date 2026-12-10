package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.geom.Dimension2D;

import org.apache.batik.bridge.ExternalResourceSecurity;
import org.apache.batik.bridge.NoLoadExternalResourceSecurity;
import org.apache.batik.bridge.NoLoadScriptSecurity;
import org.apache.batik.bridge.ScriptSecurity;
import org.apache.batik.util.ParsedURL;

import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.svg.SVGUserAgent;

class MyUserAgent extends SVGUserAgent {
	protected final String docURI;
	protected final UserAgent ua;

	public MyUserAgent(String docURI, UserAgent ua, Dimension2D viewport) {
		super(viewport);
		this.docURI = docURI;
		this.ua = ua;
	}

	public void displayError(String message) {
		this.ua.message(MessageCodes.WARN_SVG, this.docURI, message);
	}

	public void displayError(Exception e) {
		this.ua.message(MessageCodes.WARN_SVG, this.docURI, e.getMessage());
	}

	public void displayMessage(String message) {
		this.ua.message(MessageCodes.WARN_SVG, this.docURI, message);
	}

	public float getPixelUnitToMillimeter() {
		return (float) (25.4 / this.ua.getPixelsPerInch());
	}

	public String getLanguages() {
		return this.ua.getDefaultLocale().getLanguage();
	}

	public String getMedia() {
		return "print";
	}

	/**
	 * Extensibility (foreignObject) is not supported: its HTML is not drawn, so a switch takes the next branch, the
	 * fallback text (2026-12-10, real-site round 37, sqlmodel.tiangolo.com: every label of a draw.io diagram was in a
	 * foreignObject with a text fallback, and only the lines were printed). The fallback text gets the foreignObject's
	 * text ({@code SvgCompat.extensibilityAsText}).
	 */
	@Override
	public boolean hasFeature(final String s) {
		return !"http://www.w3.org/TR/SVG11/feature#Extensibility".equals(s) && super.hasFeature(s);
	}

	public String getDefaultFontFamily() {
		return this.ua.getDefaultFontFamily().get(0).getName();
	}

	public ScriptSecurity getScriptSecurity(String scriptType, ParsedURL scriptPURL, ParsedURL docPURL) {
		return new NoLoadScriptSecurity(scriptType);
	}

	/**
	 * Refuses every external resource that Batik would open by itself.
	 *
	 * <p>
	 * The engine's resolver is where access control, the local-access guard and the limits are applied, and
	 * {@link MyParsedURLDefaultProtocolHandler} sends Batik's fetches there (or refuses them, as for {@code jar:}).
	 * A URL whose protocol has some other handler in Batik's registry, such as one a library on the class path
	 * registers as a service, would be opened with {@code java.net.URL} instead, so it is refused here, before
	 * anything is opened. For the rest Batik's own rule stays in force.
	 * </p>
	 */
	public ExternalResourceSecurity getExternalResourceSecurity(ParsedURL resourceURL, ParsedURL docURL) {
		if (resourceURL != null && !MyParsedURLDefaultProtocolHandler.opensThroughEngine(resourceURL)) {
			this.ua.message(MessageCodes.WARN_BLOCKED_RESOURCE, resourceURL.toString());
			return new NoLoadExternalResourceSecurity();
		}
		try {
			return super.getExternalResourceSecurity(resourceURL, docURL);
		} catch (final RuntimeException e) {
			// Batik's rule makes URIs of the decoded paths and fails on a space (2026-11-29)
			return sameOrigin(resourceURL, docURL);
		}
	}

	/**
	 * Batik's rule (the document's own location) where Batik cannot build it (2026-11-29): its
	 * {@code DefaultExternalResourceSecurity} makes URIs of the decoded paths, and an {@code <image>} naming a file with
	 * a space or a character outside ASCII failed the whole SVG. A resource of the document's scheme, host and port may
	 * load (the engine's resolver applies the access control); another may not.
	 */
	static ExternalResourceSecurity sameOrigin(final ParsedURL resourceURL, final ParsedURL docURL) {
		if (resourceURL != null && docURL != null
				&& java.util.Objects.equals(resourceURL.getProtocol(), docURL.getProtocol())
				&& java.util.Objects.equals(resourceURL.getHost(), docURL.getHost())
				&& resourceURL.getPort() == docURL.getPort()) {
			return new org.apache.batik.bridge.RelaxedExternalResourceSecurity(resourceURL, docURL);
		}
		return new NoLoadExternalResourceSecurity();
	}
}
