import math, re
from shapely.geometry import Polygon, MultiPolygon, LineString, Point, box
from shapely.ops import unary_union
from shapely import affinity
from svgpathtools import parse_path

def flat(d, n=20):
    subs = []
    for sp in parse_path(d).continuous_subpaths():
        pts = []
        for seg in sp:
            for i in range(n):
                z = seg.point(i / n); pts.append((z.real, z.imag))
        z = sp[-1].point(1); pts.append((z.real, z.imag)); subs.append(pts)
    return subs
def PG(d): return Polygon(flat(d)[0]).buffer(0)
def ELL(cx, cy, rx, ry): return affinity.scale(Point(cx, cy).buffer(1, 48), rx, ry, origin=(cx, cy))
def LINE(d, w):
    g = [LineString(s).buffer(w / 2, cap_style=1, join_style=1, resolution=8) for s in flat(d)]
    return unary_union(g)
def RR(x, y, w, h, r): return box(x + r, y + r, x + w - r, y + h - r).buffer(r, resolution=16)
def XF(g, tx=0, ty=0, s=1.0): return affinity.translate(affinity.scale(g, s, s, origin=(0, 0)), tx, ty)
def U(*g): return unary_union(list(g))
def geom_d(g, tol=0.25):
    g = g.simplify(tol)
    polys = list(g.geoms) if hasattr(g, 'geoms') else [g]
    out = []
    for p in polys:
        if p.is_empty or p.geom_type != 'Polygon': continue
        for ring in [p.exterior] + list(p.interiors):
            c = list(ring.coords)[:-1]
            out.append('M' + ' L'.join(f'{x:.2f} {y:.2f}' for x, y in c) + ' Z')
    return ' '.join(out)

# ---- layer spec ----
class Grad:
    def __init__(s, kind, a, stops): s.kind, s.a, s.stops = kind, a, stops
def LG(x1, y1, x2, y2, stops): return Grad('lin', (x1, y1, x2, y2), stops)
def RG(cx, cy, r, stops): return Grad('rad', (cx, cy, r), stops)
class L:  # path layer
    def __init__(s, d, fill=None, stroke=None, sw=0, cap='butt', join='miter', eo=False, fa=1.0, sa=1.0):
        s.d, s.fill, s.stroke, s.sw, s.cap, s.join, s.eo, s.fa, s.sa = d, fill, stroke, sw, cap, join, eo, fa, sa
class G:  # group
    def __init__(s, kids, t=(0, 0), s_=1.0, clip=None): s.kids, s.t, s.s, s.clip = kids, t, s_, clip

def ellipse_d(cx, cy, rx, ry):
    return f'M{cx - rx:g} {cy:g} A{rx:g} {ry:g} 0 1 0 {cx + rx:g} {cy:g} A{rx:g} {ry:g} 0 1 0 {cx - rx:g} {cy:g} Z'
def rect_d(x, y, w, h): return f'M{x:g} {y:g} L{x + w:g} {y:g} L{x + w:g} {y + h:g} L{x:g} {y + h:g} Z'
def rrect_d(x, y, w, h, r):
    return (f'M{x + r:g} {y:g} L{x + w - r:g} {y:g} A{r:g} {r:g} 0 0 1 {x + w:g} {y + r:g} L{x + w:g} {y + h - r:g} '
            f'A{r:g} {r:g} 0 0 1 {x + w - r:g} {y + h:g} L{x + r:g} {y + h:g} A{r:g} {r:g} 0 0 1 {x:g} {y + h - r:g} '
            f'L{x:g} {y + r:g} A{r:g} {r:g} 0 0 1 {x + r:g} {y:g} Z')

def _argb(c, a=1.0):
    c = c.lstrip('#'); return '#%02x%s' % (round(a * 255), c.lower())

def _color(v):  # (hex, alpha) or hex
    return (v, 1.0) if isinstance(v, str) else v

