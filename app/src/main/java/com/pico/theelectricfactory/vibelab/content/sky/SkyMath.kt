package com.pico.theelectricfactory.vibelab.content.sky

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The sky's geometry, in plain Kotlin with no Android or SDK types. Angles in the public API are degrees unless a name says otherwise.
 *
 * Frames
 * - Celestial (the `SkyPivot`'s own frame, and SkySphere.usdc's): Y-up, north celestial pole on
 *   +Y, RA 0h on +X, RA 6h on -Z. A star at (RA, Dec) lies in [skyDirection].
 * - Room (the Stage): Y-up, the user looks down -Z, +X is their right.
 *
 * The pivot's orientation is  Yaw(yaw) · Pitch(pitch) · Base(hemisphere) · Sidereal(θ):
 * - Sidereal(θ): about the celestial pole, like the Earth's turning.
 * - Base(hemisphere): the sky as seen standing on that pole — untouched for the north (north
 *   celestial pole overhead), turned over about +X for the south (south celestial pole overhead).
 *   Either way the pole is vertical, so Sidereal also turns the sky about the room's vertical.
 * - Pitch, then Yaw: the user's own turn of the sky (drag), about the room's +X and then +Y. Yaw is
 *   outermost so it always spins the sky about the room's vertical, however far it is tipped.
 * Never a roll, so the horizon never tilts.
 */

/** Unit or free 3-vector, for the pure math only. */
internal data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)

    fun length() = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3 = length().let { Vec3(x / it, y / it, z / it) }

    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
}

/** Where the star at ([raDeg], [decDeg]) lies, in the celestial frame. */
internal fun skyDirection(raDeg: Double, decDeg: Double): Vec3 {
    val ra = raDeg.toRadians()
    val dec = decDeg.toRadians()
    return Vec3(cos(dec) * cos(ra), sin(dec), -cos(dec) * sin(ra))
}

/** The inverse of [skyDirection]: (RA in 0..360, Dec). */
internal fun raDecOf(direction: Vec3): Pair<Double, Double> {
    val d = direction.normalized()
    val ra = Math.toDegrees(atan2(-d.z, d.x)).let { if (it < 0) it + 360.0 else it }
    return ra to Math.toDegrees(asin(d.y.coerceIn(-1.0, 1.0)))
}

/**
 * A constellation's centre: the mean of its line vertices' directions. Better than the mean of
 * their RA/Dec, which breaks across RA 0h and near the poles.
 */
internal fun centerOf(vertices: List<Pair<Double, Double>>): Pair<Double, Double> {
    var sum = Vec3(0.0, 0.0, 0.0)
    for ((ra, dec) in vertices) sum += skyDirection(ra, dec)
    return raDecOf(sum)
}

/**
 * Which sky the user explores. The sky is shown from that pole ([baseTiltFor]); [latitudeDeg] is
 * a typical observer's, and only decides which constellations are listed ([isListedIn]).
 */
internal enum class Hemisphere(val latitudeDeg: Double) {
    North(40.0),
    South(-35.0),
}

/**
 * Where a constellation lies on the sky itself, as opposed to where it can be seen from: north or
 * south of the celestial equator, or straddling it (centre within [EQUATORIAL_BAND_DEG]).
 */
internal enum class CelestialRegion { Northern, Equatorial, Southern }

internal fun celestialRegionOf(decDeg: Double): CelestialRegion =
    when {
        decDeg > EQUATORIAL_BAND_DEG -> CelestialRegion.Northern
        decDeg < -EQUATORIAL_BAND_DEG -> CelestialRegion.Southern
        else -> CelestialRegion.Equatorial
    }

/** Highest a star at [decDeg] climbs above the horizon, seen from [latitudeDeg]. */
internal fun culminationAltitude(decDeg: Double, latitudeDeg: Double) = 90.0 - abs(decDeg - latitudeDeg)

/**
 * Whether a constellation centred at [decDeg] belongs in [hemisphere]'s list: it climbs at least
 * [MIN_LIST_ALTITUDE] degrees above the horizon there. Equatorial ones are in both lists, as in the
 * real sky.
 */
internal fun isListedIn(decDeg: Double, hemisphere: Hemisphere) =
    culminationAltitude(decDeg, hemisphere.latitudeDeg) >= MIN_LIST_ALTITUDE

