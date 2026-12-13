# 雀鸣 (Queming)

> 茶香落子，好友本地约局 —— 纯原生 Kotlin 打造的国风本地联机扑克与麻将合集（Android）。

[![Build & Release](https://github.com/ncxiaofeng/queming/actions/workflows/android-release.yml/badge.svg)](https://github.com/ncxiaofeng/queming/actions/workflows/android-release.yml)
[![Release](https://img.shields.io/github/v/release/ncxiaofeng/queming?color=B92B33&label=Release)](https://github.com/ncxiaofeng/queming/releases/latest)
![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B-1F8E66)
![Language](https://img.shields.io/badge/Kotlin-1.9.24-D4AF37)
![License](https://img.shields.io/badge/License-MIT-0D2B22)

## 下载安装

前往 [GitHub Releases](https://github.com/ncxiaofeng/queming/releases/latest) 下载最新版本的已签名 `.apk` 安装即可（支持 Android 7.0 / API 24 及以上，零第三方广告与追踪 SDK）。

## 核心特色

- **8 大经典棋牌玩法**
  - **斗地主系列**：经典三人斗地主、不洗牌斗地主、天地癞子斗地主（支持明牌 ×3、加倍 / 超级加倍、春天 / 反春天自动翻倍、15 秒倒计时、记牌器与 AI 托管）。
  - **麻将系列**：四川血战到底（换三张 + 定缺 + 流局查花猪 / 查大叫）、红中癞子麻将、广东推倒胡（支持吃碰杠 + 买马）；全麻将模式均支持 **听牌胡牌提示浮窗**（剩余张数 + 番型识别）以及暗杠 / 补杠。
  - **拓展玩法**：跑得快（16 张红桃 3 先出、有牌必管）、欢乐炸金花（横屏全屏牌桌、闷牌/看牌、动态跟注与加注、比牌开牌）。
- **零服务器本地联机**
  - **局域网直连**：UDP 自动搜房 + 6 位短房号 / IP 直连，房主权威同桌状态同步。
  - **原生蓝牙直连**：无 Wi-Fi 环境下直接通过 Bluetooth RFCOMM 建房约局，空位自动补 AI。
- **国风木刻版画美术与沉浸体验**
  - 原创木刻版画风格牌面与图标、横屏沉浸式全屏牌桌、粒子爆炸 / 流光 / 烟花动效与触觉震动。
  - 混合语音播报引擎（14 条内置 OGG 语音 + 系统 TTS）与局内快捷语音聊天气泡。
  - 个人名片（支持相册自定义头像 + 12 款国风内置头像）、战绩簿统计与破产保护补助。

## 权限与隐私说明

本项目完全离线运行，不连接任何中心服务器，不收集或上传用户数据：
- **网络 / Wi-Fi 权限**：仅用于局域网内 UDP 搜房与 TCP 牌局同步。
- **蓝牙 / 附近设备权限**：仅用于在无 Wi-Fi 时通过 Bluetooth RFCOMM 扫描与直连好友设备。
- **系统相册选择**：采用系统 `ACTION_OPEN_DOCUMENT` 选择器，无需全局存储读取权限。

## 项目结构

```text
Queming/
├── .github/
│   ├── ISSUE_TEMPLATE/                     # Bug 反馈与功能建议模板
│   └── workflows/android-release.yml       # GitHub Actions 自动构建与 Release 发布
├── app/
│   ├── build.gradle.kts                    # 模块构建配置 (minSdk 24, targetSdk 34)
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/
│       │   ├── app_icon.webp               # 应用图标资源
│       │   ├── cards/                      # 19 张木刻版画风格牌面 (WebP)
│       │   └── voice/                      # 14 条内置牌局与快捷语音 (OGG)
│       ├── res/                            # 应用图标 mipmap 与主题样式
│       └── java/com/ncxiaofeng/queming/
│           ├── MainActivity.kt             # 主大厅、联机弹窗、名片与全屏调度
│           ├── CardGame.kt                 # 斗地主/跑得快规则、智能 AI 与牌桌
│           ├── MahjongGame.kt              # 麻将规则、听牌番型、换三张与四家牌桌
│           ├── ZjhGame.kt                  # 欢乐炸金花横屏牌桌与规则
│           ├── CardRenderer.kt             # 原生 Canvas 扑克/麻将/头像渲染器
│           ├── NetManager.kt               # 局域网 TCP/UDP 与蓝牙 RFCOMM 联机引擎
│           ├── VoiceAndChat.kt             # 混合语音引擎与快捷聊天目录
│           ├── StatsAndFx.kt               # 战绩簿、破产低保与粒子/震动特效
│           └── ThemeAndAudio.kt            # 国风配色主题与合成音效
├── CHANGELOG.md                            # 版本更新日志
├── build.gradle.kts
├── settings.gradle.kts
└── LICENSE
```

## 本地构建

1. 使用 **Android Studio**（推荐 Koala 及以上，JDK 17）直接打开根目录。
2. 等待 Gradle Sync 完成，点击 **Run** 或在命令行执行：
   ```bash
   gradle assembleDebug
   ```
3. 如需在 **GitHub Actions** 自动打包签名 Release APK，在仓库 `Settings → Secrets and variables → Actions` 添加以下 Secrets 后推送 `v*` 标签（例如 `git tag v3.0.2 && git push origin v3.0.2`）：
   - `KEYSTORE_BASE64`（签名证书 `.keystore` 的 Base64 编码）
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`（未设置时默认为 `queming`）
   - `KEY_PASSWORD`

## 更新日志

完整变更记录见 [CHANGELOG.md](CHANGELOG.md)。

## License

本项目采用 [MIT License](LICENSE) 开源。
