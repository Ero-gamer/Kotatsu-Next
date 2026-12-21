from lib import *

HEAD = "M120 300 C120 240 124 190 132 128 L214 196 C240 190 272 190 298 196 L380 128 C388 190 392 240 392 300 C392 392 330 428 256 428 C182 428 120 392 120 300 Z"
NOSE = "M243 352 L269 352 L256 369 Z"
RB = lambda x1=120, y1=128, x2=392, y2=428: LG(x1, y1, x2, y2, [(0, '#2f6bff'), (.5, '#19d36b'), (1, '#ff8a1f')])
RBH = lambda x1, x2: LG(x1, 0, x2, 0, [(0, '#2f6bff'), (.5, '#19d36b'), (1, '#ff8a1f')])
GR = LG(0, 128, 0, 428, [(0, '#52ee82'), (1, '#0c9440')])
GRD = LG(118, 112, 394, 410, [(0, '#5cf08a'), (1, '#0b8f3f')])
EYE = '#0d2a18'

def eyes(c=EYE, hi=True):
    out = [L(ellipse_d(212, 312, 24, 29), c), L(ellipse_d(300, 312, 24, 29), c)]
    if hi: out += [L(ellipse_d(220, 301, 8, 8), '#ffffff', fa=.9), L(ellipse_d(308, 301, 8, 8), '#ffffff', fa=.9)]
    out.append(L(NOSE, c)); return out
def eye_geom():
    return U(ELL(212, 312, 24, 29), ELL(300, 312, 24, 29), PG(NOSE))
def head_geom(): return PG(HEAD)
def chev(c, w=26, dy=0):
    return [L(f"M186 {292+dy} L226 {324+dy} L186 {356+dy}", stroke=c, sw=w, cap='round', join='round'),
            L(f"M262 {292+dy} L302 {324+dy} L262 {356+dy}", stroke=c, sw=w, cap='round', join='round')]
def chev_geom(w=26, dy=0):
    return U(LINE(f"M186 {292+dy} L226 {324+dy} L186 {356+dy}", w), LINE(f"M262 {292+dy} L302 {324+dy} L262 {356+dy}", w))
def inner_ears(c, a): return L("M150 186 L194 220 L152 238 Z M362 186 L318 220 L360 238 Z", c, fa=a)

# ---------------- backgrounds (108 viewport) ----------------
def bg_rect(fill): return [L(rect_d(0, 0, 108, 108), fill)]
BGD = lambda: bg_rect(RG(54, 32, 92, [(0, '#2d313b'), (1, '#121317')]))
BGN = lambda: bg_rect(LG(0, 0, 108, 108, [(0, '#1d2b6b'), (1, '#0c0f24')]))
BGG = lambda: bg_rect(LG(0, 0, 108, 108, [(0, '#2bea8e'), (1, '#0a6f86')]))
BGFLAT = lambda: bg_rect('#0e0f13')
def BGGLASS():
    return (bg_rect('#0d0f14') +
            bg_rect(RG(27, 30, 46, [(0, '#2f6bff', .95), (1, '#2f6bff', 0)])) +
            bg_rect(RG(84, 42, 44, [(0, '#19d36b', .95), (1, '#19d36b', 0)])) +
            bg_rect(RG(57, 93, 48, [(0, '#ff8a1f', .95), (1, '#ff8a1f', 0)])))

D = {}  # id -> dict(name, fg(theme), mono(), bg(), bbox)

# 1 faceted
def d1(theme):
    tris = [((256,320),(120,300),(132,128),"#44d874"),((256,320),(132,128),(214,196),"#2fc062"),((256,320),(214,196),(298,196),"#52ee82"),
            ((256,320),(298,196),(380,128),"#2fc062"),((256,320),(380,128),(392,300),"#3bd06b"),((256,320),(392,300),(330,428),"#119a45"),
            ((256,320),(330,428),(182,428),"#0e8a3d"),((256,320),(182,428),(120,300),"#1aa84d")]
    f = [L(f"M{a[0]} {a[1]} L{b[0]} {b[1]} L{c[0]} {c[1]} Z", col, stroke=col, sw=1) for a, b, c, col in tris]
    return [G(f, clip=HEAD), L(HEAD, stroke=RB(), sw=7, join='round', sa=.9)] + eyes()
D[1] = dict(name='Faceted', fg=d1, mono=lambda: head_geom().difference(eye_geom()), bg=BGD)

# 2 N cut-out
N2 = "M196 382 L196 252 L226 252 L284 328 L284 252 L316 252 L316 382 L286 382 L228 306 L228 382 Z"
def d2(theme):
    return [L(HEAD, GR, stroke=GR, sw=10, join='round'), L(N2, '#101216'),
            L(rrect_d(196, 402, 120, 10, 5), RBH(196, 316))]
D[2] = dict(name='N cut-out', fg=d2, mono=lambda: head_geom().difference(PG(N2)), bg=BGD)

