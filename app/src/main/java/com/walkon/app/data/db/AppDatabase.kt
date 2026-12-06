package com.walkon.app.data.db

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.walkon.app.domain.model.Country
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Database(
    entities = [
        Player::class,
        Career::class,
        UserProfile::class,
        Season::class,
        TourCard::class,
        Tournament::class,
        TournamentMatch::class,
        TournamentParticipant::class,
        MatchPlayerStatsEntity::class,
        MatchThrowEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun playerDao(): PlayerDao
    abstract fun careerDao(): CareerDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun seasonDao(): SeasonDao
    abstract fun tourCardDao(): TourCardDao
    abstract fun tournamentDao(): TournamentDao
    abstract fun tournamentMatchDao(): TournamentMatchDao
    abstract fun tournamentParticipantDao(): TournamentParticipantDao
    abstract fun matchStatsDao(): MatchStatsDao

    companion object {
        private const val PREFS_NAME = "app_db_prefs"
        private const val KEY_CSV_DATA_VERSION = "csv_data_version"
        private const val CURRENT_CSV_VERSION = 1
        private const val MIN_REQUIRED_CSV_PLAYERS = 173

        @Deprecated("Use ensureInitialSync instead", level = DeprecationLevel.WARNING)
        val initialSyncCompleted = CompletableDeferred<Unit>().apply { complete(Unit) }

        private val syncMutex = Mutex()
        @Volatile
        private var isInitialSyncDone = false

        @Volatile
        private var appContext: Context? = null

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            appContext = context.applicationContext
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "walkon_database"
                )
                // TODO: Implement proper database migrations before production release to avoid data loss
                .fallbackToDestructiveMigration(true)
                .addCallback(DatabaseCallback(context.applicationContext))
                .build()
                INSTANCE = instance
                instance
            }
        }

        suspend fun ensureInitialSync(context: Context? = null) {
            if (isInitialSyncDone) return
            val targetContext = context?.applicationContext ?: appContext ?: return
            syncMutex.withLock {
                if (isInitialSyncDone) return
                performInitialSync(targetContext)
                isInitialSyncDone = true
            }
        }

        private suspend fun performInitialSync(context: Context) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastSyncedVersion = prefs.getInt(KEY_CSV_DATA_VERSION, 0)
            val playerCount = getDatabase(context).playerDao().getPlayerCount()

            if (lastSyncedVersion < CURRENT_CSV_VERSION || playerCount == 0) {
                val playersFromCsv = loadPlayersFromAssets(context, "darts_rankings.csv")
                require(playersFromCsv.size >= MIN_REQUIRED_CSV_PLAYERS) {
                    "CSV enthält nur ${playersFromCsv.size} Spieler – mindestens $MIN_REQUIRED_CSV_PLAYERS Spieler werden für Tour Cards und WM-Qualifier benötigt."
                }
                if (playersFromCsv.isNotEmpty()) {
                    getDatabase(context).playerDao().syncPlayersFromCsv(playersFromCsv)
                    prefs.edit { putInt(KEY_CSV_DATA_VERSION, CURRENT_CSV_VERSION) }
                    Log.i("CSVImport", "Spieler aus CSV erfolgreich synchronisiert (Version $CURRENT_CSV_VERSION).")
                }
            }
        }

        private fun loadPlayersFromAssets(context: Context, fileName: String): List<Player> {
            val playerList = mutableListOf<Player>()
            context.assets.open(fileName).bufferedReader().useLines { lines ->
                val iterator = lines.iterator()
                if (!iterator.hasNext()) return@useLines

                // 1. Kopfzeile auslesen und Index-Map erstellen (BOM-bereinigt, lowercase)
                val headerLine = iterator.next()
                val cleanHeader = if (headerLine.startsWith("\uFEFF")) headerLine.substring(1) else headerLine
                val columnIndexMap = cleanHeader.split(";")
                    .mapIndexed { index, columnName -> columnName.trim().lowercase() to index }
                    .toMap()

                // Hilfsfunktion, um sicher per Spaltenname auf den Wert zuzugreifen
                fun List<String>.getCol(colName: String): String? {
                    val index = columnIndexMap[colName.lowercase()] ?: return null
                    return this.getOrNull(index)?.trim()
                }

                var lineNumber = 1
                // 2. Alle Datenzeilen durchgehen
                while (iterator.hasNext()) {
                    lineNumber++
                    val line = iterator.next()
                    if (line.isBlank()) continue // Leere Zeilen am Dateiende überspringen

                    val tokens = line.split(";")

                    // Pflichtfeld: Wenn kein Name da ist, Zeile überspringen
                    val name = tokens.getCol("name")
                    if (name.isNullOrEmpty()) continue

                    // Werte dynamisch anhand der Spaltennamen auslesen (robust gegen Int/Double/Strings)
                    val countryCode = tokens.getCol("country").orEmpty()

                    if (countryCode.isEmpty()) {
                        Log.w("CSVImport", "Spieler '$name' (Zeile $lineNumber): Kein Landeskürzel in CSV angegeben.")
                    } else if (!Country.isValidCode(countryCode)) {
                        Log.w("CSVImport", "Spieler '$name' (Zeile $lineNumber): Ungültiges/unbekanntes Landeskürzel '$countryCode' in CSV gefunden!")
                    }

                    val skillStr = tokens.getCol("skill_level")
                    val skill = requireNotNull(skillStr?.toDoubleOrNull()?.toInt() ?: skillStr?.toIntOrNull()) {
                        "Ungültiger oder fehlender skill_level '$skillStr' für Spieler '$name' in Zeile $lineNumber"
                    }

                    val tourYearStr = tokens.getCol("tour_card_year")
                    val tourCardYear = requireNotNull(tourYearStr?.toDoubleOrNull()?.toInt() ?: tourYearStr?.toIntOrNull()) {
                        "Ungültiger oder fehlender tour_card_year '$tourYearStr' für Spieler '$name' in Zeile $lineNumber"
                    }

                    val prizeMoneyStr = tokens.getCol("price_money")
                    val prizeMoney = prizeMoneyStr?.toDoubleOrNull() ?: 0.0

                    playerList.add(
                        Player(
                            name = name,
                            skill = skill,
                            countryCode = countryCode,
                            prizeMoney = prizeMoney,
                            tourCardYear = tourCardYear
                        )
                    )
                }
            }
            return playerList
        }

        private class DatabaseCallback(private val context: Context) : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        ensureInitialSync(context)
                    } catch (e: Exception) {
                        Log.e("CSVImport", "Fehler beim Initial-Sync", e)
                    }
                }
            }
        }
    }
}
