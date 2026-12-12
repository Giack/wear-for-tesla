package dev.giack.teslawear.setup

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.widget.Toast
import dev.giack.teslawear.R
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.graph
import kotlin.concurrent.thread

/**
 * Receives Fleet secrets from `setup.sh push-watch`, which runs `adb shell content write` with the JSON on
 * stdin. The manifest guards this provider with android.permission.DUMP, which adb's shell holds and an
 * installed app cannot, so the release APK needs no run-as and no debuggable flag. The payload arrives
 * through a pipe and is never written to disk in the clear: SecretsStore encrypts it.
 *
 * The import finishes after `content write` returns, and a toast from an app in the background may not
 * show, so setup.sh polls `content query` on /status for [ImportPayload.PENDING], OK or failed:<reason>.
 */
class SecretsImportProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "w" || mode == "wt") { "write only" }
        val (read, write) = ParcelFileDescriptor.createReliablePipe()
        val context = requireNotNull(context).applicationContext
        status = ImportPayload.PENDING
        thread(name = "secrets-import") {
            val message = try {
                val json = ParcelFileDescriptor.AutoCloseInputStream(read).use(ImportPayload::read)
                context.graph.secretsStore.import(json)
                context.graph.resetProvisioning()
                status = ImportPayload.OK
                R.string.import_done
            } catch (e: Exception) {
                Diag.w("secret import failed: ${e.javaClass.simpleName}")
                status = ImportPayload.failed(e)
                R.string.import_failed
            }
            Handler(Looper.getMainLooper()).post { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
        }
        return write
    }

    /** Outcome of the last import in this process; null before any. Never includes the secrets. */
    @Volatile private var status: String? = null

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor =
        MatrixCursor(arrayOf("status")).apply { addRow(arrayOf(status ?: ImportPayload.NONE)) }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
