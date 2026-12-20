"""Made-up demo wallets (Serbian and English) for the Play screenshots, as KodoPocket backup files.

  python3 play/screenshots/make_demo.py <folder>
  adb push <folder>/KodoPocket-demo-sr.json <folder>/KodoPocket-demo-en.json /sdcard/Download/

Then in the app: Settings > Backup, export and import > Import from a file > Replace all. Every name,
number and store is invented; the bank card is the well-known Visa test number.
"""
import json, uuid, sys

def ean13(base12):
    s = sum(int(d) * (3 if i % 2 else 1) for i, d in enumerate(base12))
    return base12 + str((10 - s % 10) % 10)

NOW = "2026-12-20T00:00:00Z"
def card(i, kind, title, color, code=None, fav=False, locked=False, holder=None, number=None, expiry=None, uses=0, last=None, note=None, reminders=None):
    return {
        "id": str(uuid.uuid5(uuid.NAMESPACE_DNS, f"demo-{title}-{i}")), "kind": kind, "title": title, "color": color,
        "code": code, "displayNumber": None, "holderName": holder, "documentNumber": number, "securityCode": None,
        "issuer": None, "note": note, "favorite": fav, "locked": locked,
        "expiry": {"date": expiry, "time": None} if expiry else None,
        "reminders": reminders or {"mode": "DEFAULT", "own": []}, "calendar": False, "sortIndex": i,
        "useCount": uses, "lastUsedAt": last, "createdAt": NOW, "updatedAt": NOW, "images": [],
    }

def wallet(lang):
    sr = lang == "sr"
    n = (lambda a, b: a if sr else b)
    cards = [
        card(0, "LOYALTY", n("Market Komšija", "Corner Market"), "#C62828", {"format": "EAN_13", "value": ean13("590123412345")}, fav=True, uses=41, last="2026-12-19T17:10:00Z"),
        card(1, "LOYALTY", n("Pekara Zrno", "Grain Bakery"), "#5D4037", {"format": "EAN_13", "value": ean13("860000123987")}, fav=True, uses=33, last="2026-12-19T08:05:00Z"),
        card(2, "LOYALTY", n("Apoteka Lipa", "Linden Pharmacy"), "#2E7D32", {"format": "CODE_128", "value": "LIPA-0042-7781"}, uses=12, last="2026-12-12T10:00:00Z"),
        card(3, "LOYALTY", n("Knjižara Slovo", "Book Nook"), "#1A2A4F", {"format": "EAN_13", "value": ean13("978860011223")}, uses=6),
        card(4, "LOYALTY", n("Teretana Puls", "Pulse Gym"), "#F57C00", {"format": "QR_CODE", "value": "PULS-MEMBER-20431"}, uses=28),
        card(5, "LOYALTY", n("Pumpa Kap", "Fuel Stop"), "#F2B705", {"format": "CODE_128", "value": "KAP7731905521"}, uses=9),
        card(6, "LOYALTY", n("Bioskop Kadar", "Frame Cinema"), "#AD1457", {"format": "QR_CODE", "value": "KADAR-CLUB-88120"}, uses=4),
        card(7, "LOYALTY", n("Drogerija Menta", "Mint Drugstore"), "#00838F", {"format": "EAN_13", "value": ean13("400638199912")}, uses=15),
        card(8, "OTHER", n("Gradska biblioteka", "City Library"), "#6A2C8C", {"format": "CODE_39", "value": "BG204517"}, uses=2),
        card(9, "PASSPORT", n("Pasoš", "Passport"), "#C62828", holder=n("Ana Marković", "Anna Mark"), number="008765432", expiry="2027-02-10", uses=3),
        card(10, "ID_CARD", n("Lična karta", "ID card"), "#00838F", holder=n("Ana Marković", "Anna Mark"), number="009876543", expiry="2031-03-14", uses=2),
        card(11, "DRIVING_LICENSE", n("Vozačka dozvola", "Driving licence"), "#AD1457", holder=n("Ana Marković", "Anna Mark"), number="004455667", expiry="2033-09-01", uses=1),
        card(12, "HEALTH_CARD", n("Zdravstvena kartica", "Health card"), "#0B4EA2", holder=n("Ana Marković", "Anna Mark"), number="10293847561", expiry="2027-06-30", uses=1),
        card(13, "BANK_CARD", "Visa", "#1A2A4F", locked=True, holder="ANA MARKOVIC" if sr else "ANNA MARK", number="4111111111111111", expiry="2029-08-31", uses=5),
    ]
    return {
        "format": "kodopocket-backup", "version": 1, "exportedAt": NOW, "appVersion": "0.1.0", "encrypted": False,
        "settings": {"reminderTime": "09:00", "defaultReminders": ["2M", "1W", "1D"], "theme": "light", "cardOrder": "mostUsed", "fullBrightness": True},
        "cards": cards,
    }

for lang in ("sr", "en"):
    with open(f"{sys.argv[1]}/KodoPocket-demo-{lang}.json", "w", encoding="utf-8") as f:
        json.dump(wallet(lang), f, ensure_ascii=False, indent=1)
print("ok")
