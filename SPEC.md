# KodoPocket: specifikacija

> Verzija 0.9 · 18. 12. 2026 · status: sve odluke donete (§19), izgled odobren; Faze 1–6 urađene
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
  data/      Room (entiteti, DAO, migracije), CardRepository, ImageStore, SettingsStore
  domain/    model (Card, CardKind, CodeFormat), provera kodova (kontrolne cifre, dozvoljeni znakovi),
             provera broja kartice (Luhn, mreža), predlozi prodavnica, računanje podsetnika
  scan/      CameraX + ML Kit analizator, čitanje koda sa slike, omotač za Document Scanner
  barcode/   ZXing: tekst → slika koda oštrih ivica
  reminders/ zakazivanje alarma, obaveštenja, ponovno zakazivanje posle restarta, kalendar
  backup/    format fajla, izvoz, uvoz (provera i plan spajanja), šifrovanje lozinkom
  security/  zaključavanje (BiometricPrompt), FLAG_SECURE, osetljiv clipboard
  ui/        navigation, theme, home, card, edit, scan, document, reminders, settings, backup
  util/      svetlina ekrana, formatiranje, prečice
app/src/main/res/xml/  data_extraction_rules.xml (Android 12+), backup_rules.xml (Android 8–11)
app/src/test/          provera kodova, Luhn, računanje podsetnika, format backup-a, spajanje
app/src/androidTest/   Room migracije, izvoz → uvoz u krug
play/                  Play listing i politika privatnosti (poslednja faza)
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
| Važi do | MM/GG; kartica važi do poslednjeg dana tog meseca |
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
- Jedan kod → kratko „EAN-13 · otvaram formu…“, pa forma. Više kodova → uokvireni su na slici, a ispod su dugmad; biraš tapom. Ako ML Kit ne nađe ništa, pokuša još dva puta: sa belom ivicom oko slike (kod isečen uz samu ivicu) i sa obrnutim bojama (svetao kod na tamnom ekranu).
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
- Ispod je mreža ostalih kartica (omiljene se ne ponavljaju) u razmeri prave kartice (85,6 × 54 mm): 2 kolone, 3 na tabletu ili horizontalno. Uz pretragu ili filter mreža prikazuje sve što odgovara, a traka se skriva.
- Kartica: boja, naziv, inicijali, ikonica vrste. Zaključane imaju katanac. Dokumenti koji su istekli ili uskoro ističu imaju oznaku.
- Gore pretraga i filteri: Sve · Kartice · Dokumenti · Omiljene.
- Redosled: najčešće korišćene (podrazumevano), po nazivu (srpska abeceda) ili ručno. Ručno se slaže na ekranu „Raspored kartica“ prevlačenjem za ručicu; čitač ekrana dobija „Pomeri gore“ i „Pomeri dole“.
- Tap otvara karticu. Dugo držanje: omiljena, izmeni, dodaj na početni ekran, obriši.
- Prazno stanje sa dugmetom „Dodaj prvu karticu“.

## 10. Omiljene i brz pristup

- Bilo koja kartica ili dokument može biti omiljena (zvezdica u prikazu, u formi i na dugom držanju).
- **Prečice na ikonici aplikacije:** dugo držanje ikonice KodoPocket na početnom ekranu telefona pokazuje do 4 omiljene, istim redom kao u listi. Tap otvara direktno kod ili dokument, a „Nazad“ vodi na listu. Ikonica prečice je boja kartice sa inicijalima.
- **„Dodaj na početni ekran“:** zasebna ikonica za jednu karticu (npr. „Maxi“) na početnom ekranu telefona; iz prikaza koda i sa dugog držanja u listi. Prati promenu naziva i boje. Obrisana kartica gasi svoju ikonicu („Kartica je obrisana“), a „Poništi“ je vraća.
- Otvaranje kartice se javlja launcher-u, da bi mogao da je predloži u pravo vreme.
- Zaključana omiljena (npr. bankovna kartica) prvo traži otisak, pa se otvara.
- Widget sa omiljenim karticama: kasnije (ROADMAP).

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
- Neki telefoni (Xiaomi, Huawei) zadržavaju alarme radi štednje baterije. Podešavanja imaju uputstvo kako to isključiti za KodoPocket.

### 11.4 Kalendar

