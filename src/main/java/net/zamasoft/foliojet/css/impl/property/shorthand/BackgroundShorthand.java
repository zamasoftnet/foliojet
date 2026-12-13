package net.zamasoft.foliojet.css.impl.property.shorthand;

import java.net.URI;
import java.net.URISyntaxException;

import net.zamasoft.foliojet.css.property.AbstractShorthandPropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.property.ShorthandPropertyInfo;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.BackgroundAttachmentValue;
import net.zamasoft.foliojet.css.value.BackgroundRepeatValue;
import net.zamasoft.foliojet.css.value.LengthValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.css3.BackgroundClipValue;
import net.zamasoft.foliojet.css.value.css3.BackgroundOriginValue;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundAttachment;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundColor;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundImage;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundLayers;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundPosition;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundRepeat;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundClip;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundOrigin;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundSize;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;

/**
 * @author MIYABE Tatsuhiko
 */
public class BackgroundShorthand extends AbstractShorthandPropertyInfo {
	public static final ShorthandPropertyInfo INFO = new BackgroundShorthand();

	protected BackgroundShorthand() {
		super("background");
	}

	public void parseValues(TokenStream tokens, UserAgent ua, URI uri, Primitives primitives) throws PropertyException {
		KeywordValue global = tokens.globalKeyword();
		if (global != null) {
			primitives.set(BackgroundColor.INFO, global);
			primitives.set(BackgroundImage.INFO, global);
			primitives.set(BackgroundAttachment.INFO, global);
			primitives.set(BackgroundRepeat.INFO, global);
			primitives.set(BackgroundPosition.INFO_X, global);
			primitives.set(BackgroundPosition.INFO_Y, global);
			primitives.set(BackgroundSize.INFO_WIDTH, global);
			primitives.set(BackgroundSize.INFO_HEIGHT, global);
			primitives.set(BackgroundClip.INFO, global);
			primitives.set(BackgroundOrigin.INFO, global);
			return;
		}

		// One layer after another (comma-separated, 2026-08-29; each with its own repeat, position and size since
		// 2026-12-14, BackgroundLayers): the color is the final layer's, the attachment and the clip the first's.
		final java.util.List<TokenStream> tokenLayers = tokens.splitComma();
		if (tokenLayers.isEmpty()) {
			throw new PropertyException();
		}
		final java.util.List<Layer> layers = new java.util.ArrayList<Layer>(tokenLayers.size());
		for (final TokenStream layer : tokenLayers) {
			layers.add(parseLayer(layer, ua, uri));
		}
		Value color = KeywordValue.TRANSPARENT;
		for (final Layer layer : layers) {
			if (layer.color != null) {
				color = layer.color;
			}
		}
		final Layer first = layers.get(0);
		primitives.set(BackgroundColor.INFO, color);
		primitives.set(BackgroundAttachment.INFO, first.attachment);
		primitives.set(BackgroundClip.INFO, first.clip);
		// Trailing layers without an image draw nothing; dropping them keeps the other layers' indices
		int images = layers.size();
		while (images > 1 && layers.get(images - 1).image == KeywordValue.NONE) {
			--images;
		}
		primitives.set(BackgroundImage.INFO, images == 1 ? first.image
				: new BackgroundImage.LayersValue(
						layers.stream().limit(images).map(layer -> layer.image).toArray(Value[]::new)));
		primitives.set(BackgroundRepeat.INFO,
				BackgroundLayers.of(layers.stream().map(layer -> layer.repeat).toList()));
		primitives.set(BackgroundPosition.INFO_X,
				BackgroundLayers.of(layers.stream().map(layer -> layer.x).toList()));
		primitives.set(BackgroundPosition.INFO_Y,
				BackgroundLayers.of(layers.stream().map(layer -> layer.y).toList()));
		primitives.set(BackgroundSize.INFO_WIDTH,
				BackgroundLayers.of(layers.stream().map(layer -> layer.width).toList()));
		primitives.set(BackgroundSize.INFO_HEIGHT,
				BackgroundLayers.of(layers.stream().map(layer -> layer.height).toList()));
		primitives.set(BackgroundOrigin.INFO,
				BackgroundOrigin.toValue(layers.stream().map(layer -> layer.origin).toList()));
	}