# 3 neon line art
def d3(theme):
    st = RB()
    strokes = [("M120 300 C120 240 124 190 132 128 L214 196 C240 190 272 190 298 196 L380 128 C388 190 392 240 392 300 C392 392 330 428 256 428 C182 428 120 392 120 300 Z", 16),
               ("M196 300 Q212 278 228 300", 16), ("M284 300 Q300 278 316 300", 16), ("M244 346 L268 346 L256 360 Z", 16),
               ("M96 340 L56 332", 10), ("M96 372 L56 384", 10), ("M416 340 L456 332", 10), ("M416 372 L456 384", 10)]
    return [L(d, stroke=st, sw=w, cap='round', join='round') for d, w in strokes]
def m3():
    parts = [LINE(d, w) for d, w in [(HEAD, 16), ("M196 300 Q212 278 228 300", 16), ("M284 300 Q300 278 316 300", 16),
             ("M244 346 L268 346 L256 360 Z", 16), ("M96 340 L56 332", 10), ("M96 372 L56 384", 10), ("M416 340 L456 332", 10), ("M416 372 L456 384", 10)]]
    return U(*parts)
D[3] = dict(name='Neon lines', fg=d3, mono=m3, bg=BGD)

# 4 manga book (main)
BOOK = "M70 330 Q163 300 256 340 Q349 300 442 330 L442 440 Q349 410 256 450 Q163 410 70 440 Z"
SPINE = "M256 340 L256 450"
TXT = ["M110 360 Q170 345 226 366", "M110 384 Q170 370 226 390", "M286 366 Q342 345 402 360", "M286 390 Q342 370 402 384"]
MARK = "M256 340 L256 470 L272 456 L288 470 L288 344 Z"
def d4(theme):
    page = '#f4f6fb' if theme != 'light' else '#e9edf6'
    out = [G([L(HEAD, GR)] + eyes(), t=(0, -30)),
           L(BOOK, page, stroke='#b6bfd3' if theme == 'light' else None, sw=4, join='round'),
           L(SPINE, stroke='#cfd5e3', sw=5)]
    out += [L(t, stroke='#b8c0d4', sw=7, cap='round') for t in TXT]
    out.append(L(MARK, LG(0, 340, 0, 470, [(0, '#2f6bff'), (.5, '#19d36b'), (1, '#ff8a1f')])))
    return out
def m4():
    head = XF(head_geom(), 0, -30).difference(XF(eye_geom(), 0, -30))
    book = PG(BOOK)
    cat = head.difference(book.buffer(9))
    holes = U(LINE(SPINE, 7), *[LINE(t, 7) for t in TXT])
    return U(cat, book.difference(holes))
D[4] = dict(name='Manga book', fg=d4, mono=m4, bg=BGN)

# 5 N + page dots
N5 = "M118 410 L118 112 L196 176 L336 330 L336 176 L394 112 L394 410 L334 410 L334 382 L196 232 L196 410 Z"
def d5(theme):
    return [L(N5, GRD, stroke=GRD, sw=12, join='round')] + [L(ellipse_d(x, 452, 14, 14), RB(196, 0, 316, 0)) for x in (196, 256, 316)]
def m5(): return U(PG(N5).buffer(6, join_style=1), *[ELL(x, 452, 14, 14) for x in (196, 256, 316)])
D[5] = dict(name='N + dots', fg=d5, mono=m5, bg=BGN)

# 6 glass
CARD = (86, 86, 340, 340, 92)
def d6(theme):
    light = theme == 'light'
    card = L(rrect_d(*CARD), '#000000' if light else '#ffffff', stroke='#000000' if light else '#ffffff', sw=3, fa=.06 if light else .10, sa=.22 if light else .35)
    cat_fill = GR if light else '#ffffff'
    cat = G([L(HEAD, cat_fill, fa=.95)] + [L(ellipse_d(212, 312, 24, 29), EYE), L(ellipse_d(300, 312, 24, 29), EYE), L(NOSE, EYE)],
            t=(97.28, 89.64), s_=.62)
    return [card, cat]
def m6():
    ring = RR(*CARD).difference(RR(CARD[0] + 8, CARD[1] + 8, CARD[2] - 16, CARD[3] - 16, CARD[4] - 8))
    cat = XF(head_geom().difference(eye_geom()), 97.28, 89.64, .62)
    return U(ring, cat)
D[6] = dict(name='Glass', fg=d6, mono=m6, bg=BGGLASS)

# 7 rainbow gloss
def d7(theme):
    return [L(HEAD, RB(), stroke=RB(), sw=8, join='round'),
            G([L(ellipse_d(256, 215, 150, 60), LG(0, 155, 0, 275, [(0, '#ffffff', .35), (1, '#ffffff', 0)]))], clip=HEAD)] + eyes('#0b1b16')
D[7] = dict(name='Rainbow', fg=d7, mono=lambda: head_geom().difference(eye_geom()), bg=BGD)

# 8 dark cat, neon eyes
def d8(theme):
    if theme == 'dark':
        body = [L(HEAD, '#2b303a', stroke='#44e07f', sw=6, join='round', sa=.75)]; ie = ('#3b4150', .6)
    else:
        body = [L(HEAD, '#14161b', stroke='#14161b', sw=10, join='round')]; ie = ('#2b2f38', .55)
    return body + [inner_ears(*ie)] + chev(RB(186, 292, 302, 356), 26) + [L(NOSE.replace('352', '362').replace('369', '379'), RB(243, 362, 269, 379))]
