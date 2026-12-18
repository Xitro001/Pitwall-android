package cz.marek.pitwall

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One line of text read from the screen. cx/cy are the centre, 0..1 of screen width/height. */
data class El(val text: String, val cx: Float, val cy: Float)

data class Boost(val name: String, val stats: Map<String, Int>, val defaultCount: Int, val gp: Boolean)
data class Driver(val name: String, val code: String, val stats: Map<String, Int>)

object Data {
    val STAT_NAMES = mapOf(
        "tm" to "Pneumatiky", "cor" to "Zatáčky", "pu" to "Power Unit", "ovt" to "Předjíždění",
        "def" to "Obrana", "spd" to "Rychlost", "start" to "Start", "pit" to "Pit stop",
        "om" to "Overtake", "q" to "Kvalifikace"
    )
    private fun b(n: String, gp: Boolean, c: Int, vararg s: Pair<String, Int>) = Boost(n, mapOf(*s), c, gp)

    /** Boosts Marek owns (values from his screenshots, 17. 12. 2026). */
    val OWN = listOf(
        b("Self-Control", false, 29, "tm" to 5, "cor" to 5, "pu" to 5),
        b("Warrior", false, 20, "ovt" to 5, "def" to 5, "spd" to 10),
        b("Ballast", false, 43, "start" to 5, "cor" to 10, "pit" to 5),
        b("Instinct", false, 16, "tm" to 5, "start" to 10, "pu" to 15),
        b("Downforce", false, 18, "def" to 10, "tm" to 15, "cor" to 5),
        b("Hex", true, 3, "ovt" to 20, "spd" to 15, "pit" to 5),
        b("Palm", false, 24, "def" to 20, "tm" to 20, "start" to 10),
        b("Pretzel", true, 4, "tm" to 25, "pu" to 15, "pit" to 10),
        b("Heartbreaker", true, 10, "ovt" to 15, "start" to 20, "spd" to 20),
        b("Livewire", true, 8, "tm" to 20, "spd" to 15, "om" to 15),
    )

    /** Event / GP boosts from a community table (not verified in game). Count 0 until Marek owns them. */
    private const val EV = "Butterfly,0,0,0,0,0,20,25,5;Cranberry,10,0,20,20,0,0,0,0;Cuppa,20,0,10,0,20,0,0,0;" +
        "Dead Fast,0,25,5,0,0,0,20,0;Djinn,15,0,0,15,0,0,20,0;Dragon,0,0,20,0,0,15,15,0;Eagle,0,15,0,0,0,20,0,15;" +
        "Eclipse,0,25,15,0,0,0,0,10;Eggception,0,0,0,15,0,0,10,25;Eternal Flame,0,15,25,0,0,10,0,0;" +
        "Firework,0,20,15,0,15,0,0,0;Frost,0,0,0,15,25,10,0,0;Gladiator,0,0,0,25,15,0,10,0;Glitz,15,0,15,0,0,0,20,0;" +
        "Herald,15,0,10,0,25,0,0,0;Hook,25,0,0,15,10,0,0,0;Iron Force,0,0,20,0,10,20,0,0;Kawaii,20,0,0,0,15,0,0,15;" +
        "Lumberjack,0,0,15,0,10,0,25,0;Merlion,25,15,0,0,0,0,0,10;Movember,25,0,0,15,0,10,0,0;Nazar,15,0,0,0,20,15,0,0;" +
        "Oud,10,0,15,0,0,0,0,25;Prince,20,0,0,10,20,0,0,0;Rainbow,0,20,0,25,5,0,0,0;Reindeer,10,0,0,20,0,0,0,20;" +
        "Rooster,0,0,20,0,20,0,10,0;Samba,0,5,0,0,0,0,25,20;Schooner,0,0,0,10,25,0,0,15;Skull,0,25,15,0,0,0,10,0;" +
        "Street Shark,0,15,10,0,25,0,0,0;Taurus,0,20,5,0,0,0,25,0;Timeless,25,10,0,0,15,0,0,0;Tsar,15,0,0,10,0,25,0,0;" +
        "Tulip,0,20,0,10,0,0,0,20;Tune-in,15,10,0,0,0,0,0,25;Unstoppable,0,15,25,0,0,0,10,0;Vice,0,10,0,25,0,0,15,0"
    private val COLS = listOf("cor", "spd", "ovt", "def", "start", "tm", "pu", "pit")
    val EVENT: List<Boost> = EV.split(";").map { r ->
        val a = r.split(",")
        val m = mutableMapOf<String, Int>()
        COLS.forEachIndexed { i, k -> val v = a[i + 1].toInt(); if (v > 0) m[k] = v }
        Boost(a[0], m, 0, true)
    }
    val ALL_BOOSTS = OWN + EVENT