	/** The values of one layer of the shorthand; the color is null when the layer has none. */
	private static final class Layer {
		Value color = null, image = KeywordValue.NONE, repeat = BackgroundRepeatValue.REPEAT_VALUE,
				attachment = BackgroundAttachmentValue.SCROLL_VALUE, x = PercentageValue.ZERO, y = PercentageValue.ZERO,
				width = KeywordValue.AUTO, height = KeywordValue.AUTO;
		BackgroundOriginValue origin = BackgroundOriginValue.PADDING_BOX_VALUE;
		BackgroundClipValue clip = BackgroundClipValue.BORDER_BOX_VALUE;
	}

	private static Layer parseLayer(TokenStream tokens, final UserAgent ua, final URI uri) throws PropertyException {
		final Layer layer = new Layer();
		boolean color = false, none = false, uriValue = false, repeat = false, attachment = false, position = false, size = false;
		int boxes = 0;
		while (tokens.hasNext()) {
			final CssToken lu = tokens.next();
			if (ColorValueUtils.isTransparent(lu)) {
				layer.color = KeywordValue.TRANSPARENT;
				continue;
			}
			if (ColorValueUtils.isCurrentColor(lu)) {
				// currentcolor (2026-08-29). Same DEFAULT sentinel as BackgroundColor.
				layer.color = KeywordValue.DEFAULT;
				continue;
			}
			Value value = ColorValueUtils.toGradient(ua, lu);
			if (value != null) {
				// Gradients are image layers (BackgroundImage.getPaint). Previously stored
				// in the background color slot; separate them so they can coexist with a color,
				// as in `linear-gradient(...), #fff` (2026-08-29).
				if (uriValue) {
					throw new PropertyException("urlが2度指定されています");
				}
				uriValue = true;
				layer.image = value;
				continue;
			}
			value = ColorValueUtils.toPaint(ua, lu);
			if (value != null) {
				if (color) {
					throw new PropertyException("colorが2度指定されています");
				}
				color = true;

				layer.color = value;
				continue;
			}
			if (ValueUtils.isNone(lu)) {
				if (none) {
					throw new PropertyException("noneが2度指定されています");
				}
				none = true;
				layer.image = KeywordValue.NONE;
				continue;
			}
			try {
				// url() and image-set() (2026-08-29).
				value = ValueUtils.toImage(ua, uri, lu);
				if (value != null) {
					if (uriValue) {
						throw new PropertyException("urlが2度指定されています");
					}
					uriValue = true;
					layer.image = value;
					continue;
				}
				if (ValueUtils.isImage(lu)) {
					throw new PropertyException("image-set()に採れる候補がありません");
				}
			} catch (URISyntaxException e) {
				uriValue = true;
				ua.message(MessageCodes.WARN_BAD_LINK_URI, ValueUtils.uriText(lu));
				continue;
			}
			value = ColorValueUtils.toBackgroundRepeat(lu);
			if (value != null) {
				if (repeat) {
					throw new PropertyException("repeatが2度指定されています");
				}
				repeat = true;
				layer.repeat = value;
				continue;
			}
			value = ColorValueUtils.toBackgroundAttachment(lu);
			if (value != null) {
				if (attachment) {
					throw new PropertyException("attachmentが2度指定されています");
				}
				attachment = true;
				layer.attachment = value;
				continue;
			}

			final BackgroundOriginValue originValue = ColorValueUtils.toBackgroundOrigin(lu);
			final BackgroundClipValue clipValue = ColorValueUtils.toBackgroundClip(lu);
			if (originValue != null) {
				if (++boxes > 2) {
					throw new PropertyException("boxが3度指定されています");
				}
				if (boxes == 1) {
					layer.origin = originValue;
				}
				layer.clip = clipValue;
				continue;
			} else if (clipValue != null) {
				if (boxes > 1) {
					throw new PropertyException("clipが2度指定されています");
				}
				boxes = 2;
				layer.clip = clipValue;
				continue;
			}

			if (lu == CssToken.Op.SLASH) {
				if (size) {
					throw new PropertyException("sizeが2度指定されています");
				}
				size = true;

				Value w, h;

				final CssToken wToken = tokens.next();
				// contain/cover keywords (css-backgrounds-3 §3.9, standalone values only).
				// Paired with the longhand parser (BackgroundSize.parseValues). Previously unsupported:
				// PropertyException **discarded the entire background declaration**,
				// leaving only background-image specified separately as a longhand,
				// cropped to a dark area at its intrinsic size and default position
				// (asahi.com video ranking thumbnails appeared black, 2026-08-27).
				if (wToken instanceof CssToken.Ident sizeKw
						&& ("cover".equals(sizeKw.lower()) || "contain".equals(sizeKw.lower()))) {
					final Value kw = "cover".equals(sizeKw.lower()) ? KeywordValue.COVER : KeywordValue.CONTAIN;
					layer.width = kw;
					layer.height = kw;
					continue;
				}
				if (ValueUtils.isAuto(wToken)) {
					w = KeywordValue.AUTO;
				} else {
					w = ValueUtils.toPercentage(wToken);
					if (w == null) {
						w = ValueUtils.toLength(ua, wToken);
						if (w == null || ((LengthValue) w).isNegative()) {
							throw new PropertyException();
						}
					} else if (((PercentageValue) w).isNegative()) {
						throw new PropertyException();
					}
				}

				if (!tokens.hasNext()) {
					h = KeywordValue.AUTO;
					layer.width = w;
					layer.height = h;
					continue;
				}

				// A token that is not a height is left for what follows (2026-12-10, real-site round 39, hatena.ne.jp:
				// background: 50%/32px no-repeat took no-repeat for the height and tiled the tab icons)
				final CssToken hToken = tokens.peek();
				if (ValueUtils.isAuto(hToken)) {
					h = KeywordValue.AUTO;
				} else {
					h = ValueUtils.toPercentage(hToken);
					if (h == null) {
						h = ValueUtils.toLength(ua, hToken);
						if (h != null && ((LengthValue) h).isNegative()) {
							throw new PropertyException();
						}
					} else if (((PercentageValue) h).isNegative()) {
						throw new PropertyException();
					}
				}
				if (h == null) {
					h = KeywordValue.AUTO;
				} else {
					tokens.next();
				}
				layer.width = w;
				layer.height = h;
				continue;
			}

			if (position) {
				throw new PropertyException("positionが2度指定されています");
			}
			position = true;

			// Delegate <position> to the longhand parser (2026-08-29). Previously, only
			// one/two values were parsed manually, so css-values-3 four-value syntax
			// (right 10px bottom 20px) and three-value syntax caused the entire background
			// declaration to be discarded (four cases on real sites). Collect up to four
			// consecutive tokens usable in a position and pass them to the parser.
			if (!isPositionToken(ua, lu)) {
				throw new PropertyException();
			}
			final java.util.List<CssToken> pos = new java.util.ArrayList<>();
			pos.add(lu);
			while (pos.size() < 4 && tokens.hasNext() && isPositionToken(ua, tokens.peek())) {
				pos.add(tokens.next());
			}
			for (final net.zamasoft.foliojet.css.property.CompositeProperty.Entry entry : ((BackgroundPosition) BackgroundPosition.INFO_X)
					.parsePositionValues(new TokenStream(pos), ua, uri)) {
				if (entry.getPrimitivePropertyInfo() == BackgroundPosition.INFO_X) {
					layer.x = entry.getValue();
				} else {
					layer.y = entry.getValue();
				}
			}
		}
		return layer;
	}

	/** Whether a token can be a &lt;position&gt; component (keyword, length, or percentage). */
	static boolean isPositionToken(final UserAgent ua, final CssToken token) {
		if (token instanceof CssToken.Ident ident) {
			return isPositionKeyword(ident.lower());
		}
		if (token instanceof CssToken.Func) {
			// calc(), etc. (2026-11-29: read with the calc evaluator. ValueUtils reads no function, so a calc() after an
			// offset, "12px calc(50% + 2px)", began a second position and the whole background was dropped: Sapporo
			// City's menu arrows)
			final net.zamasoft.foliojet.css.value.Value calc = net.zamasoft.foliojet.css.util.CalcValueUtils.toCalc(ua,
					token);
			return calc != null && net.zamasoft.foliojet.css.util.CalcValueUtils.isLengthPercentage(calc);
		}
		return token instanceof CssToken.Percent || token instanceof CssToken.Dim || token instanceof CssToken.Num;
	}

	private static boolean isPositionKeyword(String kw) {
		return kw.equals("top") || kw.equals("bottom") || kw.equals("center") || kw.equals("left")
				|| kw.equals("right");
	}

}
