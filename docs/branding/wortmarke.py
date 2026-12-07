"""Erzeugt die Wortmarke „zeitkonto“ (DM Sans, zeit 400 / konto 700) als Pfade.

Ausgabe: Kotlin-Konstanten (Pfade im Ansichtsfenster, für ui/common/Wortmarke.kt) und SVGs für das README.

Aufruf (braucht fonttools):
    python wortmarke.py "DMSans[opsz,wght].ttf" <zielordner>
Schrift: https://github.com/google/fonts/tree/main/ofl/dmsans (SIL Open Font License 1.1)
"""
import io
import sys
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.boundsPen import BoundsPen

quelle, ziel = sys.argv[1], sys.argv[2]
SPERRUNG = -0.018  # em, wie im Entwurf (-1 px bei 56 px)


def instanz(gewicht):
    f = TTFont(quelle)
    return instantiateVariableFont(f, {"wght": gewicht, "opsz": 40})


def lauf(font, text, x0):
    """Pfade eines Textlaufs ab x0 (Schrifteinheiten, y nach unten)."""
    gs = font.getGlyphSet()
    cmap = font.getBestCmap()
    upm = font["head"].unitsPerEm
    stift = SVGPathPen(gs)
    grenzen = BoundsPen(gs)
    x = x0
    for z in text:
        name = cmap[ord(z)]
        for pen in (stift, grenzen):
            gs[name].draw(TransformPen(pen, (1, 0, 0, -1, x, 0)))
        x += gs[name].width + SPERRUNG * upm
    return stift.getCommands(), grenzen.bounds, x


normal, fett = instanz(400), instanz(700)
p_zeit, b1, x = lauf(normal, "zeit", 0)
p_konto, b2, _ = lauf(fett, "konto", x)
xmin, ymin = min(b1[0], b2[0]), min(b1[1], b2[1])
xmax, ymax = max(b1[2], b2[2]), max(b1[3], b2[3])
breite, hoehe = xmax - xmin, ymax - ymin


kt = f"""internal const val WORTMARKE_BREITE = {breite:.1f}f
internal const val WORTMARKE_HOEHE = {hoehe:.1f}f
internal const val WORTMARKE_X = {-xmin:.1f}f
internal const val WORTMARKE_Y = {-ymin:.1f}f
internal const val WORTMARKE_ZEIT = "{p_zeit}"
internal const val WORTMARKE_KONTO = "{p_konto}"
"""
open(f"{ziel}/wortmarke.kt.txt", "w", encoding="utf-8").write(kt)

# README: Zeichen links, Wortmarke rechts; Zeichenhöhe 1,5 × Wortmarkenhöhe, mittig
ZEICHEN = 56.0  # Ansichtsfenster der Haken-Uhr (26..82)
skala = hoehe * 1.5 / ZEICHEN
abstand = hoehe * 0.35
gesamt_b = ZEICHEN * skala + abstand + breite
gesamt_h = ZEICHEN * skala


def svg(ring, bogen, haken, zeit, konto):
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {gesamt_b:.0f} {gesamt_h:.0f}" width="{gesamt_b / gesamt_h * 64:.0f}" height="64" role="img" aria-label="Zeitkonto">
  <title>Zeitkonto</title>
  <g transform="scale({skala:.4f}) translate(-26 -26)" fill="none" stroke-linecap="round">
    <path d="M54,32 A22,22 0 1,1 54,76 A22,22 0 1,1 54,32" stroke="{ring}" stroke-width="7"/>
    <path d="M54,32 A22,22 0 1,1 32,54" stroke="{bogen}" stroke-width="7"/>
    <path d="M44.8,54.9 L51.2,61.4 L64.1,46.6" stroke="{haken}" stroke-width="5.5" stroke-linejoin="round"/>
  </g>
  <g transform="translate({ZEICHEN * skala + abstand - xmin:.1f} {(gesamt_h - hoehe) / 2 - ymin:.1f})">
    <path d="{p_zeit}" fill="{zeit}"/>
    <path d="{p_konto}" fill="{konto}"/>
  </g>
</svg>
"""


open(f"{ziel}/wortmarke.svg", "w", encoding="utf-8").write(svg("#D9ECFB", "#1E6FBF", "#0F3B66", "#1E6FBF", "#0B2A4A"))
open(f"{ziel}/wortmarke-dunkel.svg", "w", encoding="utf-8").write(svg("#245482", "#7CC4FF", "#FFFFFF", "#9CCBF5", "#FFFFFF"))
print(f"breite={breite:.0f} hoehe={hoehe:.0f} zeit={len(p_zeit)} konto={len(p_konto)}")
