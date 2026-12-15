package com.gamedeck.launcher

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONArray
import org.json.JSONObject

import com.gamedeck.launcher.runtime.RuntimeManager

private val Bg = Color(0xFF080B14)
private val Panel = Color(0xFF141B2B)
private val Accent = Color(0xFF55D6FF)
private val Muted = Color(0xFF91A0B8)

data class GameEntry(
    val name: String,
    val uri: String,
    val addedAt: Long = System.currentTimeMillis()
)

class MainActivity : ComponentActivity() {

    private val prefs by lazy {
        getSharedPreferences("gamedeck", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor =
            android.graphics.Color.rgb(8, 11, 20)

        window.navigationBarColor =
            android.graphics.Color.rgb(8, 11, 20)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Bg,
                    surface = Panel,
                    primary = Accent,
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                GameDeckApp(
                    loadGames = { readGames() },
                    saveGames = { saveGames(it) },
                    onLaunch = { entry ->
                        RuntimeManager.openWinlator(
                            this,
                            entry.uri
                        )
                    }
                )
            }
        }
    }

    private fun readGames(): List<GameEntry> =
        runCatching {
            val arr = JSONArray(
                prefs.getString("games", "[]")
            )

            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)

                GameEntry(
                    o.getString("name"),
                    o.getString("uri"),
                    o.optLong("addedAt")
                )
            }
        }.getOrDefault(emptyList())

    private fun saveGames(games: List<GameEntry>) {
        val arr = JSONArray()

        games.forEach {
            arr.put(
                JSONObject()
                    .put("name", it.name)
                    .put("uri", it.uri)
                    .put("addedAt", it.addedAt)
            )
        }

        prefs.edit()
            .putString("games", arr.toString())
            .apply()
    }
}

@Composable
private fun GameDeckApp(
    loadGames: () -> List<GameEntry>,
    saveGames: (List<GameEntry>) -> Unit,
    onLaunch: (GameEntry) -> Unit
) {
    var games by remember {
        mutableStateOf(loadGames())
    }

    var page by remember {
        mutableStateOf("Игры")
    }

    var selected by remember {
        mutableStateOf<GameEntry?>(null)
    }

    val context =
        androidx.compose.ui.platform.LocalContext.current

    val addExe =
        rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->

            uri?.let {
                runCatching {
                    context.contentResolver
                        .takePersistableUriPermission(
                            it,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                }

                val name =
                    it.lastPathSegment
                        ?.substringAfterLast('/')
                        ?.substringAfterLast(':')
                        ?.takeIf { n -> n.isNotBlank() }
                        ?: "Новая игра"

                val entry = GameEntry(
                    name,
                    it.toString()
                )

                games =
                    games.filterNot { g ->
                        g.uri == entry.uri
                    } + entry

                saveGames(games)
            }
        }

    Row(
        Modifier
            .fillMaxSize()
            .background(Bg)
    ) {
        Column(
            Modifier
                .width(76.dp)
                .fillMaxHeight()
                .background(Color(0xFF0D1321))
                .padding(vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Accent,
                                Color(0xFF7768FF)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.SportsEsports,
                    null,
                    tint = Bg
                )
            }

            NavIcon(
                Icons.Default.GridView,
                "Игры",
                page
            ) { page = it }

            NavIcon(
                Icons.Default.Tune,
                "Настройки",
                page
            ) { page = it }

            NavIcon(
                Icons.Default.Gamepad,
                "Управление",
                page
            ) { page = it }

            Spacer(Modifier.weight(1f))

            Text(
                "0.1",
                color = Muted,
                fontSize = 10.sp
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(22.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "GAMEDECK",
                        color = Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp
                    )

                    Text(
                        page,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    "TECNO • ANDROID",
                    color = Muted,
                    fontSize = 10.sp
                )
            }

            Spacer(Modifier.height(22.dp))

            AnimatedContent(
                page,
                label = "page"
            ) { current ->
                when (current) {
                    "Игры" -> GamesPage(
                        games,
                        selected,
                        { selected = it },
                        { addExe.launch(arrayOf("*/*")) },
                        { selected?.let(onLaunch) },
                        { entry ->
                            games = games - entry
                            saveGames(games)
                            selected = null
                        }
                    )

                    "Настройки" -> SettingsPage()

                    else -> ControlsPage()
                }
            }
        }
    }
}

