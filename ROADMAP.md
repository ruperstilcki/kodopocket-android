# KodoPocket: roadmap

> Šta i kako je opisano u [SPEC.md](SPEC.md). Ovde stoji **redosled**.
> Faze idu redom, a svaka se završava aplikacijom koja radi.
> **Trenutno:** faze 0–8 i 10 urađene. Od 20. 12. 2026 aplikacija je na Play internom testu, a Google je odobrio zatvoreni test (Alpha; odobrenje viđeno 22. 12. 2026). Od tada GitHub sam šalje nove verzije u zatvoreni test: 0.2.0 (19, Faza 10) je objavljena testerima 22. 12. 2026, a 0.2.1 (21, QR kao https link) je poslata isti dan i čeka pregled. Faza 9 traje: 12 testera 14 dana, pa produkcija. Na telefonu (Xiaomi 13, Android 16) ostaje: kasa u prodavnici (Faze 2 i 4), slabo svetlo i zum (Faza 3), screenshot otključane bankovne kartice (Faza 5) i izvoz sa lozinkom (Faza 7).

| Faza | Cilj | Status |
|---|---|---|
| 0 | Osnova projekta | ✅ |
| 1 | Kartice lojalnosti: ručni unos, lista, omiljene, izmena, brisanje | ✅ |
| 2 | Prikaz koda na kasi i prečice omiljenih | ✅ (ostaje kasa) |
| 3 | Skeniranje kamerom | ✅ (ostaje slabo svetlo i zum) |
| 4 | Iz slike i screenshota | ✅ (ostaje kasa) |
| 5 | Dokumenti, bankovne kartice i zaključavanje | ✅ (ostaje screenshot otključane bankovne) |
| 6 | Podsetnici za istek i kalendar | ✅ |
| 7 | Backup (Auto Backup, izvoz, uvoz) | ✅ (ostaje izvoz sa lozinkom na telefonu) |
| 8 | Doterivanje i objava | ✅ (interni test 20. 12. 2026) |
| 9 | Zatvoreni test i produkcija | 🔄 odobren; fale testeri (12 × 14 dana) |
| 10 | Vidžet, pločica u brzim podešavanjima, deljenje preko QR koda | ✅ (u `main` 22. 12. 2026; QR kao https link od 0.2.1) |

---

## Faza 0: Osnova projekta

