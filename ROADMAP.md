# Finch 路线图

基线：`v0.29.13`（DB v23，versionCode 111）。
IGDB 已整体移除（国内直连不通）；HLTB 改走 Crashdummy 中转 API（Steam 直查+Nlib 英文名+按名搜，默认开、可一键关）；非英文库名走英文名解析链换英文线索再搜（Steam 中文反查/Bangumi 原名/eShop 英文段/游民星空/机翻已移除，v0.15.15–0.15.18）。
下阶段主题：**待定**。v0.26 系列只做减法与纠错、不加功能——v0.26 修总结页三处显示口径（作息／高峰时段改看最近 90 天并按时长摊分、删与热力图重复的「活动」卡、总时长 hero 改玻璃），v0.26.1 把标签功能整体删掉（连同 `play_sessions.tag` 列，DB 21→22）。v0.27 修掉「90 天窗口把上周末算进本周」的读法问题（作息改按自然周独立、可翻页），并把通关进度写出超出／剩余、PSN 拿到白金时弹手绘庆祝。v0.28 给日程页新增第五个源「PSN 港服」：预购新作 + 正在打折，行内出原价划线／折扣角标／截止日。到此已经没有待办的技术债。

## 规划原则

1. **本地优先**：所有新功能零服务器，推送/备份/统计全走本地 + WorkManager。
2. **一次只升一个 DB 版本**：每个功能版最多一次 `MIGRATION_X_Y`，`app/schemas/` 必须入库，备份校验共用 `FINCH_DB_VERSION`。
3. **功能版与重构版交替**：参考 0.12.1/0.12.2 节奏，大 UI 改动后跟一个清理版。
4. **每个版本可独立发版**：按 `versionName` 打 tag 即能发 Release，不互相卡脖子。

## 总览

