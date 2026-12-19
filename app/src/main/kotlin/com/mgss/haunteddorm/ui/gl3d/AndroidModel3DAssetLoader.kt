package com.mgss.haunteddorm.ui.gl3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log

class AndroidModel3DAssetLoader(context: Context) {
    private val context = context.applicationContext
    private val assets = this.context.assets

    fun loadRegistry(): Model3DRegistry {
        val manifest = try {
            Model3DRegistry.parseManifest(readText("models/manifest.json"), ::warn)
        } catch (error: Exception) {
            warn("Cannot load 3D manifest", error)
            ManifestData(3, emptyMap(), emptyMap(), emptyMap())
        }
        return Model3DRegistry(manifest, ::readText, ::warn)
    }

    fun loadTexture(path: String): Bitmap? = decode(path) {
        assets.open(path).use { BitmapFactory.decodeStream(it, null, options()) }
    }

    fun loadSprite(name: String): Bitmap? = decode(name) {
        val id = context.resources.getIdentifier(name, "drawable", context.packageName)
        require(id != 0) { "Unknown drawable $name" }
        BitmapFactory.decodeResource(context.resources, id, options())
    }

    private fun readText(path: String) = assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun options() = BitmapFactory.Options().apply {
        inScaled = false
        inPremultiplied = false
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }

    private inline fun decode(name: String, block: () -> Bitmap?): Bitmap? = try {
        requireNotNull(block()) { "Invalid bitmap $name" }
    } catch (error: Exception) {
        warn("Cannot load texture $name", error)
        null
    }

    private fun warn(message: String, cause: Throwable) {
        Log.w("DormGlAssets", message, cause)
    }
}
