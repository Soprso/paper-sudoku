# Paper Sudoku logo and launch animation

## Artwork

The mark is a warm ivory page with a clean three-by-three Sudoku grid, five
handwritten digits and a diagonal wooden pencil. Every digit is rendered with
the bundled `patrick_hand_regular.ttf`; the launcher icon has no wordmark so it
remains legible at small sizes.

Palette: warm ivory paper, sage, muted coral, golden yellow, muted blue and the
app's navy/charcoal ink. The pencil is a muted golden body with a coral eraser,
a soft shadow and a clearly drawn graphite tip. It crosses the outer cells while
the colourful digits remain the primary focus.

High-resolution sources and the reproducible generator live in `tools/logo/`:

- `paper_logo_source.png` — 1024px composed launcher artwork
- `paper_logo_mark_source.png` — 1024px transparent mark
- `generate_logo.py` — draws the artwork using the real Patrick Hand TTF and
  writes every Android density

Regenerate with:

```bash
python3 tools/logo/generate_logo.py
```

## Launcher resources

- `res/drawable-nodpi/paper_logo_mark.png` — in-app mark
- `res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher.png` — legacy square icon
- `res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher_round.png` — legacy round icon
- `res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher_foreground.png` — adaptive
  foreground, sized to the adaptive safe zone
- `res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher_monochrome.png` — Android 13
  themed-icon layer
- `res/mipmap-anydpi-v26/ic_launcher*.xml` — adaptive icon
- `res/mipmap-anydpi-v33/ic_launcher*.xml` — adaptive icon plus monochrome
  layer

## Splash and loading

`values-v31/themes.xml` opts the existing `Theme.PaperSudoku` into the Android
12+ system splash, using the paper colour and the adaptive launcher icon. The
theme is split into a base style so the existing light and night window
configuration is preserved.

`PaperLaunchScreen` in `presentation/components/PaperLogo.kt` is a full-screen
Compose overlay drawn over the already-composed Home screen. It uses the same
geometry and palette as the artwork, so the system splash, animated launch
screen and launcher icon share one identity. The overlay is visual only: it does
not delay data loading or navigation, blocks touches while visible, respects the
system animator-duration setting, and is skipped when the activity is restored.

Animation sequence (1.8s, one-shot):

1. The grid fades and settles in.
2. Five handwritten digits appear in sequence.
3. The pencil glides diagonally across the outer cells with a short writing
   wobble.
4. A soft golden highlight sweeps across the middle row.
5. The mark and Patrick Hand wordmark settle.
6. Three small sage/coral/gold dots fade in as the loading indicator.

There are no GIFs, videos, particles, flashes or third-party animation
dependencies. The Home screen is never replaced or delayed by the overlay.
