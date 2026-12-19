package com.mgss.haunteddorm.ui.gl3d

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private const val EPSILON = 1e-6f
internal const val DEG_TO_RAD = 0.01745329252f

/** Right-handed Y-up world. Grid (x, y) covers [x, x+1] × [y, y+1] in XZ. */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(factor: Float) = Vec3(x * factor, y * factor, z * factor)
    fun dot(other: Vec3) = x * other.x + y * other.y + z * other.z
    fun cross(other: Vec3) = Vec3(
        y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x
    )
    fun length() = sqrt(dot(this))
    fun normalized(): Vec3 {
        val magnitude = length()
        return if (magnitude.isFinite() && magnitude > EPSILON) this * (1f / magnitude) else ZERO
    }
    fun isFinite() = x.isFinite() && y.isFinite() && z.isFinite()

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UP = Vec3(0f, 1f, 0f)
    }
}

data class ScreenPoint3D(val x: Float, val y: Float, val depth: Float)

/** Immutable column-major matrix, compatible with OpenGL. */
class Mat4 private constructor(private val elements: FloatArray) {
    operator fun get(index: Int) = elements[index]
    fun toFloatArray() = elements.copyOf()
    internal fun rawElements() = elements

    operator fun times(other: Mat4) = multiply(other)

    fun multiply(other: Mat4): Mat4 {
        val result = FloatArray(16)
        for (column in 0..3) for (row in 0..3) {
            var sum = 0f
            for (i in 0..3) sum += this[i * 4 + row] * other[column * 4 + i]
            result[column * 4 + row] = sum
        }
        return if (result.all { it.isFinite() }) Mat4(result) else identity()
    }

    fun invert(): Mat4? {
        val rows = Array(4) { row ->
            DoubleArray(8) { column ->
                if (column < 4) this[column * 4 + row].toDouble() else if (column - 4 == row) 1.0 else 0.0
            }
        }
        for (column in 0..3) {
            val pivot = (column..3).maxBy { abs(rows[it][column]) }
            val divisor = rows[pivot][column]
            if (!divisor.isFinite() || abs(divisor) <= EPSILON) return null
            val current = rows[column]
            rows[column] = rows[pivot]
            rows[pivot] = current
            for (i in 0..7) rows[column][i] /= divisor
            for (row in 0..3) {
                if (row == column) continue
                val factor = rows[row][column]
                for (i in 0..7) rows[row][i] -= factor * rows[column][i]
            }
        }
        val result = FloatArray(16) { rows[it % 4][4 + it / 4].toFloat() }
        return if (result.all { it.isFinite() }) Mat4(result) else null
    }

    fun transformPoint(point: Vec3): Vec3? = transform(point, false)

    private fun transform(point: Vec3, frontOnly: Boolean): Vec3? {
        fun component(row: Int) = this[row] * point.x + this[row + 4] * point.y +
            this[row + 8] * point.z + this[row + 12]

        val w = component(3)
        if (!w.isFinite() || abs(w) <= EPSILON || (frontOnly && w < 0f)) return null
        return Vec3(component(0) / w, component(1) / w, component(2) / w).takeIf { it.isFinite() }
    }

    fun projectToScreen(point: Vec3, viewW: Float, viewH: Float): ScreenPoint3D? {
        if (!validViewport(viewW, viewH)) return null
        val ndc = transform(point, true) ?: return null
        if (ndc.z !in -1f..1f) return null
        val x = (ndc.x + 1f) * 0.5f * viewW
        val y = (1f - ndc.y) * 0.5f * viewH
        return if (x.isFinite() && y.isFinite()) ScreenPoint3D(x, y, ndc.z) else null
    }

