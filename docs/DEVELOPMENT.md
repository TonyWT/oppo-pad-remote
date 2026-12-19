# 开发与实机验收

## 代码入口

Java 源码位于 `app/src/main/java/dev/codex/padremote/`。

| 需求 | 入口 |
| --- | --- |
| 改遥控器硬件 ID、按键码 | `RemoteProfile.java` |
| 改按键手势、亮度、指针或快捷键 | `RemoteService.java` |
| 改前台媒体控制 | `MediaControls.java` |
| 改确认提交、回车或聊天输入适配 | `EditorConfirm.java` |
| 改 ColorOS 搜索结果打开规则 | `SearchConfirm.java` |
| 改黑键、BLE 会话和 Shizuku 原始确认键通道 | `AtvvLink.java`、`RemoteCenterInput.java` |
| 改听写焦点、会话和文字回填 | `RemoteVoice.java` |
| 改 ADPCM 解码或识别输出 | `AtvvAudio.java`、`SenseVoice.java`、`TranscriptFormatter.java` |

## 数据怎么流动

```mermaid
flowchart LR
    Remote["Chromecast 遥控器"]
    Accessibility["Android 无障碍按键服务"]
    Shizuku["Shizuku 设备侧进程"]
    UI["前台页面 / 前台媒体会话"]
    Atvv["ATVV 音频和按键状态"]
    Decode["IMA ADPCM 解码"]
    ASR["平板本地 SenseVoice"]
    Editor["开始时选定的输入框"]

    Remote -->|BLE HID| Accessibility
    Shizuku -->|补收实体确认键| Accessibility
    Accessibility --> UI
    Remote -->|黑键和麦克风| Shizuku
    Shizuku --> Atvv --> Decode --> ASR --> Editor
    Accessibility -->|用户单击确认| Editor
```

- 蓝牙硬件识别使用 `18D1:9450`，按键映射以 Android 报告的扫描码为准。方向键走标准无障碍键事件。测试机偶尔漏发实体确认键，Shizuku 通道只读取名为 `Chromecast Remote` 的输入设备上的确认键。原始通道可用时，同一个实体确认键的 Android 回调不会重复提交。
- 蓝牙重连可删除输入节点并复用原路径。原始确认键监听在节点被删除时退出，重新找到当前节点前由无障碍接收确认键。
- 黑键走 ATVV 控制通知，不依赖同一个 HID 键事件。[`AtvvLink`](../app/src/main/java/dev/codex/padremote/AtvvLink.java) 订阅控制与音频通知，协商 ATVV 1.0 的按住说话模式。平板把遥控器 ADPCM 帧解码成内存里的 PCM，松手后在线程池里转写。单次录音上限为 60 秒；超时或断连会取消填入。
- ATVV 正常释放且时长低于 350 毫秒时，应用丢弃暂存帧，并在设备解锁时向小布发送包限定的 `ACTION_ASSIST`。达到长按阈值后才聚焦起始页面的输入框。录音中断或蓝牙断开时取消当次操作。
- 听写开始时捕获输入目标，识别结束后核对输入仍在原框，才用 Android 的输入连接提交文本。发送是单独的确认键动作。通用输入框使用明确的发送或搜索动作，聊天应用用同一输入栏里可验证的控件。
- 搜索确认检查当前 ColorOS 全局搜索窗口、前台可见的本机结果，以及确实安装且可启动的应用。媒体优先操作前台应用拥有的会话。无会话时，抖音视频流和悟空浏览器打开的全屏短剧可通过各自可见的播放器与进度条执行操作。短剧页面通过当前滑块和轨道的实际位置计算拖动，播放器控件更新后需要重新做实机验收。
- 小红书视频详情页从 1.10.7 起识别可见的 `VideoSeekBar` 和其上一级的播放时间描述。确认键点按视频区域，左右键根据当前时间和总时长拖动进度条，步长约 10 秒。

Android 的 [AccessibilityInputConnection](https://developer.android.com/reference/android/accessibilityservice/InputMethod.AccessibilityInputConnection) 提供文本提交和编辑动作。Shizuku 的 [UserService 文档](https://github.com/RikkaApps/Shizuku-API#user-service) 说明了应用进程与获得授权的设备侧进程之间的边界。

## 从源码复现

1. 按 [README](../README.md#快速开始) 配好 JDK、Android SDK 和 Python。
2. 运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`。Gradle 和 Android Gradle Plugin 版本已固定，模型和 JNI 运行库从各自上游获取并检查哈希。
3. 用 `adb install -r app/build/outputs/apk/debug/app-debug.apk` 安装到开发设备。在 Android Studio 中也可直接打开根目录后构建。调试 APK 使用本机调试签名。
4. 通过短按和长按确认方向键、亮度以及双击指针。再试 Home 双击、精确本机搜索、无匹配搜索各一次。
5. 在支持小布的平板上，从桌面单击实体黑键，确认小布出现并开始收音。退出小布后打开「测试黑键自动聚焦」，保持输入框未聚焦，按住黑键说一句。松开后应只在测试输入框出现文字。在「打开听写测试」页验证单击确认触发本地发送回调，长按在多行框内换行。
6. 验证真实聊天时，使用自己的测试会话，先确认内容，再由操作者单击确认。验证切换页面的情况时，可以在录音后离开原页面，检查识别结果是否被丢弃。

单元测试覆盖 ADPCM 声道的最小长度、预测器同步和半字节顺序，以及转写末尾句号的处理。GitHub Actions 验证可构建和单元测试；无障碍控件、蓝牙、实体按键和输入焦点仍要在真机验收。

`tools/verify_hid.py` 仅用于有 Android `hid` 命令支持的 ADB 开发设备。它可以模拟基础键位，用以下命令在本地测试页验证确认键；黑键录音仍需要真实遥控器。

```bash
python3 tools/verify_hid.py center:long center:double center:double
```

## 排查

| 现象 | 检查方式 |
| --- | --- |
| 方向键也无响应 | 先确认系统蓝牙已经配对，并启用了「Chromecast 遥控映射」。对不同型号先核对硬件 ID 和扫描码。 |
| 方向键有效，黑键无响应 | 确认 Shizuku 使用 ADB 身份运行，且平板遥控已经授权。日志中查找 `ATVV hold-to-talk ready` 和 `remote microphone connected`。 |
| 开启 Shizuku 后仍收不到音频 | 检查 ColorOS 权限限制，并核对遥控器是否支持 ATVV 1.0 的该交互模式。不同遥控器固件可能使用其他语音协议。 |
| 语音识别结束但没有填入 | 确认前台存在一个可访问的编辑框，录音和识别中没有切到另一个页面。密码框以及多个没有明确焦点的输入框会被跳过。 |
| 确认键只在部分应用里能发送 | 核对该输入框是否声明发送动作，或发送控件是否仍在已验证的输入栏结构内。用双击确认进入指针后可手动点击。 |
| 音频能播但快进没反应 | 核对通知使用权和前台播放器的媒体会话是否支持跳转。 |
| 构建提示校验失败 | 确认下载来自 `tools/voice-dependencies.json` 中的固定上游地址；清除该失败的构建缓存后重新下载。 |

```bash
adb logcat -s PadRemote PadRemoteVoice
```

如需提供诊断资料，仅保留复现所需的几行。避免公开无障碍整页树、真实聊天草稿、录音和可识别的设备信息。
