# 更新日志 (Changelog)

所有重要变更均记录在此文件中。版本号遵循语义化版本规范。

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
