package dev.martin.friction.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class RotationTest {
    @Test
    fun gridRotationsAreTheTwentyFourDistinctOnes() {
        val probe = Cell(1, 2, 3)
        assertEquals(24, Polycube.GRID_ROTATIONS.map { it(probe) }.toSet().size)
    }

    @Test
    fun figuresAreChiralCleanPaths() {
        val rng = Random(7)
        repeat(200) {
            val f = MentalRotation.figure(rng)
            assertTrue(f.cells.size in 9..12)
            assertEquals(f.cells.size, f.cells.toSet().size)
            assertFalse("figure equals its mirror image", f.congruentTo(f.mirrored()))
            for (r in Polycube.GRID_ROTATIONS) assertTrue(f.congruentTo(Polycube(f.cells.map(r))))
            val dirs = listOf(Cell(1, 0, 0), Cell(-1, 0, 0), Cell(0, 1, 0), Cell(0, -1, 0), Cell(0, 0, 1), Cell(0, 0, -1))
            for (c in f.cells) assertTrue(dirs.count { d -> f.has(c.x + d.x, c.y + d.y, c.z + d.z) } in 1..2)
        }
    }

    @Test
    fun projectionCullsHalfTheFacesOfACube() {
        val cube = Polycube(listOf(Cell(0, 0, 0)))
        val faces = Projection.faces(cube)
        assertEquals(6, faces.size)
        val view = MentalRotation.randomView(Random(1))
        assertEquals(3, Projection.project(faces, view, 1.0).size)
        assertEquals(3, Projection.project(faces, view, -1.0).size)
    }

    @Test
    fun rotationMatrixIsOrthonormal() {
        val m = Mat3.axisAngle(Vec3(0.3, -0.8, 0.5), 1.234)
        val v = Vec3(1.0, 2.0, 3.0)
        assertEquals(v.length(), (m * v).length(), 1e-9)
        val back = Mat3.axisAngle(Vec3(0.3, -0.8, 0.5), -1.234) * (m * v)
        assertEquals(0.0, (back - v).length(), 1e-9)
    }

    /** Writes SVG previews to build/rotation-preview.svg (for eyeballing; asserts nothing). */
    @Test
    fun writePreview() {
        val rng = Random(42)
        val sb = StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' width='760' height='1000' style='background:#111418'>")
        for (row in 0 until 4) {
            val t = MentalRotation.trial(rng, anyAxis = row % 2 == 1)
            val faces = Projection.faces(t.figure)
            val radius = t.figure.centred().maxOf { it.length() } + 0.9
            val unit = 160 / radius * 0.78
            val poses = listOf(t.view to 1.0, Mat3.axisAngle(t.axis, t.angle) * t.view to (if (t.mirror) -1.0 else 1.0))
            poses.forEachIndexed { col, (m, mx) ->
                val cx = 190 + col * 380
                val cy = 125 + row * 250
                for (q in Projection.project(faces, m, mx)) {
                    val pts = q.xs.indices.joinToString(" ") { "%.1f,%.1f".format(cx + q.xs[it] * unit, cy - q.ys[it] * unit) }
                    val k = 0.28 + 0.72 * q.light
                    fun ch(a: Int, b: Int) = (a + (b - a) * k).toInt()
                    val fill = "rgb(${ch(0x2E, 0xEC)},${ch(0x34, 0xE6)},${ch(0x40, 0xDA)})"
                    sb.append("<polygon points='$pts' fill='$fill' stroke='#0E1013' stroke-width='3' stroke-linejoin='round'/>")
                }
            }
            sb.append("<text x='380' y='${245 + row * 250}' fill='#A39D91' font-size='16' text-anchor='middle'>${if (t.mirror) "mirror" else "same"}</text>")
        }
        sb.append("</svg>")
        File("build").mkdirs()
        File("build/rotation-preview.svg").writeText(sb.toString())
    }
}