| 版本 | 主题 | 核心内容 | DB | 依赖新增 |
|------|------|----------|----|----------|
| v0.13 ✅已交付 | 库管与计时可信 | 游戏状态＋主页筛选；计时暂停/继续；会话可编辑 | 8→9 | 无 |
| v0.14 ✅已交付 | 总结可视化 | 热力图；作息（周几/几点）；战报分享 v1（回本率已移除） | 9→10→11 | 无 |
| v0.15 ✅已交付 | 日程变有用 | 发售关注＋推送；通关进度条（手动）；WorkManager 基建 | 11→12 | `work-runtime-ktx` |
| v0.15.1–0.15.3 ❌已移除 | 资料库换源 | TGDB→IGDB、HLTB 自动获取（国内直连不通，整体回滚） | 12→13 | 无 |
| v0.15.4 ✅已交付 | 移除 | IGDB/HLTB 代码与 DB 列全删，搜索链退回 Bangumi→Steam | 13→14 | 无 |
| v0.15.5 ✅已交付 | HLTB 写回 | 详情直抓+Bangumi联动（免配置）；点开自动获取三围 | 14→15 | 无 |
| v0.15.6 ✅已交付 | HLTB 中转 | 改走 Crashdummy 中转 API（Steam 直查+按名搜+开关，默认开） | 15（不变） | 无 |
| v0.15.7 ✅已交付 | 体验修复 | Switch 按名搜多关键词轮询；通关勾选联动进度封顶 | 15（不变） | 无 |
| v0.15.8 ✅已交付 | 体验修复 | Switch 搜不到根因修：eShop 英文名联动（中文库名→英文段→中转） | 15（不变） | 无 |
| v0.15.9 ✅已交付 | 体验修复 | Switch 真根因修：Moon 语言头发 en-GB，库名回英文（HLTB 按名搜才可能命中） | 15（不变） | 无 |
| v0.15.10 ✅已交付 | 体验修复 | 中文库名跳过直搜（必 404），失败文案列实际关键词 | 15（不变） | 无 |
| v0.15.11 ✅已交付 | 体验修复 | eShop 只取拉丁英文段（日文词不再污染查询）；删 Bangumi 兜底；无英文词直说文案 | 15（不变） | 无 |
| v0.15.12 ✅已交付 | 体验修复 | Switch TitleID→英文名联动（Nlib 免配置，命中写回库名） | 15（不变） | 无 |
| v0.16 ✅已交付 | 数据安全收尾 | 自动备份＋恢复入口；点按钮检查更新（不轮询）；CSV 不做（zip 导出已覆盖） | 16（不变） | 无（复用 WorkManager） |
| v0.17 ✅已交付 | 奖杯与小组件 | PS 奖杯同步（详情页奖杯卡＋总结页汇总）；小组件扩展 | 16→17 | 无 |
| v0.18 ✅已交付 | 界面重构 | Liquid Glass 设计系统＋统一玻璃层级＋逐屏重做；玻璃性能修复；构建提速 | 17（不变） | 无 |
| v0.18.1 ✅热修 | 奖杯同步修正 | 实测 trophyTitles 无 npTitleId → 改 `/titles/trophyTitles` 按 psnTitleId 批量映射（每批≤5） | 17（不变） | 无 |
| v0.18.2 ✅热修 | 总结页瘦身 | 移除总结页 PSN 奖杯汇总卡（详情页奖杯卡保留） | 17（不变） | 无 |
| v0.18.3 ✅ | 时长口径统一 | PS 游戏单款累计只认云官方值（PSN 优先，0 回退本地会话）；主页卡片/排序/HLTB「已玩」统一口径；同步按差额补历史会话，让游玩记录合计＝累计 | 17（不变） | 无 |
| v0.18.4 ✅热修 | 通关判定修正 | 通关只认手动勾选，时长达标仅显示 100%＋一行提示（不再自动标「已通关」） | 17（不变） | 无 |
| v0.18.5 ✅热修 | 记录补齐 | 新建游戏建档即补历史会话；新增本地对账（不联网、启动时跑），云同步失败也不空记录 | 17（不变） | 无 |
| v0.18.6 ✅热修 | 本月时长修正 | 推算的历史会话加 `estimated` 标记（DB 18），本月/今年/热力图/作息/平台/Top 等区间统计一律排除；锚点改到上个月末之前、上限 400 天；旧云端来源会话迁移回标 | 17→18 | 无 |
| v0.18.7 ✅热修 | 底栏透明玻璃 | 内容层单独挂 `contentBackdrop`，底栏采样源改为「氛围光 ＋ 内容层」合成，真正透出滚动内容；遮罩 alpha 0.34/0.46 → 0.18/0.26 | 不变 | 无 |
| v0.18.8 ✅热修 | 记录只存真实 | 删掉「按官方累计差额摊历史会话」的对账逻辑与推算行，`play_sessions.estimated` 列移除（DB 19）；同步只写真实新增，首次同步仅落基线；详情页显示「本地记录 X · 差额 Y」；底栏去 vibrancy＋blur 8→3dp | 18→19 | 无 |
| v0.19 ✅已交付 | 记录更细 | 会话标签（主线/支线/联机/多周目/自定义）＋记录页胶囊筛选＋总结页标签分布；时长目标（月/年，设置页可填，Hero 卡出进度）；海报拆到 v0.21 | 19→20 | 无 |
| v0.19.1 ✅热修 | 同步写不进记录 | `diffWriteSessions` 撞旧占位就延长而非丢弃整天增量；基线只推进到「已落账」量，余量下次补；每条记录可写备注（`play_sessions.note TEXT`，DB 21） | 20→21 | 无 |
| v0.20.0 ✅已交付 | 玻璃化 UI | 设置页加「实验性功能」开关（`experimentalGlassEnabled`，默认关）；开关关闭时全组件走实色降级面板、打开才走折射玻璃；设置页重排为 6 个可展开折叠分组；卡片进场动画（淡入＋上浮＋缩放，按序错开） | 21（不变） | 无 |
| v0.20.1 ✅热修 | 玻璃覆盖全组件 | 卡片导出自己的玻璃层（`exportedBackdrop`）供卡内控件采样，原先前者只采根部氛围光、只剩磨砂感；`InsetSurface`/输入框一并玻璃化；进场动画改回 `remember` 记账，滚动新出现的卡片也会播 | 21（不变） | 无 |
| v0.21.0 ✅已交付 | 玻璃变浓＋背景可换 | 四档染色减半、折射翻倍、打开 `depthEffect` 与 `chromaticAberration`；进场幅度加大（42dp/0.88/回弹）；新增背景预设三档（氛围光 / 粒子星空 / 自定义图片），背景即玻璃采样源 | 21（不变） | 无 |
| v0.22 ✅已交付 | 战报海报 | 1080×1920 图片海报；预览 / 分享 / 存相册；FileProvider | 21（不变） | 无 |
| v0.23 ✅已交付 | 清理版重构 | 四个巨型文件拆分：`StatsScreen` 1079→288、`ImportScreen` 1185→396、`HomeScreen` 806→479、`FinchViewModel` 551→285；HLTB 解析链抽成扩展函数；**视觉零变化** | 21（不变） | 无 |
| v0.24 ✅已交付 | 年度报告＋库存漏斗 | 新增整页年度报告（一句话总结 / 今年通关 / 库存变动 / 复用 8 张卡片 / 库存漏斗）；`ui/report/YearReportData.kt` 纯口径（连续天数、峰值、本年通关入库、完成率、吃灰最久）；无新增 DAO | 21（不变） | 无 |
| v0.25 ✅已交付 | PSN 联调＋详情拆分＋云备份 | PSN 真机实测修三处（媒体 App 类目过滤 `isPlayableCategory`、`matchKey` 归一认领防重复建条、refresh 有效期 10 天文案与 2 天预警窗口）；`GameDetailScreen` 669→约 260 行（`GameDetailCards.kt`）；WebDAV 云备份（探活/上传/列出/下载，Basic 认证，从不删远端文件） | 21（不变） | 无 |
| v0.26 ✅已交付 | 总结页口径修复 | 作息/高峰时段固定看最近 90 天（不再跟当期月/年走）且按时长摊分到各小时（`ui/StatsRhythm.kt`，`observeSessionSpans`）；删掉与热力图重复的「活动」卡；本月总时长 hero 从主题色渐变改为 `GlassSurface(Hero)` | 21（不变） | 无 |
| v0.26.1 ✅已交付 | 删标签功能 | 会话标签整个拆掉：记录页胶囊筛选、编辑弹窗打标、总结页「标签分布」卡、战报「主打标签」格全部移除；`play_sessions.tag` 列真删（重建表）；备注功能保留 | 21→22 | 无 |
| v0.27.0 ✅已交付 | 作息按周＋通关超出＋白金庆祝 | 作息改按自然周独立（`weekStartOf`，卡片内可翻周，右箭头卡在本周不越未来）；高峰时段跟着这一周；年度报告的作息改看整年。通关进度写出「已超出主线参考 X」／「还差 X」，超出时补一句离支线／全收集还差多少（`mainOverrunMin` / `mainRemainingMin`）。PSN 同步首次拿到白金弹全屏手绘奖杯动画（`PlatinumWatch` 比对 0→≥1，每游戏只播一次，实验性开关） | 22（不变） | 无 |
| v0.28.0 ✅已交付 | PSN 港服日程 | 日程页新增第五个源「PSN 港服」：预购新作按发售日、正在打折按力度；行内现价＋原价划线＋折扣角标＋截止日。`data/PsnStoreClient.kt` 直接打商店 GraphQL 持久化查询（照抄 mrt1m 的 3 个 sha256，无依赖、无 token，`x-psn-store-locale-override: zh-hans-hk` 锁港服）；四条线并发 9 秒，成功写 JSON 缓存、失败回落 | 22（不变） | 无 |
| v0.29.0 ✅已交付 | 源收敛＋愿望单 | 日程源收敛到三源：删掉 Steam「即将推出」与 Bangumi 日历（客户端保留，HltbFetch / GameSearchClient / SwitchTitleClient 还在用），PSN 港服提首位并成默认。新增「愿望单」：`release_follows` 加 5 列（priceText / basePriceText / discountText / saleEndIso / productId），点 ☆ 时把当前价格一起写进去，每次拉到港服数据由 `syncFollowPrices` 回写；顶部三格汇总＋全部/打折中/待打折三段筛选；离线可看上次同步到的价。`play_sessions` 的 `note` 字段删除、`calendar_json` 缓存删除 | 22→23 | 无 |
| v0.29.1 ✅已交付 | 愿望单收回日程页 | 愿望单入口从列表第 0 项挪到页头（是入口不是内容，不该跟着列表滚走），星标＋计数角标（>9 显示 `9+`，0 时空心灰星）；商店卡片重新排版 | 23（不变） | 无 |
| v0.29.2 ✅已交付 | 价格独立成列 | 卡片按港服商店条目卡重排：左封面 88×118、中间标题/别名/倒计时徽章/平台、右列一整列价格（折扣角标在上、现价 22sp 最大、划线原价垫底、全部右对齐）；价格列宽 56–96dp，长价格用 `TextAutoSize.StepBased(13..22sp)` 自适应。日程页与愿望单共用 `StoreEntryCard` | 23（不变） | 无 |
| v0.29.3 ✅已交付 | 日程卡片压缩 | 卡高 186→~120dp：封面 88×118 缩到 62×82、中间列去掉 `.height(118.dp)` 改 `weight(1f)` 由内容决定高度、右价格列与操作合并、折扣截止日降到元信息下一行小字。标题 `bodyLarge`→`titleMedium`（16sp SemiBold，行高 22 比 24 紧）；入库/商店按钮去掉图标只留文字。游民星空条目不再把发行商填进 `nameCn` | 23（不变） | 无 |
| v0.29.4 ✅已交付 | UI/代码审查落地 | 主页控件区从 552dp 收到约 300dp：状态胶囊收进「筛选」底部弹层（带计数角标）、平台分段与「筛选」并成一行、搜索框改成点放大镜才展开、172/108/56 等底栏偏移字面量收进 `FinchSpace` token。日程页愿望单收回页头、下拉刷新接上、换源不再先清空列表再转整页圈。统计页期数卡删掉滑杆与提示、标题改可点开选年/月胶囊。新增 `accentText` token（浅色下主色混 28% 文字色，11sp 小字对比度 3.4→~8:1）；所有图标按钮外挂 48dp 最小命中区、胶囊垂直内边距 8→12dp；hero/统计大卡高度跟随字号缩放（封顶 1.45×）。新增内存名字索引 `GameNameIndex`（原 `allByName` 是零索引全表扫，一次 Steam 同步扫几百遍）；ticker 改算到下一个整分再醒；`TimerService.onDestroy` 重置 `TimerServiceBridge` | 23（不变） | 无 |
| v0.29.5 ✅已交付 | 按钮按压反馈修复 | 按钮点击无按压反馈：`DragGestureInspector` 用 `changedToUpIgnoreConsumed()` 判结束，但同链 `clickable` 会先消费 up，判定永远 false。改判 `pressed`，加 `pressProgress` 驱动的表面叠白提亮。新增 `docs/UI_DESIGN_GUIDE.md`（238 行）、`docs/CODE_REVIEW_2026-11-12.md`（693 行）、`docs/UI_REVIEW_2026-11-12.md`（320 行） | 23（不变） | 无 |
| v0.29.6 ✅已交付 | 按下僵住修复＋审查第 0 轮 | 按下进度改由 clickable 的 `interactionSource.collectIsPressedAsState()` 驱动，抬手必归零、滑出收到 Cancel 也会放回；位移另用 `Initial` 阶段只读跟踪仅做液形拉伸。`DragGestureInspector` 加警告注释「别拿它给按钮做按下反馈」。UI 审查第 0 轮九条：`Glass.kt` clip 挪到 glassModifier 之后（原顺序让每帧 `BlurMaskFilter` 白跑）、`HomeCards` 列表行 `Card`→`Tile`、`FinchSheet`/`FinchDialog` 置空 backdrop＋关玻璃、`HeatmapCard` 年视图 365 格加 `remember`、`rememberSaveableStateHolder` 给每个 Tab 独立保存树（`StatsScreen` 的 mode/anchorMonth/weekStart 改 `rememberSaveable`）、`GameCover` 的 `ImageRequest` 加 `remember`、`HomeScreen` 把 `query` 移出 `LaunchedEffect` key、删 `ui/Motion.kt`、P0-A 分流（`catch` 保留 `failReason`，界面报具体原因；源真空走空态而非失败）。新增 `docs/UI_REVIEW_2026-11-13.md` 与三份子报告 | 23（不变） | 无 |
| v0.29.7 ✅已交付 | 对比度＋快照时刻＋预览画廊 | 排行榜金银铜徽章白字对比度仅 1.80/2.19/2.98:1，字改深棕 `RankOnMetal = #241A05` 后 9.6/7.9/5.8:1 全过 AA。日程页离线回落缓存时不再假装数据是刚拉的：`fetchPsnEntries()` 返回 `Fetched(entries, staleAt)`，`LoadState.Ready` 加 `staleAt`，顶部插快照条（文案抽成纯函数 `staleSnapshotLabel` 并配 4 个单测）；缓存价不再写回关注表。新增 App 内预览画廊（设置→关于），渲染真实 composable（本机无 Android Studio，`@Preview` 的 layoutlib 跑不起来）。`app/build.gradle.kts` 加 Robolectric 离线罐查找，本机 220 个单测从 65 红转全绿 | 23（不变） | 无 |
| v0.29.8 ✅已交付 | 排行周/月切换 | 总结页排行原来固定按「当期」算（月视图=整月），与上方按单独一周看的作息卡口径对不上。排行卡加「周 / 月」切换，周口径复用作息卡那一个 `weekStart`，两卡翻周联动；年视图自动隐藏切换并强制按月；空周给「这一周还没有记录」而不是吞掉整卡；新增 `RankScope` 枚举与 `TopGamesCard` 的 5 个可选参数（默认行为不变，年度报告传 null 即不显示切换；预览画廊接上了切换便于自查）。数据层零改动，只是换了 `topGamesWithCover(from, to)` 的窗口 | 23（不变） | 无 |
| v0.29.9 ✅已交付 | 排行切周/切月过渡 | 0.29.8 切口径是整块替换，没有过渡：列表直接 `forEachIndexed`，换周换月就是另一批行；`collectAsState(initial = emptyList())` 在换源时先吐空列表，界面空一帧再填满。改法：列表走 `AnimatedContent`（`targetState` 为 `RankContent` data class，结构相等不重播）+ 淡入上浮、旧内容淡出、高度 `SizeTransform` 补间；周切换条改 `AnimatedVisibility` 展开收起；新增 `StatsScreen.collectRetaining()` 换源保留上一份数据；副标题两侧都给文字避免高度跳；每行拿掉 `finchEnter` 避免与整块过渡叠加乱窜 | 23（不变） | 无 |
| v0.29.10 ✅已交付 | 排行过渡补两拍问题（0.29.11 又修一轮） | 0.29.9 的 `AnimatedContent` 把 `games` 也算进 `targetState`，而换周时数据分两拍到（先保留旧列表、后到新查询），第二拍会打断第一拍正在播的过渡重起一遍，行数差越大越明显。改法：加 `contentKey = { RankPhase(scope, weekStart) }` 让过渡只认口径与周、不认数据；同周内数据变化原地更新，高度交给 `animateContentSize(tween(240))`；`SizeTransform(clip = false)` 避免动画期间裁切边缘。事后看这个做法把 `games` 当成了过渡的开关，0.29.11 改成只认「口径 + 周」 | 23（不变） | 无 |
| v0.29.11 ✅已交付 | 换周抽动的真源在作息卡 | 0.29.10 之后切周/切月不抽了，但翻周仍抖，问题不在排行卡：`spans` 用 `collectAsState(initial=emptyList())` 收，新 Flow 第一发未到时柱状图先塌成 0；即便留住 spans，`rhythmFrom/rhythmTo` 已换新窗，旧会话全被裁光，柱子照样塌；每根柱 `ms/maxMs` 在换周后统一瞬移；`高峰时段` 整段包在 `if (hours.isNotEmpty())` 里会先消失再长出来。改法：新增 `RhythmWindow(from,to,spans)` 把窗口与会话绑成一份整体保留、`spans` 改走 `collectRetaining`、周几与小时柱都改 `animateFloatAsState(FinchMotion.settle())` 各自补间、`高峰时段` 段恒定占位 | 23（不变） | 无 |
| v0.29.12 ✅已交付 | 其余卡片换期不再先归零 | 0.29.11 只修了作息卡。按同一模式把全工程 62 处 `collectAsState` 过了一遍，确认「随窗口重建的 Flow + initial 空值」还剩 `StatsScreen` 六条与 `YearReportScreen` 七条，统一改成 `collectRetaining`；`collectRetaining` 从 private 提到新文件 `ui/FlowState.kt`（internal），`RhythmWindow` 一并挪过去供年度报告复用。没改的三类理由写进 CHANGELOG：窗口不变 / 整页导航 / ViewModel 固定 StateFlow | 23（不变） | 无 |
| v0.29.13 ✅已交付 | 删「高峰时段」＋外观分组默认收起 | 作息卡只留周几柱：「高峰时段」那 24 根小时柱跟周几柱表达同一件事，整段删掉（`RhythmCard` 去掉 `hours` 形参、`RhythmBuckets` 只留 `weekday`；`partitionRhythm` 的逐小时切段仍保留——跨零点摊到周几靠它）。设置页「外观」分组原 `initiallyExpanded = true` 默认展开，改成默认收起，与其余分组一致 | 23（不变） | 无 |
| v0.30.0 ✅已交付 | 备份合并恢复 | 「从备份恢复」从**整库覆盖**改成**只补不删的合并**：先只读一遍备份把概览（游戏/记录/关注数、前 3 款游戏名）放进确认弹窗，用户选「保留已有编辑」或「覆盖匹配记录」再落库。匹配键按可信度降序 steam / switch / psn / 名字加平台（名字必须带平台，同名不同平台不许串），会话按「目标 gameId + 来源 + 起点」去重（与 SessionDao.at 同口径），平台快照按累计取大、时间取新，愿望单 key 冲突让位本地。全程 Room 事务、不关库不重启；累计时长单调取大，备份更旧也不会把时长改小。新增 BackupMerge.kt（纯口径）+ BackupMergeRunner.kt（执行器），21 条单测 | 23（不变） | 无 |
| 远期 / 明确不做 | — | 前台自动识别、账号云同步、国际化明确不做 | — | — |

