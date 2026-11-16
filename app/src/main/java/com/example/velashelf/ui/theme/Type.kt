package com.example.velashelf.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Typography
import com.example.velashelf.R

/** Outfit (SIL Open Font License): the display face for titles, labels and the Home clock. */
val ClockFont = FontFamily(
    Font(R.font.outfit_extralight, FontWeight.ExtraLight),
    Font(R.font.outfit_light, FontWeight.Light),
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
)

// Titles and labels use Outfit; running text stays in the system face, which reads better small.
val Typography = Typography(
    displaySmall = TextStyle(fontFamily = ClockFont, fontWeight = FontWeight.SemiBold, fontSize = 46.sp, lineHeight = 54.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = ClockFont, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 38.sp),
    titleLarge = TextStyle(fontFamily = ClockFont, fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 30.sp),
    titleMedium = TextStyle(fontFamily = ClockFont, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 25.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 18.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontFamily = ClockFont, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 21.sp),
    labelMedium = TextStyle(fontFamily = ClockFont, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
)
