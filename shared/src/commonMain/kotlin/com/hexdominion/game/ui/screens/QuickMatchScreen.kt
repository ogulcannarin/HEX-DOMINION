package com.hexdominion.game.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hexdominion.game.core.model.Difficulty
import com.hexdominion.game.core.model.MapSize
import com.hexdominion.game.core.model.MatchOptions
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
        TextButton(onClick = back) { Text("‹  Ana menü") }
        Text("Hızlı maç", color = Ink, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Choices("Rakip sayısı", listOf("1", "2", "3"), opponents - 1) { opponents = it + 1 }
            Choices("Harita", listOf("Küçük · 37", "Orta · 61", "Büyük · 91"), sizeIndex) { sizeIndex = it }
            Choices("Zorluk", listOf("Kolay", "Normal", "Zor"), difficultyIndex) { difficultyIndex = it }
            Choices("Harita üretimi", listOf("Rastgele", "Seed"), if (manualSeed) 1 else 0) { manualSeed = it == 1 }
            if (manualSeed) {
                OutlinedTextField(value = seedText, onValueChange = { seedText = it.take(24) },
                    label = { Text("Seed") }, singleLine = true, isError = seedText.isNotBlank() && seed == null,
                    supportingText = if (seedText.isNotBlank() && seed == null) {
                        { Text("64 bit aralığında bir tam sayı gir.") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth())
            }
        }
        Button(onClick = {
            start(MatchOptions(if (manualSeed) checkNotNull(seed) else Random.nextLong(),
                opponents, MapSize.entries[sizeIndex], Difficulty.entries[difficultyIndex]))
        }, enabled = valid, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Maçı başlat", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Choices(label: String, options: List<String>, selected: Int, choose: (Int) -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(label, fontWeight = FontWeight.Bold, color = Ink)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                options.forEachIndexed { index, title ->
                    FilterChip(selected == index, { choose(index) }, { Text(title, maxLines = 1) },
                        modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
