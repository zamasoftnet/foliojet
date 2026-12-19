package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * The page is laid out in the end state of its CSS animations (2026-12-14, measured round 2, rungolf.com: the hero
 * lines are {@code opacity: 0} revealed by {@code animation: slideInFromLeft 1.5s ease-out .5s forwards} and were
 * missing; blogsumer.com lost its header the same way). An animation that runs a whole number of times and fills
 * forwards keeps its last keyframe, as Chrome shows once the animations have finished; the others leave nothing.
 */
public class AnimationEndStateTest extends TestCase {
	public void testLastKeyframeOfForwardsAnimations() throws Exception {
		final File dir = new File("local/animation-end-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		// Paragraphs named S show only through their animations' end state, H stay hidden, as in Chrome once its
		// running animations have finished; except H5, whose 1.5 runs stop half-way between keyframes, which are not
		// kept (CSS-SUPPORT §8: Chrome shows it half transparent)
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@keyframes show { from { opacity: 0 } to { opacity: 1 } }"
				+ "@keyframes hide { from { opacity: 1 } to { opacity: 0 } }"
				+ "@keyframes ends { 0%, 100% { opacity: 1 } 50% { opacity: .2 } }"
				+ "@-webkit-keyframes wk { 0% { opacity: 0 } 100% { opacity: 1 } }"
				+ "@keyframes dup { to { opacity: 1 } } @keyframes dup { to { color: blue } }"
				+ "@keyframes imp { to { opacity: 1 !important } }"
				+ ".o { opacity: 0 }"
				+ "#s1 { animation: show 1s 2s forwards } #s2 { animation: show 1s both }"
				+ "#h1 { animation: show 1s } #h2 { animation: nosuch 1s forwards }"
				+ "#h3 { animation: show 1s infinite forwards } #h4 { animation: show 1s forwards paused }"
				+ "#h5 { animation: show 1s 1.5 forwards } #s3 { animation: hide 1s reverse forwards }"
				+ "#h6 { animation: show 1s 2 alternate forwards } #s4 { animation: show 1s 3 alternate forwards }"
				+ "#s5 { animation: show 1s 2 alternate-reverse forwards }"
				+ "#h7 { animation: show 1s alternate-reverse forwards }"
				+ "#h8 { animation: show 1s 0 forwards } #s6 { animation: show 1s 0 reverse forwards }"
				+ "#h9 { opacity: 0 !important; animation: show 1s forwards }"
				+ "#s7 { -webkit-animation: wk 1s forwards }"
				+ "#s8 { animation-name: show; animation-fill-mode: forwards; animation-duration: 1s }"
				+ "#s9 { animation: forwards show 1s } #s10 { animation: ends 1s forwards }"
				+ "#h10 { animation: hide 1s forwards } #h11 { animation: dup 1s forwards }"
				+ "#h12 { animation: imp 1s forwards }"
				+ "#h13 { animation: show 1s forwards } #h13.x { animation: none }"
				+ "#s11 { animation: hide 1s forwards, show 1s forwards }"
				+ "#s12::before { content: 'S12'; opacity: 0; animation: show 1s forwards }"
				+ "</style></head><body>"
				+ "<p id='s1' class='o'>S1</p><p id='s2' class='o'>S2</p><p id='h1' class='o'>H1</p>"
				+ "<p id='h2' class='o'>H2</p><p id='h3' class='o'>H3</p><p id='h4' class='o'>H4</p>"
				+ "<p id='h5' class='o'>H5</p><p id='s3' class='o'>S3</p><p id='h6' class='o'>H6</p>"
				+ "<p id='s4' class='o'>S4</p><p id='s5' class='o'>S5</p><p id='h7' class='o'>H7</p>"
				+ "<p id='h8' class='o'>H8</p><p id='s6' class='o'>S6</p><p id='h9'>H9</p>"
				+ "<p id='s7' class='o'>S7</p><p id='s8' class='o'>S8</p><p id='s9' class='o'>S9</p>"
				+ "<p id='s10' class='o'>S10</p><p id='h10'>H10</p><p id='h11' class='o'>H11</p>"
				+ "<p id='h12' class='o'>H12</p><p id='h13' class='o x'>H13</p><p id='s11' class='o'>S11</p>"
				+ "<p id='s12'></p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "animation-end"));
		for (int i = 1; i <= 12; ++i) {
			assertTrue("S" + i + "\n" + all, all.contains("\"S" + i + "\""));
		}
		for (int i = 1; i <= 13; ++i) {
			assertFalse("H" + i + "\n" + all, all.contains("\"H" + i + "\""));
		}
	}

	/**
	 * A paused animation stays at time zero, as Chrome prints it (2026-12-19, real-site round 74: news247.gr's side menu,
	 * fixed over the page, is hidden only by its paused {@code menu_open} animation's first keyframe).
	 */
	public void testPausedAnimationAtTimeZero() throws Exception {
		final File dir = new File("local/animation-paused-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@keyframes menu { from { opacity: 0; visibility: hidden } to { opacity: 1; visibility: visible } }"
				+ "@keyframes show { from { opacity: 0 } to { opacity: 1 } }"
				+ "#h1 { position: fixed; top: 0; left: 0; right: 0; bottom: 0; background: #fff;"
				+ " animation-name: menu; animation-duration: .3s; animation-fill-mode: both;"
				+ " animation-play-state: paused }"
				+ "#h2 { animation: show 1s paused } #h3 { animation: show 1s 2s backwards paused }"
				+ "#s1 { animation: show 1s 2s paused } #s2 { animation: show 1s -.5s paused }"
				+ "#s3 { opacity: 0; animation: show 1s reverse paused }"
				+ "</style></head><body><div id='h1'>H1</div><p id='h2'>H2</p><p id='h3'>H3</p>"
				+ "<p id='s1'>S1</p><p id='s2'>S2</p><p id='s3'>S3</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "animation-paused"));
		for (int i = 1; i <= 3; ++i) {
			assertTrue("S" + i + "\n" + all, all.contains("\"S" + i + "\""));
			assertFalse("H" + i + "\n" + all, all.contains("\"H" + i + "\""));
		}
	}

	public void testInfiniteAnimationsOnlyReveal() throws Exception {
		final File dir = new File("local/animation-reveal-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@keyframes pulse { 0%, to { opacity: 1 } 50% { opacity: .5 } }"
				+ "@keyframes fade { from { opacity: 0 } to { opacity: 1 } }"
				+ "@keyframes reveal { from { visibility: visible } }"
				+ "@keyframes conceal { from { visibility: hidden } }"
				+ "@keyframes move { from { transform: translateX(1px); color: red } }"
				+ "@keyframes mixed { from { opacity: 1; visibility: hidden; display: none } }"
				+ ".o { opacity: 0 }"
				+ "#s1 { animation: pulse 2s infinite } #h1 { animation: fade 2s infinite normal }"
				+ "#s2 { animation: fade 2s infinite } #s3 { visibility: hidden; animation: reveal 2s infinite }"
				+ "#s4 { animation: conceal 2s infinite } #s5 { visibility: collapse; animation: reveal 2s infinite }"
				+ "#s6 { animation: fade 2s infinite reverse } #h2 { animation: fade 2s infinite alternate }"
				+ "#s7 { animation: fade 2s infinite alternate-reverse } #h3 { animation: move 2s infinite }"
				+ "#s8 { animation: mixed 2s infinite } #h4 { opacity: 0 !important; animation: pulse 2s infinite }"
				+ "</style></head><body>"
				+ "<p id='s1' class='o'>S1</p><p id='h1' class='o'>H1</p><p id='s2'>S2</p>"
				+ "<p id='s3'>S3</p><p id='s4'>S4</p><p id='s5'>S5</p>"
				+ "<p id='s6' class='o'>S6</p><p id='h2' class='o'>H2</p><p id='s7' class='o'>S7</p>"
				+ "<p id='h3' class='o'>H3</p><p id='s8' class='o'>S8</p><p id='h4'>H4</p>"
				+ "</body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "animation-reveal"));
		for (int i = 1; i <= 8; ++i) {
			assertTrue("S" + i + "\n" + all, all.contains("\"S" + i + "\""));
		}
		for (int i = 1; i <= 4; ++i) {
			assertFalse("H" + i + "\n" + all, all.contains("\"H" + i + "\""));
		}
	}

	public void testInfiniteAnimationAtTimeZero() throws Exception {
		final File dir = new File("local/animation-start-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@keyframes pulse { from { opacity: 1 } } p { opacity: 0 }"
				+ "#h1 { animation: pulse 2s 1s infinite } #s1 { animation: pulse 2s 1s infinite backwards }"
				+ "#s2 { animation: pulse 2s 1s infinite both } #h2 { animation: pulse 2s -1s infinite both }"
				// S5: a paused animation stays at its first keyframe, as Chrome shows it (2026-12-19)
				+ "#s5 { animation: pulse 2s infinite paused } #s3 { animation: pulse 2s 0ms infinite }"
				+ "#h3 { animation: pulse 2s infinite forwards; animation-delay: 100ms }"
				+ "#s4 { animation: pulse 2s 1s infinite; animation-delay: 0s }"
				+ "#h4 { animation: none, pulse 2s 1s infinite }"
				+ "</style></head><body>"
				+ "<p id='h1'>H1</p><p id='s1'>S1</p><p id='s2'>S2</p><p id='h2'>H2</p>"
				+ "<p id='s5'>S5</p><p id='s3'>S3</p><p id='h3'>H3</p><p id='s4'>S4</p><p id='h4'>H4</p>"
				+ "</body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "animation-start"));
		for (int i = 1; i <= 5; ++i) {
			assertTrue("S" + i + "\n" + all, all.contains("\"S" + i + "\""));
		}
		for (int i = 1; i <= 4; ++i) {
			assertFalse("H" + i + "\n" + all, all.contains("\"H" + i + "\""));
		}
	}

	public void testInfiniteAnimationOrder() throws Exception {
		final File dir = new File("local/animation-order-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		// S2 is hidden by the first animation's end state and revealed by the pulse after it, which wins in Chrome.
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@keyframes pulse { from { opacity: 1 } } @keyframes hide { to { opacity: 0 } }"
				+ ".o { opacity: 0 }"
				+ "#s1, #s2 { animation: hide 1s forwards, pulse 2s infinite }"
				+ "#h1 { animation: pulse 2s infinite, hide 1s forwards }"
				+ "</style></head><body><p id='s1' class='o'>S1</p><p id='h1' class='o'>H1</p>"
				+ "<p id='s2'>S2</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "animation-order"));
		assertTrue(all, all.contains("\"S1\""));
		assertFalse(all, all.contains("\"H1\""));
		assertTrue(all, all.contains("\"S2\""));
	}
}
