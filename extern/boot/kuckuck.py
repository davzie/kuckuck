"""Startbild von kuckuck fuer das MP02: Die Eule sitzt auf dem Ast, darunter steht "kuckuck". Mit dem ersten Bild
beginnt der Ruf (zwei Toene, zweimal); zu jedem Ton hebt sie die Fluegel. Danach sieht sie sich um und zwinkert.
Zeichnung, Schriftzug und der beiliegende Ton sind eigene Arbeit - nichts von Punkt, darf verteilt werden.
Die Zeiten folgen Punkts Klingelton "Koko": sys/startbild.sh setzt beim Einbau diesen Ton vom EIGENEN Telefon ein
(er liegt dort ohnehin); der eigene Ruf hier ist nur der Ersatz, falls das nicht geht.
Rein weiss auf schwarz, 320x240, 30 Bilder pro Sekunde.

part0: Ruf, Fluegelschlag, Umsehen, Zwinkern (4 s, einmal; der Ton liegt hier und startet mit dem ersten Bild)
part1: Eule sitzt still und blinzelt (Schleife, bis Android bereit ist) - part2: Ausblenden.

Aufruf: python3 kuckuck.py <ausgabeordner>   (optional 2. Argument: Kontaktbogen als PNG)
Braucht: Python 3 mit pycairo oder cairocffi. Die Zeichnung steht gleichlautend in site/index.html (Canvas).
"""
import math, os, sys, shutil, struct, wave, random
try:
    import cairocffi as cairo
except ImportError:
    import cairo

W, H, BG = 320, 240, (0, 0, 0)
OUT = sys.argv[1]
BOGEN = sys.argv[2] if len(sys.argv) > 2 else None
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


# ---------- Eule: das Zeichen von kuckuck (gleichlautend mit kuckuck.svg, dort im 240er-Raster) ----------
ES, EX, EY = 0.58, 90.4, 52.5          # Massstab und Ursprung des 240er-Rasters auf dem Bildschirm
KOPF0 = math.atan2(-15.58 / 34, 32 / 36)   # Beginn des Kopfbogens (Ellipse 36 x 34 um 120 / 81,58)

def eule(c, fl=0.0, blick=0.0, zu_r=0.0, zu_l=0.0):
    """fl 0..1: Fluegel gehoben - blick -1..1: Gesicht nach links..rechts - zu_r / zu_l 0..1: Auge geschlossen."""
    c.save(); c.translate(EX, EY); c.scale(ES, ES)
    c.set_line_width(3); c.set_line_cap(cairo.LINE_CAP_ROUND); c.set_line_join(cairo.LINE_JOIN_ROUND)
    def strich():
        c.set_source_rgb(1, 1, 1); c.stroke()
    def flaeche():
        c.set_source_rgb(*BG); c.fill_preserve(); strich()
    c.move_to(52, 196); c.line_to(188, 196); strich()                      # Ast
    for x in (108, 132):
        c.move_to(x, 186); c.line_to(x, 196); strich()                     # Fuesse
    c.save(); c.translate(120, 138); c.scale(42, 50); c.arc(0, 0, 1, 0, 2 * PI); c.restore(); flaeche()   # Koerper
    for v, ox in ((1, 82), (-1, 158)):                                     # Fluegel, drehen um die Schulter
        c.save(); c.translate(ox, 116); c.rotate(v * fl * 42 * PI / 180)
        c.move_to(0, 0); c.rel_curve_to(-20 * v, 22, -22 * v, 48, -8 * v, 66); c.rel_curve_to(10 * v, -20, 14 * v, -40, 8 * v, -66)
        c.close_path(); c.restore(); flaeche()
    c.move_to(88, 66); c.line_to(96, 44); c.line_to(110, 56); c.line_to(130, 56); c.line_to(144, 44); c.line_to(152, 66)   # Kopf mit Ohren
    c.save(); c.translate(120, 81.58); c.scale(36, 34); c.arc(0, 0, 1, KOPF0, PI - KOPF0); c.restore(); c.close_path(); flaeche()
    dx = blick * (7 if blick > 0 else 11)
    for ex, zu in ((105, zu_l), (135, zu_r)):                              # Augen
        for r, voll in ((10, False), (3.2, True)):
            c.save(); c.translate(ex + dx, 80); c.scale(1, 1 - 0.92 * zu); c.arc(0, 0, r, 0, 2 * PI); c.restore()
            if voll:
                c.set_source_rgb(1, 1, 1); c.fill()
            else:
                strich()
    c.move_to(115 + dx, 93); c.rel_line_to(5, 8); c.rel_line_to(5, -8); strich()   # Schnabel
    c.restore()

# ---------- Schriftzug "kuckuck": eigene Strichbuchstaben (k, u, c), kleingeschrieben, in der Linie der Eule ----------
WX, WY, WS = 11.0, 207.0, 1.7          # x-Hoehe, Grundlinie, Strichstaerke
def wort(c):
    X = WX; A = X * 1.55; luft = X * 0.42
    breite = {"k": X * 0.62, "u": X * 0.72, "c": X / 2 * (1 + cos(48 * PI / 180))}
    text = "kuckuck"
    x = W / 2 - (sum(breite[b] for b in text) + luft * (len(text) - 1)) / 2
    y = WY
    for b in text:
        w = breite[b]
        if b == "k":
            c.move_to(x, y - A); c.line_to(x, y)
            c.move_to(x + w, y - X); c.line_to(x, y - 0.36 * X)
            c.move_to(x + 0.36 * w, y - 0.59 * X); c.line_to(x + w, y)
        elif b == "u":
            r = w / 2
            c.move_to(x, y - X); c.line_to(x, y - r); c.arc_negative(x + r, y - r, r, PI, 0); c.line_to(x + w, y - X)
        else:
            c.new_sub_path(); c.arc(x + X / 2, y - X / 2, X / 2, 48 * PI / 180, 312 * PI / 180)
        x += w + luft
    c.set_line_width(WS); c.set_line_cap(cairo.LINE_CAP_ROUND); c.set_line_join(cairo.LINE_JOIN_ROUND)
    c.set_source_rgb(1, 1, 1); c.stroke()