    val DRIVERS = listOf(
        Driver("McLaren", "MCL", mapOf("ovt" to 27, "def" to 31, "q" to 35, "start" to 19, "tm" to 23)),
        Driver("Piastri", "PIA", mapOf("ovt" to 21, "def" to 37, "q" to 33, "start" to 29, "tm" to 25)),
        Driver("Lindblad", "LIN", mapOf("ovt" to 23, "def" to 24, "q" to 20, "start" to 21, "tm" to 22)),
        Driver("Bortoleto", "BOR", mapOf("ovt" to 29, "def" to 12, "q" to 21, "start" to 25, "tm" to 16)),
        Driver("Gasly", "GAS", mapOf("ovt" to 13, "def" to 17, "q" to 25, "start" to 9, "tm" to 21)),
        Driver("Bottas", "BOT", mapOf("ovt" to 14, "def" to 15, "q" to 18, "start" to 17, "tm" to 20)),
    )
}

val TYRE_NAME = mapOf('S' to "SOFT", 'M' to "MEDIUM", 'H' to "HARD", 'W' to "WET")

/** Race setup read from the start screen. */
data class RaceCfg(
    var laps: Int = 5,
    val ty: MutableMap<Char, IntArray> = mutableMapOf('S' to intArrayOf(2, 2), 'M' to intArrayOf(2, 3), 'H' to intArrayOf(3, 3), 'W' to intArrayOf(2, 3)),
    val times: MutableMap<Char, Double> = mutableMapOf(),
    var wet: Boolean = false,
    var ds: String = "tm",
    var cs: String = "spd",
    var mode: String = "duel", // duel | gp | ev
    var noBoost: Boolean = false,
    var onScreen: List<Driver> = emptyList(),
) {
    fun lapTimes(): Map<Char, Double> {
        val m = times['M'] ?: times['S']?.plus(0.7) ?: times['H']?.minus(0.6) ?: 40.0
        return mapOf('S' to (times['S'] ?: m - 0.7), 'M' to m, 'H' to (times['H'] ?: m + 0.6), 'W' to (times['W'] ?: m + 0.6))
    }
}

data class Stint(val c: Char, val laps: Int)
data class Plan(val stints: List<Stint>, val time: Double) {
    /** Laps after which to pit (1-based), with the compound to fit. */
    fun pits(): List<Pair<Int, Char>> {
        var end = 0
        return stints.dropLast(1).mapIndexed { i, s -> end += s.laps; end to stints[i + 1].c }
    }
}

object Strategy {
    var pitLoss = 18.0

    fun best(cfg: RaceCfg, pen: Double): Plan? {
        val t = cfg.lapTimes()
        var bestP: Plan? = null
        fun key(p: Plan) = p.stints.joinToString("") { (9 - it.laps).toString() }
        fun better(a: Plan, b: Plan?): Boolean {
            if (b == null) return true
            if (abs(a.time - b.time) > 1e-9) return a.time < b.time
            if (a.stints.size != b.stints.size) return a.stints.size < b.stints.size
            return key(a) < key(b)
        }
        fun go(p: Int, st: List<Stint>) {
            if (st.size > 5) return
            if (p == cfg.laps) {
                val time = st.sumOf { s -> s.laps * t.getValue(s.c) + pen * max(0, s.laps - cfg.ty.getValue(s.c)[0]) } + (st.size - 1) * pitLoss
                val plan = Plan(st, time)
                if (better(plan, bestP)) bestP = plan
                return
            }
            for (c in listOf('S', 'M', 'H', 'W')) {
                if (cfg.wet != (c == 'W')) continue
                val hi = cfg.ty.getValue(c)[1]
                var l = 1
                while (l <= hi && p + l <= cfg.laps) { go(p + l, st + Stint(c, l)); l++ }
            }
        }
        go(0, emptyList())
        return bestP
    }

