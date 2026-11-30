package net.zamasoft.foliojet.css.impl.lang;

import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.builder.InlineQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineStartQuad;
import net.zamasoft.foliojet.layout.text.InlineParamsStack;
import net.zamasoft.pdfg2d.gc.text.ArabicJoining;
import net.zamasoft.pdfg2d.gc.text.TextControl;
import net.zamasoft.pdfg2d.gc.text.TextShaper;
import net.zamasoft.pdfg2d.gc.text.GlyphHandler;
import net.zamasoft.pdfg2d.font.FontMetricsImpl;
import net.zamasoft.pdfg2d.gc.font.FontMetrics;
import net.zamasoft.pdfg2d.gc.font.FontStyle;
import net.zamasoft.pdfg2d.gc.text.breaking.impl.TextAtomizer;

/**
 * Unitizer that tracks inline boundaries (InlineQuad) to switch line-breaking rules.
 * Drives InlineParamsStack as the first pipeline stage;
 * downstream stages (WordHyphenator, etc.) share and read the same stack.
 */
public class CSSJTextUnitizer extends TextAtomizer implements Cloneable {

	private final InlineParamsStack inlineContext;
	private FontStyle runStyle;
	private FontMetrics runMetrics;
	private char[] pendingChars = new char[0];
	private int pendingStart, pendingCharOffset;

	/** Keeps only the trailing characters passed to the shaper for which glyph() has not yet arrived. */
	public void characters(final TextShaper shaper, final int charOffset, final char[] ch, final int off,
			final int len) {
		final int retained = this.pendingChars.length - this.pendingStart;
		final char[] chars = new char[retained + len];
		System.arraycopy(this.pendingChars, this.pendingStart, chars, 0, retained);
		System.arraycopy(ch, off, chars, retained, len);
		this.pendingChars = chars;
		this.pendingStart = 0;
		shaper.characters(charOffset, ch, off, len);
		if (this.pendingStart >= retained) {
			this.pendingCharOffset = charOffset + this.pendingStart - retained;
		}
		this.pendingChars = java.util.Arrays.copyOfRange(chars, this.pendingStart, chars.length);
		this.pendingStart = 0;
	}

	/**
	 * Delivers the pending cluster for measurement without flushing the body text shaper.
	 * Reproduces only the glyphs of the trailing cluster with the selected font and passes them
	 * to a copy of the kinsoku (line-breaking rules) state. The current TextShaper holds only
	 * the last cluster pending. Does not repeat font selection.
	 * Does not issue a terminal flush; the copy only performs normal inter-character break checks.
	 */
	public void deliverText(final GlyphHandler measurement) {
		if (this.pendingStart == this.pendingChars.length) {
			return;
		}
		try {
			final CSSJTextUnitizer copy = (CSSJTextUnitizer) this.clone();
			copy.setGlyphHandler(measurement);
			final var font = this.runMetrics instanceof FontMetricsImpl metrics ? metrics.getFont()
					: this.runMetrics.getFontSource().createFont();
			// The contextual forms of Arabic letters as the shaper gives them (ArabicJoining), within the pending cluster:
			// a lam-alef is a ligature of the joined forms only
			final char[] pending = this.pendingChars;
			final int count = pending.length - this.pendingStart;
			final byte[] forms = ArabicJoining.hasJoining(pending, this.pendingStart, count) ? new byte[count] : null;
			if (forms != null) {
				ArabicJoining.forms(pending, this.pendingStart, count, forms);
			}
			final ArabicJoining.FeatureCache formFeatures = new ArabicJoining.FeatureCache();
			final var base = this.runStyle.getFeatures();
			int gid = -1;
			int previous = -1;
			byte previousForm = ArabicJoining.NONE;
			for (int i = this.pendingStart; i < pending.length;) {
				int cp = Character.codePointAt(pending, i);
				final byte form = forms == null ? ArabicJoining.NONE : forms[i - this.pendingStart];
				i += Character.charCount(cp);
				if (cp == '\u00A0') cp = ' ';
				int ligature = font.getLigature(gid, cp, formFeatures.get(base, form));
				if (ligature == -1 && gid != -1 && form != ArabicJoining.NONE) {
					ligature = ArabicJoining.lamAlef(font, previous, previousForm, cp, form, base);
				}
				assert gid == -1 || ligature != -1 : "pending text spans shaping clusters";
				gid = ligature == -1 ? ArabicJoining.glyph(font, cp, form, base, formFeatures) : ligature;
				previous = cp;
				previousForm = form;
			}
			copy.glyph(this.pendingCharOffset, this.pendingChars, this.pendingStart,
					(byte) (this.pendingChars.length - this.pendingStart), gid);
		} catch (final CloneNotSupportedException e) {
			throw new AssertionError(e);
		}
	}

	@Override
	public void startTextRun(final int charOffset, final FontStyle style, final FontMetrics metrics) {
		this.runStyle = style;
		this.runMetrics = metrics;
		super.startTextRun(charOffset, style, metrics);
	}

	@Override
	public void glyph(final int charOffset, final char[] ch, final int coff, final byte clen, final int gid) {
		this.pendingStart += clen;
		super.glyph(charOffset, ch, coff, clen, gid);
	}

	public CSSJTextUnitizer(AbstractTextParams params) {
		this(new InlineParamsStack(params));
	}

	public CSSJTextUnitizer(InlineParamsStack inlineContext) {
		super(inlineContext.current().lineBreakRules);
		this.inlineContext = inlineContext;
	}

	public void control(TextControl quad) {
		if (quad instanceof InlineQuad) {
			final InlineQuad inlineQuad = (InlineQuad) quad;
			switch (inlineQuad.getType()) {
			case InlineQuad.INLINE_START: {
				final InlineStartQuad inlineStartQuad = (InlineStartQuad) inlineQuad;
				this.inlineContext.push(inlineStartQuad.box.getTextParams());
				this.setTextBreakingRules(this.inlineContext.current().lineBreakRules);
			}
				break;

			case InlineQuad.INLINE_END: {
				this.inlineContext.pop();
				this.setTextBreakingRules(this.inlineContext.current().lineBreakRules);
			}
				break;

			case InlineQuad.INLINE_REPLACED:
			case InlineQuad.INLINE_BLOCK:
			case InlineQuad.INLINE_ABSOLUTE:
				break;

			default:
				throw new IllegalStateException();
			}
		}
		super.control(quad);
	}

}
