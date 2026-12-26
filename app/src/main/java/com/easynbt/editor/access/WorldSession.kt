package com.easynbt.editor.access

import android.content.Context
import com.easynbt.core.db.DbKeys
import com.easynbt.core.db.LevelDbDatabase
import com.easynbt.core.db.PlayerDatabase
import com.easynbt.core.inventory.PlayerInventory
import com.easynbt.core.nbt.BedrockNbtCodec
import com.easynbt.core.nbt.NbtCompound
import com.easynbt.core.nbt.NbtList
import com.easynbt.core.nbt.NbtType
import com.easynbt.core.nbt.asDoubleOrNull
import com.easynbt.core.player.PlayerFields
import com.easynbt.core.world.ChunkEditor
import com.easynbt.core.world.ChunkKey
import com.easynbt.core.world.ChunkReader
import com.easynbt.core.world.ChunkTag
import com.easynbt.core.world.LevelDatInfo
import com.easynbt.core.world.WorldFiles
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * An editable working copy of one world.
 *
 * All edits happen in memory on [root]; [save] serializes `~local_player`,
 * creates a timestamped backup of the *pre-edit* snapshot, and only then
 * writes modified LevelDB files back to the original world.
 */
class WorldSession internal constructor(
    private val context: Context,
    val source: WorldSource,
    private val access: WorldAccess,
    val workspace: File,
    val snapshot: File
) : Closeable {

    val db: LevelDbDatabase = LevelDbDatabase.open(File(workspace, WORLD_DB_DIR))
    val playerDb: PlayerDatabase = PlayerDatabase(db)
    val chunkReader: ChunkReader = ChunkReader(db)
    val chunkEditor: ChunkEditor = ChunkEditor(db, chunkReader)

    val rawPlayerBytes: ByteArray = playerDb.readPlayerRaw(DbKeys.LOCAL_PLAYER_NAME)
        ?: run {
            db.close()
            throw WorldAccessException("存档中找不到 ~local_player 玩家数据（可能还未进入过游戏）")
        }

    /** Player key currently being edited (`~local_player`, `player_<uuid>`, ...). */
    var activePlayerKey: String = DbKeys.LOCAL_PLAYER_NAME
        private set

    var root: NbtCompound = BedrockNbtCodec.readCompound(rawPlayerBytes)
        private set
    var inventory: PlayerInventory = PlayerInventory(root)
        private set

    val playerKeys: List<String> = playerDb.listPlayerKeys()
    var worldInfo: LevelDatInfo? = WorldFiles.readLevelDat(workspace)
        private set

    /** World seed from `level.dat`, used by the slime-chunk map layer. */
    val worldSeed: Long get() = worldInfo?.randomSeed ?: 0L

    var dirty: Boolean = false
        private set

    fun markDirty() {
        dirty = true
    }

    /** Switches the editable player to [key]. Returns false when the key is missing. */
    fun switchPlayer(key: String): Boolean {
        if (key == activePlayerKey) return true
        val raw = playerDb.readPlayerRaw(key) ?: return false
        // Keep any in-memory edits to the previous player inside the working copy.
        playerDb.writePlayerRaw(activePlayerKey, BedrockNbtCodec.writeCompound(root))
        activePlayerKey = key
        root = BedrockNbtCodec.readCompound(raw)
        inventory = PlayerInventory(root)
        return true
    }

    /** Current player coordinates from `Pos`, if present. */
    fun currentPosition(): Triple<Double, Double, Double>? {
        val list = root.getList("Pos") ?: return null
        if (list.items.size < 3) return null
        val x = list.items[0].asDoubleOrNull() ?: return null
        val y = list.items[1].asDoubleOrNull() ?: return null
        val z = list.items[2].asDoubleOrNull() ?: return null
        return Triple(x, y, z)
    }

    /** Teleports the active player by editing its `Pos` tag in place. */
    fun teleport(x: Double, y: Double, z: Double): Boolean {
        val ok = PlayerFields.setPosition(root, x, y, z).isSuccess
        if (ok) markDirty()
        return ok
    }

    /** Converts this world into a superflat world with [spec] and regenerates terrain. */
    fun convertToSuperflat(spec: com.easynbt.core.world.FlatWorldSpec): Boolean {
        if (!WorldFiles.applyFlatSpec(workspace, spec)) return false
        val allChunks = chunkReader.listAllChunks()
        chunkEditor.deleteChunks(allChunks)
        val y = spec.layerCount - 64 + 5.0
        teleport(0.0, y, 0.0)
        worldInfo = WorldFiles.readLevelDat(workspace)
        markDirty()
        return true
    }

    /** Rebuilds the inventory view after the active player's NBT was replaced. */
    fun refreshInventory() {
        inventory = PlayerInventory(root)
    }

    /** Re-reads `level.dat` metadata after an external level.dat write. */
    fun refreshWorldInfo() {
        worldInfo = WorldFiles.readLevelDat(workspace)
    }

    /** World spawn point from `level.dat`. */
    fun spawnPoint(): Triple<Int, Int, Int>? = WorldFiles.readSpawnPoint(workspace)

    /** Updates `SpawnX/Y/Z` in `level.dat` (applies on next save). */
    fun setSpawnPoint(x: Int, y: Int, z: Int): Boolean {
        val ok = WorldFiles.writeSpawnPoint(workspace, x, y, z)
        if (ok) {
            worldInfo = WorldFiles.readLevelDat(workspace)
            markDirty()
        }
        return ok
    }

    /** Human-friendly label for a player key. */
    fun playerLabel(key: String): String = when {
        key == DbKeys.LOCAL_PLAYER_NAME -> "本机玩家"
        key.startsWith(DbKeys.PLAYER_SERVER_PREFIX) -> "服务器 · " + shortId(key, DbKeys.PLAYER_SERVER_PREFIX)
        key.startsWith(DbKeys.PLAYER_PREFIX) -> "玩家 · " + shortId(key, DbKeys.PLAYER_PREFIX)
        else -> key
    }

    private fun shortId(key: String, prefix: String): String {
        val id = key.removePrefix(prefix)
        return if (id.length > 8) id.take(8) + "…" else id
    }

    /** Low-level write used by the BTR-style raw editor for arbitrary LevelDB keys. */
    fun writeRawDbKey(key: ByteArray, value: ByteArray) {
        db.put(key, value)
        db.sync()
        markDirty()
    }

    /** Writes entities back to a chunk column (stored as a TAG_List of compounds). */
    fun writeEntities(chunkX: Int, chunkZ: Int, dimension: Int, entities: List<NbtCompound>) {
        val list = NbtList(NbtType.COMPOUND, entities.toMutableList())
        db.put(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.ENTITY), BedrockNbtCodec.write(list, ""))
        db.sync()
        markDirty()
    }

    /** Writes block entities back to a chunk column (back-to-back root compounds). */
    fun writeBlockEntities(chunkX: Int, chunkZ: Int, dimension: Int, entities: List<NbtCompound>) {
        val out = ByteArrayOutputStream()
        for (e in entities) out.write(BedrockNbtCodec.write(e, ""))
        db.put(ChunkKey.encode(chunkX, chunkZ, dimension, ChunkTag.BLOCK_ENTITY), out.toByteArray())
        db.sync()
        markDirty()
    }

    /**
     * Persists the in-memory player NBT and writes the world back safely.
     * The working-copy database stays open so a failed write-back can be
     * retried without losing the in-memory edits.
     */
    suspend fun save(): File {
        val encoded = BedrockNbtCodec.writeCompound(root)
        playerDb.writePlayerRaw(activePlayerKey, encoded)

        val backup = createBackup()
        access.writeBack(source, workspace)
        dirty = false
        return backup
    }

    private fun createBackup(): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = source.displayName.replace(Regex("[^\\w\\-一-龥]+"), "_").take(48)
        val parent = File(context.filesDir, "backups")
        var backup = File(parent, "${stamp}_${safeName}")
        var suffix = 2
        while (backup.exists()) {
            backup = File(parent, "${stamp}_${safeName}_$suffix")
            suffix++
        }
        copyDirContents(snapshot, backup)
        return backup
    }

    override fun close() {
        db.close()
    }
}
