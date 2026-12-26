package tv.hometimer

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDateTime
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Saved settings and today's usage, shared by the screens and the service. Main thread only. */
class Store private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("store", Context.MODE_PRIVATE)
    private var state = UsageState(
        prefs.getLong("day", 0),
        prefs.getLong("used", 0),
        if (prefs.contains("allowance")) prefs.getLong("allowance", 0) else null,
        if (prefs.contains("night")) prefs.getLong("night", 0) else null,
    )
    internal var clock: () -> LocalDateTime = LocalDateTime::now
    private var wrongTries = 0
    private var blockedUntil = 0L

    /** While the parent is sent to TV settings from the parent area, it does not ask for the PIN. */
    var settingsAllowedUntil = 0L

    /** True while a parent is changing limits, so that passing a low value does not lock the TV midway. */
    var editing = false

    val usage: UsageState
        get() {
            val rolled = state.rollTo(usageDay(clock()))
            if (rolled != state) save(rolled)
            return state
        }

    var limits: List<Int>
        get() = prefs.getString("limits", null)?.split(",")?.map { it.toInt() } ?: List(7) { 120 }
        set(value) = prefs.edit().putString("limits", value.joinToString(",")).apply()

    /** When the TV closes for the night, in minutes after the start of the day, or [NO_LIMIT]. */
    var bedtime: Int
        get() = prefs.getInt("bedtime", DEFAULT_BEDTIME)
        set(value) = prefs.edit().putInt("bedtime", value).apply()

    /** A TV that has just started can have a date in the past, whose time says nothing about bedtime. */
    private fun untilBed(): Long? = clock().let { if (usageDay(it) < usage.day) null else untilBedtime(it, bedtime) }

    val isNight: Boolean get() = untilBed() == 0L

    var protectSettings: Boolean
        get() = prefs.getBoolean("protect", true)
        set(value) = prefs.edit().putBoolean("protect", value).apply()

    /** Open TV Home whenever the TV's own home screen appears. */
    var replaceHome: Boolean
        get() = prefs.getBoolean("home", false)
        set(value) = prefs.edit().putBoolean("home", value).apply()

    var favourites: List<String>
        get() = prefs.getString("favourites", "")!!.split("|").filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("favourites", value.joinToString("|")).apply()

    fun remaining(): Long? = usage.remaining(limits, untilBed())

    fun use(ms: Long) {
        state = usage.use(ms)
    }

    fun grant(minutes: Int?) = save(usage.grant(minutes, isNight))

    fun save(newState: UsageState = state) {
        state = newState
        prefs.edit().apply {
            putLong("day", newState.day)
            putLong("used", newState.usedMs)
            if (newState.allowanceMs == null) remove("allowance") else putLong("allowance", newState.allowanceMs)
            if (newState.nightAllowanceMs == null) remove("night") else putLong("night", newState.nightAllowanceMs)
        }.apply()
    }

    val hasPin: Boolean get() = prefs.contains("pin")

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("salt", encode(salt)).putString("pin", encode(hash(pin, salt))).apply()
    }

    /** Seconds to wait before another PIN can be tried, or 0. */
    fun pinWaitSeconds(): Int =
        ((blockedUntil - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0).toInt()

    fun checkPin(pin: String): Boolean {
        val saved = prefs.getString("pin", null) ?: return false
        if (pinWaitSeconds() > 0) return false
        val salt = Base64.decode(prefs.getString("salt", ""), Base64.NO_WRAP)
        if (MessageDigest.isEqual(hash(pin, salt), Base64.decode(saved, Base64.NO_WRAP))) {
            wrongTries = 0
            return true
        }
        if (++wrongTries >= 5) {
            wrongTries = 0
            blockedUntil = SystemClock.elapsedRealtime() + 60_000
        }
        return false
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 10_000, 256)).encoded

    companion object {
        private var instance: Store? = null

        fun get(context: Context): Store =
            instance ?: Store(context.applicationContext).also { instance = it }

        /** Forgets the loaded copy, as a restart of the app does. */
        internal fun reset() { instance = null }
    }
}
