package com.doxy.sololeveling

import kotlin.math.*

data class Joint(val x: Float, val y: Float, val confidence: Float)
data class Body(val joints: Map<Int, Joint>, val width: Int, val height: Int) {
    fun point(id: Int): Joint? {
        val p = joints[id] ?: return null
        if (width <= 0 || height <= 0 || p.confidence < .60f ||
            !p.x.isFinite() || !p.y.isFinite() ||
            p.x !in 0f..width.toFloat() || p.y !in 0f..height.toFloat()) return null
        return p
    }
    fun side(left: Boolean): Side? {
        val ids = if (left) listOf(11, 23, 25, 27) else listOf(12, 24, 26, 28)
        val p = ids.map { point(it) ?: return null }
        val s = Side(p[0], p[1], p[2], p[3])
        return if (s.torso > height * .06f && s.leg > height * .08f) s else null
    }
    fun bestSide(): Side? = listOfNotNull(side(true), side(false)).maxByOrNull { it.quality }
    fun wholeBody(): Boolean = point(0) != null && bestSide() != null
    fun shoulderRatio(): Float? {
        val l = point(11) ?: return null
        val r = point(12) ?: return null
        val torso = bestSide()?.torso ?: return null
        return distance(l, r) / torso
    }
    fun frontReady(): Boolean = wholeBody() && side(true) != null && side(false) != null &&
        (shoulderRatio() ?: 0f) >= .42f
}

data class Side(val shoulder: Joint, val hip: Joint, val knee: Joint, val ankle: Joint) {
    val torso get() = distance(shoulder, hip)
    val leg get() = distance(hip, knee) + distance(knee, ankle)
    val quality get() = minOf(shoulder.confidence, hip.confidence, knee.confidence, ankle.confidence)
    val kneeAngle get() = angle(hip, knee, ankle)
    val proportion get() = torso / leg
}

fun distance(a: Joint, b: Joint): Float = hypot(a.x-b.x, a.y-b.y)
fun angle(a: Joint, vertex: Joint, b: Joint): Float {
    val ux = a.x - vertex.x
    val uy = a.y - vertex.y
    val vx = b.x - vertex.x
    val vy = b.y - vertex.y
    val len = hypot(ux, uy) * hypot(vx, vy)
    if (len < .001f) return Float.NaN
    return (acos(((ux*vx + uy*vy)/len).coerceIn(-1f, 1f)) * (180.0/PI)).toFloat()
}

data class Calibration(val frontRatio: Float, val bodyRatio: Float, val neutralAngle: Float) {
    val standAngle get() = (neutralAngle - 15f).coerceIn(145f, 165f)
    val downAngle get() = (neutralAngle - 60f).coerceIn(95f, 120f)
    // A broad framing check, not identification or a medical assessment.
    fun sideReady(body: Body): Boolean {
        val side = body.bestSide() ?: return false
        val ratio = body.shoulderRatio()
        return body.wholeBody() && side.proportion in (bodyRatio * .45f)..(bodyRatio * 2.2f) &&
            (ratio == null || ratio <= frontRatio * .85f) && side.kneeAngle.isFinite()
    }
}

// Continuous, debounced stand -> bend -> stand counter. Missing frames invalidate the cycle.
class SquatCounter(private val calibration: Calibration) {
    enum class Phase { SEEK_STANDING, STANDING, BENT }
    var phase = Phase.SEEK_STANDING
        private set
    var reps = 0
        private set
    var lastAngle: Float? = null
        private set
    private var streak = 0

    fun lost() {
        phase = Phase.SEEK_STANDING
        streak = 0
        lastAngle = null
    }
    fun observe(raw: Float): Boolean {
        if (!raw.isFinite()) { lost(); return false }
        val a = lastAngle?.let { it * .65f + raw * .35f } ?: raw
        lastAngle = a
        val eligible = when (phase) {
            Phase.SEEK_STANDING, Phase.BENT -> a >= calibration.standAngle
            Phase.STANDING -> a <= calibration.downAngle
        }
        streak = if (eligible) streak+1 else 0
        if (streak < 3) return false
        streak = 0
        when (phase) {
            Phase.SEEK_STANDING -> phase = Phase.STANDING
            Phase.STANDING -> phase = Phase.BENT
            Phase.BENT -> {
                phase = Phase.STANDING
                reps++
                return true
            }
        }
        return false
    }
}

class StableCapture {
    private var start: Long? = null
    private var samples = mutableListOf<FloatArray>()
    fun reset() { start = null; samples.clear() }
    // Called only for a valid upright pose; resets on loss/invalid pose.
    fun add(now: Long, values: FloatArray): Float {
        if (values.any { !it.isFinite() }) { reset(); return 0f }
        if (start == null) start = now
        samples.add(values)
        if (samples.size > 120) samples.removeAt(0)
        return if (samples.size < 8) ((now - start!!) / 2000f).coerceIn(0f, .95f)
        else ((now - start!!) / 2000f).coerceIn(0f, 1f)
    }
    fun average(): FloatArray =
        if (samples.isEmpty()) floatArrayOf()
        else FloatArray(samples[0].size) { i -> samples.map { it[i].toDouble() }.average().toFloat() }
}