```mermaid
gantt
    title Finch 路线图
    dateFormat  YYYY-MM-DD
    section v0.13 库管计时
    状态+暂停+编辑+PSN联调       :a1, 2026-09-20, 14d
    section v0.14 总结可视化
    热力图+时段+回本+海报        :a2, after a1, 14d
    section v0.15 日程推送
    关注推送+HLTB               :a3, after a2, 21d
    section v0.16 安全收尾
    自动备份+点查更新           :a4, after a3, 14d
    section v0.17 奖杯小组件
    PS奖杯同步+小组件扩展        :a5, after a4, 14d
    section v0.18 界面重构
    Liquid Glass 设计系统        :a6, after a5, 14d
    section v0.19 记录粒度
    标签+目标+备注               :a7, after a6, 7d
    section v0.20 玻璃化 UI
    开关+折叠分组+进场动画       :a8, after a7, 5d
    section v0.21 玻璃变浓
    配方重调+背景可换            :a9, after a8, 3d
    section v0.22 战报海报
    海报渲染+分享+存相册         :a10, after a9, 3d
    section v0.23 清理版
    四个巨型文件拆分             :a11, after a10, 4d
    section v0.24 年度报告
    年度报告页+库存漏斗          :a12, after a11, 3d
    section v0.25 收尾三件
    PSN联调+详情拆分+云备份      :a13, after a12, 5d
```

---

## v0.13 —— 库管与计时可信（DB 8→9）✅ 已交付（v0.13.0）

**为什么先做**：计时是记账的命，不准后面全错；backlog 管不住库会越堆越乱。两者都是纯本地、无联调。

- **游戏状态**：`Game.status: 想玩 / 在玩 / 搁置 / 通关 / 全成就`（与旧 `completed` 布尔双写兼容）✅
- **主页筛选排序**：状态＋收藏＋平台 FilterChip，排序四档 ✅
- **计时暂停/继续**：`ACTION_PAUSE / ACTION_RESUME` + 通知按钮 + 恢复路径 + 小组件 ✅
- **会话可编辑**：记录页/详情页起止编辑 ✅
- **PSN 真机联调**：仍待实测（需提供 npsso token），延后到有真机条件时联调，不 blocking 后续版本。

<details>
<summary>原计划明细（已实现，展开查看）</summary>

- **游戏状态**：`Game.status: 想玩 / 在玩 / 搁置 / 通关 / 全成就`（替代散装的 `completed` 布尔，`completed` 保留做兼容，勾选通关自动同步 status）。
  主页加一排 FilterChip（状态＋收藏＋平台）＋排序（最近玩 / 总时长 / 评分）。
  改动：`data/Game.kt`、`data/FinchDatabase.kt(MIGRATION_8_9)`、`ui/HomeScreen.kt`、`ui/FinchViewModel.kt`。
- **计时暂停/继续**：`TimerService` 加 `ACTION_PAUSE / ACTION_RESUME`，通知加暂停按钮；`play_sessions` 加 `pauseAccumMs + pauseStartedAt`（暂停段不计入时长，走秒= now - start - pauseAccum）。
  注意同步改 `restoreOrStop()` 恢复路径和 `FinchWidgetSync`。
  改动：`timer/TimerService.kt`、`timer/TimerNotifications.kt`、`data/PlaySession.kt`。
- **会话可编辑**：记录页/详情页长按会话 → 改起止时间（`sessionDao().update()`），带“结束必须晚于开始”校验。无 schema 变更。
- **验收**：暂停 10 分钟只记 1 分钟；杀进程恢复暂停态不错；状态筛选+排序可用；`schemas/9.json` 入库。
- **工作量**：M（约 1.5–2 周，暂停是风险点）。

</details>

## v0.14 —— 总结可视化（DB 9→10→11）✅ 已交付（v0.14.1）

**为什么**：`StatsScreen.kt` 已有 `dailyTotals/topGames`，全是现成数据做展示，零联调、传播最强。

- **热力图** ✅：月视图按周对齐，年视图 12 月横滑
- **作息** ✅：周几条形（周一开头）+ 24 小时高峰柱（v0.26 起固定看最近 90 天且按时长摊分）
- **回本率** ❌已移除（v0.14.1：详情页价格卡 + `SteamStoreClient.fetchPrice` + `FinchViewModel.fetchPriceOnce` + 价格单测全删；DB 11 重建 games 表去掉价格列）
- **战报分享 v1** ✅：文本版走系统分享（图片模板延到 v0.17）

<details>
<summary>原计划明细（已实现，展开查看）</summary>
- **年度热力图**：GitHub 式 365 格（月视图 30 格），复用 `observeDailyTotals`，峰值高亮。不新增 DAO。
  改动：`ui/StatsScreen.kt` 新 `HeatmapCard`。
- **时段分布**：`SessionDao` 加两个聚合查询——按周几（`strftime('%w')`）、按小时（`strftime('%H')`）分组求和，画两排条形。
  改动：`data/FinchDaos.kt`（只加查询，不改表，**DB 版本不变也行**，但为省事可并入 v10）。
- **元/小时回本率**：`games` 加 `priceCny REAL + priceFetchedAt INTEGER`（MIGRATION_9_10），Steam 游戏从 `SteamStoreClient`（`appdetails` 价格接口）拉一次存下来；详情页显示“68 元玩了 120h，0.6 元/h，已回本 ✓”。
  改动：`data/Game.kt`、`data/SteamStoreClient.kt`、`ui/GameDetailScreen.kt`。
  （❌ v0.14.1 已移除；DB 11 去掉价格列）
