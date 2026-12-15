package com.pcplay.launcher

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.Image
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.MessageDigest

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

// ---------- Сохранение библиотеки ----------

private fun saveLibrary(prefs: SharedPreferences, games: List<Game>) {
    val arr = JSONArray()
    for (g in games) {
        arr.put(JSONObject().put("t", g.title).put("u", g.exe.toString()))
    }
    prefs.edit().putString("library", arr.toString()).apply()
}

private fun loadLibrary(prefs: SharedPreferences): List<Game> {
    val s = prefs.getString("library", null) ?: return emptyList()
    return try {
        val arr = JSONArray(s)
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Game(o.getString("t"), Uri.parse(o.getString("u")))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

// ---------- Поиск игр ----------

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

// ---------- Иконки из .exe ----------

private fun readBuf(ch: FileChannel, pos: Long, len: Int): ByteBuffer? {
    if (len <= 0 || pos < 0) return null
    val buf = ByteBuffer.allocate(len).order(ByteOrder.LITTLE_ENDIAN)
    var p = pos
    while (buf.hasRemaining()) {
        val n = ch.read(buf, p)
        if (n < 0) return null
        p += n
    }
    buf.flip()
    return buf
}

private fun peIconToIco(ch: FileChannel): ByteArray? {
    val dos = readBuf(ch, 0, 64) ?: return null
    if (dos.getShort(0).toInt() != 0x5A4D) return null
    val peOff = dos.getInt(60).toLong()
    val hdr = readBuf(ch, peOff, 24) ?: return null
    if (hdr.getInt(0) != 0x00004550) return null
    val nSections = hdr.getShort(6).toInt() and 0xFFFF
    val optSize = hdr.getShort(20).toInt() and 0xFFFF
    if (optSize < 128 || nSections == 0 || nSections > 96) return null
    val optOff = peOff + 24
    val opt = readBuf(ch, optOff, optSize) ?: return null
    val magic = opt.getShort(0).toInt() and 0xFFFF
    val ddOff = if (magic == 0x20B) 112 else 96
    val resRva = opt.getInt(ddOff + 16)
    if (resRva == 0) return null
    val secs = readBuf(ch, optOff + optSize, nSections * 40) ?: return null

    fun rvaToOff(rva: Int): Long {
        for (i in 0 until nSections) {
            val b = i * 40
            val vs = secs.getInt(b + 8)
            val va = secs.getInt(b + 12)
            val raw = secs.getInt(b + 16)
            val ptr = secs.getInt(b + 20)
            if (rva >= va && rva < va + maxOf(vs, raw)) {
                return (rva - va).toLong() + (ptr.toLong() and 0xFFFFFFFFL)
            }
        }
        return -1L
    }

    val resBase = rvaToOff(resRva)
    if (resBase < 0) return null

    fun dirEntries(off: Int): List<Pair<Int, Int>> {
        val h = readBuf(ch, resBase + off, 16) ?: return emptyList()
        val n = (h.getShort(12).toInt() and 0xFFFF) + (h.getShort(14).toInt() and 0xFFFF)
        if (n <= 0 || n > 2048) return emptyList()
        val e = readBuf(ch, resBase + off + 16, n * 8) ?: return emptyList()
        val list = ArrayList<Pair<Int, Int>>()
        for (i in 0 until n) list.add(Pair(e.getInt(i * 8), e.getInt(i * 8 + 4)))
        return list
    }

    fun dataOf(entryOffset: Int): Pair<Int, Int>? {
        if (entryOffset >= 0) return null
        val lang = dirEntries(entryOffset and 0x7FFFFFFF).firstOrNull() ?: return null
        if (lang.second < 0) return null
        val de = readBuf(ch, resBase + lang.second, 16) ?: return null
        return Pair(de.getInt(0), de.getInt(4))
    }

    val root = dirEntries(0)
    val groupDir = root.firstOrNull { it.first == 14 && it.second < 0 } ?: return null
    val iconDir = root.firstOrNull { it.first == 3 && it.second < 0 } ?: return null
    val groupEntry = dirEntries(groupDir.second and 0x7FFFFFFF).firstOrNull() ?: return null
    val (gRva, gSize) = dataOf(groupEntry.second) ?: return null
    if (gSize < 20 || gSize > 8192) return null
    val gOff = rvaToOff(gRva)
    if (gOff < 0) return null
    val g = readBuf(ch, gOff, gSize) ?: return null

    val count = g.getShort(4).toInt() and 0xFFFF
    var best = -1
    var bestScore = -1
    for (i in 0 until count) {
        val b = 6 + i * 14
        if (b + 14 > gSize) break
        var w = g.get(b).toInt() and 0xFF
        if (w == 0) w = 256
        val bits = g.getShort(b + 6).toInt() and 0xFFFF
        val score = w * 100 + bits
        if (score > bestScore) {
            bestScore = score
            best = b
        }
    }
    if (best < 0) return null

    val iconId = g.getShort(best + 12).toInt() and 0xFFFF
    val iconEntry = dirEntries(iconDir.second and 0x7FFFFFFF)
        .firstOrNull { it.first == iconId } ?: return null
    val (iRva, iSize) = dataOf(iconEntry.second) ?: return null
    if (iSize <= 0 || iSize > 2_000_000) return null
    val iOff = rvaToOff(iRva)
    if (iOff < 0) return null
    val img = readBuf(ch, iOff, iSize) ?: return null

    val entry = ByteArray(12)
    for (k in 0 until 12) entry[k] = g.get(best + k)
    ByteBuffer.wrap(entry).order(ByteOrder.LITTLE_ENDIAN).putInt(8, iSize)

    val out = ByteBuffer.allocate(22 + iSize).order(ByteOrder.LITTLE_ENDIAN)
    out.putShort(0.toShort())
    out.putShort(1.toShort())
    out.putShort(1.toShort())
    out.put(entry)
    out.putInt(22)
    out.put(img)
    return out.array()
}

private fun loadIcon(ctx: Context, exe: Uri): Bitmap? = try {
    val ico = ctx.contentResolver.openFileDescriptor(exe, "r")?.use { pfd ->
        FileInputStream(pfd.fileDescriptor).use { fis -> peIconToIco(fis.channel) }
    }
    if (ico == null) null else BitmapFactory.decodeByteArray(ico, 0, ico.size)
} catch (e: Throwable) {
    null
}

private fun iconFor(ctx: Context, exe: Uri): Bitmap? {
    val dir = File(ctx.filesDir, "icons")
    dir.mkdirs()
    val name = MessageDigest.getInstance("SHA-1")
        .digest(exe.toString().toByteArray())
        .joinToString("") { "%02x".format(it) }
    val file = File(dir, "$name.png")
    val none = File(dir, "$name.none")
    if (file.exists()) {
        BitmapFactory.decodeFile(file.absolutePath)?.let { return it }
    }
    if (none.exists()) return null
    val bmp = loadIcon(ctx, exe)
    if (bmp == null) {
        try {
            none.createNewFile()
        } catch (e: Exception) {
        }
        return null
    }
    try {
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } catch (e: Exception) {
    }
    return bmp
}

// ---------- Интерфейс ----------

private fun hueColor(title: String): Color {
    val hue = ((title.hashCode() and 0x7fffffff) % 360).toFloat()
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.65f, 0.80f)))
}

