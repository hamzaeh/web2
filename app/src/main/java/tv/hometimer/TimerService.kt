package tv.hometimer

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.TextView

/**
 * Counts screen-on time and covers the TV when it runs out. It is an accessibility service
 * because the system starts those on boot, keeps them running, and lets them draw over any app.
 */
class TimerService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var windows: WindowManager
    private lateinit var themed: Context
    private lateinit var focusRequest: AudioFocusRequest

    internal var block: BlockView? = null
        private set
    private var warning: TextView? = null

    private var lastTick = 0L
    private var lastSave = 0L
    private var lastRemaining: Long? = null
    private var dreaming = false
    private var settingsUnlocked = false

    private val ticker = object : Runnable {
        override fun run() {
            if (tick()) handler.postDelayed(this, 1000)
        }
    }
    private val hideWarning = Runnable { removeWarning() }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_DREAMING_STARTED -> dreaming = true
                else -> dreaming = false
            }
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                settingsUnlocked = false
                block?.showPad()
            }
            restartTicker()
        }
    }

    override fun onServiceConnected() {
        store = Store.get(this)
        windows = getSystemService(WindowManager::class.java)
        themed = ContextThemeWrapper(this, R.style.AppTheme)
        focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setOnAudioFocusChangeListener { }.build()
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_DREAMING_STARTED)
            addAction(Intent.ACTION_DREAMING_STOPPED)
        })
        running = this
        restartTicker()
        // At boot the TV's own home screen can already be up, with no further event to react to.
        if (store.replaceHome && SystemClock.elapsedRealtime() < 3 * MINUTE_MS) openHome()
    }

    override fun onDestroy() {
        if (running === this) {
            running = null
            handler.removeCallbacksAndMessages(null)
            unregisterReceiver(screenReceiver)
            store.save()
            removeBlock()
            removeWarning()
        }
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    /** Applies a changed limit at once instead of at the next tick. */
    fun refresh() = restartTicker()

    private fun restartTicker() {
        handler.removeCallbacks(ticker)
        lastTick = SystemClock.uptimeMillis()
        ticker.run()
    }

    /** Returns false when nobody is watching, which stops the ticker until the screen comes back. */
    private fun tick(): Boolean {
        val now = SystemClock.uptimeMillis()
        val elapsed = now - lastTick
        lastTick = now
        if (dreaming || !getSystemService(PowerManager::class.java).isInteractive) {
            store.save()
            return false
        }
        if (!store.hasPin) return true // not set up yet, so there would be no way to unlock

        block?.selection?.restore()
        val locked = block?.forSettings == false
        if (!locked) store.use(elapsed)
        if (now - lastSave > 15_000) {
            store.save()
            lastSave = now
        }
        val left = store.remaining()
        when {
            left == 0L -> if (!locked && !store.editing) lock()
            locked -> unlock() // a new day began
        }
        warn(left)
        lastRemaining = left
        return true
    }

    private fun lock() {
        store.save()
        removeBlock()
        // Leave the app and stop its sound; a cover alone would let a video play on behind it.
        performGlobalAction(GLOBAL_ACTION_HOME)
        val audio = getSystemService(AudioManager::class.java)
        audio.requestAudioFocus(focusRequest)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        showBlock(BlockView(themed, false, store, onSideButton = ::turnOff) { minutes ->
            store.grant(minutes)
            unlock()
        })
    }

    private fun unlock() {
        getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focusRequest)
        removeBlock()
    }

    private fun turnOff() {
        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        else performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
    }

    // Guard in front of TV settings, where this service could be switched off.

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !::store.isInitialized) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in settingsPackages()) {
            val allowed = settingsUnlocked || SystemClock.elapsedRealtime() < store.settingsAllowedUntil
            if (store.hasPin && store.protectSettings && !allowed && block == null) guardSettings()
        } else if (isApp(pkg, event.className?.toString())) {
            settingsUnlocked = false
            store.settingsAllowedUntil = 0
            if (block?.forSettings == true) removeBlock()
            if (store.replaceHome && isStockHome(pkg, event.className?.toString())) openHome()
        }
    }

    // Google TV gives its own home screen a priority that no installed app can beat, so choosing
    // another one in settings has no effect. Opening ours on top works on every TV.

    private fun isStockHome(pkg: String, className: String?): Boolean {
        val home = homeActivity() ?: return false
        return home.packageName == pkg && pkg != packageName && home.className == className
    }

    private fun openHome() = startActivity(
        Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))

    private fun homeActivity() =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).resolveActivity(packageManager)

    private fun guardSettings() {
        showBlock(BlockView(themed, true, store, onSideButton = {
            performGlobalAction(GLOBAL_ACTION_HOME)
            // Keep the cover until Home has replaced settings underneath.
            handler.postDelayed({ if (block?.forSettings == true) removeBlock() }, 700)
        }) {
            settingsUnlocked = true
            removeBlock()
        })
    }

    private fun settingsPackages(): Set<String> = SETTINGS_PACKAGES +
        listOfNotNull(Intent(Settings.ACTION_SETTINGS).resolveActivity(packageManager)?.packageName)

    /** True for a real app or home screen, false for keyboards, system pop-ups and our own overlays. */
    private fun isApp(pkg: String, className: String?): Boolean {
        if (pkg == packageName) return className == HomeActivity::class.java.name
        val keyboards = getSystemService(InputMethodManager::class.java).inputMethodList
        if (keyboards.any { it.packageName == pkg }) return false
        return pkg == homeActivity()?.packageName ||
            packageManager.getLeanbackLaunchIntentForPackage(pkg) != null ||
            packageManager.getLaunchIntentForPackage(pkg) != null
    }

    // Windows

    private fun showBlock(view: BlockView) {
        removeWarning()
        block = view
        windows.addView(view, LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ))
        view.showPad()
    }

    private fun removeBlock() {
        block?.let { windows.removeView(it) }
        block = null
    }

    /** A short notice at 10 and 5 minutes, then a countdown through the last minute. */
    private fun warn(left: Long?) {
        if (left == null || left == 0L || block != null) return removeWarning()
        val before = lastRemaining
        val crossed = before != null && WARN_AT.any { left <= it && before > it }
        if (left > MINUTE_MS && !crossed) {
            // Time was added during the countdown.
            if (before != null && before <= MINUTE_MS) removeWarning()
            return
        }
        val view = warning ?: TextView(themed).apply {
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
            setBackgroundResource(R.drawable.card_bg)
            setTextColor(getColor(R.color.text))
            textSize = 20f
            warning = this
            windows.addView(this, LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = pad * 3
                y = pad * 2
            })
        }
        view.text = getString(R.string.warning, formatTime(this, left))
        handler.removeCallbacks(hideWarning)
        if (left > MINUTE_MS) handler.postDelayed(hideWarning, 10_000)
    }

    private fun removeWarning() {
        handler.removeCallbacks(hideWarning)
        warning?.let { windows.removeView(it as View) }
        warning = null
    }

    internal val warningText: CharSequence? get() = warning?.text

    companion object {
        /** The connected service, or null while the time limit is switched off. */
        var running: TimerService? = null
            private set

        private val WARN_AT = listOf(10 * MINUTE_MS, 5 * MINUTE_MS)
        private val SETTINGS_PACKAGES = setOf(
            "com.android.tv.settings", "com.android.settings",
            // TCL's own settings, and its app manager, which can stop or remove apps
            "com.tcl.settings", "com.tcl.guard",
            // Uninstall prompts
            "com.android.packageinstaller", "com.google.android.packageinstaller",
        )
    }
}
