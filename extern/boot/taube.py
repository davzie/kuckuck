"""Startanimation fuer das MP02: Ein Punkt waechst, wird zur Taube, sie fliegt von rechts nach links aus dem Bild. Sie ist frei.
Eigene Zeichnung (keine Punkt-Grafik), rein weiss auf schwarz. 320x240, 30 fps; Ton aus dem Original-Teil 1.
part0: ein Punkt waechst (0,6 s) · part1: Flug mit Gurren (3,8 s) · part2: Ruhe bis Android bereit (Schleife) · part3: Ausblenden.
Aufruf: python3 taube.py <ausgabeordner> <entpacktes Original>   (optional 3. Argument: Kontaktbogen als PNG)
Die Zeichnung (taube, pose, flug) steht gleichlautend in site/index.html (Canvas)."""
import math, os, sys, shutil, cairocffi as cairo

W, H, BG = 320, 240, (0, 0, 0)
OUT = sys.argv[1]
ORIG = sys.argv[2]  # entpacktes Original (fuer audio.wav)
BOGEN = sys.argv[3] if len(sys.argv) > 3 else None
PI = math.pi
sin, cos = math.sin, math.cos


def neu():
    s = cairo.ImageSurface(cairo.FORMAT_RGB24, W, H)
    c = cairo.Context(s)
    c.set_source_rgb(*BG); c.paint()
    return s, c


def weich(u):  # sanftes An- und Auslaufen, 0..1
    u = max(0.0, min(1.0, u))
    return u * u * (3 - 2 * u)


def quad(c, x0, y0, cx, cy, x, y):  # quadratische Kurve (wie quadraticCurveTo im Canvas)
    c.curve_to(x0 + 2 / 3 * (cx - x0), y0 + 2 / 3 * (cy - y0), x + 2 / 3 * (cx - x), y + 2 / 3 * (cy - y), x, y)


def pose(phase, gleiten=0.0):
    """Fluegelstellung. phase 0..1: 0 Fluegel oben, Abschlag bis 0.58 (lang, gestreckt), Aufschlag bis 1 (kurz, Hand geknickt).
    Gibt (Winkel Arm, Winkel Hand, Handlaenge 0..1, Hub des Koerpers) zurueck; Winkel in Grad, + = oben."""
    p = phase % 1.0
    AB = 0.58
    if p < AB:
        u = p / AB; e = (1 - cos(PI * u)) / 2
        arm = 74 - 126 * e
        hand = arm + 16 * sin(PI * u)            # Spitzen biegen sich im Abschlag nach oben
        lang = 1.0
        hub = -1.6 * sin(PI * u)                 # der Abschlag hebt den Koerper
    else:
        u = (p - AB) / (1 - AB); e = (1 - cos(PI * u)) / 2
        arm = -52 + 126 * e
        hand = arm - 32 * sin(PI * u) ** 0.8     # die Hand haengt im Aufschlag nach
        lang = 1 - 0.30 * sin(PI * u)            # und wird angezogen
        hub = 1.2 * sin(PI * u)
    g = gleiten                                  # Gleiten: Fluegel ruhig, leicht angehoben
    return arm + (52 - arm) * g, hand + (40 - hand) * g, lang + (1 - lang) * g, hub * (1 - g)