    /** R = red, Y = yellow, B = blue per lap. */
    fun energy(plan: Plan, cfg: RaceCfg): String {
        val n = plan.stints.sumOf { it.laps }
        val e = CharArray(n) { if (it == n - 1 || it == 0) 'R' else 'Y' }
        var p = 0
        for (s in plan.stints) {
            var over = s.laps - cfg.ty.getValue(s.c)[0]
            var i = p + s.laps - 1
            while (i >= p && over > 0) { if (i > 0 && i < n - 1) { e[i] = 'B'; over-- }; i-- }
            p += s.laps
        }
        return String(e)
    }

    fun pickBoost(cfg: RaceCfg, inv: Map<String, Int>): Boost? {
        val save = cfg.mode == "duel"
        fun sc(b: Boost) = (b.stats[cfg.ds] ?: 0) + (b.stats[cfg.cs] ?: 0)
        return Data.ALL_BOOSTS.filter { (inv[it.name] ?: 0) > 0 && (!save || !it.gp) }
            .sortedWith(compareByDescending<Boost> { sc(it) }.thenByDescending { it.stats.values.sum() }).firstOrNull()
    }

    fun pickDrivers(cfg: RaceCfg): List<Driver> {
        fun sc(d: Driver) = (d.stats[cfg.ds] ?: 0) * 2 + d.stats.values.sum() / 5.0
        return Data.DRIVERS.sortedByDescending { sc(it) }.take(if (cfg.mode == "ev") 1 else 2)
    }

    /** Fastest compound that lasts [laps] laps, using the ranges from the start screen. */
    fun nextCompound(laps: Int, wet: Boolean, cfg: RaceCfg?): Char {
        if (wet) return 'W'
        val c = cfg ?: RaceCfg()
        return listOf('S', 'M', 'H').firstOrNull { c.ty.getValue(it)[1] >= laps } ?: 'H'
    }
}

object Parse {
    private val RANGES = setOf("1-1", "1-2", "2-2", "2-3", "3-3", "3-4", "4-4", "4-5", "5-5", "5-6", "6-6")

    fun joined(els: List<El>): String =
        els.sortedWith(compareBy<El> { (it.cy * 40).toInt() }.thenBy { it.cx }).joinToString(" ") { it.text }

    fun isStart(u: String) = u.contains("SELECT A TYRE") || (u.contains("TOTAL LAPS") && (u.contains("SOFT") || u.contains("MEDIUM")))

