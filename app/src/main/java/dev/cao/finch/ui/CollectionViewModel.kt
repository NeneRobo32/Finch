package dev.cao.finch.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.cao.finch.FinchApp
import dev.cao.finch.data.CollectionItem
import dev.cao.finch.data.Game
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 实体收藏（v0.33）：只读写 collection_items。
 * 不碰 games / play_sessions / release_follows —— 收藏不产生会话、不进时长统计、不动日程愿望单。
 */
class CollectionViewModel(app: Application) : AndroidViewModel(app) {
    private val appRef = app as FinchApp
    private val dao = appRef.database.collectionDao()

    /** 全部藏品（按添加时间倒序；页面自己再做平台/搜索筛选与排序） */
    val items: StateFlow<List<CollectionItem>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 添加藏品时的「从游戏库选择」数据源（只读） */
    val games: StateFlow<List<Game>> = appRef.database.gameDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 某款游戏关联的实体藏品（详情页小卡用） */
    fun itemsFor(gameId: Long): Flow<List<CollectionItem>> = dao.observeByGame(gameId)

    fun add(item: CollectionItem) {
        viewModelScope.launch { dao.insert(item) }
    }

    fun update(item: CollectionItem) {
        viewModelScope.launch { dao.update(item) }
    }

    fun delete(uid: String) {
        viewModelScope.launch { dao.deleteByUid(uid) }
    }
}
