# App icons

One look for every owner app, the one Google uses for its own apps today: ONE bold, simple shape with
soft rounded geometry, a flat gradient from strong blue (#3672F6) through light blue (#7EBAF6) with
lilac (#A2A2F6) highlights, on a plain white background. No outline, no text, no shadow, no 3D.

Why this works on the phone:

- The launcher icon is adaptive: a 108 dp canvas, only a 66 dp circle is guaranteed visible. The shape's
  longer side is 50 dp, as large as Google draws its own (see Size), and no part of it is further than
  31 dp from the centre, so any mask keeps it whole.
- Pixel "themed icons" ignore the colour and recolour the `monochrome` layer's alpha to the wallpaper
  palette, so the shape must read as a plain silhouette with real cut-outs (not painted white details).
- Small sizes (48 px) must still read: one shape, thick strokes, no detail thinner than a stroke.

## Size

Android asks for a logo of at least 48 x 48 dp and at most 66 x 66 dp on the 108 dp canvas [docs:
developer.android.com, Adaptive icons]. Google's own icons, measured on their Play Store artwork
(512 px, the visible 72 dp) on 2026-12-13: the longer side of the shape is 62 to 76% of the visible
square, median 69% (50 dp):

| Icon | Longer side | Icon | Longer side |
|---|---|---|---|
| Clock | 75% | Contacts | 62% |
| Calculator | 72% | Messages | 66% |
| Files | 69% | Calendar | 70% |
| Recorder | 76% | Weather | 68% |
| Phone | 62% | Photos | 68% |
| Meet | 75% | YouTube Music | 69% |
| Camera | 68% | Digital Wellbeing | 75% |

So `make_icon.py` sizes every shape by its longer side (50 dp), not by a circle around it: the old
circle fit made square shapes 40 dp (under Android's minimum) and made the family look uneven
(TV 55%, Alerts 65% of the visible square). The 31 dp reach keeps a long diagonal shape inside the
safe circle; it trims only the TV clapperboard (49 dp).

## Sources

`assets/icons/<slug>/color.png` is the coloured picture on white (1254 px square), generated in ChatGPT
from the four reference screenshots plus the prompt below. `mono.png` (black silhouette) is kept next to
it for reference only: the build derives its own monochrome layer from `color.png` so both layers line up.
Stored: music, vpn, books, tv (clapperboard), torrent, battery, files, tools, alerts, pc. Earbuds keeps
its own icon drawn from the case outline (earbuds `docs/icon`).

## Prompt

Attach the reference screenshots first, then:

```
Same style as the reference screenshots (Google app icons): ONE bold simple shape, soft rounded
geometry, flat, very subtle gradient from strong blue #3672F6 to light blue #7EBAF6 with lilac #A2A2F6
highlights, pure white background, no outline, no text, no shadow, no 3D, no gloss. 1024x1024 PNG,
shape centered, about 60% of the canvas.
Subject: <ONE object, with the details as cut-outs>.
Then give the same shape as a solid black silhouette on white, details as cut-outs.
```

Pick a subject that is not a generic player or a generic gear. If the result has a shadow, text or fine
detail, ask for "simpler, fewer details, one flat shape".

## Making the resources

`python3 scripts/make_icon.py <color.png> <module>/src/main/res --preview preview.png`

It cuts the shape from the white, centres it, makes its longer side 50 dp (`LOGO`, at most `REACH` from the centre), writes
`drawable-nodpi/ic_launcher_foreground.png` and `ic_launcher_monochrome.png`, points
`mipmap-anydpi/ic_launcher.xml` at them (background white), and removes the template vector.
`new_app.py` runs it by itself when `assets/icons/<slug>/color.png` exists. Needs Pillow and numpy.
Look at the preview (circle, squircle, themed dark and light, 96/64/48 px) before accepting an icon.
The splash screen uses the same foreground, so the icon the owner sees at launch is the app icon.
