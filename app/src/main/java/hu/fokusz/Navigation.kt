package hu.fokusz

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.Normalizer
import java.util.Locale

/** Egy menüpont (fül) a bal oldali menüben és az alsó sávban. */
internal data class MenuEntry(val id: Int, val symbol: String, val title: String, val description: String)

/** A menü sorrendje és láthatósága, a felhasználó által szerkeszthetően. */
internal object MenuStore {
    const val SETTINGS = 6
    const val VAULT = 14
    const val BOTTOM_COUNT = 4
    val all = listOf(
        MenuEntry(2, "◷", "Képernyőidő", "Egyenleg, appok feloldása, védelem"),
        MenuEntry(1, "✦", "Questek", "Napi küldetések, energiaszint, saját questek"),
        MenuEntry(5, "◉", "Fókuszmód", "Tanulási blokkok, tantárgyak, jegyzetek"),
        MenuEntry(12, "▤", "Időbank", "Megtakarítás, kamat, heti elszámolás"),
        MenuEntry(3, "▥", "Statisztika", "Szint, sorozat, heti visszatekintés"),
        MenuEntry(4, "◎", "AI-edző", "Kamerás edzés ismétlésszámlálással"),
        MenuEntry(13, "♞", "Sakkfeladványok", "Lichess-feladványok a szintedhez"),
        MenuEntry(11, "▣", "Kvíz fotózása", "Javított kvíz → képernyőidő"),
        MenuEntry(8, "🔥", "Duolingo", "Napi lecke igazolása"),
        MenuEntry(10, "📚", "Xeropan", "Nyelvgyakorlás jutalma"),
        MenuEntry(9, "👥", "Csapatok", "Közös idő, csapatbank, chat"),
        MenuEntry(0, "♠", "Gambling", "Érmedobás, kockapárbaj, blackjack"),
        MenuEntry(VAULT, "🔐", "Privát széf", "PIN-es jegyzetek, fotók, appzár"),
        MenuEntry(SETTINGS, "⚙", "Beállítások", "Minden beállítás egy helyen"),
    )
    private val byId = all.associateBy { it.id }

    private fun prefs(c: Context) = c.getSharedPreferences("fokusz_options_v1", Context.MODE_PRIVATE)

    fun entry(id: Int): MenuEntry? = byId[id]

    /** Az opcionális menüpontok csak bekapcsolva jelennek meg. */
    private fun available(c: Context, id: Int) = id != VAULT || FocusPrefs.vaultFeature(c)

    fun order(c: Context): List<MenuEntry> {
        val saved = prefs(c).getString("menu_order", null)?.split(",")?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val known = saved.filter { it in byId }.distinct()
        return (known + all.map { it.id }.filter { it !in known }).filter { available(c, it) }.map { byId.getValue(it) }
    }

    fun hidden(c: Context): Set<Int> = prefs(c).getString("menu_hidden", "").orEmpty().split(",")
        .mapNotNull { it.toIntOrNull() }.filter { it != SETTINGS && it in byId }.toSet()

    fun visible(c: Context): List<MenuEntry> = hidden(c).let { hidden -> order(c).filter { it.id !in hidden } }

    /** Az alsó sávban az első néhány látható menüpont jelenik meg. */
    fun bottomBar(c: Context): List<MenuEntry> = visible(c).take(BOTTOM_COUNT)

    fun move(c: Context, id: Int, delta: Int) {
        val ids = order(c).map { it.id }.toMutableList()
        val from = ids.indexOf(id)
        val to = (from + delta).coerceIn(0, ids.lastIndex)
        if (from < 0 || from == to) return
        ids.add(to, ids.removeAt(from))
        prefs(c).edit().putString("menu_order", ids.joinToString(",")).apply()
    }

    fun setHidden(c: Context, id: Int, hide: Boolean) {
        if (id == SETTINGS) return
        val next = if (hide) hidden(c) + id else hidden(c) - id
        prefs(c).edit().putString("menu_hidden", next.joinToString(",")).apply()
    }

    fun reset(c: Context) { prefs(c).edit().remove("menu_order").remove("menu_hidden").apply() }
}

/** Kereshető funkció vagy beállítás: hová visz (fül) és melyik beállításcsoportot nyitja ki. */
internal data class SearchTarget(val title: String, val tab: Int, val keywords: String, val section: String? = null)

