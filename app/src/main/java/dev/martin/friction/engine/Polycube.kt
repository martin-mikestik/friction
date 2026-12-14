package dev.martin.friction.engine

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Shepard–Metzler style figures for the Mental rotation task: ~10 unit cubes joined
// face to face in four straight arms, bending in all three dimensions. Pure maths, tested.
// ---------------------------------------------------------------------------

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    fun length() = sqrt(dot(this))
    fun normalized(): Vec3 = length().let { if (it == 0.0) this else this * (1.0 / it) }
}

/** Row-major 3×3 rotation matrix. */
class Mat3(val m: DoubleArray) {
    operator fun times(v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )

    operator fun times(o: Mat3): Mat3 {
        val r = DoubleArray(9)
        for (i in 0..2) for (j in 0..2) {
            var s = 0.0
            for (k in 0..2) s += m[i * 3 + k] * o.m[k * 3 + j]
            r[i * 3 + j] = s
        }
        return Mat3(r)
    }

    fun transposed() = Mat3(doubleArrayOf(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]))

    /** (unit axis, angle in radians, 0..π) of this rotation matrix. */
    fun toAxisAngle(): Pair<Vec3, Double> {
        val cosA = ((m[0] + m[4] + m[8] - 1) / 2).coerceIn(-1.0, 1.0)
        val angle = kotlin.math.acos(cosA)
        if (angle < 1e-9) return Vec3(0.0, 1.0, 0.0) to 0.0
        val v = Vec3(m[7] - m[5], m[2] - m[6], m[3] - m[1])
        if (v.length() > 1e-6) return v.normalized() to angle
        // Half a turn: the axis comes from the diagonal (sign is irrelevant at 180°).
        val x = sqrt(((m[0] + 1) / 2).coerceAtLeast(0.0))
        val y = sqrt(((m[4] + 1) / 2).coerceAtLeast(0.0))
        val z = sqrt(((m[8] + 1) / 2).coerceAtLeast(0.0))
        val axis = when {
            x >= y && x >= z -> Vec3(x, m[1] / (2 * x), m[2] / (2 * x))
            y >= z -> Vec3(m[1] / (2 * y), y, m[5] / (2 * y))
            else -> Vec3(m[2] / (2 * z), m[5] / (2 * z), z)
        }
        return axis.normalized() to angle
    }

    companion object {
        val IDENTITY = Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))

        /** Rotation by [angle] radians around [axis] (Rodrigues). */
        fun axisAngle(axis: Vec3, angle: Double): Mat3 {
            val a = axis.normalized()
            val c = cos(angle)
            val s = sin(angle)
            val t = 1 - c
            return Mat3(doubleArrayOf(
                t * a.x * a.x + c, t * a.x * a.y - s * a.z, t * a.x * a.z + s * a.y,
                t * a.x * a.y + s * a.z, t * a.y * a.y + c, t * a.y * a.z - s * a.x,
                t * a.x * a.z - s * a.y, t * a.y * a.z + s * a.x, t * a.z * a.z + c,
            ))
        }
    }
}

data class Cell(val x: Int, val y: Int, val z: Int)

/** A figure made of unit cubes at integer [cells]. */
data class Polycube(val cells: List<Cell>) {
    private val set = cells.toSet()

    fun has(x: Int, y: Int, z: Int) = Cell(x, y, z) in set

    /** Mirror image (x flipped). */
    fun mirrored() = Polycube(cells.map { Cell(-it.x, it.y, it.z) })

    /** Cube centres as vectors, centred on the figure's middle. */
    fun centred(): List<Vec3> {
        val cx = cells.map { it.x }.average()
        val cy = cells.map { it.y }.average()
        val cz = cells.map { it.z }.average()
        return cells.map { Vec3(it.x - cx, it.y - cy, it.z - cz) }
    }

    /** Same shape up to rotation (and translation)? */
    fun congruentTo(o: Polycube): Boolean {
        if (o.cells.size != cells.size) return false
        val target = normalize(o.cells)
        return GRID_ROTATIONS.any { r -> normalize(cells.map { r(it) }) == target }
    }

    companion object {
        private fun normalize(cs: List<Cell>): Set<Cell> {
            val mx = cs.minOf { it.x }
            val my = cs.minOf { it.y }
            val mz = cs.minOf { it.z }
            return cs.map { Cell(it.x - mx, it.y - my, it.z - mz) }.toSet()
        }

        /** The 24 rotations of the cube grid (signed axis permutations with determinant +1). */
        val GRID_ROTATIONS: List<(Cell) -> Cell> = buildList {
            val perms = listOf(intArrayOf(0, 1, 2), intArrayOf(0, 2, 1), intArrayOf(1, 0, 2), intArrayOf(1, 2, 0), intArrayOf(2, 0, 1), intArrayOf(2, 1, 0))
            val parity = listOf(1, -1, -1, 1, 1, -1)
            for ((pi, p) in perms.withIndex()) for (sx in listOf(1, -1)) for (sy in listOf(1, -1)) for (sz in listOf(1, -1)) {
                if (parity[pi] * sx * sy * sz != 1) continue
                val s = intArrayOf(sx, sy, sz)
                add { c: Cell ->
                    val v = intArrayOf(c.x, c.y, c.z)
                    Cell(s[0] * v[p[0]], s[1] * v[p[1]], s[2] * v[p[2]])
                }
            }
        }
    }
}