    /** Start screen text -> race setup. Same rules as the Pit wall web page. */
    fun start(txt: String, els: List<El> = emptyList()): RaceCfg? {
        val u = " " + txt.replace(Regex("\\s+"), " ").uppercase() + " "
        if (!isStart(u)) return null
        val cfg = RaceCfg()
        val tl = els.firstOrNull { it.text.uppercase().contains("TOTAL LAPS") }
        val below = tl?.let { t -> els.filter { it.cy > t.cy && it.cy - t.cy < 0.09f && abs(it.cx - t.cx) < 0.12f }.mapNotNull { Regex("^(\\d{1,2})$").find(it.text.trim())?.groupValues?.get(1)?.toInt() }.firstOrNull { it in 2..10 } }
        if (below != null) cfg.laps = below
        else Regex("TOTAL\\s*LAPS\\D{0,30}(\\d{1,2})").find(u)?.let { val n = it.groupValues[1].toInt(); if (n in 2..10) cfg.laps = n }
        for ((c, w) in TYRE_NAME) {
            val i = u.indexOf(w); if (i < 0) continue
            val seg = u.substring(i, min(u.length, i + 120)).replace(Regex("^\\S+"), "")
            Regex("\\b(\\d)\\s*[-–—]\\s*(\\d)\\b").find(seg)?.let {
                val v = it.groupValues[1] + "-" + it.groupValues[2]
                if (v in RANGES) cfg.ty[c] = intArrayOf(it.groupValues[1].toInt(), it.groupValues[2].toInt())
            }
            Regex("\\d{2}\\s*[.:,]\\s*(\\d{2})\\s*[.:,]\\s*(\\d{3})").find(seg)?.let {
                cfg.times[c] = (it.groupValues[1] + "." + it.groupValues[2]).toDouble()
            }
        }
        val k = u.indexOf("TRACK STATS")
        val st = if (k >= 0) u.substring(k) else u
        val d = listOf("TYRE MANAGEMENT" to "tm", "OVERTAKING" to "ovt", "DEFENDING" to "def", "RACE START" to "start").firstOrNull { st.contains(it.first) }?.second
        val c = listOf("SPEED" to "spd", "CORNERING" to "cor", "POWER UNIT" to "pu", "PIT STOP" to "pit").firstOrNull { st.contains(it.first) }?.second
        var ds = d; var cs = c
        if (st.contains("QUALIFYING")) { if (ds == null) ds = "q" else if (cs == null) cs = "q" }
        ds?.let { cfg.ds = it }; cs?.let { cfg.cs = it }
        cfg.onScreen = Data.DRIVERS.filter { u.contains(it.name.uppercase()) }
        val nd = cfg.onScreen.size
        val names = Regex("\\b[A-Z]\\.\\s?[A-ZÁ-Ž]{3,}").findAll(u).map { it.value }.toSet().size
        cfg.mode = if (u.contains("GRAND PRIX")) "gp" else if (names == 1 || (names == 0 && nd == 1)) "ev" else "duel"
        val lt = cfg.lapTimes()
        val w = cfg.times['W']
        cfg.wet = w != null && w < minOf(lt.getValue('S'), lt.getValue('M'), lt.getValue('H'))
        cfg.noBoost = u.contains("NO BOOST SELECTED")
        return cfg
    }

    data class Side(var name: String? = null, var tyre: Int? = null, var energy: Int? = null, var compound: Char? = null, var pitQueued: Boolean = false)
    data class RaceState(val lap: Int, val total: Int, val weather: String?, val wetPct: Int?, val sc: Boolean, val left: Side, val right: Side)

    private val PCT = Regex("(?:^|\\s)(\\d{1,3})\\s?%\\s*$")