internal object FeatureSearch {
    private const val S = MenuStore.SETTINGS
    private const val PROTECTION = "Védelem és engedélyek"
    private const val APPS = "Korlátozott appok"
    private const val UNLOCK = "Feloldás"
    private const val QUESTS = "Questek és edzés"
    private const val REWARDS = "Időkeret és jutalmak"
    private const val LOOK = "Megjelenés"
    private const val BACKUP = "Mentés és adatvédelem"
    private const val MENU = "Menü"
    private const val VAULT_SECTION = "Privát széf"
    private const val NOTIFY = "Értesítések és visszajelzések"

    val targets = MenuStore.all.filter { it.id != MenuStore.VAULT }.map { SearchTarget(it.title, it.id, it.description) } + listOf(
        SearchTarget("Alkalmazás feloldása", 2, "megnyitás instagram tiktok youtube idő indok"),
        SearchTarget("Célperselyek", 2, "megtakarítás cél persely"),
        SearchTarget("Időmozgások kivonata", 2, "kivonat előzmény napló jóváírás levonás"),
        SearchTarget("Ismétlődő fókuszsávok", 2, "ütemezés órarend esti tiltás menetrend"),
        SearchTarget("Napi energiaszint", 1, "fáradt lendületes energia"),
        SearchTarget("Saját quest", 1, "egyéni feladat sablon"),
        SearchTarget("Quest kihagyása", 1, "skip kihagyás"),
        SearchTarget("Heti Boss Fight", 3, "boss heti kihívás"),
        SearchTarget("Heti visszatekintés", 3, "összegzés hét"),
        SearchTarget("Teljesített feladatok naponként", 3, "napló előzmény nap"),
        SearchTarget("Mérföldkövek, sorozatvédő", 3, "achievement sorozat streak jelvény"),
        SearchTarget("5 perces kezdés", 5, "halogatás rövid blokk kezdés"),
        SearchTarget("Fókusz alatti appengedélyek", 5, "tanulás alatt engedélyezett app"),
        SearchTarget("Telefonszéf (telefon leparkolása)", 5, "széf vault telefon letesz parkolás kamera hely riasztás kivesz"),
        SearchTarget("Heti elszámolás", 12, "hét zárás kockázat biztos megtartás"),
        SearchTarget("Érmedobás, kocka, blackjack", 0, "játék tét fej írás"),
        SearchTarget("Sakkfeladvány megoldása", 13, "puzzle taktika lichess sakk feladvány szint"),
        SearchTarget("Lichesen megoldott feladványok", 13, "lichess puzzle ellenőrzés"),
        SearchTarget("Háttérvédelem indítása", S, "engedély használati adatok megjelenítés felett korlátozott beállítás", PROTECTION),
        SearchTarget("Lebegő ablakok figyelése", S, "lebegő osztott ablak", PROTECTION),
        SearchTarget("Automatikus indítás", S, "újraindítás boot", PROTECTION),
        SearchTarget("Előtérfigyelés diagnosztikája", S, "hiba diagnosztika napló", PROTECTION),
        SearchTarget("Appok korlátozása és napi plafon", S, "app limit plafon saját keret feloldás kell", APPS),
        SearchTarget("Mindig használható appok", S, "classroom email chatgpt chrome google kivétel engedélyezett", APPS),
        SearchTarget("Gondolkodási idő feloldás előtt", S, "várakozás szünet feloldás", UNLOCK),
        SearchTarget("Vészfeloldás", S, "vész 3 perc", UNLOCK),
        SearchTarget("Pihenőnap", S, "havi pihenő", UNLOCK),
        SearchTarget("Közösségi appok kijelölése", S, "feloldás kijelölés vicces", UNLOCK),
        SearchTarget("Napi alapquestek", S, "alapquest sorrend választás", QUESTS),
        SearchTarget("Sakkfiókok", S, "chess.com lichess sakk", QUESTS),
        SearchTarget("Edzés kamera nélkül", S, "kamera kézi számlálás", QUESTS),
        SearchTarget("Jutalomplafon", S, "maximum egyenleg plafon", REWARDS),
        SearchTarget("Figyelmeztetés fogyó időnél", S, "rezgés figyelmeztetés", REWARDS),
        SearchTarget("Időbank kamata", S, "kamat bank", REWARDS),
        SearchTarget("Közös idő automatikus használata", S, "csapat közös idő", REWARDS),
        SearchTarget("Dizájn, téma", S, "megjelenés szín sötét világos", LOOK),
        SearchTarget("Rezgés, vicces üzenetek, esti összegzés", S, "értesítés rezgés humor", NOTIFY),
        SearchTarget("Gyorsindító csempe", S, "csempe értesítési sáv", NOTIFY),
        SearchTarget("Biztonsági mentés és visszaállítás", S, "mentés backup visszaállítás import export", BACKUP),
        SearchTarget("Menü sorrendje", S, "menü sorrend elrejtés alsó sáv", MENU),
        SearchTarget("Privát széf: jegyzetek, fotók, appzár", S, "széf vault pin titkos jegyzet fotó kép appzár zárolás", VAULT_SECTION),
        SearchTarget("Saját dizájn", S, "egyedi dizájn szín téma sötét amoled betű lekerekítés", LOOK),
    )

