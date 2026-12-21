package app.odf.local

import android.app.Activity
import android.content.Intent
import app.tauri.annotation.Command
import app.tauri.annotation.InvokeArg
import app.tauri.annotation.TauriPlugin
import app.tauri.plugin.Invoke
import app.tauri.plugin.JSObject
import app.tauri.plugin.Plugin

@InvokeArg
class FolderArgs { lateinit var name: String }

@TauriPlugin
class ScannerPlugin(private val host: Activity): Plugin(host) {
    @Command
    fun storage(invoke: Invoke) {
        val result = JSObject()
        result.put("path", host.noBackupFilesDir.absolutePath)
        invoke.resolve(result)
    }

    @Command
    fun openFolder(invoke: Invoke) {
        val args = invoke.parseArgs(FolderArgs::class.java)
        host.startActivity(Intent(host, Main::class.java).putExtra("folder", args.name))
        invoke.resolve(JSObject())
    }
}
