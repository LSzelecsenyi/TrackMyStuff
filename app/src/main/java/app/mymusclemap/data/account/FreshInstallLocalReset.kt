package app.mymusclemap.data.account

import android.content.Context
import app.mymusclemap.data.auth.EncryptedFileStrictSessionStore
import app.mymusclemap.data.local.AccountDatabaseLocation
import java.io.File
import java.util.UUID

/**
 * Local development reset for one emulator account.
 *
 * [FounderTestResetMode.FounderOnly] leaves workouts, plans, schedules, and preferences in place.
 * [FounderTestResetMode.FullReset] removes user-generated application data so the next launch
 * matches a fresh installation, while the Google session and account profile stay so the same
 * identity can sign in again. Backend rows are reset by the local-only script, not by this class.
 */
enum class FounderTestResetMode {
    FounderOnly,
    FullReset
}

internal fun founderResetAcceptsApplicationCount(
    mode: FounderTestResetMode,
    applicationCount: Int
): Boolean {
    return when (mode) {
        FounderTestResetMode.FounderOnly -> applicationCount == 1
        FounderTestResetMode.FullReset -> applicationCount == 0 || applicationCount == 1
    }
}

class FounderTestAccountReset(context: Context) {
    private val freshInstall = FreshInstallLocalReset(context)

    fun apply(mode: FounderTestResetMode, userId: String): Boolean {
        if (runCatching { UUID.fromString(userId) }.isFailure) {
            return false
        }
        return when (mode) {
            FounderTestResetMode.FounderOnly -> true
            FounderTestResetMode.FullReset -> freshInstall.reset(userId)
        }
    }
}

class FreshInstallLocalReset(context: Context) {
    private val appContext = context.applicationContext
    private val eraser = AccountLocalDataEraser(appContext)

    fun reset(userId: String): Boolean {
        val id = runCatching { UUID.fromString(userId).toString() }.getOrNull() ?: return false
        val failures = mutableListOf<File>()
        if (!eraser.erase(id)) {
            failures += File(appContext.filesDir, "account-erase-$id")
        }
        deleteContents(File(appContext.filesDir, "datastore"), failures)
        deleteContents(AccountDatabaseLocation.userDataDirectory(appContext), failures)
        appContext.filesDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("progress_photos") || file.name == "privacy_policy_notice.txt") {
                deleteRecursively(file, failures)
            }
        }
        deleteContents(File(appContext.applicationInfo.dataDir, "shared_prefs"), failures)
        deleteContents(AccountDatabaseLocation.databasesDirectory(appContext), failures)
        deleteContents(appContext.cacheDir, failures)
        appContext.noBackupFilesDir.listFiles()?.forEach { file ->
            if (file.name !in PRESERVED_IDENTITY_FILES) {
                deleteRecursively(file, failures)
            }
        }
        AccountDatabaseLocation.userDataDirectory(appContext).mkdirs()
        AccountDatabaseLocation.databasesDirectory(appContext).mkdirs()
        appContext.noBackupFilesDir.mkdirs()
        return failures.isEmpty()
    }

    private fun deleteContents(directory: File, failures: MutableList<File>) {
        if (!directory.isDirectory) {
            return
        }
        directory.listFiles()?.forEach { child -> deleteRecursively(child, failures) }
    }

    private fun deleteRecursively(file: File, failures: MutableList<File>) {
        if (!file.exists()) {
            return
        }
        if (file.isDirectory) {
            file.listFiles()?.forEach { child -> deleteRecursively(child, failures) }
        }
        if (file.exists() && !file.delete()) {
            failures += file
        }
    }

    companion object {
        val PRESERVED_IDENTITY_FILES: Set<String> = setOf(
            EncryptedFileStrictSessionStore.FILE_NAME,
            "active_account.txt",
            "verified_account.json"
        )
    }
}
