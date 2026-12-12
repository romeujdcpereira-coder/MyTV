package com.romeu.mytv.player

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Opens a stream in another video app (VLC, MX Player, Just Player…). */
object ExternalPlayer {
    const val ASK = "*"

    /** package name to label; "" = MyTV's own player. */
    val choices = listOf(
        "" to "MyTV (intégré)",
        "org.videolan.vlc" to "VLC",
        "com.mxtech.videoplayer.ad" to "MX Player",
        "com.brouken.player" to "Just Player",
        ASK to "Demander à chaque fois",
    )

    fun label(pkg: String) = choices.firstOrNull { it.first == pkg }?.second ?: pkg

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    /** Returns false when the chosen app isn't installed. */
    fun open(ctx: Context, pkg: String, url: String, title: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(url), "video/*")
            .putExtra("title", title)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            if (pkg == ASK) {
                ctx.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                if (!isInstalled(ctx, pkg)) return false
                ctx.startActivity(intent.setPackage(pkg))
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
