package dev.cao.finch.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.cao.finch.FinchApp
import dev.cao.finch.data.CollectionItem
import dev.cao.finch.data.Game
import dev.cao.finch.data.planAutoImport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 实体收藏（v0.33）：只读写 collection_items。
 * 不碰 games / play_sessions / release_follows —— 收藏不产生会话、不进时长统计、不动日程愿望单。
 */
class CollectionViewModel(app: Application) : AndroidViewModel(app) {
    private val appRef = app as FinchApp
    private val dao = appRef.database.collectionDao()
    private val gameDao = appRef.database.gameDao()
    private val syncMutex = Mutex()

    /** 全部藏品（按添加时间倒序；页面自己再做平台/搜索筛选与排序） */
    val items: StateFlow<List<CollectionItem>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 添加藏品时的「从游戏库选择」数据源（只读） */
    val games: StateFlow<List<Game>> = gameDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 某款游戏关联的实体藏品（详情页小卡用） */
    fun itemsFor(gameId: Long): Flow<List<CollectionItem>> = dao.observeByGame(gameId)

    fun add(item: CollectionItem) {
        viewModelScope.launch { dao.insert(item) }
    }

    fun update(item: CollectionItem) {
        viewModelScope.launch { dao.update(item) }
    }

    /**
     * v0.34：根据游戏库自动加入收藏。
     * 每次打开主页 / 收藏页、或游戏库发生变化时调用；全程互斥，重复调用是幂等的：
     * 已有的「游戏 + 平台家族」不会重复补；用户删掉的自动项留下 dismissed 墓碑，也不会再加回。
     */
    fun syncFromLibrary() {
        viewModelScope.launch {
            syncMutex.withLock {
                val plan = planAutoImport(
                    games = gameDao.all(),
                    existing = dao.allIncludingDismissed(),
                    now = System.currentTimeMillis(),
                )
                if (plan.isNotEmpty()) dao.insertAll(plan)
            }
        }
    }

    /** 删除收藏：自动加入的只打隐藏墓碑（防止下次同步再加回来），手动添加的真删 */
    fun delete(uid: String) {
        viewModelScope.launch {
            val item = dao.byUid(uid)
            if (item != null && item.autoImported) dao.hideByUid(uid) else dao.deleteByUid(uid)
        }
    }
}
