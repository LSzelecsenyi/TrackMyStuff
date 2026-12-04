package app.mymusclemap.data.repository

import android.content.Context
import app.mymusclemap.qa.QaIsolation
import java.io.File

/**
 * Debug QA sessions have no Play coverage. Reconciliation is skipped while their marker
 * exists so a missing purchase cannot be stored as an entitlement stop.
 * [forcing] runs the real reconciler once for a synthetic QA loss. Release has no force.
 */
internal object SchedulingReconciliationPolicy {
    @Volatile
    private var directory: File? = null

    @Volatile
    private var forced: Boolean = false

    fun arm(context: Context) {
        directory = context.applicationContext.noBackupFilesDir
    }

    fun allowed(): Boolean {
        if (forced) {
            return true
        }
        val root = directory ?: return true
        return !File(root, QaIsolation.MARKER).isFile
    }

    suspend fun <T> forcing(block: suspend () -> T): T {
        forced = true
        try {
            return block()
        } finally {
            forced = false
        }
    }
}