    fun normalize(text: String): String = Normalizer.normalize(text.lowercase(Locale.forLanguageTag("hu")), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

    fun search(query: String): List<SearchTarget> {
        val words = normalize(query).split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return targets.map { target ->
            val title = normalize(target.title)
            val haystack = title + " " + normalize(target.keywords)
            target to if (words.all { haystack.contains(it) }) (if (words.all { title.contains(it) }) 2 else 1) else 0
        }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }.take(12)
    }
}

/** Alkalmazáson belüli ugrás: melyik beállításcsoportot kell kinyitni és odagörgetni. */
internal object AppNav {
    var pendingSection by mutableStateOf<String?>(null)
    /** Növekszik, ha a menü sorrendje vagy láthatósága változott. */
    var menuRevision by mutableStateOf(0)
    /** Fül megnyitása a tartalomból (pl. a Beállításokból a Széfre). */
    var openTab by mutableStateOf<Int?>(null)
}

internal val LocalPageScroll = staticCompositionLocalOf<ScrollState?> { null }

/** Kereső: mező és találatok; a kiválasztott találatra navigál. */
@Composable internal fun SearchPanel(query: String, onQuery: (String) -> Unit, onPick: (SearchTarget) -> Unit) {
    val look = FokuszAppearance.look
    OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("🔍 Keresés a funkciók között") }, placeholder = { Text("pl. mentés, feloldás, kamat") })
    if (query.isNotBlank()) {
        val results = FeatureSearch.search(query)
        if (results.isEmpty()) Text("Nincs találat.", color = look.muted, fontSize = 13.sp)
        for (result in results) {
            val where = MenuStore.entry(result.tab)?.title.orEmpty() + (result.section?.let { " › $it" } ?: "")
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = { onPick(result) })
                .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(result.title, color = look.foreground, fontWeight = FontWeight.SemiBold)
                Text(where, color = look.muted, fontSize = 12.sp)
            }
        }
    }
}

/** A menü szerkesztése: sorrend nyilakkal, láthatóság kapcsolóval. */
@Composable internal fun MenuEditor(revision: Int, onChanged: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val look = FokuszAppearance.look
    val order = androidx.compose.runtime.remember(revision) { MenuStore.order(context) }
    val hidden = androidx.compose.runtime.remember(revision) { MenuStore.hidden(context) }
    val bottom = order.filter { it.id !in hidden }.take(MenuStore.BOTTOM_COUNT).map { it.id }.toSet()
    Text("A nyilakkal rendezheted a menüt. Az első ${MenuStore.BOTTOM_COUNT} látható elem az alsó sávban is megjelenik.",
        color = look.muted, fontSize = 12.sp)
    order.forEachIndexed { index, item ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.symbol, Modifier.width(26.dp), color = look.link)
            Column(Modifier.weight(1f)) {
                Text(item.title, color = if (item.id in hidden) look.muted else look.foreground,
                    fontWeight = if (item.id in bottom) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp)
                if (item.id in bottom) Text("alsó sávban is", color = look.link, fontSize = 11.sp)
                else if (item.id in hidden) Text("rejtett (keresővel elérhető)", color = look.muted, fontSize = 11.sp)
            }
            TextButton(onClick = { MenuStore.move(context, item.id, -1); onChanged() }, enabled = index > 0) { Text("▲") }
            TextButton(onClick = { MenuStore.move(context, item.id, 1); onChanged() }, enabled = index < order.lastIndex) { Text("▼") }
            Switch(checked = item.id !in hidden, enabled = item.id != MenuStore.SETTINGS,
                onCheckedChange = { MenuStore.setHidden(context, item.id, !it); onChanged() })
        }
    }
    TextButton(onClick = { MenuStore.reset(context); onChanged() }) { Text("Alapértelmezett sorrend") }
}
