# Generates the RTA icon/logo vector drawables. Usage: python3 docs/brand/gen_logo.py app/src/main/res _
# Needs fonttools and Inter Bold (/usr/share/fonts/opentype/inter/Inter-Bold.otf).
import math, os, sys
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
RES = sys.argv[1]
BLUE, PURPLE = "#FF0A4F9C", "#FF3E1078"
NBLUE, NPURPLE = "#FF6F9BFF", "#FFB58CFF"   # night-friendly variants
# ---- source geometry (from the 1920x1080 artwork) ----
HC = (960, 540); HR = 440
APEX, RN, BL, BR = (958, 238), (1100, 489), (678, 746), (1243, 748)
BOLT = [(948, 252), (722, 507), (808, 507), (688, 728), (925, 458), (838, 458)]
ZIG = [(702, 746), (775, 746), (840, 664), (898, 768), (958, 664), (1018, 768), (1080, 664), (1145, 746), (1218, 746)]
def f(v): return ("%.2f" % v).rstrip("0").rstrip(".")
def mk(cx, cy, R):
    s = R / HR
    T = lambda p: (cx + (p[0] - HC[0]) * s, cy + (p[1] - HC[1]) * s)
    return s, T
def hexpath(cx, cy, R):
    pts = [(cx + R * math.cos(math.radians(-90 + 60 * i)), cy + R * math.sin(math.radians(-90 + 60 * i))) for i in range(6)]
    return "M" + " L".join(f(x) + "," + f(y) for x, y in pts) + " Z"
def seg(a, b, ra, rb):
    # line from circle a (radius ra) to circle b (radius rb), trimmed to the rings
    dx, dy = b[0] - a[0], b[1] - a[1]; d = math.hypot(dx, dy); ux, uy = dx / d, dy / d
    return "M%s,%s L%s,%s" % (f(a[0] + ux * ra), f(a[1] + uy * ra), f(b[0] - ux * rb), f(b[1] - uy * rb))
def circ(c, r):
    x, y = c
    return "M%s,%s a%s,%s 0 1,0 %s,0 a%s,%s 0 1,0 %s,0" % (f(x - r), f(y), f(r), f(r), f(2 * r), f(r), f(r), f(-2 * r))
def art(cx, cy, R, ringR):
    """white line art: (stroke paths)"""
    s, T = mk(cx, cy, R)
    a, rn, bl, br = T(APEX), T(RN), T(BL), T(BR)
    p = [seg(a, rn, ringR, ringR), seg(rn, br, ringR, ringR)]
    p.append("M" + " L".join(f(x) + "," + f(y) for x, y in map(T, BOLT)) + " Z")
    z = list(map(T, ZIG)); p.append("M" + " L".join(f(x) + "," + f(y) for x, y in z))
    rings = " ".join(circ(c, ringR) for c in (a, rn, bl, br))
    return " ".join(p), rings
def grad_attr(x0, x1, c0, c1, y=54):
    return ('<aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="%s" android:startY="%s" android:endX="%s" android:endY="%s" android:startColor="%s" android:endColor="%s" /></aapt:attr>' % (f(x0), f(y), f(x1), f(y), c0, c1))
HDR = '<?xml version="1.0" encoding="utf-8"?>\n'
NS = 'xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"'
def vec(body, w=108, h=108, vw=108, vh=108, comment=""):
    return HDR + (comment and "<!-- %s -->\n" % comment) + '<vector %s\n    android:width="%sdp" android:height="%sdp" android:viewportWidth="%s" android:viewportHeight="%s">\n%s</vector>\n' % (NS, f(w), f(h), f(vw), f(vh), body)
def strokes(lines, rings, color, sw, name=None, alpha=False):
    n = ' android:name="%s"' % name if name else ""
    n2 = ' android:name="%s_r"' % name if name else ""
    return ('    <path%s android:strokeColor="%s" android:strokeWidth="%s" android:strokeLineJoin="round" android:strokeLineCap="round" android:pathData="%s" />\n'
            '    <path%s android:strokeColor="%s" android:strokeWidth="%s" android:pathData="%s" />\n') % (n, color, f(sw), lines, n2, color, f(sw), rings)
def hexfill(cx, cy, R, c0, c1, name=None, round_=0):
    n = ' android:name="%s"' % name if name else ""
    # rounded corners: fill + same-gradient stroke with round joins
    g0, g1 = cx - R * 0.87, cx + R * 0.87
    st = ""
    if round_:
        st = ' android:strokeWidth="%s" android:strokeLineJoin="round"' % f(round_)
    sg = ('<aapt:attr name="android:strokeColor"><gradient android:type="linear" android:startX="%s" android:startY="54" android:endX="%s" android:endY="54" android:startColor="%s" android:endColor="%s" /></aapt:attr>' % (f(g0), f(g1), c0, c1)) if round_ else ""
    return '    <path%s%s android:pathData="%s">%s%s</path>\n' % (n, st, hexpath(cx, cy, R - round_ / 2), grad_attr(g0, g1, c0, c1), sg)
