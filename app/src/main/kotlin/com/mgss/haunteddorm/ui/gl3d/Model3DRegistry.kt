package com.mgss.haunteddorm.ui.gl3d

import com.mgss.haunteddorm.game.model.BuildingType
import org.json.JSONObject

enum class RenderMode3D(val key: String) {
    STANDEE("hd2d_standee"), BED("hd2d_bed"), DOOR("hd2d_door"), PEDESTAL("hd2d_pedestal"), OBJ("obj_mesh")
}

data class BaseMesh3D(
    val obj: String, val mtl: String, val vertices: Int, val triangles: Int,
    val minBounds: Vec3, val maxBounds: Vec3
)

data class Model3D(
    val key: String, val displayName: String, val category: String, val renderMode: RenderMode3D,
    val spriteRes: String?, val meshObj: String?, val overrideObj: String?,
    val scale: Float, val heightOffset: Float, val rotatesToTarget: Boolean
)

data class ManifestData(
    val schemaVersion: Int,
    val textures: Map<String, String>,
    val baseMeshes: Map<String, BaseMesh3D>,
    val models: Map<String, Model3D>
)

data class ResolvedModel3D(val config: Model3D, val mesh: ParsedObjMesh?, val isOverride: Boolean)

class Model3DRegistry(
    val manifest: ManifestData,
    private val readText: (String) -> String,
    private val warn: (String, Throwable) -> Unit = { _, _ -> }
) {
    private val fallback by lazy { DormSceneMeshBuilder.placeholder() }
    private val meshes = mutableMapOf<String, ParsedObjMesh?>()
    private val configsByObj = manifest.baseMeshes.values.associateBy { it.obj }

    fun baseMesh(key: String): ParsedObjMesh {
        val base = manifest.baseMeshes[key] ?: return fallback
        return loadMesh(base.obj, base.mtl) ?: fallback
    }

    fun resolve(key: String): ResolvedModel3D {
        val config = manifest.models[key] ?: return ResolvedModel3D(
            Model3D(key, key, "", RenderMode3D.OBJ, null, null, null, 1f, 0f, false), fallback, false
        )
        config.overrideObj?.let { path ->
            loadMesh(path, configsByObj[path]?.mtl)?.let { return ResolvedModel3D(config, it, true) }
        }
        val mesh = config.meshObj?.let { loadMesh(it, configsByObj[it]?.mtl) ?: fallback }
            ?: if (config.renderMode == RenderMode3D.STANDEE) null else fallback
        return ResolvedModel3D(config, mesh, false)
    }

    private fun loadMesh(path: String, materialPath: String?): ParsedObjMesh? {
        if (meshes.containsKey(path)) return meshes[path]
        val mesh = try {
            val obj = readText(requireAssetPath(path, ".obj"))
            val referencedMtl = obj.lineSequence().map { it.substringBefore('#').trim() }
                .firstOrNull { it.startsWith("mtllib ") || it.startsWith("mtllib\t") }
                ?.drop(6)?.trim()?.takeIf { it.isNotEmpty() }
            val directory = path.substringBeforeLast('/', "")
            val mtlPath = materialPath ?: referencedMtl?.let { if (directory.isEmpty()) it else "$directory/$it" }
            val mtl = mtlPath?.let { readText(requireAssetPath(it, ".mtl")) }
            ObjMeshLoader.parse(obj, mtl)
        } catch (error: Exception) {
            warn("Cannot load model $path", error)
            null
        }
        meshes[path] = mesh
        return mesh
    }

    companion object {
        fun parseManifest(jsonText: String): ManifestData = parseManifest(jsonText, null)

        internal fun parseManifest(jsonText: String, warn: ((String, Throwable) -> Unit)?): ManifestData {
            val root = JSONObject(jsonText)
            val schema = root.getInt("schemaVersion")
            require(schema == 2 || schema == 3) { "Unsupported 3D manifest schema: $schema" }
            val textures = readEntries(root.getJSONObject("textures"), warn) { map, key ->
                requireAssetPath(map.getString(key), ".png")
            }
            val meshes = readEntries(root.getJSONObject("baseMeshes"), warn) { map, key ->
                val entry = map.getJSONObject(key)
                val bbox = entry.getJSONObject("bbox")
                fun bound(name: String): Vec3 {
                    val a = bbox.getJSONArray(name)
                    return Vec3(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat())
                        .also { require(it.isFinite()) }
                }
                BaseMesh3D(
                    requireAssetPath(entry.getString("obj"), ".obj"),
                    requireAssetPath(entry.getString("mtl"), ".mtl"),
                    entry.getInt("vertices"), entry.getInt("triangles"), bound("min"), bound("max")
                )
            }
            val models = readEntries(root.getJSONObject("models"), warn) { map, key ->
                val entry = map.getJSONObject(key)
                require(entry.getString("key") == key) { "Model key differs from its manifest entry" }
                val mode = RenderMode3D.entries.first { it.key == entry.getString("renderMode") }
                val scale = entry.optDouble("scale", 1.0).toFloat()
                val offset = entry.optDouble("heightOffset", 0.0).toFloat()
                require(scale.isFinite() && scale > 0f && offset.isFinite())
                Model3D(
                    key, entry.getString("displayName"), entry.getString("category"), mode,
                    entry.stringOrNull("spriteRes"), entry.stringOrNull("meshObj"),
                    entry.stringOrNull("overrideObj"), scale, offset, entry.optBoolean("rotatesToTarget")
                )
            }
            return ManifestData(schema, textures, meshes, models)
        }

        private fun JSONObject.stringOrNull(key: String): String? =
            if (isNull(key)) null else getString(key).takeIf { it.isNotBlank() }

        private fun <T> readEntries(
            entries: JSONObject, warn: ((String, Throwable) -> Unit)?,
            parse: (JSONObject, String) -> T
        ): Map<String, T> = buildMap {
            for (key in entries.keys()) {
                try {
                    put(key, parse(entries, key))
                } catch (error: Exception) {
                    if (warn == null) throw error
                    warn("Invalid 3D manifest entry $key", error)
                }
            }
        }

        private fun requireAssetPath(path: String, extension: String): String {
            require(path.endsWith(extension, ignoreCase = true) &&
                path.split('/').all { it.isNotEmpty() && it != "." && it != ".." && '\\' !in it && ':' !in it }
            ) { "Invalid asset path: $path" }
            return path
        }
    }
}

