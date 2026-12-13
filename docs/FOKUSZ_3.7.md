# Fókusz 3.7 – változások, ellenőrzés, nyitott kérdések

> A nyitott kérdéseket a 3.8 eldöntötte, a naptár kikerült: lásd [FOKUSZ_3.8.md](FOKUSZ_3.8.md).

Alap: a `fokusz-3.6.1` ág (ebből készült a telepített APK). A `main` ág még a 2.8-as állapotot tartalmazza.

## 1. Elkészült

### Időszámlálási hiba: lebegő ablak (Instagram)
- **Ok:** HyperOS-en ha egy appot alulról lassan felhúzol, lebegő ablakká alakul, a kezdőképernyő pedig előtérbe kerül. A Fókusz eddig csak a legutóbb előtérbe került appot (a kezdőképernyőt) figyelte, ezért nem vonta le az Instagram idejét.
- **Javítás:** az új `ForegroundTracker` minden látható (RESUMED) appot nyilvántart, a `FocusService` pedig a látható appok közül a korlátozottat figyeli. Lebegő vagy osztott ablakban is fogy az idő, illetve zárolás vagy feloldás szükséges.
- Ha a takaróképernyőről kilépsz, miközben az app lebegő ablakban fut, 15 mp-ed van bezárni (felső sáv jelzi), utána újra zárol.
- A kikapcsolt kijelző alatt keletkezett használati események sem vesznek el: a korábbi 30 mp helyett legfeljebb 12 órára visszamenőleg dolgozza fel őket. Az azonos ezredmásodpercben érkező események kezelése is javult.
- Kapcsoló: Beállítások → Védelem és engedélyek → „Lebegő és osztott ablakok figyelése” (alapból be).
- Diagnosztika: ugyanott, „Előtérfigyelés diagnosztikája”. Mutatja a legfelső appot, a figyelt appot, a látható appokat és az utolsó eseményeket.

### Mindig használható appok
Classroom, e-mail (Gmail, Outlook, gyári e-mail), ChatGPT, Chrome, Google, Beállítások (és a Xiaomi biztonsági központ), valamint az alapértelmezett kezdőképernyő. Ezeket semmilyen szabály nem zárolja: sem a feloldás, sem a fókuszmód, sem a quest. A régi böngészőtiltás megszűnt.

### Beállítások egységesítése (1. prioritás)
- Összecsukható csoportok: Védelem és engedélyek · Korlátozott appok · Feloldás · Questek és edzés · Időkeret és jutalmak · Megjelenés · Mentés és adatvédelem.
- **Appnként egy helyen** állítható, hogy kell-e feloldás (idő + indok), fogyassza-e a saját időt, és mekkora a napi plafon. Az ellentmondó kombinációt („feloldás kell”, de „nem fogyaszt időt”) a felület már nem engedi, mert feloldásnál mindig fogy az idő.
- Feloldásra **bármelyik telepített app** kijelölhető, nem csak a beépített közösségi lista. A biztonsági mentés ezt is helyesen menti és tölti vissza.
- A védelem kártyája (engedélyek, indítás/leállítás) egyetlen közös elem, és ugyanaz jelenik meg a Képernyőidő fülön és a Beállításokban. A korábbi, ténylegesen nem érvényes, fix „figyelt alkalmazások” lista eltűnt.
- A jutalomplafon és a figyelmeztetés választógombokkal állítható. A korábbi jelölőnégyzetes lista félrevezető („4–6 órás plafon”) szövege kijavítva.
- A kapcsolók azonnal mentődnek, és érvénybe is lépnek: a lebegőablak-kapcsoló és az appszabályok azonnal frissítik a háttérfigyelést.
- Az app induló füle a Képernyőidő lett (korábban a Gambling).
- A megjelenésválasztó dupla „Dizájn váltása” gombja eltűnt (a fejlécben maradt egy gyorsváltó).

### Feloldási rendszer (2. prioritás)
A 3.6.1-ben már megvolt: appválasztás, időtartam, 6 indok, lejáratkor újrazárás, napi vészkeret, pihenőnap, előzmények. A 3.7 változásai:
- működik lebegő és osztott ablaknál is;
- a mindig használható appokra nem vonatkozik;
- bármelyik app kijelölhető;
- a feloldás beállítása az appszabályokkal együtt, egy helyen történik.