def full_mark(cx, cy, R, sw, ringR, c0=BLUE, c1=PURPLE, white="#FFFFFFFF"):
    l, r = art(cx, cy, R, ringR)
    return hexfill(cx, cy, R, c0, c1, round_=R * 0.12) + strokes(l, r, white, sw)
def W(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True); open(path, "w").write(text)
D = RES + "/drawable/"
# --- launcher: light & night backgrounds; foreground = gradient hexagon with white line art (inside the 66dp safe zone)
W(D + "ic_launcher_background.xml", vec('    <path android:pathData="M0,0h108v108h-108z">\n        <aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="54" android:startY="0" android:endX="54" android:endY="108" android:startColor="#FFFFFFFF" android:endColor="#FFECEEF6" /></aapt:attr>\n    </path>\n', comment="RTA icon background (light)."))
W(D + "ic_launcher_background_night.xml", vec('    <path android:pathData="M0,0h108v108h-108z">\n        <aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="54" android:startY="0" android:endX="54" android:endY="108" android:startColor="#FF1A1C2B" android:endColor="#FF0B0C16" /></aapt:attr>\n    </path>\n', comment="RTA night icon background."))
W(D + "ic_launcher_background_aurora.xml", vec('    <path android:pathData="M0,0h108v108h-108z">\n        <aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="0" android:startY="54" android:endX="108" android:endY="54" android:startColor="%s" android:endColor="%s" /></aapt:attr>\n    </path>\n' % (BLUE, PURPLE), comment="RTA aurora icon background: brand gradient; foreground is the white monochrome mark."))
W(D + "ic_launcher_foreground.xml", vec(full_mark(54, 54, 30, 2.3, 1.9), comment="RTA mark: blue-purple hexagon, white line art (triangle, nodes, lightning, wave)."))
W(D + "ic_launcher_foreground_night.xml", vec(full_mark(54, 54, 30, 2.3, 1.9, "#FF2F6FD8", "#FF6A2FC0"), comment="RTA mark for the night icon (brighter gradient on a dark background)."))
l, r = art(54, 54, 30, 1.9)
W(D + "ic_launcher_monochrome.xml", vec('    <path android:strokeColor="#FFFFFFFF" android:strokeWidth="2.3" android:strokeLineJoin="round" android:pathData="%s" />\n' % hexpath(54, 54, 30.5) + strokes(l, r, "#FFFFFFFF", 2.3), comment="RTA monochrome mark: hexagon outline and line art."))
# --- in-app single-colour mark (tinted), 32x32 viewport
l, r = art(16, 16, 15, 1.0)
W(D + "ic_rta_mark.xml", vec('    <path android:strokeColor="#FF000000" android:strokeWidth="1.5" android:strokeLineJoin="round" android:pathData="%s" />\n' % hexpath(16, 16, 15) + strokes(l, r, "#FF000000", 1.3), w=48, h=48, vw=32, vh=32, comment="RTA mark, single colour (tinted in the app)."))
# --- full colour logo for the welcome screen
W(D + "ic_rta_logo.xml", vec(full_mark(16, 16, 15.5, 1.1, 0.95).replace('startY="54"', 'startY="16"').replace('endY="54"', 'endY="16"'), w=56, h=56, vw=32, vh=32, comment="RTA logo, full colour."))
# --- splash animated icon (fits the 72-unit circle of the splash icon)
l, r = art(54, 54, 30, 1.9)
anim = HDR + '''<!-- RTA splash icon: the hexagon grows in with a small turn, then the line art fades in (under 1 s). -->
<animated-vector %s>
    <aapt:attr name="android:drawable">
        <vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
            <group android:name="mark" android:pivotX="54" android:pivotY="54" android:scaleX="1" android:scaleY="1">
%s            </group>
        </vector>
    </aapt:attr>
    <target android:name="mark">
        <aapt:attr name="android:animation">
            <set android:ordering="together">
                <objectAnimator android:propertyName="scaleX" android:valueFrom="0.55" android:valueTo="1" android:duration="600" android:interpolator="@android:interpolator/overshoot" />
                <objectAnimator android:propertyName="scaleY" android:valueFrom="0.55" android:valueTo="1" android:duration="600" android:interpolator="@android:interpolator/overshoot" />
                <objectAnimator android:propertyName="rotation" android:valueFrom="-60" android:valueTo="0" android:duration="700" android:interpolator="@android:interpolator/fast_out_slow_in" />
            </set>
        </aapt:attr>
    </target>
    <target android:name="art">
        <aapt:attr name="android:animation">
            <objectAnimator android:propertyName="strokeAlpha" android:valueFrom="0" android:valueTo="1" android:duration="500" android:interpolator="@android:interpolator/linear" />
        </aapt:attr>
    </target>
    <target android:name="art_r">
        <aapt:attr name="android:animation">
            <objectAnimator android:propertyName="strokeAlpha" android:valueFrom="0" android:valueTo="1" android:duration="500" android:interpolator="@android:interpolator/linear" />
        </aapt:attr>
    </target>
</animated-vector>
''' % (NS, "".join("    " * 3 + x + "\n" for x in (hexfill(54, 54, 30, BLUE, PURPLE, round_=3.6) + strokes(l, r, "#FFFFFFFF", 2.3, name="art")).strip("\n").split("\n")))
W(D + "rta_splash_anim.xml", anim)
# --- wordmark "RTA" (Inter Bold outlines, OFL)
font = TTFont("/usr/share/fonts/opentype/inter/Inter-Bold.otf"); gs = font.getGlyphSet(); cmap = font.getBestCmap()
upm = font["head"].unitsPerEm; capH = font["OS/2"].sCapHeight
TRACK = 0.10 * upm
def glyphs(text):
    x = 0; out = []
    for ch in text:
        g = cmap[ord(ch)]; pen = SVGPathPen(gs, ntos=lambda v: ("%.1f" % v).rstrip("0").rstrip("."))
        # flip y, move cap top to 0
        gs[g].draw(TransformPen(pen, (1, 0, 0, -1, x, capH)))
        out.append((ch, pen.getCommands(), x, x + gs[g].width)); x += gs[g].width + TRACK
    return out, x - TRACK
