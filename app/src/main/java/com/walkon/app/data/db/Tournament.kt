package com.walkon.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.walkon.app.domain.enums.TournamentRound

@Entity(
    tableName = "tournaments",
    foreignKeys = [
        ForeignKey(
            entity = Season::class,
            parentColumns = ["id"],
            childColumns = ["season_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["season_id"])]
)
data class Tournament(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "season_id")
    val seasonId: Long,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "type")
    val type: String,
    @ColumnInfo(name = "order")
    val order: Int,
    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean = false,
    @ColumnInfo(name = "host_country")
    val hostCountry: String,
    @ColumnInfo(name = "host_city")
    val hostCity: String,
    /** Schlüssel der aktuell aktiven Runde (entspricht dem Namen eines [TournamentRound]-Eintrags); null, wenn das Turnier abgeschlossen ist. */
    @ColumnInfo(name = "current_round")
    val currentRound: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "slot_key")
    val slotKey: String = "",
    @ColumnInfo(name = "start_date_epoch_day")
    val startDateEpochDay: Long = 0L,
    @ColumnInfo(name = "end_date_epoch_day")
    val endDateEpochDay: Long = 0L
) {
    init {
        require(name.isNotBlank()) { "Tournament name must not be blank" }
        require(order >= 1) { "Tournament order must be at least 1, got $order" }
        require(hostCountry.isNotBlank()) { "Tournament hostCountry must not be blank" }
        require(hostCity.isNotBlank()) { "Tournament hostCity must not be blank" }
        require(slotKey.isNotBlank()) { "Tournament slotKey must not be blank" }
        require(endDateEpochDay >= startDateEpochDay) { "Tournament endDateEpochDay (endDateEpochDay) must be >= startDateEpochDay (startDateEpochDay)" }
    }
}