NOSE8 = "M243 362 L269 362 L256 379 Z"
def d8b(theme):
    if theme == 'dark':
        body = [L(HEAD, '#2b303a', stroke='#44e07f', sw=6, join='round', sa=.75)]; ie = ('#3b4150', .6)
    else:
        body = [L(HEAD, '#14161b', stroke='#14161b', sw=10, join='round')]; ie = ('#2b2f38', .55)
    return body + [inner_ears(*ie)] + chev(RB(186, 292, 302, 356), 26) + [L(NOSE8, RB(243, 362, 269, 379))]
D[8] = dict(name='Night cat', fg=d8b, mono=lambda: head_geom().difference(U(chev_geom(26), PG(NOSE8))), bg=BGG)

# 9 eyes in the dark
SIL = "M96 700 L96 250 C96 220 100 170 110 118 L204 190 C236 182 276 182 308 190 L402 118 C412 170 416 220 416 250 L416 700 Z"
EL = "M122 330 Q186 262 238 330 Q186 382 122 330 Z"
ER = "M274 330 Q326 262 390 330 Q326 382 274 330 Z"
def d9(theme):
    sil = {'dark': '#1d2027', 'light': '#1b1d22', 'color': '#191b21'}[theme]
    return [L(SIL, sil), L(EL, RBH(122, 238)), L(ER, RBH(274, 390)),
            L(ellipse_d(180, 330, 13, 30), '#0b0c10'), L(ellipse_d(332, 330, 13, 30), '#0b0c10')]
D[9] = dict(name='Eyes', fg=d9, mono=lambda: PG(SIL).difference(U(PG(EL), PG(ER))), bg=BGFLAT, bbox=(96, 118, 416, 430))

# 10 page + dog-ear
CARDP = "M136 100 L376 100 L376 360 L306 430 L136 430 Z"
FLAP = "M376 360 L306 430 L306 360 Z"
def d10(theme):
    cc = '#e8ecf3' if theme == 'light' else '#262a33'
    cat = G([L(HEAD, GR)] + eyes(), t=(108.6, 106.3), s_=.56)
    return [L(CARDP, cc, stroke=cc, sw=28, join='round'), cat,
            L(FLAP, LG(306, 360, 376, 430, [(0, '#2f6bff'), (.5, '#19d36b'), (1, '#ff8a1f')]), stroke='#ffffff', sw=3, join='round', sa=.5)]
def m10():
    card = PG(CARDP)
    ring = card.buffer(14, join_style=1).difference(card.buffer(2, join_style=1))
    cat = XF(head_geom().difference(eye_geom()), 108.6, 106.3, .56)
    return U(ring, cat, PG(FLAP))
D[10] = dict(name='Page', fg=d10, mono=m10, bg=BGD)

# 11 hex badge
HEX = "M256 70 L420 163 L420 349 L256 442 L92 349 L92 163 Z"
def d11(theme):
    cat = G([L(HEAD, '#101216', stroke='#101216', sw=10, join='round')] + chev('#ffffff', 28) + [L(NOSE8, '#ffffff')], t=(112.64, 99.6), s_=.56)
    return [L(HEX, RB(92, 70, 420, 442), stroke=RB(92, 70, 420, 442), sw=26, join='round'), cat]
def m11():
    hexg = PG(HEX).buffer(13, join_style=1)
    cat_full = head_geom()
    inner = U(chev_geom(28), PG(NOSE8))
    g = hexg.difference(cat_full.buffer(5, join_style=1)).union(inner)
    return XF(g, 0, 0, 1.0)
D[11] = dict(name='Hex badge', fg=d11, mono=lambda: m11a(), bg=BGD)
def m11a():
    hexg = PG(HEX).buffer(13, join_style=1)
    # same cat transform as the coloured layer
    sc = lambda g: XF(g, 112.64, 99.6, .56)
    return hexg.difference(sc(head_geom())).union(sc(U(chev_geom(28), PG(NOSE8))))

# 12 chat bubble
BUB = "M112 172 L156 112 L216 160 Q256 150 296 160 L356 112 L400 172 L400 300 Q400 372 328 372 L250 372 L170 438 L186 372 L184 372 Q112 372 112 300 Z"
MOUTH = "M232 306 Q256 330 280 306"
def d12(theme):
    return [L(BUB, GR, stroke=GR, sw=10, join='round'), L(ellipse_d(206, 268, 20, 20), EYE), L(ellipse_d(306, 268, 20, 20), EYE),
            L(MOUTH, stroke=EYE, sw=12, cap='round')]
def m12():
    return PG(BUB).buffer(5, join_style=1).difference(U(ELL(206, 268, 20, 20), ELL(306, 268, 20, 20), LINE(MOUTH, 12)))
D[12] = dict(name='Chat bubble', fg=d12, mono=m12, bg=BGD)

def bbox_of(i):
    d = D[i]
    if 'bbox' in d: return d['bbox']
    return d['mono']().bounds
