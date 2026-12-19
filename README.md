# OPPO 平板遥控

[![Android CI](https://github.com/TonyWT/oppo-pad-remote/actions/workflows/ci.yml/badge.svg)](https://github.com/TonyWT/oppo-pad-remote/actions/workflows/ci.yml)
[![MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

用 Chromecast with Google TV 蓝牙语音遥控器控制 OPPO Pad 5 Pro。方向键可以滚动内容、调亮度和控制播放，快捷键可以打开应用。**按住遥控器上的黑键说话，松开后由平板上的 SenseVoice 离线识别，文字填入原来的输入框。需要提交时，再按一下中间确认键。**

已在 **OPPO Pad 5 Pro（OPD2511，ColorOS 17 / Android 17）** 和 Chromecast Voice Remote（蓝牙 HID `18D1:9450`）上实机验证。其他 OPPO、OnePlus 平板，以及外观相似的第三方遥控器，仍需分别验证。

**[下载 1.10.6 APK（Android ARM64）](https://github.com/TonyWT/oppo-pad-remote/releases/download/v1.10.6/oppo-pad-remote-arm64.apk)** · [1.10.6 版本说明与 SHA-256](https://github.com/TonyWT/oppo-pad-remote/releases/tag/v1.10.6) · [全部版本](https://github.com/TonyWT/oppo-pad-remote/releases)

## 1.10.6 更新

- **黑键唤起小布**。在验收通过的 ColorOS 设备上，解锁后单击黑键并松手，小布自动用平板麦克风收音。按住黑键仍使用遥控器麦克风离线听写，松手只填字。
- **指针模式重连**。蓝牙重连后自动恢复确认键监听，双击确认键即可切换指针模式。
- **抖音视频流**。单击确认键播放或暂停，左右键按进度条原生步长快退或快进。
- **悟空浏览器全屏短剧**。单击确认键播放或暂停，左右键每次回退或前进约 5% 的总进度。本次适配覆盖已验证的全屏短剧播放器。

## 快速开始

### 1. 下载并安装 APK

在平板上下载 APK 后打开文件。系统如果询问是否允许当前浏览器或文件管理器安装应用，可为这次安装开启权限。安装完成后打开「平板遥控」，继续下一步。安装包自带离线听写模型，约 260 MB。

GitHub 发布版可从 1.10.2 直接覆盖升级。Android 会拒绝覆盖不同签名的 APK。若从本地测试版换装，需先卸载旧版并重新启用无障碍和 Shizuku 等授权。

<details>
<summary>从源码构建</summary>

准备 JDK 17、Python 3.10 或更新版本、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。将 `ANDROID_HOME` 指向 Android SDK，确保 `adb` 和 `python3` 在命令路径中。Android Studio 创建的 `local.properties` 也可以提供 SDK 路径。

```bash
git clone https://github.com/TonyWT/oppo-pad-remote.git
cd oppo-pad-remote
./gradlew :app:assembleDebug
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Windows PowerShell 使用 `.\gradlew.bat :app:assembleDebug`。如果 Python 的命令名不同，可以用环境变量 `PYTHON` 指定解释器。首次构建会下载固定版本的 sherpa-onnx 和 SenseVoice INT8 模型，并校验 SHA-256。 [构建依赖锁定文件](tools/voice-dependencies.json)

无线 ADB 的配对与连接见 [Android 官方 ADB 文档](https://developer.android.com/tools/adb#wireless)。

</details>

### 2. 配对遥控器并授权

1. 在平板蓝牙设置中配对遥控器。打开「平板遥控」，通过「管理遥控映射权限」启用「Chromecast 遥控映射」。
2. 需要长按调亮度时，允许「平板遥控」修改系统设置。需要播放、暂停或快进时，启用「平板遥控媒体控制」的通知使用权。
3. 需要黑键听写时，安装并启动 [Shizuku](https://github.com/RikkaApps/Shizuku/releases)，使用无线调试或 ADB 模式。回到「平板遥控」点「授权黑键听写（Shizuku）」。 [Shizuku 启动手册](https://shizuku.rikka.app/guide/setup/)
4. 在本应用的「测试黑键自动聚焦」页面试说一句。输入框开始时没有焦点，按住黑键说话，松开后应出现文字。「打开听写测试」里也有一个带发送动作的本地输入框，可安全测试确认键。

如果侧载后系统提示无障碍权限属于「受限设置」，请在「平板遥控」的应用信息页打开右上角菜单，选择「允许受限设置」，再回到无障碍设置启用遥控映射。 [Android 受限设置说明](https://support.google.com/android/answer/12623953?hl=zh-Hans)

**ColorOS 上 Shizuku 提示权限受限时**，先查找开发者选项里的「禁用系统优化」。部分系统版本只在英文界面显示为 `Disable system optimization`。测试机开启后可以把系统语言切回中文。这个开关是系统级设置，测试机恢复该开关后，重启 Shizuku 未能重新建立语音通道。平板重启后需要重新启动 Shizuku。 [Shizuku 的 ColorOS 说明](https://shizuku.rikka.app/guide/setup/#coloros-oppo-oneplus) · [英文开关的社区记录](https://github.com/RikkaApps/Shizuku/issues/2149)

Shizuku 13.6.0 起支持在 Android 13 及以上、连接受信任 Wi‑Fi 时尝试免 Root 开机启动。需要先完成 Shizuku 自身的无线调试配对，并设置开机启动。首次配置后应在重启并解锁时验证，Wi‑Fi 连接较慢可能导致启动未完成。方向键、Home 和返回由无障碍服务处理，独立于 Shizuku 的启动情况。 [Shizuku 13.6.0 发布说明](https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0) · [开机网络时序问题](https://github.com/RikkaApps/Shizuku/issues/2817)

## 默认键位

| 遥控器按键 | 单击 | 长按或双击 |
| --- | --- | --- |
| ↑ / ↓ | 分别向下 / 向上滑动 | 长按调亮 / 调暗 |
| ← / → | 快退 / 快进。媒体会话约 10 秒，页面播放器按各自步长 | 长按上一集 / 下一集，取决于播放器 |
| 中间确认 | 提交当前输入，或播放 / 暂停前台媒体 | 长按回车或换行；双击切换指针 |
| Home | 返回桌面 | 双击打开 ColorOS 全局搜索 |
| 返回 | 返回 | 长按也执行返回 |
| YouTube | 微信 | 长按抖音 |
| Netflix | 小红书 | 长按哔哩哔哩 |
| 右下角输入源 | VidHub | 长按最近任务 |
| 黑色语音键 | 1.10.3 起，支持的小布设备上松手唤起小布 | 按住收音，松手识别并填字 |

- **聊天与搜索**。微信和 Android 版 ChatGPT 在识别出当前输入栏的发送控件后，单击确认提交，长按换行。其他应用使用明确声明的发送或搜索动作。需要点自定义控件时，双击确认进入指针模式，用方向键移动，再按确认点击。
- **全局搜索**。Home 双击打开搜索。结果中存在明确匹配的已安装应用时，单击确认打开它，例如「微信」或「VidHub」。
- **媒体播放**。优先控制前台应用的媒体会话。抖音视频流（1.10.5 起）和悟空浏览器打开的全屏短剧（1.10.6 起）也支持确认键播放和暂停、左右键调节进度。抖音使用进度条自身的步长，全屏短剧每次移动约 5% 的总进度。B 站横屏详情页的上下滑动在简介和评论区域执行，避开播放器的音量手势。
- **按住听写**。优先使用已有焦点；前台存在唯一可用的输入框时可以自动聚焦。结果填回原框，保留句中标点并去掉多余的末尾句号。换了输入框时会取消填入。
- **单击小布**。1.10.3 起，支持的 ColorOS 设备解锁后，快速按下并松开黑键即可唤起小布。语音交互由小布处理，使用平板麦克风。两种黑键操作都需要 Shizuku 建立遥控器语音通道。

## 兼容性与隐私

| 项目 | 当前范围 |
| --- | --- |
| Android 安装要求 | Android 11（API 30）及以上，`arm64-v8a` |
| 黑键听写 | Android 13（API 33）及以上，需要能使用语音通道的遥控器、Shizuku 和可访问的输入框 |
| 实机验证 | Android 17 / ColorOS 17，OPD2511。已验证基础键位、指针重连、小布、黑键离线听写、微信与 ChatGPT 提交、抖音视频流、悟空浏览器全屏短剧 |
| 启用的系统能力 | 无障碍读取前台编辑控件及执行动作，Shizuku 连接遥控器语音通道与确认键 |
| 录音处理 | 音频在平板内存中解码和离线识别。应用没有联网或平板麦克风权限，录音不写文件 |

界面适配依赖应用暴露的控件和语义。微信、ChatGPT、B 站或 ColorOS 更新后，可以先用本地测试页确认基础操作，再核对对应应用的控件结构。

## 开发和排查

- [工程结构、协议链路、实机验收与故障排查](docs/DEVELOPMENT.md)
- [给协作者和 Agent 的工程入口](AGENTS.md)
- [许可证和第三方依赖](THIRD_PARTY_NOTICES.md)

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

欢迎提交 Issue。描述机型、Android / ColorOS 版本、遥控器型号、应用版本、触发按键以及预期和实际结果即可。日志可用 `adb logcat -s PadRemote PadRemoteVoice` 筛选。请裁掉设备地址、聊天内容、录音、ADB 配对信息和签名材料。

## 致谢

感谢 [HZDavy/MoteDeck](https://github.com/HZDavy/MoteDeck/) 在 Windows 上实现的遥控器按键映射、按住听写和输入框焦点操作。本项目借鉴了「按键控制与语音输入分开」的交互，以及 README 的功能、上手、兼容性和开发文档组织方式。本仓库的 Android 实现独立开发。

感谢 [Shizuku](https://github.com/RikkaApps/Shizuku)、[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 和 [SenseVoice](https://github.com/QwenAudio/SenseVoice) 提供设备服务和离线识别能力。

项目原创代码按 [MIT](LICENSE) 发布。第三方运行库、模型和工具遵循各自的条款。这是个人项目，与 OPPO、Google、腾讯或 OpenAI 无隶属关系。
