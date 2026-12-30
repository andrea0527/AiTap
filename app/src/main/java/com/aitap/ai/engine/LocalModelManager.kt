package com.aitap.ai.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** Metadata leggibile di un file modello AI locale (`.litertlm`). */
data class LocalModelFile(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val isManaged: Boolean
) {
    val sizeLabel: String get() = LocalModelManager.formatSize(sizeBytes)
}

/**
 * Gestisce i file di modelli AI offline (`.litertlm`) messi dall'utente in una
 * cartella del telefono.
 *
 * Cartella monitorata automaticamente (nessun permesso storage extra):
 * `Android/data/com.aitap/files/models/`
 *
 * Inoltre permette di importare un file da qualsiasi altra cartella (es.
 * Download o Documenti) tramite il selettore di sistema (`OpenDocument`).
 */
object LocalModelManager {

    private const val MODELS_DIR_NAME = "models"
    private const val SUPPORTED_EXTENSION = ".litertlm"
    private const val BUFFER_SIZE = 1024 * 1024 // 1 MB

    /** Cartella esterna dell'app in cui l'utente può copiare file `.litertlm`. */
    fun getModelsDir(context: Context): File {
        val base = context.getExternalFilesDir(MODELS_DIR_NAME)
            ?: File(context.filesDir, MODELS_DIR_NAME)
        if (!base.exists()) {
            base.mkdirs()
        }
        return base
    }

    /** Percorso leggibile da mostrare all'utente nella UI. */
    fun displayFolderPath(context: Context): String {
        val dir = getModelsDir(context)
        val abs = dir.absolutePath
        val idx = abs.indexOf("Android/data/")
        return if (idx >= 0) abs.substring(idx) else abs
    }

    /** Elenca tutti i modelli `.litertlm` trovati nella cartella dell'app. */
    suspend fun listModels(context: Context): List<LocalModelFile> = withContext(Dispatchers.IO) {
        val dir = getModelsDir(context)
        dir.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.name.endsWith(SUPPORTED_EXTENSION, ignoreCase = true) && it.length() > 0L }
            ?.sortedByDescending { it.lastModified() }
            ?.map {
                LocalModelFile(
                    name = it.name,
                    path = it.absolutePath,
                    sizeBytes = it.length(),
                    isManaged = true
                )
            }
            ?.toList()
            ?: emptyList()
    }

    /**
     * Risolve il percorso del modello attivo: preferisce quello salvato se
     * ancora presente e leggibile, altrimenti sceglie il primo `.litertlm`
     * trovato nella cartella `models/`.
     */
    suspend fun resolveModelPath(context: Context, configuredPath: String?): String? =
        withContext(Dispatchers.IO) {
            if (!configuredPath.isNullOrBlank()) {
                val file = File(configuredPath)
                if (file.isFile && file.canRead() && file.length() > 0L) {
                    return@withContext file.absolutePath
                }
            }
            listModels(context).firstOrNull()?.path
        }

    /**
     * Importa un file modello scelto tramite `OpenDocument` nella cartella
     * `models/` dell'app in streaming, con callback di avanzamento.
     */
    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<LocalModelFile> = withContext(Dispatchers.IO) {
        runCatching {
            val (rawName, totalSize) = queryDisplayNameAndSize(context, uri)
            val safeName = sanitizeFileName(rawName)
            require(safeName.endsWith(SUPPORTED_EXTENSION, ignoreCase = true)) {
                "Formato non supportato: scegli un file $SUPPORTED_EXTENSION (trovato: $rawName)"
            }

            val dir = getModelsDir(context)
            val target = File(dir, safeName)
            val temp = File(dir, "$safeName.importing")
            if (temp.exists()) temp.delete()

            val resolver = context.contentResolver
            var copied = 0L
            try {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var lastReport = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (copied - lastReport >= 4L * 1024L * 1024L || (totalSize > 0 && copied >= totalSize)) {
                                onProgress(copied, totalSize)
                                lastReport = copied
                            }
                        }
                        output.flush()
                    }
                } ?: error("Impossibile aprire il file selezionato.")

                if (copied <= 0L) error("Il file selezionato è vuoto.")
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                onProgress(copied, maxOf(totalSize, copied))
                Timber.i("LocalModelManager: modello importato in %s (%d bytes)", target.absolutePath, copied)
                LocalModelFile(
                    name = target.name,
                    path = target.absolutePath,
                    sizeBytes = target.length(),
                    isManaged = true
                )
            } catch (e: Throwable) {
                runCatching { temp.delete() }
                throw e
            }
        }
    }

    /** Elimina un modello gestito nella cartella `models/` dell'app. */
    suspend fun deleteManagedModel(context: Context, path: String): Boolean = withContext(Dispatchers.IO) {
        val dir = getModelsDir(context).canonicalFile
        val file = File(path).canonicalFile
        if (file.parentFile == dir && file.exists()) {
            file.delete()
        } else {
            false
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.ITALIAN, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.ITALIAN, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.ITALIAN, "%.2f GB", gb)
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size = -1L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "modello$SUPPORTED_EXTENSION"
        return (name?.takeIf { it.isNotBlank() } ?: fallbackName) to size
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "modello$SUPPORTED_EXTENSION" }
    }
}
