package com.walkon.app.domain.match

import com.walkon.app.data.DartThrow

/**
 * Pure domain mapper to transform raw Scolia [DartThrow] events into clean [DartThrowInput] domain models.
 * Strictly avoids Android framework imports.
 */
object ScoliaDomainMapper {

    /**
     * Maps a raw Scolia [DartThrow] to a domain [DartThrowInput].
     * Sector parsing takes absolute precedence over raw coordinates.
     */
    fun mapToDartThrowInput(dartThrow: DartThrow): DartThrowInput {
        val rawSector = dartThrow.sector.trim().uppercase()

        val (sector, score, isDouble, isBullseye) = when {
            dartThrow.isBounceout || rawSector == "NONE" || rawSector == "0" || rawSector == "MISS" || rawSector.isEmpty() -> {
                ParsedSector(sector = "MISS", score = 0, isDouble = false, isBullseye = false)
            }
            rawSector == "DB" || rawSector == "BULL" -> {
                ParsedSector(sector = "Bull", score = 50, isDouble = false, isBullseye = true)
            }
            rawSector == "SB" || rawSector == "25" -> {
                ParsedSector(sector = "25", score = 25, isDouble = false, isBullseye = false)
            }
            rawSector.startsWith("T") -> {
                val number = rawSector.substring(1).toIntOrNull()
                if (number != null && number in 1..20) {
                    ParsedSector(sector = "T$number", score = number * 3, isDouble = false, isBullseye = false)
                } else {
                    error("Unbekannter Scolia-Sektor: ${dartThrow.sector}")
                }
            }
            rawSector.startsWith("D") -> {
                val number = rawSector.substring(1).toIntOrNull()
                if (number != null && number in 1..20) {
                    ParsedSector(sector = "D$number", score = number * 2, isDouble = true, isBullseye = false)
                } else {
                    error("Unbekannter Scolia-Sektor: ${dartThrow.sector}")
                }
            }
            rawSector.startsWith("S") -> {
                val number = rawSector.substring(1).toIntOrNull()
                if (number != null && number in 1..20) {
                    ParsedSector(sector = number.toString(), score = number, isDouble = false, isBullseye = false)
                } else {
                    error("Unbekannter Scolia-Sektor: ${dartThrow.sector}")
                }
            }
            else -> {
                val number = rawSector.toIntOrNull()
                if (number != null && number in 1..20) {
                    ParsedSector(sector = number.toString(), score = number, isDouble = false, isBullseye = false)
                } else {
                    error("Unbekannter Scolia-Sektor: ${dartThrow.sector}")
                }
            }
        }

        val hitX: Float?
        val hitY: Float?
        val xCoordinate = dartThrow.xCoordinate
        val yCoordinate = dartThrow.yCoordinate

        if (xCoordinate != null && yCoordinate != null && xCoordinate.isFinite() && yCoordinate.isFinite()) {
            hitX = (xCoordinate / BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM).toFloat()
            hitY = (-yCoordinate / BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM).toFloat()
        } else {
            hitX = null
            hitY = null
        }

        return DartThrowInput(
            sector = sector,
            score = score,
            isDouble = isDouble,
            isBullseye = isBullseye,
            hitX = hitX,
            hitY = hitY,
        )
    }

    private data class ParsedSector(
        val sector: String,
        val score: Int,
        val isDouble: Boolean,
        val isBullseye: Boolean,
    )
}
