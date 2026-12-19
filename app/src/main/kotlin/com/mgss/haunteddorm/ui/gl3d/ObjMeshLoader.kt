package com.mgss.haunteddorm.ui.gl3d

data class MeshRange3D(val firstVertex: Int, val vertexCount: Int)

class ParsedObjMesh internal constructor(
    val vertices: FloatArray,
    val minBounds: Vec3,
    val maxBounds: Vec3,
    val materialRanges: Map<String, List<MeshRange3D>> = emptyMap(),
    val albedo: String? = null
) {
    val vertexCount get() = vertices.size / FLOATS_PER_VERTEX
    val triangleCount get() = vertexCount / 3

    companion object {
        const val FLOATS_PER_VERTEX = 13
    }
}

internal data class MeshColor(
    val r: Float = 1f, val g: Float = 1f, val b: Float = 1f, val a: Float = 1f, val emit: Float = 0f
)

internal class MeshWriter {
    private var data = FloatArray(256)
    private var size = 0
    private var min = Vec3(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
    private var max = Vec3(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
    val vertexCount get() = size / ParsedObjMesh.FLOATS_PER_VERTEX

    fun vertex(p: Vec3, n: Vec3, u: Float, v: Float, color: MeshColor) {
        if (size + ParsedObjMesh.FLOATS_PER_VERTEX > data.size) data = data.copyOf(data.size * 2)
        data[size++] = p.x
        data[size++] = p.y
        data[size++] = p.z
        data[size++] = n.x
        data[size++] = n.y
        data[size++] = n.z
        data[size++] = u
        data[size++] = v
        data[size++] = color.r
        data[size++] = color.g
        data[size++] = color.b
        data[size++] = color.a
        data[size++] = color.emit
        min = Vec3(minOf(min.x, p.x), minOf(min.y, p.y), minOf(min.z, p.z))
        max = Vec3(maxOf(max.x, p.x), maxOf(max.y, p.y), maxOf(max.z, p.z))
    }

    /** UVs name the corners explicitly, with v=0 at the top of an Android bitmap. */
    fun quad(
        a: Vec3, b: Vec3, c: Vec3, d: Vec3,
        normal: Vec3, color: MeshColor = MeshColor(),
        u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f
    ) {
        vertex(a, normal, u0, v0, color)
        vertex(b, normal, u1, v0, color)
        vertex(c, normal, u1, v1, color)
        vertex(a, normal, u0, v0, color)
        vertex(c, normal, u1, v1, color)
        vertex(d, normal, u0, v1, color)
    }

    fun finish(ranges: Map<String, List<MeshRange3D>> = emptyMap(), albedo: String? = null) =
        ParsedObjMesh(data.copyOf(size), if (size == 0) Vec3.ZERO else min, if (size == 0) Vec3.ZERO else max, ranges, albedo)
}

object ObjMeshLoader {
    private val whitespace = Regex("\\s+")
    private data class Corner(val position: Vec3, val uv: Pair<Float, Float>, val normal: Vec3?)
    private val defaultColor = MeshColor(0.68f, 0.66f, 0.75f)

    fun parse(objText: String, mtlText: String?): ParsedObjMesh {
        val materials = parseMaterials(mtlText)
        // Mobile exports share one atlas across all moving material groups.
        val maps = mtlText.orEmpty().lineSequence().map(::fields)
            .filter { it.firstOrNull() == "map_Kd" }.map { it[1] }.toSet()
        require(maps.size <= 1) { "Expected one albedo atlas per OBJ" }
        val albedo = maps.singleOrNull()?.also { require(it.matches(Regex("[A-Za-z0-9_-]+[.]png"))) }
        val positions = mutableListOf<Vec3>()
        val uvs = mutableListOf<Pair<Float, Float>>()
        val normals = mutableListOf<Vec3>()
        val writer = MeshWriter()
        val ranges = linkedMapOf<String, MutableList<MeshRange3D>>()
        var material = ""
        var materialStart = 0

        fun finishRange() {
            val count = writer.vertexCount - materialStart
            if (count > 0) ranges.getOrPut(material) { mutableListOf() }.add(MeshRange3D(materialStart, count))
            materialStart = writer.vertexCount
        }

        for (line in objText.lineSequence()) {
            val parts = fields(line)
            when (parts.firstOrNull()) {
                "v" -> positions.add(vector(parts))
                "vt" -> uvs.add(number(parts[1]) to (parts.getOrNull(2)?.let(::number) ?: 0f))
                "vn" -> normals.add(vector(parts).normalized())
                "usemtl" -> {
                    finishRange()
                    material = parts.drop(1).joinToString(" ")
                    require(mtlText == null || material in materials) { "Missing OBJ material: $material" }
                }
                "f" -> {
                    require(parts.size >= 4) { "An OBJ face needs at least three vertices" }
                    val corners = parts.drop(1).map { field ->
                        val indices = field.split('/')
                        require(indices.size <= 3) { "Invalid OBJ face corner: $field" }
                        val uv = indices.getOrNull(1)?.takeIf { it.isNotEmpty() }
                        val normal = indices.getOrNull(2)?.takeIf { it.isNotEmpty() }
                        Corner(
                            positions[resolve(indices[0], positions.size)],
                            if (uv == null) 0f to 0f else uvs[resolve(uv, uvs.size)],
                            normal?.let { normals[resolve(it, normals.size)] }?.takeUnless { it == Vec3.ZERO }
                        )
                    }
                    val color = materials[material] ?: defaultColor
                    val first = corners.first()
                    for (i in 1 until corners.lastIndex) {
                        val second = corners[i]
                        val third = corners[i + 1]
                        val normal = (second.position - first.position).cross(third.position - first.position)
                            .normalized().takeUnless { it == Vec3.ZERO } ?: Vec3.UP
                        for (corner in listOf(first, second, third)) {
                            writer.vertex(corner.position, corner.normal ?: normal, corner.uv.first, if (albedo == null) corner.uv.second else 1f - corner.uv.second, color)
                        }
                    }
                }
            }
        }
        finishRange()
        require(writer.vertexCount > 0) { "OBJ has no faces" }
        return writer.finish(ranges.mapValues { (_, value) -> value.toList() }, albedo)
    }

    private fun parseMaterials(text: String?): Map<String, MeshColor> {
        if (text == null) return emptyMap()
        val materials = linkedMapOf<String, MeshColor>()
        var name: String? = null
        for (line in text.lineSequence()) {
            val parts = fields(line)
            when (parts.firstOrNull()) {
                "newmtl" -> {
                    val materialName = parts.drop(1).joinToString(" ")
                    require(materialName.isNotBlank()) { "MTL has an unnamed material" }
                    materials[materialName] = defaultColor
                    name = materialName
                }
                "Kd", "Ke", "d" -> {
                    val current = requireNotNull(name) { "MTL property appears before newmtl" }
                    val color = materials.getValue(current)
                    materials[current] = when (parts[0]) {
                        "Kd" -> vector(parts).let { color.copy(r = it.x, g = it.y, b = it.z) }
                        "Ke" -> vector(parts).let { color.copy(emit = maxOf(it.x, it.y, it.z).coerceAtLeast(0f)) }
                        else -> color.copy(a = number(parts.last()).coerceIn(0f, 1f))
                    }
                }
            }
        }
        require(materials.isNotEmpty()) { "MTL has no materials" }
        return materials
    }

    private fun fields(line: String) = line.substringBefore('#').trim().split(whitespace)

    private fun vector(parts: List<String>) = Vec3(number(parts[1]), number(parts[2]), number(parts[3]))

    private fun number(value: String) = value.toFloat().also {
        require(it.isFinite()) { "Non-finite OBJ/MTL value: $value" }
    }

    private fun resolve(value: String, size: Int): Int {
        val raw = value.toInt()
        val resolved = if (raw < 0) size.toLong() + raw else raw.toLong() - 1
        require(resolved >= 0 && resolved < size) { "OBJ index $raw is outside $size entries" }
        return resolved.toInt()
    }
}
