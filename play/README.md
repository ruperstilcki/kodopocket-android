# Objava na Google Play

Sve za Play je u ovom folderu. Tekstovi za prodavnicu su na engleskom (en-US, podrazumevani jezik) i srpskom (sr),
a uputstvo je na srpskom.

| Šta | Gde |
|---|---|
| Naziv, kratak i pun opis | `listing/<jezik>/title.txt`, `short_description.txt`, `full_description.txt` |
| Ikonica 512×512, baner 1024×500, 7 snimaka ekrana 1080×1920 | `listing/<jezik>/images/` |
| „Šta je novo“ za sledeće izdanje | `whatsnew/whatsnew-en-US`, `whatsnew/whatsnew-sr` (najviše 500 znakova) |
| Politika privatnosti | `privacy-policy.html` (mora da bude javno dostupna na nekoj adresi) |
| Sirovi snimci sa emulatora, izmišljeni podaci i skripta za grafike | `screenshots/raw/`, `screenshots/make_demo.py`, `graphics/render.py` |

Grafike se prave ponovo jednom komandom, a ime aplikacije čitaju iz `strings.xml`:
`python3 play/graphics/render.py`

Na snimcima su samo izmišljene prodavnice, ime i brojevi (`screenshots/make_demo.py`): nijedan pravi brend ni dokument.
Nove snimke praviš ovako:
1. `python3 play/screenshots/make_demo.py <folder>`, pa oba JSON fajla `adb push` u `/sdcard/Download/` emulatora
   (pre toga sačuvaj podatke aplikacije na emulatoru ako ti trebaju).
2. U aplikaciji: Podešavanja → Backup, izvoz i uvoz → Uvezi iz fajla → demo fajl → Zameni sve.
3. Statusna traka u demo režimu (sat 9:41, pune crtice):
   `adb shell settings put global sysui_demo_allowed 1`, pa `am broadcast -a com.android.systemui.demo -e command enter` i ostale komande.
4. Snimci 1080×2400 idu u `screenshots/raw/<jezik>/` pod istim imenima (`1-home.png` … `7-dark.png`), pa `render.py`.
   Bankovna kartica se ne može snimiti (zaključana je, FLAG_SECURE), pa je nema na snimcima.

---

## 1. Jednom: aplikacija u Play Console-u

Developer nalog već postoji (isti kao za DokuPal i RCH).

- **Važno za lične naloge**: pre izlaska u produkciju mora da prođe **zatvoreno testiranje sa najmanje 12 testera
  koji su uključeni 14 dana zaredom**. Planiraj ove dve nedelje unapred.
- **Create app**:
  - App name: vrednost iz `listing/en-US/title.txt`
  - Default language: English (United States) – en-US
  - App or game: App · Free or paid: **Free**
  - Kategorija (u Store settings): **Productivity** (može i *Tools*)
- Main store listing → **Manage translations** → Add your own translations → Serbian – sr; tekstovi i slike iz `listing/sr/`.
- **Play App Signing** ostaje uključen (podrazumevano). Google čuva ključ kojim se aplikacija potpisuje za korisnike,
  a ti potpisuješ samo „upload“ ključem. Upload ključ i potpisivanje u Gradle-u dolaze u poslednjem koraku Faze 8
  (ROADMAP), kao kod RCH (`play/make-upload-key.sh`).

## 2. Store listing (Main store listing)

- App name, Short description, Full description: kopiraj iz `listing/en-US/` (i `listing/sr/` za prevod).
- App icon: `images/icon.png` · Feature graphic: `images/featureGraphic.png`
- Phone screenshots: `images/phoneScreenshots/1_en-US.png` … `7_en-US.png` (tim redom), za srpski `1_sr.png` … `7_sr.png`.
- Contact details: email je obavezan (vidljiv je u prodavnici); website nije obavezan.

## 3. App content (odgovori za formulare)

**Privacy policy**: https://ruperstilcki.github.io/kodopocket-android/play/privacy-policy.html
(GitHub Pages iz javnog repoa `kodopocket-android`, grana `main`, folder `/` (root); `.nojekyll` u korenu da GitHub
fajlove servira kakvi jesu). Adresa radi tek kad repo bude na GitHub-u i Pages uključen. Kontakt u politici je isti mejl
kao u Play Console-u. Kad se politika menja, promeni i „Effective date“.

**Ads**: No, my app does not contain ads.

**App access**: All functionality is available without special access.
Zaključane kartice traže otisak ili PIN telefona, a nova bankovna kartica traži zaključan ekran; to je obično
zaključavanje telefona, ne nalog, pa ne treba ništa da se upiše.

