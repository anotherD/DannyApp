package com.walkon.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "match_throws",
    foreignKeys = [
        ForeignKey(
            entity = TournamentMatch::class,
            parentColumns = ["id"],
            childColumns = ["match_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["match_id"]),
        Index(value = ["player_id"])
    ]
)
data class MatchThrowEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "match_id")
    val matchId: Long,
    @ColumnInfo(name = "player_id")
    val playerId: Long,
    @ColumnInfo(name = "set_number")
    val setNumber: Int,
    @ColumnInfo(name = "leg_number")
    val legNumber: Int,
    @ColumnInfo(name = "turn_index")
    val turnIndex: Int,
    @ColumnInfo(name = "dart_index")
    val dartIndex: Int,
    @ColumnInfo(name = "sector")
    val sector: String,
    @ColumnInfo(name = "score")
    val score: Int,
    @ColumnInfo(name = "hit_x")
    val hitX: Float? = null,
    @ColumnInfo(name = "hit_y")
    val hitY: Float? = null,
    @ColumnInfo(name = "remaining_before")
    val remainingBefore: Int,
    @ColumnInfo(name = "remaining_after")
    val remainingAfter: Int,
    @ColumnInfo(name = "is_bust")
    val isBust: Boolean,
    @ColumnInfo(name = "is_checkout")
    val isCheckout: Boolean,
    @ColumnInfo(name = "is_checkout_attempt")
    val isCheckoutAttempt: Boolean,
    @ColumnInfo(name = "is_leg_starter")
    val isLegStarter: Boolean,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
) {
    init {
        require(matchId > 0L) { "Match-ID muss positiv sein, war $matchId" }
        require(setNumber >= 1) { "Satznummer muss >= 1 sein, war $setNumber" }
        require(legNumber >= 1) { "Leg-Nummer muss >= 1 sein, war $legNumber" }
        require(turnIndex >= 1) { "Aufnahme-Index muss >= 1 sein, war $turnIndex" }
        require(dartIndex in 1..3) { "Dart-Index muss zwischen 1 und 3 liegen, war $dartIndex" }
        require(sector.isNotBlank()) { "Sektor darf nicht leer sein" }
        require(score in 0..60) { "Punkte müssen zwischen 0 und 60 liegen, war $score" }
    }
}
