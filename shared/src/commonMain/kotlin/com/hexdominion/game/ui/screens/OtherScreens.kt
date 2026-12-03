package com.hexdominion.game.ui.screens

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexdominion.game.core.model.GameState
import com.hexdominion.game.core.model.Outcome
import com.hexdominion.game.data.preferences.Preferences
import com.hexdominion.game.ui.components.*
import com.hexdominion.game.ui.theme.*
import com.hexdominion.game.viewmodel.Screen

@Composable
internal fun MenuScreen(reducedMotion: Boolean, open: (Screen) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Emblem(!reducedMotion, Modifier.fillMaxWidth().weight(1f))
        Text("HEX", fontWeight = FontWeight.Black, fontSize = 62.sp, lineHeight = 66.sp, letterSpacing = 7.sp,
            textAlign = TextAlign.Center, color = Ink)
        Text("DOMINION", fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 36.sp, letterSpacing = 7.sp,
            textAlign = TextAlign.Center, color = Blue)
        Spacer(Modifier.height(6.dp))
        Text("Altıgen haritada fetih stratejisi", color = Muted, fontSize = 13.sp, letterSpacing = 0.5.sp)
        Spacer(Modifier.height(28.dp))
        CommandButton("Oyna", { open(Screen.MODES) }, Modifier.fillMaxWidth(), icon = MenuSymbol.PLAY,
            height = 60.dp, fontSize = 19.sp)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CommandButton("Nasıl oynanır?", { open(Screen.TUTORIAL) }, Modifier.weight(1f), Tone.SECONDARY,
                icon = MenuSymbol.GUIDE, height = 50.dp, fontSize = 14.sp, horizontalPadding = 8.dp)
            CommandButton("Ayarlar", { open(Screen.SETTINGS) }, Modifier.weight(1f), Tone.SECONDARY,
                icon = MenuSymbol.SETTINGS, height = 50.dp, fontSize = 14.sp, horizontalPadding = 8.dp)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun GuideScreen(back: () -> Unit) {
    Subscreen("Nasıl oynanır?", back, eyebrow = "Kurallar") {
        GuideCard(1, "Komşu bölgeyi fethet", "Mavi bölgelerin senin. Sınırındaki vurgulu bir hücreyi seç ve Fethet’e dokun. Dağlardan geçemezsin.", Blue)
        GuideCard(2, "Enerjini yönet", "Her tur enerji yenilenir. Enerji bölgesini ele geçirince hemen enerji kazanırsın. O bölge elinde kaldığı sürece her tur ek enerji üretir.", Mint)
        GuideCard(3, "Kaleyi al", "Kaleler ovalardan daha pahalıdır. Rakibe ait bir bölgeyi alırken savunma gücü de maliyete eklenir.", Gold)
        GuideCard(4, "Kuşatmayı tamamla", "Bölgelerinle bir alanın kenara uzanan bütün yollarını kapat. İçerideki uygun hücreler bedelsiz el değiştirir. Dağlar tek başına kuşatma sınırı oluşturmaz.", Mint)
        GuideCard(5, "Başkentini koru", "Rakip başkenti doğrudan fethederek kazanırsın. Başkentler kuşatma ile el değiştirmez. Tur sınırında daha çok bölge kontrol eden taraf kazanır.", Red)
        GuideCard(6, "Güçler ve ikmal", "Hızlı maçta tur başına bir özel güç kullanabilirsin. Güçlendirme hamle yerine geçer. Kesik çizgili bölgeler başkentle yeniden bağlanana kadar enerji üretmez ve daha kolay fethedilir.", Blue)
        GuideCard(7, "Özel güçler", "Yıldırım iki fetih hakkı verir. Kalkan dost bölgeyi iki tur korur. Sabotaj komşu rakip bölgenin savunmasını bir tur azaltır. Enerji patlaması hemen 4 enerji verir.", Mint)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun SettingsScreen(preferences: Preferences, update: (Preferences) -> Unit, back: () -> Unit) {
    Subscreen("Ayarlar", back) {
        SectionLabel("Ses")
        HexPanel(accent = Blue, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Setting("Ses", "Müzik ve oyun efektleri", preferences.sound) { update(preferences.copy(sound = it)) }
            Divider()
            Volume("Efekt sesi", preferences.effectsVolume, preferences.sound) { update(preferences.copy(effectsVolume = it)) }
            Volume("Müzik sesi", preferences.musicVolume, preferences.sound) { update(preferences.copy(musicVolume = it)) }
        }
        SectionLabel("Oyun")
        HexPanel(accent = Mint, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Setting("Titreşim", "Seçim ve fetih geri bildirimi", preferences.haptics) { update(preferences.copy(haptics = it)) }
            Divider()
            Setting("Animasyonu azalt", "Harita, menü ve ekran geçişlerinde hareketi azaltır", preferences.reducedMotion) {
                update(preferences.copy(reducedMotion = it))
            }
        }
    }
}

@Composable
internal fun ResultScreen(game: GameState, seconds: Long, reducedMotion: Boolean, replay: () -> Unit, menu: () -> Unit) {
    val (title, accent) = when (game.outcome) {
        Outcome.WIN -> "Zafer" to Gold
        Outcome.LOSS -> "Yenilgi" to Red
        else -> "Berabere" to Gold
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Emblem(!reducedMotion, Modifier.fillMaxWidth().height(172.dp), accent, victory = game.outcome == Outcome.WIN)
        Text(title.uppercase(), color = accent, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black,
            letterSpacing = 4.sp)
        if (game.options != null) {
            game.winner?.let { Text("Kazanan · ${it.factionName}", color = it.accent(), fontWeight = FontWeight.Bold) }
        }
        if (game.outcome == Outcome.LOSS) {
            Text("Bir sonraki maçta başkentine giden yolları erken koru.", color = Muted,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(18.dp))
        HexPanel(Modifier.fillMaxWidth(), accent = accent, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CountStat("Toplam hamle", game.stats.moves, reducedMotion)
            CountStat("Fethettiğin bölge", game.stats.captured, reducedMotion)
            CountStat("Kuşatmayla aldığın bölge", game.stats.besieged, reducedMotion)
            Stat("Oyun süresi", "${seconds / 60} dk ${seconds % 60} sn")
            game.options?.let { Stat("Seed", it.seed.toString()) }
        }
        Spacer(Modifier.height(20.dp))
        CommandButton("Yeniden oyna", replay, Modifier.fillMaxWidth(), icon = MenuSymbol.REPLAY, accent = accent)
        Spacer(Modifier.height(12.dp))
        CommandButton("Ana menü", menu, Modifier.fillMaxWidth(), Tone.SECONDARY, height = 48.dp, fontSize = 15.sp)
    }
}

@Composable
private fun Volume(title: String, value: Float, enabled: Boolean, change: (Float) -> Unit) {
    var preview by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = if (enabled) Ink else Muted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text("%${(preview * 100).toInt()}", color = if (enabled) Blue else Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Slider(value = preview, onValueChange = { preview = it }, enabled = enabled,
            onValueChangeFinished = { change(preview) }, colors = dominionSliderColors(),
            modifier = Modifier.semantics { contentDescription = title })
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Line.copy(alpha = 0.7f)))
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
        modifier = Modifier.padding(top = 6.dp, start = 2.dp))
}

@Composable
private fun Subscreen(
    title: String, back: () -> Unit, eyebrow: String? = null, content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp)) {
        ScreenHeader(title, "Ana menü", back, eyebrow = eyebrow)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun GuideCard(number: Int, title: String, detail: String, accent: Color) {
    HexPanel(Modifier.fillMaxWidth(), accent = accent) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(number.toString().padStart(2, '0'), color = accent.copy(alpha = 0.55f), fontWeight = FontWeight.Black,
                fontSize = 13.sp, letterSpacing = 1.sp)
            Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Text(detail, color = Muted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Setting(title: String, detail: String, checked: Boolean, update: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(detail, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked, update, Modifier.semantics { contentDescription = title }, colors = dominionSwitchColors())
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted)
        Text(value, fontWeight = FontWeight.Bold, color = Ink)
    }
}

@Composable
private fun CountStat(label: String, value: Int, reduced: Boolean) {
    var target by remember(value, reduced) { mutableIntStateOf(if (reduced) value else 0) }
    LaunchedEffect(value, reduced) { target = value }
    val display by animateIntAsState(target, tween(if (reduced) 0 else 620), label = "result counter")
    Stat(label, display.toString())
}
