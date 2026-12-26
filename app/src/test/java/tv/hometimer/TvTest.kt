package tv.hometimer

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Duration
import java.time.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Screens and service together on a 1080p TV. Screens are saved to app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var store: Store
    private var service: TimerService? = null

    @Before fun setUp() {
        // A TV is used with a remote, not by touch.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        Store.reset()
        store = Store.get(context)
        store.limits = List(7) { 60 }
        startClock(LocalDateTime.of(2026, 12, 21, 12, 0))
    }

    private fun startClock(at: LocalDateTime) {
        val start = SystemClock.uptimeMillis()
        store.clock = { at.plus(Duration.ofMillis(SystemClock.uptimeMillis() - start)) }
    }

    @After fun tearDown() { service?.onDestroy() }

    private fun startService(): TimerService {
        val s = Robolectric.buildService(TimerService::class.java).create().get()
        TimerService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(s)
        service = s
        return s
    }

    private fun wait(minutes: Long = 0, seconds: Long = 0) =
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(minutes * 60 + seconds))

    private fun View.type(pin: String) = pin.forEach {
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_0 + (it - '0')))
    }

    private fun View.find(label: Int): View = all().first { it is TextView && it.text == context.getString(label) }
    private fun View.all(): List<View> =
        listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()

    private fun View.save(name: String) {
        measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        layout(0, 0, 1920, 1080)
        viewTreeObserver.dispatchOnPreDraw() // text is positioned here
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap).apply { drawColor(Color.BLACK) })
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun installApp(pkg: String, label: String, category: String = Intent.CATEGORY_LEANBACK_LAUNCHER) {
        val name = ComponentName(pkg, "$pkg.Main")
        shadowOf(context.packageManager).apply {
            addOrUpdateActivity(ActivityInfo().apply {
                packageName = pkg
                this.name = name.className
                nonLocalizedLabel = label
                exported = true
                applicationInfo = ApplicationInfo().apply { packageName = pkg }
            })
            addIntentFilterForActivity(name, IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(category)
                addCategory(Intent.CATEGORY_DEFAULT)
            })
        }
    }

    private fun TimerService.windowOpened(pkg: String) = onAccessibilityEvent(
        AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg; className = "X" })

    @Test fun `warns, locks when time is up, and the PIN adds time`() {
        store.setPin("1234")
        val s = startService()
        wait(minutes = 49)
        assertNull(s.warningText)
        wait(minutes = 1, seconds = 2)
        assertEquals("10 min of TV time left", s.warningText)
        wait(seconds = 15)
        assertNull(s.warningText)
        wait(minutes = 9)
        assertTrue(s.warningText!!.endsWith(" s of TV time left"))
        assertNull(s.block)
        wait(minutes = 1)
        val block = s.block!!
        assertFalse(block.forSettings)
        assertTrue(shadowOf(s).globalActionsPerformed.contains(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME))
        wait(seconds = 1)
        assertEquals("1", (block.findFocus() as TextView).text)
        block.save("lock")

        block.type("9999")
        assertEquals(View.GONE, block.findViewById<View>(R.id.grants).visibility)
        block.type("1234")
        assertEquals(View.VISIBLE, block.findViewById<View>(R.id.grants).visibility)
        wait(seconds = 1)
        assertEquals(block.find(R.string.add_15), block.findFocus())
        block.save("lock-add-time")
        block.find(R.string.add_15).performClick()
        assertNull(s.block)
        wait(minutes = 14)
        assertNull(s.block)
        wait(minutes = 1, seconds = 2)
        assertNotNull(s.block)
    }

    @Test fun `bedtime locks the TV with time left, the PIN opens it, and morning unlocks it`() {
        store.setPin("1234")
        startClock(LocalDateTime.of(2026, 12, 21, 21, 45))
        store.grant(null)
        val s = startService()
        wait(minutes = 5, seconds = 2)
        assertEquals("10 min of TV time left", s.warningText)
        wait(minutes = 9)
        assertNull(s.block)
        wait(minutes = 1)
        val block = s.block!!
        assertEquals(context.getString(R.string.bedtime_message), (block.findViewById<TextView>(R.id.message)).text)
        block.save("lock-bedtime")
        block.type("1234")
        block.find(R.string.add_30).performClick()
        wait(minutes = 29)
        assertNull(s.block)
        wait(minutes = 1, seconds = 2)
        assertNotNull(s.block)
        wait(minutes = 7 * 60 + 25)
        assertNotNull(s.block)
        wait(minutes = 5)
        assertNull(s.block)
        assertEquals("1 h", formatTime(context, store.remaining()!!))
    }

    @Test fun `a wrong date after a power cut does not count as bedtime`() {
        store.setPin("1234")
        store.save(store.usage)
        startClock(LocalDateTime.of(1970, 1, 1, 4, 0))
        val s = startService()
        wait(minutes = 1)
        assertNull(s.block)
    }

    @Test fun `usage survives a restart and does not count while the screen is off`() {
        store.setPin("1234")
        val s = startService()
        wait(minutes = 30)
        shadowOf(context.getSystemService(android.os.PowerManager::class.java)).turnScreenOn(false)
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        wait(minutes = 100)
        s.onDestroy()
        service = null
        Store.reset()
        val clock = store.clock
        store = Store.get(context).also { it.clock = clock }
        assertEquals("30 min", formatTime(context, store.remaining()!!))
    }

    @Test fun `never locks before a PIN exists`() {
        val s = startService()
        wait(minutes = 200)
        assertNull(s.block)
    }

    @Test fun `five wrong PINs force a wait`() {
        store.setPin("1234")
        repeat(5) { assertFalse(store.checkPin("0000")) }
        assertFalse(store.checkPin("1234"))
        wait(seconds = 61)
        assertTrue(store.checkPin("1234"))
    }

    @Test fun `TV settings need the PIN until another app is opened`() {
        installApp("com.video", "Video")
        store.setPin("1234")
        val s = startService()
        s.windowOpened("com.android.tv.settings")
        s.block!!.save("settings-guard")
        s.block!!.type("1234")
        assertNull(s.block)
        s.windowOpened("com.android.tv.settings")
        assertNull(s.block)
        s.windowOpened("com.video")
        s.windowOpened("com.android.tv.settings")
        assertTrue(s.block!!.forSettings)
        s.block!!.find(R.string.go_back).performClick()
        wait(seconds = 1)
        assertNull(s.block)
    }

    @Test fun `replaces the TV's own home screen only when switched on`() {
        installApp("com.stock", "Stock", Intent.CATEGORY_HOME)
        val s = startService()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).resolveActivity(context.packageManager)
        assertEquals("com.stock", home.packageName)
        fun homePressed(screen: String) = s.onAccessibilityEvent(
            AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
                packageName = "com.stock"; className = screen
            })
        val app = shadowOf(RuntimeEnvironment.getApplication())
        while (app.nextStartedActivity != null) Unit
        homePressed("com.stock.Main")
        assertNull(app.nextStartedActivity)
        store.replaceHome = true
        homePressed("com.stock.QuickSettings")
        assertNull(app.nextStartedActivity)
        homePressed("com.stock.Main")
        assertEquals(HomeActivity::class.java.name, app.nextStartedActivity.component!!.className)
    }

    @Test @Config(qualifiers = "+ar-ldrtl")
    fun `Arabic screens`() {
        listOf("Video", "YouTube", "Cartoons", "TV").forEach { installApp("com." + it.lowercase(), it) }
        store.favourites = listOf("com.video/.Main", "com.youtube/.Main", "com.cartoons/.Main", "com.tv/.Main")
        store.setPin("1234")
        startService()
        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        wait(seconds = 1)
        assertEquals("com.video/.Main", home.window.decorView.findFocus()?.tag)
        home.window.decorView.save("ar-home")
        val easternDigit = Regex("[٠-٩]")
        assertTrue(home.window.decorView.all().none { it is TextView && easternDigit.containsMatchIn(it.text) })
        val parent = Robolectric.buildActivity(ParentActivity::class.java).setup().get()
        parent.findViewById<View>(R.id.pin_pad).type("1234")
        assertEquals(View.VISIBLE, parent.findViewById<View>(R.id.panel).visibility)
        parent.window.decorView.save("ar-parent")
        assertTrue(parent.window.decorView.all().none { it is TextView && easternDigit.containsMatchIn(it.text) })
        parent.window.decorView.find(R.string.lock_now).performClick()
        wait(seconds = 1)
        service!!.block!!.save("ar-lock")
    }

    @Test fun `children only see the apps a parent chose`() {
        listOf("YouTube", "Netflix", "Prime Video", "Cartoons", "Apple TV").forEach {
            installApp("com." + it.lowercase().replace(" ", ""), it)
        }
        installApp("com.phoneapp", "Phone App", Intent.CATEGORY_LAUNCHER)
        store.setPin("1234")
        startService()
        val all = Robolectric.buildActivity(AppsActivity::class.java).setup().get().window.decorView
        for (name in listOf("com.youtube", "com.cartoons", "com.appletv", "com.phoneapp")) {
            assertTrue(all.findViewWithTag<View>("$name/.Main").performLongClick())
        }
        assertTrue(all.findViewWithTag<View>("com.phoneapp/.Main").performLongClick()) // and off again
        all.save("all-apps")
        assertEquals(listOf("com.youtube/.Main", "com.cartoons/.Main", "com.appletv/.Main"), store.favourites)

        val activity = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val content = activity.window.decorView
        wait(minutes = 20)
        content.save("home")
        assertNull(content.findViewWithTag<View>("com.netflix/.Main"))
        assertEquals("com.youtube/.Main", content.findFocus()?.tag)
        content.findViewWithTag<View>("com.cartoons/.Main").performClick()
        assertEquals("com.cartoons", shadowOf(activity as Activity).nextStartedActivity.component!!.packageName)
        wait(minutes = 33)
        content.save("home-ending")
    }

    /** What Android does when an air mouse, a phone remote or a finger is used. */
    private fun View.touchMode(on: Boolean) {
        val root = View::class.java.getMethod("getViewRootImpl").invoke(this)
        root.javaClass.getDeclaredMethod("ensureTouchModeLocally", Boolean::class.java)
            .apply { isAccessible = true }.invoke(root, on)
        assertEquals(on, isInTouchMode)
    }

    private fun View.tap() {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            dispatchTouchEvent(MotionEvent.obtain(0, 0, action, width / 2f, height / 2f, 0))
            wait(seconds = 1)
        }
    }

    @Test fun `the remote always has something selected`() {
        listOf("YouTube", "Cartoons").forEach { installApp("com." + it.lowercase(), it) }
        store.favourites = listOf("com.youtube/.Main", "com.cartoons/.Main")
        val controller = Robolectric.buildActivity(HomeActivity::class.java).setup()
        val screen = controller.get().window.decorView
        wait(seconds = 1)
        assertEquals("com.youtube/.Main", screen.findFocus()?.tag)
        screen.findViewWithTag<View>("com.cartoons/.Main").requestFocus()

        screen.touchMode(true)
        wait(seconds = 2)
        assertEquals("com.cartoons/.Main", screen.findFocus()?.tag)
        screen.touchMode(false)
        assertEquals("com.cartoons/.Main", screen.findFocus()?.tag)

        // A change to the front page keeps the selection, unless that app is gone.
        store.favourites = listOf("com.cartoons/.Main", "com.youtube/.Main").reversed() + "com.gone/.Main"
        controller.pause().stop().start().resume()
        wait(seconds = 2)
        assertEquals("com.cartoons/.Main", screen.findFocus()?.tag)
        screen.touchMode(true)
        store.favourites = listOf("com.youtube/.Main")
        controller.pause().stop().start().resume()
        wait(seconds = 2)
        assertEquals("com.youtube/.Main", screen.findFocus()?.tag)
    }

    @Test fun `an idle home screen does not keep drawing`() {
        val screen = Robolectric.buildActivity(HomeActivity::class.java).setup().get().window.decorView
        wait(seconds = 5)
        var frames = 0
        screen.viewTreeObserver.addOnPreDrawListener { frames++; true }
        wait(seconds = 20)
        assertTrue("$frames frames in 20 s", frames <= 2)
    }

    @Test fun `the parent screen works with a mouse remote and needs one click per key`() {
        val activity = Robolectric.buildActivity(ParentActivity::class.java).setup().get()
        val pad = activity.findViewById<View>(R.id.pin_pad)
        val screen = activity.window.decorView
        wait(seconds = 1)
        screen.touchMode(true)
        wait(seconds = 2)
        assertNotNull(screen.findFocus())
        repeat(2) { for (digit in "1234") pad.all().first { it is TextView && it.text == "$digit" }.tap() }
        assertTrue(store.hasPin)
        assertTrue(store.checkPin("1234"))
        wait(seconds = 1)
        assertTrue(screen.findFocus()!!.isShown)
    }

    @Test fun `parent area creates a PIN and changes limits without locking midway`() {
        val s = startService()
        val activity = Robolectric.buildActivity(ParentActivity::class.java).setup().get()
        val pad = activity.findViewById<View>(R.id.pin_pad)
        pad.type("1111")
        pad.type("2222")
        assertFalse(store.hasPin)
        pad.type("1234")
        pad.type("1234")
        assertTrue(store.hasPin)
        val days = activity.findViewById<LinearLayout>(R.id.days)
        activity.window.decorView.save("parent")
        repeat(4) { days.getChildAt(0).dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)) }
        assertEquals(listOf(0, 60, 60, 60, 60, 60, 60), store.limits)
        val bedtime = activity.findViewById<LinearLayout>(R.id.bedtime).getChildAt(0)
        bedtime.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(DEFAULT_BEDTIME - 15, store.bedtime)
        store.limits = List(7) { 0 }
        wait(seconds = 5)
        assertNull(s.block)
        activity.window.decorView.find(R.string.lock_now).performClick()
        assertNotNull(s.block)
    }
}
