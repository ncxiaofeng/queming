# 雀鸣 (Queming)

> 茶香落子，好友本地约局 —— 纯原生 Kotlin 打造的国风本地联机棋牌合集（Android，0 运行时第三方依赖，R8 压缩后约 1.07 MB）。

[![Build & Release](https://github.com/ncxiaofeng/queming/actions/workflows/android-release.yml/badge.svg)](https://github.com/ncxiaofeng/queming/actions/workflows/android-release.yml)
[![Release](https://img.shields.io/github/v/release/ncxiaofeng/queming?color=B92B33&label=Release)](https://github.com/ncxiaofeng/queming/releases/latest)
![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B-1F8E66)
![Language](https://img.shields.io/badge/Kotlin-1.9.24-D4AF37)
![License](https://img.shields.io/badge/License-MIT-0D2B22)

## 下载安装

前往 [国内高速下载](https://dl.ncxiaofeng.top/releases/Queming-3.3.0.apk) 或 [GitHub Releases](https://github.com/ncxiaofeng/queming/releases/latest) 下载最新版本的已签名 `.apk` 安装即可（支持 Android 7.0 / API 24 及以上，`targetSdk 35`，零第三方广告与追踪 SDK）。

## 核心特色

- **10 大国风棋牌与单机玩法**
  - **斗地主系列（3 款）**：经典三人斗地主、不洗牌炸弹场、天地癞子斗地主（随机首叫顺时针轮流叫分与加倍、明牌 ×3、春天 / 反春天自动翻倍、起点锁定滑选与升调滑牌音效、记牌器、客户端与房主双向 AI 托管）。
  - **麻将系列（3 款）**：四川血战到底（换三张 + 定缺置右 + 流局查花猪 / 查大叫）、红中癞子麻将、广东推倒胡（吃碰杠 + 买马）；全麻将搭载**纯 Kotlin 向听数 / 有效进张 / 防放铳分层 AI**，支持**一炮多响、抢杠胡、四枚快捷开关（自胡/摸切/免碰/自动过）、选中手牌联动牌河同牌高亮**与听牌浮窗。
  - **拓展竞技（3 款）**：
    - **经典跑得快**：正宗 48 张黑桃 3 先出、2 连对、平时三带二（尾手可少带）、下家报单顶大、全链路有牌必管与余牌/16 张全关翻倍计分；
    - **欢乐炸金花**：52 选 3 概率校准策略 AI、不同花色 235 吃豹子、指定 1v1 双人比牌与 2–3 人本地联机；
    - **经典掼蛋**：4 人 2v2 组队、两副牌 108 张每人 27 张、动态级牌与红桃「逢人配」百搭、27 张同点数竖列理牌、四大天王/同花顺炸弹阶梯、接风、进贡/还贡与双大王抗贡。
  - **单机肉鸽（1 款）**：**木刻牌局肉鸽** —— 无肝度、零氪金，6 关短局爽感、9 种扑克牌型实时「基础分 × 倍率」预览、12 枚原创国风木刻印章三选一构筑与每日固定种子赛。
- **零服务器本地联机（9 大联机玩法 100% 覆盖）**
  - **局域网直连**：UDP 自动搜房（透传房间玩法名）+ `NsdManager` (mDNS) 兜底 + 6 位短房号 / IP 直连，房主权威同桌状态同步。
  - **原生蓝牙直连**：无 Wi-Fi 环境下直接通过 Bluetooth RFCOMM 建房约局，空位自动补 AI。
  - **后台保活与断线重连**：Android 14+ `FOREGROUND_SERVICE_CONNECTED_DEVICE` 前台服务保活 + 客户端 3 次指数退避自动重连。
- **沉浸体验、牌谱复盘与实用工具**
  - 原创木刻版画牌面 + **WCAG AA 适老高对比度牌面开关**、Android 15 Edge-to-Edge 全出血挖孔牌桌、统一国风深绿金边弹窗与底部不挡牌结算条。
  - `SoundPool` 零线程抖动合成音效（含滑牌升调音阶）+ 14 条内置 OGG 语音 / 系统 TTS 混合播报。
  - **轻量 JSON 断点存档**（单机对局切后台自动留档，冷启动弹窗续局）、**位打包本地牌谱屋**（~450 B/局紧凑二进制存储 + 国风逐步复盘查看器）、**全 10 玩法分步教学馆**与局内 `❓` 快捷教程。
  - 内置统一**设置中心、关于与零依赖双源检查更新**（优先国内高速源，自动回退 GitHub Releases）。

## 权限与隐私说明

本项目纯本地离线运行，不收集或上传任何用户数据：
- **网络 / Wi-Fi 权限**：仅用于局域网 UDP/mDNS 搜房与 TCP 牌局同步，以及您主动点击「检查更新」时查询最新版本号（无后台静默联网）。
- **蓝牙 / 附近设备权限**：仅用于在无 Wi-Fi 时通过 Bluetooth RFCOMM 扫描与直连好友设备。
- **前台服务权限**：仅在局域网/蓝牙联机期间保活连接，断开即停。
- **系统相册选择**：采用系统 `ACTION_OPEN_DOCUMENT` 选择器，无需全局存储读取权限。

## 项目结构

```text
Queming/
├── .github/
│   ├── ISSUE_TEMPLATE/                     # Bug 反馈与功能建议模板
│   └── workflows/android-release.yml       # GitHub Actions 自动构建与 Release 发布
├── app/
│   ├── build.gradle.kts                    # 模块构建配置 (minSdk 24, targetSdk 35, R8 压缩)
│   ├── proguard-rules.pro                  # Release R8 保留规则
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/                     # 木刻版画牌面 (WebP) 与 14 条内置语音 (OGG)
│       │   └── java/com/ncxiaofeng/queming/
│       │       ├── MainActivity.kt         # 主大厅、联机中心、设置/关于、断点与安全区调度
│       │       ├── CardGame.kt             # 斗地主/跑得快牌桌与联机同步
│       │       ├── DdzFlow.kt              # 斗地主轮流叫分与加倍纯 Kotlin 状态机
│       │       ├── PdkRules.kt             # 正宗 16 张跑得快纯 Kotlin 规则与必管引擎
│       │       ├── MahjongGame.kt          # 三地麻将牌桌、快捷开关、牌河高亮与一炮多响/抢杠胡
│       │       ├── MahjongAi.kt            # 34 槽紧凑向听数/有效进张/防放铳麻将 AI
│       │       ├── ZjhGame.kt / ZjhAi.kt   # 欢乐炸金花 2-3 人联机牌桌、235 吃豹子与策略 AI
│       │       ├── GuandanRules.kt / GuandanAi.kt / GuandanGame.kt # 经典掼蛋 108 张/逢人配/27 张竖列理牌
│       │       ├── WoodcutRoguelike.kt / RoguelikeGame.kt          # 无肝木刻牌局肉鸽与每日种子赛
│       │       ├── NetManager.kt / NetProtocol.kt / NetKeepAliveService.kt / OnlineSync.kt # 局域网/mDNS/蓝牙联机与保活
│       │       ├── SessionCheckpoint.kt    # 纯 Kotlin 轻量 JSON 断点存档编解码
│       │       ├── ReplayCodec.kt / ReplayStore.kt                 # 紧凑二进制位打包本地牌谱屋
│       │       ├── GameTutorial.kt         # 全 10 玩法分步国风教学馆
│       │       ├── SettingsStore.kt / UpdateChecker.kt             # 持久化设置中心与双源检查更新
│       │       ├── CardRenderer.kt / StatsAndFx.kt / VoiceAndChat.kt / ThemeAndAudio.kt
│       └── test/java/com/ncxiaofeng/queming/ # 15 套共 179 项 JVM 单元测试
├── CHANGELOG.md                            # 版本更新日志
├── build.gradle.kts
├── settings.gradle.kts
└── LICENSE
```

## 本地构建与测试

1. 使用 **Android Studio**（推荐 Koala 及以上，JDK 17）直接打开根目录，或在命令行执行：
   ```bash
   gradle testDebugUnitTest assembleDebug
   ```
2. Release 包已开启 R8 代码压缩与资源裁剪（零运行时第三方依赖，APK 约 1.07 MB）。推送 `v*` 标签由 GitHub Actions 自动签名打包并发布 Release。

## 更新日志

完整变更记录见 [CHANGELOG.md](CHANGELOG.md)。

## License

本项目采用 [MIT License](LICENSE) 开源。
