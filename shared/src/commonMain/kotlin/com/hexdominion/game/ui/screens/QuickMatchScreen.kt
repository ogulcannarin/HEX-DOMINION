package com.hexdominion.game.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexdominion.game.core.model.Difficulty
import com.hexdominion.game.core.model.MapSize
import com.hexdominion.game.core.model.MatchOptions
import com.hexdominion.game.ui.components.*
import com.hexdominion.game.ui.theme.*
import kotlin.random.Random

@Composable
internal fun QuickMatchScreen(start: (MatchOptions) -> Unit, back: () -> Unit) {
    var opponents by rememberSaveable { mutableIntStateOf(1) }
    var sizeIndex by rememberSaveable { mutableIntStateOf(MapSize.MEDIUM.ordinal) }
    var difficultyIndex by rememberSaveable { mutableIntStateOf(Difficulty.NORMAL.ordinal) }
    var manualSeed by rememberSaveable { mutableStateOf(false) }
    var seedText by rememberSaveable { mutableStateOf("") }
    val seed = seedText.trim().toLongOrNull()
    val valid = !manualSeed || seed != null

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp)) {
        ScreenHeader("Hızlı maç", "Oyun modları", back, accent = Mint, eyebrow = "Özel kurallar")
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Choices("Rakip sayısı", listOf("1", "2", "3"), opponents - 1, Red) { opponents = it + 1 }
            Choices("Harita", listOf("Küçük", "Orta", "Büyük"), sizeIndex, Blue,
                details = listOf("37 hücre", "61 hücre", "91 hücre")) { sizeIndex = it }
            Choices("Zorluk", listOf("Kolay", "Normal", "Zor"), difficultyIndex, Gold) { difficultyIndex = it }
            Choices("Harita üretimi", listOf("Rastgele", "Seed"), if (manualSeed) 1 else 0, Mint) { manualSeed = it == 1 }
            if (manualSeed) {
                OutlinedTextField(value = seedText, onValueChange = { seedText = it.take(24) },
                    label = { Text("Seed") }, singleLine = true, isError = seedText.isNotBlank() && seed == null,
                    supportingText = if (seedText.isNotBlank() && seed == null) {
                        { Text("64 bit aralığında bir tam sayı gir.") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Mint, unfocusedBorderColor = Line,
                        focusedLabelColor = Mint, cursorColor = Mint),
                    shape = chamfer(9.dp), modifier = Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(10.dp))
        CommandButton("Maçı başlat", {
            start(MatchOptions(if (manualSeed) checkNotNull(seed) else Random.nextLong(),
                opponents, MapSize.entries[sizeIndex], Difficulty.entries[difficultyIndex]))
        }, Modifier.fillMaxWidth(), enabled = valid, icon = MenuSymbol.PLAY, height = 56.dp)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Choices(
    label: String, options: List<String>, selected: Int, accent: Color,
    details: List<String>? = null, choose: (Int) -> Unit
) {
    HexPanel(Modifier.fillMaxWidth(), accent = accent, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(label, fontWeight = FontWeight.Bold, color = Ink, fontSize = 15.sp)
        Segmented(options, selected, choose, accent = accent, details = details)
    }
}