- **月度战报海报 v1**：把现有 `HeroTotalCard + MonthReportCard + TopGames` 拼成一张 Bitmap，长按分享（系统 ShareSheet）。先做静态拼图，动画/模板放到 v0.17。
- **验收**：热力图与柱状图数字与 Hero 总时长对得上；无价格游戏不显示回本行；海报在浅/深主题下都不糊。
- **工作量**：M（约 2 周）。

</details>

## v0.15 —— 日程变有用（DB 11→12）✅ 已交付（v0.15.0）

**为什么**：日程页从“看”到“用”。WorkManager 在此版一次性引入，v0.16 自动备份直接复用。

- **发售关注＋推送** ✅：`release_follows` 表（MIGRATION_11_12），日程行 ☆/★ + 顶部置顶卡，Worker 每天检查发售前 3 天推送
- **通关进度条** ✅：`games.hltbMainMin`（并入 11→12），手动填参考时长（清空隐藏）；HLTB 在线抓取降级为手动，可用性优先
- **WorkManager 基建** ✅：`work-runtime-ktx:2.10.4`，`FinchApp.onCreate` 调度（KEEP）

<details>
<summary>原计划明细（已实现，展开查看）</summary>
- **WorkManager 基建**：加 `androidx.work:work-runtime-ktx`，先做一个 `DailyCheckWorker` 空壳（每天跑一次，打 log），为关注推送和自动备份铺路。注意 Doze/省电白名单提示文案。
- **发售关注＋推送**：新表 `release_follows(name/coverUrl/date/source/notifyDays)`（MIGRATION_10_11 建表），日程页每行加“☆关注”，3 天内发售发本地通知，点通知进详情/入库。
  改动：`ui/UpcomingScreen.kt`、`ui/UpcomingViewModel.kt`、新 `data/ReleaseFollow.kt + Worker`。
- **通关进度条（HLTB 参考）**：`games` 加 `hltbMainMin INTEGER`（并入 10→11 迁移），数据源先用 Bangumi 条目信息/手动填，HLTB 抓取做成可降级（抓不到就隐藏进度条，不报错）。详情页显示“已玩 Xh / 主线 Yh（Z%）”。
- **验收**：关注 3 天后的游戏能收到通知（杀进程后仍能）；无 HLTB 数据时详情页无变化；WorkManager 在小米/三星上不过度耗电。
- **工作量**：L（约 3 周，推送联调是风险点）。

</details>

## v0.16 —— 数据安全收尾（DB 不变）✅ 已交付（v0.16.0）

**为什么**：数据多了以后备份就是命。纯工程版，无 DB 变更。
**范围修订（2026-10-08 拍板）**：导出已有「导出备份」zip 覆盖需求，**CSV 不做**；版本检查改**点按钮才查**，不做每周后台轮询。

- **自动备份**：`SettingsStore` 加 `autoBackupEnabled + lastAutoBackupAt`，新 `AutoBackupWorker`（WorkManager 每周跑）调 `BackupManager.autoBackup()` 写应用私有目录、保留最近 4 份（失败半截 zip 即删）；导入页「备份与恢复」卡显示「上次自动备份时间」、开关、可从最近自动备份恢复（带确认弹窗）。
  改动：`data/BackupManager.kt`、`data/SettingsStore.kt`、新 `data/AutoBackupWorker.kt`、`ui/ImportViewModel.kt`、`ui/ImportScreen.kt`。
- **点查更新**：导入页新增「版本与更新」卡，点「检查更新」才 GET 一次 GitHub `releases/latest`（不后台轮询、不上传任何数据），有新版列出版本号并「去下载」跳浏览器；比对口径 `UpdateChecker.isNewerVersion`（逐段数字比较）。
  改动：新 `data/UpdateChecker.kt`、`ui/ImportViewModel.kt`、`ui/ImportScreen.kt`。
- ~~**CSV 导出**~~：不做——「导出备份」zip 已覆盖导出需求。
- **验收**：自动备份开启后落盘、只留最近 4 份、可一键恢复并重启应用；飞行模式下点检查更新只报网络失败、不崩；版本号逐段比较（0.15.9 < 0.15.20）。
- **注意**：自动备份在应用私有目录，**卸载即清**——换机/重装前走「导出备份」存外部（文案已提示）。
- **工作量**：S。

## v0.17 —— 奖杯与小组件（DB 16→17）✅ 已交付（v0.17.0）

**范围修订（2026-10-08 拍板）**：~~成就/连击徽章~~、~~游玩预算提醒~~ 都不做，换成 **PS 奖杯同步**；小组件扩展保留。
**为什么**：PSN 同步通道（npsso→OAuth→accountId）已就绪，奖杯概要接口与 gamelist **同域同 token**（`m.np.playstation.com/api/trophy/v1/users/{accountId}/trophyTitles`，一次分页最多 800 条，per-game 白金/金/银/铜＋进度＋最近获奖时间），边际成本低、对 PS 玩家感知强。

- **PS 奖杯同步（DB 16→17）**：`games` 加奖杯列（`trophyPlatinum/Gold/Silver/Bronze + trophyProgress + trophyUpdatedAt`，MIGRATION_16_17）；PSN 同步顺带拉奖杯概要，按名字归认到库内游戏（沿用同步的匹配口径，宁漏勿错）。
  - 详情页加奖杯卡（白金/金/银/铜 + 进度条）；总结页加奖杯汇总（总白金数等 + 奖杯等级，`getUserTrophyProfileSummary`）
  - 改动：`data/PsnClient.kt`（trophyTitles 分页 + 概要解析）、`data/SyncEngine.kt`、`data/Game.kt` + `FinchDatabase.kt`（迁移与 schema 17）、`ui/GameDetailScreen.kt`、`ui/StatsScreen.kt`
- **小组件扩展**：现有 `FinchWidget` 加周累计 + 月 Top1，点击直达对应详情页（沿用整分推送节奏不加耗电）。
- **~~成就/连击徽章~~ / ~~游玩预算提醒~~**：不做（用户拍板）。
- **战报海报 v2（可选）**：多模板/深色模板，v0.14 反馈好才做，否则砍。
- **验收**：PSN 同步后库内 PS 游戏带奖杯四围与进度、非 PS 游戏无变化；`schemas/17.json` 入库、老库升级数据不丢；奖杯接口解析有单测（口径入 JsonParseTest）；小组件不增加耗电。
- **风险**：奖杯接口形态以实测为准（与 Nlib/游民同规矩，文档仅参考）；接口若要逐游戏细查会超请求预算——只拉概要级数据，不逐奖杯展开。
- **实测修正（2026-10-26，v0.18.1）**：`trophyTitles` 概要接口实测**不含 npTitleId**（0/8），PS 行名字兜底又遇「合集 vs 单作重制」对不上 → v0.17.0 线上实际未写入任何奖杯；改为 `/trophy/v1/users/me/titles/trophyTitles?npTitleIds=`（每批 ≤5，实测 6 个报 400）按 `games.psnTitleId` 精确归认，多奖杯集四围求和、完成度按已获得/总数折算。
- **工作量**：M（约 2 周，PSN 接口实测是风险点）。

## v0.19 ✅ 已交付 —— 记录粒度（DB 19→20）

会话标签与时长目标落地；图片海报拆到 v0.21 单独做（需要 FileProvider，单独一版更干净）。

- ❌ **会话标签**：`play_sessions.tag TEXT`（`MIGRATION_19_20`）与记录页胶囊筛选、编辑弹窗打标、总结页「标签分布」卡——在 v0.26.1 全部删除，标签维度对时长统计没有结论，只增录入成本
- ✅ **时长目标**：`SettingsStore.monthGoalMin / yearGoalMin`（纯配置无 DB），设置页可填可清，总结页 Hero 卡出进度与百分比
- ⏭ **战报图片海报 v1**：改到 v0.21（与分享增强同批，需 `FileProvider`）
- **验收**：`schemas/20.json` 入库；标签升级迁移老会话不丢；单测 5+1 新增全绿
- **工作量**：M（约 2 周）→ 实际一轮完成

---

## v0.19.1 ✅ 热修 —— 同步不再丢记录 ＋ 备注（DB 20→21）

用户报「同步提示匹配更新 11 款，却写入 0 条游玩记录」。根因全在 `SyncEngine.diffWriteSessions`：

- ✅ **撞占位不再丢增量**：旧代码 `if (sessionDao.at(...) != null) continue` 会把整天份额直接跳过；
  现在改成延长当天占位的 `endTime`，并且只要份额没被分配器丢弃就计入「已落账」
- ✅ **基线只推进已落账量**：旧代码结尾无条件把快照对齐官方累计，没写进去的增量从此永久丢失；
  改为 `prev.totalMin + writtenMin`（本轮写满才对齐 totalMin），余量下次同步继续补
- ✅ **单条备注**：`play_sessions.note TEXT`（`MIGRATION_20_21`，null = 没写，最长 120 字）；
  编辑弹窗可写，记录页与详情页最多折 2 行显示，不进任何统计口径
- **验收**：DiffWriteSessionsTest 三例重写、MigrationTest 增 v20→21 专项；单测 132 全绿

---

## v0.20.0 ✅ —— 全面玻璃化（DB 不变）

用户需求：把整套 UI 做成真玻璃、设置页分组成可展开菜单、每张卡出现时有动画。
玻璃开关放在「设置 → 实验性功能」，默认关闭，老用户升级后观感不变。

