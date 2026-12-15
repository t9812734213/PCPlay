package com.pcplay.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val ENGINE_PACKAGE = "app.gamenative"
private const val RELEASE_API =
    "https://api.github.com/repos/utkarshdalal/GameNative/releases/latest"
private const val FALLBACK_APK =
    "https://github.com/utkarshdalal/GameNative/releases/download/v1.4.0/gamenative-v1.4.0.apk"

fun isEngineInstalled(ctx: Context): Boolean = try {
    ctx.packageManager.getPackageInfo(ENGINE_PACKAGE, 0)
    true
} catch (e: PackageManager.NameNotFoundException) {
    false
}

private fun findEngineApkUrl(): String? {
    try {
        val conn = URL(RELEASE_API).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "PCPlay")
        if (conn.responseCode != 200) {
            conn.disconnect()
            return null
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val assets = JSONObject(body).getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.getString("name").endsWith(".apk", ignoreCase = true)) {
                return a.getString("browser_download_url")
            }
        }
        return null
    } catch (e: Exception) {
        return null
    }
}

fun downloadEngine(ctx: Context, onProgress: (Int) -> Unit): File? {
    val url = findEngineApkUrl() ?: FALLBACK_APK
    val dir = File(ctx.cacheDir, "engine")
    dir.mkdirs()
    val out = File(dir, "gamenative.apk")
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 15000
    conn.readTimeout = 30000
    conn.setRequestProperty("User-Agent", "PCPlay")
    if (conn.responseCode != 200) {
        conn.disconnect()
        return null
    }
    val total = conn.contentLengthLong
    conn.inputStream.use { input ->
        out.outputStream().use { output ->
            val buf = ByteArray(64 * 1024)
            var done = 0L
            var last = -1
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
                done += n
                if (total > 0) {
                    val pct = (done * 100 / total).toInt()
                    if (pct != last) {
                        last = pct
                        onProgress(pct)
                    }
                }
            }
        }
    }
    conn.disconnect()
    return out
}

fun installApk(ctx: Context, apk: File): Boolean = try {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    ctx.startActivity(intent)
    true
} catch (e: Exception) {
    false
}