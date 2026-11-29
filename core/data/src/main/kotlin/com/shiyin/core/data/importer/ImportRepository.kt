package com.shiyin.core.data.importer

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.shiyin.core.common.AppDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class ImportedTrack(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
)

enum class ImportError {
    NOT_AUDIO,
    EMPTY_FILE,
    TOO_LARGE,
    NO_PERMISSION,
    FAILED,
}

class ImportException(val error: ImportError, message: String) : Exception(message)

interface ImportRepository {
    /** 把用户选中的音频「上传」进本机媒体库，成功后曲库会自动刷新。 */
    suspend fun importAudio(uri: Uri): Result<ImportedTrack>
}

/**
 * 文件导入（上传到本机媒体库）。
 *
 * 为什么写 MediaStore 而不是拷进应用私有目录：
 * 曲库的唯一真源是 MediaStore（ADR-0002），写进媒体库后 ContentObserver 立刻感知，
 * 不需要给曲库再加第二个数据源。
 *
 * 权限：
 * - Android 10+ 写入自己创建的媒体条目不需要存储权限；
 * - Android 9 及以下需要 WRITE_EXTERNAL_STORAGE（清单里已声明 maxSdkVersion=28）。
 */
@Singleton
class DefaultImportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) : ImportRepository {

    override suspend fun importAudio(uri: Uri): Result<ImportedTrack> =
        withContext(dispatchers.io) {
            runCatching { copyIntoLibrary(uri) }.fold(
                onSuccess = { Result.success(it) },
                onFailure = { throwable ->
                    Result.failure(
                        if (throwable is ImportException) {
                            throwable
                        } else {
                            ImportException(
                                ImportError.FAILED,
                                "导入失败：${throwable.message ?: "无法读取所选文件"}",
                            )
                        },
                    )
                },
            )
        }

    private fun copyIntoLibrary(uri: Uri): ImportedTrack {
        val resolver = context.contentResolver
        val meta = queryMeta(uri)
        val mime = resolver.getType(uri) ?: guessMime(meta.name)

        ImportValidator.error(mime, meta.size)?.let { error ->
            throw ImportException(
                error,
                when (error) {
                    ImportError.NOT_AUDIO -> "只支持音频文件"
                    ImportError.EMPTY_FILE -> "文件为空或无法读取大小"
                    ImportError.TOO_LARGE -> "文件超过 ${ImportValidator.MAX_BYTES / 1024 / 1024}MB，请先压缩或换一首"
                    else -> "无法导入所选文件"
                },
            )
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                copyToMediaStore(uri, meta.name, mime)
            } else {
                copyToPublicMusic(uri, meta.name, mime)
            }
        } catch (error: SecurityException) {
            throw ImportException(ImportError.NO_PERMISSION, "没有写入媒体库的权限")
        }
    }

    private fun copyToMediaStore(uri: Uri, name: String, mime: String): ImportedTrack {
        val resolver = context.contentResolver
        val finalName = uniqueName(name)
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, finalName)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$FOLDER")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }

        val target = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw ImportException(ImportError.FAILED, "无法在媒体库中创建条目")

        try {
            val input = resolver.openInputStream(uri)
                ?: throw ImportException(ImportError.FAILED, "无法读取所选文件")
            val output = resolver.openOutputStream(target)
                ?: throw ImportException(ImportError.FAILED, "无法写入媒体库")

            val copiedBytes = input.use { source -> output.use { sink -> source.copyTo(sink) } }

            // 只有落盘完成才把 IS_PENDING 清零，避免曲库扫到半截文件。
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(target, values, null, null)

            return ImportedTrack(uri = target, displayName = finalName, sizeBytes = copiedBytes)
        } catch (error: Exception) {
            resolver.delete(target, null, null)
            throw error
        }
    }

    @Suppress("DEPRECATION")
    private fun copyToPublicMusic(uri: Uri, name: String, mime: String): ImportedTrack {
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            FOLDER,
        )
        if (!directory.exists() && !directory.mkdirs()) {
            throw ImportException(ImportError.FAILED, "无法创建目录")
        }

        val file = File(directory, uniqueName(name))
        val input = context.contentResolver.openInputStream(uri)
            ?: throw ImportException(ImportError.FAILED, "无法读取所选文件")

        input.use { source -> file.outputStream().use { sink -> source.copyTo(sink) } }
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)

        return ImportedTrack(uri = Uri.fromFile(file), displayName = file.name, sizeBytes = file.length())
    }

    private fun queryMeta(uri: Uri): FileMeta {
        var name = "imported-${System.currentTimeMillis()}.mp3"
        var size = 0L

        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }

        return FileMeta(name = name, size = size)
    }

    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "flac" -> "audio/flac"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    /** 同名不覆盖：追加 ` (2)`、` (3)`…，与系统文件管理器的行为一致。 */
    private fun uniqueName(name: String): String {
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            FOLDER,
        )
        if (!directory.exists()) return name

        val stem = name.substringBeforeLast('.', name)
        val extension = name.substringAfterLast('.', "")
        var candidate = name
        var index = 2
        while (File(directory, candidate).exists()) {
            candidate = if (extension.isEmpty()) "$stem ($index)" else "$stem ($index).$extension"
            index++
        }
        return candidate
    }

    private data class FileMeta(val name: String, val size: Long)

    private companion object {
        const val FOLDER = "Shiyin"
    }
}
