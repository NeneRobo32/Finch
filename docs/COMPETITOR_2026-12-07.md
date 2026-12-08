# 竞品参考：发售日程与折扣（2026-12-07）

对比对象：**GameNotes v2.2.0**（用户提供的 APK，已解包实测资源与 dex 字符串）、
**IsThereAnyDeal**（网页实测抓取）、**二柄 / 小黑盒 / Jump**（移动端同类，站点反爬未直连，按公开产品形态列）、
**Deku Deals / PSDeals / SteamDB**（Cloudflare 403，未取到正文）。

---

## 一、Finch 现状（源码核对，不是猜测）

| 能力 | 现状 | 证据 |
|---|---|---|
| 日程源 | PSN 港服 / 游民星空 / eShop 三源 | `UpcomingScreen.kt`、`UpcomingViewModel.kt` |
| 港服折扣 | 「预购前沿」+「正在打折」两组，行内现价 / 划线原价 / `-N%` 角标 / 还剩 N 天 | `PsnStoreClient.kt`、`UpcomingScreen.kt:552-664` |
| 关注落库 | `release_follows` + 价格快照四列（priceText / basePriceText / discountText / saleEndIso） | `FinchDatabase.kt:324-327` |
| 提醒 | **只有发售提醒**：`ReleaseCheckWorker` 每天跑一次，notifyDays 默认 3 | `notify/ReleaseCheckWorker.kt` |
| 汇率 | `fx.json`（ECB，USD/JPY/HKD）只用于 CNY 估算 | `assets/deals/fx.json` |
| 历史价格 | **无**。每次拉取覆盖快照，不留时间序列 | `assets/deals/ps-hk.json` 单份快照 |
| 史低 / 降价提醒 / 捆绑包 | **无** | 全库 grep `低|price.*history|alert` 无命中 |

> Finch 的「正在打折」是**此刻的切片**，不是**一段时间的趋势**。这是与竞品最大的差距。

---

## 二、GameNotes 的做法（解包实测）

APK 18.4 MB，`assets/` 下三类离线数据：

1. `assets/deals/` —— `ps-hk/ps-us/ps-jp`、`hk/jp/us`（eShop）、`fx.json` 共 6 份折扣快照
   - 统一 schema：`schemaVersion / store / region / timezone / currency / updatedAt / status / gameCount / saleCount / countScope / source / games`
   - `games[]` 字段：`id / title / publisher / platform / platforms / kind / releaseDate / price / originalPrice / currency / discountPercent / saleStartsAt / saleEndsAt / url / image / imageFallback`
   - 实测：ps-hk 2298 条、eShop hk 2130 条；折扣分布 -50% 367 条、-60% 279、-70% 223
   - **source 里带 `coverage` 与 `notes`**，明确写「PS Store 未在此公开列表提供统一的优惠结束时间，购买前以官方商品页为准」——把数据可信度当一等信息展示
2. `assets/ns_catalog/data/` —— Switch/Switch 2 **按年份切的发售目录**（2017-2018 … 2025-2027 逐份）
   - 条目字段比 Finch 细得多：`release.date/month/year/precision`（精度分级）、`physical/physicalCode`（卡带/数字）、`languageStatus`（中文化确认状态）、`exclusivity`、`regions[]`、`priceLabel`、`sourceEvidence{sheet,row,template,versionCode}`
3. `assets/deals/fx.json` —— ECB 每日汇率，带 `quoteDate` 与 `source.url`

dex 字符串侧值得注意：
- **倒计时列表上限 24 款**（"倒计时列表已满（24 款）"）—— 主动限流，防列表膨胀
- **发售日精度分级**：`发售日期 YYYY-MM-DD` / 「发售日未公布」/ 可关「按账号分别显示」
- **汇率降级**：「汇率不可用时仅显示当地价格」「使用已缓存汇率估算 ·」
- **试玩版合并**：「N 组试玩版，可在「合并来源」查看或拆分」

---

## 三、IsThereAnyDeal 的做法（网页实测）

`/deals/` 的筛选器就是一张需求清单：

- **排序**：Hottest games / Newest deals / **Highest price cut** / Lowest price / **Expiring soon** / Release date / Most popular / **Most waitlisted** / Players on Steam / Steam reviews / Metacritic
- **价格档**：Below ¥5 / ¥25 / ¥50 / ¥150
- **降幅档**：At least 25% / 50% / 75% / 90% off
- **Deal Flag 三档（最有价值）**：`N` = 新史低、`H` = 史低、`S` = 全站最低价
- **产品形态**：Without DLCs / Without Packages
- 另有 `/bundles/`：Live / Expired / Pending，按发布时间、过期时间、捆绑包内游戏数排序

---

## 四、可直接借鉴的清单（按性价比排序）

### P0-1 史低标记（N / H / S 三档）
竞品的「值不值得现在买」全靠这一个角标。Finch 已经有 `discountText` 角标位（`FinchBadge`），
只要在本地留下历史，就能多渲染一个 `N`/`H` 小徽章，视觉成本几乎为零。

