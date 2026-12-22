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
| Upload ključ i GitHub tajne (jednom) | `make-upload-key.sh`, `set-github-secrets.sh` |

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
  a ti potpisuješ samo „upload“ ključem (odeljak 4). Gradle ga čita iz `keystore.properties` ili, na GitHub-u, iz
  tajni `SIGNING_*`; bez njih je release build nepotpisan.
- **Automatic protection**: isključena (Turn off). Google bi posle otpremanja dodao proveru u kod i tražio instalaciju
  sa Play-a; za besplatnu aplikaciju otvorenog koda bez interneta to ništa ne štiti, a Play bi objavio drugačiju
  aplikaciju od one iz builda.

## 2. Store listing (Main store listing)

- App name, Short description, Full description: kopiraj iz `listing/en-US/` (i `listing/sr/` za prevod).
- App icon: `images/icon.png` · Feature graphic: `images/featureGraphic.png`
- Phone screenshots: `images/phoneScreenshots/1_en-US.png` … `7_en-US.png` (tim redom), za srpski `1_sr.png` … `7_sr.png`.
- Contact details: email je obavezan (vidljiv je u prodavnici); website nije obavezan.
- Kratak opis bez reči koje Play smatra reklamom („No ads“, „free“, „best“…): sa njima listing dobija grešku.
- Na koraku Review: **AI asset declaration → Don't label assets**. Ikonica i baner su nacrtani kodom (`render.py`),
  snimci su pravi ekrani.
- Srpski prevod ima svoje slike: posle otpremanja u biblioteku (Open asset library) treba ih dodeliti srpskoj verziji
  (Attach to listing), inače prevod koristi engleske.

## 3. App content (odgovori za formulare)

**Privacy policy**: https://ruperstilcki.github.io/kodopocket-android/play/privacy-policy.html
(GitHub Pages iz javnog repoa `kodopocket-android`, grana `main`, folder `/` (root); `.nojekyll` u korenu da GitHub
fajlove servira kakvi jesu). Kontakt u politici je isti mejl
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

## 4. GitHub, upload ključ i prvo izdanje

Kod je na GitHub-u: `ruperstilcki/kodopocket-android` (javni repo, grana `main`; GitHub Pages služi politiku
privatnosti). Dva workflow-a:
- **`ci.yml` (Build and test)**: svaki pull request i svaka grana osim `main`: unit testovi, lint i release build
  (R8, provera da `INTERNET` nije u manifestu, ćirilica, licence).
- **`play.yml` (Release to Google Play)**: svaki push na `main` koji menja aplikaciju (`app/`, Gradle fajlovi,
  `play/whatsnew/`): testovi → AAB potpisan upload ključem → Play. Dok tajne ne postoje, radi samo deo koji može i
  ostavi žuto upozorenje u Actions:
  - bez `SIGNING_*`: samo testovi;
  - bez `PLAY_SERVICE_ACCOUNT_JSON`: testovi i potpisan AAB (artifact 7 dana), bez slanja na Play.
- `versionCode` je broj commit-a na `main`, pa raste sam. `versionName` je `appVersion` u `gradle.properties`; menjaš
  ga ručno kad hoćeš novu oznaku. Lokalni build ima `versionCode` 1, za prvo, ručno izdanje.

Koraci (poslednja stavka Faze 8):
1. **Upload ključ**: `play/make-upload-key.sh` napravi `upload-keystore.jks` i `keystore.properties` u korenu
   projekta (nisu u git-u) i ispiše SHA-1 i SHA-256 otisak. Lozinku kucaš samo ti. **Napravi rezervnu kopiju oba
   fajla** na dva mesta (npr. USB i password manager); izgubljen upload ključ se resetuje preko Play podrške, a to traje
   danima.
2. **Tajne u GitHub-u**: `play/set-github-secrets.sh` prenese ključ i lozinku iz ta dva fajla u tajne `SIGNING_*`
   repoa, bez ispisivanja. Od tada svaki push na `main` pravi potpisan AAB.
