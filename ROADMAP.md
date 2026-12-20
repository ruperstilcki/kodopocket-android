# KodoPocket: roadmap

> Šta i kako je opisano u [SPEC.md](SPEC.md). Ovde stoji **redosled**.
> Faze idu redom, a svaka se završava aplikacijom koja radi.
> **Trenutno:** faze 0–7 urađene; provera na telefonu (Xiaomi 13, Android 16) 19. 12. 2026 našla i ispravila 5 grešaka (SPEC §20). Druga provera na telefonu 20. 12. 2026: otisak, skeniranje pravih kartica, podsetnik posle restarta i brisanje aplikacije pa uvoz su prošli; ostaje kasa u prodavnici (Faze 2 i 4). Faza 8 u toku: pristupačnost, veliki ekrani, pomoć, licence i Play listing urađeni, kod je na GitHub-u (`ruperstilcki/kodopocket-android`) sa CI-jem; upload ključ je napravljen i GitHub pravi potpisan AAB; sledi Play Console i prvo izdanje.

| Faza | Cilj | Status |
|---|---|---|
| 0 | Osnova projekta | ⏳ |
| 1 | Kartice lojalnosti: ručni unos, lista, omiljene, izmena, brisanje | ✅ (emulator) |
| 2 | Prikaz koda na kasi i prečice omiljenih | ✅ (emulator) |
| 3 | Skeniranje kamerom | ✅ (emulator) |
| 4 | Iz slike i screenshota | ✅ (emulator) |
| 5 | Dokumenti, bankovne kartice i zaključavanje | ✅ (emulator, bez otiska) |
| 6 | Podsetnici za istek i kalendar | ✅ (emulator) |
| 7 | Backup (Auto Backup, izvoz, uvoz) | ✅ (emulator) |
| 8 | Doterivanje i objava | ⏳ |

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
- [ ] Provera na telefonu: tvoje kartice, slabo svetlo uz lampu, zum prstima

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
- [ ] Provera na telefonu: otključavanje otiskom, ponovno zaključavanje posle 1 minuta van aplikacije, screenshot otključane bankovne kartice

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
- [ ] Provera na telefonu: obaveštenje posle restarta telefona (traži tvoje otključavanje)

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
- [ ] Provera na telefonu: izvoz sa lozinkom, brisanje aplikacije i ponovna instalacija, pa uvoz

**Gotovo kad:** izvoz na tvoj Google Drive, brisanje i ponovna instalacija, pa uvoz vraća sve, i dokumente i podsetnike; Auto Backup test vraća isto.

## Faza 8: Doterivanje i objava

- [x] Pristupačnost (TalkBack opisi, kontrast, tekst od 200 %), tablet i horizontalni prikaz
- [x] Pomoć: kratki saveti, npr. da screenshot koda koji se menja ne radi na kasi (SPEC §7.2); licence biblioteka (SPEC §16)
- [x] Play listing, politika privatnosti, Data safety (SPEC §17)
- [x] GitHub repozitorijum `kodopocket-android` (javni, kao ostali), CI
- [ ] Upload ključ, release na Play (interni test)

**Gotovo kad:** aplikacija je na Play internom testu.

## Kasnije (TODO)

- Widget sa omiljenim karticama i pločica u brzim podešavanjima
- Deljenje kartice lojalnosti na drugi telefon preko QR koda
- Zatamnjivanje dela slike (npr. CVV na zadnjoj strani kartice)
- Uvoz iz drugih aplikacija za kartice (npr. Catima izvoz)
- Wear OS
