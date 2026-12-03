package com.hexdominion.game.ui.screens

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.hexdominion.game.ui.components.Emblem
import com.hexdominion.game.ui.components.MenuIcon
import com.hexdominion.game.ui.components.MenuSymbol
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
        Spacer(Modifier.height(26.dp))
        Action("Oyna", { open(Screen.MODES) }, MenuSymbol.PLAY)
        Spacer(Modifier.height(8.dp))
        Outline("Nasıl oynanır?", { open(Screen.TUTORIAL) }, MenuSymbol.GUIDE)
        Spacer(Modifier.height(8.dp))
        Outline("Ayarlar", { open(Screen.SETTINGS) }, MenuSymbol.SETTINGS)
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
internal fun GuideScreen(back: () -> Unit) {
    Subscreen("Nasıl oynanır?", back) {
        GuideCard("Komşu bölgeyi fethet", "Mavi bölgelerin senin. Sınırındaki vurgulu bir hücreyi seç ve Fethet’e dokun. Dağlardan geçemezsin.", Blue)
        GuideCard("Enerjini yönet", "Her tur enerji yenilenir. Enerji bölgesini ele geçirince hemen enerji kazanırsın. O bölge elinde kaldığı sürece her tur ek enerji üretir.", Mint)
        GuideCard("Kaleyi al", "Kaleler ovalardan daha pahalıdır. Rakibe ait bir bölgeyi alırken savunma gücü de maliyete eklenir.", Gold)
        GuideCard("Kuşatmayı tamamla", "Bölgelerinle bir alanın kenara uzanan bütün yollarını kapat. İçerideki uygun hücreler bedelsiz el değiştirir. Dağlar tek başına kuşatma sınırı oluşturmaz.", Mint)
        GuideCard("Başkentini koru", "Rakip başkenti doğrudan fethederek kazanırsın. Başkentler kuşatma ile el değiştirmez. Tur sınırında daha çok bölge kontrol eden taraf kazanır.", Red)
        GuideCard("Güçler ve ikmal", "Hızlı maçta tur başına bir özel güç kullanabilirsin. Güçlendirme hamle yerine geçer. Kesik çizgili bölgeler başkentle yeniden bağlanana kadar enerji üretmez ve daha kolay fethedilir.", Blue)
        GuideCard("Özel güçler", "Yıldırım iki fetih hakkı verir. Kalkan dost bölgeyi iki tur korur. Sabotaj komşu rakip bölgenin savunmasını bir tur azaltır. Enerji patlaması hemen 4 enerji verir.", Mint)
    }
}

@Composable
internal fun SettingsScreen(preferences: Preferences, update: (Preferences) -> Unit, back: () -> Unit) {
    Subscreen("Ayarlar", back) {
        Setting("Ses", "Müzik ve oyun efektleri", preferences.sound) { update(preferences.copy(sound = it)) }
        Volume("Efekt sesi", preferences.effectsVolume, preferences.sound) { update(preferences.copy(effectsVolume = it)) }
        Volume("Müzik sesi", preferences.musicVolume, preferences.sound) { update(preferences.copy(musicVolume = it)) }
        Setting("Titreşim", "Seçim ve fetih geri bildirimi", preferences.haptics) { update(preferences.copy(haptics = it)) }
        Setting("Animasyonu azalt", "Harita, menü ve ekran geçişlerinde hareketi azaltır", preferences.reducedMotion) {
            update(preferences.copy(reducedMotion = it))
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
        Text(title, color = accent, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
        if (game.options != null) {
            game.winner?.let { Text("Kazanan · ${it.factionName}", color = it.accent(), fontWeight = FontWeight.Bold) }
        }
        if (game.outcome == Outcome.LOSS) {
            Text("Bir sonraki maçta başkentine giden yolları erken koru.", color = Muted,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(18.dp))
        Surface(shape = RoundedCornerShape(22.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CountStat("Toplam hamle", game.stats.moves, reducedMotion)
                CountStat("Fethettiğin bölge", game.stats.captured, reducedMotion)
                CountStat("Kuşatmayla aldığın bölge", game.stats.besieged, reducedMotion)
                Stat("Oyun süresi", "${seconds / 60} dk ${seconds % 60} sn")
                game.options?.let { Stat("Seed", it.seed.toString()) }
            }
        }
        Spacer(Modifier.height(18.dp))
        Action("Yeniden oyna", replay, MenuSymbol.REPLAY)
        Spacer(Modifier.height(8.dp))
        Outline("Ana menü", menu)
    }
}

@Composable
private fun Volume(title: String, value: Float, enabled: Boolean, change: (Float) -> Unit) {
    var preview by remember(value) { mutableFloatStateOf(value) }
    Surface(shape = RoundedCornerShape(17.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, color = Ink, fontWeight = FontWeight.Bold)
                Text("%${(preview * 100).toInt()}", color = Muted)
            }
            Slider(value = preview, onValueChange = { preview = it }, enabled = enabled,
                onValueChangeFinished = { change(preview) },
                modifier = Modifier.semantics { contentDescription = title })
        }
    }
}

@Composable
private fun Subscreen(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp)) {
        TextButton(onClick = back, contentPadding = PaddingValues(horizontal = 3.dp)) { Text("‹  Ana menü") }
        Text(title, color = Ink, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black,
            modifier = Modifier.padding(bottom = 16.dp))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable
private fun GuideCard(title: String, detail: String, accent: Color) {
    Surface(shape = RoundedCornerShape(17.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = accent, fontWeight = FontWeight.Bold)
            Text(detail, color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Setting(title: String, detail: String, checked: Boolean, update: (Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(17.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, color = Ink, fontWeight = FontWeight.Bold)
                Text(detail, color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
            Switch(checked, update, Modifier.semantics { contentDescription = title })
        }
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

@Composable
private fun Action(label: String, click: () -> Unit, icon: MenuSymbol? = null) {
    Button(click, Modifier.fillMaxWidth().height(53.dp), shape = RoundedCornerShape(15.dp)) {
        if (icon != null) {
            MenuIcon(icon, Night, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

@Composable
private fun Outline(label: String, click: () -> Unit, icon: MenuSymbol? = null) {
    OutlinedButton(click, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, Line)) {
        if (icon != null) {
            MenuIcon(icon, Blue, Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(label, color = Ink)
    }
}
