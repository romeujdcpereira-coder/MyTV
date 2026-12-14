package com.romeu.mytv.player

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Checks GitHub Releases for a newer MyTV and installs it. */
object Updater {
    private val API = "https://api.github.com/repos/${com.romeu.mytv.BuildConfig.UPDATE_REPO}/releases/latest"
    private val TOKEN = com.romeu.mytv.BuildConfig.UPDATE_TOKEN
    /** Address of the APK in the latest release (private repos are read through the API). */
    @Volatile private var apkUrl: String? = null

    private fun Request.Builder.auth(): Request.Builder =
        if (TOKEN.isNotEmpty()) header("Authorization", "Bearer $TOKEN") else this

    fun installedCode(ctx: Context): Long = try {
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
    } catch (e: Exception) {
        0L
    }

    fun installedName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    /** Latest published build number (the N of v1.0.N), or null if GitHub can't be reached. */
    suspend fun latestCode(http: OkHttpClient): Long? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(API).header("Accept", "application/vnd.github+json").auth().build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val json = JsonParser.parseString(resp.body?.string() ?: return@withContext null) as? JsonObject
                apkUrl = json?.getAsJsonArray("assets")
                    ?.map { it.asJsonObject }
                    ?.firstOrNull { it.get("name")?.asString?.endsWith(".apk") == true }
                    ?.get("url")?.asString
                json?.get("tag_name")?.asString?.substringAfterLast('.')?.toLongOrNull()
            }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun download(ctx: Context, http: OkHttpClient, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
            val file = File(dir, "MyTV.apk")
            val url = apkUrl ?: run { latestCode(http); apkUrl } ?: throw IllegalStateException("APK introuvable")
            val req = Request.Builder().url(url).header("Accept", "application/octet-stream").auth().build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val body = resp.body ?: throw IllegalStateException("empty")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    withContext(Dispatchers.Main) { onProgress(pct) }
                                }
                            }
                        }
                    }
                }
            }
            file
        }

    fun install(ctx: Context, file: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }
}