**Content rating** (upitnik): kategorija *All other app types*; na sva pitanja o nasilju, seksualnom sadržaju, jeziku,
drogama, kockanju i sl. odgovor **No**. Na „Does the app allow users to interact or exchange content?“ odgovor **No**:
nema chat-a ni deljenja između korisnika. Izvoz fajla i deljenje slike preko Android menija se ne računaju.
„Does the app share the user's current physical location?“ **No**. „Does the app allow users to purchase digital
goods?“ **No**. Očekivani rejting: Everyone / PEGI 3.

**Target audience**: 18 and over. Aplikacija nije pravljena za decu (čuva lična dokumenta i bankovne kartice); ovo
izbegava dodatna pravila za porodične aplikacije i ne sprečava nikoga da je instalira.

**News app**: No · **Government app**: No (aplikacija čuva lična dokumenta, ali je ne izdaje niti je zastupa država) ·
**Health**: My app does not have any health features (zdravstvena kartica je samo vrsta dokumenta).

**Financial features**: My app doesn't provide any financial features.
KodoPocket čuva broj bankovne kartice samo za korisnika (npr. za kupovinu preko interneta). Ne plaća, ne šalje novac,
ne povezuje se sa bankom i nije digitalni novčanik za plaćanje (NFC). To piše i na kraju opisa u prodavnici.
Ako Google ipak pita za „digital wallet“, odgovor je isti: aplikacija ne obavlja nikakve finansijske transakcije.

**Data safety**:
Aplikacija sama ništa ne šalje (nema dozvolu za internet). Ali ML Kit Document Scanner i Text Recognition rade kroz
Google Play services i šalju Google-u dijagnostiku, pa to prijavljujemo kao DokuPal
([ML Kit data disclosure](https://developers.google.com/ml-kit/android-data-disclosure)).
Čitanje bar kodova (ML Kit u samoj aplikaciji) bez interneta ne može ništa da pošalje.
- Does your app collect or share any of the required user data types? **Yes**
- Is all of the user data collected by your app encrypted in transit? **Yes**
- Do you provide a way for users to request that their data is deleted? **No**
- Data types:
  - **App info and performance → Diagnostics** i **Other app performance data**: Collected (not shared),
    not processed ephemerally, required (users can't turn it off), purpose: **Analytics**.
  - **Device or other IDs**: Collected (not shared), not processed ephemerally, required, purpose: **Analytics**.
- Sve ostalo (lične informacije, finansijske informacije, fotografije, fajlovi i dokumenti, kalendar, lokacija…):
  **ne** prikuplja se. Zašto ne, iako podaci nekad napuštaju telefon:
  - **Android Auto Backup** ide samo kad je backup šifrovan s kraja na kraj (telefon ima zaključan ekran;
    `disableIfNoEncryptionCapabilities`). Podatke koje ni mi ni Google ne možemo da pročitamo Play ne računa kao prikupljanje.
  - **Kalendar** i **izvoz u fajl** pokreće korisnik, za sebe; to Play ne računa kao prikupljanje ni deljenje.
    Događaj u kalendaru ima samo naziv i datum isteka, nikad broj dokumenta.
- Security practices: **Data is encrypted in transit** (Yes). Nezavisna provera (MASA) nije rađena.

**Permissions**: nijedna dozvola ne traži posebnu deklaraciju. `CAMERA`, `POST_NOTIFICATIONS`, `READ_CALENDAR`,
`WRITE_CALENDAR`, `USE_BIOMETRIC` i `RECEIVE_BOOT_COMPLETED` su obične dozvole. Nema `INTERNET`, galerije, pristupa
svim fajlovima ni tačnih alarma.

## 4. Prvo izdanje i GitHub (sledeći koraci Faze 8)

Još nije napravljeno; radi se kao kod DokuPal-a (`../DokuPal/play/README.md`, odeljci 2–4):
- Javni repo `ruperstilcki/kodopocket-android` i `.github/workflows/play.yml` (testovi → potpisan AAB → Play).
  `versionCode` = broj commit-a, `versionName` = `appVersion` iz `gradle.properties`.
- Upload ključ (`upload-keystore.jks` + `keystore.properties`, nikad u git-u; rezervna kopija na dva mesta) i tajne
  `SIGNING_*` u GitHub-u.
- Prvi AAB ide ručno (`./gradlew bundleRelease`) u Closed testing; posle toga ga šalje GitHub.
- Service account je isti kao za ostale aplikacije
  (`github-play-upload@familytreeatlas-play.iam.gserviceaccount.com`): u Play Console-u mu se doda KodoPocket, a JSON
  ključ ide u tajnu `PLAY_SERVICE_ACCOUNT_JSON`.