    fun race(els: List<El>): RaceState? {
        var lap = 0; var total = 0
        for (e in els) {
            if (e.cy > 0.16f) continue
            val m = Regex("^(?:LAP\\s*)?(\\d{1,2})\\s*/\\s*(\\d{1,2})$", RegexOption.IGNORE_CASE).find(e.text.trim()) ?: continue
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
            if (b in 2..10 && a in 1..b) { lap = a; total = b }
        }
        if (total == 0) {
            Regex("LAP\\s*(\\d{1,2})\\s*/\\s*(\\d{1,2})").find(joined(els.filter { it.cy < 0.16f }).uppercase())?.let {
                val a = it.groupValues[1].toInt(); val b = it.groupValues[2].toInt()
                if (b in 2..10 && a in 1..b) { lap = a; total = b }
            }
        }
        if (total == 0) return null
        val top = els.filter { it.cy < 0.2f }
        val weather = top.map { it.text.uppercase() }.firstOrNull { Regex("SUNNY|RAIN|CLOUD|OVERCAST|DRIZZLE|STORM").containsMatchIn(it) }
        val wetPct = top.mapNotNull { PCT.find(it.text.trim())?.groupValues?.get(1)?.toInt() }.firstOrNull()
        val sc = els.any { it.text.uppercase().contains("SAFETY CAR") }
        val sides = listOf(Side(), Side())
        for ((i, side) in sides.withIndex()) {
            val mine = els.filter { (it.cx < 0.5f) == (i == 0) && it.cy > 0.55f }
            val pcts = mine.mapNotNull { e -> PCT.find(e.text.trim())?.let { e to it.groupValues[1].toInt() } }.sortedBy { it.first.cy }
            when {
                pcts.size >= 2 -> { side.energy = pcts.first().second; side.tyre = pcts.last().second }
                pcts.size == 1 -> if (pcts[0].first.cy > 0.85f) side.tyre = pcts[0].second else side.energy = pcts[0].second
            }
            side.compound = mine.filter { it.cy > 0.8f }.firstNotNullOfOrNull { Regex("^\\(?([SMHW])\\)?$").find(it.text.trim().uppercase())?.groupValues?.get(1)?.get(0) }
            side.name = mine.filter { it.cy > 0.75f }.flatMap { Regex("\\b[A-Z]{3}\\b").findAll(it.text).map { m -> m.value } }.firstOrNull { it !in setOf("LAP", "BOX", "PIT", "PTS") }
            side.pitQueued = mine.any { val t = it.text.uppercase(); t.contains("CANCEL PIT") || t.contains("PITTING") }
        }
        return RaceState(lap, total, weather, wetPct, sc, sides[0], sides[1])
    }

    /** Garage: card counters like "39/20" whose first number reached the second. */
    fun garage(els: List<El>): List<String>? {
        val u = joined(els).uppercase()
        val isGarage = u.contains("TEAM SCORE") || (u.contains("DRIVERS") && u.contains("CARS") && u.contains("BOOSTS"))
        if (!isGarage) return null
        val out = mutableListOf<String>()
        for (e in els) {
            if (e.cy < 0.15f) continue
            val m = Regex("^(\\d{1,4})\\s*/\\s*(\\d{1,4})$").find(e.text.trim()) ?: continue
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
            if (b !in listOf(4, 10, 20, 50, 100, 200, 400, 1000, 2000, 4000) || a < b) continue
            val name = els.filter { it.cy < e.cy && e.cy - it.cy < 0.07f && abs(it.cx - e.cx) < 0.16f && Regex("[A-Za-z]{3,}").containsMatchIn(it.text) && !Regex("^\\d").containsMatchIn(it.text) }
                .minByOrNull { abs(it.cx - e.cx) + (e.cy - it.cy) }?.text?.trim() ?: "?"
            out += "$name $a/$b"
        }
        return out
    }
}

/** Keeps state between screenshots and turns what is on screen into short advice. */
class Engine(var inv: Map<String, Int>) {
    var cfg: RaceCfg? = null
    var plan: Plan? = null
    private val samples = arrayOf(mutableListOf<Pair<Int, Int>>(), mutableListOf())
    private var lastRaceTotal = 0

    fun analyze(els: List<El>): List<String>? {
        val txt = Parse.joined(els)
        Parse.start(txt, els)?.let { return startAdvice(it) }
        Parse.race(els)?.let { return raceAdvice(it) }
        Parse.garage(els)?.let { g ->
            return if (g.isEmpty()) listOf("Garáž: nic nejde vylepšit.")
            else listOf("Lze vylepšit: " + g.take(4).joinToString(", "), "Jen nasazené díly a jezdce, které jezdíš.")
        }
        Regex("UPGRADE\\s*[^0-9]{0,4}([0-9][0-9 ,.]{2,9})").find(txt.uppercase())?.let {
            return listOf("Upgrade za ${it.groupValues[1].trim()} coinů.", "Jezdíš s ním? Když ne, nevylepšuj.")
        }
        return null
    }

