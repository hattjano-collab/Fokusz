# Fókusz 3.8 – döntések és újdonságok

A 3.7 nyitott kérdéseit (lásd `FOKUSZ_3.7.md`) ebben a verzióban eldöntöttem és beépítettem.

## Telepítés (Play Protect)
A Play Protect fokozott csalásvédelme letiltja a fájlkezelőből vagy böngészőből telepített appokat, ha más appok felett jelennek meg és látják a használati adatokat. A Fókusz pont így működik, ezért egyszer meg kell kerülni:
1. A régi appban készíts **biztonsági mentést**.
2. Play Áruház → profilkép → Play Protect → fogaskerék → „Alkalmazások keresése a Play Protecttel” **ki**.
3. Töröld a régi appot, és telepítsd az újat.
4. Kapcsold **vissza** a Play Protectet, majd állítsd vissza a mentést.

A CI mostantól **kiadási (release)** APK-t készít `Fokusz-<verzió>.apk` néven. Ha a repóban be van állítva a `FOKUSZ_KEYSTORE_B64` és a `FOKUSZ_KEYSTORE_PASSWORD` titok, minden verziót ugyanaz a kulcs írja alá. Ilyenkor a frissítések törlés nélkül, a telepített app fölé mennek fel. A letöltött csomagban az `ALAIRAS.txt` mutatja, melyik kulccsal készült.

## Eldöntött szabályok

| Kérdés | Döntés |
|---|---|
| Bankkamat | **Mindig aktivitáshoz kötött:** a napi kamat legfeljebb a bank 10%-a, az aznap feladatokkal szerzett idő fele és 30 perc. Feladat nélküli napon nincs kamat, a megtakarítás megmarad. |
| Időzített feladatok (alap-, extra- és egyéni quest, saját quest) | Jutalom = **az idő 3/4-e**, egész percre kerekítve: 10 p → 8, 12 p → 9, 15 p → 11, 20 p → 15, 25 p → 19. |
| Mélyfókusz | Marad **az idő fele**: szabadon választható hosszú, korlátlanul indítható. |
| Edzés | Ismétlésenként: fekvőtámasz 30 mp, guggolás 24 mp, kitörés 40 mp, plank 14 mp/mp. Például 10 fekvő +5 p, 20 fekvő +10 p, 20 guggolás +8 p, 12 kitörés +8 p, 30 mp plank +7 p. Az alap- és az extra questben ugyanannyi. |
| Kamera nélküli edzés | A kamerás jutalom **3/4-e**, a kivonatban jelölve. |
| Edzés fókuszblokk közben | Dupla jutalom, mostantól a **kitörés is**. |
| AI-edző | Ismétlésenkénti jutalom, **napi legfeljebb 30 perc**. |
| Saját quest | A jutalom **legfeljebb az idő 3/4-e**. A régi, magasabb jutalmú saját questek is csak eddig fizetnek. |
| Kvíz | A jutalomplafon rá is vonatkozik, és aktivitásnak számít a bankkamatnál. |
| Személyes Boss Fight | Marad **+45 perc**: három heti célt kell teljesíteni hozzá. |
| Aláírás | Állandó kulcs a CI titkaiból (lásd fent). |

## Eltávolítva
- **Naptár:** a fül, a naptárolvasás és a `READ_CALENDAR` engedély. A naptárfüggő questválasztást a napi energiaszint váltja fel. A „Teljesített feladatok” napi lista átkerült a Statisztikába, napváltóval.
- A 3.7-es, naptárra épülő dolgozatterv-kártya. A meglévő, téma alapú dolgozatterv (tanulási eszközök) megmaradt.

## Újdonságok
- **Napi energiaszint** (Questek fül): Fáradt / Normál / Lendületes. Igazítja az extra questek kiválasztását (fáradtan nyugodtabb és rövidebb, lendületesen több mozgás), a célt ±20%-kal, és ezzel arányosan a jutalmat is.
- **Heti sorozatvédő:** hetente egy kihagyott nap nem szakítja meg a napi sorozatot.
- **Gondolkodási idő feloldás előtt:** alapból 5 mp, ezalatt a Fókusz egy apró alternatívát javasol. Beállítás: Feloldás → 0 / 5 / 10 / 20 mp.
- **Halogatásgátló 5 perces blokk** a Fókuszmódban, utána „Belelendültem: folytatom 25 percig”.
- **Esti összegzés 21:00-kor:** értesítés a napról (kikapcsolható).
- **„Fókusz 25 perc” gyorsbeállítás-csempe:** az értesítési sávból egy koppintással indítható tanulási blokk.
- **Új mérföldkövek:** 30 napos sorozat, 100 sakkmeccs, 1000 ismétlés, 25 óra fókusz, 200 quest, 10. szint.

## Ellenőrzés
- GitHub Actions: kiadási APK-fordítás és egységtesztek:
  - `ForegroundTrackerTest`;
  - `TimeBankStateTest`;
  - `QuestRewardsTest`: jutalomszabály, saját quest plafon, sorozatvédő.
- Telefonon nem próbáltam ki, mert nincs eszköz ebben a környezetben.

## 3.8.1 – 3.8.2

