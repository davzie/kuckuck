"""Bahntickets aus Apple Mail auf den eigenen Server legen; die App „Tickets“ holt sie dort ab.

Liest nur, ändert nichts in Mail. Liegt auf dem Mac neben mail.py (Zugriff auf Apple Mail) und läuft mit
dem Eingang alle 15 Minuten. Übertragen werden nur PDFs, deren Name mit „Ticket_<Auftrag>_<Reisetag>“
beginnt, also Fahrkarten, keine Rechnungen. Dazu alle PDFs aus ~/Documents/MP02-Tickets, etwa die BahnCard.

    python3 tickets_aus_mail.py --probe     zeigt nur, was übertragen würde
"""
import base64
import datetime
import glob
import hashlib
import json
import os
import re
import sys
import time
import unicodedata
import urllib.parse
import urllib.request

import mail

API = "https://moritzschlenstedt.de/mp02/api.php"
SCHLUESSEL = os.path.expanduser("~/Projects/mp02/overlay/tools/mp02_token")
ORDNER = os.path.expanduser("~/Documents/MP02-Tickets")
STATUS = os.path.expanduser("~/.mempalace/tickets_status.json")
TICKET = re.compile(r"^Ticket_\d+_(\d\d)\.(\d\d)\.(\d{4})\w*\.pdf$", re.I)
TAGE = 370           # so weit zurück kann eine Buchung liegen
ABSTAND = 6 * 3600   # so oft wird auch ohne neue Tickets mit dem Server verglichen


def reisetag(name):
    t = TICKET.match(name)
    return datetime.date(int(t[3]), int(t[2]), int(t[1])) if t else None


def aus_mails(heute=None):
    """{Dateiname: Mail-Nummer} der Fahrkarten ab heute; die neueste Mail gilt."""
    heute = heute or datetime.date.today()
    funde = {}
    for m in mail.suchen("bahn", tage=TAGE, limit=5000):
        if not re.search(r"@([\w-]+\.)*(bahn\.de|deutschebahn\.com)$", m["adresse"], re.I):
            continue
        for name in mail.anhang_namen(m["id"]):
            tag = reisetag(name or "")
            if tag and tag >= heute:
                funde.setdefault(name, m["id"])
    return funde


def aus_ordner():
    funde = {}
    for p in glob.glob(os.path.join(ORDNER, "*.[pP][dD][fF]")):
        umlaute = str.maketrans({"ä": "ae", "ö": "oe", "ü": "ue", "Ä": "Ae", "Ö": "Oe", "Ü": "Ue", "ß": "ss"})
        name = unicodedata.normalize("NFC", os.path.basename(p)[:-4]).translate(umlaute)
        funde[(re.sub(r"[^A-Za-z0-9 ._-]", "", name).strip(" ._-")[:100] or "Ticket") + ".pdf"] = p
    return funde


def ruf(**form):
    kopf = {"X-Token": open(SCHLUESSEL).read().strip()}
    daten = urllib.parse.urlencode(form).encode()
    with urllib.request.urlopen(urllib.request.Request(API, daten, kopf), timeout=60) as r:
        return json.loads(r.read())


def lesen(mid, name):
    return next((d for n, d in mail.pdf_anhaenge(mid) if n == name), None)


def abgleichen(log=print):
    mails, ordner = aus_mails(), aus_ordner()
    stand = json.dumps([sorted(mails.items()), sorted((n, os.path.getmtime(p)) for n, p in ordner.items())])
    try:
        s = json.load(open(STATUS))
    except (OSError, ValueError):
        s = {}
    if s.get("stand") == stand and time.time() - s.get("zeit", 0) < ABSTAND:
        return
    da = {t["name"]: t["summe"] for t in ruf(a="ticket_liste")["tickets"]}
    fehlt = False
    for name, quelle in {**mails, **ordner}.items():
        pdf = open(quelle, "rb").read() if name in ordner else lesen(quelle, name)
        if not pdf:  # Mail hat den Anhang noch nicht geladen: beim nächsten Mal
            log(f"Ticket {name}: Anhang noch nicht geladen")
            fehlt = True
        elif da.get(name) != hashlib.sha1(pdf).hexdigest():
            ruf(a="ticket_neu", name=name, pdf=base64.b64encode(pdf).decode())
            log(f"Ticket fürs MP02 bereitgelegt: {name}")
    if not fehlt:
        json.dump({"stand": stand, "zeit": time.time()}, open(STATUS, "w"))


if __name__ == "__main__":
    if "--probe" in sys.argv:
        for name, mid in aus_mails().items():
            pdf = lesen(mid, name)
            print(name, f"{len(pdf)} Bytes" if pdf else "Anhang nicht geladen")
        print("Ordner:", ", ".join(aus_ordner()) or "leer")
    else:
        abgleichen()