- [x] SPEC.md i ROADMAP.md (v0.1, 17. 12. 2026)
- [x] Odgovori na pitanja 1–7 (SPEC §19), SPEC v0.2
- [x] Odgovor na pitanje 8: MRZ i broj kartice sa slike ulaze (SPEC §7.5)
- [x] Predlog izgleda ekrana: [KodoPocket: predlog izgleda](https://claude.ai/artifact/99XF9yjbVrnX8JkNHzFBmN) (10 ekrana, svetla tema, 17. 12. 2026)
- [x] Izgled odobren (17. 12. 2026); dodat ekran podešavanja sa izborom teme
- [x] Gradle kostur kao DokuPal i RCH, verzija iz `gradle.properties` (`appVersion`)
- [x] `KodoPocketApp`, `AppContainer`, tema (sistemska, svetla, tamna; bira se u podešavanjima i menja odmah), ikonica (kartica sa bar kodom)
- [x] Stringovi: engleski i srpski latinica; ćirilica se generiše pri build-u (kao RCH), test da oba fajla imaju iste ključeve
- [x] Manifest bez `INTERNET` i `ACCESS_NETWORK_STATE`, uklonjeni i iz biblioteka; zadatak `check…NoInternet` ruši build ako se vrate
- [x] Navigacija: lista sa praznim stanjem, meni „Dodaj“ (opcije stižu u fazama 1–5), podešavanja (tema, jezik, verzija)
- [x] Release build sa R8 prolazi i radi na emulatoru (17. 12. 2026)
- [x] Git repozitorijum (`main`), prvi commit (17. 12. 2026)
- [x] Provera na telefonu (19. 12. 2026): sva tri jezika i obe teme

**Gotovo kad:** prazna aplikacija se pokreće na telefonu u sva tri jezika.

## Faza 1: Kartice lojalnosti: ručni unos, lista, omiljene, izmena, brisanje

- [x] Room: `cards`, `card_images`, `card_reminders`, `calendar_events`, DAO, `CardRepository`, izvezena šema (`app/schemas`)
- [x] Formati kodova i provera (kontrolne cifre, dozvoljeni znakovi), predlog formata, JVM testovi
- [x] Predlozi prodavnica sa bojama (26 lanaca u Srbiji)
- [x] Forma: naziv, boja (16 + birač), format, vrednost sa pregledom koda uživo, broj za prikaz, beleška, omiljena; pitanje pre odbacivanja izmena
- [x] Lista: traka omiljenih, mreža kartica, filteri, pretraga, redosled (najčešće, po nazivu, ručno na ekranu „Raspored kartica“)
- [x] Izmena; brisanje sa „Poništi“ (5 s), i iz liste (dugo držanje) i iz forme
- [x] Release build sa R8 radi na emulatoru; 30 JVM testova
- [x] Provera na telefonu (19. 12. 2026): 9 tvojih kartica dodato sa fotografija, omiljena, izmena

**Gotovo kad:** ručno dodaš Maxi, Lidl i dm karticu, označiš jednu kao omiljenu, menjaš ih i brišeš, a sve ostaje i posle ponovnog pokretanja.

## Faza 2: Prikaz koda na kasi i prečice omiljenih

- [x] ZXing crtanje za svih 13 formata: tihe zone, oštri pikseli; JVM test za svaki format (nacrtaj → pročitaj ZXing-om); urađeno u Fazi 1, za pregled u formi
- [x] Ekran kartice: puna svetlina, ekran se ne gasi, okretanje za 1D kod, broj ispod koda, „Kopiraj“; horizontalno samo kod
- [x] Brojač korišćenja i redosled „najčešće korišćene“ („Korišćeno N puta · poslednji put …“)
- [x] Prečice omiljenih na ikonici aplikacije i „Dodaj na početni ekran“; obrisana kartica gasi svoju prečicu
- [x] Podešavanje „Puna svetlina“; release build sa R8 proveren na emulatoru; 33 JVM testa
- [x] Telefon (19. 12. 2026): puna svetlina (0,015 → 0,50, najviše što Xiaomi daje ručno), ekran se ne gasi, prečica omiljene na ikonici i na početnom ekranu; na Xiaomi telefonu „Na početni ekran“ traži Xiaomi dozvolu, pa poruka objašnjava gde je
- [ ] Provera na kasi

**Gotovo kad:** tvoje kartice (bar jedna EAN-13 i jedna QR) prolaze na kasi, otvorene preko prečice sa početnog ekrana.

## Faza 3: Skeniranje kamerom

- [x] Dozvola za kameru: objašnjenje, odbijanje, link ka podešavanjima
- [x] CameraX pregled i ML Kit analiza (ugrađeni model), lampa, zum
- [x] Više kodova u kadru → izbor tapom; vibracija; prelaz u formu
- [x] Horizontalni položaj; release build sa R8 proveren skeniranjem; 40 JVM testova
- [x] Telefon (20. 12. 2026): prave kartice Laguna (EAN-13) i Vulkan (Code 128) skenirane, broj isti kao sa fotografija
- [ ] Provera na telefonu: slabo svetlo uz lampu, zum prstima

**Gotovo kad:** tvoje prave kartice se skeniraju za par sekundi, i pri slabom svetlu uz lampu.

## Faza 4: Iz slike i screenshota

- [x] Photo Picker i čitanje koda sa slike; dugme „Iz galerije“ i u skeneru
- [x] „Podeli → KodoPocket“ (`ACTION_SEND`, `image/*`)
- [x] Više kodova → izbor na slici; nijedan → druga slika, ručni unos ili „sačuvaj kao sliku“
- [x] Sečenje slike za „sačuvaj kao sliku“; slika na kasi, u listi („Slika“) i u formi („Ukloni sliku“)
- [x] Teže slike: okrenuta fotografija (EXIF), providan PNG, svetao kod na tamnom, kod bez margine; release build proveren; 49 JVM testova
- [x] Telefon (19. 12. 2026): „Podeli → KodoPocket“ iz Galerije; kod sa fotografije kamere u punoj veličini nije bio pronađen, ispravljeno (čita se ponovo na 1280 px)
- [ ] Provera na telefonu: screenshot iz prave aplikacije prodavnice, pa na kasi

**Gotovo kad:** screenshot koda iz aplikacije prodavnice postane kartica koja radi na kasi.

## Faza 5: Dokumenti, bankovne kartice i zaključavanje

- [x] Vrste dokumenata i njihova polja (SPEC §5); posle izbora vrste skener se otvara odmah
- [x] Document Scanner (kamera i galerija): prednja i zadnja strana, do 4 strane pasoša, ponovno slikanje i uklanjanje jedne strane
- [x] Rezerva za telefone bez Google Play usluga: izbor slike i ručno sečenje (iz Faze 4)
- [x] `ImageStore`: više slika po kartici (prednja, zadnja, strane pasoša), sve se čuva u jednoj transakciji; zamenjene i odbačene slike se brišu
- [x] Prikaz dokumenta: okretanje kartice, prevlačenje strana pasoša, zum preko celog ekrana, polja, „Kopiraj“, oznaka isteka
- [x] Bankovna kartica: Luhn, prepoznavanje mreže, maskiran broj i CVV, osetljiv clipboard koji se briše posle 60 s, uslov da telefon ima zaključan ekran
- [x] Zaključavanje po kartici (BiometricPrompt), bankovne uvek; FLAG_SECURE na zaključanim i u formi bankovne kartice
- [x] Opcione slike prednje i zadnje strane i za kartice lojalnosti (dugme „Slike“ na kasi)
- [x] Čitanje sa slike (SPEC §7.5): MRZ (lična karta TD1, pasoš TD3) sa kontrolnim ciframa i ispravkom grešaka čitanja, broj i datum bankovne kartice (Luhn); 62 JVM testa sa izmišljenim primerima; release build proveren čitanjem MRZ-a
- [x] Telefon (19. 12. 2026): MRZ prave lične karte i pasoša (polja tačna, sačuvano nije), forma bankovne kartice na screenshotu crna, upit za otisak i otkazivanje; datum „1230“ je postajao „12/03“, ispravljeno
- [x] Telefon (20. 12. 2026): otključavanje otiskom; posle 15 s van aplikacije kartica ostaje otvorena, posle 70 s ponovo traži otisak
- [ ] Provera na telefonu: screenshot otključane bankovne kartice

**Gotovo kad:** lična karta (obe strane), pasoš i bankovna kartica su u aplikaciji, a polja im se popune sa slike; bankovna se otvara tek posle otiska i ne može da se uslika screenshotom.

## Faza 6: Podsetnici za istek i kalendar

- [x] Računanje trenutaka podsetnika (sati, dani, nedelje, meseci; kraj meseca; letnje računanje vremena), JVM testovi
- [x] Podrazumevana lista u podešavanjima, lista po kartici, isključivanje, vreme isteka (u podešavanjima i po kartici); ekran „Podsetnici“ po odobrenom izgledu
- [x] AlarmManager, obaveštenja bez brojeva, dozvola za obaveštenja tek pri prvoj kartici sa istekom
- [x] Ponovno zakazivanje: restart telefona, promena vremena i zone, ažuriranje aplikacije
- [x] Kalendar: dozvola, izbor kalendara, događaj isteka sa podsetnicima, posebni događaji za podsetnike ranije od 4 nedelje, izmena i brisanje događaja (i pitanje pri brisanju kartice); rezerva bez dozvole
- [x] Uputstvo za štednju baterije (Xiaomi, Samsung, Huawei)
- [x] Emulator (18. 12. 2026): obaveštenje stiglo 2 minuta posle zadatog vremena, i posle restarta; tap otvara karticu; događaji u probnom lokalnom kalendaru se menjaju i brišu; release build sa R8 radi; 71 JVM test
- [x] Telefon (19. 12. 2026): obaveštenje stiglo 38 s posle zadatog vremena dok je aplikacija otvorena, i 41 s posle dok je u pozadini; događaj u tvom Google kalendaru sinhronizovan, uklanjanje i „Poništi“ rade; baterija „Bez ograničenja“ i automatsko pokretanje uključeni (uputstvo ažurirano za HyperOS)
- [x] Telefon (20. 12. 2026): posle restarta HyperOS javlja pokretanje oko minut posle otključavanja; podsetnik je ponovo zakazan i stigao u svom prozoru od 10 minuta, bez dozvole za automatsko pokretanje

**Gotovo kad:** probni dokument sa istekom za 2 dana daje obaveštenja u zadato vreme, i posle restarta telefona, a događaj se vidi u tvom Google kalendaru.

## Faza 7: Backup

- [x] Pravila Auto Backup-a (Android 12+ i 8–11); zauzeće, stanje i upozorenje u podešavanjima i na ekranu „Backup“ (svoj `BackupAgent` beleži poslednji backup i prekoračenje)
- [x] Format fajla v1 (sopstveni JSON u toku umesto kotlinx.serialization, SPEC §20), JVM testovi
- [x] Izvoz: samo kartice ili sve, opciona lozinka (PBKDF2 + AES-GCM u delovima) sa obaveštenjem, streaming; otključavanje za zaključane kartice
- [x] Uvoz: provera fajla, pregled, „Spoji“ / „Zameni sve“, sve ili ništa; „Otvori pomoću“; „Uvezi“ na praznom početnom ekranu
- [x] Posle uvoza i vraćanja backup-a: ponovo zakazani podsetnici, povezani događaji u kalendaru (oznaka aplikacije na događajima, SPEC §14.4)
- [x] Test u krug: izvoz → brisanje aplikacije → instalacija → uvoz (isti fajl posle, isti događaji u kalendaru, bez duplikata)
- [x] Test Auto Backup-a (emulator, lokalni transport): `bmgr backupnow`, brisanje, instalacija; baza, slike i podešavanja isti, alarm i kalendar vraćeni, jezik vraćen
- [x] Kalendar po stavci: prekidač „Upiši u kalendar telefona“ na ekranu dokumenta (dodaj i ukloni, uz „Poništi“), ekran „Događaji u kalendaru“ u podešavanjima sa „Dodaj sve“ i „Ukloni sve“; samo stavke sa datumom isteka

- [x] Telefon (19. 12. 2026): izvoz kartica na tvoj Google Drive (My Drive) i uvoz nazad sa Drive-a uz „Zameni sve“: 10 kartica, događaj u kalendaru ponovo povezan bez duplikata, alarm ponovo zakazan; alarm ostaje i posle ažuriranja aplikacije
- [x] Telefon (20. 12. 2026): izvoz bez lozinke u Downloads, brisanje aplikacije, instalacija, uvoz sa praznog ekrana: svih 10 kartica bez razlike; ekran uvoza sada pokazuje pravu veličinu fajla
- [ ] Provera na telefonu: isto, ali izvoz sa lozinkom

**Gotovo kad:** izvoz na tvoj Google Drive, brisanje i ponovna instalacija, pa uvoz vraća sve, i dokumente i podsetnike; Auto Backup test vraća isto.

## Faza 8: Doterivanje i objava

- [x] Pristupačnost (TalkBack opisi, kontrast, tekst od 200 %), tablet i horizontalni prikaz
- [x] Pomoć: kratki saveti, npr. da screenshot koda koji se menja ne radi na kasi (SPEC §7.2); licence biblioteka (SPEC §16)
- [x] Play listing, politika privatnosti, Data safety (SPEC §17)
- [x] GitHub repozitorijum `kodopocket-android` (javni, kao ostali), CI
- [x] Upload ključ (`play/make-upload-key.sh`); GitHub pravi AAB potpisan njime (20. 12. 2026)
- [x] Play Console (20. 12. 2026): App content, ocena sadržaja, listing na engleskom i srpskom; izdanje 0.1.0 (1) na internom testu, za listu „Testeri“
- [x] Zatvoreni test (Alpha) sa istim izdanjem, sve zemlje, lista „Testeri“; poslat Google-u na pregled zajedno sa listingom (20. 12. 2026)
- [x] Slanje sa GitHub-a: servisni nalog ima KodoPocket, tajna `PLAY_SERVICE_ACCOUNT_JSON`, promenljiva `PLAY_TRACK = alpha`

**Gotovo kad:** aplikacija je na Play internom testu.

## Faza 9: Zatvoreni test i produkcija

- [x] Google odobrio aplikaciju (pregled poslat 20. 12. 2026, odobrenje viđeno 22. 12. 2026: „Publish a closed testing release“ štiklirano na Dashboard-u)
- [ ] Lista „Testeri“ ima bar 12 adresa (sada 10), bolje 14–15
- [ ] Testeri uključeni preko https://play.google.com/apps/testing/app.kodopocket, aplikacija instalirana sa Play-a
- [x] Prva verzija sa GitHub-a: 0.2.0 (19), poslata spajanjem Faze 10 u `main` i objavljena testerima 22. 12. 2026
- [ ] 14 dana sa najmanje 12 uključenih testera, pa „Apply for production“ na Dashboard-u

**Gotovo kad:** KodoPocket je javno na Google Play-u.

## Faza 10: Vidžet, pločica i deljenje preko QR koda

Rađeno na grani `faza-10-widget-qr`, spojeno u `main` 22. 12. 2026 posle Google-ovog odobrenja (Faza 9), pa testeri dobijaju 0.2.0.

- [x] Plan u SPEC-u (§7.6, §10, §16)
- [x] Deljenje: QR tekst i čitanje (JVM testovi), „Podeli“ na kasi, popunjena forma posle kamere, slike i `kodopocket://` iz kamere telefona
- [x] Vidžet sa omiljenim karticama: pločice, tap otvara karticu, prazno stanje, „+3“ kad sve ne staju, svetla i tamna tema, osvežavanje
- [x] Pločica u brzim podešavanjima: jedna omiljena, više njih, nijedna; na zaključanom telefonu bez naziva kartice
- [x] Podešavanja „Brz pristup“, pomoć, stringovi (ćirilica proverena), politika privatnosti, „Šta je novo“, verzija 0.2.0
- [x] Release build sa R8 proveren na emulatoru
- [x] Telefon (22. 12. 2026, debug 0.2.0 preko 0.1.0, kartice ostale): `kodopocket://` popunjava formu; pločica dodata iz podešavanja (sistemski dijalog, poruka „Pločica je u brzim podešavanjima“) i otvara jedinu omiljenu (HyperOS u kontrolnom centru pokazuje samo ikonicu); QR sa „Podeli“ na telefonu pročitan na drugom uređaju (emulator, iz slike) daje istu karticu; zahtev za vidžet HyperOS dočekuje svojom dozvolom „Add shortcuts to Home screen“, a kad je odbijena, pojavi se uputstvo za ručno dodavanje
- [x] Telefon, nastavak (22. 12. 2026): vidžet dodat iz launchera (Widgets → KodoPocket, pregled 4×1 sa primerima), dodir otvara karticu, dve omiljene daju dve pločice, posle brisanja jednu, pa prazno stanje; pločica sa dve omiljene otvara listu. Zaključan telefon: opis pločice je samo „1 favorite“ (otključan: naziv kartice), a dodir prstom traži otključavanje i otvara karticu. HyperOS: adb dodiri na zaključanom kontrolnom centru ne stižu do pločice, a zahtev za otključavanje propada ako se ekran ugasi pre otključavanja
- [x] Kamera telefona (22. 12. 2026): Xiaomi-jev Skener `kodopocket://` prikazuje kao običan tekst („Search“, „Copy text“), pa je QR od verzije 0.2.1 `https://ruperstilcki.github.io/kodopocket-android/k/#…`, sa karticom posle `#` (SPEC §7.6). `assetlinks.json` je u novom repou `ruperstilcki.github.io`. Na telefonu: `pm get-app-links` → verified, Skener nudi „Open in Browser“, a Android link otvara pravo u KodoPocket-u sa popunjenom formom
- [x] Stranica `k/index.html` za telefone bez KodoPocket-a (naziv i boja kartice, dugme „Otvori u KodoPocket-u“, Google Play), provereno u pregledaču
- [ ] Verzija 0.2.1 (21) u zatvorenom testu: poslata 22. 12. 2026, čeka pregled

**Gotovo kad:** kartica se sa widgeta ili pločice otvara jednim dodirom, a skenirana na drugom telefonu postaje ista kartica.

## Kasnije (TODO)

- Zatamnjivanje dela slike (npr. CVV na zadnjoj strani kartice)
- Uvoz iz drugih aplikacija za kartice (npr. Catima izvoz)
- Wear OS