    companion object {
        fun identity() = scale(1f, 1f, 1f)

        fun perspective(fovYDeg: Float, aspect: Float, near: Float, far: Float): Mat4 {
            if (fovYDeg !in 1f..179f || !aspect.isFinite() || aspect <= EPSILON ||
                !near.isFinite() || near <= EPSILON || !far.isFinite() || far - near <= EPSILON
            ) return identity()
            val f = 1f / tan(fovYDeg * DEG_TO_RAD * 0.5f)
            val depth = near - far
            val values = floatArrayOf(
                f / aspect, 0f, 0f, 0f, 0f, f, 0f, 0f,
                0f, 0f, (far + near) / depth, -1f, 0f, 0f, 2f * far * near / depth, 0f
            )
            return if (values.all { it.isFinite() }) Mat4(values) else identity()
        }

        fun lookAt(eye: Vec3, target: Vec3, up: Vec3 = Vec3.UP): Mat4 {
            val forward = (target - eye).normalized()
            if (forward == Vec3.ZERO) return identity()
            var right = forward.cross(up).normalized()
            if (right == Vec3.ZERO) {
                val alternate = if (abs(forward.y) < 0.9f) Vec3.UP else Vec3(0f, 0f, 1f)
                right = forward.cross(alternate).normalized()
            }
            val vertical = right.cross(forward)
            val values = floatArrayOf(
                right.x, vertical.x, -forward.x, 0f, right.y, vertical.y, -forward.y, 0f,
                right.z, vertical.z, -forward.z, 0f, -right.dot(eye), -vertical.dot(eye), forward.dot(eye), 1f
            )
            return if (values.all { it.isFinite() }) Mat4(values) else identity()
        }

        fun translate(x: Float, y: Float, z: Float): Mat4 {
            val result = identity().elements
            if (x.isFinite() && y.isFinite() && z.isFinite()) {
                result[12] = x
                result[13] = y
                result[14] = z
            }
            return Mat4(result)
        }

        fun scale(x: Float, y: Float, z: Float): Mat4 {
            val result = FloatArray(16)
            result[0] = x.takeIf { it.isFinite() } ?: 1f
            result[5] = y.takeIf { it.isFinite() } ?: 1f
            result[10] = z.takeIf { it.isFinite() } ?: 1f
            result[15] = 1f
            return Mat4(result)
        }

        fun rotateX(degrees: Float): Mat4 {
            val angle = (degrees % 360f).takeIf { it.isFinite() } ?: 0f
            val c = cos(angle * DEG_TO_RAD)
            val s = sin(angle * DEG_TO_RAD)
            return basis(Vec3(1f, 0f, 0f), Vec3(0f, c, s), Vec3(0f, -s, c))
        }

        fun rotateY(degrees: Float): Mat4 {
            val angle = (degrees % 360f).takeIf { it.isFinite() } ?: 0f
            val c = cos(angle * DEG_TO_RAD)
            val s = sin(angle * DEG_TO_RAD)
            return basis(Vec3(c, 0f, -s), Vec3.UP, Vec3(s, 0f, c))
        }

        internal fun basis(x: Vec3, y: Vec3, z: Vec3) = Mat4(floatArrayOf(
            x.x, x.y, x.z, 0f, y.x, y.y, y.z, 0f, z.x, z.y, z.z, 0f, 0f, 0f, 0f, 1f
        ))

        fun writeTransform(
            tx: Float, ty: Float, tz: Float,
            sx: Float, sy: Float, sz: Float,
            yawDeg: Float, out: FloatArray
        ) = writeTransformPose(tx, ty, tz, sx, sy, sz, yawDeg, 0f, 0f, out)

        /** Writes T * Ry(yaw) * Rx(pitch) * Rz(roll) * S into column-major 4x4 array without heap allocation. */
        fun writeTransformPose(
            tx: Float, ty: Float, tz: Float,
            sx: Float, sy: Float, sz: Float,
            yawDeg: Float, pitchDeg: Float, rollDeg: Float,
            out: FloatArray
        ) {
            val yaw = (yawDeg % 360f).takeIf { it.isFinite() } ?: 0f
            val pitch = (pitchDeg % 360f).takeIf { it.isFinite() } ?: 0f
            val roll = (rollDeg % 360f).takeIf { it.isFinite() } ?: 0f
            val cosY = cos(yaw * DEG_TO_RAD); val sinY = sin(yaw * DEG_TO_RAD)
            val cosP = cos(pitch * DEG_TO_RAD); val sinP = sin(pitch * DEG_TO_RAD)
            val cosR = cos(roll * DEG_TO_RAD); val sinR = sin(roll * DEG_TO_RAD)
            out[0] = (cosY * cosR + sinY * sinP * sinR) * sx
            out[1] = cosP * sinR * sx
            out[2] = (-sinY * cosR + cosY * sinP * sinR) * sx
            out[3] = 0f
            out[4] = (-cosY * sinR + sinY * sinP * cosR) * sy
            out[5] = cosP * cosR * sy
            out[6] = (sinY * sinR + cosY * sinP * cosR) * sy
            out[7] = 0f
            out[8] = sinY * cosP * sz
            out[9] = -sinP * sz
            out[10] = cosY * cosP * sz
            out[11] = 0f
            out[12] = if (tx.isFinite()) tx else 0f
            out[13] = if (ty.isFinite()) ty else 0f
            out[14] = if (tz.isFinite()) tz else 0f
            out[15] = 1f
        }

        fun writeMultiply(left: Mat4, right: FloatArray, out: FloatArray) {
            val l = left.elements
            for (col in 0..3) {
                val r0 = right[col * 4]
                val r1 = right[col * 4 + 1]
                val r2 = right[col * 4 + 2]
                val r3 = right[col * 4 + 3]
                val base = col * 4
                out[base] = l[0] * r0 + l[4] * r1 + l[8] * r2 + l[12] * r3
                out[base + 1] = l[1] * r0 + l[5] * r1 + l[9] * r2 + l[13] * r3
                out[base + 2] = l[2] * r0 + l[6] * r1 + l[10] * r2 + l[14] * r3
                out[base + 3] = l[3] * r0 + l[7] * r1 + l[11] * r2 + l[15] * r3
            }
        }

        /** Writes transpose(inverse(upper3x3(model))) into column-major 3x3 array without heap allocation. */
        fun writeNormalMat3(model: FloatArray, out9: FloatArray) {
            val a00 = model[0]; val a10 = model[1]; val a20 = model[2]
            val a01 = model[4]; val a11 = model[5]; val a21 = model[6]
            val a02 = model[8]; val a12 = model[9]; val a22 = model[10]

            val c00 = a11 * a22 - a12 * a21
            val c01 = -(a10 * a22 - a12 * a20)
            val c02 = a10 * a21 - a11 * a20
            val det = a00 * c00 + a01 * c01 + a02 * c02
            if (!det.isFinite() || abs(det) <= EPSILON) {
                out9[0] = 1f; out9[1] = 0f; out9[2] = 0f
                out9[3] = 0f; out9[4] = 1f; out9[5] = 0f
                out9[6] = 0f; out9[7] = 0f; out9[8] = 1f
                return
            }
            val invDet = 1f / det
            // Column-major (A^-1)^T = cofactor C / det, so column c holds [C_0c, C_1c, C_2c] / det
            out9[0] = c00 * invDet
            out9[1] = -(a01 * a22 - a02 * a21) * invDet
            out9[2] = (a01 * a12 - a02 * a11) * invDet
            out9[3] = c01 * invDet
            out9[4] = (a00 * a22 - a02 * a20) * invDet
            out9[5] = -(a00 * a12 - a02 * a10) * invDet
            out9[6] = c02 * invDet
            out9[7] = -(a00 * a21 - a01 * a20) * invDet
            out9[8] = (a00 * a11 - a01 * a10) * invDet
        }
    }
}

