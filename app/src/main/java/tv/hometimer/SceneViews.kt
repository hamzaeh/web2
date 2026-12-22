package tv.hometimer

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * A picture that is drawn once and again only when it changes. It must not be animated: redrawing
 * the whole screen all the time slowed a TV with 2 GB of memory until the remote stopped working.
 */
abstract class SceneView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    protected val art = Art()
    protected val dp = resources.displayMetrics.density
    protected val seconds = 1f

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    final override fun onDraw(canvas: Canvas) = paint(canvas)

    protected abstract fun paint(canvas: Canvas)
}

/** Night sky with stars, a planet, and the hills of a purple world. */
class SpaceView(context: Context, attrs: AttributeSet? = null) : SceneView(context, attrs) {
    private class Star(val x: Float, val y: Float, val size: Float, val phase: Float)

    private val stars = Random(7).let { r -> List(80) { Star(r.nextFloat(), r.nextFloat() * .85f, .8f + 1.8f * r.nextFloat(), 6.3f * r.nextFloat()) } }
    private var sky: LinearGradient? = null
    private val far = Path()
    private val near = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val (fw, fh) = w.toFloat() to h.toFloat()
        sky = LinearGradient(0f, 0f, 0f, fh, intArrayOf(0xFF17104A.toInt(), 0xFF3D2385.toInt(), 0xFF8A4BB8.toInt()), null, Shader.TileMode.CLAMP)
        hill(far, fw, fh, .80f, .70f, .88f)
        hill(near, fw, fh, .93f, .99f, .84f)
    }

    private fun hill(path: Path, w: Float, h: Float, start: Float, middle: Float, end: Float) {
        path.rewind()
        path.moveTo(0f, h * start)
        path.cubicTo(w * .25f, h * (middle - .05f), w * .55f, h * (middle + .22f), w, h * end)
        path.lineTo(w, h)
        path.lineTo(0f, h)
        path.close()
    }

    override fun paint(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        art.sky(canvas, w, h, sky ?: return)
        for (s in stars) {
            val alpha = (150 + 105 * sin(seconds * 1.5f + s.phase)).toInt()
            art.dot(canvas, s.x * w, s.y * h, s.size * dp, (alpha shl 24) or 0xFFFFFF)
        }
        canvas.save()
        canvas.translate(w * .52f, h * .10f + 4 * dp * sin(seconds * .6f))
        canvas.scale(.2f * dp, .2f * dp)
        art.ringedPlanet(canvas, 0xFFFF8FB1.toInt(), 0xFFFFE08A.toInt())
        canvas.restore()
        art.shape(canvas, far, 0x66B57BE0)
        art.shape(canvas, near, 0x88D79BF0.toInt())
    }
}

/** Time as a trip: the rocket leaves Earth in the morning and lands on the moon when time is up. */
class JourneyView(context: Context, attrs: AttributeSet? = null) : SceneView(context, attrs) {
    private val path = Path()
    private val measure = PathMeasure()
    private val travelled = Path()
    private val spot = FloatArray(2)
    private val direction = FloatArray(2)
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 5 * dp
    }
    private val dots = DashPathEffect(floatArrayOf(1f, 14 * dp), 0f)

    /** 0 on Earth, 1 on the moon. */
    var progress = 0f
        set(value) {
            val step = (value.coerceIn(0f, 1f) * STEPS).toInt() / STEPS
            if (step != field) { field = step; invalidate() }
        }
    var mood = Mood.HAPPY
        set(value) { if (value != field) { field = value; invalidate() } }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        path.rewind()
        path.moveTo(95 * dp, h - 62 * dp)
        path.quadTo(w / 2f, -h * .42f, w - 150 * dp, h - 85 * dp)
        measure.setPath(path, false)
    }

    override fun paint(canvas: Canvas) {
        val flipped = layoutDirection == LAYOUT_DIRECTION_RTL
        canvas.save()
        if (flipped) canvas.scale(-1f, 1f, width / 2f, 0f)

        track.color = 0xAAFFFFFF.toInt()
        track.pathEffect = dots
        canvas.drawPath(path, track)
        val at = measure.length * (.06f + .88f * progress)
        travelled.rewind()
        measure.getSegment(0f, at, travelled, true)
        track.color = 0xFFFFD54F.toInt()
        track.pathEffect = null
        canvas.drawPath(travelled, track)

        place(canvas, 52 * dp, height - 55 * dp, .44f) { art.earth(canvas) }
        val breathe = 1f + .015f * sin(seconds * 2f)
        place(canvas, width - 78 * dp, height - 75 * dp, .62f * breathe) { art.moon(canvas, mood, seconds, flipped) }

        measure.getPosTan(at, spot, direction)
        canvas.save()
        canvas.translate(spot[0], spot[1] + 3 * dp * sin(seconds * 2.5f))
        canvas.rotate(Math.toDegrees(kotlin.math.atan2(direction[1], direction[0]).toDouble()).toFloat())
        canvas.scale(.36f * dp, .36f * dp)
        art.rocket(canvas, seconds)
        canvas.restore()
        canvas.restore()
    }

    private inline fun place(canvas: Canvas, x: Float, y: Float, scale: Float, draw: () -> Unit) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale * dp, scale * dp)
        draw()
        canvas.restore()
    }

    private companion object {
        /** The rocket moves in this many small jumps, about one a minute on a two hour trip. */
        const val STEPS = 200f
    }
}

/** The moon on its own: asleep on the lock screen, awake in front of the settings. */
class MoonView(context: Context, attrs: AttributeSet? = null) : SceneView(context, attrs) {
    var mood = Mood.ASLEEP

    override fun paint(canvas: Canvas) {
        val scale = minOf(width, height) / 320f * (1f + .015f * sin(seconds * 1.6f))
        canvas.translate(width / 2f, height * .56f)
        canvas.scale(scale, scale)
        art.moon(canvas, mood, seconds)
    }
}