- ✅ **实验性开关**：`SettingsStore.experimentalGlassEnabled`（`experimental_glass_enabled`）+ `GlassState` + `LocalGlassEnabled`
- ✅ **双路渲染**：开关关闭时 `GlassSurface` 走 `SolidPanel`（实色渐变 + 细描边，零离屏层）；打开才走 `drawBackdrop`
- ✅ **设置页折叠**：`FinchCollapsibleGroup`，原九张卡归为外观 / 数据同步 / 时长目标 / 数据安全 / 实验性功能 / 关于六组，头部显示摘要，箭头旋转 + 高度动画
- ✅ **进场动画**：`Modifier.finchEnter(order)`，淡入 + 上浮 + 缩放，同屏多卡按 `order` 错开
- **验收**：开关关闭时内存与滑动手感与 v0.19.1 一致；开关打开后底栏与卡片都是折射玻璃；六个分组可独立展开

## v0.20.1 ✅ 热修 —— 玻璃覆盖全组件 ＋ 进场动画全局生效（DB 不变）

用户报「只有底栏是玻璃」「下滑新出现的卡片没有动画」。两条根因都成立：

- ✅ **卡片导出自己的玻璃层**：原来卡片采样的 `LocalFinchBackdrop` 是根部氛围光（三团平滑光斑），
  透镜折射做的是像素位移，把近乎恒定的渐变换个位置等于没变；底栏采样的是「背景＋内容」合并层，
  有文字封面这些高频细节，才显得像玻璃。现在 `drawBackdrop` 传 `exportedBackdrop`，
  把卡片已经画好的玻璃结果导成采样源，再用 `CompositionLocalProvider` 改写 `LocalFinchBackdrop` 供给卡内控件。
  `MAX_GLASS_DEPTH = 1`——只导出「根背景 → 卡片」这一层，再深要每层多录一张离屏层，视觉上已看不出差别
- ✅ **背景加颗粒**：氛围背景铺 620 颗固定种子颗粒（细粒 / 中团 / 大散景三层），中团尺寸落在折射位移量级上
- ✅ **其余控件玻璃化**：`InsetSurface`（芯片 / 分段 / 按钮底座）改走玻璃，输入框底色透明只留玻璃描边
- ✅ **动画记账改回 `remember`**：原先 `rememberSaveable` 播过就永久不再播；顺带修掉「延迟被打断时永久停在 alpha=0」的白屏隐患
- **验收**：滚动主页/记录页时新卡片逐个浮现；卡片内的开关滑杆在卡片玻璃面上折射而非采根部背景

## v0.21.0 ✅ —— 玻璃变浓 ＋ 背景可换（DB 不变）

用户报「玻璃太弱，看着像单纯一个磨砂遮罩」「动画幅度太小」「想换背景图」。

- ✅ **玻璃配方重调**（根因是染色重、折射轻）：Card 档 tintScale 0.50→0.22、折射高度 14→24dp、强度 22→32dp，
  打开 `depthEffect`（边缘纵深变形）与 `chromaticAberration`（边缘细微色散）。四档同比例调整，层级差不变
- ✅ **进场幅度加大**：上浮 28→42dp、缩放 0.95→0.88、弹簧换 `bouncy`（落定轻微回弹）、错开 45→60ms
- ✅ **背景可换**：新增 `BackgroundStyle { AURORA / PS5 / CUSTOM }` + `BackgroundState` + `FinchBackdrop` 统一调度
  - 氛围光 = 原 `FinchAurora`，保留为预设
  - 粒子星空 = PS5 开机风格（深空底 + 中央蓝青光晕 + 地平线辉光 + 260 颗分层粒子），**静态一帧**
  - 自定义图片 = 选图后复制进 `filesDir`（`content://` 授权会过期，直接存 URI 会失效），压一层跟主题走的色
- **关键决策**：背景就是玻璃的采样源——换背景等于换整块玻璃的观感，所以「玻璃变浓」和「背景可换」是一件事的两面。
  粒子背景刻意不做逐帧动画：`layerBackdrop` 每次内容重绘都要重录整张全屏离屏层，背景一动所有玻璃面板跟着抖
- **验收**：三档背景可切且重启保持；自定义图换图后旧副本被清理；深色主题配亮图时文字仍可读

## v0.22 ✅ —— 战报图片海报 v1（DB 不变）

**为什么先做**：这是唯一悬空的旧承诺（v0.19 时承诺改到 v0.21，v0.21 干了玻璃化）。体量小，能独立交付。

- **新增**：总结页「分享战报」从纯文本改成 1080×1920 竖版海报，弹预览后可分享或存相册
- **实现**：`ui/share/ReportPoster.kt` 纯 `Canvas` 按固定设计稿绘制，任意线程同步渲染
- **实现**：`ui/share/PosterShare.kt` 负责拉封面（`allowHardware(false)`）/ 写 PNG / 分享 / 存相册
- **实现**：`ui/share/PosterPreviewDialog.kt` 预览弹窗，`produceState` + `Dispatchers.Default` 后台渲染
- **实现**：`ui/share/PosterPalette.kt` 把当前主题色转成海报色板（深色主题出深底浅字）
- **关键决策**：不用 Compose 截屏。截屏需要目标组合已挂载并完成布局，而分享弹窗弹出的瞬间
  海报还没排版——要么先塞隐藏 Composable（额外开销 + 生命周期坑），要么等一帧（预览会闪）。
  固定尺寸绘制位置可预期，也不受用户字号/屏幕宽度影响，还能用单测盯住分箱逻辑
- **关键决策**：封面加载失败给 `null` 而不是中断——海报用主题色块兜底，分享不该因为一张图挂掉
- **安全**：`file_paths.xml` 只暴露 `cacheDir/share/`，不开 cache 根（否则连 Coil 缓存一起暴露）
- **兼容**：Android 10+ 存相册走 MediaStore `RELATIVE_PATH`，无需权限；更老系统退回 `insertImage`
- **测试**：11 条单测覆盖 `monthCells` / `yearCells` / `deltaLabel` / `heroParts`

## v0.23 ✅ —— 清理版重构（DB 不变）

**为什么做**：v0.18–v0.22 连续五版都在动 UI，规划原则第 3 条要求功能版与重构版交替。
四个文件都长到「改一行要滚半天、review 时找不到边界」的地步。**硬约束：视觉零变化**。

- **`ui/StatsScreen.kt`** 1079 → 288 行：8 张卡片搬到 `ui/StatsCards.kt`（857 行）
- **`ui/ImportScreen.kt`** 1185 → 396 行：拆成 `SettingsBackground` / `SettingsTheme` /
  `SettingsGoal` / `SettingsSync` / `SettingsBackup` / `SettingsSwitch` 六个文件
- **`ui/HomeScreen.kt`** 806 → 479 行：主视觉卡＋游戏行卡搬到 `ui/HomeCards.kt`（350 行）
- **`ui/FinchViewModel.kt`** 551 → 285 行：255 行 HLTB 英文名解析链搬到 `ui/HltbFetch.kt`
- **关键决策**：只做搬运，**函数体一字未改**——绘制顺序、颜色、间距、弹簧参数全部原样。
  视觉零变化是可验证的约束（用户明确要求），任何顺手优化都会让这次重构失去验收标准
- **关键决策**：拆分后的组合函数用 `internal` 而非 `public`。它们在同一个 package 里互相调用，
  没有跨模块需求；`private` 又不行（跨文件）。`internal` 既满足可见性又不扩大公开 API
- **关键决策**：`fetchHltbTimes` 抽成**扩展函数**而不是搬进新的子 VM。
  它只读 `gameDao` / `settings` / `updateGame`，挂在新 VM 上会引入状态同步问题；
  扩展函数保持「无新状态」的同时把 255 行从 `FinchViewModel` 里挪走
- **代价**：`gameDao` / `settings` / `updateGame` 必须由 `private` 放宽到 `internal`
- **坑**：扩展函数不会跟着接收者类型一起被带进作用域，`HltbSection.kt` 需显式
  `import dev.cao.finch.ui.fetchHltbTimes`，漏了就是 `Unresolved reference`
- **验收**：编译 0 warning、143 条单测全过、视觉与 v0.22.0 逐屏一致

## v0.24 ✅ —— 年度报告 ＋ 库存漏斗（DB 不变）

**为什么做**：原 v0.20 主题，被玻璃化连续两版顶掉后一直悬着。总结页能「看切片」，
但看不到「这一年到底怎么回事」；库也越攒越多，缺一个把「想玩/在玩/搁置/通关」摆在一起的地方。

- **新增 `ui/report/YearReportData.kt`**：连续游玩天数（日期去重后找最长连续区间）、活跃天数、
  峰值月份／星期／单日、本年通关／入库（按 `completedAt` / `createdAt` 年份）、完成率、吃灰最久。
  全部无状态纯函数，UI 只负责排版
- **新增 `ui/report/YearReportScreen.kt`**：整页纵向叙事——总量／同比／目标 → 一句话总结 →
  今年通关清单 → 库存变动 → 热力／作息／平台／Top → 库存漏斗 → 页脚
- **新增 `ui/report/BacklogFunnelCard.kt`**：五段堆叠条 + 每段款数/占比/合计时长 + 完成率 + 吃灰三款
- **入口**：总结页页头加了「年度报告」按钮；年份取当前 `anchorMonth`，所以翻到 2024 年再点进去
  看到的就是 2024 的报告；`BackHandler` 与左上箭头都回原视图
