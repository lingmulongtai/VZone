package com.vzone.pachinko.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vzone.pachinko.R

private fun bundledPachinkoFamily(resId: Int): FontFamily = FontFamily(
    Font(resId = resId, weight = FontWeight.Normal),
    Font(resId = resId, weight = FontWeight.Medium),
    Font(resId = resId, weight = FontWeight.SemiBold),
    Font(resId = resId, weight = FontWeight.Bold),
    Font(resId = resId, weight = FontWeight.ExtraBold),
    Font(resId = resId, weight = FontWeight.Black)
)

/** Ultra-heavy Japanese pachinko poster / counter / numeric display font (SIL OFL: Dela Gothic One). */
val PachinkoDisplayFont: FontFamily = bundledPachinkoFamily(R.font.dela_gothic_one)

/** Spiky Japanese arcade / pachinko impact callout font (SIL OFL: Reggae One). */
val PachinkoImpactFont: FontFamily = bundledPachinkoFamily(R.font.reggae_one)

/** Energetic bold Japanese parlor UI font for buttons, chips, lamps & sheets (SIL OFL: RocknRoll One). */
val PachinkoUiFont: FontFamily = bundledPachinkoFamily(R.font.rocknroll_one)

/**
 * Full Material3 Typography backed exclusively by bundled Japanese pachinko display/UI fonts
 * so zero generic system Roboto text appears anywhere in VZone.
 */
val VZonePachinkoTypography: Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = 0.4.sp
    ),
    displayMedium = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.3.sp
    ),
    displaySmall = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.Black,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.2.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 21.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 19.sp
    ),
    titleSmall = TextStyle(
        fontFamily = PachinkoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PachinkoUiFont,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PachinkoUiFont,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PachinkoUiFont,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PachinkoUiFont,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PachinkoUiFont,
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp
    ),
    labelSmall = TextStyle(
        fontFamily = PachinkoUiFont,
        fontWeight = FontWeight.Bold,
        fontSize = 9.sp,
        lineHeight = 12.sp
    )
)