# ---------- Ablauf (Zeiten in Sekunden, gleichlautend mit dem Ton unten) ----------
FPS = 30
N0, N1, N2 = 120, 90, 10               # Bilder in part0, part1, part2
RUF = ((0.06, 0.16, 1.0), (0.34, 0.20, 1.0), (1.56, 0.16, 0.85), (1.84, 0.20, 0.85))   # Beginn, Dauer, Staerke je Ton (wie in "Koko")

def schlag(t):
    """Fluegel 0..1: zu jedem Ton einmal heben."""
    return max(k * weich((t - a) / 0.08) * (1 - weich((t - a - d) / 0.14)) for a, d, k in RUF)

def blick(t):
    """Nach dem Ruf: einmal nach links sehen, einmal nach rechts."""
    return -weich((t - 2.4) / 0.25) * (1 - weich((t - 2.85) / 0.2)) + weich((t - 3.0) / 0.2) * (1 - weich((t - 3.35) / 0.2))

def bild(c, f):
    """Bild f des ganzen Ablaufs: part0 (0..N0-1), dann die Schleife part1, dann part2."""
    c.set_source_rgb(*BG); c.paint()
    if f < N0:
        t = f / FPS
        zw = sin(PI * (t - 3.6) / 0.2) if 3.6 < t < 3.8 else 0.0
        eule(c, schlag(t), blick(t), zw, 0.0); wort(c)
        return
    f -= N0
    if f < N1:
        z = sin(PI * (f - 60) / 6) if 60 <= f < 66 else 0.0
        eule(c, 0, 0, z, z); wort(c)
        return
    f -= N1
    eule(c); wort(c)
    c.set_source_rgba(*BG, weich((f + 1) / N2)); c.paint()

# ---------- Ersatzton: eigener Kuckucksruf, zwei Toene (fallende kleine Terz), zweimal ----------
RATE = 44100                           # wie Punkts Original: 44,1 kHz, 16 Bit, ein Kanal
def ruf(pfad, dauer=2.6):
    n = int(dauer * RATE); roh = [0.0] * n
    rnd = random.Random(2); tief = 0.0
    for i, (a, d, k) in enumerate(RUF):
        hz = 659.26 if i % 2 == 0 else 554.37      # e'' - cis''
        ph = 0.0
        for j in range(int((d + 0.30) * RATE)):
            tt = j / RATE
            ph += 2 * PI * hz * (1 - 0.02 * math.exp(-tt / 0.025)) / RATE      # setzt eine Spur zu tief an
            h = min(1.0, tt / 0.03) * (1.0 if tt < d else math.exp(-(tt - d) / 0.05)) * (0.85 + 0.15 * math.exp(-tt / 0.15))
            tief += 0.2 * (rnd.uniform(-1, 1) - tief)                        # etwas Luft im Ton
            m = int(a * RATE) + j
            if m < n:
                roh[m] += 0.55 * k * h * (sin(ph) + 0.10 * sin(2 * ph) + 0.08 * sin(3 * ph) + 0.04 * tief)
    aus = roh[:]
    for ms, g in ((43, 0.18), (71, 0.13), (113, 0.09), (167, 0.06)):          # leiser Nachhall
        v = int(ms / 1000 * RATE)
        for m in range(v, n):
            aus[m] += g * roh[m - v]
    spitze = max(abs(x) for x in aus)
    with wave.open(pfad, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(x / spitze * 0.7 * 32767)) for x in aus))

def speichern(s, teil, n):
    d = os.path.join(OUT, teil); os.makedirs(d, exist_ok=True)
    s.write_to_png(os.path.join(d, "%05d.png" % n))

if __name__ == "__main__":
    shutil.rmtree(OUT, ignore_errors=True); os.makedirs(OUT)
    for f in range(N0 + N1 + N2):
        s, c = neu(); bild(c, f)
        if f < N0: speichern(s, "part0", f)
        elif f < N0 + N1: speichern(s, "part1", f - N0)
        else: speichern(s, "part2", f - N0 - N1)
    ruf(os.path.join(OUT, "part0", "audio.wav"))
    with open(os.path.join(OUT, "desc.txt"), "w") as f:
        f.write("320 240 30\nc 1 0 part0\nc 0 0 part1\nc 1 0 part2\n")
    if BOGEN:   # Kontaktbogen: jedes 8. Bild von part0, dazu Blinzeln und Ausblenden
        bilder = list(range(0, N0, 5)) + [N0 + 62, N0 + N1 + 4]; sp = 6; zl = (len(bilder) + sp - 1) // sp
        s = cairo.ImageSurface(cairo.FORMAT_RGB24, sp * (W + 4), zl * (H + 4))
        c = cairo.Context(s); c.set_source_rgb(0.25, 0.25, 0.25); c.paint()
        for j, f in enumerate(bilder):
            c.save(); c.translate((j % sp) * (W + 4) + 2, (j // sp) * (H + 4) + 2); c.rectangle(0, 0, W, H); c.clip(); bild(c, f); c.restore()
        s.write_to_png(BOGEN)
    print("ok", OUT)