/** The four angles of the pivot's orientation, in radians, in the order they are applied. */
internal data class SkyAngles(
    val sidereal: Double,
    val baseTilt: Double,
    val yaw: Double,
    val pitch: Double,
)

/** Base(hemisphere) as a tilt about the room's +X: none for the north, turned over for the south. */
internal fun baseTiltFor(hemisphere: Hemisphere) = if (hemisphere == Hemisphere.North) 0.0 else PI

/**
 * The angles that bring the point (RA [raDeg], Dec [decDeg]) straight in front of the user, about
 * [TARGET_ALTITUDE] degrees up, with the sky shown from [hemisphere]'s pole:
 * - θ turns the sky about the (vertical) pole until the point lies ahead, on −Z;
 * - pitch then raises or lowers it towards the target altitude, never past ±[maxPitchDeg] — with
 *   0 it stays at the height it has on the sky, its declination (negated in the south);
 * - yaw is 0: the user's own turn starts afresh.
 */
internal fun anglesToFace(
    raDeg: Double,
    decDeg: Double,
    hemisphere: Hemisphere,
    maxPitchDeg: Double = MAX_PITCH_DEG,
): SkyAngles {
    val v = skyDirection(raDeg, decDeg)
    // The point's angle about the pole, 0 straight ahead, growing as a positive θ turns it.
    val azimuth = atan2(-v.x, -v.z)
    // Turning over (south) mirrors front and back, so there the point must first go behind.
    val north = hemisphere == Hemisphere.North
    val sidereal = wrapAngle(if (north) -azimuth else PI - azimuth)
    val altitude = if (north) decDeg else -decDeg
    val pitch = (TARGET_ALTITUDE - altitude).coerceIn(-maxPitchDeg, maxPitchDeg).toRadians()
    return SkyAngles(sidereal, baseTiltFor(hemisphere), 0.0, pitch)
}

/**
 * Where the celestial direction [v] ends up in the room under [angles] — the same composition the
 * pivot's quaternion uses, as plain rotations, for checks like "is it in view".
 */
internal fun roomDirection(v: Vec3, angles: SkyAngles): Vec3 =
    rotateY(rotateX(rotateX(rotateY(v, angles.sidereal), angles.baseTilt), angles.pitch), angles.yaw)

/** Right-handed rotation about +X by [a] radians. */
internal fun rotateX(v: Vec3, a: Double) =
    Vec3(v.x, v.y * cos(a) - v.z * sin(a), v.y * sin(a) + v.z * cos(a))

/** Right-handed rotation about +Y by [a] radians. */
internal fun rotateY(v: Vec3, a: Double) =
    Vec3(v.x * cos(a) + v.z * sin(a), v.y, -v.x * sin(a) + v.z * cos(a))

/**
 * A figure's polylines flattened for a 2D drawing, as seen from inside the sphere with north up
 * and east to the left: each point as (x, y) within -1..1 (aspect kept, centred), plus its
 * magnitude. Projected onto the plane tangent at the figure's [center].
 */
internal fun flattenFigure(
    lines: List<List<Triple<Double, Double, Double>>>,
    center: Pair<Double, Double>,
): List<List<Triple<Double, Double, Double>>> {
    val c = skyDirection(center.first, center.second)
    val pole = Vec3(0.0, 1.0, 0.0)
    // East is pole × c; on the sky seen from inside it lies to the viewer's left.
    var east = Vec3(pole.y * c.z - pole.z * c.y, pole.z * c.x - pole.x * c.z, pole.x * c.y - pole.y * c.x)
    if (east.length() < 1e-6) east = Vec3(1.0, 0.0, 0.0)
    east = east.normalized()
    val north = Vec3(c.y * east.z - c.z * east.y, c.z * east.x - c.x * east.z, c.x * east.y - c.y * east.x).normalized()
    val projected =
        lines.map { line ->
            line.map { (ra, dec, mag) ->
                val d = skyDirection(ra, dec)
                Triple(-d.dot(east), d.dot(north), mag)
            }
        }
    val all = projected.flatten()
    val minX = all.minOf { it.first }
    val maxX = all.maxOf { it.first }
    val minY = all.minOf { it.second }
    val maxY = all.maxOf { it.second }
    val half = maxOf(maxX - minX, maxY - minY, 1e-9) / 2.0
    val cx = (minX + maxX) / 2.0
    val cy = (minY + maxY) / 2.0
    return projected.map { line -> line.map { (x, y, m) -> Triple((x - cx) / half, (y - cy) / half, m) } }
}

