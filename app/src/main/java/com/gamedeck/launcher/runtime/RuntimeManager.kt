package com.gamedeck.launcher.runtime

import android.content.Context
import android.content.Intent
import android.widget.Toast

object RuntimeManager {

    private val winlatorPackages = listOf(
        "com.winlator",
        "com.winlator.mali",
        "com.winlator.cmod"
    )

    fun openWinlator(context: Context, exeUri: String) {
        val packageManager = context.packageManager

        val installedPackage = winlatorPackages.firstOrNull { packageName ->
            runCatching {
                packageManager.getPackageInfo(packageName, 0)
            }.isSuccess
        }

        if (installedPackage == null) {
            Toast.makeText(
                context,
                "Winlator не найден. Установи Winlator для запуска Windows-игр.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val launchIntent =
            packageManager.getLaunchIntentForPackage(installedPackage)

        if (launchIntent == null) {
            Toast.makeText(
                context,
                "Не удалось открыть Winlator.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        Toast.makeText(
            context,
            "Winlator найден. Выбери добавленный EXE внутри Winlator.",
            Toast.LENGTH_LONG
        ).show()

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
    }
}
