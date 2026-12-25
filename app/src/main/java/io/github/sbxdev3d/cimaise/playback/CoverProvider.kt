package io.github.sbxdev3d.cimaise.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import androidx.core.net.toUri
import java.io.FileNotFoundException

/**
 * Gives the covers to the car, which cannot read them from Android by itself. It is closed to other apps
 * but for those that [CatalogueItems.showCoversTo] lets in.
 */
class CoverProvider : ContentProvider() {

    override fun onCreate() = true

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        val album = uri.lastPathSegment?.toLongOrNull()
        if (mode != "r" || album == null) throw FileNotFoundException()
        // Read with the rights of Cimaise, not with those of the app that asks.
        val caller = Binder.clearCallingIdentity()
        return try {
            context?.contentResolver?.openAssetFileDescriptor(albumArt(album), "r")
        } catch (_: RuntimeException) {
            throw FileNotFoundException()
        } finally {
            Binder.restoreCallingIdentity(caller)
        }
    }

    override fun getType(uri: Uri) = "image/*"

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0

    companion object {
        fun all(context: Context): Uri = "content://${context.packageName}.covers/album".toUri()
        fun of(context: Context, albumId: Long): Uri = all(context).buildUpon().appendPath(albumId.toString()).build()
    }
}
