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
    @ColumnInfo(name = "sets_won")
    val setsWon: Int = 0,
    @ColumnInfo(name = "sets_lost")
    val setsLost: Int = 0,
    @ColumnInfo(name = "legs_won")
    val legsWon: Int = 0,
    @ColumnInfo(name = "legs_lost")
    val legsLost: Int = 0,
    @ColumnInfo(name = "best_leg_darts")
    val bestLegDarts: Int? = null,
    @ColumnInfo(name = "worst_leg_darts")
    val worstLegDarts: Int? = null,
    @ColumnInfo(name = "points_till_170")
    val pointsTill170: Int = 0,
    @ColumnInfo(name = "darts_till_170")
    val dartsTill170: Int = 0,
    @ColumnInfo(name = "points_till_100")
    val pointsTill100: Int = 0,
    @ColumnInfo(name = "darts_till_100")
    val dartsTill100: Int = 0,
    @ColumnInfo(name = "count_60_plus")
    val count60Plus: Int = 0,
    @ColumnInfo(name = "count_80_plus")
    val count80Plus: Int = 0,
    @ColumnInfo(name = "count_120_plus")
    val count120Plus: Int = 0,
    @ColumnInfo(name = "count_160_plus")
    val count160Plus: Int = 0,
    @ColumnInfo(name = "count_100_plus_finishes")
    val count100PlusFinishes: Int = 0,
    @ColumnInfo(name = "legs_won_against_throw")
    val legsWonAgainstThrow: Int = 0,
    @ColumnInfo(name = "points_first_9")
    val pointsFirst9: Int = 0,
    @ColumnInfo(name = "darts_first_9")
    val dartsFirst9: Int = 0,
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
        require(setsWon >= 0) { "Sets won cannot be negative, got $setsWon" }
        require(setsLost >= 0) { "Sets lost cannot be negative, got $setsLost" }
        require(legsWon >= 0) { "Legs won cannot be negative, got $legsWon" }
        require(legsLost >= 0) { "Legs lost cannot be negative, got $legsLost" }
        bestLegDarts?.let {
            require(it >= 9) { "Best leg darts must be >= 9, got $it" }
        }
        worstLegDarts?.let { worst ->
            require(worst >= 9) { "Worst leg darts must be >= 9, got $worst" }
            bestLegDarts?.let { best ->
                require(worst >= best) { "Worst leg darts ($worst) cannot be less than best leg darts ($best)" }
            }
        }
        require(pointsTill170 >= 0) { "Points till 170 cannot be negative, got $pointsTill170" }
        require(dartsTill170 >= 0) { "Darts till 170 cannot be negative, got $dartsTill170" }
        require(pointsTill100 >= 0) { "Points till 100 cannot be negative, got $pointsTill100" }
        require(dartsTill100 >= 0) { "Darts till 100 cannot be negative, got $dartsTill100" }
        require(count60Plus >= 0) { "Count 60+ cannot be negative, got $count60Plus" }
        require(count80Plus >= 0) { "Count 80+ cannot be negative, got $count80Plus" }
        require(count120Plus >= 0) { "Count 120+ cannot be negative, got $count120Plus" }
        require(count160Plus >= 0) { "Count 160+ cannot be negative, got $count160Plus" }
        require(count100Plus >= 0) { "Count 100+ cannot be negative, got $count100Plus" }
        require(count140Plus >= 0) { "Count 140+ cannot be negative, got $count140Plus" }
        require(count180 >= 0) { "Count 180 cannot be negative, got $count180" }
        require(count100PlusFinishes >= 0) { "Count 100+ finishes cannot be negative, got $count100PlusFinishes" }
        require(legsWonAgainstThrow >= 0) { "Legs won against throw cannot be negative, got $legsWonAgainstThrow" }
        require(pointsFirst9 >= 0) { "Points first 9 cannot be negative, got $pointsFirst9" }
        require(dartsFirst9 >= 0) { "Darts first 9 cannot be negative, got $dartsFirst9" }
        require(highFinish >= 0) { "High finish cannot be negative, got $highFinish" }
    }
}