- **关键决策**：不新增 DAO、不新增查询。年度报告直接复用总结页已有的 8 张卡片
  （`StatsCards.kt`）与战报海报渲染器——统计口径只有一份，两个页面不会算出两个数
- **关键决策**：漏斗五段**恒在**（计数 0 也渲染），堆叠条按固定槽位画。
  否则某一段为 0 时颜色会串位，读起来像数据错乱
- **关键决策**：老数据 `status = null` 按 `completed` 兜底成「通关/在玩」，
  与详情页 `statusResolved()` 完全同一口径
- **验收**：编译 0 warning、159 条单测全过（新增 16 条 `YearReportDataTest`）

## v0.25 ✅ —— PSN 真机联调 ＋ 详情页拆分 ＋ WebDAV 云备份（DB 不变）

**为什么做**：最后三条候选一次清空——PSN 从 v0.13 挂到现在的技术债（终于有真 npsso 可实测）、
`GameDetailScreen` 是剩余唯一超大 UI 文件、WebDAV 是「换机/多端」唯一不靠服务器又不太贵的解法。

### PSN 真机联调：三个只有在真实账号上才暴露的问题

- **媒体 App 被当游戏导入**：真机 gamelist 除 `ps5_native_game` / `ps4_game` 外还有
  `ps5_web_based_media_app`（bilibili）与 `ps5_native_media_app`（Apple Music），
  **它们同样带 `playDuration`**（`PT41M21S` / `PT5M34S`）。原逻辑「有游玩时长就收」
  会把两个 App 变两款假游戏。新增 `PsnClient.isPlayableCategory()`：空值按可玩处理（宁多勿丢），
  否则只认 `_game` 结尾
- **带 ™ 的官方名认领不到老条目**：PSN 返回 `Uncharted™: The Nathan Drake Collection`，
  库里手录的是 `Uncharted: The Nathan Drake Collection`，`allByName` 精确匹配落空 → 每次同步新建一条重复。
  新增 `NameVariants.matchKey()`（剥商标装饰符号 → 小写 → 压空白），`SyncEngine.runPSN`
  在精确匹配落空后查一次归一索引
- **refresh_token 有效期差一个量级**：实测 `refresh_token_expires_in = 863999`（≈10 天），
  代码注释与设置页文案原写「约两个月」。三处文案统一，`ImportViewModel` 的「快过期」提示窗口
  从 7 天收到 2 天（10 天的票用 7 天窗口，授权后第 4 天起长期挂警告）
- **实测确认不用改的**：`playDuration` 是 ISO-8601；`titleId` 形如 `PPSA34579_00`；
  奖杯批次**带「0 奖杯集」条目不会整批失败**（HTTP 200 + 空数组），
  `fetchTrophiesForTitles` 里「必须退回逐个查」的注释假设不成立（代码留着无害）；
  refresh 换票时 `refresh_token` 不轮换、旧票可重复用，「立即写回」仍保留

### `GameDetailScreen` 拆分（669 → 约 260 行，视觉零变化）

- 抽出 `ui/GameDetailCards.kt`：`DetailCover` / `DetailTitle` / `TimerConsole` / `DetailStatRow` /
  `RecordGapNote` / `StatusRatingCard` / `ThoughtsCard` / `SessionsCard` / `DetailTopBar` /
  `CoverCircleButton` / `TrophyCard` + `TrophyCount`
- **关键决策**：封面把原来的 `Animatable` 改成传 `coverScale: Float`，状态对象留在主函数——
  否则子组件会绑死动画实现，以后换动效要改两处
- **踩坑**：`Icons.AutoMirrored.Filled.ArrowBack` 需要单独
  `import androidx.compose.material.icons.automirrored.filled.ArrowBack`，写全限定名会 Unresolved

### WebDAV 云备份

- 新增 `data/WebDavClient.kt`：探活（PROPFIND Depth 0，目录不存在先 MKCOL）／上传（PUT）／
  列出（PROPFIND Depth 1）／下载（GET），HTTP Basic 认证，**从不删除远端文件**
- 命名 `finch-cloud-yyyyMMdd-HHmmss.zip`，恢复按文件名时间戳取最新
- `BackupManager.exportBytes()` / `restoreFromBytes()` 与已有 zip 导出/恢复复用同一套写入与
  schema 校验，不复制代码
- 设置页「数据安全」分组新增「云端备份」卡：地址／账号／应用密码 + 保存并测试 / 上传 /
  从云端最新恢复（destructive 二次确认）
- **关键决策**：密码走已有的 Keystore 加密路径（`readSecret`/`writeSecret`），与 Steam Key、
  PSN token 同级；**不做后台定时上传**——网盘流量与密码都在用户手里，开关只表示「保留配置」
- **关键决策**：只上传不删除、不做增量合并。冲突合并需要一套真正的版本协商，
  而一周一份整库 zip（几百 KB）的代价远低于写错合并逻辑丢数据的代价

- **验收**：编译 0 warning、177 条单测全过（PSN 7 条 + WebDAV 11 条）

## v0.26 ✅ 已交付 —— 总结页口径修复（DB 不变）

**为什么做**：三处都是「显示得不对」而不是「功能不够」——总结页复读出三个问题：
只选一个月时作息里上一周的数据还占着位置（那不是「作息」，是「这个月的作息」）；
高峰时段把整条会话算进开始那一小时，20:00 玩到 02:00 被记成「20 点玩了 6 小时」；
「活动」卡与热力图表达同一件事；本月总时长 hero 是主题色实色渐变，跟本页其它玻璃卡摆在一起像拼贴。

- **作息 / 高峰时段改口径**：固定看最近 90 天（`RHYTHM_DAYS`），不再跟当期月/年走；
  新增 `ui/StatsRhythm.kt` 的 `partitionRhythm(spans, from, to, zone)`，按小时切段、
  按「有效时长／墙钟时长」占比摊到每一格，跨零点的会话落到各自日期的周几桶。
  暂停只能按比例摊（库里只存 `pauseAccumMs`，没有暂停起止），KDoc 写明。
- **新增 DAO**：`SessionDao.observeSessionSpans(fromMillis, toMillis): Flow<List<SessionSpan>>`
  只捞区间与有效时长，**删掉** `observeWeekdayTotals` / `observeHourTotals`（原口径的根因）。
  新增 `data/RowPojos.kt` 的 `SessionSpan(startMillis, endMillis, effectiveMs)`。
- **删「活动」卡**：`StatsCards.kt` 的 `ActivityCard` / `BarChart` / `Bar` 整段移除——
  它与热力图是同一份 `dailyTotals` 的两种画法，热力图信息更密（还能看连续与断档）。
- **hero 改玻璃**：`HeroTotalCard` 从 `.shadow + Brush.linearGradient(primary→tertiary)` 换成
  `GlassSurface(style = GlassStyle.Hero, shape = FinchShapes.hero)`，文字从固定 `Color.White`
  换成 `onSurface` 系；关掉「全面玻璃化」时由 `SolidPanel` 接管，不会退回刺眼的纯色。
- **改动范围**：`ui/StatsCards.kt`（-107 行）、`ui/StatsScreen.kt`、`ui/report/YearReportScreen.kt`、
  `ui/FinchViewModel.kt`、`data/FinchDaos.kt`、`data/RowPojos.kt`；新增 `ui/StatsRhythm.kt`
  与 `ui/StatsRhythmTest.kt`（7 条）。
- **验收**：编译 0 warning；单测新增 7 条覆盖「两小时各分一半 / 跨零点换天 / 暂停按比例摊 /
  窗口裁剪 / 零长度脏数据 / 周几 0=周日 / 空输入」。

## v0.26.1 ✅ 已交付 —— 删掉标签功能（DB 21→22）

**为什么做**：标签是 v0.19 加的「记录更细」的一半，上线后没有任何一次用它得出结论——
「主线 8 小时 / 支线 3 小时」这种数字既不影响玩什么，也不影响买什么，只让每次记录多两次点击。
真正会写的那个字段是备注（记这次玩到哪了），备注留下来。留着 tag 列还要让每次插入多带一个
没人读的字段，索性连列一起删。

- **删除的入口**：记录页顶部胶囊筛选条（`TagFilterRow` + `tagFilter` state + 「这个标签下没有记录」
  这套分支）、编辑弹窗里的 `TagPicker`（四档预设 + 自定义）、记录卡上的标签徽章、详情页会话行的「· 标签」。
  现在记录页只有一种视图：最近 300 条按天分组。
- **删除的统计**：总结页「标签分布」卡（`TagDistributionCard`，-66 行）、年度报告里的同一张卡、
  `SessionDao.observeTagTotals/observeTagTotalsForGame/updateTag`、`FinchViewModel.tagTotals/tagTotalsForGame/setSessionTag`
  （`setSessionTag` 本来就是零调用者的死方法）。
- **战报海报**：三格速览第三格「主打标签」改成「日均」（有记录的那些天的平均时长，
  `ReportPoster.dailyAverageLabel`）——原来那个格子是海报上唯一的标签出口。
- **`play_sessions.tag` 真删**：`MIGRATION_21_22` 重建表（保留 `id/gameId/startTime/endTime/source/
  pauseAccumMs/pauseStartedAt/note` + 两个索引 + 外键 CASCADE），DB 21→22。历史迁移
  `MIGRATION_19_20`（ADD COLUMN tag）**保留不动**——迁移链要能重放，改历史迁移等于让老库升不上来。
