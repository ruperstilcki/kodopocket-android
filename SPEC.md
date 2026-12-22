# KodoPocket: specifikacija

> Verzija 0.17 · 22. 12. 2026 · status: sve odluke donete (§19), izgled odobren; Faze 1–8 i 10 urađene, aplikacija je na Play internom testu, a Google je odobrio zatvoreni test; QR za deljenje je od verzije 0.2.1 web link (§7.6)
> Redosled rada je u [ROADMAP.md](ROADMAP.md). Izgled: [KodoPocket: predlog izgleda](https://claude.ai/artifact/99XF9yjbVrnX8JkNHzFBmN).

---

## 1. Vizija

**KodoPocket** je Android novčanik za kartice i dokumente koji radi bez interneta.

- Čuva kartice lojalnosti (Maxi, Lidl, dm, Idea, apoteke, pumpe…) i na kasi prikazuje njihov bar ili QR kod preko celog ekrana, na punoj svetlini.
- Čuva i dokumente kao fotografije sa podacima: ličnu kartu (prednja i zadnja strana), pasoš, vozačku dozvolu, bankovne kartice (ceo broj, za plaćanje preko interneta), zdravstvenu karticu…
- Omiljene kartice i dokumenti su na jedan dodir: na vrhu liste i u prečicama na ikonici aplikacije.
- Podseća pre isteka dokumenata, u intervalima koje sam biraš, i može da upiše istek u kalendar telefona.
- Većina unosa ide kamerom ili iz screenshota. Ručni unos je rezerva.
- Nema reklama, naloga ni servera. Aplikacija nema dozvolu za internet.
- Podaci su na telefonu. Android Auto Backup ih vraća na novom telefonu, a ručni izvoz pravi JSON fajl koji čuvaš gde hoćeš (Google Drive, računar).

## 2. Principi

1. **Brzo na kasi.** Od otvaranja aplikacije do koda na ekranu: jedan dodir.
2. **Zaključavaš ono što želiš.** Bankovne kartice su uvek zaključane (otisak ili PIN telefona). Za sve ostalo biraš sam, po kartici.
3. **Sve lokalno.** Bez interneta, naloga, analitike i reklama. Slike nikad ne idu u galeriju.
4. **Podaci su tvoji.** Izvoz u otvoren JSON format i uvoz nazad bez gubitka.
5. **Malo dozvola, i tek kad zatrebaju.** Kamera pri prvom skeniranju, obaveštenja pri prvom podsetniku, kalendar pri prvom „Dodaj u kalendar“.
6. **Za svakoga.** Svako dugme ima naziv za čitač ekrana (TalkBack) i najmanje 48 dp za dodir. Tekst ima kontrast najmanje 4,5 : 1, a okviri polja i prekidača 3 : 1, u obe teme. Uz najveći tekst u podešavanjima telefona (200 %) ništa se ne seče. Radi uspravno, horizontalno i na tabletu: forme, podešavanja i liste nisu šire od 640 dp.

## 3. Identitet

| Šta | Vrednost |
|---|---|
| Ime | KodoPocket |
| Paket | `app.kodopocket` (konačno pre prve objave; posle se ne menja) |
| Jezici | engleski (podrazumevano), srpski latinica, srpski ćirilica (kao RCH) |
| Cena | besplatno, bez reklama |
| Internet | nema: dozvola `INTERNET` se uklanja iz manifesta i kada je doda neka biblioteka |

## 4. Arhitektura

```
Android (Compose, Room, CameraX + ML Kit, ZXing)
   ├─ Room baza: kartice, dokumenti, podaci o slikama, podsetnici
   ├─ Slike u privatnom folderu aplikacije (files/images/)
   ├─ AlarmManager: podsetnici za istek → obaveštenja
   ├─ CalendarContract: događaji isteka u kalendaru telefona (po želji)
   ├─ Android Auto Backup → Google nalog telefona (šifrovano kraj-do-kraja)
   └─ Ručni izvoz i uvoz JSON-a kroz sistemski izbor fajlova (Drive, Downloads, USB…)
```

### 4.1 Tehnologije

- AGP 9.5.3, Kotlin 2.4.21, Compose BOM 2026.09.00, Material 3, minSdk 26, targetSdk 37 (kao ostali projekti).
- Ručni DI: `AppContainer` u `KodoPocketApp`.
- Navigation Compose 2.10 sa `@Serializable` rutama.
- Room 2.8 (KSP), SharedPreferences za mala podešavanja (kao RCH: jezik se čita odmah pri pokretanju, pre prvog ekrana), kotlinx.serialization 1.13 za JSON.
- CameraX za pregled kamere i analizu slike.
- AndroidX ExifInterface: uspravljanje fotografija na Androidu 8 i 8.1 (noviji to rade sami, u `ImageDecoder`-u).
- ML Kit Barcode Scanning sa **ugrađenim modelom** (`com.google.mlkit:barcode-scanning`): radi odmah, bez interneta i bez Google Play usluga. Čita kodove i sa kamere i sa slike.
- ML Kit Document Scanner 16.0.0 (kao DokuPal): kamera sa automatskim sečenjem ivica i ispravljanjem perspektive, plus uvoz iz galerije. Ne traži dozvolu za kameru jer radi kroz Google Play usluge.
- ML Kit Text Recognition 19.0.2 (kao DokuPal): čitanje MRZ zone i broja bankovne kartice sa slike (§7.5). Model nije u aplikaciji: Google Play usluge ga preuzmu prvi put kad zatreba, a aplikacija i dalje nema dozvolu za internet. Bez Play usluga polja se unose ručno.
- ZXing `core` za crtanje svih formata kodova (bez `zxing-android-embedded`).
- AndroidX Biometric za zaključavanje.
- AlarmManager (bez dozvole za tačne alarme) za podsetnike, `CalendarContract` za kalendar.
- `ShortcutManagerCompat` za prečice omiljenih kartica.
- Reorderable 3.1.0 (kao DokuPal) za ručno slaganje kartica.
- Slike učitavamo sami (`BitmapFactory` sa umanjenjem), bez biblioteke.

**Zašto ML Kit za čitanje, a ZXing za crtanje:** ML Kit mnogo bolje čita iskrivljene, sitne i oštećene kodove i kodove sa screenshota. ZXing je standard za crtanje svih formata i ne zavisi od Google usluga.

### 4.2 Struktura

```
app/src/main/java/app/kodopocket/
  data/      Room (entiteti, DAO; baza je verzija 1, migracija još nema), CardRepository, ImageStore, Settings
  domain/    model (Card, CardKind, CodeFormat), provera kodova (kontrolne cifre, dozvoljeni znakovi),
             provera broja kartice (Luhn, mreža), predlozi prodavnica, računanje podsetnika
  scan/      CameraX + ML Kit analizator, čitanje koda sa slike, omotač za Document Scanner
  barcode/   ZXing: tekst → slika koda oštrih ivica
  reminders/ zakazivanje alarma, obaveštenja, ponovno zakazivanje posle restarta, kalendar
  backup/    format fajla, izvoz, uvoz (provera i plan spajanja), šifrovanje lozinkom
  security/  zaključavanje (BiometricPrompt), FLAG_SECURE, osetljiv clipboard
  ui/        navigation, theme, home, card, edit, reorder, scan, document, reminders, settings, backup, common
  util/      svetlina ekrana, formatiranje, prečice
  quick/     vidžet sa omiljenim karticama, pločica u brzim podešavanjima
  about/     licence biblioteka otvorenog koda
app/src/main/res/xml/  data_extraction_rules.xml (Android 12+), backup_rules.xml (Android 8–11)
app/src/test/          provera kodova, Luhn, računanje podsetnika, format backup-a, spajanje
(app/src/androidTest/ ne postoji: izvoz → uvoz u krug je proveren ručno na emulatoru i telefonu, ROADMAP Faza 7)
play/                  Play listing i politika privatnosti (poslednja faza)
k/index.html           stranica za link kartice na telefonu bez KodoPocket-a (§7.6, GitHub Pages)
```

## 5. Vrste stavki

Sve je jedna „kartica“ (`Card`) sa vrstom. Vrsta određuje polja, zaključavanje i broj strana pri skeniranju.

| Vrsta | Kod | Slike | Polja | Zaključana |
|---|---|---|---|---|
| Kartica lojalnosti | da (glavno) | opciono prednja i zadnja | naziv, broj, beleška | po izboru (podrazumevano ne) |
| Lična karta | ne* | prednja + zadnja | ime, broj dokumenta, datum isteka | po izboru (podrazumevano ne) |
| Pasoš | ne* | strana sa podacima (+ dodatne) | ime, broj pasoša, datum isteka | po izboru (podrazumevano ne) |
| Vozačka dozvola | ne* | prednja + zadnja | ime, broj, datum isteka | po izboru (podrazumevano ne) |
| Bankovna kartica | ne | prednja + zadnja | §5.1 | **uvek** |
| Zdravstvena kartica | ne* | prednja + zadnja | ime, broj kartice / LBO, datum isteka | po izboru (podrazumevano ne) |
| Ostalo (članska, prevoz, ulaznica…) | opciono | opciono | naziv, broj, datum isteka, beleška | po izboru (podrazumevano ne) |

\* Svaka vrsta može dobiti i kod, ako ga dokument ima.

### 5.1 Bankovna kartica

Čuva sve što treba za plaćanje preko interneta:

| Polje | Napomena |
|---|---|
| Broj kartice | ceo broj; provera Luhn kontrolnom cifrom; prikaz u grupama po 4 |
| Mreža | prepoznaje se iz prvih cifara: Visa, Mastercard, Maestro, DinaCard, American Express |
| Ime na kartici | velikim slovima, kao na kartici |
| Važi do | MM/GG; kartica važi do poslednjeg dana tog meseca. Polje čuva samo cifre, a kosa crta se samo prikazuje: upisana u tekst, ostavljala je kursor ispred poslednje cifre, pa je „1230“ postajalo „12/03“ |
| CVV / CVC | opciono, 3 ili 4 cifre |
| Banka | slobodan tekst |
| Beleška | npr. „limit za internet 50 000“ |

Prikaz posle otključavanja:
- Broj je zamaskiran (`•••• •••• •••• 4821`) dok ne pritisneš „Prikaži“. CVV isto.
- Dugmad „Kopiraj“ uz broj, datum, ime i CVV. Kopirani tekst je označen kao osetljiv (Android 13+ ga ne prikazuje u pregledu clipboard-a) i briše se iz clipboard-a posle 60 sekundi.
- Telefon mora imati zaključan ekran (PIN, šablon, lozinka ili otisak). Bez toga aplikacija ne dozvoljava dodavanje bankovne kartice i kaže zašto.

## 6. Kodovi

### 6.1 Formati

Svi formati koje i ML Kit i ZXing podržavaju: **EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, ITF, Codabar, QR, PDF417, Aztec, Data Matrix**. PDF417 i Aztec koriste avio i železničke karte.

### 6.2 Provera pri ručnom unosu

| Format | Pravilo |
|---|---|
| EAN-13 | 12 ili 13 cifara. Za 12 aplikacija sama doda kontrolnu cifru, za 13 je proverava |
| EAN-8 | 7 ili 8 cifara, isto kao EAN-13 |
| UPC-A, UPC-E | cifre sa kontrolnom cifrom, po pravilu formata |
| Code 39 | A–Z, 0–9, razmak i `- . $ / + %`; mala slova postaju velika |
| Code 93 | isti znakovi kao Code 39 |
| Code 128 | ASCII znakovi (bez č, ć, š, ž, đ) |
| ITF | paran broj cifara |
| Codabar | cifre i `- $ : / . +`, sa početnim i krajnjim slovom A–D |
| QR, Aztec, Data Matrix, PDF417 | bilo koji tekst (UTF-8, i ćirilica), najviše 1000 bajtova |

- Kod se crta uživo dok kucaš; greška piše ispod polja.
- Predlog formata: 13 cifara sa ispravnom kontrolnom cifrom → EAN-13, 8 → EAN-8, slova i cifre → Code 128, tekst van ASCII-ja (npr. ćirilica) → QR. Kod nove kartice format je „Automatski“ i prati broj dok ga ne izabereš.

### 6.3 Prikaz na kasi

- Ekran je u boji kartice, a kod je na belom panelu: crn kod i tihe zone oko njega (kase ne čitaju kod bez margine), i u tamnoj temi.
- Kod zauzima celu širinu panela; tiha zona je deo crteža. 1D kod ide preko cele širine; QR, Aztec i Data Matrix su kvadrat širok oko 65 % ekrana.
- Kod se crta piksel po piksel, bez zamućenja pri uvećanju.
- Puna svetlina dok je kod na ekranu (`screenBrightness = 1` za prozor, bez dozvole za sistemska podešavanja). Vraća se kad izađeš. Ekran se ne gasi. Puna svetlina se može isključiti u podešavanjima (§16).
- Ispod koda broj krupnim slovima, grupisan po 4 cifre, da kasir može da ga ukuca.
- Dugmad: **Okreni** (1D kodovi i PDF417), **Kopiraj broj** (broj bez razmaka), **Na početni ekran**. „Slike kartice“ dolaze sa slikama (Faza 5).
- „Okreni“ crta kod popreko preko celog ekrana, bez okretanja samog ekrana: radi i kad je rotacija zaključana, i ništa se ne učitava ponovo. „Nazad“ ga vraća uspravno. Telefon okrenut horizontalno pokazuje samo kod, preko cele visine.
- Svako otvaranje povećava brojač korišćenja (za redosled u listi); povratak iz forme se ne broji. Na dnu piše „Korišćeno 23 puta · poslednji put juče“. Brojač nije izmena kartice (ne menja `updatedAt`, §14.3).

## 7. Dodavanje

Dugme „+“ otvara izbor:

1. **Skeniraj kamerom** (kartica lojalnosti)
2. **Iz slike ili screenshota**
3. **Unesi ručno**
4. **Dodaj dokument** (lična karta, pasoš, bankovna kartica…)

### 7.1 Kamera

- Dozvola za kameru se traži tek ovde, pri prvom skeniranju. Sistemski dijalog se otvara sam, a objašnjenje stoji iznad njega („KodoPocket koristi kameru samo dok skeniraš. Slika se ne čuva i ne napušta telefon.“).
- Ako je odbiješ: dugme „Dozvoli kameru“ dok sistem još dozvoljava pitanje, posle toga „Otvori podešavanja“. Kad se vratiš iz podešavanja sa uključenom kamerom, skener se sam pokreće. „Unesi ručno“ je uvek tu.
- Pun ekran, okvir za ciljanje, lampa i zum 1×/2× (samo ako ih kamera ima), zum prstima, dodir za fokus. Ekran se ne gasi dok skeniraš.
- Kod se prepoznaje sam, bez dugmeta. Isti kod mora da se pročita u 2 kadra zaredom (Code 39, ITF i Codabar u 3, jer nemaju kontrolni znak) i da bude jedini u kadru bar 300 ms. Onda vibracija, zeleni okvir i „EAN-13 · otvaram formu…“, pa forma sa popunjenim formatom i vrednošću.
- Ako je u kadru više kodova, svi se uokvire, a ispod se pojave dugmad („QR · KODO-TEST-0042“). Biraš tapom na kod ili na dugme. Kod ostaje ponuđen još 1 s posle poslednjeg viđenja, pa se ni drugi ne uzima sam od sebe. Broje se samo kodovi koji su na ekranu.
- Forma zauzima mesto skenera: „Nazad“ iz nje vodi na listu i pita „Odbaciti izmene?“, da se skenirani kod ne izgubi slučajno. Format je fiksiran na pročitani, a kursor čeka u polju za naziv.
- Kamera šalje ML Kit-u sliku 1280×720 (podrazumevano je 640×480), zbog sitnih i dugih kodova.
- Telefon okrenut horizontalno: kamera levo, uputstvo i dugmad u koloni desno.
- „Iz galerije“ otvara izbor slike (§7.2). Radi i kad je kamera odbijena.

### 7.2 Slika ili screenshot

- „Iz slike ili screenshota“ (meni „+“) i „Iz galerije“ u skeneru otvaraju sistemski Photo Picker: ne traži dozvolu za galeriju, a aplikacija vidi samo izabranu sliku.
- „Podeli → KodoPocket“ iz galerije ili bilo koje aplikacije, npr. odmah posle screenshota. Prihvata se samo `content:` adresa, koja dolazi sa dozvolom za tu jednu sliku. Deljena slika se otvara preko onoga što je bilo otvoreno, pa se započeta forma ne gubi.
- Slika se okreće uspravno po EXIF podatku, a providna pozadina postaje bela (kod sačuvan kao PNG bi inače nestao). Čita se do 12 MP, sa dužom stranom do 8192 px, da dugačak screenshot zadrži širinu.
- Jedan kod → kratko „EAN-13 · otvaram formu…“, pa forma. Više kodova → uokvireni su na slici, a ispod su dugmad; biraš tapom. Ako ML Kit ne nađe ništa, pokuša još tri puta: velika slika umanjena na 1280 px (ML Kit ne vidi kod na fotografiji kamere od 4000 px, a na 1280 px ga vidi), sa belom ivicom oko slike (kod isečen uz samu ivicu) i sa obrnutim bojama (svetao kod na tamnom ekranu).
- Nijedan → „Kod nije pronađen“ i izbor: druga slika, ručni unos ili „Sačuvaj kao sliku“. Tada se slika iseče (uglovi se vuku, ceo okvir se pomera; uglovi uz ivicu ekrana ne pokreću sistemski „nazad“) i postaje kartica bez koda. Na kasi se taj deo slike prikazuje na beloj ploči, uz punu svetlinu, a u listi piše „Slika“. Kod može da se doda i kasnije, a forma ima „Ukloni sliku“.
- Slika se ne čuva, osim ako to izabereš. Sačuvana slika je JPEG (duža strana do 2000 px, kvalitet 85), bez EXIF podataka, u `files/images/`, koji ulazi u Auto Backup. Dok forma nije sačuvana, isečak čeka u `files/tmp/`, van backup-a, i briše se čim odbaciš formu. Pri pokretanju aplikacija briše ostatke: isečke starije od jednog dana i slike kartica kojih više nema (starije od sat vremena).
- Neke aplikacije prodavnica prikazuju kod koji se menja (vremenski ograničeni kuponi). Screenshot takvog koda ne radi na kasi; to piše u pomoći.

### 7.3 Ručni unos

Forma iz §8.

### 7.4 Dokument

1. Izbor vrste (§5). Bankovna kartica na telefonu bez zaključanog ekrana: poruka i dugme „Otvori podešavanja“.
2. ML Kit Document Scanner se otvara odmah: kamera prepozna ivice, iseče i ispravi sliku. Može i uvoz iz galerije (screenshot, fotografija). Broj strana: 2 za kartice (prednja, zadnja), do 4 za pasoš. Bez Google Play usluga: izbor slike i ručno sečenje.
3. Forma sa slikama i poljima. Svaka strana može ponovo da se slika ili ukloni.
4. Aplikacija sa slike sama popuni polja (§7.5). Ti samo proveriš.

### 7.5 Čitanje podataka sa slike

- **MRZ** („mašinski čitljiva zona“): dva ili tri reda sa znakovima `<<<` na poleđini lične karte (TD1, 3 reda po 30 znakova) i na strani pasoša sa podacima (TD3, 2 reda po 44 znaka). Vozačke i zdravstvene kartice je obično nemaju.
- ML Kit Text Recognition pročita tekst sa slike, aplikacija nađe MRZ redove i ispravi tipične greške čitanja (`O`↔`0`, `I`↔`1`, `S`↔`5`, `B`↔`8`, prema tome da li polje sme da ima slova ili cifre).
- ML Kit često pročita filer `<` kao `K` ili `«`, izgubi deo dugog niza `<<<` ili vrati jedan MRZ red u više komada. Komadi istog reda se spajaju, `K` među filerima postaje `<`, a izgubljeni ili višak filera se ispravljaju u najdužem nizu `<`, gde ne pomeraju nijedno proveravano polje. Okrenuta slika se čita ponovo, okrenuta za 180°, 90° i 270°.
- Polja se popune **samo ako sve kontrolne cifre prolaze**: broj dokumenta, datum rođenja, datum isteka i ukupna kontrolna cifra. Tada se popune ime, prezime, broj dokumenta, datum isteka (i postave podsetnici), a pol i datum rođenja idu u belešku samo ako to izabereš.
- Ako provera ne prođe: poruka „MRZ nije pročitan, pokušaj oštriju sliku“, i polja ostaju za ručni unos.
- **Bankovna kartica:** sa prednje (ili zadnje) strane se traži broj od 13 do 19 cifara koji prolazi Luhn proveru, datum oblika `MM/GG` i, ako postoji, ime velikim slovima. CVV se nikad ne čita sa slike.
- Sve popunjeno sa slike je označeno („Pročitano sa slike, proveri“) dok polje ne potvrdiš ili izmeniš.
- Sve radi na telefonu, bez interneta. Testovi koriste izmišljene MRZ primere, nikad prave dokumente.

Slike se čuvaju kao JPEG, duža strana najviše 2000 px, kvalitet 85: oko 300–500 KB po strani. Privremeni fajlovi skenera se brišu odmah posle čuvanja.

### 7.6 Kartica sa drugog telefona (QR)

- Kartica lojalnosti ili „Ostalo“ sa kodom se deli preko QR koda: na kasi „Podeli“ prikazuje QR preko celog ekrana. Drugi telefon ga skenira običnom kamerom ili u KodoPocket-u (Dodaj → kamera ili slika) i dobija popunjenu formu: naziv, vrstu, boju, kod sa formatom i broj za kasu. Kartica se čuva tek kad korisnik potvrdi.
- QR nosi link `https://ruperstilcki.github.io/kodopocket-android/k/#v=1&k=…&t=…&f=…&c=…&n=…&col=…`: vrsta, naziv, format, kod, broj za kasu (ako se razlikuje od koda) i boja. Vrednosti su UTF-8, procentno kodirane, pa je QR samo ASCII i čita ga svaki čitač. Novije verzije mogu da dodaju polja; nepoznata se preskaču.
- Kartica je u delu adrese posle `#`, koji pregledač nikad ne šalje serveru. Aplikacija i dalje nema dozvolu za internet: link samo otvara aplikaciju.
- Verzija 0.2.0 je pisala `kodopocket://card?…`; aplikacija i taj oblik i dalje čita.
- Ne dele se: beleška, slike, datum isteka, zaključavanje, omiljena i broj korišćenja. Dokumenti i bankovne kartice se ne dele nikako, ni kad neko sam napravi takav QR: vrsta je uvek kartica lojalnosti ili „Ostalo“.
- Kad isti QR skenira obična kamera telefona, ona nudi otvaranje linka (Xiaomi: „Open in Browser“; kamere to nude samo za web adrese, a `kodopocket://` prikazuju kao tekst). Android link otvara direktno u KodoPocket-u, sa istom formom: veza je potvrđena preko `https://ruperstilcki.github.io/.well-known/assetlinks.json` (Android App Links; repo `ruperstilcki.github.io`, otisak Play ključa za potpisivanje i debug ključa).
- Na telefonu bez KodoPocket-a link otvara stranicu `k/index.html` iz ovog repoa (GitHub Pages): naziv i boja kartice, dugme „Otvori u KodoPocket-u“ (`kodopocket://card?…`) i link ka Google Play-u. Stranica čita karticu samo u pregledaču, ništa ne učitava i ništa ne šalje.
- QR kome fale naziv, format ili kod je običan QR kod: forma ga nudi kao kod nove kartice. Kartica sačuvana kao slika (bez koda) nema „Podeli“, jer slika ne staje u QR. Zaključana kartica se deli tek posle otključavanja, kao što se i prikazuje.

## 8. Forma (nova kartica i izmena)

- Naziv, sa predlozima iz liste prodavnica (Maxi, Lidl, dm, Idea, Roda, Univerexport, Lilly, BENU, NIS, OMV, IKEA…). Izbor predloga postavi i boju.
- Boja: paleta od 16 boja i birač (nijansa, zasićenost, svetlina ili kod boje `#RRGGBB`). Tekst na kartici sam bira belu ili crnu boju, zbog kontrasta. Kartica bliska boji pozadine (bela u svetloj, crna u tamnoj temi) dobija tanak okvir.
- Format i vrednost koda, sa pregledom uživo. Broj za prikaz, ako se razlikuje od sadržaja koda.
- Polja vrste (ime, broj, datum isteka…), beleška.
- Prekidači: **Omiljena** i **Zaključaj otiskom** (za bankovnu karticu zaključavanje je uključeno i ne može da se isključi).
- Datum isteka otvara izbor podsetnika (§11).
- Slike prednje i zadnje strane (za kartice lojalnosti opciono).
- Izmena je ista forma.
- Brisanje: potvrda, pa „Poništi“ 5 sekundi. Slike, podsetnici i prečice se brišu tek posle toga; za događaje u kalendaru aplikacija pita.

Logotipi prodavnica se ne ugrađuju (zaštićeni znakovi): kartica ima boju i inicijale.

## 9. Lista (početni ekran)

- **Omiljene** su gore, u traci koja se prevlači levo-desno, sa većim karticama. Tap na omiljenu odmah otvara kod ili dokument.
- Ispod je mreža ostalih kartica (omiljene se ne ponavljaju) u razmeri prave kartice (85,6 × 54 mm): kolona na svakih 190 dp širine, pa 2 na telefonu, 4 horizontalno, do 6 na tabletu. Uz veliki tekst kartica je viša, da naziv i format ne budu odsečeni. Uz pretragu ili filter mreža prikazuje sve što odgovara, a traka se skriva.
- Kartica: boja, naziv, inicijali, ikonica vrste. Zaključane imaju katanac. Dokumenti koji su istekli ili uskoro ističu imaju oznaku.
- Gore pretraga i filteri: Sve · Kartice · Dokumenti · Omiljene. Na telefonu okrenutom horizontalno su u istom redu i odlaze gore sa karticama, da ostane mesta za kartice.
- Redosled: najčešće korišćene (podrazumevano), po nazivu (srpska abeceda) ili ručno. Ručno se slaže na ekranu „Raspored kartica“ prevlačenjem za ručicu; čitač ekrana dobija „Pomeri gore“ i „Pomeri dole“.
- Tap otvara karticu. Dugo držanje: omiljena, izmeni, dodaj na početni ekran, obriši.
- Prazno stanje sa dugmetom „Dodaj prvu karticu“.

## 10. Omiljene i brz pristup

- Bilo koja kartica ili dokument može biti omiljena (zvezdica u prikazu, u formi i na dugom držanju).
- **Prečice na ikonici aplikacije:** dugo držanje ikonice KodoPocket na početnom ekranu telefona pokazuje do 4 omiljene, istim redom kao u listi. Tap otvara direktno kod ili dokument, a „Nazad“ vodi na listu. Ikonica prečice je boja kartice sa inicijalima.
- **„Dodaj na početni ekran“:** zasebna ikonica za jednu karticu (npr. „Maxi“) na početnom ekranu telefona; iz prikaza koda i sa dugog držanja u listi. Prati promenu naziva i boje. Obrisana kartica gasi svoju ikonicu („Kartica je obrisana“), a „Poništi“ je vraća. Xiaomi telefoni imaju svoju dozvolu „Prečice na početnom ekranu“, isključenu za novu aplikaciju, i bez nje zahtev tiho odbace; zato na Xiaomi telefonu, ako se kartica posle 2 sekunde ne nađe na početnom ekranu, poruka objašnjava gde se dozvola uključuje, sa dugmetom „Podešavanja“.
- Otvaranje kartice se javlja launcher-u, da bi mogao da je predloži u pravo vreme.
- Zaključana omiljena (npr. bankovna kartica) prvo traži otisak, pa se otvara.
- **Vidžet „Omiljene kartice“:** na početnom ekranu telefona su sve omiljene, istim redom kao u listi, kao pločice u boji kartice sa nazivom (i inicijalima, kad je pločica dovoljno široka). Jedna ili dve omiljene dobijaju široke pločice; kad sve ne staju, poslednja pločica pokazuje „+3“ i otvara listu. Tap otvara karticu kao prečica (zaključana traži otisak). Bez omiljenih vidžet objašnjava kako se dodaju, a tap otvara aplikaciju. Veličina se menja; svetla i tamna tema prate telefon, ne aplikaciju. Vidžet se osvežava kad se kartice promene, a to je samo dok je aplikacija otvorena, i posle promene jezika. Pokazuje samo nazive, kao i prečice: nijedan broj. Napravljen je sa `RemoteViews`, bez nove biblioteke.
- **Pločica u brzim podešavanjima:** „KodoPocket“ u panelu brzih podešavanja. Sa jednom omiljenom otvara nju, sa više otvara listu (omiljene su na vrhu), a bez omiljenih otvara aplikaciju. Na zaključanom telefonu prvo traži otključavanje. Ispod naziva piše ta jedna omiljena ili broj omiljenih; na zaključanom telefonu samo broj, jer se panel vidi i bez otključavanja.
- U podešavanjima (§16) „Vidžet na početnom ekranu“ i „Pločica u brzim podešavanjima“ traže od telefona da ih postavi (pločica: Android 13+). Kad telefon to ne podržava ili zahtev ne uspe, uputstvo kaže kako se dodaju ručno; na Xiaomi telefonu i kad se vidžet posle 4 sekunde ne pojavi, jer tamo zahtev tiho propada kao kod prečica.

## 11. Podsetnici za istek

### 11.1 Pravila

- **Datum isteka** je poslednji dan važenja, kako piše na dokumentu. Kod bankovne kartice (MM/GG) to je poslednji dan meseca.
- **Trenutak isteka** za podsetnike je taj dan u 9:00. Vreme se menja u podešavanjima, a po želji i za jednu karticu.
- **Podsetnik** je broj i jedinica pre trenutka isteka: sati, dani, nedelje ili meseci. Može ih biti koliko hoćeš.
  - Primer za pasoš koji važi do 12. 3. 2029. sa podsetnicima „2 meseca, 1 nedelja, 1 sat“: 12. 1. u 9:00, 5. 3. u 9:00 i 12. 3. u 8:00.
- **Podrazumevana lista** je u podešavanjima (predlog: 2 meseca, 1 nedelja, 1 dan) i važi za sve nove kartice sa datumom isteka. Svaka kartica može da ima svoju listu ili da podsetnike isključi.
- Podsetnik koji je već prošao se ne zakazuje. Kada dokument istekne (dan posle poslednjeg dana važenja, u isto vreme), stiže još jedno obaveštenje: „Pasoš više ne važi“.
- Sati su prava vremena (i preko promene na letnje računanje vremena), a dani, nedelje i meseci zadržavaju doba dana. Mesec unazad od 31. pada na poslednji dan kraćeg meseca.
- Podsetnici se menjaju na ekranu „Podsetnici“ (sa ekrana dokumenta ili reda „Važi do“ na ekranu za kasu), i odmah se čuvaju.

### 11.2 Obaveštenje

- „Pasoš ističe za 1 nedelju“, ispod „Važi do 12. 3. 2029.“. Tap otvara dokument (uz otisak, ako je zaključan).
- Za zaključanu karticu na zaključanom ekranu piše samo „Podsetnik za istek“, bez naziva.
- Jedno obaveštenje po kartici: novo zamenjuje staro.
- Obaveštenje nikad ne sadrži broj dokumenta ili kartice, samo naziv i datum.
- Dozvola za obaveštenja (Android 13+) se traži kad prvi put sačuvaš karticu sa datumom isteka.

### 11.3 Kako radi

- AlarmManager (`setWindow`, prozor od 10 minuta), bez posebne dozvole za tačne alarme: obaveštenje stiže u roku od nekoliko minuta od zadatog vremena. Jedan alarm za celu aplikaciju, za najbliži podsetnik bilo koje kartice.
- Kad alarm zazvoni, daje se sve što je dospelo od poslednje provere, najviše 24 sata unazad i samo najnovije po kartici. Isto se radi pri pokretanju aplikacije i pre svake izmene kartice (da izmena ne „pojede“ podsetnik koji je upravo dospeo).
- Vreme poslednje provere pripada telefonu i ne ide u backup, pa vraćanje backup-a ne ponavlja stara obaveštenja.
- Alarmi se ponovo zakazuju posle restarta telefona, promene vremena ili vremenske zone, ažuriranja aplikacije, uvoza i vraćanja backup-a.
- Neki telefoni (Xiaomi, Huawei) zadržavaju alarme radi štednje baterije. Podešavanja imaju uputstvo kako to isključiti za KodoPocket. Na Xiaomi telefonima sa HyperOS-om ušteda baterije je pod „Napajanje“, a automatsko pokretanje u aplikaciji Bezbednost.

### 11.4 Kalendar

- Prekidač **„Upiši u kalendar telefona“** na svakoj kartici i dokumentu sa datumom isteka (lična karta, pasoš, vozačka, bankovna kartica…), na ekranu dokumenta i na ekranu „Podsetnici“. Uključivanje upisuje događaje, isključivanje ih briše, uz „Poništi“. Ispod naziva piše kalendar u kome su događaji (ili koji je izabran). Stavka bez datuma isteka (npr. zdravstvena kartica ili kartica osiguranja bez datuma) nema prekidač, jer nema šta da se upiše; kad datumu isteka obrišeš datum, brišu se i njeni događaji.
- Brisanje događaja traži dozvolu za kalendar kao i upis. Bez nje događaji ostaju, a i veza sa njima, da ih aplikacija kasnije nađe i obriše.
- U podešavanjima: „Automatski dodaj u kalendar“ za nove stavke, i ekran **„Događaji u kalendaru“**: sve stavke sa datumom isteka, po datumu, svaka sa svojim prekidačem, uz „Dodaj sve“ i „Ukloni sve“ (uz potvrdu). Zaključana stavka tu ne pokazuje datum, a upis u kalendar traži otključavanje, jer bi se datum tada video u kalendaru. Pri otvaranju ekrana aplikacija proveri da li su događaji još u kalendaru (možda su obrisani u aplikaciji za kalendar).
- Prvi put aplikacija traži dozvolu za kalendar i da izabereš kalendar (npr. onaj sa tvog Google naloga, pa ga vidiš i na računaru). Xiaomi-jev kalendar na samom telefonu umesto imena daje nazive svojih tekstova („calendar_displayname_local“), pa se prikazuje kao „Na ovom telefonu“.
- Aplikacija pravi događaj „Ističe: Pasoš“ na dan isteka, sa istim podsetnicima kao u aplikaciji.
- Google kalendar ne dozvoljava podsetnik raniji od 4 nedelje. Zato podsetnik od 2 meseca postaje poseban događaj tog dana („Za 2 meseca ističe: Pasoš“).
- Kad promeniš datum isteka ili podsetnike, aplikacija menja i događaje. Kad obrišeš karticu, pita da li da obriše i događaje.
- Događaj sadrži samo naziv i datum, nikad broj dokumenta.
- Ako odbiješ dozvolu za kalendar: aplikacija otvori kalendar sa popunjenim događajem, pa ga ti sačuvaš (bez naših podsetnika i bez kasnijeg menjanja).
- Događaj traje 30 minuta i počinje u trenutak isteka. Poseban događaj za raniji podsetnik koji je već prošao se ne pravi.
- Kartica je „u kalendaru“ dok ima zapisane događaje (`calendar_events`).
- Pri brisanju kartice događaji se brišu tek kad prođe vreme za „Poništi“.

## 12. Prikaz dokumenta

- Ako je zaključan, prvo otisak (§13). Zatim prednja strana; tap ili dugmad „Prednja strana“ i „Zadnja strana“ okreću karticu (animacija okretanja); pasoš sa više strana se prevlači.
- Pun ekran sa zumom prstima (dva prsta, dupli tap), uz prelazak na drugu stranu. Crta se u istom prozoru, pa FLAG_SECURE važi i tu.
- Dokument bez slika se crta kao kartica: boja, vrsta, ime i broj.
- U listi, otključan dokument čiji je naziv isti kao vrsta („Lična karta“) umesto vrste pokazuje ime vlasnika.
- Polja ispod slike, dugme „Kopiraj“ uz broj. Bankovna kartica: §5.1.
- Datum isteka: „Važi do 12. 3. 2029.“ i „još 2 god. i 9 mes.“; narandžasto kad ističe za manje od 60 dana, crveno kad je istekao. Ispod: podsetnici i prekidač „Upiši u kalendar telefona“ (§11.4).
- Ako dokument ima kod, prikazuje se kao u §6.3.

## 13. Bezbednost

- **Zaključavanje po kartici:** BiometricPrompt (otisak, lice klase 3, ili PIN/šablon telefona; na Androidu 8–10 i slabija biometrija, jer tamo jaka ne ide uz PIN). Bankovne kartice su uvek zaključane; ostale vrste po izboru. Jedno otključavanje otvara sve zaključane kartice; važi dok je aplikacija otvorena i još 1 minut posle izlaska.
- Izmena zaključane kartice traži otisak jednom, pri ulasku u formu.
- **Telefon bez zaključanog ekrana:** zaključane kartice se otvaraju bez pitanja, uz upozorenje „Telefon nema zaključan ekran“; prekidač „Zaključaj otiskom“ je isključen, a nova bankovna kartica ne može da se doda.
- **FLAG_SECURE na zaključanim karticama** (prikaz, forma i forma nove bankovne kartice): nema screenshota, snimanja ekrana ni sličice u skorašnjim aplikacijama. Kartice bez zaključavanja (npr. lična karta bez zaključavanja ili Maxi) nemaju tu zabranu.
- **Lista ne otkriva zaključane podatke:** na kartici u listi je samo naziv i boja, bez broja i slike.
- **Clipboard:** osetljiv sadržaj, briše se posle 60 sekundi (§5.1).
- Slike i podaci su u privatnom folderu aplikacije, nikad u galeriji ni u deljenom skladištu. Štite ih šifrovanje telefona i izolacija aplikacija; dodatnog šifrovanja nema (odluka 1, §19).
- Bez dozvole za internet: podaci odlaze sa telefona samo kroz Auto Backup, kalendar i izvoz koji ti pokreneš.

## 14. Backup

### 14.1 Android Auto Backup

- `android:allowBackup="true"`, pravila za Android 12+ (`dataExtractionRules`) i za Android 8–11 (`fullBackupContent`).
- U backup ulaze baza (sa podsetnicima), slike i podešavanja. Ne ulaze keš, privremeni fajlovi (`tmp/`) ni `alarms.xml` (kada su podsetnici poslednji put dati i lista kartica koje traže svoje događaje), jer to pripada jednom telefonu.
- Backup u oblak ide samo ako telefon ima zaključan ekran, jer je tada šifrovan kraj-do-kraja (`disableIfNoEncryptionCapabilities="true"`, a na starijim `requireFlags="clientSideEncryption"`).
- Prenos sa starog na novi telefon (kabl ili Wi-Fi pri podešavanju) nosi isto.
- Kada ide backup, bira Android (otprilike jednom dnevno, na Wi-Fi-ju i punjaču), ne aplikacija.
- Google čuva najviše 25 MB po aplikaciji; preko toga backup ne radi uopšte. Kartice lojalnosti zauzimaju nekoliko KB, a dokument sa dve strane oko 1 MB, pa staje 20+ dokumenata.
- Aplikacija ima svoj `BackupAgent` (`KodoBackupAgent`, uz `fullBackupOnly="true"`), samo da zapiše kada je backup poslednji put išao, granicu koju je Android dao i da li je backup odbijen jer je aplikacija preko nje. Zapis je u `noBackupFilesDir`, pa ne putuje sa backup-om. Beleži se samo šifrovan backup (zastavica `FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED`): bez nje pravila ne puštaju ništa, a Android prazan backup odbija. Prenos na novi telefon se ne beleži kao backup.
- Posle vraćanja agent vraća i jezik aplikacije: na Androidu 13+ jezik se čuva van fajlova aplikacije (`LocaleManager`), pa ga Android ne vrati uvek sam.
- Zauzeće je procena: baza, fajlovi (bez `tmp/`) i podešavanja (bez `alarms.xml`).
- Podešavanja („Podaci“) prikazuju „Auto Backup · 965 KB od 25 MB“. Ekran „Backup“ prikazuje stanje („Radi“, „Isključen“ kad telefon nema zaključan ekran, „Nije uspeo“ kad je aplikacija preko granice), traku zauzeća i kada je backup poslednji put išao. Od 20 MB traka je crvena i piše da ručni izvoz nema ograničenje.
- Posle vraćanja na novom telefonu aplikacija ponovo zakaže podsetnike (§11.3). Za kalendar vidi §14.4.

### 14.2 Ručni izvoz

- „Sačuvaj fajl…“ otvara sistemski izbor fajla (`ACTION_CREATE_DOCUMENT`), gde možeš izabrati Google Drive, Downloads ili USB. Ime: `KodoPocket-2026-12-17.json`.
- Biraš: **samo kartice** (lojalnosti i ostale, bez dokumenata) ili **sve** (sa dokumentima i slikama). Uz svaki izbor piše broj stavki i približna veličina fajla.
- **Lozinka je opciona.** Polje za lozinku ima dugme za prikaz; kad je upisana, pojavi se polje „Ponovi lozinku“, a izvoz čeka da se slože. Ispod je obaveštenje u tri stanja:
  - sa lozinkom (zeleno): „Fajl će biti šifrovan. Lozinku zapamti: bez nje fajl ne može da se otvori.“
  - bez lozinke, a u izvozu su dokumenti ili zaključane kartice (žuto): „Preporučujemo lozinku. Bez nje svako ko dođe do fajla vidi sve podatke, i brojeve bankovnih kartica.“ Izvoz bez lozinke je i dalje dozvoljen.
  - inače (neutralno): „Lozinka je opciona. Za kartice lojalnosti obično nije potrebna, ali ne škodi.“
- Ako su u izvozu zaključane kartice, a aplikacija je zaključana (telefon ima zaključan ekran), izvoz prvo traži otključavanje (§13).
- Lozinka se ne čuva u stanju ekrana i briše se iz memorije posle izvoza. Izvoz se završava i ako napustiš ekran; ako ne uspe, započeti fajl se briše.
- **Šifrovanje:**
  - Lozinka se normalizuje (Unicode NFC) i piše kao UTF-8; PBKDF2-HMAC-SHA256, 600 000 iteracija, so od 16 nasumičnih bajtova.
  - Iz tog ključa HMAC-om nastaju dva: ključ za AES-256-GCM i 8 bajtova „provere“. Provera je u fajlu, pa pogrešna lozinka daje „Pogrešna lozinka“ pre dešifrovanja, a izmenjen fajl „Fajl je oštećen“.
  - Sadržaj se šifruje u delovima od 64 KiB (STREAM): svaki deo ima svoj GCM tag, a nonce je 7 nasumičnih bajtova + redni broj dela (4 bajta) + oznaka poslednjeg dela (1 bajt). Skraćen, ispremeštan ili izmenjen fajl ne prolazi. AAD je `kodopocket-backup:1`.
  - Šifruje se `{"settings": …, "cards": […]}`, a `payload` je base64 šifrovanih delova. Šifrovan fajl je zato za oko trećinu veći od nešifrovanog.
- Slike idu u isti JSON kao base64, pa je izvoz jedan fajl. Pisanje i čitanje idu u toku (streaming), kroz sopstveni čitač i pisač JSON-a: dugi stringovi (slike) se čitaju u delovima, pa ni fajl od 30 MB ne puni memoriju.

Nešifrovan fajl:

```json
{
  "format": "kodopocket-backup",
  "version": 1,
  "exportedAt": "2026-12-17T10:15:00Z",
  "appVersion": "1.0.0",
  "encrypted": false,
  "settings": {
    "reminderTime": "09:00",
    "defaultReminders": ["2M", "1W", "1D"],
    "theme": "system",
    "cardOrder": "manual",
    "fullBrightness": true
  },
  "cards": [
    {
      "id": "7d0c2f5e-1b7a-4c1e-9a52-0f3d6c1e2b44",
      "kind": "LOYALTY",
      "title": "Maxi",
      "color": "#D32F2F",
      "code": { "format": "EAN_13", "value": "2900000123458" },
      "displayNumber": null,
      "holderName": null,
      "documentNumber": null,
      "securityCode": null,
      "issuer": null,
      "note": null,
      "favorite": true,
      "locked": false,
      "expiry": null,
      "reminders": { "mode": "DEFAULT", "own": [] },
      "calendar": false,
      "sortIndex": 0,
      "useCount": 12,
      "lastUsedAt": "2026-12-17T18:40:00Z",
      "createdAt": "2026-12-17T09:00:00Z",
      "updatedAt": "2026-12-17T09:00:00Z",
      "images": [
        { "side": "FRONT", "width": 1200, "height": 760, "data": "…base64 JPEG…" }
      ]
    }
  ]
}
```

- `expiry` je `{ "date": "2029-10-03", "time": null }` ili `null`; `reminders.mode` je `DEFAULT`, `CUSTOM` ili `NONE`, a `own` lista kao `defaultReminders`.
- `calendar` kaže da je kartica bila u kalendaru; id-jevi događaja ne idu u fajl, jer pripadaju jednom telefonu (§14.4).
- Boja je `#RRGGBB` ili `#AARRGGBB`. Strana slike je `FRONT`, `BACK` ili `PAGE` (pasoš).

Šifrovan fajl ima isti omotač, a umesto `settings` i `cards` šifrovan sadržaj:

```json
{
  "format": "kodopocket-backup",
  "version": 1,
  "exportedAt": "2026-12-17T10:15:00Z",
  "appVersion": "1.0.0",
  "encrypted": true,
  "kdf": { "name": "PBKDF2-HMAC-SHA256", "iterations": 600000, "salt": "…" },
  "cipher": { "name": "AES-256-GCM-STREAM", "segmentSize": 65536, "nonce": "…", "check": "…" },
  "payload": "…"
}
```

### 14.3 Uvoz

1. Fajl se bira na tri mesta: „Uvezi iz fajla“ na ekranu „Backup“ (`ACTION_OPEN_DOCUMENT`, radi i sa Google Drive-a), „Imaš backup fajl? Uvezi ga“ na praznom početnom ekranu (nov telefon) i „Otvori pomoću → KodoPocket“ za `.json` fajl (samo `content:` adrese).
2. Provera fajla:
   - da je JSON i da je `format` = `kodopocket-backup`, inače „Ovo nije KodoPocket backup“;
   - da `version` nije novija od one koju aplikacija zna („Fajl je iz novije verzije. Ažuriraj KodoPocket, pa ga uvezi ponovo.“);
   - šifrovan fajl traži lozinku; pogrešna lozinka → „Pogrešna lozinka“ (polje ostaje), izmenjen ili skraćen fajl → „Fajl je oštećen“;
   - fajl koji telefon ne može da pročita (npr. nije preuzet sa mreže) i nedostatak mesta imaju svoje poruke i dugme „Izaberi drugi fajl“;
   - svaka kartica: `id` (slova, cifre i crtice, do 64 znaka) i jedinstven u fajlu, poznata vrsta, naziv, kod ispravan za svoj format (uzima se normalizovan, npr. EAN-8 bez razmaka), ispravni datumi i podsetnici, slike koje se dekodiraju (do 20 MB i 8000 px po strani). Pasoš ima do 4 strane, ostale vrste najviše jednu prednju i jednu zadnju. Nepoznata boja postaje boja vrste. Bankovna kartica je uvek zaključana. Najviše 5000 kartica.
   - Neispravne kartice se preskaču i nabrajaju sa razlogom, npr. „„Pogrešan EAN“ se preskače: EAN-13: Kontrolna cifra se ne slaže (očekivano 8). Proveri broj.“
3. Slike iz fajla se odmah upisuju kao privremene, u `tmp/import/`. Uvoz živi samo u memoriji, pa se taj folder prazni pri svakom pokretanju aplikacije, pre prvog novog uvoza; napušten uvoz ne ostavlja slike dokumenata.
4. Pregled pre uvoza: fajl (ime, veličina, datum izvoza, „lozinka prihvaćena“), „Provera fajla“ i tri broja: novih, već postoji (i koliko je u fajlu novijih), neispravnih.
5. Izbor:
   - **Spoji:** nove se dodaju na kraj ručnog redosleda. Ista kartica (isti `id`, ili ista vrsta, format i vrednost koda) ostaje u novijoj verziji (`updatedAt`) i zadržava `id` sa telefona; broj korišćenja je veći od dva. Ništa se ne briše.
   - **Zameni sve** (crveno): posle još jedne potvrde („Obrisaće se sve kartice sa telefona (17), a ostaće samo one iz fajla (16). Ovo ne može da se poništi.“) telefon ima tačno ono što je u fajlu, u redosledu iz fajla.
   - **Otkaži.**
6. Uvoz je sve ili ništa: prvo se nove slike premeste iz `tmp/import/`, pa se u jednoj transakciji promeni baza, pa se obrišu stare slike. Ako bilo šta pukne pre promene baze, ostaje stanje od pre uvoza. Uvoz se završava i ako napustiš ekran.
7. Podešavanja iz fajla (vreme i lista podsetnika, tema, redosled, puna svetlina) se uzimaju uz „Zameni sve“ i kada telefon nije imao nijednu karticu (nov telefon). Jezik nije u fajlu: on je sistemsko podešavanje aplikacije.
8. Posle uvoza: podsetnici se ponovo zakažu, obaveštenja obrisanih kartica se uklone, događaji obrisanih kartica se brišu iz kalendara, a izmenjenih se ponovo upisuju. Kartice koje su u fajlu bile u kalendaru traže svoje događaje (§14.4).
9. Kraj: „Uvezeno“ (nove: 5 · ažurirane: 2 · već bile tu: 9) ili „Zamenjeno“ (na telefonu su sada kartice iz fajla: 16), i „Gotovo“ vraća na listu.

### 14.4 Kalendar posle vraćanja

Id događaja važi samo na jednom telefonu: posle Auto Backup-a na drugom telefonu isti id može biti tuđi događaj. Zato:

- Svaki događaj koji aplikacija upiše nosi oznaku aplikacije (`Events.CUSTOM_APP_PACKAGE` = `app.kodopocket`, `CUSTOM_APP_URI` = `kodopocket://card/<id>`). Aplikacija briše i menja **samo događaje sa svojom oznakom**.
- Pri svakom pokretanju veze ka događajima koji ne postoje ili nisu njeni se brišu. Takva kartica, i svaka koja je u uvezenom fajlu bila u kalendaru, traži svoje događaje: isti naslov (na engleskom, srpskom latinicom ili ćirilicom), početak do 36 sati od očekivanog, bez oznake ili sa oznakom te kartice. Nađene označi kao svoje i poveže.
- Google kalendar na novom telefonu može da stigne kasnije, pa se traženje ponavlja pri svakom pokretanju 7 dana. Bez dozvole za kalendar kartice čekaju na nju; posle dozvole traženje ide odmah.
- „Dodaj u kalendar“ prvo preuzme takve događaje, pa ih zameni novim u izabranom kalendaru, da ne budu dva puta.
- Izabrani kalendar se posle vraćanja nalazi po nalogu i imenu, ako mu se id promenio. Kalendar koji je preimenovan na istom telefonu (isti id i nalog) ostaje izabran, pod novim imenom.
- Događaji iz Faze 6 nemaju oznaku: pri prvom pokretanju nove verzije nađu se po naslovu i vremenu i dobiju je.

## 15. Model podataka (Room)

```
cards
  id              TEXT PK (UUID; isti i u izvozu, zbog spajanja)
  kind            TEXT     LOYALTY | ID_CARD | PASSPORT | DRIVING_LICENSE | BANK_CARD | HEALTH_CARD | OTHER
  title           TEXT
  color           INTEGER  (ARGB)
  codeFormat      TEXT?    EAN_13 | EAN_8 | UPC_A | … | QR_CODE | AZTEC | DATA_MATRIX | PDF417
  codeValue       TEXT?
  displayNumber   TEXT?
  holderName      TEXT?
  documentNumber  TEXT?    (za bankovnu karticu: ceo broj kartice)
  securityCode    TEXT?    (CVV, samo bankovna kartica)
  issuer          TEXT?    (banka, izdavač)
  expiryDate      TEXT?    (ISO datum, poslednji dan važenja)
  expiryTime      TEXT?    (HH:mm; null = vreme iz podešavanja)
  remindersMode   TEXT     DEFAULT | CUSTOM | OFF
  note            TEXT?
  favorite        INTEGER
  locked          INTEGER  (za BANK_CARD uvek 1)
  sortIndex       INTEGER
  useCount        INTEGER
  lastUsedAt      INTEGER?
  createdAt       INTEGER  (ms)
  updatedAt       INTEGER  (ms)

card_images
  id        TEXT PK
  cardId    TEXT FK → cards.id (ON DELETE CASCADE)
  side      TEXT     FRONT | BACK | PAGE
  position  INTEGER
  fileName  TEXT     (files/images/<id>.jpg)
  width     INTEGER
  height    INTEGER

card_reminders            (samo kad je remindersMode = CUSTOM)
  cardId    TEXT FK → cards.id (ON DELETE CASCADE)
  amount    INTEGER
  unit      TEXT     HOURS | DAYS | WEEKS | MONTHS

calendar_events
  cardId     TEXT FK → cards.id
  calendarId INTEGER
  eventId    INTEGER
  role       TEXT     EXPIRY | EARLY_REMINDER
```

Kartica lojalnosti sačuvana kao slika (§7.2) ima jednu sliku, `FRONT`. Lista i ekran kartice čitaju broj slika iz `card_images` uz karticu, bez nove kolone.

Šema baze se izvozi od prve verzije, a migracije se testiraju.

## 16. Podešavanja

- **Tema:** sistemska (prati telefon, podrazumevano), svetla, tamna. Menja se odmah, bez ponovnog pokretanja. Ekran sa kodom ostaje beo i u tamnoj temi (§6.3).
- Jezik: sistemski, engleski, srpski latinica, srpski ćirilica.
- Puna svetlina pri prikazu koda (uključeno).
- **Podsetnici:** podrazumevana lista (dodaj ili ukloni interval), vreme isteka (9:00), stanje obaveštenja (dodir uključuje), uputstvo za štednju baterije (Xiaomi, Samsung, Huawei).
- **Kalendar:** izabrani kalendar, „Automatski dodaj u kalendar“, „Događaji u kalendaru“ sa brojem stavki u kalendaru („U kalendaru: 2 od 4 stavke“) (§11.4).
- **Brz pristup:** „Vidžet na početnom ekranu“ i „Pločica u brzim podešavanjima“ (§10).
- **Podaci:** „Backup, izvoz i uvoz“ sa zauzećem Auto Backup-a; vodi na ekran „Backup“ (§14).
- **O aplikaciji:** „Pomoć i saveti“, „Licence otvorenog koda“ i verzija, uz „Bez reklama, bez naloga, bez interneta“.
  - Pomoć: kratki saveti u pet celina (na kasi, dodavanje, dokumenti i zaključavanje, podsetnici, backup i nov telefon). Među njima je i da screenshot koda koji se menja ne radi na kasi (§7.2) i da neki čitači na kasi čitaju samo papir, pa kasir kuca broj.
  - Licence: spisak pravi build iz biblioteka koje su stvarno u aplikaciji (zadatak `generate<Variant>Licenses`, fajl `assets/licenses.json`): grupe biblioteka po licenci, pun tekst licence otvorenog koda (Apache 2.0, MIT), link na Google-ove uslove (ML Kit, Android SDK) i obaveštenja koja ML Kit i Play usluge nose za delove unutar sebe. Biblioteka iz grupe za koju licenca nije upisana u `app/build.gradle.kts` ruši build, pa nova biblioteka ne može da prođe bez licence.

## 17. Privatnost i Play pravila

- Sve za Play (tekstovi na engleskom i srpskom, grafike, politika privatnosti i odgovori za formulare u Play Console-u) je u `play/`; uputstvo je `play/README.md`.
- Dozvole: `CAMERA` (skeniranje kartica), `USE_BIOMETRIC`, `POST_NOTIFICATIONS` i `RECEIVE_BOOT_COMPLETED` (podsetnici), `READ_CALENDAR` i `WRITE_CALENDAR` (samo uz „Dodaj u kalendar“). Bez `INTERNET`, bez dozvole za galeriju, bez dozvole za tačne alarme. Nijedna ne traži posebnu deklaraciju na Play-u.
- **Data safety:** aplikacija sama ništa ne šalje. Ali ML Kit Document Scanner i Text Recognition rade u Google Play uslugama, koje imaju svoj internet, i šalju Google-u dijagnostiku: model uređaja, verziju Androida i aplikacije, merenja brzine, kodove grešaka i identifikator instalacije, nikad slike ni tekst. Zato prijavljujemo, kao DokuPal: *Diagnostics*, *Other app performance data* i *Device or other IDs*: prikuplja se, ne deli se, obavezno je, svrha *Analytics*, šifrovano u prenosu; nema zahteva za brisanje.
- Čitanje bar kodova je ML Kit u samoj aplikaciji: bez dozvole za internet njegova statistika ne napušta telefon. Zato se `INTERNET` uklanja iz manifesta i kad ga doda neka biblioteka, i to se proverava u spojenom manifestu svakog builda.
- Ne računa se kao prikupljanje: Auto Backup (ide samo šifrovan s kraja na kraj, §14.1, pa ga ni Google ne može pročitati), kalendar i izvoz u fajl (pokreće ih korisnik, za sebe).
- Politika privatnosti: `play/privacy-policy.html`, javno na GitHub Pages repoa `kodopocket-android` (adresa u `play/README.md`). Kontakt je isti mejl kao u Play Console-u.
- Snimci ekrana u prodavnici imaju samo izmišljene prodavnice, ime i brojeve (`play/screenshots/make_demo.py`), nijedan pravi brend ni dokument. Bankovne kartice nema, jer je zaključana (FLAG_SECURE).
- U opisu piše da KodoPocket ne plaća: čuva podatke kartice, a nije novčanik za plaćanje. Zato je odgovor na „Financial features“: nema ih.

## 18. Rizici

- **Telefoni bez Google Play usluga** (noviji Huawei): Document Scanner ne radi. Rezerva: fotografija kamerom ili iz galerije i jednostavno ručno sečenje. Skeniranje bar i QR kodova radi i tu (ugrađeni ML Kit model).
- **Ceo broj bankovne kartice i CVV bez dodatnog šifrovanja** (odluke 1 i 3): štite ih šifrovanje telefona, otisak, FLAG_SECURE i maskiranje. Na rutovanom ili zaraženom telefonu ta zaštita je slabija.
- **Izvoz bez lozinke** sa bankovnim karticama: ko dođe do fajla, ima kartice. Zato istaknuto obaveštenje (§14.2).
- **25 MB za Auto Backup** (§14.1): upozorenje u podešavanjima; ručni izvoz nema ograničenje.
- **Podsetnici na Xiaomi i sličnim telefonima** mogu da kasne zbog štednje baterije (§11.3).
- **Kase i ekrani:** neke starije kase sa laserskim čitačem ne čitaju kod sa ekrana telefona. Tada pomaže broj ispod koda.
- **Veliki izvoz:** 20 dokumenata daje JSON od oko 25–30 MB (šifrovan oko 35–40 MB). Zato streaming, a nedostatak mesta ima svoju poruku.

## 19. Odluke i otvorena pitanja

| # | Pitanje | Odluka (17. 12. 2026) |
|---|---|---|
| 1 | Dodatno šifrovanje dokumenata ključem iz Keystore-a | **Ne.** Auto Backup vraća sve |
| 2 | Šta se zaključava | **Dokumenti**, ne cela aplikacija |
| 3 | Bankovna kartica | **Ceo broj** (i datum, ime, CVV), za plaćanje preko interneta. Bankovne kartice su **uvek zaključane**; lična karta, pasoš i ostalo po izboru |
| 4 | Lozinka pri izvozu | **Opciona**, uz obaveštenje da je preporučena |
| 5a | Podsetnici za istek | **Da, odmah**, sa intervalima po izboru i upisom u kalendar telefona |
| 6 | Dodatni formati kodova | **Da**, svi iz §6.1 |
| 7 | Predlog izgleda pre koda | **Da**; izgled odobren 17. 12. 2026. |
| 8 | Čitanje podataka sa slike (MRZ, broj kartice) | **Da**, u fazi dokumenata (§7.5) |
| — | Omiljene (novi zahtev) | Kartice i dokumenti mogu biti omiljeni i lako dostupni (§10) |
| — | Tema (novi zahtev) | Izbor u podešavanjima: sistemska, svetla, tamna (§16) |

Otvorenih pitanja nema.

## 20. Dnevnik odluka

- 17. 12. 2026: početni zahtev. Kartice lojalnosti (kamera, slika ili screenshot, ručni unos; EAN-13, EAN-8, Code 128, Code 39, QR), prikaz ZXing-om uz punu svetlinu, izmena i brisanje, Auto Backup i ručni JSON izvoz/uvoz sa „Spoji“ i „Zameni sve“. Bez reklama i naloga, sve lokalno. Dodato u istom zahtevu: dokumenti (lična karta prednja i zadnja strana, pasoš, bankovna kartica…), unos uglavnom kamerom i screenshotom.
- 17. 12. 2026: odgovori na pitanja 1–7 (tabela u §19). „Šifrovanje“ iz odgovora 2 i 3 je primenjeno kao **zaključavanje otiskom ili PIN-om**, jer je odgovor 1 isključio dodatno šifrovanje. Novi zahtevi: omiljene sa brzim pristupom, podsetnici sa proizvoljnim intervalima (npr. 2 meseca, 1 nedelja, 1 sat), upis u kalendar.
- 17. 12. 2026: izgled odobren (10 ekrana). Dodat ekran podešavanja sa izborom teme (sistemska, svetla, tamna). Čitanje MRZ-a i broja kartice sa slike ulazi u aplikaciju (pitanje 8).
- 17. 12. 2026: kostur projekta (Faza 0). Podešavanja su u SharedPreferences umesto DataStore-a, jer se jezik mora pročitati pre prvog ekrana (kao u RCH); idu u Auto Backup sa ostalim. Build sam proverava da spojeni manifest nema `INTERNET`.
- 17. 12. 2026: kartice lojalnosti (Faza 1). ZXing je ušao već sada, za pregled koda uživo u formi; svih 13 formata se crta i čita nazad u JVM testovima. Data Matrix koristi ZXing-ov „minimalni“ koder, jer jedino on prima ćirilicu. Dok ekran sa kodom ne stigne (Faza 2), dodir na karticu otvara formu. Prekidač „Zaključaj otiskom“ i slike strana dolaze sa Fazom 5.
- 17. 12. 2026: kod na kasi (Faza 2). Okretanje je u samom prikazu, ne rotacija ekrana. Kod koristi celu širinu belog panela, pa je QR oko 65 % širine ekrana umesto 47 %. Treće dugme je „Na početni ekran“ dok slike kartice ne stignu (Faza 5). Prečica otvara aplikaciju iz početka, sa listom ispod, kao sve prečice. Tamni tasteri na skoro crnim karticama (crna, tamnoplava) ne bi se videli, pa su tu svetli. U formi se polje za broj i red ispod njega (kontrolna cifra, greška) pomeraju iznad tastature.
- 17. 12. 2026: skeniranje kamerom (Faza 3). Kod se ne uzima iz prvog kadra: mora da se ponovi i da bude sam u kadru 300 ms, jer kartica sa QR-om i bar kodom često prvo da QR, a drugi kod se pojavi tek posle. ML Kit-ov ugrađeni model je u samoj aplikaciji (oko 5 MB po procesoru; Play šalje telefonu samo njegov). R8 u release verziji briše konstruktore ML Kit delova koje ML Kit pravi po imenu, pa skener pada samo u release verziji; pravilo za to je u `proguard-rules.pro`. Release verzija se zato uvek proverava skeniranjem.
- 17. 12. 2026: kod sa slike i screenshota (Faza 4). „Sačuvaj kao sliku“ dobija sečenje odmah, a ne tek sa dokumentima, jer bi ceo screenshot na kasi bio sitan. Osnova `ImageStore`-a (JPEG 2000 px / 85, privremeni fajlovi, brisanje sa karticom) zato stiže u Fazi 4; više slika po kartici ostaje za Fazu 5. Deljena slika ne zatvara započetu formu. Release verzija je proverena čitanjem sa slike (ML Kit sa bitmape, `ImageDecoder`).
- 17. 12. 2026: dokumenti, bankovne kartice i zaključavanje (Faza 5). Jedno otključavanje važi za sve zaključane kartice (inače bi svaka tražila otisak posebno). Na telefonu bez zaključanog ekrana zaključane kartice se otvaraju uz upozorenje, jer bi inače ostale zauvek nedostupne. Skener se otvara odmah posle izbora vrste. Pol i datum rođenja idu u belešku samo na dugme. Model za čitanje teksta preuzimaju Google Play usluge, pa aplikacija ostaje bez interneta. Na izmišljenim slikama ML Kit je čitao `<` kao `K` i `«` i delio duge redove, pa je čitanje MRZ-a otpornije na to (§7.5). Release verzija je proverena čitanjem MRZ-a.
- 18. 12. 2026: podsetnici za istek i kalendar (Faza 6). Forma nema deo za podsetnike: nova kartica dobija podrazumevane, a menjaju se na ekranu „Podsetnici“, kao na odobrenom izgledu. Kada uključiš „Posebni“, lista počinje kao kopija podrazumevane. Obaveštenje „istekao/istekla“ bi zavisilo od roda naziva, pa piše „više ne važi“. Kalendar se upisuje kroz `CalendarContract` (dozvole `READ_CALENDAR` i `WRITE_CALENDAR`); događaji se pri izmeni brišu i pišu ponovo, i to samo kad se promene naziv, datum, vreme ili podsetnici. Prijemnik za restart i promenu vremena nije dostupan drugim aplikacijama (`exported="false"`), a sistem ga ipak budi: provereno restartom emulatora.
- 18. 12. 2026: backup (Faza 7).
  - Umesto kotlinx.serialization, sopstveni čitač i pisač JSON-a u toku: kotlinx čita string ceo, a slika je string od nekoliko MB. Format je proveren JVM testovima (čitanje, šifrovanje, preskakanje neispravnih kartica, „Spoji“ i „Zameni sve“).
  - AES-GCM u delovima od 64 KiB, jer Android-ov GCM vraća dešifrovan sadržaj tek kad proveri ceo fajl, pa bi fajl od 30 MB bio ceo u memoriji. „Provera“ iz lozinke razlikuje pogrešnu lozinku od oštećenog fajla.
  - Događaji u kalendaru dobijaju oznaku aplikacije, a aplikacija briše samo svoje (§14.4): posle Auto Backup-a na drugom telefonu stari id-jevi mogu biti tuđi događaji.
  - Izvoz zaključanih kartica traži otključavanje. Prazan početni ekran ima „Uvezi“, za nov telefon.
  - „Samo kartice“ znači kartice lojalnosti i ostale (bez dokumenata), jer i „Ostalo“ (članska, prevoz) nema osetljive podatke.
  - Provereno na emulatoru: izvoz sa i bez lozinke, pogrešna lozinka, „Otvori pomoću“ iz Files, „Spoji“ i „Zameni sve“ sa neispravnim karticama, test u krug (izvoz, brisanje aplikacije, instalacija, uvoz daje isti fajl i iste događaje u kalendaru) i release verzija. Test Auto Backup-a traži lokalni transport na emulatoru.
- 18. 12. 2026: Auto Backup test i kalendar po stavci.
  - Auto Backup proveren na emulatoru sa lokalnim transportom (uz `is_encrypted=true`, inače transport odbija prazan backup): backup od 697 KB, brisanje aplikacije, instalacija vraća bazu, slike i podešavanja (identični pre i posle), alarm se ponovo zakazuje, događaji u kalendaru su opet povezani. Agent je beležio i odbijen prazan backup; sada beleži samo šifrovan. Jezik se nije vraćao na Androidu 13+, pa ga agent vraća posle vraćanja.
  - Kalendar: dugme „Dodaj u kalendar“ na ekranu dokumenta postalo je prekidač (dodaj i ukloni na istom mestu), a podešavanja dobijaju ekran „Događaji u kalendaru“ za sve stavke odjednom. Merilo je datum isteka, ne vrsta: zdravstvena kartica sa datumom isteka (npr. evropska) ga ima, a bez datuma nema.
- 19. 12. 2026: provera na telefonu (Xiaomi 13, HyperOS, Android 16), uz tvoje slike kartica iz galerije.
  - Radi: jezici i teme, puna svetlina i ekran koji se ne gasi na kasi, 9 kartica lojalnosti sa fotografija (EAN-13, Code 128, QR), „Podeli → KodoPocket“ iz Galerije, prečica omiljene na ikonici i na početnom ekranu, MRZ prave lične karte i pasoša (polja tačna), crn screenshot forme bankovne kartice, upit za otisak (otkazivanje ostavlja karticu zaključanu), događaj u Google kalendaru (sinhronizovan) sa uklanjanjem i „Poništi“.
  - Ispravljeno: kod sa fotografije kamere u punoj veličini nije bio pronađen (§7.2); datum bankovne kartice „1230“ je postajao „12/03“ (§5.1); „Na početni ekran“ na Xiaomi telefonu nije radio ništa bez Xiaomi dozvole, sada objašnjava gde je (§10); uputstvo za bateriju za HyperOS (§11.3); naziv Xiaomi kalendara na telefonu (§11.4).
- 20. 12. 2026: pristupačnost i veliki ekrani (Faza 8).
  - Provereno na telefonu i emulatoru: na svim ekranima svako dugme ima naziv za čitač ekrana i najmanje 48 dp (jedino je ručica donjeg panela uža, a to je Material-ov deo koji čitač ekrana preskače). Inicijali na kartici se ne čitaju, jer samo ponavljaju naziv.
  - Kontrast: tekst na svih 16 boja kartica i u obe teme ima najmanje 4,5 : 1. Boja okvira (`outline`) je bila 1,3 : 1 u svetloj i 1,8 : 1 u tamnoj temi, pa se isključen prekidač i okvir polja jedva videli; sada je 3,1 : 1 i više.
  - Tekst od 200 %: kartice u listi postaju više, inicijali ostaju iste veličine, dugmad ispod koda idu po dva u red, nazivi tema se smanjuju koliko treba da stanu u jedan red.
  - Horizontalno i tablet: vidi §9; krugovi boja ne rastu preko 52 dp.
- 20. 12. 2026: pomoć i licence (Faza 8), §16. Licence se ne pišu ručno, jer aplikacija preko ML Kit-a i CameraX-a ima oko 140 biblioteka. Tekst licence se na ekranu prelama po pasusima, jer su fajlovi licenci prelomljeni na 80 znakova. Ćirilica: malo „backup“ je postajalo „бацкуп“ (sada „бекап“), a „Wi-Fi“, „Downloads“ i „ML Kit“ su bili napola preslovljeni; sada ostaju latinicom.
- 20. 12. 2026: Play listing, politika privatnosti i Data safety (Faza 8), §17. Raniji tekst §17 je tvrdio da aplikacija ništa ne prikuplja; to važi za aplikaciju, ali ne i za ML Kit u Google Play uslugama, pa se dijagnostika sada prijavljuje kao kod DokuPal-a. Snimci ekrana su sa emulatora, sa izmišljenim podacima uvezenim kroz „Uvezi iz fajla“. Usput ispravljeno: dugmad ispod koda na kasi ostavljala su prazno mesto desno kad ih je manje od 4 (sada popune red); kalendar preimenovan u aplikaciji za kalendar prestajao je da bude izabran (§14.4).
- 20. 12. 2026: javni repo `ruperstilcki/kodopocket-android` i CI (Faza 8). Pre objave proverena cela git istorija: nema pravih dokumenata, slika osim izmišljenih snimaka za Play, ključeva ni ličnih brojeva (samo poznati test brojevi i izmišljeni MRZ). `ci.yml` proverava pull request-ove i druge grane (testovi, lint, release build); `play.yml` na `main` pušta testove, a potpisan AAB pravi i šalje tek kad postoje tajne za upload ključ i Play (`play/README.md`, odeljak 4).
- 20. 12. 2026: druga provera na telefonu (Xiaomi 13, HyperOS, Android 16), sa tvojim pravim karticama lojalnosti i izmišljenim test karticama.
  - Otisak: zaključana kartica traži otisak; posle 15 s van aplikacije ostaje otvorena, posle 70 s ponovo traži otisak (§13). Izvoz koji sadrži zaključanu karticu traži otisak pre čuvanja.
  - Kamera: Laguna (EAN-13) i Vulkan (Code 128) sa pravih kartica daju isti broj kao ranije sa fotografija.
  - Restart: HyperOS šalje obaveštenje o pokretanju telefona oko minut posle otključavanja, bez posebne dozvole za automatsko pokretanje; podsetnik je ponovo zakazan i stigao je u svom prozoru od 10 minuta (§11.3).
  - Brisanje pa uvoz: izvoz u Downloads, brisanje aplikacije, instalacija, uvoz sa praznog ekrana vraća svih 10 kartica bez razlike (naziv, broj, format, boja, zaključavanje, omiljene, redosled, broj korišćenja). Jezik se ne vraća, jer nije u fajlu (§14.3, tačka 7); vraća ga Auto Backup.
  - Ispravljeno: ekran uvoza je za fajl od 5 KB sačuvan u Downloads pisao „1 KB“, jer Downloads pamti veličinu iz trenutka kad je fajl napravljen prazan; sada se veličina čita iz samog fajla.
- 20. 12. 2026: Play Console i prvo izdanje (Faza 8); postupak je u `play/README.md`.
  - Kratak opis je imao „No ads“, a Play to smatra reklamnom rečju. Sada glasi „Loyalty cards and documents in one offline wallet. No account needed.“, odnosno „Kartice lojalnosti i dokumenti u novčaniku bez interneta i bez naloga.“ Da reklama nema, i dalje piše u punom opisu.
  - Automatska zaštita Play-a je isključena: Google bi posle otpremanja dodao proveru u kod i tražio instalaciju sa Play-a. Aplikacija je besplatna, kod je javan i radi bez interneta, pa ta provera ništa ne štiti, a Play bi objavio drugačiju aplikaciju od one iz builda.
  - Oznaka za slike napravljene veštačkom inteligencijom: ne. Ikonica i baner su nacrtani kodom (`play/graphics/render.py`), snimci su pravi ekrani sa izmišljenim podacima.
  - Upozorenje da nema simbola za native kod ostaje: sve native biblioteke (ML Kit za bar kodove, CameraX, androidx.graphics) stižu već očišćene od simbola, pa `ndk.debugSymbolLevel` nema šta da izvuče (probano i vraćeno). Upozorenje ne utiče na pregled.
  - Zatvoreni test je u svim zemljama, jer ga vide samo testeri sa liste.
- 22. 12. 2026: vidžet, pločica u brzim podešavanjima i deljenje kartice preko QR koda (Faza 10), na grani `faza-10-widget-qr` dok Google ne odobri aplikaciju.
  - Vidžet je pravljen sa `RemoteViews` umesto Glance-a: nema nove biblioteke ni licence, a pločice su obične. Raspored pločica računa `WidgetGrid` (JVM testovi) iz veličine koju launcher javi; Android 12+ dobija raspored za svaku veličinu.
  - Vidžet i pločica pokazuju sve omiljene, ne samo prve 4 kao prečice. Osvežava ih isto mesto koje usklađuje prečice, pa se menjaju samo dok je aplikacija otvorena, kao i kartice.
  - Pločica sa više omiljenih otvara listu, a ne listu sa filterom „Omiljene“: omiljene su ionako na vrhu, a filter bi tražio novu putanju kroz navigaciju.
  - QR za deljenje nosi tekst `kodopocket://card?…` umesto JSON-a: ASCII ga čita svaki čitač, a kamera telefona ga otvara direktno u KodoPocket-u. Dokument i bankovna kartica se ne dele ni kad neko sam napravi takav QR: vrsta postaje kartica lojalnosti. Naziv, kod i broj imaju gornju granicu, a nepoznata polja se preskaču, da bi novija verzija mogla da doda polja.
  - Provereno na emulatoru (Android 17), i u release verziji sa R8: QR sa ekrana „Podeli“ pročitan sa slike popunjava formu, `kodopocket://` adresa otvara formu, vidžet i pločica sa 0, 1, 2 i 5 omiljenih.
- 22. 12. 2026 (v0.17): Google je odobrio zatvoreni test, Faza 10 je spojena u `main`, a GitHub je poslao 0.2.0 (19) u zatvoreni test.
  - Provera na telefonu (Xiaomi 13, HyperOS) pokazala je da Xiaomi-jev Skener (kamera) `kodopocket://` prikazuje kao običan tekst, samo sa „Search“ i „Copy text“, iako telefon zna da tu adresu otvara KodoPocket. Kamere nude otvaranje samo za web adrese. Zato je QR od verzije 0.2.1 `https://` link (izbor korisnika), a kartica je u delu posle `#`, da ne bi stigla do servera čak ni kad se link otvori u pregledaču.
  - `assetlinks.json` mora da bude u korenu domena, pa je za njega napravljen javni repo `ruperstilcki.github.io`; stranica za telefone bez aplikacije je u ovom repou (`k/index.html`). Pored otiska Play ključa za potpisivanje, tu je i otisak debug ključa, da bi se veza proverila i na debug buildu.
