# GameNotes v2.2.0 全量清点（2026-12-07）

包名 `com.clay.gamenotes`，versionCode 114 / versionName 2.2.0，minSdk 26 / targetSdk 35 / compileSdk 35。
APK 18.4 MB，195 个条目。以下全部来自 `aapt2 dump` + dex 字符串实测，非外部资料。

---

## 一、结构与技术面

| 项 | GameNotes | Finch |
|---|---|---|
| 自有类数量 | **33 个**（dex 5.3 MB 绝大部分是 Compose/Room/OkHttp） | 127 个 .kt |
| minSdk / targetSdk | 26 / 35 | 26 / 36 |
| CI/混淆 | 已 minify（类名全保留在 manifest 组件处） | `isMinifyEnabled = true` + proguard |
| 权限 | INTERNET / NETWORK_STATE / WRITE_EXTERNAL(max28) / WAKE_LOCK / RECEIVE_BOOT_COMPLETED / FGS | 多了 POST_NOTIFICATIONS、POST_PROMOTED_NOTIFICATIONS、FGS_SPECIAL_USE |
| 后台 | WorkManager（SystemAlarm/JobService 三件套齐全） | WorkManager（同） |
| 小组件 | **7 个 provider** | **1 个** |
| 网络依赖 | 无第三方 SDK，pure OkHttp | 同 |

**dex 只认出 33 个自有类**，说明混淆做得很彻底（`MainViewModel`、`GameRecord`、`GameSource`、`Filters`、`StatisticsRange`、`AccountOption`、`PurchaseDisplayCurrency` 是少数保留名）。

---

## 二、7 个小组件（Finch 只有 1 个）

```
archivewidget/
  ArchiveOverviewWidget        游戏总览
  ArchiveSevenDayWidget        七日游玩
  ArchivePreviousWeekWidget    上周游玩
  ArchiveMostPlayedWidget      本周玩得最多
  ArchiveRotationWidget        自动轮播（上四者轮换）
  ArchiveWidgetConfiguration   配置页
  ArchiveWidgetRefreshWorker   数据刷新
  ArchiveWidgetRotationWorker  轮播切换
countdown/
  CountdownWidget              发售倒计时（大）
  SmallCountdownWidget         发售倒计时（小）
  CountdownWidgetConfiguration 选游戏
  CountdownMidnightWorker      午夜刷新
  CountdownGame / UpcomingOfficialLink
```

三个可抄的点：

1. **午夜刷新 worker**（`CountdownMidnightWorker`）—— 倒计时类小组件的通病：过了零点不更新，显示「还有 3 天」其实已经是 2 天。它专门排了一个午夜任务来重算。Finch 的 `FinchWidget` 依赖 `updatePeriodMillis` 30 分钟兜底，跨日会有最长半小时的陈旧窗口。
2. **DATE_CHANGED / TIME_SET 广播**（`CountdownWidget` 的 intent-filter 实测有这两个 action）—— 系统改日期/改时区时立刻刷，不靠轮询。
3. **自动轮播** —— 用户加一个格子，内容按时间轮换（总览 → 七日 → 上周 → 本周最多）。Finch 的「今日 + 本周 + 本月 Top1」挤在一个 2×1 里，轮播能把它拆成不用取舍的形态。

---

## 三、多账号架构（Finch 是单账号）

dex 里的 `GameSource` / `AccountOption` 是这类架构的标志。文案侧证据：

- 「可添加多个账号，密码、验证码和授权链接请自行保管」
- 「多个账号的同一款游戏可合为一张卡片，并累加各账号时长」
- 「账号记录管理」—— 独立的按账号清理入口
- 「此操作也会影响卡片上的其他账号。只处理一个账号时，请使用「账号记录管理」」—— 说明它区分「按游戏操作」与「按账号操作」两个维度

对比 Finch：`SettingsStore.kt:225-231` 是 `KEY_STEAM_KEY` / `KEY_SWITCH_TOKEN` / `KEY_PSN_REFRESH`，每平台**一个**值。日服+港服双账号、Steam 小号，都装不下。

---

## 四、Xbox 支持（Finch 完全没有）

`sync/XboxContinuationWorker` + 微软设备码授权（device code flow），域名实测：`login.live.com` / `user.auth.xboxlive.com` / `xsts.auth.xboxlive.com` / `profile.xboxlive.com` / `achievements.xboxlive.com` / `titlehub.xboxlive.com` / `userstats.xboxlive.com`。

