package io.github.x4cesu.sabi

import androidx.compose.ui.graphics.Color
import io.github.x4cesu.sabi.kit.AppColors

/** What makes this app itself. Colours come from design/DESIGN.md. */
object Brand {
    const val NAME = "Sabi"
    const val FILE_ENDING = "sabi"

    val light = AppColors(
        background = Color(0xFFFFFFFF), bar = Color(0xFFFFF3BF), ink = Color(0xFF23233B), soft = Color(0xFF5E5E78), line = Color(0xFFE2E2EA),
        main = Color(0xFF23233B), onMain = Color(0xFFFFFFFF), highlight = Color(0xFFFFD23F), bad = Color(0xFFB3261E),
    )
    val dark = AppColors(
        background = Color(0xFF000000), bar = Color(0xFF1B1B2B), ink = Color(0xFFF5F5FA), soft = Color(0xFFAFAFC4), line = Color(0xFF33334A),
        main = Color(0xFFFFD23F), onMain = Color(0xFF23233B), highlight = Color(0xFFFFD23F), bad = Color(0xFFFF9D94),
    )
}
