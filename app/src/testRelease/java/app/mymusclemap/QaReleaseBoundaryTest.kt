package app.mymusclemap

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.repository.SchedulingReconciliationPolicy
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class QaReleaseBoundaryTest {
    @Test
    fun releaseCannotSkipReconciliationOrRedirectTrafficForAQaMarker() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        File(context.noBackupFilesDir, "qa_isolation.txt").writeText("qa")
        SchedulingReconciliationPolicy.arm(context)
        assertTrue(SchedulingReconciliationPolicy.allowed())

        val builder = OkHttpClient.Builder()
        val before = builder.interceptors().size
        assertEquals(before, QaOutboundGate.apply(builder).interceptors().size)
    }
}
