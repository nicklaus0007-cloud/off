package app.off.local

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.result.ActivityResult
import app.tauri.annotation.ActivityCallback
import app.tauri.annotation.Command
import app.tauri.annotation.InvokeArg
import app.tauri.annotation.TauriPlugin
import app.tauri.plugin.Invoke
import app.tauri.plugin.JSObject
import app.tauri.plugin.Plugin
import java.util.concurrent.Executors
import org.json.JSONObject

@InvokeArg
class RunArgs {
    lateinit var op: String
    var args: String = "{}"
}

@TauriPlugin
class ScannerPlugin(private val host: Activity) : Plugin(host) {
    // Une opération lourde ne bloque pas l'affichage des pages
    private val heavy = Executors.newSingleThreadExecutor()
    private val light = Executors.newSingleThreadExecutor()

    @Command
    fun storage(invoke: Invoke) {
        invoke.resolve(JSObject().apply { put("path", host.noBackupFilesDir.absolutePath) })
    }

    @Command
    fun run(invoke: Invoke) {
        val input = invoke.parseArgs(RunArgs::class.java)
        val args = JSONObject(input.args)
        when (input.op) {
            "progress" -> invoke.resolve(JSObject().apply { put("text", Engine.progress) })
            "theme" -> {
                host.runOnUiThread { (host as MainActivity).look(args.optString("value")) }
                invoke.resolve()
            }
            "camera" -> startActivityForResult(invoke,
                Intent(host, Camera::class.java).putExtra("mode", args.optString("mode", "document")), "cameraDone")
            "pick" -> startActivityForResult(invoke, pickIntent(args.optString("kind")), "pickDone")
            "saveTo" -> work(invoke, true) {
                val file = Engine.files(host, args)[0]
                host.runOnUiThread {
                    try {
                        startActivityForResult(invoke, Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType(Files.mime(file))
                            .putExtra(Intent.EXTRA_TITLE, file.name), "saveDone")
                    } catch (e: Exception) { fail(invoke, e) }
                }
                null
            }
            else -> work(invoke, input.op in setOf("image", "scanImage", "scanPlain", "scanLooks", "scan", "search")) {
                Engine.run(host, input.op, args)
            }
        }
    }

    private fun pickIntent(kind: String): Intent {
        val office = arrayOf("vnd.openxmlformats-officedocument.wordprocessingml.document",
            "vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "vnd.openxmlformats-officedocument.presentationml.presentation").map { "application/$it" }
        val types = when (kind) {
            "image" -> listOf("image/*")
            "pdf" -> listOf("application/pdf")
            "docx" -> office.subList(0, 1)
            "xlsx" -> office.subList(1, 2)
            "pptx" -> office.subList(2, 3)
            else -> listOf("image/*", "application/pdf") + office
        }
        return Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(if (types.size == 1) types[0] else "*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
    }

    @ActivityCallback
    fun cameraDone(invoke: Invoke, result: ActivityResult) {
        invoke.resolve(JSObject().apply {
            put("how", if (result.resultCode == Activity.RESULT_OK) result.data?.getStringExtra("how") ?: "done" else "cancel")
            put("mode", result.data?.getStringExtra("mode") ?: "document")
        })
    }

    @ActivityCallback
    fun pickDone(invoke: Invoke, result: ActivityResult) {
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null) {
            invoke.resolve(JSObject().apply { put("cancelled", true) })
            return
        }
        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri) }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }
        val args = JSONObject(invoke.parseArgs(RunArgs::class.java).args)
        work(invoke, false) { Engine.take(host, uris, args) }
    }

    @ActivityCallback
    fun saveDone(invoke: Invoke, result: ActivityResult) {
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || uri == null) {
            invoke.resolve(JSObject().apply { put("cancelled", true) })
            return
        }
        val args = JSONObject(invoke.parseArgs(RunArgs::class.java).args)
        work(invoke, false) {
            JSONObject().put("message", Exchange.copy(host.contentResolver, Engine.files(host, args)[0], uri))
        }
    }

    private fun work(invoke: Invoke, quick: Boolean, job: () -> JSONObject?) {
        (if (quick) light else heavy).execute {
            try {
                job()?.let { invoke.resolve(JSObject(it.toString())) }
            } catch (e: Throwable) { fail(invoke, e) }
        }
    }

    private fun fail(invoke: Invoke, e: Throwable) {
        Log.w("OFF", "Opération", e)
        invoke.reject(when (e) {
            is Store.Problem -> e.message
            is OutOfMemoryError -> "Mémoire insuffisante pour ce document"
            else -> "Opération impossible sur ce document"
        } ?: "Opération impossible")
    }
}
