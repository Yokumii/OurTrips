package cn.yokumi.ourtrips.core.data.cache

import cn.yokumi.ourtrips.core.common.IoDispatcher
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * 按 (origin, userId, spaceSlug) 为每个空间缓存一份快照，用于切换空间时先即时渲染、再拉取最新数据。
 */
class SnapshotCache(
    private val baseDirectory: File,
    private val json: Json,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun load(origin: String, userId: String, spaceSlug: String): SpaceSnapshotDTO? =
        withContext(io) {
            val file = snapshotFile(origin, userId, spaceSlug)
            if (!file.isFile) {
                return@withContext null
            }
            try {
                json.decodeFromString<SpaceSnapshotDTO>(file.readText())
            } catch (error: SerializationException) {
                // 缓存损坏时当作没有缓存，等待下一次刷新覆盖。
                null
            }
        }

    suspend fun save(snapshot: SpaceSnapshotDTO, origin: String, userId: String, spaceSlug: String) {
        withContext(io) {
            val file = snapshotFile(origin, userId, spaceSlug)
            file.parentFile?.mkdirs()
            // 先写临时文件再重命名，避免写到一半时留下损坏的缓存。
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeText(json.encodeToString(snapshot))
            if (!temporary.renameTo(file)) {
                file.delete()
                if (!temporary.renameTo(file)) {
                    temporary.delete()
                }
            }
        }
    }

    suspend fun removeSpace(origin: String, userId: String, spaceSlug: String) {
        withContext(io) {
            snapshotFile(origin, userId, spaceSlug).delete()
        }
    }

    suspend fun clearUser(origin: String, userId: String) {
        withContext(io) {
            userDirectory(origin, userId).deleteRecursively()
        }
    }

    suspend fun clearAll() {
        withContext(io) {
            baseDirectory.deleteRecursively()
        }
    }

    private fun snapshotFile(origin: String, userId: String, spaceSlug: String): File =
        File(userDirectory(origin, userId), "${hashed(spaceSlug)}.json")

    private fun userDirectory(origin: String, userId: String): File =
        File(baseDirectory, hashed("$origin::$userId"))

    // 取 SHA-256 的前 16 字节作为目录或文件名，与 iOS 端一致。
    private fun hashed(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.encodeToByteArray())
            .take(16)
            .joinToString("") { "%02x".format(it) }
}