### Edzés kamera nélkül
- Az edzős questeknél: „Kamera nélkül számolom” → „+1 ismétlés” (két koppintás között legalább 1,2 mp), planknél stopper.
- Kikapcsolható: Beállítások → Questek és edzés → „Edzés kamera nélkül is”.
- A kivonatban „(kamera nélkül)” megjegyzés jelzi. A jutalom egyelőre ugyanaz, lásd a döntendő kérdéseket.
- Az AI-edző ismétlésenkénti külön jutalma továbbra is csak kamerával jár, különben korlátlanul kattintgatható lenne.

### Jutalmak
- A saját questek és a személyes Boss Fight jutalma is a Beállításokban megadott jutalomplafonig növeli az egyenleget, ahogy a többi questjutalom. Korábban ezek megkerülték a plafont.

### További újdonságok
- **Heti visszatekintés** (Statisztika fül): az elmúlt 7 nap szerzett és elhasznált ideje, a feladatok, a feloldások, a leggyakoribb feloldási indok és rövid megfigyelések.
- **Használat utáni visszajelzés:** lejárt feloldás után a Fókusz megkérdezi, sikerült-e elintézni, amiért megnyitottad. Az arány a heti visszatekintésben látszik.
- **Figyelmeztetés egy perccel a feloldás lejárta előtt:** rezgés és rövid üzenet.
- **Dolgozatra készülési terv** (Fókuszmód fül): a naptár „dolgozat”, „témazáró”, „vizsga”, „beadandó”, „felelés” stb. eseményeihez napi tanulási adagot javasol, és egy gombbal beállítja a blokk hosszát.
- **Aktivitáshoz kötött bankkamat – próba**, alapból **kikapcsolva** (Beállítások → Időkeret és jutalmak). A 4. pontban javasolt szabályt valósítja meg, így kipróbálható, mielőtt végleges döntés születik.
- **Rezgés kapcsoló;** a vicces üzenetek kapcsolója átkerült a „Megjelenés és visszajelzések” csoportba (korábban két helyen is szerepelt).

## 2. Ellenőrzés
- GitHub Actions: a teljes app minden feltöltés után lefordult (`assembleDebug`), és az egységtesztek is sikeresen lefutottak:
  - `ForegroundTrackerTest`: normál appváltás, lebegő ablak, bezárás, appon belüli képernyőváltás, elévülés, újraindítás;
  - `TimeBankStateTest`: régi 10%-os kamat, aktivitáshoz kötött kamat, tétlen nap;
  - `ExamPlannerTest`: magyar kulcsszavak, napi adag.
- **Telefonon nem próbáltam ki**, mert itt nincs Android-eszköz vagy emulátor. A lebegő ablakos javítást a valós telefonon kell ellenőrizni. Ha nem működik, a diagnosztikai lista képernyőképe megmutatja, milyen eseményeket küld a HyperOS.

## 3. Jutalmak átvizsgálása

### Dupla jóváírás
A személyes egyenlegnél nem találtam dupla jóváírást. Minden jutalomtípusnak van nyugtája vagy állapotzárja:

| Jutalom | Védelem |
|---|---|
| Quest | `phase = 2` zár, szinkronizált lezárás |
| Sakkparti | partinkénti nyugta, a mentésből visszaállítás után is |
| Duolingo / tanulási igénylés | napi nyugta egy szinkronizált blokkban |
| Xeropan | napi zár |
| Fókuszblokk | állapotváltás jóváírás előtt |
| Saját quest, Boss Fight | futásonkénti / hetenkénti nyugta |
| Csapatjutalom | Firestore-esemény egyedi azonosítóval |
| Kvíz | előzmény-összehasonlítás |

### Eltérő vagy bizonytalan jutalomértékek (nem változtattam rajtuk)

| Tevékenység | Alapquest | Extra quest | Megjegyzés |
|---|---|---|---|
| Fekvőtámasz | 10 **vagy** 20 db → +10 p | 20 db → +10 p, 10 db → +6 p | az alapquestben 10 db ugyanannyit ér, mint 20 |
| Kitörés 12 db | +8 p | +10 p | eltér |
| Plank 30 mp | +7 p | +10 p | eltér |
| Asztalrend 10 perc | +7 p | +9 p | eltér |
| Kosárlabda | 20 perc → +15 p | 25 perc → +20 p | arány: 75% vs. 80% |
| Időzített tanulás | 20 perc → +15 p (75%) | 20 perc → +15 p | a mélyfókusz csak 50%-ot ad (20 perc → +10 p), az egyéni quest 67%-ot |
| Személyes Boss Fight | – | +45 p | a régi specifikációban +15 p |
| Edzés fókusz közben | 2× jutalom (kivéve kitörés) | – | a kitörés kimaradása szándékos? |
| AI-edző | 10 fekvő = +2 p | napi korlát nélkül | szándékosan korlátlan? |
| Kvíz | +30 mp / helyes válasz | – | a jutalomplafon nem vonatkozik rá |

