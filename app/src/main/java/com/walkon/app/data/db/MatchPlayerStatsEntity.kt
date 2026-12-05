package com.walkon.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "match_player_stats",
    foreignKeys = [
        ForeignKey(
            entity = TournamentMatch::class,
            parentColumns = ["id"],
            childColumns = ["match_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["match_id", "player_id"], unique = true),
        Index(value = ["player_id"])
    ]
)
data class MatchPlayerStatsEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "match_id")
    val matchId: Long,
    @ColumnInfo(name = "player_id")
    val playerId: Long,
    @ColumnInfo(name = "three_dart_average")
    val threeDartAverage: Double,
    @ColumnInfo(name = "first_9_average")
    val first9Average: Double,
    @ColumnInfo(name = "total_points_scored")
    val totalPointsScored: Int,
    @ColumnInfo(name = "total_darts_thrown")
    val totalDartsThrown: Int,
    @ColumnInfo(name = "count_100_plus")
    val count100Plus: Int,
    @ColumnInfo(name = "count_140_plus")
    val count140Plus: Int,
    @ColumnInfo(name = "count_180")
    val count180: Int,
    @ColumnInfo(name = "high_finish")
    val highFinish: Int,
    @ColumnInfo(name = "checkout_attempts")
    val checkoutAttempts: Int,
    @ColumnInfo(name = "checkouts_hit")
    val checkoutsHit: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
) {
    init {
        require(matchId > 0L) { "Match-ID muss positiv sein, war $matchId" }
        require(totalPointsScored >= 0) { "Gesamtpunktzahl darf nicht negativ sein, war $totalPointsScored" }
        require(totalDartsThrown >= 0) { "Anzahl geworfener Darts darf nicht negativ sein, war $totalDartsThrown" }
        require(threeDartAverage >= 0.0) { "3-Dart-Average darf nicht negativ sein, war $threeDartAverage" }
        require(first9Average >= 0.0) { "First-9-Average darf nicht negativ sein, war $first9Average" }
        require(checkoutsHit >= 0) { "Erfolgreiche Checkouts dürfen nicht negativ sein, war $checkoutsHit" }
        require(checkoutAttempts >= checkoutsHit) {
            "Checkout-Versuche ($checkoutAttempts) dürfen nicht kleiner sein als erfolgreiche Checkouts ($checkoutsHit)"
        }
    }
}
