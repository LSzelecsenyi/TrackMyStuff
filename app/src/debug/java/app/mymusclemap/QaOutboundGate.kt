package app.mymusclemap

import android.content.Context
import app.mymusclemap.data.repository.SchedulingReconciliationPolicy
import app.mymusclemap.qa.QaIsolation
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File

/**
 * Debug builds refuse every outbound OkHttp call while a QA isolation marker exists.
 * The refusal is a local response. No socket is opened and no production host is contacted.
 */
object QaOutboundGate {
    @Volatile
    private var directory: File? = null

    fun arm(context: Context) {
        val app = context.applicationContext
        directory = app.noBackupFilesDir
        SchedulingReconciliationPolicy.arm(app)
    }

    fun apply(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        return builder.addInterceptor(Interceptor { chain ->
            val root = directory
            if (root != null && File(root, QaIsolation.MARKER).isFile) {
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(503)
                    .message("QA isolation")
                    .body("""{"errorCode":"UNAVAILABLE"}""".toResponseBody(null))
                    .build()
            } else {
                chain.proceed(chain.request())
            }
        })
    }
}
