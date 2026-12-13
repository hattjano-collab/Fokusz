package hu.fokusz

import android.content.Context
import java.time.LocalDate

/**
 * Egységes jutalomszabály (3.8):
 * - időzített feladat (alapquest, extra quest, egyéni csere, saját quest): az idő 3/4-e, egész percre kerekítve;
 * - mélyfókusz: az idő fele (külön szabály, mert hossza szabadon választható és korlátlanul indítható);
 * - edzés: ismétlésenként rögzített érték, így a cél változásával arányosan változik;
 * - kamera nélküli (kézi) számlálás: a kamerás jutalom 3/4-e.
 */
internal object QuestRewards {
    const val TIMED_NUMERATOR = 3
    const val TIMED_DENOMINATOR = 4

    /** Időzített feladat jutalma másodpercben, egész percre kerekítve (legalább 1 perc). */
    fun timed(seconds: Int): Int {
        if (seconds <= 0) return 0
        val raw = seconds.toLong() * TIMED_NUMERATOR / TIMED_DENOMINATOR
        return (((raw + 30) / 60) * 60).coerceAtLeast(60).toInt()
    }

    /** Ismétlésenkénti (planknél másodpercenkénti) érték másodpercben. */
    fun perUnit(mode: String): Int = when (mode) {
        "pushups" -> 30
        "squats" -> 24
        "lunges" -> 40
        "plank" -> 14
        else -> 24
    }

    /** Edzős feladat jutalma, egész percre kerekítve (legalább 1 perc). */
    fun exercise(mode: String, goal: Int): Int {
        if (goal <= 0) return 0
        val raw = perUnit(mode).toLong() * goal
        return (((raw + 30) / 60) * 60).coerceAtLeast(60).toInt()
    }

    fun forQuest(kind: QuestKind, mode: String, goal: Int, chessReward: Int = 300): Int = when (kind) {
        QuestKind.TIMED -> timed(goal)
        QuestKind.PUSHUPS, QuestKind.EXERCISE -> exercise(mode, goal)
        QuestKind.CHESS -> chessReward
        QuestKind.PUZZLES -> goal * 60
    }

    /** Kézi számlálásnál a jutalom 3/4-e. */
    fun manual(reward: Int): Int = (reward.toLong() * 3 / 4).toInt()
}

/** A felhasználó napi energiaszintje: az extra questek kiválasztását és nehézségét igazítja. */
internal enum class EnergyLevel(val label: String, val icon: String, val factor: Double, val detail: String) {
    TIRED("Fáradt", "😴", 0.8, "Rövidebb, nyugodtabb feladatok, 20%-kal kisebb célok"),
    NORMAL("Normál", "🙂", 1.0, "Szokásos feladatok"),
    ENERGETIC("Lendületes", "⚡", 1.2, "Több mozgás, 20%-kal nagyobb célok (és jutalmak)");
}

internal object DailyEnergy {
    private fun prefs(c: Context) = c.getSharedPreferences("fokusz_energy_v1", Context.MODE_PRIVATE)

    fun today(c: Context): EnergyLevel {
        val p = prefs(c)
        if (p.getString("day", null) != LocalDate.now().toString()) return EnergyLevel.NORMAL
        return EnergyLevel.entries.firstOrNull { it.name == p.getString("level", null) } ?: EnergyLevel.NORMAL
    }

    fun chosenToday(c: Context): Boolean = prefs(c).getString("day", null) == LocalDate.now().toString()

    fun set(c: Context, level: EnergyLevel) {
        prefs(c).edit().putString("day", LocalDate.now().toString()).putString("level", level.name).apply()
    }

    private val calm = setOf(6, 7, 23, 24, 29, 32, 35, 38, 40)
    private val moving = setOf(4, 5, 26, 27, 28, 29, 30, 31, 33)

    /** Mennyire illik egy extra quest az energiaszinthez (nagyobb = jobb). */
    fun fit(quest: Quest, level: EnergyLevel): Int {
        val long = quest.kind == QuestKind.TIMED && quest.goal >= 1200
        val exercise = quest.kind == QuestKind.EXERCISE || quest.kind == QuestKind.PUSHUPS
        return when (level) {
            EnergyLevel.TIRED -> (if (quest.id in calm) 30 else 0) - (if (long) 40 else 0) - (if (exercise) 30 else 0)
            EnergyLevel.NORMAL -> 0
            EnergyLevel.ENERGETIC -> (if (exercise || quest.id in moving) 30 else 0) + (if (long) 10 else 0)
        }
    }

    /** Cél igazítása: edzésnél darabszám, időzített feladatnál egész perc. */
    fun adjustGoal(quest: Quest, goal: Int, level: EnergyLevel): Int {
        if (level == EnergyLevel.NORMAL) return goal
        return when (quest.kind) {
            QuestKind.TIMED -> (Math.round(goal / 60.0 * level.factor).toInt() * 60).coerceIn(300, 3600)
            QuestKind.PUSHUPS, QuestKind.EXERCISE ->
                Math.round(goal * level.factor).toInt().coerceAtLeast(if (quest.mode == "plank") 15 else 5)
            QuestKind.CHESS, QuestKind.PUZZLES -> goal
        }
    }
}
