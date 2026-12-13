# Fókusz (Android)
A korábbi, AccessibilityService-t használó megoldás helyett az alkalmazás a használati adatok és az alkalmazások feletti megjelenítés engedélyével figyeli a kiválasztott appokat, és az időkeret lejárta után tájékoztató képernyővel fedi le őket.

A működéshez az alkalmazás megnyitása után két külön engedélyt kell megadni, majd a "Védelem elindítása" gombot megnyomni. A Xiaomi energiatakarékos funkciói a háttérfigyelést leállíthatják, ezért a korlátozás nélküli akkumulátorhasználat javasolt.

A blokk nem rendszerszintű tiltás; a felhasználó a telefon beállításaiban leállíthatja a szolgáltatást. Az időmérés és a játék könyvelése helyben fut. A heti elszámolás a saját keretet, a banki egyenleget és a választást a Firebase-szerverrel szinkronizálja. A szerver telepítését és tesztjeit a [heti elszámolás leírása](functions/README.md) tartalmazza.

A ZIP-ből APK-t a GitHub Actions build készít, a Debug APK telepíthető.

## 3.7

A lebegő vagy osztott ablakban futó korlátozott appok is fogyasztják az időt. A Classroom, az e-mail, a ChatGPT, a Chrome, a Google és a Beállítások mindig használhatók. A Beállítások csoportosítva, appnként egy helyen szerkeszthetők, az edzős questek kamera nélkül is teljesíthetők. Részletek, a jutalmak átvizsgálása és a banki javaslat: [docs/FOKUSZ_3.7.md](docs/FOKUSZ_3.7.md).

## 3.8

Naptár nélkül, egységes jutalmakkal (időzített feladat = idő 3/4-e), aktivitáshoz kötött bankkamattal, napi energiaszinttel, sorozatvédővel, gondolkodási idővel a feloldás előtt, esti összegzéssel és gyorscsempével. Telepítési útmutató (Play Protect) és a döntések: [docs/FOKUSZ_3.8.md](docs/FOKUSZ_3.8.md).

## 3.10.0

- Telefonszéf a Fókuszmódban: a telefon helyét a kamera jelöli ki, és ha tanulás közben kiveszed, hang és rezgés jelez. Ha végig a helyén marad, bónusz jár. Részletek: [docs/FOKUSZ_3.8.md](docs/FOKUSZ_3.8.md).
