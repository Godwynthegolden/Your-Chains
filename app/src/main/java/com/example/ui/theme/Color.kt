package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Daylight Stone — Quiet Architectural Editorial Palette
val LimestoneCanvas = Color(0xFFF4F2EC)
val ChalkPorcelain = Color(0xFFFCFBF8)
val HonedTravertine = Color(0xFFEAE6DC)
val ArchitecturalHairline = Color(0xFFDDD9CE)

val BotanicalForest = Color(0xFF27533E)
val MistSage = Color(0xFFDCE7E0)
val DeepForestInk = Color(0xFF153425)

val StoneMossSecondary = Color(0xFF56665C)
val SoftStoneSage = Color(0xFFE5E9E3)

val WarmCharcoalInk = Color(0xFF171D1A)
val SlateTaupeInk = Color(0xFF5E645F)
val MutedLimestoneInk = Color(0xFF8C8F88)

val MutedAmberOchre = Color(0xFFB97121)
val WarmSandTint = Color(0xFFFAF0DE)
val DeepOchreInk = Color(0xFF663C0E)

val EarthTerracotta = Color(0xFFAE4334)
val PaleClayTint = Color(0xFFF9EAE6)
val DeepTerracottaInk = Color(0xFF682117)

// Obsidian Dark — Matte Smoked Basalt & Luminous Sage Palette
val ObsidianCanvas = Color(0xFF101210)
val SmokedBasalt = Color(0xFF171A17)
val BasaltWell = Color(0xFF212622)
val BasaltHairline = Color(0xFF282E29)

val LuminousSage = Color(0xFF96C5AA)
val DeepPineContainer = Color(0xFF1F3B2D)
val PaleSageInk = Color(0xFFD6ECDF)

val ObsidianBoneInk = Color(0xFFECEAE3)
val ObsidianMossInk = Color(0xFF9DA59F)

val WarmObsidianAmber = Color(0xFFE0A252)
val WarmObsidianAmberContainer = Color(0xFF362815)

val WarmObsidianTerracotta = Color(0xFFE27C6D)
val WarmObsidianTerracottaContainer = Color(0xFF3A1D19)

@Immutable
data class CadenceExtendedColors(
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val locked: Color,
    val lockedContainer: Color,
    val onLockedContainer: Color,
    val cardBorder: Color,
    val cardTopSheen: Color,
    val hairline: Color,
    val sageWashTop: Color,
    val subtleTrack: Color,
    val secondaryInk: Color,
    val tertiaryInk: Color,
    val warmStoneContainer: Color,
    val chartGradientStart: Color,
    val chartGradientEnd: Color,
    val allowanceLine: Color
)

val LightCadenceColors = CadenceExtendedColors(
    warning = MutedAmberOchre,
    warningContainer = WarmSandTint,
    onWarningContainer = DeepOchreInk,
    locked = EarthTerracotta,
    lockedContainer = PaleClayTint,
    onLockedContainer = DeepTerracottaInk,
    cardBorder = ArchitecturalHairline,
    cardTopSheen = Color(0xCCFFFFFF),
    hairline = ArchitecturalHairline,
    sageWashTop = Color(0xFFE8ECE6),
    subtleTrack = Color(0xFFE7E3D9),
    secondaryInk = SlateTaupeInk,
    tertiaryInk = MutedLimestoneInk,
    warmStoneContainer = HonedTravertine,
    chartGradientStart = Color(0x4727533E),
    chartGradientEnd = Color(0x0227533E),
    allowanceLine = Color(0xFFA88D5E)
)

val DarkCadenceColors = CadenceExtendedColors(
    warning = WarmObsidianAmber,
    warningContainer = WarmObsidianAmberContainer,
    onWarningContainer = Color(0xFFFFDFB5),
    locked = WarmObsidianTerracotta,
    lockedContainer = WarmObsidianTerracottaContainer,
    onLockedContainer = Color(0xFFFFD4CE),
    cardBorder = BasaltHairline,
    cardTopSheen = Color(0x14FFFFFF),
    hairline = BasaltHairline,
    sageWashTop = Color(0xFF17201B),
    subtleTrack = Color(0xFF282F2A),
    secondaryInk = ObsidianMossInk,
    tertiaryInk = Color(0xFF727A74),
    warmStoneContainer = BasaltWell,
    chartGradientStart = Color(0x5296C5AA),
    chartGradientEnd = Color(0x0396C5AA),
    allowanceLine = Color(0xFFC8AE7B)
)

val LocalCadenceColors = staticCompositionLocalOf { LightCadenceColors }