class Frustum3D private constructor(private val planes: FloatArray) {
    fun isSphereVisible(center: Vec3, radius: Float): Boolean {
        if (!center.isFinite() || !radius.isFinite() || radius < 0f) return false
        for (i in 0 until 6) {
            val o = i * 4
            val dist = planes[o] * center.x + planes[o + 1] * center.y + planes[o + 2] * center.z + planes[o + 3]
            if (dist < -radius) return false
        }
        return true
    }

    companion object {
        fun fromViewProjection(vp: Mat4): Frustum3D {
            val m = vp.rawElements()
            val planes = FloatArray(24)
            fun setPlane(index: Int, a: Float, b: Float, c: Float, d: Float) {
                val len = sqrt(a * a + b * b + c * c)
                val inv = if (len.isFinite() && len > EPSILON) 1f / len else 0f
                val o = index * 4
                planes[o] = a * inv
                planes[o + 1] = b * inv
                planes[o + 2] = c * inv
                planes[o + 3] = d * inv
            }
            setPlane(0, m[3] + m[0], m[7] + m[4], m[11] + m[8], m[15] + m[12])   // Left
            setPlane(1, m[3] - m[0], m[7] - m[4], m[11] - m[8], m[15] - m[12])   // Right
            setPlane(2, m[3] + m[1], m[7] + m[5], m[11] + m[9], m[15] + m[13])   // Bottom
            setPlane(3, m[3] - m[1], m[7] - m[5], m[11] - m[9], m[15] - m[13])   // Top
            setPlane(4, m[3] + m[2], m[7] + m[6], m[11] + m[10], m[15] + m[14])  // Near
            setPlane(5, m[3] - m[2], m[7] - m[6], m[11] - m[10], m[15] - m[14])  // Far
            return Frustum3D(planes)
        }
    }
}