文案：「使用微软官方设备码授权，读取游玩历史、时长与成就，**不扫描完整购买库**」「在「账号」复制授权码，在微软网页登录并确认授权后，返回游戏笔记即可自动同步」「Xbox 同步为实验功能」。

Finch 只有 PC/Switch/PS 三平台（`Platform { PC, SWITCH, PS, Multi }`）。

---

## 五、备份合并（Finch 的真缺口）

GameNotes 文案：

> 「**保留已有编辑**」会合并备份并保留匹配记录的现有编辑。「**覆盖匹配记录**」会用备份替换匹配记录。已删除的游戏不会恢复。

Finch 现状 `data/BackupManager.kt:24`：

> 恢复会覆盖当前全部游玩记录，成功后由调用方重启进程让 Room 重新挂库。

两个恢复入口（`restoreFromBytes` / `restoreLatestAutoBackup` / `restore`）全部走「关库 → 覆盖 `finch.db`」。**从旧备份恢复 = 丢掉备份之后的所有记录**，没有任何合并选项。这是本项目里唯一一个「可能真的丢用户数据」的设计。

---

## 六、其它值得记下的细节

| 能力 | GameNotes 的做法 | Finch 现状 |
|---|---|---|
| 首次导入提示 | 首页「**待查看**」分组，列出本次同步新增的游戏，「两页数量有时会不同」还专门解释了 | 无，同步完直接进主页，用户看不出变化 |
| 试玩版 | 「一键隐藏试玩版」「N 组试玩版，可在「合并来源」查看或拆分」「选中的试玩版会并入对应游戏，时长相加」 | 无 demo 概念 |
| 导出图栏目 | 「点「编辑」可排序或删除栏目，选择会自动保存」 | `ReportPoster.kt` 六段固定（header/hero/statRow/topGames/activity/footer） |
| 封面裁切 | 「手动更换、修改网址或裁切过的封面会跳过」「裁切参数保存在本机」 | 有 `coverUrl`，无裁切 |
| 购买信息 | 独立「购买与版本」段：购买平台 / 购买形式 / 购买金额 / 购买形式图片 / 汇率估算 / 人民币估算 | v0.14.1 删掉了回本率与价格列（DB 11） |
| 自动同步频率 | 「每 6 小时自动同步一次」 | 启动时手动（下拉），`autoSyncEnabled` 开关 |
| 版本检查 | 「版本信息来自**游戏笔记支持站**」 | 查 GitHub Releases（国内常不通） |
| 隐私合规 | 内置整篇隐私说明 + 「联系开发者」+ 「同步详情」可复制诊断 | 无 |
| 打赏 | 「打赏入口仅展示开发者提供的收款码，不接入支付 SDK」 | 无 |

---

## 七、按「Finch 真实缺口 × 工作量」排序

| 优先级 | 能力 | 为什么值得 | 工作量 |
|---|---|---|---|
| **P0** | 备份合并恢复 | 唯一会丢数据的设计；GameNotes 给了现成的两模式文案 | 中 |
| **P1** | 小组件跨日刷新（午夜 worker + DATE_CHANGED） | 现有 1 个小组件就有跨日陈旧 bug，修起来小 | 小 |
| **P1** | 「待查看」新游戏分组 | 同步后没反馈是长期体验洞 | 小 |
| **P2** | 多内容小组件 + 轮播 | 把「今日/本周/本月」从取舍变成轮换 | 中 |
| **P2** | 导出海报栏目可编辑 | 海报已存在，加个栏目开关 | 中 |
| **P3** | 多账号 | 真实需求，但要动 `SettingsStore` 与 `Game` 的来源模型 | 大 |
| **P3** | Xbox 来源 | 加第四平台，认证链较长（device code + XSTS） | 大 |
| **P4** | 试玩版合并 / 封面裁切 / 打赏 / 内建隐私页 | 锦上添花 | 小–中 |

---

## 八、不建议抄

- **7 个小组件全抄**：Finch 的定位是「记账」，不是「桌面看板」。抄「午夜刷新」和「轮播」两个机制就够，不必堆数量。
- **内建整篇隐私政策**：那是上架 Google Play 的合规成本，Finch 走 GitHub Release 分发，不需要。
- **打赏入口**：与「零服务器、纯本地」的气质不合，且引入收款码图片维护负担。
- **资产打包离线快照**（GameNotes 塞了 14 MB 折扣 JSON）：Finch 已有实时抓取，打包只会让 APK 膨胀 3 倍并快速过期。
