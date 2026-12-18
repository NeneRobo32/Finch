package dev.cao.finch.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * 实体收藏（v0.33）：一份实物一条记录，同名游戏可以有多条。
 *
 * 按产品口径只分平台四档（NS1 / NS2 / PS4 / PS5），不记地区、包装版本、
 * 印刷编号，也不分实体版/数字版——收进来的就默认是实体。不建心愿单、不建目录表、
 * 不做发售时间线；与本机 `games`（游玩时长）只通过可空的 [gameId] 软关联。
 */
enum class CollectionPlatform(val label: String) {
    NS1("NS1"),
    NS2("NS2"),
    PS4("PS4"),
    PS5("PS5"),
    ;

    companion object {
        fun fromName(raw: String?): CollectionPlatform? = entries.firstOrNull { it.name == raw }
    }
}

/** 入手价币种（沿用 NSVault 的五种）；金额一律整数「分」存，不做汇率换算。 */
enum class CollectionCurrency(val code: String, val symbol: String) {
    CNY("CNY", "¥"),
    HKD("HKD", "HK$"),
    USD("USD", "US$"),
    JPY("JPY", "¥"),
    KRW("KRW", "₩"),
    ;

    companion object {
        fun fromName(raw: String?): CollectionCurrency? = entries.firstOrNull { it.name == raw }
    }
}

@Entity(tableName = "collection_items")
data class CollectionItem(
    /** UUID 文本主键：添加时生成，备份合并靠它认「同一条记录」（不用自增 id，跨库不会撞） */
    @PrimaryKey val uid: String,
    val title: String,
    val platform: CollectionPlatform,
    /** 预留：以后接离线目录时的条目 ID；本期不维护目录，恒为 null */
    val catalogId: String? = null,
    /** 可选软关联到 games.id（从游戏库挑选时带出）；删游戏不删藏品 */
    val gameId: Long? = null,
    val coverUrl: String? = null,
    /** 入手价（分）。[paidUnrecorded] 为 true 时恒为 0，不代表免费 */
    val priceMinor: Long = 0L,
    val paidUnrecorded: Boolean = false,
    val currency: CollectionCurrency = CollectionCurrency.CNY,
    /** 购买日期 yyyy-MM-dd（日粒度，可空） */
    val acquiredDate: String? = null,
    /** 购买渠道（可空） */
    val source: String? = null,
    val note: String? = null,
    /** 添加时间（排序用；编辑不变） */
    val addedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface CollectionDao {
    @Insert
    suspend fun insert(item: CollectionItem)

    @Update
    suspend fun update(item: CollectionItem)

    @Query("DELETE FROM collection_items WHERE uid = :uid")
    suspend fun deleteByUid(uid: String)

    @Query("SELECT * FROM collection_items ORDER BY addedAt DESC, uid ASC")
    fun observeAll(): Flow<List<CollectionItem>>

    @Query("SELECT * FROM collection_items WHERE uid = :uid LIMIT 1")
    suspend fun byUid(uid: String): CollectionItem?

    @Query("SELECT * FROM collection_items WHERE gameId = :gameId ORDER BY addedAt DESC, uid ASC")
    fun observeByGame(gameId: Long): Flow<List<CollectionItem>>

    /** 合并恢复用：全量（只读备份时也用它） */
    @Query("SELECT * FROM collection_items ORDER BY addedAt DESC, uid ASC")
    suspend fun all(): List<CollectionItem>

    @Query("SELECT COUNT(*) FROM collection_items")
    suspend fun countAll(): Int
}
