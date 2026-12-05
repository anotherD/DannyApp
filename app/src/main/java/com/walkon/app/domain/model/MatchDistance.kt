package com.walkon.app.domain.model

import com.walkon.app.domain.enums.MatchFormatType

data class MatchDistance(
    val bestOf: Int,
    val format: MatchFormatType,
    val legsPerSet: Int,
    val twoClearLegsRule: Boolean = false
)