- **备注能力保留**：`data/SessionTag.kt` 拆成 `data/SessionNote.kt`（只剩 `MAX_LENGTH = 120` 与
  `normalize()`），`updateSessionTimes` 去掉 tag 参数；`SessionTagTest` 换成 `SessionNoteTest`（3 条）。
- **改动范围**：`data/{PlaySession,RowPojos,FinchDaos,FinchDatabase,SessionTag→SessionNote}.kt`、
  `ui/{HistoryScreen,SessionEditDialog,GameDetailScreen,FinchViewModel,StatsCards,StatsScreen}.kt`、
  `ui/report/YearReportScreen.kt`、`ui/share/ReportPoster.kt`；删除 `SessionTagTest.kt`，新增 `SessionNoteTest.kt`。
- **验收**：编译 0 warning；`MigrationTest` 加 `v21升级到当前_数据保留` 与
  `v21到22_标签列被移除_备注与其余数据保留`（PRAGMA 里无 tag、note 与时长口径不变）。

---

## v0.27.0 ✅ 已交付 —— 作息按周＋通关超出＋白金庆祝（DB 不变）

**为什么做**：用户报的一个读法问题暴露了 v0.26 的取舍有坑——「周五周六周日还没玩怎么又有时间了」。
90 天滚动窗口本身没错（周几/几点确实需要多天样本才有意义），但它把上周、上上周的周末也摊进来，
看着就像本周的。另外两件是用户直接提的：玩得比标准通关时间还长时想看见超了多少；
拿到白金时想有个 PS5 那样的反馈。

- **作息改按自然周独立**：`ui/StatsRhythm.kt` 新增 `weekStartOf(date)`（`DayOfWeek.value - 1`
  天回退，周一为一周起点）。`StatsScreen` 的取数窗口从「最近 90 天」改成「本周一零点 ~ 下周一零点」，
  与月/年切换脱钩；`RHYTHM_DAYS` 常量删除（全仓库零引用）。
- **周切换**：`RhythmCard` 新增 `weekStart` / `thisWeekStart` / `onWeekChange` 三个可选参数
  （默认 null 时行为与原来一致，年度报告不用翻周）。卡片顶部 `←` / 标题 / `→`，本周显示「本周」，
  其他周显示 `M/d – M/d`；右箭头 `enabled = !atCurrent`，翻不到未来。
- **没记录也保留卡片**：月视图下卡片恒渲染（原来 `weekday` 为空就整张卡消失，那样就再也翻不回上周）。
  空周 7 行都显示 `0m`。
- **年度报告的作息改看整年**：原来借的是同一个 90 天窗口，名不副实；改成直接用当期
  `viewModel.sessionSpans(fromMillis, toMillis)` + `partitionRhythm`。
- **通关进度写出超出／剩余**：`data/GameProgress.kt` 新增 `mainOverrunMin` / `mainRemainingMin`。
  单独存在的理由是 `progressFraction` 会把比例钳到 1，进度条本身永远看不出超了多少。
  `HltbSection.kt` 在主文案下加一行（超了用 `tertiary` 着色），超出时再补一句离支线／全收集还差多少。
- **白金庆祝**：`ui/gamedetail/PlatinumCelebration.kt` 全 Canvas 手绘奖杯（杯身 Path、两侧
  `drawArc` 把手、杯脚与底座、背后径向光晕、扫过的高光），3400ms 三段时间轴。
  **没有引入任何外部素材**——零资源体积、无版权问题、不依赖网络。
  「首次获得」由 `data/PlatinumWatch.kt` 判定：同步前拍 `游戏id → 白金数` 快照，同步后只认 0→≥1；
  播完把 gameId 记进 `settings.platinumCelebratedGameIds`（否则每次同步都重弹）。
  两条 PSN 同步入口（`FinchViewModel.syncNow`、`ImportViewModel.syncPSN`）都接上；
  挂在 `FinchAppScaffold` 根 `Box`，哪个 tab 都能弹；实验性开关默认开。
- **改动范围**：`data/{GameProgress,PlatinumWatch,SettingsStore}.kt`、
  `ui/{StatsRhythm,StatsCards,StatsScreen,FinchViewModel,ImportViewModel,ImportScreen,FinchAppScaffold}.kt`、
  `ui/gamedetail/{HltbSection,PlatinumCelebration}.kt`、`ui/report/YearReportScreen.kt`；
  新增 `GameProgressTest.kt`（5 条）、`StatsRhythmTest` 补 4 条周起点用例。
- **验收**：编译 0 warning；测试 183 → 192 全过；DB 仍 22，无迁移。

---

## v0.28.0 ✅ 已交付 —— PSN 港服日程与价格折扣（DB 不变）

**为什么做**：用户问「日程能对接港服 PSN 商店吗，加个显示价格和折扣的功能，先找找 git 上有没有现成的」。
先按「给现有日程补价格」验证可行性，结论是补不动：游民 2027 年那批 45 个候选里，商店目录 + 名字相似度
只命中 7 个（15%），旧 chihiro 搜索只命中 1 个（2.2%）。原因两层——写法不同（游民「：」「重制版」「4」，
港服「～」「Revival」「４」），以及**2027 年的游戏港服根本还没上架**，没上架就没有价格。
所以改成让商店自己当数据源：用户选定「PSN 单独做一个日程数据源」，不依赖跨源匹配。

- **接口**：`web.np.playstation.com/api/graphql/v1/` 的 Apollo persisted query。照抄
  mrt1m/playstation-store-api（MIT）的请求形状与 sha256 白名单，**不引入任何依赖**（PHP/TS/Python
  的库都不能用于 Android）。用到的三个 op：`categoryGridRetrieve`（目录）、`metGetProductById`
  （补发售日，单条 14KB/1.2s）、`metGetConceptByProductIdQuery`（取 campaign `endTime`）
- **只认三个 header**：浏览器 UA + `x-psn-store-locale-override: zh-hans-hk` +
  `apollo-require-preflight: true`。少了 locale 头会静默返回英区价格；少了 preflight 头直接 400
  「blocked as a potential Cross-Site Request Forgery」。**商店接口不需要任何 token**，与
  `data/PsnClient.kt` 那条 npsso→Bearer 链无关
- **预购**：PS5 类目按 `productReleaseDate` 降序首 250 条 → 70 个 `PREORDER` SKU → 按 `npTitleId`
  收成 33 个标题 → 8 并发补发售日（33/33 成功）。同日多档优先 `FULL_GAME` 本体
- **折扣**：`AllDeals` 类目 235 条 → 55 个带 `discountText` 的 SKU → 45 个标题。截止日抽 3 条查
  campaign，实测三条 `endTime` 完全一致（同一促销期），故整组共用一个截止日，不做 N+1
- **9 秒**：目录 / 折扣 / 补日期 / 抽截止日四条线 `async` 并发；`PsnStoreClient` 用专用
  `OkHttpClient`（`maxRequestsPerHost = 8`，默认 5 会把 33 个同域请求卡住）。实测 9.0s
- **缓存**：成功把 `Feed` 手写成 JSON 存 SharedPreferences（`psn_json`），失败回落上次缓存，
  离线也能看上次的价格；缓存也空才向上抛
- **UI**：`UpcomingScreen` 行内 `PriceTag`（现价、划线原价、`-70%` 角标），折扣条目下再加一行
  `saleEndText`（「优惠至11月20日（还剩10天）」）；分组 `buckets` 新增 `"deal"` 桶，
  组标题 trailing 显示「至11月20日」
- **改动范围**：新增 `data/PsnStoreClient.kt`、`test/.../PsnStoreClientTest.kt`；
  `ui/{UpcomingViewModel,UpcomingScreen}.kt` 接入枚举、取数分支、`fromPsn`、价格字段与分组
- **三个实测才暴露的坑**：① `JSONObject.optString` 对 JSON null 返回字面量 `"null"`，
  导致所有原价游戏都被判成打折 → 新增 `strOrNull()`；② PS4/PS5 是两套 `npTitleId`，
  同款在折扣榜出现两次 → 按 id 去重后再按清洗名去重；③「全部折扣」混着 PS+ 库内免费
  （`discountedPrice` 是「包含」）与 DLC → 按「价格可解析出数字」+ 排除「(追加内容)」滤掉
- **验收**：编译 0 warning；测试 192 → 210 全过（`PsnStoreClientTest` 18 条）；DB 仍 22，无迁移。
  **本机无连接设备、无 AVD，未做真机验证**——用 Robolectric + 真实港服响应跑通生产解析链路代替

---

## DB 演进一览