    fun startAdvice(c: RaceCfg): List<String> {
        cfg = c
        val p = Strategy.best(c, 3.0)
        plan = p
        samples.forEach { it.clear() }
        if (p == null) return listOf("Plán nejde spočítat. Zkontroluj výdrž pneumatik.")
        val drv = c.onScreen.ifEmpty { Strategy.pickDrivers(c) }
        val b = Strategy.pickBoost(c, inv)
        val tyres = p.stints.joinToString(" → ") { TYRE_NAME.getValue(it.c) }
        val pits = p.pits().joinToString(", ") { "box po ${it.first}." }
        val en = Strategy.energy(p, c).map { when (it) { 'R' -> 'Č'; 'B' -> 'M'; else -> 'Ž' } }.joinToString("")
        val l = mutableListOf<String>()
        l += drv.joinToString("+") { it.code } + ": " + tyres + (if (b != null) " · ${b.name}" else "")
        l += (if (pits.isEmpty()) "Bez zastávky" else pits.replaceFirstChar { it.uppercase() }) + " · šipky: $en"
        if (c.noBoost) l += "NASAĎ BOOST oběma (+)!"
        if (c.wet) l += "Prší celý závod: jen WET."
        return l
    }

    fun raceAdvice(s: Parse.RaceState): List<String> {
        if (s.total != lastRaceTotal) { lastRaceTotal = s.total }
        val wetNow = s.weather?.contains("RAIN") == true || s.weather?.contains("STORM") == true || s.weather?.contains("DRIZZLE") == true
        val rem = s.total - s.lap + 1
        val last = s.lap >= s.total
        val head = "Kolo ${s.lap}/${s.total}" + (if (s.sc) " · SAFETY CAR" else "") + (if (wetNow) " · prší" else "")
        val out = mutableListOf(head)
        for ((i, side) in listOf(s.left, s.right).withIndex()) {
            val who = side.name ?: if (i == 0) "Levý" else "Pravý"
            val tyre = side.tyre
            // wear estimate from samples within the current stint
            val smp = samples[i]
            if (tyre != null) {
                if (smp.isNotEmpty() && tyre > smp.last().second + 15) smp.clear()
                if (smp.isEmpty() || smp.last().first != s.lap) smp += s.lap to tyre
            }
            var lapsLeft: Int? = null
            if (tyre != null && smp.size >= 2) {
                val (l0, t0) = smp.first()
                val rate = (t0 - tyre).toDouble() / max(1, s.lap - l0)
                if (rate > 1) lapsLeft = ((tyre - 3) / rate).roundToInt()
            }
            val next = Strategy.nextCompound(rem, wetNow, cfg)
            val nextName = TYRE_NAME.getValue(next)
            val planPit = plan?.pits()?.firstOrNull { it.first == s.lap }
            val msg = when {
                side.pitQueued -> "jede do boxů" + (if (wetNow && next != 'W') " · nasaď WET" else "")
                last -> if (tyre != null && tyre < 5) "gumy na nule, i tak dojeď · ČERVENÁ" else "nestav · ČERVENÁ do cíle"
                wetNow && side.compound != null && side.compound != 'W' -> "prší → BOX na WET"
                !wetNow && side.compound == 'W' && s.wetPct != null && s.wetPct < 30 -> "trať osychá (${s.wetPct} %) → zvaž BOX na $nextName"
                s.sc && tyre != null && tyre < 70 -> "SAFETY CAR → BOX TEĎ na $nextName"
                tyre != null && tyre < 15 -> "BOX TEĎ → $nextName"
                planPit != null && tyre != null && tyre < 45 -> "box na konci kola → ${TYRE_NAME.getValue(planPit.second)}"
                lapsLeft != null && lapsLeft < rem && (plan?.pits()?.none { it.first >= s.lap } ?: true) -> "gumy na ~$lapsLeft kol → MODRÁ, šetři"
                side.energy != null && side.energy!! < 20 -> "energie ${side.energy} % → MODRÁ"
                else -> "ŽLUTÁ" + (if (lapsLeft != null) " · gumy ~$lapsLeft kol" else "")
            }
            out += "$who: $msg"
        }
        return out
    }
}
