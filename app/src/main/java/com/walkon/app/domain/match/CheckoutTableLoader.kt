package com.walkon.app.domain.match

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CheckoutRouteEntry(
    val threeDarts: List<String>,
    val threeDartsAlt: List<String>? = null,
    val twoDarts: List<String>? = null,
    val twoDartsAlt: List<String>? = null
)

object CheckoutTableLoader {

    private var cachedRoutes: Map<Int, CheckoutRouteEntry>? = null

    val BOGEY_SCORES = setOf(159, 162, 163, 165, 166, 168, 169)
    val BOGEY_SCORES_SMALL = setOf(99, 102, 103, 105, 106, 108, 109)

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (cachedRoutes != null) return
        val jsonString = context.assets.open("checkout_routes.json").bufferedReader().use { it.readText() }
        cachedRoutes = parseAndValidate(jsonString)
    }

    @Synchronized
    fun getRoute(remaining: Int): CheckoutRouteEntry? {
        val routesMap = cachedRoutes ?: loadRoutesForTest().also { cachedRoutes = it }
        return routesMap[remaining]
    }

    /**
     * Liefert dynamische Checkout-Vorschläge (Haupt- und Alternativweg) basierend auf den Restpunkten
     * und verbleibenden Darts der Aufnahme.
     * Wird nur für den User verwendet. Der Bot nutzt direkt [CheckoutTableLoader.getRoute].
     */
    fun getCheckoutSuggestionsPair(remaining: Int, dartsLeft: Int): Pair<List<String>, List<String>> {
        if (dartsLeft !in 1..3 || remaining !in 2..170 || remaining in BOGEY_SCORES) {
            return emptyList<String>() to emptyList()
        }
        if (remaining == 50 && dartsLeft == 1) {
            return listOf("Bull") to emptyList()
        }
        if (remaining in 2..40 && remaining % 2 == 0) {
            return listOf("D${remaining / 2}") to emptyList()
        }
        val entry = getRoute(remaining) ?: return emptyList<String>() to emptyList()
        return when (dartsLeft) {
            3 -> (if (entry.threeDarts.size <= 3) entry.threeDarts else emptyList()) to
                (entry.threeDartsAlt?.takeIf { it.size <= 3 } ?: emptyList())
            2 -> (entry.twoDarts ?: emptyList()) to (entry.twoDartsAlt ?: emptyList())
            else -> emptyList<String>() to emptyList()
        }
    }

    /**
     * Liefert dynamische Checkout-Vorschläge basierend auf den Restpunkten und verbleibenden Darts der Aufnahme.
     * Wird nur für den User verwendet. Der Bot nutzt direkt CheckoutTableLoader.getRoute
     */
    fun getCheckoutSuggestion(remaining: Int, dartsLeft: Int): List<String> {
        return getCheckoutSuggestionsPair(remaining, dartsLeft).first
    }

    private fun loadRoutesForTest(): Map<Int, CheckoutRouteEntry> {
        val inputStream = CheckoutTableLoader::class.java.classLoader?.getResourceAsStream("checkout_routes.json")
            ?: CheckoutTableLoader::class.java.classLoader?.getResourceAsStream("assets/checkout_routes.json")

        val jsonString = if (inputStream != null) {
            inputStream.bufferedReader().use { it.readText() }
        } else {
            val fileCandidates = listOf(
                File("app/src/main/assets/checkout_routes.json"),
                File("src/main/assets/checkout_routes.json"),
                File("assets/checkout_routes.json")
            )
            val file = fileCandidates.firstOrNull { it.exists() }
                ?: error("checkout_routes.json konnte weder über ClassLoader noch über Dateipfade gefunden werden.")
            file.readText()
        }

        return parseAndValidate(jsonString)
    }

    private fun parseAndValidate(jsonString: String): Map<Int, CheckoutRouteEntry> {
        val json = JSONObject(jsonString)
        val map = mutableMapOf<Int, CheckoutRouteEntry>()
        val bogeyNumbers = BOGEY_SCORES

        fun parseScore(token: String): Int {
            return when {
                token == "Bull" -> 50
                token == "25" -> 25
                token.startsWith("T") -> token.substring(1).toInt() * 3
                token.startsWith("D") -> token.substring(1).toInt() * 2
                else -> token.toInt()
            }
        }

        fun isDoubleOrBull(token: String): Boolean {
            return token == "Bull" || (token.startsWith("D") && token.substring(1).toIntOrNull() in 1..20)
        }

        val targetScores = (3..39 step 2).toList() + (41..170).toList()
        for (remaining in targetScores) {
            val key = remaining.toString()
            require(json.has(key)) { "checkout_routes.json fehlt der Key: $key" }

            val obj = json.getJSONObject(key)

            require(obj.has("threeDarts")) { "Entry $key hat kein 'threeDarts' Feld" }
            val threeDartsArray = obj.getJSONArray("threeDarts")
            val threeDarts = threeDartsArray.toStringList()
            require(threeDarts.isNotEmpty()) { "threeDarts für Rest $remaining darf nicht leer sein" }
            threeDarts.forEach { token ->
                require(isValidToken(token)) { "Ungültiges Token '$token' in threeDarts für Rest $remaining" }
            }

            val threeDartsAlt = obj.optStringList("threeDartsAlt")?.also { list ->
                list.forEach { token ->
                    require(isValidToken(token)) { "Ungültiges Token '$token' in threeDartsAlt für Rest $remaining" }
                }
            }

            val twoDarts = obj.optStringList("twoDarts")?.also { list ->
                list.forEach { token ->
                    require(isValidToken(token)) { "Ungültiges Token '$token' in twoDarts für Rest $remaining" }
                }
            }

            val twoDartsAlt = obj.optStringList("twoDartsAlt")?.also { list ->
                list.forEach { token ->
                    require(isValidToken(token)) { "Ungültiges Token '$token' in twoDartsAlt für Rest $remaining" }
                }
            }

            if (remaining in bogeyNumbers) {
                require(threeDarts.size == 1) { "Bogey-Zahl $remaining muss genau 1 Setup-Ziel in threeDarts haben" }
                require(twoDarts == null) { "twoDarts für Bogey-Zahl $remaining muss null sein" }
                require(twoDartsAlt == null) { "twoDartsAlt für Bogey-Zahl $remaining muss null sein" }
            } else {
                val sum3 = threeDarts.sumOf { parseScore(it) }
                require(sum3 == remaining) { "threeDarts Summe ($sum3) für Rest $remaining entspricht nicht $remaining" }
                require(isDoubleOrBull(threeDarts.last())) { "Letzter Dart von threeDarts für Rest $remaining muss Doppel oder Bull sein (war '${threeDarts.last()}')" }

                threeDartsAlt?.let { alt ->
                    val sumAlt = alt.sumOf { parseScore(it) }
                    require(sumAlt == remaining) { "threeDartsAlt Summe ($sumAlt) für Rest $remaining entspricht nicht $remaining" }
                    require(isDoubleOrBull(alt.last())) { "Letzter Dart von threeDartsAlt für Rest $remaining muss Doppel oder Bull sein (war '${alt.last()}')" }
                }

                twoDarts?.let { two ->
                    val sumTwo = two.sumOf { parseScore(it) }
                    require(sumTwo == remaining) { "twoDarts Summe ($sumTwo) für Rest $remaining entspricht nicht $remaining" }
                    require(isDoubleOrBull(two.last())) { "Letzter Dart von twoDarts für Rest $remaining muss Doppel oder Bull sein (war '${two.last()}')" }
                }

                twoDartsAlt?.let { twoAlt ->
                    val sumTwoAlt = twoAlt.sumOf { parseScore(it) }
                    require(sumTwoAlt == remaining) { "twoDartsAlt Summe ($sumTwoAlt) für Rest $remaining entspricht nicht $remaining" }
                    require(isDoubleOrBull(twoAlt.last())) { "Letzter Dart von twoDartsAlt für Rest $remaining muss Doppel oder Bull sein (war '${twoAlt.last()}')" }
                }
            }

            map[remaining] = CheckoutRouteEntry(
                threeDarts = threeDarts,
                threeDartsAlt = threeDartsAlt,
                twoDarts = twoDarts,
                twoDartsAlt = twoDartsAlt
            )
        }

        return map
    }

    private fun isValidToken(token: String): Boolean {
        if (token == "Bull" || token == "25") return true
        if (token.startsWith("T") || token.startsWith("D")) {
            val num = token.substring(1).toIntOrNull()
            return num != null && num in 1..20
        }
        val num = token.toIntOrNull()
        return num != null && num in 1..20
    }

    private fun JSONArray.toStringList(): List<String> {
        val list = mutableListOf<String>()
        for (i in 0 until length()) {
            list.add(getString(i))
        }
        return list
    }

    private fun JSONObject.optStringList(key: String): List<String>? {
        if (!has(key) || isNull(key)) return null
        val array = optJSONArray(key) ?: return null
        if (array.length() == 0) return null
        return array.toStringList()
    }
}
