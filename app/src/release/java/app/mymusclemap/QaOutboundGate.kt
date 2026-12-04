package app.mymusclemap

import android.content.Context
import okhttp3.OkHttpClient

/** Release builds do not recognize a QA marker and do not add an authentication bypass. */
object QaOutboundGate {
    fun arm(context: Context) = Unit

    fun apply(builder: OkHttpClient.Builder): OkHttpClient.Builder = builder
}
