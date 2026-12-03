package com.hexdominion.game.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.hexdominion.game.core.model.Owner
import com.hexdominion.game.core.model.Power
import com.hexdominion.game.core.model.Terrain

val Night = Color(0xFF090F20)
val Panel = Color(0xFF111B30)
val PanelRaised = Color(0xFF17243D)
val Line = Color(0xFF283852)
/** A lighter edge for lit panel borders and the background lattice. */
val EdgeLight = Color(0xFF3A5276)
val Ink = Color(0xFFF1F5FC)
val Muted = Color(0xFF9CAFCB)
val Blue = Color(0xFF69AAFF)
val Red = Color(0xFFFF7187)
val Gold = Color(0xFFF9CD79)
val Mint = Color(0xFF68E6C0)

val Power.title: String get() = when (this) {
    Power.BLITZ -> "Yıldırım"
    Power.SHIELD -> "Kalkan"
    Power.SABOTAGE -> "Sabotaj"
    Power.OVERCHARGE -> "Enerji"
}

val Power.accent: Color get() = when (this) {
    Power.BLITZ -> Blue
    Power.SHIELD -> Color(0xFF90CEFF)
    Power.SABOTAGE -> Color(0xFFC3A4FF)
    Power.OVERCHARGE -> Gold
}

val Owner.factionName: String get() = when (this) {
    Owner.PLAYER -> "Mavi"
    Owner.ENEMY_RED -> "Kırmızı"
    Owner.ENEMY_YELLOW -> "Sarı"
    Owner.ENEMY_PURPLE -> "Mor"
    Owner.NEUTRAL -> "Tarafsız"
}

fun Owner.accent() = when (this) {
    Owner.NEUTRAL -> Muted
    Owner.PLAYER -> Blue
    Owner.ENEMY_RED -> Red
    Owner.ENEMY_YELLOW -> Gold
    Owner.ENEMY_PURPLE -> Color(0xFFC3A4FF)
}

val Terrain.label: String get() = when (this) {
    Terrain.PLAIN -> "Ova"
    Terrain.FOREST -> "Orman"
    Terrain.MOUNTAIN -> "Dağ"
    Terrain.CASTLE -> "Kale"
    Terrain.CAPITAL -> "Başkent"
    Terrain.ENERGY -> "Enerji bölgesi"
}

val Owner.label: String get() = when (this) {
    Owner.NEUTRAL -> "Tarafsız"
    Owner.PLAYER -> "Senin bölgen"
    Owner.ENEMY_RED -> "Rakip bölgesi"
    Owner.ENEMY_YELLOW -> "Sarı bölge"
    Owner.ENEMY_PURPLE -> "Mor bölge"
}

@Composable
fun DominionTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue,
            onPrimary = Night,
            secondary = Mint,
            background = Night,
            onBackground = Ink,
            surface = Panel,
            onSurface = Ink,
            onSurfaceVariant = Muted,
            outline = Line,
            outlineVariant = Line,
            error = Red,
            // Material's defaults for these are purple-grey; keep every surface in the night-blue family.
            primaryContainer = PanelRaised,
            onPrimaryContainer = Ink,
            secondaryContainer = PanelRaised,
            onSecondaryContainer = Ink,
            surfaceVariant = PanelRaised,
            surfaceContainerLowest = Night,
            surfaceContainerLow = Panel,
            surfaceContainer = Panel,
            surfaceContainerHigh = PanelRaised,
            surfaceContainerHighest = Line,
            inverseSurface = Ink,
            inverseOnSurface = Night
        ),
        content = content
    )
}
