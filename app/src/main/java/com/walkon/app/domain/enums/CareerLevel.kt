package com.walkon.app.domain.enums

enum class CareerLevel(val value: Int, val referenceAverage: Int) {
    LEVEL_1(1, 26),
    LEVEL_2(2, 28),
    LEVEL_3(3, 31),
    LEVEL_4(4, 34),
    LEVEL_5(5, 36),
    LEVEL_6(6, 39),
    LEVEL_7(7, 43),
    LEVEL_8(8, 47),
    LEVEL_9(9, 50),
    LEVEL_10(10, 55),
    LEVEL_11(11, 57),
    LEVEL_12(12, 60),
    LEVEL_13(13, 63),
    LEVEL_14(14, 66),
    LEVEL_15(15, 69),
    LEVEL_16(16, 72),
    LEVEL_17(17, 74),
    LEVEL_18(18, 77),
    LEVEL_19(19, 79),
    LEVEL_20(20, 82),
    LEVEL_21(21, 85),
    LEVEL_22(22, 87),
    LEVEL_23(23, 89),
    LEVEL_24(24, 91),
    LEVEL_25(25, 93);

    companion object {
        const val MIN_VALUE = 1
        const val MAX_VALUE = 25

        /**
         * Returns the corresponding [CareerLevel] for the given integer value.
         * Throws [IllegalArgumentException] if the value is outside the [MIN_VALUE]..[MAX_VALUE] range.
         *
         * @param value The integer career level value (1..25).
         * @return The matching [CareerLevel].
         */
        fun fromValue(value: Int): CareerLevel {
            require(value in MIN_VALUE..MAX_VALUE) { "Ungültiges CareerLevel: $value" }
            return entries.first { it.value == value }
        }
    }
}
