package com.aevyra.music

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONArray
import org.json.JSONObject

data class Song(val uri: String, val title: String, val artist: String = "", val album: String = "", val folder: String = "", val duration: Long = 0) {
    fun item() = MediaItem.Builder().setMediaId(uri).setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(uri)).build())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build()).build()
}
class Library(private val context: Context) {
    private val resolver = context.contentResolver
    val prefs = context.getSharedPreferences("music", Context.MODE_PRIVATE)
    fun scan(): List<Song> {
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf("_id", "title", "artist", "album", "relative_path", "duration", "_display_name")
        val songs = mutableListOf<Song>()
        resolver.query(base, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                fun str(i: Int) = c.getString(i).orEmpty().takeUnless { it == "<unknown>" }.orEmpty()
                songs += Song(ContentUris.withAppendedId(base,c.getLong(0)).toString(),str(1).ifBlank { str(6) },str(2),str(3),str(4).trimEnd('/'),c.getLong(5))
            }
        }
        return songs.sortedBy { it.title.lowercase() }
    }
    fun tree(uri: String) = DocumentFile.fromTreeUri(context, Uri.parse(uri)) ?: error("Carpeta no disponible")
    fun folderEntries(root: String, path: List<String>): Pair<List<String>,List<Song>> {
        var folder = tree(root)
        for (name in path) folder = folder.findFile(name)?.takeIf { it.isDirectory } ?: error("Carpeta no encontrada")
        val children = folder.listFiles()
        val dirs = children.filter { it.isDirectory }.mapNotNull { it.name }.sortedBy { it.lowercase() }
        val songs = children.filter { it.isFile && (it.type?.startsWith("audio/") == true || it.name.orEmpty().substringAfterLast('.').lowercase() in setOf("mp3","wav","flac","aac","ogg","m4a","opus","amr","wma","aiff")) }
            .map { Song(it.uri.toString(), it.name.orEmpty(), folder = path.joinToString("/")) }.sortedBy { it.title.lowercase() }
        return dirs to songs
    }
    fun createFolder(root: String, path: List<String>, name: String) {
        require(name.isNotBlank() && name !in listOf(".","..") && '/' !in name && '\\' !in name) { "Nombre inválido" }
        var dir = tree(root)
        for (part in path) dir = dir.findFile(part)?.takeIf { it.isDirectory } ?: error("Carpeta no encontrada")
        check(dir.findFile(name) == null) { "Ya existe ese nombre" }
        checkNotNull(dir.createDirectory(name)) { "No se pudo crear la carpeta" }
    }
    // Keep metadata for files explicitly discovered with the folder picker, so lists survive navigation.
    fun rememberedSongs(): List<Song> = runCatching {
        val arr = JSONArray(prefs.getString("known_files", "[]") ?: "[]")
        (0 until arr.length()).map { arr.getJSONObject(it) }.map {
            Song(it.getString("uri"),it.optString("title"),it.optString("artist"),it.optString("album"),it.optString("folder"),it.optLong("duration"))
        }
    }.getOrDefault(emptyList())
    fun rememberSongs(items: List<Song>) {
        val merged = (rememberedSongs()+items).associateBy { it.uri }.values
        val arr = JSONArray(); merged.forEach { arr.put(JSONObject().put("uri",it.uri).put("title",it.title).put("artist",it.artist).put("album",it.album).put("folder",it.folder).put("duration",it.duration)) }
        prefs.edit().putString("known_files",arr.toString()).apply()
    }
    fun favorites() = prefs.getStringSet("favorites", emptySet()).orEmpty().toSet()
    fun saveFavorites(items: Set<String>) { prefs.edit().putStringSet("favorites",items.toSet()).apply() }
    fun playlists(): Map<String, List<String>> = runCatching {
        val obj = JSONObject(prefs.getString("playlists", "{}") ?: "{}")
        obj.keys().asSequence().associateWith { key -> obj.getJSONArray(key).let { arr -> (0 until arr.length()).map { arr.getString(it) } } }
    }.getOrDefault(emptyMap())
    fun savePlaylists(value: Map<String,List<String>>) {
        val obj = JSONObject(); value.forEach { (key, items) -> obj.put(key,JSONArray(items)) }
        prefs.edit().putString("playlists",obj.toString()).apply()
    }
}
