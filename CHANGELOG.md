# 更新日志 (Changelog)

所有重要变更均记录在此文件中。版本号遵循语义化版本规范。

## [v3.1.0] - 2026-12-27

### Added
- **JVM 单元测试底座（APK 仍保持 0 运行时第三方依赖）**：接入仅测试期 JUnit 4，覆盖炸金花计分、扑克起点锁定滑选、川麻定缺排序、联机协议与 Peer 状态机、席位映射、斗地主叫分加倍状态机及牌局断点存档共 62 项自动化单测。
- **单机牌局轻量 JSON 断点存档与恢复（`SessionCheckpoint.kt`）**：零外部依赖纯 Kotlin 编解码器（`CURRENT_SCHEMA_VERSION = 1`），支持斗地主/跑得快、三地麻将、炸金花在切后台或被系统回收前自动保存断点，冷启动进入大厅弹窗提示继续或清空，损坏或不兼容版本自动安全兜底。
- **Android 14+ 联机前台保活与 mDNS 搜房兜底**：新增纯原生 `NetKeepAliveService`（`FOREGROUND_SERVICE_CONNECTED_DEVICE`，含系统限制优雅降级），并补齐 `WifiManager.MulticastLock` 与 `NsdManager`（`_queming._tcp.`）局域网搜房兜底通道。
- **标准三人斗地主轮流叫分与加倍流程（`DdzFlow.kt`）**：单机与联机统一升级为「随机首叫 → 顺时针轮流叫分比大小定地主（3 分即锁，全不叫首叫兜底）→ 发底牌亮底牌 → 从地主起顺时针轮流加倍 → 地主先出牌」。

### Fixed
- **修复炸金花 `A-3-2` 顺子/顺金计分倒挂与对子比牌缺陷（P0）**：`A-3-2` 统一按 `[3, 2, 1]` 计分（严格小于 `4-3-2`），对子先比对子点数再比单张散牌。
- **修复离线联机 Socket 泄漏与幽灵节点（P0）**：LAN 与蓝牙读循环补齐 `finally` 释放，`destroy()` 统一关闭活跃客户端 Socket；引入连接级 `PeerRegistry` 确保对端断开即时清理席位；改用单线程串行发送队列消除并发写流交错。
- **修复双机联机斗地主/跑得快牌局不同步与席位错位（P0）**：引入房主绝对席位映射 `OnlineSeatMapper`，客户端开局进入 `waiting_sync` 不再本地洗牌覆盖，禁止双端乱跑本地 AI，修复客户端房主与补位 AI 昵称对调、连过两家清桌及终局状态同步；同步放开联机客户端自身托管开关。

### Changed
- **操控与系统适配升级**：扑克手牌滑选改为「起点状态锁定」；川麻定缺花色固定排在手牌最右；升级 `compileSdk = 35` / `targetSdk = 35`，启用 `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` 与全出血绿绒牌桌，安全区 padding 内移至内容层彻底消除横屏挖孔黑边。
- 升级 `versionName = "3.1.0"`、`versionCode = 28`。

## [v3.0.3] - 2026-12-13

### Fixed
- **修复蓝牙/局域网直连反复弹窗「已与房主同步牌局」且手牌不停轮换变化（P0）**：
  - 移除 `NetManager.handleIncoming()` 中多余的 `if (isHost) sendJson(j)` 回声转发，避免蓝牙点对点或双房主状态下 `card_sync` / `mj_sync` 在两端无限乒乓死循环；
  - 改用显式 `btHosting` 标记，客户端主动 `connectBt()` / `connectLan()` 时自动关闭本地旧候客监听，杜绝双端同时判定为房主；
  - 消息新增 `senderId` 过滤本机回声包；斗地主与麻将 `card_sync` / `mj_sync` 增加房主免疫、`syncId` 去重与阶段提示文案同步。

## [v3.0.2] - 2026-12-13

### Fixed
- **修复点击「再来一局」必闪退（P0）**：新增 `detachView()` 安全解绑视图与 `dismissGameOverDialog()` 清理弹窗，在切换或重启牌桌前先停止定时任务；移除炸金花外层临时 `ScrollView`，同玩法点击「再来一局」改为原地开新局，彻底消除 `IllegalStateException: The specified child already has a parent`。
- **修复斗地主左右对手名片文字截断（P1）**：为 `leftBadge` / `rightBadge` 增加最小宽度并优化 `[地主]` 与 `余 XX 张 / 🔥报单 / ⚠️报双` 的分行紧凑排布，避免出牌区挤压导致文字裁切。

### Changed
- **重构炸金花横屏一屏完整布局（P0）**：改为 4 层无滚动全屏翡翠牌桌（顶部精简栏、中间三栏对手与总奖池区、玩家手牌与动态金额操作按钮区、底部满宽深色金边金豆信息栏），在 360dp~420dp 横屏高度内零裁切。
- 升级 `versionName = "3.0.2"`、`versionCode = 26`，保持 `noCompress += "ogg"` 生效。

## [v3.0.1] - 2026-12-12

### Added
- 首个开源完整发布版：包含斗地主系列（经典 / 不洗牌 / 天地癞子）、麻将系列（四川血战 / 广东推倒胡 / 红中癞子）、跑得快与欢乐炸金花共 8 大玩法。
- 支持局域网 UDP 自动搜房 / 6 位短房号直连与原生蓝牙 RFCOMM 联机。
- 内置 19 张木刻版画风格牌面（WebP）、14 条 OGG 语音 + 系统 TTS、个人名片与战绩簿。
- 配置 GitHub Actions 自动构建与 Release 发布工作流。