def fluegel(c, sx, sy, arm, hand, lang, k, vor=0.0):
    """Ein Fluegel, leicht von vorn gesehen: Arm (Schulter-Handgelenk) mit Armschwingen, Hand mit sieben gefaecherten
    Handschwingen. vor: Neigung nach vorn (hinterer Fluegel), damit beide oben ein V bilden."""
    ra, rh = arm * PI / 180, hand * PI / 180
    LA, LH = 23 * k, 42 * k * lang
    nx_ = 0.34 - vor
    ax, ay = LA * (nx_ * sin(ra) - 0.30 * cos(ra)), -LA * (sin(ra) - 0.25 * cos(ra))
    hx, hy = LH * ((nx_ + 0.22) * sin(rh) - 0.30 * cos(rh)), -LH * (sin(rh) - 0.25 * cos(rh))
    wx, wy = sx + ax, sy + ay                                     # Handgelenk
    d = 1 if hy < 0 else -1                                       # Drehsinn zur Hinterkante (Richtung Schwanz)
    q = min(1.0, abs(hy) / (0.45 * math.hypot(hx, hy) + 0.01))    # 0..1: wie breit der Fluegel gerade zu sehen ist (0 = von der Kante)
    rx, ry = sx + 25 * k, sy + 4 * k                              # Fluegelansatz hinten am Koerper
    c.move_to(sx - 2 * k, sy + 2 * k)
    quad(c, sx - 2 * k, sy + 2 * k, sx + ax * 0.5 - 4 * k, sy + ay * 0.5, wx - 2 * k, wy)   # Vorderkante Arm
    for i in range(7):                                            # Handschwingen
        a = d * q * (i * 10.5 - 4) * PI / 180; f = 1 - 0.02 * i - 0.014 * i * i
        tx, ty = wx + f * (hx * cos(a) - hy * sin(a)), wy + f * (hx * sin(a) + hy * cos(a))
        a2 = d * q * (i * 10.5 + 3) * PI / 180; f2 = f * 0.86
        ex, ey = wx + f2 * (hx * cos(a2) - hy * sin(a2)), wy + f2 * (hx * sin(a2) + hy * cos(a2))
        if i == 0:
            quad(c, wx - 2 * k, wy, wx + hx * 0.5 - 3.2 * k * q, wy + hy * 0.5, tx - 1.0 * k * q, ty)
        else:
            c.line_to(tx - 1.0 * k * q, ty)
        quad(c, tx - 1.0 * k * q, ty, tx + 1.8 * k * q, ty - d * 1.6 * k * q, ex + 2.4 * k * q, ey)
        c.line_to(ex, ey)
    hk, hl = wx + 19 * k, wy + 3 * k                              # Hinterkante am Handgelenk
    quad(c, ex, ey, (ex + hk) / 2 + 2 * k, (ey + hl) / 2 - d * 2 * k * q, hk, hl)
    for i in range(1, 4):                                         # Armschwingen: drei weiche Boegen zum Koerper
        x0, y0 = hk + (rx - hk) * (i - 1) / 3, hl + (ry - hl) * (i - 1) / 3
        x1, y1 = hk + (rx - hk) * i / 3, hl + (ry - hl) * i / 3
        quad(c, x0, y0, (x0 + x1) / 2 + 3 * k, (y0 + y1) / 2 + 0.8 * k, x1, y1)
    c.line_to(sx + 10 * k, sy + 8 * k)
    c.close_path(); c.fill()


def taube(c, x, y, s, phase, gleiten=0.0, bg=BG, alpha=1.0):
    """Taube im Profil, Kopf links, Mitte bei (x, y), Groesse s."""
    arm, hand, lang, hub = pose(phase, gleiten)
    arm2, hand2, lang2, _ = pose(phase - 0.04, gleiten)           # der hintere Fluegel laeuft eine Spur nach
    c.save(); c.translate(x, y + hub * s); c.scale(s, s)
    c.rotate((-4 + 2.0 * hub) * PI / 180)                         # leicht aufgerichtet, nickt mit dem Schlag
    c.set_source_rgba(1, 1, 1, alpha)
    fluegel(c, -4, -9, arm2 * 0.9, hand2 * 0.9, lang2, 0.9, 0.42)  # hinterer Fluegel
    # Schwanz: sechs Federn, im Flug gefaechert
    sp = 1 + 0.08 * hub
    c.move_to(17, -5)
    for i in range(6):
        a = (-15 + i * 7.2 * sp) * PI / 180; L = 28 - 0.9 * abs(i - 2.5)
        tx, ty = 18 + L * cos(a), L * sin(a)
        a2 = a + 3.6 * sp * PI / 180
        c.line_to(tx - 1.6, ty - 1.5); quad(c, tx - 1.6, ty - 1.5, tx + 1.2, ty, tx - 0.8, ty + 1.8)
        if i < 5: c.line_to(18 + (L - 3.2) * cos(a2), (L - 3.2) * sin(a2))
    c.line_to(17, 6); c.close_path(); c.fill()
    # Koerper: runde Brust, gewoelbter Ruecken, zum Schwanz hin schmal
    c.move_to(-23, -13)
    c.curve_to(-14, -17, 0, -15, 10, -11)
    c.curve_to(16, -8.5, 20, -6.5, 24, -5)
    c.line_to(24, 5.5)
    c.curve_to(17, 9, 8, 12.3, -3, 12.3)
    c.curve_to(-14, 12.3, -24, 9.5, -26, 1)
    c.curve_to(-27.5, -4, -27, -9, -23, -13)
    c.close_path(); c.fill()
    # kleiner Kopf, kurzer Schnabel
    c.arc(-27.6, -11.6, 5.8, 0, 2 * PI); c.fill()
    c.move_to(-31.6, -14.6); c.curve_to(-34.4, -13.6, -37, -12, -38.8, -9.8)
    c.curve_to(-36.8, -9.5, -34.6, -8.8, -32.6, -7.8); c.close_path(); c.fill()
    # Auge (Hintergrundfarbe)
    c.set_source_rgba(bg[0], bg[1], bg[2], alpha); c.arc(-29.8, -12.7, 1.05, 0, 2 * PI); c.fill()
    c.set_source_rgba(1, 1, 1, alpha)
    fluegel(c, -6, -7, arm, hand, lang, 1.0)                      # vorderer Fluegel
    c.restore()