/** One question: is [probe] the same figure as [reference], just turned? */
data class RotationTrial(
    val figure: Polycube,
    /** The probe is the mirror image (answer: "Mirror"). */
    val mirror: Boolean,
    /** Orientation of the reference figure on screen. */
    val view: Mat3,
    /** The probe = view · rotation(axis, angle) · figure (mirrored if [mirror]). */
    val axis: Vec3,
    val angle: Double,
)

object MentalRotation {
    val AXES = listOf("Around the vertical axis", "Around any axis")

    private val DIRS = listOf(Cell(1, 0, 0), Cell(-1, 0, 0), Cell(0, 1, 0), Cell(0, -1, 0), Cell(0, 0, 1), Cell(0, 0, -1))

    /** A chiral 10-cube figure: four arms, consecutive arms perpendicular, all three axes used. */
    fun figure(rng: Random): Polycube {
        while (true) {
            val lengths = listOf(rng.nextInt(2, 5), rng.nextInt(2, 4), rng.nextInt(2, 4), rng.nextInt(2, 5))
            val cells = mutableListOf(Cell(0, 0, 0))
            var cur = Cell(0, 0, 0)
            var lastAxis = -1
            val axesUsed = mutableSetOf<Int>()
            var ok = true
            for (len in lengths) {
                val choices = DIRS.withIndex().filter { it.index / 2 != lastAxis }
                val (di, d) = choices[rng.nextInt(choices.size)]
                lastAxis = di / 2
                axesUsed += lastAxis
                repeat(len) {
                    cur = Cell(cur.x + d.x, cur.y + d.y, cur.z + d.z)
                    if (cur in cells) ok = false
                    cells += cur
                }
            }
            if (!ok || axesUsed.size < 3 || cells.size !in 9..12) continue
            val p = Polycube(cells)
            // A clean path: no cube touches more than its two neighbours in the chain.
            if (cells.any { c -> DIRS.count { d -> p.has(c.x + d.x, c.y + d.y, c.z + d.z) } > 2 }) continue
            // Must not equal its own mirror image, or "same vs mirror" would have no answer.
            if (p.congruentTo(p.mirrored())) continue
            return p
        }
    }

    // Bounds for every pose shown: seen from 20–40° above, turned any amount around the
    // vertical, tilted sideways at most ±12°. Never from below, never upside down.
    private const val MIN_ELEVATION = 20.0
    private const val MAX_ELEVATION = 40.0
    private const val MAX_ROLL = 12.0
    /** The two poses must differ by at least this much, so the answer isn't obvious. */
    const val MIN_TURN_DEG = 45.0

    fun view(yawDeg: Double, elevationDeg: Double, rollDeg: Double): Mat3 =
        Mat3.axisAngle(Vec3(0.0, 0.0, 1.0), Math.toRadians(rollDeg)) *
            Mat3.axisAngle(Vec3(1.0, 0.0, 0.0), Math.toRadians(elevationDeg)) *
            Mat3.axisAngle(Vec3(0.0, 1.0, 0.0), Math.toRadians(yawDeg))

    fun randomView(rng: Random): Mat3 =
        view(rng.nextDouble(0.0, 360.0), rng.nextDouble(MIN_ELEVATION, MAX_ELEVATION), rng.nextDouble(-MAX_ROLL, MAX_ROLL))

    /** The 24 grid rotations as matrices (to lay the figure down differently in "any axis" mode). */
    val GRID_MATRICES: List<Mat3> = Polycube.GRID_ROTATIONS.map { r ->
        val ex = r(Cell(1, 0, 0)); val ey = r(Cell(0, 1, 0)); val ez = r(Cell(0, 0, 1))
        Mat3(doubleArrayOf(
            ex.x.toDouble(), ey.x.toDouble(), ez.x.toDouble(),
            ex.y.toDouble(), ey.y.toDouble(), ez.y.toDouble(),
            ex.z.toDouble(), ey.z.toDouble(), ez.z.toDouble(),
        ))
    }

    /**
     * A same-or-mirror question. Both figures get their own camera within the bounds above;
     * "around the vertical axis" only changes the turn, "any axis" also lays the second figure
     * down on another side. Poses are redrawn until both figures pass [readable].
     */
    fun trial(rng: Random, anyAxis: Boolean): RotationTrial {
        while (true) {
            val fig = figure(rng)
            val mirror = rng.nextBoolean()
            repeat(400) {
                val elevation = rng.nextDouble(MIN_ELEVATION, MAX_ELEVATION)
                val roll = rng.nextDouble(-MAX_ROLL, MAX_ROLL)
                val yaw = rng.nextDouble(0.0, 360.0)
                val a = view(yaw, elevation, roll)
                val b = if (anyAxis) {
                    randomView(rng) * GRID_MATRICES[rng.nextInt(GRID_MATRICES.size)]
                } else {
                    // A turntable: same camera, the figure turned 50–180° around its vertical.
                    view(yaw + rng.nextDouble(50.0, 180.0) * (if (rng.nextBoolean()) 1 else -1), elevation, roll)
                }
                val (axis, angle) = (b * a.transposed()).toAxisAngle()
                if (Math.toDegrees(kotlin.math.abs(angle)) < MIN_TURN_DEG) return@repeat
                if (!readable(fig, a, false) || !readable(fig, b, mirror)) return@repeat
                return RotationTrial(fig, mirror, a, axis, angle)
            }
            // This figure has no comfortable poses (rare): try another figure.
        }
    }