- Dugme **„Dodaj u kalendar“** na svakoj kartici sa datumom isteka. U podešavanjima postoji i „Automatski dodaj u kalendar“ za nove dokumente.
- Prvi put aplikacija traži dozvolu za kalendar i da izabereš kalendar (npr. onaj sa tvog Google naloga, pa ga vidiš i na računaru).
- Aplikacija pravi događaj „Ističe: Pasoš“ na dan isteka, sa istim podsetnicima kao u aplikaciji.
- Google kalendar ne dozvoljava podsetnik raniji od 4 nedelje. Zato podsetnik od 2 meseca postaje poseban događaj tog dana („Za 2 meseca ističe: Pasoš“).
- Kad promeniš datum isteka ili podsetnike, aplikacija menja i događaje. Kad obrišeš karticu, pita da li da obriše i događaje.
- Događaj sadrži samo naziv i datum, nikad broj dokumenta.
- Ako odbiješ dozvolu za kalendar: aplikacija otvori kalendar sa popunjenim događajem, pa ga ti sačuvaš (bez naših podsetnika i bez kasnijeg menjanja).
- Događaj traje 30 minuta i počinje u trenutak isteka. Poseban događaj za raniji podsetnik koji je već prošao se ne pravi.
- Kartica je „u kalendaru“ dok ima zapisane događaje (`calendar_events`). Na ekranu „Podsetnici“ to je prekidač „Upiši u kalendar telefona“; isključivanje briše događaje.
- Pri brisanju kartice događaji se brišu tek kad prođe vreme za „Poništi“.

## 12. Prikaz dokumenta

- Ako je zaključan, prvo otisak (§13). Zatim prednja strana; tap ili dugmad „Prednja strana“ i „Zadnja strana“ okreću karticu (animacija okretanja); pasoš sa više strana se prevlači.
- Pun ekran sa zumom prstima (dva prsta, dupli tap), uz prelazak na drugu stranu. Crta se u istom prozoru, pa FLAG_SECURE važi i tu.
- Dokument bez slika se crta kao kartica: boja, vrsta, ime i broj.
- U listi, otključan dokument čiji je naziv isti kao vrsta („Lična karta“) umesto vrste pokazuje ime vlasnika.
- Polja ispod slike, dugme „Kopiraj“ uz broj. Bankovna kartica: §5.1.
- Datum isteka: „Važi do 12. 3. 2029.“ i „još 2 god. i 9 mes.“; narandžasto kad ističe za manje od 60 dana, crveno kad je istekao. Ispod: podsetnici i „Dodaj u kalendar“ (Faza 6).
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
- U backup ulaze baza (sa podsetnicima), slike i podešavanja. Ne ulaze keš i privremeni fajlovi.
- Backup u oblak ide samo ako telefon ima zaključan ekran, jer je tada šifrovan kraj-do-kraja (`disableIfNoEncryptionCapabilities="true"`, a na starijim `requireFlags="clientSideEncryption"`).
- Prenos sa starog na novi telefon (kabl ili Wi-Fi pri podešavanju) nosi isto.
- Google čuva najviše 25 MB po aplikaciji; preko toga backup ne radi uopšte. Kartice lojalnosti zauzimaju nekoliko KB, a dokument sa dve strane oko 1 MB, pa staje 20+ dokumenata. Podešavanja prikazuju zauzeće („6,3 MB od 25 MB“) i upozoravaju od 20 MB.
- Kada ide backup, bira Android (otprilike jednom dnevno, na Wi-Fi-ju i punjaču), ne aplikacija.
- Posle vraćanja na novom telefonu aplikacija ponovo zakaže podsetnike. Događaji u kalendaru se vraćaju sa Google kalendarom, a aplikacija ih ponovo poveže po nazivu i datumu.

### 14.2 Ručni izvoz

- „Izvezi“ otvara sistemski izbor fajla (`ACTION_CREATE_DOCUMENT`), gde možeš izabrati Google Drive, Downloads ili USB. Ime: `KodoPocket-2026-12-17.json`.
- Biraš: samo kartice lojalnosti, ili sve (sa dokumentima i slikama).
- **Lozinka je opciona.** Ekran izvoza ima polje za lozinku i kratko obaveštenje:
  > Preporučujemo lozinku. Bez nje svako ko dođe do fajla vidi sve podatke, i brojeve bankovnih kartica. Lozinku zapamti: bez nje fajl ne može da se otvori.

  Ako su u izvozu bankovne kartice ili dokumenti, obaveštenje je istaknuto (žuta kartica), ali izvoz bez lozinke je i dalje dozvoljen.
- Šifrovanje: PBKDF2-HMAC-SHA256 (600 000 iteracija, nasumična so) → AES-256-GCM.
- Slike idu u isti JSON kao base64, pa je izvoz jedan fajl. Pisanje i čitanje idu u toku (streaming), da veliki fajl ne napuni memoriju.

Nešifrovan fajl:

```json
{
  "format": "kodopocket-backup",
  "version": 1,
  "exportedAt": "2026-12-17T10:15:00Z",
  "appVersion": "1.0.0",
  "encrypted": false,
  "settings": { "reminderTime": "09:00", "defaultReminders": ["2M", "1W", "1D"] },
  "cards": [
    {
      "id": "7d0c2f5e-1b7a-4c1e-9a52-0f3d6c1e2b44",
      "kind": "LOYALTY",
      "title": "Maxi",
      "color": "#D32F2F",
      "code": { "format": "EAN_13", "value": "2900000123456" },
      "displayNumber": null,
      "note": null,
      "favorite": true,
      "locked": false,
      "expiry": null,
      "reminders": null,
      "createdAt": "2026-12-17T09:00:00Z",
      "updatedAt": "2026-12-17T09:00:00Z",
      "images": []
    }
  ]
}
```

