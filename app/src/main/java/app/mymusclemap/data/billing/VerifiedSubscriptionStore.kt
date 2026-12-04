package app.mymusclemap.data.billing

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.mymusclemap.domain.billing.VerifiedPaidSubscription
import app.mymusclemap.domain.billing.paidSubscriptionEntitlement
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.domain.entitlement.SubscriptionEntitlementProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

private val Context.verifiedSubscriptionStore by preferencesDataStore(name = "verified_play_subscription")

interface VerifiedSubscriptionCache : SubscriptionEntitlementProvider {
    fun snapshot(): VerifiedPaidSubscription?
    suspend fun load()
    suspend fun save(subscription: VerifiedPaidSubscription)
    suspend fun clear()
}

/**
 * Last subscription snapshot accepted from the backend. Pro ends locally when
 * [VerifiedPaidSubscription.expiresAt] passes, without waiting for a network call.
 * Fake billing never writes this store.
 */
class VerifiedSubscriptionStore(
    context: Context,
    private val onChanged: () -> Unit = {},
    userId: String? = null
) : VerifiedSubscriptionCache {
    private val dataStore = if (userId == null) {
        context.applicationContext.verifiedSubscriptionStore
    } else {
        androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
            scope = kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
            ),
            produceFile = {
                java.io.File(
                    context.applicationContext.filesDir,
                    "datastore/verified_play_subscription_$userId.preferences_pb"
                )
            }
        )
    }
    private val mutex = Mutex()
    private var memory: VerifiedPaidSubscription? = null

    /** True only after [save] in this process. [load] does not set it. */
    @Volatile
    private var acceptedThisProcess: Boolean = false

    fun acceptedVerificationThisProcess(): Boolean = acceptedThisProcess

    override fun current(): SubscriptionEntitlement = paidSubscriptionEntitlement(memory)

    override fun snapshot(): VerifiedPaidSubscription? = memory

    override suspend fun load() {
        val prefs = dataStore.data.first()
        val productId = prefs[PRODUCT] ?: return
        val loaded = VerifiedPaidSubscription(
            productId = productId,
            expiresAt = prefs[EXPIRES]?.let(Instant::ofEpochMilli),
            autoRenewing = prefs[RENEWS] == true,
            state = prefs[STATE].orEmpty(),
            entitled = prefs[ENTITLED] == true,
            coverage = decodeCoverage(prefs[COVERAGE]),
            coverageKnown = prefs[COVERAGE_KNOWN] == true
        )
        mutex.withLock { memory = loaded }
        onChanged()
    }

    override suspend fun save(subscription: VerifiedPaidSubscription) {
        mutex.withLock {
            memory = subscription
            dataStore.edit { prefs ->
                prefs[PRODUCT] = subscription.productId
                prefs[STATE] = subscription.state
                prefs[RENEWS] = subscription.autoRenewing
                prefs[ENTITLED] = subscription.entitled
                val expiresAt = subscription.expiresAt
                if (expiresAt == null) {
                    prefs.remove(EXPIRES)
                } else {
                    prefs[EXPIRES] = expiresAt.toEpochMilli()
                }
                prefs[COVERAGE_KNOWN] = subscription.coverageKnown
                if (subscription.coverage.isEmpty()) {
                    prefs.remove(COVERAGE)
                } else {
                    prefs[COVERAGE] = encodeCoverage(subscription.coverage)
                }
            }
        }
        acceptedThisProcess = true
        onChanged()
    }

    override suspend fun clear() {
        mutex.withLock {
            memory = null
            dataStore.edit { prefs -> prefs.clear() }
        }
        onChanged()
    }

    private companion object {
        val PRODUCT = stringPreferencesKey("product_id")
        val STATE = stringPreferencesKey("state")
        val EXPIRES = longPreferencesKey("expires_at")
        val RENEWS = booleanPreferencesKey("auto_renewing")
        val ENTITLED = booleanPreferencesKey("entitled")
        val COVERAGE_KNOWN = booleanPreferencesKey("coverage_known")
        val COVERAGE = stringPreferencesKey("coverage")

        fun encodeCoverage(intervals: List<app.mymusclemap.domain.schedule.VerifiedCoverageInterval>): String {
            return intervals.joinToString(",") { interval ->
                "${interval.startInclusive.toEpochMilli()}:${interval.endExclusive.toEpochMilli()}"
            }
        }

        fun decodeCoverage(raw: String?): List<app.mymusclemap.domain.schedule.VerifiedCoverageInterval> {
            if (raw.isNullOrBlank()) {
                return emptyList()
            }
            return raw.split(',').mapNotNull { part ->
                val pieces = part.split(':')
                if (pieces.size != 2) {
                    return@mapNotNull null
                }
                val start = pieces[0].toLongOrNull()?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
                val end = pieces[1].toLongOrNull()?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
                if (!end.isAfter(start)) {
                    null
                } else {
                    app.mymusclemap.domain.schedule.VerifiedCoverageInterval(start, end)
                }
            }
        }
    }
}