## 4. Bank és heti elszámolás

### Jelenlegi működés
- **Napi zárás:** a nap végén megmaradt saját idő a bank „várakozó” részébe kerül, és másnaptól vehető ki.
- **Kamat:** naponta a teljes bank (kivehető + várakozó) 10%-a, kamatos kamattal. Egy hét alatt ez kb. 1,95-szörös növekedés.
- **Heti elszámolás (Firebase):** vasárnap 23:59:59-kor zárás, alapja a saját szabad idő és a saját bank összege.
  - Biztos megtartás: 20% (csapatban az első helyezettnek 30%).
  - Kockázatos: 20% (30%) eséllyel 100% marad, egyébként 0.
  - A két választás várható értéke azonos. A megtartott rész hétfőn a bankba kerül, és rögtön 10% kamatot kap.
- **Következmény:**
  - Akinek a heti elszámolása szinkronizál, annak a bankja hetente kb. 0,43-szorosára esik vissza (1,95 × 20% × 1,1), így hosszú távon nem halmozódik fel.
  - A héten belül azonban egy 10 órás bank napi 1 óra kamatot termel, ami bőven fedezi a napi 30 perces alapkeretet feladatok nélkül is.
  - Aki nem szinkronizál (offline, Firebase nélkül), annak a bankja korlátlanul, naponta 10%-kal nő.

### Javasolt pontos szabály (az 1–2. pont próbaként bekapcsolható, alapból ki)
1. **Napi kamat** = a három érték közül a legkisebb:
   - a bank 10%-a,
   - az aznap feladatokkal szerzett idő 50%-a (quest, tanulás, edzés, nyelv, kvíz, sakk; játéknyeremény és banki kivét nem számít bele),
   - **30 perc**.
2. Feladat nélküli napon nincs kamat, de a megtakarítás megmarad.
3. A heti elszámolás változatlan marad (20% / 30%, biztos vagy kockázatos, azonos várható érték).
4. **Csapatbank kamata** = a három érték közül a legkisebb:
   - a csapatbank 10%-a,
   - a tagok aznapi feladatjutalmainak 50%-a,
   - tagonként 30 perc.
5. **Szinkronizálás nélkül** helyi heti zárás: a biztos 20% marad meg, sorsolás nélkül. Így Firebase nélkül sem nő korlátlanul.

Példák:

| Bank | Aznap szerzett idő | Napi kamat |
|---|---|---|
| 10 óra | 40 perc | min(60, 20, 30) = **20 perc** |
| 10 óra | 0 perc | **0** |
| 1 óra | 60 perc | min(6, 30, 30) = **6 perc** |

## 5. Döntést igénylő kérdések
1. Elfogadod-e a 4. pont szerinti banki kamatszabályt (próbaként már bekapcsolható)? Ha igen, legyen-e alapértelmezett, és legyen-e más az 50% vagy a 30 perces plafon?
2. A kamera nélküli edzés ugyanannyi jutalmat érjen, mint a kamerás, vagy kevesebbet (pl. 50%-ot)?
3. A 3. pontban felsorolt eltérő jutalmak közül melyik legyen a végleges érték (pl. kitörés +8 vagy +10)?
4. A mélyfókusz (50%), az időzített quest (75%) és az egyéni quest (67%) aránya maradjon eltérő, vagy legyen egységes?
5. A személyes Boss Fight jutalma +45 vagy +15 perc legyen?
6. Az AI-edzőnek legyen-e napi jutalomkorlátja?
7. Az aláírókulcs: hogy a frissítések ne kérjenek újratelepítést, a GitHub Actionsnek állandó aláírókulcs kell (GitHub Secrets). Beállítsuk?

## 6. Ismert korlátok
- A biztonsági mentés továbbra is csak a beépített közösségi appok „saját keretből fogy” és napi plafon beállításait menti; más appokét nem. A feloldási kijelölést mindenhol menti.
- A lebegő ablakos zárolásnál a Fókusz nem tudja bezárni a másik app ablakát, csak takarni, vagy időt adni a bezárásra.
- A kép a képben (PiP) módban futó videót a rendszer szüneteltetettként jelenti, ezért azt továbbra sem számolja.