Šifrovan fajl ima isti omotač, a umesto `settings` i `cards` šifrovan sadržaj:

```json
{
  "format": "kodopocket-backup",
  "version": 1,
  "encrypted": true,
  "kdf": { "name": "PBKDF2-HMAC-SHA256", "iterations": 600000, "salt": "…" },
  "cipher": { "name": "AES-256-GCM", "iv": "…" },
  "payload": "…"
}
```

### 14.3 Uvoz

1. „Uvezi“ otvara sistemski izbor fajla (`ACTION_OPEN_DOCUMENT`); radi i sa Google Drive-a. Radi i „Otvori pomoću → KodoPocket“ za `.json` fajl.
2. Provera fajla:
   - da je JSON i da je `format` = `kodopocket-backup`;
   - da `version` nije novija od one koju aplikacija zna („Fajl je iz novije verzije, ažuriraj KodoPocket“);
   - šifrovan fajl traži lozinku; pogrešna lozinka ne prolazi GCM proveru → „Pogrešna lozinka“;
   - svaka kartica: obavezna polja, poznata vrsta, kod ispravan za svoj format, slike mogu da se dekodiraju, jedinstven `id`. Neispravne kartice se preskaču i nabrajaju.
3. Pregled pre uvoza: „U fajlu: 14 kartica, 3 dokumenta. Novo: 5 · Već postoji: 11 (u fajlu novije: 2) · Neispravno: 1“.
4. Izbor:
   - **Spoji:** nove se dodaju. Ista kartica (isti `id`, ili ista vrsta, format i vrednost koda) ostaje u novijoj verziji (`updatedAt`). Ništa se ne briše.
   - **Zameni sve:** posle još jedne potvrde („Obrisaće se svih 17 kartica sa telefona“) telefon ima tačno ono što je u fajlu.
   - **Otkaži.**
5. Uvoz je sve ili ništa: prvo se upišu nove slike, pa se u jednoj transakciji promeni baza, pa se obrišu stare slike. Ako bilo šta pukne, ostaje stanje od pre uvoza.
6. Posle uvoza se podsetnici ponovo zakažu.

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
- **Kalendar:** izabrani kalendar, „Automatski dodaj u kalendar“.
- **Backup:** stanje Auto Backup-a i zauzeće, Izvezi, Uvezi.
- O aplikaciji: verzija, licence biblioteka, „Bez reklama, bez naloga, bez interneta“.

## 17. Privatnost i Play pravila

- Data safety: aplikacija ne prikuplja i ne deli podatke.
- Dozvole: `CAMERA` (skeniranje kartica), `USE_BIOMETRIC`, `POST_NOTIFICATIONS` i `RECEIVE_BOOT_COMPLETED` (podsetnici), `READ_CALENDAR` i `WRITE_CALENDAR` (samo uz „Dodaj u kalendar“). Bez `INTERNET`, bez dozvole za galeriju, bez dozvole za tačne alarme.
- ML Kit inače šalje anonimnu statistiku korišćenja; bez dozvole za internet ništa ne odlazi. Ovo se proverava u spojenom manifestu svakog builda.
- Politika privatnosti: kratka stranica „ništa ne prikupljamo“ (poslednja faza).

## 18. Rizici

- **Telefoni bez Google Play usluga** (noviji Huawei): Document Scanner ne radi. Rezerva: fotografija kamerom ili iz galerije i jednostavno ručno sečenje. Skeniranje bar i QR kodova radi i tu (ugrađeni ML Kit model).
- **Ceo broj bankovne kartice i CVV bez dodatnog šifrovanja** (odluke 1 i 3): štite ih šifrovanje telefona, otisak, FLAG_SECURE i maskiranje. Na rutovanom ili zaraženom telefonu ta zaštita je slabija.
- **Izvoz bez lozinke** sa bankovnim karticama: ko dođe do fajla, ima kartice. Zato istaknuto obaveštenje (§14.2).
- **25 MB za Auto Backup** (§14.1): upozorenje u podešavanjima; ručni izvoz nema ograničenje.
- **Podsetnici na Xiaomi i sličnim telefonima** mogu da kasne zbog štednje baterije (§11.3).
- **Kase i ekrani:** neke starije kase sa laserskim čitačem ne čitaju kod sa ekrana telefona. Tada pomaže broj ispod koda.
- **Veliki izvoz:** 20 dokumenata daje JSON od oko 25–30 MB. Zato streaming i provera slobodnog prostora.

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