- **Biztonsági mentés:**
  - A hibás részeket kihagyja, a többit visszaállítja, és felsorolja, mi maradt ki.
  - A fájlválasztó a Letöltések/Fokusz mappában nyílik meg.
  - Napi automatikus mentés készül, és friss telepítéskor felajánlja a visszaállítást.
  - Mostantól **minden Fókusz-adat** benne van, kivéve a csapattagságot (a Firebase-azonosító telepítésenként új) és az ideiglenes kameraképeket. Új telepítésre minden visszaáll; ugyanarra a telepítésre csak a haladás és a statisztika, hogy régi mentéssel ne lehessen elköltött jutalmat visszaszerezni.
  - Az időbankból a mentés óta kivett idő ugyanarra a telepítésre visszaállításkor levonódik.
- **Menü:** sorrend és elrejtés (Beállítások → Menü). Az első 4 látható menüpont az alsó sávban is megjelenik.
- **Kereső:** a fejlécben és a menüben, ékezet nélkül is működik. A beállításoknál kinyitja és odagörgeti a megfelelő csoportot.
- **Mindig használható appok:** szerkeszthető lista; a telefon Beállítások appja fix.
- **Sakkfeladványok** (új menüpont):
  - A feladványok a **Lichess nyilvános API-jából** jönnek (`/api/puzzle/next`), a szinthez legközelebbi nehézségi fokozattal. Az app nem gyárt saját feladványt.
  - A szint Elo-szerűen igazodik a megoldásokhoz. Kezdéskor választható, vagy átvehető a Lichess-feladványszint.
  - Jutalom: hibátlan megoldás +30 mp, tippel +15 mp, naponta legfeljebb 10 perc.
  - A Lichesen megoldott feladványokat a nyilvános aktivitási API (`/api/user/{név}/activity`) alapján ugyanebből a keretből jóváírja.
  - A Chess.com nem teszi közzé a megoldott feladványokat, ezért ott nem ellenőrizhető.
  - Új választható alapquest: **„5 sakkfeladvány”**.
- **Állandó aláírás:** elég egyetlen titok (`FOKUSZ_KEYSTORE_B64`). Az `ALAIRAS.txt` a tanúsítvány SHA-256 ujjlenyomatát is tartalmazza.

## 3.9.0

- **Saját dizájn** (Beállítások → Megjelenés): világos, sötét vagy AMOLED alap; 12 kiemelőszín és egyedi árnyalat; lekerekítés, keret, retró árnyék, címbetű és időkijelző (gyűrű vagy sávok). Az olvashatóságot a kiemelőszín kontrasztjának automatikus javítása biztosítja.
- **Egyenleg a fejlécben:** a saját idő mindig látszik, koppintásra a Képernyőidő fülre visz.
- **Széf** (opcionális, alapból kikapcsolva):
  - Titkosított jegyzetek és fotók: Android Keystore AES-GCM, a PIN PBKDF2-vel tárolva.
  - Appzár: a kiválasztott appok csak PIN-nel nyílnak meg, bekapcsolt háttérvédelem mellett.
  - A Fókusz is zárolható PIN-nel.
  - Öt hibás próbálkozás után 30 másodperc várakozás jön. Elfelejtett PIN esetén csak a Széf törlésével lehet feloldani.
  - A Széf tartalma nem kerül a mentésbe, és az app törlésekor elvész.
- **Beállítások:**
  - gyors áttekintés a tetején;
  - kategóriák (Alapok, Feladatok és jutalmak, Testreszabás, Adatok és biztonság) és ikonok;
  - külön Megjelenés, illetve Értesítések és visszajelzések csoport.

- **3.9.1:** „Mai nap” kártya a Képernyőidő fül tetején: köszöntés, sorozat, animált haladásgyűrűk (alapquestek, tanulás, feladványok, feladatok) és javasolt következő lépés.

## 3.10.0 – Telefonszéf a Fókuszmódban

- **Telefonszéf** (Fókuszmód fül, a tanulási blokk alatt):
  - **Hely kijelölése kamerával:** 8 másodperced van letenni a telefont oda, ahol a tanulás alatt lesz. Az előlapi kamera megjegyzi, mit lát onnan (pl. a plafont), a giroszkóp/gyorsulásmérő pedig a dőlésszöget.
  - **Parkolás:** tanulás indításakor (vagy a „Telefon leparkolása” gombbal) a telefon a helyére kerül, a képernyő elsötétül és ébren marad.
  - **Riasztás:** ha a telefont kiveszed vagy elmozdítod, hang és rezgés szól addig, amíg vissza nem teszed. A riasztó hang kikapcsolható; ekkor csak rezgés jelez.
  - **Érzékenység:** Enyhe, Közepes vagy Szigorú.
  - **Bónusz:** ha a blokk legalább 80%-ában le volt parkolva, és egyszer sem vetted ki, a fókuszjutalom +25%-a jár. Az idő előtti befejezés kivételnek számít.
  - Kamera-engedély nélkül csak a dőlésszöget figyeli, ami kevésbé pontos.
- A korábbi PIN-es Széf neve mostantól **Privát széf**. Továbbra is opcionális és alapból ki van kapcsolva.
