package com.pcplay.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

data class GnGame(val appId: Int, val name: String, val source: String)

private const val GN_PACKAGE = "app.gamenative"
private const val GN_ACTIVITY = "app.gamenative.MainActivity"
private const val GN_ACTION = "app.gamenative.LAUNCH_GAME"

fun gnUri(g: GnGame): Uri = Uri.parse("gamenative://${g.source}/${g.appId}")

fun parseGnUri(uri: Uri): GnGame? {
    if (uri.scheme != "gamenative") return null
    val source = uri.host ?: return null
    val id = uri.lastPathSegment?.toIntOrNull() ?: return null
    return GnGame(id, "", source)
}

fun queryGnGames(ctx: Context): List<GnGame>? = try {
    val cursor = ctx.contentResolver.query(
        Uri.parse("content://app.gamenative.games/installed"),
        null, null, null, null
    )
    if (cursor == null) {
        null
    } else {
        cursor.use { c ->
            val idCol = c.getColumnIndex("app_id")
            val nameCol = c.getColumnIndex("name")
            var srcCol = c.getColumnIndex("game_source")
            if (srcCol < 0) srcCol = c.getColumnIndex("source")
            val list = ArrayList<GnGame>()
            if (idCol >= 0 && nameCol >= 0) {
                while (c.moveToNext()) {
                    val id = c.getInt(idCol)
                    val name = c.getString(nameCol) ?: "Game $id"
                    val src = if (srcCol >= 0) (c.getString(srcCol) ?: "STEAM") else "STEAM"
                    list.add(GnGame(id, name, src))
                }
            }
            list
        }
    }
} catch (e: Exception) {
    null
}

fun launchGn(ctx: Context, g: GnGame): Boolean = try {
    val intent = Intent(GN_ACTION).apply {
        setClassName(GN_PACKAGE, GN_ACTIVITY)
        putExtra("app_id", g.appId)
        putExtra("game_source", g.source)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    ctx.startActivity(intent)
    true
} catch (e: Exception) {
    false
}

fun playGame(ctx: Context, game: Game?) {
    if (game == null) return
    val gn = parseGnUri(game.exe)
    if (gn == null) {
        Toast.makeText(
            ctx,
            "Эту игру запускает GameNative: добавь её там и нажми «Из GameNative»",
            Toast.LENGTH_LONG
        ).show()
        return
    }
    if (!launchGn(ctx, gn)) {
        Toast.makeText(
            ctx,
            "Не удалось запустить: проверь, что GameNative установлен",
            Toast.LENGTH_LONG
        ).show()
    }
}