NFLUG = 114  # Bilder in part1


def flug(i):
    """Bild i von part1 -> None (noch Punkt) oder (x, y, Groesse, Phase, Gleiten)."""
    t = i / (NFLUG - 1)
    if t < 0.12:
        return None
    u = (t - 0.12) / 0.88                          # 0 rechts ausserhalb, 1 links ausserhalb
    e = 0.62 * u + 0.38 * weich(u)                 # ruhiger Zug, sanft an- und auslaufend
    x = W + 80 - (W + 170) * e
    g = weich((u - 0.40) / 0.08) * (1 - weich((u - 0.56) / 0.08))   # kurzes Gleiten in der Mitte
    # Bahn: steigt, sinkt im Gleiten ein wenig, steigt wieder
    y = H / 2 + 16 - 24 * weich(u) + 7 * sin(u * 2 * PI * 1.1 + 0.6) + 5 * g
    phase = (i - 0.12 * (NFLUG - 1)) * 0.118       # gut 3,5 Schlaege pro Sekunde
    return x, y, 1.7 - 0.3 * u, phase, g


def speichern(s, teil, n):
    d = os.path.join(OUT, teil); os.makedirs(d, exist_ok=True)
    s.write_to_png(os.path.join(d, "%05d.png" % n))


def punkt(c, x, y, r, a=1.0):
    c.set_source_rgba(1, 1, 1, a); c.arc(x, y, r, 0, 2 * PI); c.fill()


def bild_flug(c, i):
    f = flug(i)
    if f is None:  # Punkt zieht nach rechts an den Rand, wird kleiner
        u = (i / (NFLUG - 1)) / 0.12
        punkt(c, W / 2 + (W / 2 + 10) * u * u, H / 2, 6 * (1 - u) + 0.5)
    else:
        taube(c, *f)


if __name__ == "__main__":
    shutil.rmtree(OUT, ignore_errors=True); os.makedirs(OUT)
    # part0: Punkt waechst in der Mitte (18 Bilder)
    for i in range(18):
        s, c = neu(); punkt(c, W / 2, H / 2, 1 + 5 * (i / 17) ** 0.6); speichern(s, "part0", i)
    # part1: der Punkt wird zur Taube, die nach links davonfliegt (114 Bilder, Ton liegt hier)
    for i in range(NFLUG):
        s, c = neu(); bild_flug(c, i); speichern(s, "part1", i)
    # part2: Ruhe (Schleife, bis Android bereit ist): ganz leise atmender Punkt unten
    for i in range(60):
        s, c = neu(); punkt(c, W / 2, H - 28, 2.5, 0.25 + 0.2 * sin(i / 60 * 2 * PI)); speichern(s, "part2", i)
    # part3: ausblenden
    for i in range(10):
        s, c = neu(); punkt(c, W / 2, H - 28, 2.5, 0.25 * (1 - i / 9)); speichern(s, "part3", i)
    shutil.copy(os.path.join(ORIG, "part1", "audio.wav"), os.path.join(OUT, "part1", "audio.wav"))
    with open(os.path.join(OUT, "desc.txt"), "w") as f:
        f.write("320 240 30\nc 1 0 part0\nc 1 0 part1\nc 0 0 part2\nc 1 0 part3\n")
    if BOGEN:
        # Kontaktbogen: ein Fluegelschlag gross (12 Stellungen), dasselbe ins Gleiten uebergehend, dann jedes 3. Bild des Flugs
        n = 12; flugb = list(range(14, NFLUG, 3)); sp = 8; zl = (len(flugb) + sp - 1) // sp
        s = cairo.ImageSurface(cairo.FORMAT_RGB24, n * 160, 420 + zl * 150)
        c = cairo.Context(s); c.set_source_rgb(0, 0, 0); c.paint()
        for j in range(n):
            taube(c, 85 + j * 160, 120, 1.6, j / n)
            taube(c, 85 + j * 160, 330, 1.6, j / n, j / (n - 1))
        for j, i in enumerate(flugb):
            c.save(); c.translate((j % sp) * 240, 420 + (j // sp) * 150); c.scale(0.625, 0.625)
            c.rectangle(0, 0, W, H); c.clip(); c.set_source_rgb(0.2, 0.2, 0.2); c.rectangle(0, 0, W, H); c.stroke()
            bild_flug(c, i); c.restore()
        s.write_to_png(BOGEN)
    print("ok", OUT)