data class Ray3D(val origin: Vec3, val direction: Vec3) {
    fun intersectGroundPlane(y: Float = 0f): Vec3? {
        if (!direction.isFinite() || abs(direction.y) <= EPSILON) return null
        val t = (y - origin.y) / direction.y
        if (!t.isFinite() || t < 0f) return null
        val hit = origin + direction * t
        return Vec3(hit.x, y, hit.z).takeIf { it.isFinite() }
    }

    fun intersectAabb(min: Vec3, max: Vec3): Vec3? {
        if (!origin.isFinite() || !direction.isFinite() || !min.isFinite() || !max.isFinite()) return null
        if (direction.length() <= EPSILON) return null
        var start = 0f
        var end = Float.MAX_VALUE
        fun slab(o: Float, d: Float, low: Float, high: Float): Boolean {
            if (low > high) return false
            if (abs(d) <= EPSILON) return o in low..high
            val a = (low - o) / d
            val b = (high - o) / d
            if (!a.isFinite() || !b.isFinite()) return false
            start = maxOf(start, minOf(a, b))
            end = minOf(end, maxOf(a, b))
            return start <= end
        }
        if (!slab(origin.x, direction.x, min.x, max.x) ||
            !slab(origin.y, direction.y, min.y, max.y) ||
            !slab(origin.z, direction.z, min.z, max.z)
        ) return null
        return (origin + direction * start).takeIf { it.isFinite() }
    }

    companion object {
        fun screenToRay(screenX: Float, screenY: Float, viewW: Float, viewH: Float, invViewProj: Mat4): Ray3D? {
            if (!validViewport(viewW, viewH)) return null
            val x = screenX / viewW * 2f - 1f
            val y = 1f - screenY / viewH * 2f
            val near = invViewProj.transformPoint(Vec3(x, y, -1f)) ?: return null
            val far = invViewProj.transformPoint(Vec3(x, y, 1f)) ?: return null
            val direction = (far - near).normalized()
            return if (direction == Vec3.ZERO) null else Ray3D(near, direction)
        }
    }
}

internal fun validViewport(width: Float, height: Float) =
    width.isFinite() && height.isFinite() && width > EPSILON && height > EPSILON
