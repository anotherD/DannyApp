package com.walkon.app.domain.match

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CheckoutRouteEntry(
    val threeDarts: List<String>,
    val threeDartsAlt: List<String>? = null,
    val twoDarts: List<String>? = null
)

object CheckoutTableLoader {

    private var cachedRoutes: Map<Int, CheckoutRouteEntry>? = null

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

        for (remaining in 41..170) {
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

            map[remaining] = CheckoutRouteEntry(
                threeDarts = threeDarts,
                threeDartsAlt = threeDartsAlt,
                twoDarts = twoDarts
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