internal val buildingModelKeys = mapOf(
    BuildingType.TURRET to "turret",
    BuildingType.GAME_CONSOLE to "game_console",
    BuildingType.REPAIR_STATION to "repair_station",
    BuildingType.COPPER_MINE to "copper_mine",
    BuildingType.ENERGY_SHIELD to "tech_energy_shield",
    BuildingType.FRIDGE to "tech_fridge",
    BuildingType.TALISMAN_LAUNCHER to "tech_talisman",
    BuildingType.ATM to "tech_atm",
    BuildingType.TRAP_NET to "tech_trap_net",
    BuildingType.THORNS to "tech_thorns",
    BuildingType.GUILLOTINE to "tech_guillotine",
    BuildingType.WATCH_TOWER to "tech_watch_tower",
    BuildingType.PARTICLE_ACCELERATOR to "tech_accelerator",
    BuildingType.HOLY_WATER to "tech_holy_water",
    BuildingType.FROST_TURRET to "tech_frost_turret",
    BuildingType.TESLA_COIL to "tech_tesla_coil",
    BuildingType.GOLD_MAGNET to "tech_gold_magnet",
    BuildingType.EMP_JAMMER to "tech_emp_jammer",
    BuildingType.BARBED_MINE to "tech_barbed_mine"
)
