package hu.fokusz

/**
 * Az Android használati eseményeiből vezeti, mely appok aktivitásai látszanak éppen.
 *
 * Lebegő ablaknál (HyperOS: az app alulról lassan felhúzva kis ablakká válik), osztott
 * képernyőnél vagy kép a képben módban egyszerre több app is RESUMED állapotban lehet.
 * A korábbi megoldás csak a legutóbb előtérbe került appot figyelte, ezért ha az Instagram
 * lebegő ablakban futott a kezdőképernyő fölött, a Fókusz a kezdőképernyőt látta, és nem
 * vonta le az időt. Ez az osztály minden látható appot nyilván tart.
 *
 * Tisztán Kotlin, Android-függőség nélkül, hogy egységtesztelhető legyen.
 */
internal class ForegroundTracker(
    /** Ennyi ideig fogadunk el egy nem legfelső (lebegő) appot új esemény nélkül. */
    private val secondaryMaxAgeMillis: Long = 3 * 60 * 60_000L,
) {
    enum class Kind { RESUMED, PAUSED, STOPPED, DESTROYED, RESET }

    private class Visible(val classes: MutableSet<String>, var since: Long)

    private val visible = LinkedHashMap<String, Visible>()
    private val log = ArrayDeque<String>()

    fun apply(kind: Kind, pkg: String, cls: String?, at: Long) {
        val activity = cls.orEmpty()
        when (kind) {
            Kind.RESUMED -> {
                if (pkg.isBlank()) return
                val entry = visible.getOrPut(pkg) { Visible(mutableSetOf(), at) }
                entry.classes.add(activity)
                entry.since = at
            }
            Kind.PAUSED, Kind.STOPPED, Kind.DESTROYED -> {
                val entry = visible[pkg] ?: return
                entry.classes.remove(activity)
                if (entry.classes.isEmpty()) visible.remove(pkg)
            }
            Kind.RESET -> visible.clear()
        }
        remember("${kind.name.lowercase()} ${pkg.ifBlank { "–" }}${if (activity.isBlank()) "" else " · " + activity.substringAfterLast('.')}", at)
    }

    /** A legutóbb előtérbe került, még látható app csomagneve, vagy üres szöveg. */
    fun top(): String = visible.maxByOrNull { it.value.since }?.key.orEmpty()

    /**
     * Minden látható app a legutóbbitól visszafelé. A nem legfelső, régóta esemény nélküli
     * bejegyzéseket kihagyjuk, hogy egy elveszett esemény ne zárolhassa a telefont órákig.
     */
    fun visiblePackages(now: Long): List<String> {
        val ordered = visible.entries.sortedByDescending { it.value.since }
        return ordered.filterIndexed { index, entry ->
            index == 0 || now - entry.value.since <= secondaryMaxAgeMillis
        }.map { it.key }
    }

    fun isVisible(pkg: String): Boolean = pkg in visible

    fun clear() = visible.clear()

    /** Rövid, ember által olvasható napló a diagnosztikai képernyőhöz. */
    fun recentEvents(): List<String> = log.toList()

    private fun remember(text: String, at: Long) {
        log.addFirst("${java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0)}  $text")
        while (log.size > 40) log.removeLast()
    }
}