@Composable
fun PcPlayApp() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("pcplay", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var games by remember { mutableStateOf(loadLibrary(prefs)) }
    var loading by remember { mutableStateOf(false) }
    var engineBusy by remember { mutableStateOf(false) }
    var engineProgress by remember { mutableIntStateOf(0) }
    var selected by remember {
        mutableIntStateOf(prefs.getInt("selected", 0).coerceIn(0, maxOf(0, games.size - 1)))
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selected)

    fun addFolder(tree: Uri) {
        scope.launch {
            loading = true
            val found = withContext(Dispatchers.IO) { scanGames(ctx, tree) }
            val known = games.map { it.exe.toString() }.toSet()
            val merged = (games + found.filter { it.exe.toString() !in known })
                .sortedBy { it.title.lowercase() }
            val currentExe = games.getOrNull(selected)?.exe
            games = merged
            selected = if (currentExe == null) 0
            else merged.indexOfFirst { it.exe == currentExe }.coerceAtLeast(0)
            saveLibrary(prefs, merged)
            loading = false
        }
    }

    fun removeCurrent() {
        val cur = games.getOrNull(selected) ?: return
        val rest = games.filter { it.exe != cur.exe }
        games = rest
        selected = selected.coerceIn(0, maxOf(0, rest.size - 1))
        saveLibrary(prefs, rest)
    }

    fun importGn() {
        val list = queryGnGames(ctx)
        if (list == null) {
            Toast.makeText(
                ctx,
                "GameNative не найден или не отдаёт список игр",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val currentExe = games.getOrNull(selected)?.exe
        val known = games.map { it.exe.toString() }.toSet()
        val fresh = list.map { Game(it.name, gnUri(it)) }
            .filter { it.exe.toString() !in known }
        val merged = (games + fresh).sortedBy { it.title.lowercase() }
        games = merged
        selected = if (currentExe == null) 0
        else merged.indexOfFirst { it.exe == currentExe }.coerceAtLeast(0)
        saveLibrary(prefs, merged)
        Toast.makeText(ctx, "Добавлено игр: ${fresh.size}", Toast.LENGTH_SHORT).show()
    }

    fun ensureEngineThen(action: () -> Unit) {
        if (isEngineInstalled(ctx)) {
            action()
            return
        }
        scope.launch {
            engineBusy = true
            engineProgress = 0
            val apk = withContext(Dispatchers.IO) {
                try {
                    downloadEngine(ctx) { p -> engineProgress = p }
                } catch (e: Exception) {
                    null
                }
            }
            engineBusy = false
            if (apk == null) {
                Toast.makeText(
                    ctx,
                    "Не удалось скачать движок. Проверь интернет",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(
                    ctx,
                    "Подтверди установку, потом вернись и нажми «Играть»",
                    Toast.LENGTH_LONG
                ).show()
                if (!installApk(ctx, apk)) {
                    Toast.makeText(ctx, "Не удалось открыть установщик", Toast.LENGTH_LONG).show()
                }
            }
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
            addFolder(uri)
        }
    }

    LaunchedEffect(selected) {
        prefs.edit().putInt("selected", selected).apply()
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("PCPlay", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        if (loading) {
                            Text(
                                "   Ищу игры…",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 14.sp
                            )
                        }
                    }
                    Row {
                        TextButton(onClick = { ensureEngineThen { importGn() } }) {
                            Text("Из GameNative", color = Color.White)
                        }
                        TextButton(onClick = { picker.launch(null) }) {
                            Text("Добавить папку", color = Color.White)
                        }
                    }
                }

                Box(
                    Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        games.isEmpty() && loading -> Text(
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
                                "Выбери папку с играми или импортируй из GameNative",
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
                            itemsIndexed(games, key = { _, g -> g.exe.toString() }) { index, game ->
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
                            onClick = { ensureEngineThen { playGame(ctx, current) } }
                        ) { Text("▶  Играть") }
                        TextButton(
                            enabled = current != null,
                            onClick = { removeCurrent() },
                            modifier = Modifier.padding(start = 8.dp)
                        ) {
                            Text("Убрать из списка", color = Color.White.copy(alpha = 0.8f))
                        }
                        Text(
                            "Игр: ${games.size}",
                            color = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }

        if (engineBusy) {
            AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                title = { Text("Скачиваю движок GameNative") },
                text = { Text("Готово: $engineProgress%") }
            )
        }
    }
}

@Composable
private fun GameTile(game: Game, selected: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val icon by produceState<ImageBitmap?>(initialValue = null, key1 = game.exe) {
        value = withContext(Dispatchers.IO) { iconFor(ctx, game.exe)?.asImageBitmap() }
    }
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
        val bmp = icon
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                modifier = Modifier.size(96.dp).align(Alignment.Center)
            )
        } else {
            Text(
                text = game.title.take(1).uppercase(),
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 64.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.Center)
            )
        }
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