    /**
     * Is the figure, posed by [m] (mirrored if [mirror]), easy to read?
     *  - no arm points nearly straight at the viewer (it would collapse into one square);
     *  - no two cubes that aren't next to each other in the chain overlap much on screen
     *    (one arm hiding behind another).
     */
    fun readable(fig: Polycube, m: Mat3, mirror: Boolean): Boolean {
        val axes = listOf(Vec3(1.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0), Vec3(0.0, 0.0, 1.0))
        if (axes.any { kotlin.math.abs((m * it).z) > 0.78 }) return false
        val sx = if (mirror) -1.0 else 1.0
        val pts = fig.centred().map { c -> Projection.point(m * Vec3(c.x * sx, c.y, c.z)) }
        for (i in pts.indices) for (j in i + 2 until pts.size) {
            val dx = pts[i].first - pts[j].first
            val dy = pts[i].second - pts[j].second
            if (dx * dx + dy * dy < 0.8 * 0.8) return false
        }
        return true
    }
}

/** One outside face of a unit cube: corners in figure space, plus edge vectors with u × v = outward normal. */
class Face(val corners: List<Vec3>, val u: Vec3, val v: Vec3)

/** A projected face: screen-space polygon (y up, 1 = one cube at depth 0), depth and Lambert light 0..1. */
class Quad(val xs: DoubleArray, val ys: DoubleArray, val depth: Double, val light: Double)

object Projection {
    private val LIGHT = Vec3(-0.45, 0.65, 0.62).normalized()
    private const val CAMERA = 13.0

    private fun cross(a: Vec3, b: Vec3) = Vec3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)

    private val DIRS = listOf(
        Triple(Vec3(1.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0), Vec3(0.0, 0.0, 1.0)),
        Triple(Vec3(-1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0), Vec3(0.0, 1.0, 0.0)),
        Triple(Vec3(0.0, 1.0, 0.0), Vec3(0.0, 0.0, 1.0), Vec3(1.0, 0.0, 0.0)),
        Triple(Vec3(0.0, -1.0, 0.0), Vec3(1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0)),
        Triple(Vec3(0.0, 0.0, 1.0), Vec3(1.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0)),
        Triple(Vec3(0.0, 0.0, -1.0), Vec3(0.0, 1.0, 0.0), Vec3(1.0, 0.0, 0.0)),
    )

    /** Screen position (1 = one cube at depth 0, y up) of a point already in view space. */
    fun point(p: Vec3): Pair<Double, Double> = Pair(p.x * CAMERA / (CAMERA - p.z), p.y * CAMERA / (CAMERA - p.z))

    /** The faces seen from outside (faces between two cubes are skipped), centred on the figure. */
    fun faces(p: Polycube): List<Face> {
        val centres = p.centred()
        val out = mutableListOf<Face>()
        p.cells.forEachIndexed { i, cell ->
            val c = centres[i]
            for ((n, u, v) in DIRS) {
                if (p.has(cell.x + n.x.toInt(), cell.y + n.y.toInt(), cell.z + n.z.toInt())) continue
                val fc = c + n * 0.5
                val hu = u * 0.5
                val hv = v * 0.5
                out += Face(listOf(fc - hu - hv, fc + hu - hv, fc + hu + hv, fc - hu + hv), u, v)
            }
        }
        return out
    }

    /**
     * Transforms by [m] after scaling x by [mirrorX] (1 = as is, -1 = mirror image), culls faces
     * turned away, projects with mild perspective and sorts back to front (painter's algorithm).
     */
    fun project(faces: List<Face>, m: Mat3, mirrorX: Double): List<Quad> {
        val t = m * Mat3(doubleArrayOf(mirrorX, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))
        val det = if (mirrorX < 0) -1.0 else 1.0
        return faces.mapNotNull { f ->
            val n = cross(t * f.u, t * f.v) * det
            if (n.z <= 1e-6) return@mapNotNull null
            val w = f.corners.map { t * it }
            val xs = DoubleArray(4) { w[it].x * CAMERA / (CAMERA - w[it].z) }
            val ys = DoubleArray(4) { w[it].y * CAMERA / (CAMERA - w[it].z) }
            Quad(xs, ys, w.sumOf { it.z } / 4, kotlin.math.max(0.0, n.normalized().dot(LIGHT)))
        }.sortedBy { it.depth }
    }
}
