package tv.hometimer

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.sin

enum class Mood { HAPPY, SLEEPY, ASLEEP }

/** Hand-drawn characters. Each is drawn around (0, 0) with radius 100, so callers move and scale the canvas. */
class Art {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        typeface = Typeface.DEFAULT_BOLD
        textSize = 34f
    }
    private val glow = RadialGradient(0f, 0f, 150f, intArrayOf(0x88FFE9A8.toInt(), 0x00FFE9A8), floatArrayOf(.55f, 1f), Shader.TileMode.CLAMP)
    private val moonSkin = RadialGradient(-30f, -40f, 160f, 0xFFFFF6CF.toInt(), 0xFFFFCF5C.toInt(), Shader.TileMode.CLAMP)
    private val sea = RadialGradient(-30f, -40f, 170f, 0xFF6FD3FF.toInt(), 0xFF1E6FD9.toInt(), Shader.TileMode.CLAMP)
    private val path = Path()

    /** [seconds] drives blinking and breathing. [flipped] keeps letters readable on a mirrored canvas. */
    fun moon(canvas: Canvas, mood: Mood, seconds: Float, flipped: Boolean = false) {
        dot(canvas, 0f, 0f, 150f, glow)
        dot(canvas, 0f, 0f, 100f, moonSkin)
        for ((x, y, r) in CRATERS) dot(canvas, x, y, r, 0x33C98A1B)
        dot(canvas, -58f, 22f, 15f, 0x66FF7A7A)
        dot(canvas, 58f, 22f, 15f, 0x66FF7A7A)

        line.color = INK
        line.strokeWidth = 7f
        val blink = mood == Mood.HAPPY && seconds % 4f < .15f
        for (x in listOf(-34f, 34f)) {
            if (mood == Mood.ASLEEP || blink) {
                canvas.drawArc(x - 15, -14f, x + 15, 10f, 10f, 160f, false, line)
            } else {
                dot(canvas, x, -4f, 14f, INK)
                dot(canvas, x + 5, -9f, 5f, 0xFFFFFFFF.toInt())
                if (mood == Mood.SLEEPY) {
                    fill.shader = moonSkin
                    canvas.drawRect(x - 18, -22f, x + 18, -4f, fill)
                    fill.shader = null
                    canvas.drawLine(x - 16, -4f, x + 16, -4f, line)
                }
            }
        }
        when (mood) {
            Mood.HAPPY -> canvas.drawArc(-28f, 6f, 28f, 50f, 15f, 150f, false, line)
            Mood.SLEEPY -> canvas.drawArc(-14f, 22f, 14f, 42f, 15f, 150f, false, line)
            Mood.ASLEEP -> dot(canvas, 0f, 38f, 8f + 3f * sin(seconds * 1.6f), INK)
        }
        if (mood != Mood.HAPPY) nightcap(canvas)
        if (mood == Mood.ASLEEP) {
            for (i in 0..2) {
                val rise = (seconds * .35f + i / 3f) % 1f
                letter.alpha = (255 * sin(rise * PI)).toInt()
                canvas.save()
                canvas.translate(85f + 45f * rise, -60f - 90f * rise)
                if (flipped) canvas.scale(-1f, 1f)
                canvas.drawText("z", 0f, 0f, letter)
                canvas.restore()
            }
        }
    }

    private fun nightcap(canvas: Canvas) {
        path.rewind()
        path.moveTo(-80f, -58f)
        path.quadTo(-20f, -175f, 95f, -120f)
        path.quadTo(60f, -105f, 70f, -68f)
        path.quadTo(0f, -100f, -80f, -58f)
        fill.color = 0xFF6C63FF.toInt()
        canvas.drawPath(path, fill)
        line.color = 0xFFFFFFFF.toInt()
        line.strokeWidth = 18f
        canvas.drawArc(-95f, -88f, 95f, -8f, 205f, 130f, false, line)
        dot(canvas, 98f, -118f, 16f, 0xFFFFFFFF.toInt())
    }

    fun earth(canvas: Canvas) {
        dot(canvas, 0f, 0f, 100f, sea)
        canvas.save()
        path.rewind()
        path.addCircle(0f, 0f, 100f, Path.Direction.CW)
        canvas.clipPath(path)
        fill.color = 0xFF62D26F.toInt()
        canvas.drawOval(-95f, -75f, 5f, -5f, fill)
        canvas.drawOval(-50f, -30f, 10f, 55f, fill)
        canvas.drawOval(30f, -20f, 120f, 60f, fill)
        canvas.drawOval(-20f, 70f, 70f, 120f, fill)
        canvas.restore()
        line.color = 0x55FFFFFF
        line.strokeWidth = 8f
        canvas.drawArc(-108f, -108f, 108f, 108f, 0f, 360f, false, line)
    }

    /** Points right. */
    fun rocket(canvas: Canvas, seconds: Float) {
        val flame = 45f + 14f * sin(seconds * 18f)
        for ((size, color) in listOf(1f to 0xFFFF7043.toInt(), .6f to 0xFFFFEB3B.toInt())) {
            path.rewind()
            path.moveTo(-70f, -24f * size)
            path.quadTo(-80f - flame * size * 1.6f, 0f, -70f, 24f * size)
            path.close()
            fill.color = color
            canvas.drawPath(path, fill)
        }
        fill.color = 0xFFFF5C7A.toInt()
        for (side in listOf(-1f, 1f)) {
            path.rewind()
            path.moveTo(-10f, 30f * side)
            path.lineTo(-90f, 72f * side)
            path.lineTo(-66f, 22f * side)
            path.close()
            canvas.drawPath(path, fill)
        }
        path.rewind()
        path.moveTo(-74f, -30f)
        path.quadTo(40f, -62f, 104f, 0f)
        path.quadTo(40f, 62f, -74f, 30f)
        path.close()
        fill.color = 0xFFFFFFFF.toInt()
        canvas.drawPath(path, fill)
        path.rewind()
        path.moveTo(62f, -31f)
        path.quadTo(88f, -18f, 104f, 0f)
        path.quadTo(88f, 18f, 62f, 31f)
        path.quadTo(72f, 0f, 62f, -31f)
        fill.color = 0xFFFF5C7A.toInt()
        canvas.drawPath(path, fill)
        dot(canvas, 18f, 0f, 24f, 0xFF6C63FF.toInt())
        dot(canvas, 18f, 0f, 17f, 0xFF9BE7FF.toInt())
    }

    fun ringedPlanet(canvas: Canvas, body: Int, ring: Int) {
        line.color = ring
        line.strokeWidth = 14f
        canvas.save()
        canvas.rotate(-18f)
        canvas.drawArc(-165f, -38f, 165f, 38f, 180f, 180f, false, line)
        dot(canvas, 0f, 0f, 100f, body)
        dot(canvas, -35f, -30f, 18f, 0x33FFFFFF)
        dot(canvas, 30f, 35f, 26f, 0x22000000)
        canvas.drawArc(-165f, -38f, 165f, 38f, 0f, 180f, false, line)
        canvas.restore()
    }

    fun dot(canvas: Canvas, x: Float, y: Float, r: Float, color: Int) {
        fill.color = color
        canvas.drawCircle(x, y, r, fill)
    }

    private fun dot(canvas: Canvas, x: Float, y: Float, r: Float, shader: Shader) {
        fill.color = INK
        fill.shader = shader
        canvas.drawCircle(x, y, r, fill)
        fill.shader = null
    }

    fun sky(canvas: Canvas, width: Float, height: Float, shader: LinearGradient) {
        fill.color = INK
        fill.shader = shader
        canvas.drawRect(0f, 0f, width, height, fill)
        fill.shader = null
    }

    fun shape(canvas: Canvas, path: Path, color: Int) {
        fill.color = color
        canvas.drawPath(path, fill)
    }

    private companion object {
        val INK = 0xFF3B2667.toInt()
        val CRATERS = listOf(
            Triple(-52f, -52f, 14f), Triple(8f, -66f, 9f), Triple(66f, -36f, 11f),
            Triple(-40f, 66f, 10f), Triple(44f, 64f, 13f),
        )
    }
}
