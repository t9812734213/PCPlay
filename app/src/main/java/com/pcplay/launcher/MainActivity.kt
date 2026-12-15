package com.pcplay.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        setContent { PcPlayApp() }
    }
}

data class Game(val title: String, val exe: Uri)

private val skipWords = listOf(
    "unins", "setup", "redist", "vcredist", "dxsetup",
    "crash", "helper", "dotnet", "installer", "config"
)

private fun findExe(dir: DocumentFile, depth: Int): DocumentFile? {
    var best: DocumentFile? = null
    var bestSize = -1L
    for (f in dir.listFiles()) {
        val name = f.name ?: continue
        val found: DocumentFile? = when {
            f.isDirectory -> if (depth < 2) findExe(f, depth + 1) else null
            name.endsWith(".exe", ignoreCase = true) &&
                skipWords.none { name.contains(it, ignoreCase = true) } -> f
            else -> null
        }
        if (found != null) {
            val size = found.length()
            if (size > bestSize) {
                best = found
                bestSize = size
            }
        }
    }
    return best
}

private fun scanGames(ctx: Context, tree: Uri): List<Game> = try {
    val root = DocumentFile.fromTreeUri(ctx, tree)
    val games = ArrayList<Game>()
    if (root != null) {
        for (f in root.listFiles()) {
            val name = f.name ?: continue
            if (f.isDirectory) {
                val exe = findExe(f, 0)
                if (exe != null) games.add(Game(name, exe.uri))
            } else if (name.endsWith(".exe", ignoreCase = true)) {
                games.add(Game(name.substringBeforeLast('.'), f.uri))
            }
        }
    }
    games.sortedBy { it.title.lowercase() }
} catch (e: Exception) {
    emptyList()
}

private fun hueColor(title: String): Color {
    val hue = ((title.hashCode() and 0x7fffffff) % 360).toFloat()
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.65f, 0.80f)))
}

@Composable
fun PcPlayApp() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("pcplay", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var games by remember { mutableStateOf(emptyList<Game>()) }
    var loading by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }

    fun rescan(tree: Uri) {
        scope.launch {
            loading = true
            games = withContext(Dispatchers.IO) { scanGames(ctx, tree) }
            selected = 0
            loading = false
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
            }
            prefs.edit().putString("root", uri.toString()).apply()
            rescan(uri)
        }
    }

    LaunchedEffect(Unit) {
        prefs.getString("root", null)?.let { rescan(Uri.parse(it)) }
    }

    val current = games.getOrNull(selected)
    val accent by animateColorAsState(
        targetValue = current?.let { hueColor(it.title) } ?: Color(0xFF2B6CFF),
        animationSpec = tween(700),
        label = "accent"
    )

    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.55f), Color(0xFF070A14), Color(0xFF03040A))
                    )
                )
        ) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("PCPlay", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { picker.launch(null) }) {
                        Text("Папка с играми", color = Color.White)
                    }
                }

                Box(
                    Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        loading -> Text(
                            "Ищу игры…",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 20.sp
                        )
                        games.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "Игры не найдены",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Выбери папку, внутри которой лежат папки с играми (.exe)",
                                color = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                            )
                            Button(onClick = { picker.launch(null) }) { Text("Выбрать папку") }
                        }
                        else -> LazyRow(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 32.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            itemsIndexed(games) { index, game ->
                                GameTile(game, index == selected) {
                                    selected = index
                                    scope.launch { listState.animateScrollToItem(index) }
                                }
                            }
                        }
                    }
                }

                Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 14.dp)) {
                    Crossfade(
                        targetState = current?.title ?: "Библиотека пуста",
                        animationSpec = tween(300),
                        label = "title"
                    ) { t ->
                        Text(
                            t,
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Button(
                            enabled = current != null,
                            onClick = {
                                Toast.makeText(
                                    ctx,
                                    "Ядро запуска (этап 4) ещё не подключено",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        ) { Text("▶  Играть") }
                        Text(
                            "Игр: ${games.size}",
                            color = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.padding(start = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GameTile(game: Game, selected: Boolean, onClick: () -> Unit) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.86f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 300f),
        label = "scale"
    )
    val ring by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(250),
        label = "ring"
    )
    val base = hueColor(game.title)
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .size(width = 160.dp, height = 210.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                Brush.linearGradient(listOf(base, base.copy(alpha = 0.4f), Color(0xFF0B1020)))
            )
            .border(3.dp, Color.White.copy(alpha = ring), shape)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = game.title.take(1).uppercase(),
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 64.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.Center)
        )
        Text(
            text = game.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
        )
    }
}