@Composable
private fun NavIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    current: String,
    click: (String) -> Unit
) {
    val active = current == label

    val tint by animateColorAsState(
        if (active) Accent else Muted,
        label = "nav"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable {
            click(label)
        }
    ) {
        Icon(
            icon,
            label,
            tint = tint,
            modifier = Modifier.size(23.dp)
        )

        Spacer(Modifier.height(4.dp))

        Text(
            label,
            color = tint,
            fontSize = 9.sp
        )
    }
}

@Composable
private fun GamesPage(
    games: List<GameEntry>,
    selected: GameEntry?,
    onSelect: (GameEntry) -> Unit,
    onAdd: () -> Unit,
    onLaunch: () -> Unit,
    onRemove: (GameEntry) -> Unit
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF203A63),
                        Color(0xFF17162F),
                        Color(0xFF361C48)
                    )
                )
            )
    ) {
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .padding(22.dp)
        ) {
            Text(
                "ТВОЯ ИГРОВАЯ БИБЛИОТЕКА",
                color = Accent,
                fontSize = 10.sp,
                letterSpacing = 2.sp
            )

            Text(
                "Играй без границ",
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                "Добавляй EXE и собирай свою коллекцию",
                color = Color.LightGray,
                fontSize = 12.sp
            )
        }

        Icon(
            Icons.Default.SportsEsports,
            null,
            tint = Color.White.copy(alpha = .12f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 20.dp)
                .size(110.dp)
        )
    }

    Spacer(Modifier.height(22.dp))

    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Недавно добавленные",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )

        Button(
            onClick = onAdd,
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.Add, null)

            Spacer(Modifier.width(5.dp))

            Text("Добавить EXE")
        }
    }

    Spacer(Modifier.height(12.dp))

    if (games.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Panel),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Default.FolderOpen,
                    null,
                    tint = Accent,
                    modifier = Modifier.size(34.dp)
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    "Здесь пока пусто",
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "Добавь EXE-файл игры",
                    color = Muted,
                    fontSize = 12.sp
                )
            }
        }
    } else {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(games) { game ->
                val active =
                    selected?.uri == game.uri

                Column(
                    Modifier
                        .width(190.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (active)
                                Color(0xFF20334A)
                            else Panel
                        )
                        .border(
                            if (active) 1.dp else 0.dp,
                            Accent.copy(
                                alpha = if (active) 1f else 0f
                            ),
                            RoundedCornerShape(18.dp)
                        )
                        .clickable {
                            onSelect(game)
                        }
                        .padding(14.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF263C5C),
                                        Color(0xFF35234C)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.SportsEsports,
                            null,
                            tint = Accent,
                            modifier = Modifier.size(42.dp)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        game.name,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )

                    Text(
                        "Windows • EXE",
                        color = Muted,
                        fontSize = 10.sp
                    )

                    TextButton(
                        onClick = {
                            onRemove(game)
                        }
                    ) {
                        Text(
                            "Убрать",
                            color = Color(0xFFFF8A8A)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Button(
            onClick = onLaunch,
            enabled = selected != null,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(
                Icons.Default.PlayArrow,
                null
            )

            Spacer(Modifier.width(8.dp))

            Text("ЗАПУСТИТЬ ИГРУ")
        }

        Text(
            "Выбери карточку игры, затем нажми «Запустить».",
            color = Muted,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun SettingsPage() {
    var resolution by remember {
        mutableFloatStateOf(0.5f)
    }

    var memory by remember {
        mutableFloatStateOf(0.5f)
    }

    var fps by remember {
        mutableFloatStateOf(60f)
    }

    var renderer by remember {
        mutableStateOf("Авто (рекомендуется)")
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingCard(
            "Профиль устройства",
            "TECNO Pova 7 5G • ARM • Mali"
        ) {
            Text(
                "Профиль по умолчанию рассчитан на Mali. Это пока профиль настроек лаунчера, а не системный разгон.",
                color = Muted,
                fontSize = 12.sp
            )
        }

        SettingCard(
            "Разрешение рендеринга",
            "${(50 + resolution * 50).toInt()}%"
        ) {
            Slider(
                resolution,
                { resolution = it }
            )
        }

        SettingCard(
            "Лимит FPS",
            "${fps.toInt()} FPS"
        ) {
            Slider(
                fps,
                { fps = it },
                valueRange = 30f..120f,
                steps = 2
            )
        }

        SettingCard(
            "Память для игрового контейнера",
            "${(1 + memory * 7).toInt()} ГБ"
        ) {
            Slider(
                memory,
                { memory = it }
            )

            Text(
                "Не выделяй игре всю оперативную память: Android тоже нужна память.",
                color = Muted,
                fontSize = 11.sp
            )
        }

        SettingCard(
            "Графический режим",
            renderer
        ) {
            listOf(
                "Авто (рекомендуется)",
                "Vulkan (если поддерживается)",
                "OpenGL (если поддерживается)"
            ).forEach {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            renderer = it
                        }
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        renderer == it,
                        { renderer = it }
                    )

                    Text(
                        it,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlsPage() {
    var size by remember {
        mutableFloatStateOf(52f)
    }

    var opacity by remember {
        mutableFloatStateOf(.75f)
    }

    var mapping by remember {
        mutableStateOf("W")
    }

    var show by remember {
        mutableStateOf(true)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingCard(
            "Экранный контроллер",
            "Предпросмотр расположения кнопок"
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Показывать сенсорные кнопки",
                    Modifier.weight(1f),
                    fontSize = 13.sp
                )

                Switch(
                    show,
                    { show = it }
                )
            }

            Text(
                "Размер: ${size.toInt()} dp",
                color = Muted,
                fontSize = 12.sp
            )

            Slider(
                size,
                { size = it },
                valueRange = 36f..88f
            )

            Text(
                "Прозрачность: ${(opacity * 100).toInt()}%",
                color = Muted,
                fontSize = 12.sp
            )

            Slider(
                opacity,
                { opacity = it }
            )

            Text(
                "Назначение выбранной кнопки",
                color = Muted,
                fontSize = 12.sp
            )

            OutlinedTextField(
                mapping,
                { mapping = it.take(12) },
                label = {
                    Text("Клавиша / mouse:LEFT")
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SettingCard(
            "Предпросмотр",
            "Нажатие пальцем перемещает курсор только в этом окне"
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF080D18))
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    }
            ) {
                if (show) {
                    Row(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PreviewButton("←", size, opacity)

                        Column(
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            PreviewButton("↑", size, opacity)
                            PreviewButton("↓", size, opacity)
                        }

                        PreviewButton("→", size, opacity)
                    }

                    PreviewButton(
                        "A",
                        size,
                        opacity,
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp)
                    )
                }

                Text(
                    "GAME VIEW",
                    color = Muted,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                )
            }

            Text(
                "Физические клавиатура и мышь поддерживаются Android на уровне ввода. Передача событий в EXE заработает после подключения runtime.",
                color = Muted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun PreviewButton(
    text: String,
    size: Float,
    opacity: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .size(size.dp)
            .clip(RoundedCornerShape(50))
            .background(Accent.copy(alpha = opacity))
            .border(
                1.dp,
                Color.White.copy(alpha = .45f),
                RoundedCornerShape(50)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = Bg,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SettingCard(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Panel)
            .padding(16.dp)
    ) {
        Text(
            title,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )

        Text(
            subtitle,
            color = Muted,
            fontSize = 11.sp
        )

        Spacer(Modifier.height(12.dp))

        content()
    }
}
