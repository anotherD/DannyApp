package com.walkon.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tour_cards",
    foreignKeys = [
        ForeignKey(
            entity = Season::class,
            parentColumns = ["id"],
            childColumns = ["season_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["season_id", "player_id"], unique = true),
        Index(value = ["season_id"]),
        Index(value = ["player_id"])
    ]
)
data class TourCard(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "season_id")
    val seasonId: Long,
    @ColumnInfo(name = "player_id")
    val playerId: Long,
    @ColumnInfo(name = "tour_card_year")
    val tourCardYear: Int,
    @ColumnInfo(name = "is_reset_after_card_loss")
    val isResetAfterCardLoss: Boolean = false,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
) {
    init {
        require(tourCardYear in 1..2) { "Tourcard year must be 1 or 2, got $tourCardYear" }
    }
}