def android_layer(l, ind):
    p = '\t' * ind
    if isinstance(l, G):
        out = f'{p}<group'
        if l.t != (0, 0): out += f' android:translateX="{l.t[0]:g}" android:translateY="{l.t[1]:g}"'
        if l.s != 1.0: out += f' android:scaleX="{l.s:g}" android:scaleY="{l.s:g}" android:pivotX="0" android:pivotY="0"'
        out += '>\n'
        if l.clip: out += f'{p}\t<clip-path android:pathData="{l.clip}" />\n'
        for k in l.kids: out += android_layer(k, ind + 1)
        return out + f'{p}</group>\n'
    attrs = [f'android:pathData="{l.d}"']
    inner = ''
    def paint(name, v, alpha_attr, alpha):
        nonlocal inner
        if isinstance(v, Grad):
            inner += f'{p}\t<aapt:attr name="android:{name}">\n{p}\t\t<gradient '
            if v.kind == 'lin':
                x1, y1, x2, y2 = v.a
                inner += f'android:type="linear" android:startX="{x1:g}" android:startY="{y1:g}" android:endX="{x2:g}" android:endY="{y2:g}">\n'
            else:
                cx, cy, r = v.a
                inner += f'android:type="radial" android:centerX="{cx:g}" android:centerY="{cy:g}" android:gradientRadius="{r:g}">\n'
            for st in v.stops:
                off, col = st[0], st[1]; a = st[2] if len(st) > 2 else 1.0
                inner += f'{p}\t\t\t<item android:offset="{off:g}" android:color="{_argb(col, a)}" />\n'
            inner += f'{p}\t\t</gradient>\n{p}\t</aapt:attr>\n'
            if alpha != 1.0: attrs.append(f'android:{alpha_attr}="{alpha:g}"')
        else:
            c, a = _color(v)
            attrs.append(f'android:{name}="{_argb(c, a * alpha)}"')
    if l.fill is not None: paint('fillColor', l.fill, 'fillAlpha', l.fa)
    if l.stroke is not None:
        paint('strokeColor', l.stroke, 'strokeAlpha', l.sa)
        attrs.append(f'android:strokeWidth="{l.sw:g}"')
        if l.cap != 'butt': attrs.append(f'android:strokeLineCap="{l.cap}"')
        if l.join != 'miter': attrs.append(f'android:strokeLineJoin="{l.join}"')
    if l.eo: attrs.append('android:fillType="evenOdd"')
    head = f'{p}<path\n' + ''.join(f'{p}\t{a}\n' for a in attrs).rstrip('\n')
    if inner: return head + '>\n' + inner + f'{p}</path>\n'
    return head + ' />\n'

def svg_defs_and_layer(l, idc):
    defs = ''
    def grad(v):
        nonlocal defs
        idc[0] += 1; gid = f'g{idc[0]}'
        stops = ''.join(f'<stop offset="{s[0]:g}" stop-color="{s[1]}" stop-opacity="{s[2] if len(s) > 2 else 1}"/>' for s in v.stops)
        if v.kind == 'lin':
            x1, y1, x2, y2 = v.a
            defs += f'<linearGradient id="{gid}" gradientUnits="userSpaceOnUse" x1="{x1:g}" y1="{y1:g}" x2="{x2:g}" y2="{y2:g}">{stops}</linearGradient>'
        else:
            cx, cy, r = v.a
            defs += f'<radialGradient id="{gid}" gradientUnits="userSpaceOnUse" cx="{cx:g}" cy="{cy:g}" r="{r:g}">{stops}</radialGradient>'
        return f'url(#{gid})'
    if isinstance(l, G):
        cid = ''
        body = ''
        if l.clip:
            idc[0] += 1; cid = f'c{idc[0]}'
            defs += f'<clipPath id="{cid}"><path d="{l.clip}"/></clipPath>'
        for k in l.kids:
            d2, b2 = svg_defs_and_layer(k, idc); defs += d2; body += b2
        tf = f'translate({l.t[0]:g} {l.t[1]:g}) scale({l.s:g})'
        inner = f'<g transform="{tf}"' + (f' clip-path="url(#{cid})"' if cid else '') + f'>{body}</g>'
        return defs, inner
    f = 'none'; s = 'none'; extra = ''
    if l.fill is not None:
        if isinstance(l.fill, Grad): f = grad(l.fill)
        else:
            c, a = _color(l.fill); f = c; extra += f' fill-opacity="{a * l.fa:g}"'
        if l.fa != 1.0 and isinstance(l.fill, Grad): extra += f' fill-opacity="{l.fa:g}"'
    if l.stroke is not None:
        if isinstance(l.stroke, Grad): s = grad(l.stroke)
        else:
            c, a = _color(l.stroke); s = c; extra += f' stroke-opacity="{a * l.sa:g}"'
        extra += f' stroke-width="{l.sw:g}" stroke-linecap="{l.cap if l.cap != "butt" else "butt"}" stroke-linejoin="{l.join if l.join != "miter" else "miter"}"'
    if l.eo: extra += ' fill-rule="evenodd"'
    return defs, f'<path d="{l.d}" fill="{f}" stroke="{s}"{extra}/>'