gl, width = glyphs("RTA")
# tight bounds: measure with bounds pen
from fontTools.pens.boundsPen import BoundsPen
x = 0
xs = []
for ch in "RTA":
    g = cmap[ord(ch)]; b = BoundsPen(gs); gs[g].draw(b); xs.append((x + b.bounds[0], x + b.bounds[2])); x += gs[g].width + TRACK
x0, x1 = xs[0][0], xs[-1][1]
VW, VH = x1 - x0, capH
def wm_paths(fills):
    s = '    <group android:translateX="%s">\n' % f(-x0)
    for (ch, d, a, b), fl in zip(gl, fills):
        if fl is None: continue
        s += '        <path %s android:pathData="%s" />\n' % (fl, d)
    return s + "    </group>\n"
ASPECT = VW / VH
# ink: R and T (tinted by theme); accent: A in brand gradient
W(D + "rta_wordmark_ink.xml", vec(wm_paths(['android:fillColor="#FF000000"', 'android:fillColor="#FF000000"', None]), w=24 * ASPECT, h=24, vw=VW, vh=VH, comment="RTA wordmark, R and T (Inter Bold outlines, SIL OFL); tinted with the theme ink."))
def gpath(d, c0, c1):
    return '        <path android:pathData="%s">%s</path>\n' % (d, grad_attr(x0, x1, c0, c1, y=0))
acc = '    <group android:translateX="%s">\n' % f(-x0) + gpath(gl[2][1], "#FF3A6BE0", "#FF8A4FE8") + "    </group>\n"
W(D + "rta_wordmark_accent.xml", vec(acc, w=24 * ASPECT, h=24, vw=VW, vh=VH, comment="RTA wordmark, the A in the brand gradient (drawn over rta_wordmark_ink)."))
# splash branding: 200x80dp, full word in gradient, centred
def branding(c0, c1):
    bw, bh = 200, 80; th = 34; sc = th / VH; tw = VW * sc
    body = '    <group android:translateX="%s" android:translateY="%s" android:scaleX="%s" android:scaleY="%s">\n        <group android:translateX="%s">\n' % (f((bw - tw) / 2), f((bh - th) / 2), "%.5f" % sc, "%.5f" % sc, f(-x0))
    for ch, d, a, b in gl:
        body += "    " + gpath(d, c0, c1)
    return vec(body + "        </group>\n    </group>\n", w=bw, h=bh, vw=bw, vh=bh, comment="RTA splash wordmark (Inter Bold outlines, SIL OFL).")
W(D + "rta_splash_branding.xml", branding(BLUE, PURPLE))
W(RES + "/drawable-night/rta_splash_branding.xml", branding(NBLUE, NPURPLE))
print("ok", VW, VH)
# full wordmark for the welcome screen: all three letters in the brand gradient (as in the logo artwork)
def full_wm(c0, c1):
    body = '    <group android:translateX="%s">\n' % f(-x0)
    for ch, d, a, b in gl:
        body += gpath(d, c0, c1)
    return vec(body + "    </group>\n", w=24 * ASPECT, h=24, vw=VW, vh=VH, comment="RTA wordmark in the brand gradient (Inter Bold outlines, SIL OFL).")
W(D + "rta_wordmark_full.xml", full_wm(BLUE, PURPLE))
W(D + "rta_wordmark_full_night.xml", full_wm(NBLUE, NPURPLE))