3. **Prvi AAB ručno** (Google ne prima prvi build preko API-ja):
   ```bash
   export JAVA_HOME=/snap/android-studio/current/jbr
   ./gradlew bundleRelease
   # rezultat: app/build/outputs/bundle/release/app-release.aab
   ```
   Play Console → Test and release → Testing → **Internal testing** (ili Closed testing za 12 testera) →
   Create new release → otpremi AAB → Save → Publishing overview → **Send changes for review**. „Create new release“ je
   sivo dok zadaci sa Dashboard-a (odeljci 2 i 3 ovde) nisu gotovi.
4. **Slanje sa GitHub-a**: service account je isti kao za ostale aplikacije
   (`github-play-upload@familytreeatlas-play.iam.gserviceaccount.com`):
   - Play Console → **Users and permissions** → service account → App permissions → **Add app** → KodoPocket →
     **Release apps to testing tracks** → Apply → Save changes.
   - JSON ključ: `gh secret set PLAY_SERVICE_ACCOUNT_JSON --repo ruperstilcki/kodopocket-android < kljuc.json`
   - Traka: `gh variable set PLAY_TRACK --body alpha --repo ruperstilcki/kodopocket-android` za zatvoreno testiranje
     (podrazumevano je `internal`).
   - Dok aplikacija nije prošla prvi Google-ov pregled, Play prima samo nacrte:
     `gh variable set PLAY_RELEASE_STATUS --body draft --repo ruperstilcki/kodopocket-android`, a posle odobrenja
     `gh variable delete PLAY_RELEASE_STATUS --repo ruperstilcki/kodopocket-android`.
   - Provera: GitHub › Actions › Release to Google Play › **Run workflow**.
5. Publishing overview → **Managed publishing** treba da bude isključen; inače odobrena verzija čeka da je ručno objaviš.

Urađeno 20. 12. 2026: koraci 1–5. Izdanje 0.1.0 (1) je na internom testu, servisni nalog ima KodoPocket sa iste tri
dozvole kao ostale aplikacije (View app information, View app quality information, Release apps to testing tracks),
a `PLAY_TRACK` je `alpha`. `PLAY_RELEASE_STATUS` je obrisan pre prvog odobrenja, pa **do odobrenja na `main` ne
idu izmene aplikacije**: GitHub bi poslao gotovo izdanje i Google-ov pregled bi krenuo ispočetka. Ako zatreba ranije,
vrati `PLAY_RELEASE_STATUS` na `draft`.

Upozorenje „This App Bundle contains native code, and you've not uploaded debug symbols“ ostaje i ne smeta: sve native
biblioteke (ML Kit, CameraX, androidx.graphics) stižu već očišćene od simbola, pa nema šta da se otpremi (SPEC §20).

## 5. Zatvoreni test i produkcija

Lični nalog mora da ima zatvoreni test sa **najmanje 12 testera koji su uključeni 14 dana zaredom** pre produkcije.

- Traka **Closed testing - Alpha**: isto izdanje kao interni test (Promote release → Closed testing), sve zemlje
  (test vide samo testeri sa liste), lista „Testeri“, povratne informacije na kontakt mejl.
- Testeri: Play Console → Closed testing → Testers → strelica pored liste „Testeri“ → dodaj adrese → Save. Planiraj
  14–15 adresa, jer neko uvek ispadne.
- Kad Google odobri aplikaciju, testeri otvaraju https://play.google.com/apps/testing/app.kodopocket na telefonu (sa
  nalogom sa liste), biraju „Become a tester“ i instaliraju aplikaciju sa Play-a. Izlazak iz testa prekida njihovih
  14 dana.
- Nove verzije tokom testa šalje GitHub (push na `main` koji menja aplikaciju); ažuriranja i povratne informacije
  pomažu pri prijavi za produkciju.
- Posle 14 dana: Dashboard → **Apply for production** i odgovori o testu (koliko je testera bilo aktivno, šta je
  ispravljeno). Posle odobrenja: `gh variable set PLAY_TRACK --body production --repo ruperstilcki/kodopocket-android`
  i servisnom nalogu dozvola „Release to production…“, ili izdanje ručno unapredi iz zatvorenog testa.