/** A pixel ([x], [y], from the image's top-left) of a figure illustration, pinned to a star. */
internal data class ArtAnchor(val x: Double, val y: Double, val raDeg: Double, val decDeg: Double)

/**
 * Lays an illustration on the sky by three anchors, the way Stellarium does: the linear map M with
 * M·(x, y, 1) = each anchor star's direction, so pixel (x, y) lies along M·(x, y, 1). The anchors
 * land exactly on their stars, and the rest of the image follows the plane through those three
 * stars, seen from the centre — a gnomonic projection, straight lines staying straight.
 */
internal class ArtProjection(anchors: List<ArtAnchor>) {
    // Columns of P are (x, y, 1) per anchor, columns of D their directions; M = D·P⁻¹.
    private val m: Array<DoubleArray>
    private val inverse: Array<DoubleArray>

    init {
        require(anchors.size == 3) { "An illustration needs exactly 3 anchors, got ${anchors.size}" }
        val p = Array(3) { r -> DoubleArray(3) { c -> doubleArrayOf(anchors[c].x, anchors[c].y, 1.0)[r] } }
        val dirs = anchors.map { skyDirection(it.raDeg, it.decDeg) }
        val d = Array(3) { r -> DoubleArray(3) { c -> doubleArrayOf(dirs[c].x, dirs[c].y, dirs[c].z)[r] } }
        m = multiply(d, invert(p))
        inverse = invert(m)
    }

    /** The unit direction pixel ([x], [y]) is drawn at. */
    fun direction(x: Double, y: Double): Vec3 =
        Vec3(
                m[0][0] * x + m[0][1] * y + m[0][2],
                m[1][0] * x + m[1][1] * y + m[1][2],
                m[2][0] * x + m[2][1] * y + m[2][2],
            )
            .normalized()

    /** The pixel drawn at [direction], or null if it is on the far side of the sky from the image. */
    fun pixelOf(direction: Vec3): Pair<Double, Double>? {
        val q = DoubleArray(3) { r -> inverse[r][0] * direction.x + inverse[r][1] * direction.y + inverse[r][2] * direction.z }
        if (q[2] <= 1e-9) return null
        return q[0] / q[2] to q[1] / q[2]
    }
}

private fun multiply(a: Array<DoubleArray>, b: Array<DoubleArray>) =
    Array(3) { r -> DoubleArray(3) { c -> (0 until 3).sumOf { k -> a[r][k] * b[k][c] } } }

/** 3×3 inverse by cofactors; the anchors must not be collinear. */
private fun invert(a: Array<DoubleArray>): Array<DoubleArray> {
    fun cof(r: Int, c: Int): Double {
        val r1 = (r + 1) % 3
        val r2 = (r + 2) % 3
        val c1 = (c + 1) % 3
        val c2 = (c + 2) % 3
        return a[r1][c1] * a[r2][c2] - a[r1][c2] * a[r2][c1]
    }
    val det = a[0][0] * cof(0, 0) + a[0][1] * cof(0, 1) + a[0][2] * cof(0, 2)
    require(abs(det) > 1e-12) { "Illustration anchors are collinear" }
    return Array(3) { r -> DoubleArray(3) { c -> cof(c, r) / det } }
}

/** [a] radians brought into (−π, π], for shortest-way interpolation. */
internal fun wrapAngle(a: Double): Double {
    var r = a % (2 * PI)
    if (r <= -PI) r += 2 * PI
    if (r > PI) r -= 2 * PI
    return r
}

private fun Double.toRadians() = Math.toRadians(this)

/** How far either side of the celestial equator a constellation's centre counts as equatorial. */
internal const val EQUATORIAL_BAND_DEG = 10.0

/** Degrees above the horizon a constellation must reach to be listed for a hemisphere. */
internal const val MIN_LIST_ALTITUDE = 25.0

/** Degrees above the horizon "Show me" brings a constellation to: lower it to show it lower. */
internal const val TARGET_ALTITUDE = 20.0

/**
 * Furthest "Show me" tips the sky from its pole, in degrees. The drag has no limit, so neither
 * does this in practice: at 90 every listed constellation reaches [TARGET_ALTITUDE] exactly.
 */
internal const val MAX_PITCH_DEG = 90.0
