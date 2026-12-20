"""Renders the Play Store graphics with headless Chromium, for each store language:
  listing/<lang>/images/icon.png                 512 x 512, from graphics/icon.svg
  listing/<lang>/images/featureGraphic.png       1024 x 500
  listing/<lang>/images/phoneScreenshots/N_<lang>.png  1080 x 1920, framed screenshots from screenshots/raw/<lang>/
The app name comes from app/src/main/res/values/strings.xml, so a rename only needs a re-run:
  python3 play/graphics/render.py
The raw screenshots show made-up cards (screenshots/make_demo.py), imported on the emulator.
"""
import html
import pathlib
import re
import shutil
import subprocess
import tempfile

PLAY = pathlib.Path(__file__).resolve().parent.parent
ROOT = PLAY.parent

# Per store language: the feature graphic's line, and (raw screenshot, headline, subline) in store order.
LOCALES = {
    "en-US": {
        "tagline": "Loyalty cards and documents.<br>Offline, private, no ads.",
        "shots": [
            ("1-home", "All your cards in one place", "Loyalty cards and documents, offline"),
            ("2-add", "Add a card in seconds", "Camera, picture, screenshot or by hand"),
            ("3-code", "One tap at the till", "Full brightness, the screen stays on"),
            ("4-edit", "Your colors, your order", "Live code preview and check digit"),
            ("5-docs", "Documents at hand", "ID card, passport, licence, bank card"),
            ("6-passport", "Know before it expires", "Reminders, also in your calendar"),
            ("7-dark", "Light or dark", "No ads, no account, no internet"),
        ],
    },
    "sr": {
        "tagline": "Kartice lojalnosti i dokumenti.<br>Bez interneta, bez reklama.",
        "shots": [
            ("1-home", "Sve kartice na jednom mestu", "Kartice lojalnosti i dokumenti, bez interneta"),
            ("2-add", "Dodaj karticu za par sekundi", "Kamerom, sa slike, screenshota ili ručno"),
            ("3-code", "Jedan dodir na kasi", "Puna svetlina, ekran se ne gasi"),
            ("4-edit", "Tvoje boje, tvoj raspored", "Pregled koda uživo i provera broja"),
            ("5-docs", "Dokumenti uvek pri ruci", "Lična karta, pasoš, vozačka, bankovna kartica"),
            ("6-passport", "Znaš pre nego što istekne", "Podsetnici, i u tvom kalendaru"),
            ("7-dark", "Svetla ili tamna tema", "Bez reklama, bez naloga, bez interneta"),
        ],
    },
}

FONT = "Lato, 'DejaVu Sans', sans-serif"
CHROMIUM = shutil.which("chromium") or shutil.which("chromium-browser") or shutil.which("google-chrome")


def app_name() -> str:
    strings = (ROOT / "app/src/main/res/values/strings.xml").read_text(encoding="utf-8")
    return html.unescape(re.search(r'<string name="app_name"[^>]*>(.*?)</string>', strings).group(1))


def render(page: str, width: int, height: int, target: pathlib.Path) -> None:
    target.parent.mkdir(parents=True, exist_ok=True)
    # Snap Chromium can't read /tmp, so the work files live next to this script.
    with tempfile.TemporaryDirectory(dir=PLAY / "graphics") as tmp:
        src = pathlib.Path(tmp) / "page.html"
        src.write_text(page, encoding="utf-8")
        subprocess.run([CHROMIUM, "--headless", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1",
                        f"--window-size={width},{height}", f"--screenshot={target}", src.as_uri()],
                       check=True, capture_output=True, timeout=120)
    print("wrote", target.relative_to(PLAY))


def icon(out: pathlib.Path) -> None:
    svg = (PLAY / "graphics/icon.svg").read_text(encoding="utf-8")
    render(f"<html><body style='margin:0'>{svg}</body></html>", 512, 512, out / "icon.png")


def feature_graphic(name: str, lang: str, out: pathlib.Path) -> None:
    icon_svg = (PLAY / "graphics/icon.svg").read_text(encoding="utf-8").replace('width="512" height="512"', 'width="148" height="148"')
    page = f"""<html><head><style>
body {{ margin:0; width:1024px; height:500px; overflow:hidden; font-family:{FONT};
  background: radial-gradient(circle at 85% 20%, #3fb59a 0%, rgba(63,181,154,0) 45%), linear-gradient(135deg, #0f8a75 0%, #064a40 100%); color:#fff; position:relative; }}
.icon {{ position:absolute; left:64px; top:96px; width:148px; height:148px; border-radius:34px; overflow:hidden; box-shadow:0 12px 30px rgba(0,0,0,.28); }}
h1 {{ position:absolute; left:64px; top:262px; margin:0; font-size:64px; font-weight:900; letter-spacing:-.5px; }}
p {{ position:absolute; left:66px; top:348px; margin:0; font-size:26px; line-height:1.35; opacity:.92; width:540px; }}
.phone {{ position:absolute; left:640px; top:46px; width:300px; height:666px; border-radius:40px; background:#111318;
  padding:10px; box-shadow:0 24px 60px rgba(0,0,0,.4); transform:rotate(8deg); }}
.phone img {{ width:100%; height:100%; border-radius:31px; object-fit:cover; object-position:top; display:block; }}
</style></head><body>
<div class="icon">{icon_svg}</div>
<h1>{html.escape(name)}</h1>
<p>{LOCALES[lang]["tagline"]}</p>
<div class="phone"><img src="{(PLAY / 'screenshots/raw' / lang / '1-home.png').as_uri()}"></div>
</body></html>"""
    render(page, 1024, 500, out / "featureGraphic.png")


def screenshots(lang: str, out: pathlib.Path) -> None:
    folder = out / "phoneScreenshots"
    if folder.exists():
        for old in folder.glob("*.png"):
            old.unlink()
    for i, (raw, headline, subline) in enumerate(LOCALES[lang]["shots"], start=1):
        page = f"""<html><head><style>
body {{ margin:0; width:1080px; height:1920px; overflow:hidden; font-family:{FONT};
  background: linear-gradient(180deg, #e3f4ef 0%, #c9e9e0 100%); position:relative; }}
.text {{ position:absolute; top:118px; left:60px; right:60px; text-align:center; color:#0b3b33; }}
h1 {{ margin:0; font-size:74px; font-weight:900; letter-spacing:-1px; line-height:1.08; }}
p {{ margin:24px 0 0; font-size:40px; color:#2f5a52; }}
.phone {{ position:absolute; top:430px; left:50%; width:780px; height:1733px; margin-left:-405px;
  border-radius:78px; background:#16181d; padding:15px; box-shadow:0 40px 90px rgba(8,70,60,.35); }}
.phone img {{ width:100%; height:100%; border-radius:64px; display:block; }}
</style></head><body>
<div class="text"><h1>{html.escape(headline)}</h1><p>{html.escape(subline)}</p></div>
<div class="phone"><img src="{(PLAY / 'screenshots/raw' / lang / (raw + '.png')).as_uri()}"></div>
</body></html>"""
        render(page, 1080, 1920, folder / f"{i}_{lang}.png")


if __name__ == "__main__":
    name = app_name()
    for lang in LOCALES:
        out = PLAY / "listing" / lang / "images"
        icon(out)
        feature_graphic(name, lang, out)
        screenshots(lang, out)