| DB | 版本 | 变更 |
|----|------|------|
| 8 | v0.12.2（旧基线） | `favorite/completed/completedAt/rating/thoughts` |
| 9 | v0.13.x（已交付） | `games.status + statusUpdatedAt`（已通关回填 COMPLETED）；`play_sessions.pauseAccumMs + pauseStartedAt` |
| 10 | v0.14.0（过渡） | `games.priceCny + priceFetchedAt`（回本率引入；v0.14.1 移除，仅作迁移垫脚） |
| 11 | v0.14.x（已交付） | 重建 games 表去掉价格列（与 v9 表结构一致） |
| 12 | v0.15.0（已交付） | 新表 `release_follows`；`games.hltbMainMin` |
| 13 | v0.15.1–0.15.3（过渡，已移除） | `games.hltbExtraMin + hltb100Min + igdbId`（IGDB/HLTB 引入；v0.15.4 移除，仅作迁移垫脚） |
| 14 | v0.15.4（过渡） | 重建 games 表去掉 IGDB/HLTB 列（与 v12 表结构一致） |
| 15 | v0.15.5–0.15.12（已交付） | 加回 `games.hltbExtraMin + hltb100Min`（HLTB 写回；v0.15.6 改走中转 API，DB 不变） |
| 16 | v0.15.13+（已交付） | 重建 `play_sessions` 统一 `pauseAccumMs` DDL（实体补 `defaultValue="0"`，升级装/新装一致） |
| 17 | v0.17.0（已交付） | `games` 加奖杯 6 列（`trophyPlatinum/Gold/Silver/Bronze/Progress/UpdatedAt`）；`MIGRATION_12_13` 补建 `index_release_follows_key`（v12 新装库升级崩溃修复） |
| 18 | v0.18.6（已交付） | `play_sessions.estimated`（0=真实/1=云端对账摊出的推算历史）；`MIGRATION_17_18` 回标旧 STEAM/SWITCH/PS 会话为估算，区间统计加 `estimated = 0` 过滤 |
| 19 | v0.18.8（已交付） | 移除 `play_sessions.estimated`（`MIGRATION_18_19` 先 `DELETE ... WHERE estimated = 1` 清推算行，再重建表去列）；取消「按官方累计差额摊历史会话」，记录只存真实会话 |
| 20 | v0.19.0（已交付） | `play_sessions.tag TEXT`（`MIGRATION_19_20`，无 DEFAULT；null = 未分类）；会话标签 + 记录页筛选 + 总结页标签分布；时长目标走 SettingsStore 不动 DB |
| 21 | v0.19.1（已交付） | `play_sessions.note TEXT`（`MIGRATION_20_21`，无 DEFAULT；null = 没写）；单条记录备注，记录页/详情页可写可看，不进统计口径 |
| 22 | v0.26.1（已交付） | 重建 `play_sessions` 去掉 `tag` 列（`MIGRATION_21_22`，保留 `note`）；标签功能整体删除，标签相关 DAO/ViewModel/卡片/筛选与海报格全部移除 |
| 23 | v0.29.0（已交付） | `release_follows` 加 5 列（`priceText` / `basePriceText` / `discountText` / `saleEndIso` / `productId`，`MIGRATION_22_23` 是 5 条 `ALTER TABLE`）；愿望单价格快照 |

备份恢复逻辑（`BackupManager.validate()`）按 `FINCH_DB_VERSION` 校验，跨版恢复走 Room 自动迁移，老备份可读。

## 明确不做

- 启动自动同步（README 已定，不改）。
- 账号体系＋自建服务器同步（成本爆炸）。v0.25 已用「用户自带 WebDAV」满足多端备份需求，不自己承担同步后端。
- 前台应用自动识别在玩什么（`UsageStats` 权限重、耗电、易被差评）。
- 国际化（README 已定，不做）。

## 建议的动手顺序

1. **v0.13 ✅ 已交付**：状态＋暂停＋编辑，一版让“记”可信。
2. **v0.14 ✅ 已交付**：热力图＋作息＋战报分享 v1，让“看”值得分享。
3. **v0.15 ✅ 已交付**：发售关注＋推送、通关进度条，WorkManager 基建一次到位。
4. **v0.16 ✅ 已交付**（v0.16.0）：自动备份＋点查更新（复用 WorkManager），纯工程版。
5. **v0.17 ✅ 已交付**（v0.17.0）：PS 奖杯同步＋小组件扩展（徽章/预算已砍）。
6. **v0.18 ✅ 已交付**（v0.18.0）：Liquid Glass 界面重构（设计系统＋逐屏重做＋性能修复），纯前端版。
   - 后续热修：v0.18.1 奖杯映射、v0.18.2 总结页瘦身、v0.18.3 时长口径统一、v0.18.4 通关判定、v0.18.5 记录补齐（均 DB 不变）
7. **v0.19 ✅ 已交付**（v0.19.0 / v0.19.1）：记录粒度——会话标签＋标签筛选＋标签分布、时长目标、单条备注（DB 20→21）。
8. **v0.20 ✅ 已交付**（v0.20.0 / v0.20.1）：全面玻璃化——实验性开关＋双路渲染、设置页折叠分组、进场动画；热修补齐"玻璃只有底栏看得出来"与"动画只播一次"。
9. **v0.21 ✅ 已交付**（v0.21.0）：玻璃变浓（纵深变形＋边缘色散）＋背景可换三预设。
10. **v0.22 ✅ 已交付**（v0.22.0）：战报图片海报 v1——1080×1920 竖版海报、预览 / 分享 / 存相册、FileProvider。
11. **v0.23 ✅ 已交付**（v0.23.0）：清理版重构——`StatsScreen` / `ImportScreen` / `HomeScreen` / `FinchViewModel` 四个巨型文件拆分，视觉零变化。
12. **v0.24 ✅ 已交付**（v0.24.0）：年度报告 ＋ 库存漏斗——新增 `ui/report/` 三个文件，复用既有卡片与海报。
13. **v0.25 ✅ 已交付**（v0.25.0）：PSN 真机联调 ＋ `GameDetailScreen` 拆分 ＋ WebDAV 云备份——三条候选一次清空。
14. **v0.26 ✅**：总结页口径修复——作息/高峰时段改 90 天窗口并按时长摊分、删「活动」卡、hero 改玻璃。纯修显示，无新功能。
15. **v0.26.1 ✅**：删标签功能——会话标签、记录页筛选、总结页标签分布、战报主打标签全部移除，`tag` 列真删（DB 21→22）。减法版，备注功能保留。
16. **v0.27.0 ✅**：作息按自然周独立（可翻页）＋ 通关进度写出超出/剩余 ＋ 白金奖杯手绘庆祝。修读法问题 + 两处手感，DB 不变。
17. **v0.28.0 ✅**：日程页第五个源「PSN 港服」——预购新作 + 正在打折，行内出原价划线／折扣角标／截止日；照抄商店 persisted query，无依赖无 token，9 秒出结果并落本地缓存。
18. **v0.29.x ✅**：**还债轮**——照 `docs/CODE_REVIEW_2026-11-12.md` 与 `docs/UI_REVIEW_2026-11-13.md` 逐条过。0.29.0 把日程源收敛到三源 + 加愿望单（DB 22→23）；0.29.1–0.29.3 日程卡片三次重排（入口回页头 → 价格独立成列 → 卡高 186→120dp）；0.29.4 主页控件区砍掉一半高度 + 新增 `accentText` token + 48dp 命中区 + `GameNameIndex`；0.29.5–0.29.6 按钮按压反馈两次修复（手绘判定 → interactionSource）；0.29.6 顺带把 UI 审查第 0 轮九条纯 bug 全落（clip 顺序、Tile 降档、弹层置空 backdrop、热力图 remember、每个 Tab 独立保存树、ImageRequest remember、搜索不拉回顶部、删 Motion.kt、错误原因分流）；0.29.7 补上审查点名但前几个版本漏掉的两条（徽章对比度、快照时刻），并把预览画廊与 Robolectric 离线化补进来；0.29.8 把排行口径与作息对齐（周/月切换，两卡共用 `weekStart`）。

### 下一步候选（v0.30 起，均未拍板）

按 `docs/UI_REVIEW_2026-11-13.md` 的分批路线，剩下的活按「要不要产品决策」分开：

**不需要决策、可直接做**

- 对比度剩下的三处（详情页悬浮顶栏 ≈2.0:1、「计时中」红徽章 3.91:1、选中态实底白字 3.70:1 → 需先定 `onPrimaryStrong` 用哪个值，只建一个 token）
- 视觉方向 B「数据与交互分色」（`dataScale` / `PlatformPalette` / `MedalPalette`）——纯 token，零风险
- 视觉方向 C「`FinchNumber` 数字系统」（`tnum` + 单位降档，解决计时器/价格抖动）
- `finchClickable` 的无条件 `graphicsLayer`（`Tokens.kt:101-104`，两行改动可在稳态省掉全部 RenderNode）
- 卡片三档归位：现在 `StoreEntryCard` 是 `Tile+card(24)`、`HistoryScreen` 是 `Tile+tile(18)`、`GameRowCard` 是 `Card+card(24)`，三种组合
- `StatsCards.kt` 744 行拆 4 个文件（纯搬运，单独 commit）

**需要先拍板**

- **降价提醒**：愿望单现在只承诺「攒价格」，`ReleaseCheckWorker.kt:51-52` 的唯一判据是 `days in 0..notifyDays`，价格变化永不触发；`syncFollowPrices` 同步了价却不比较不通知。要么补（`ReleaseFollow` 加 `prevPriceText`/`lastNotifiedAt` + 新 channel），要么把文案从「降价会提醒你」改成「收藏到愿望单」——**不能继续挂着假承诺**
- 取消关注单击即删、无确认无撤销（`WishlistPane.kt:162`）
- 日程页三分段（时间轴 / 折扣 / 愿望单）+ tab 改名「发现」
- 方向 A「中景补位」（需单独视觉评审，别与 Tile 降档同批）

**基建**

- `:benchmark` 模块 + 10 个 `testTag`（预览画廊已解决「不用真机也能看」，还没解决「自动化测」）