### P0-2 本地价格历史 + 迷你曲线
Finch 现在每次拉港服数据都**覆盖** `ps_json` 缓存（`UpcomingViewModel` 的 `KEY_PSN_CACHE_AT`）。
改成「追加一行快照」而不是「覆盖」，就有了时间序列：
- 新表 `price_history`（`storeId, region, price, originalPrice, discountPercent, seenAt`）
- 详情页 / 日程行下方画 30 天迷你折线
- 有了历史，P0-1 的史低判定和 P0-3 的降价提醒都是免费副产品

### P0-3 降价提醒（比发售提醒更刚需）
现在 `ReleaseCheckWorker` 只扫发售日。同一套 WorkManager 基建可以扩成：
- **任意降价**：关注价 < 上次快照价 → 推
- **目标价**：用户给愿望单条目填一个心理价（如 `HKD 200`），跌破就推
- **史低**：首次出现 `H` 标记时推
- 复用 `notifiedFor` 的同 key 同日去重逻辑，不必新造轮子

### P1-4 排序与筛选（抄 ITAD 的两个）
- **降幅最大**（`discountPercent DESC`）
- **即将结束**（`saleEndsAt ASC`）—— Finch 已经有 `saleEndIso`，只差一个排序入口
- 说明：港服数据 `saleEndsAt` 常为 null（source.notes 已说明），需要用 eShop 侧补齐，或在 UI 上如实标「截止日未知」

### P1-5 发售日精度分级（抄 GameNotes）
Finch 现在是 `dateIso` 或 `releaseText` 二元。GameNotes 的 `precision: day|month|year` 更诚实：
- `2026-01-15` → 「还有 39 天」
- `2026-01` → 「2026 年 1 月」
- `2026` → 「2026 年内」
- `null` → 「发售日未公布」
避免把「只有月份」的条目算成精确倒计时，这是当前 *「发售日未公布」* 之外的真实空白。

### P1-6 日历视图
日程页目前是列表。竞品普遍提供**月历格子**（哪天有几款发售），点格子筛列表。
Compose 里就是一个 7×N 网格 + 角标数字，不需要新依赖。

### P2-7 捆绑包追踪
ITAD 的 `/bundles/` 是独立一级入口。Finch 若做，最小形态是：愿望单命中捆绑包 → 提示「该捆绑包含你关注的 N 款」。数据源需要另找（Humble/Fanatical 有反爬）。

### P2-8 多区比价
Finch 的 `fx.json` 已经有 USD/JPY/HKD 三币种，但只有港服接了实时价。
GameNotes 直接打包了 `ps-us` / `ps-jp` 快照 —— 说明多区抓取是可行的。
最小形态：同一游戏在 HK/US/JP 三区的当前价并列，按汇率折算 CNY，标出最便宜区。

### P2-9 实体版 / 数字版 / 语言支持标记（抄 GameNotes 的 ns_catalog）
- `physical: cartridge` → 「Switch 2 卡带」
- `languageStatus: confirmed` → 「中文已确认」（vs 「中文未确认」）
- `exclusivity: nintendo-exclusive` → 「独占」
这三项对「要不要买港版/日版」的决策权重很高，且**不需要新数据源**——eShop 侧本来就带。

### P2-10 心愿单上限 + 已发售归档
GameNotes 的「倒计时列表已满（24 款）」是刻意的注意力约束。
Finch 的发售提醒若用户一路 ☆ 到底，通知会疲劳。建议：关注列表超过 N 款时提示，已发售条目自动归档到「已发售」分组。

---

## 五、不建议照搬

| 竞品做法 | 原因 |
|---|---|
| 云端服务器抓价 | 违反 Finch「本地优先，零服务器」规划原则（ROADMAP「规划原则」第 1 条） |
| 账号体系 / 社交 / 库存绑定 | 与「个人游戏时长记录」定位冲突，且拉高隐私面 |
| 实时全站比价（十几家商店） | 反爬成本高，收益集中在少数几个区，不如 P2-8 的三区精简版 |
| 抓取 PSDeals / Deku Deals 页面 | 实测 Cloudflare 403，长期不可靠；直连官方接口（现有 PsnStoreClient 路子）才是正解 |

---

## 六、版本切分建议

按 ROADMAP「一次只升一个 DB 版本」「功能版与重构版交替」：

| 版本 | 主题 | 内容 | DB |
|---|---|---|---|
| v0.30 | 价格有了记忆 | 新增 `price_history` 表；每次拉港服/eShop 追加快照；行内 `N`/`H` 史低徽章；详情页 30 天迷你曲线 | 23→24 |
| v0.31 | 提醒管起来 | `ReleaseCheckWorker` 扩成 `DealWatchWorker`：任意降价 / 目标价 / 首次史低三档；设置页开关 | 24（不变） |
| v0.32 | 日程看得完 | 降幅最大 / 即将结束两个排序；发售日精度分级；日历月视图 | 24（不变，精度字段跟 `release_follows` 同表加列 → 25 若落库） |

优先做 v0.30：它是 P0-1 / P0-2 / P0-3 的共同前置，且不改任何 UI 结构就能先出角标。
