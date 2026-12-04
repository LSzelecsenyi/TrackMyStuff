package app.mymusclemap.data.repository

import android.content.Context

/** Release builds always reconcile. There is no QA marker and no force switch. */
internal object SchedulingReconciliationPolicy {
    fun arm(context: Context) = Unit

    fun allowed(): Boolean = true
}
