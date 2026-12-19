<div align="center">

<img src="Logo.svg" width="128" height="128" alt="Bluke 图标" />

# Bluke

Bluke 让 Android 手机通过蓝牙 HID 变成键盘、触控板、鼠标、多媒体遥控器和投屏工具。主机不需要安装客户端，配对连接后就能使用。

[![Android](https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/kotlin-%237F52FF.svg?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License: AGPL v3](https://img.shields.io/badge/License-AGPL%20v3-blue.svg?style=for-the-badge)](LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/arnav-kr/Bluke?style=for-the-badge&color=orange)](https://github.com/arnav-kr/Bluke/releases)

</div>

---

## 功能

- **键盘模式**：机械键盘音效（内置 12 种，可导入 Mechvibes 音效包）；配列支持 QWERTY、AZERTY、QWERTZ、Dvorak、Colemak 和俄语 ЙЦУКЕН，可用 `Shift + 空格` 切换；布局有 60%、65%、75% 和 108 键；支持自定义主题。
- **跨平台快捷键**：可选择目标主机系统（Windows、macOS、Linux、iPadOS、Android），按当前键盘方案翻译常用快捷键。顶部工具栏有“提示模式”，按住修饰键时在键帽上显示按键功能；键盘设置里有只读的“快捷键一览”。
- **触控板模式**：单指移动、轻点左键、长按拖动、双指滚动、双指轻点右键；按键分区可选 2 键或 3 键，带滚轮条；可显示 LED 数字小键盘。
- **多功能鼠标模式**：上方是左键、滚轮/中键、右键三个大键，下方是 TOUCH 触控区。左右键区域也能滑动移动光标，左键区域长按可拖动；左侧两段拇指键默认绑定左键和右键。
- **多媒体遥控模式**：用于媒体播放控制和演示翻页，带触控板和鼠标按键。
- **手机键盘模式**：使用手机自带输入法打字。拼音字母和语音识别出的文字通过蓝牙 HID 直接发送，不需要网页；可添加 Ctrl、Alt、Esc、方向键、F 键等扩展键；带嵌入式触控板。
- **浮动投屏**：支持手机/平板投屏（H.264）、浏览器网页投屏（iPad 或电脑）和电脑端 `pc-server` 投屏，可显示在浮窗中。支持系统音频或麦克风音频，部分应用和 DRM 内容会限制音频采集。
- **其他**：支持震动反馈和动态取色主题；使用中切到后台或锁屏时可保持连接（是否保持由系统决定）。

详细用法和排障见 [docs/USAGE.md](docs/USAGE.md)，更新记录见 [CHANGELOG.md](CHANGELOG.md)。

## 运行条件

- **Android 9（API 28）或更高版本**，并且手机支持蓝牙 HID Device。是否支持取决于手机芯片和厂商系统。
- 主机需要支持蓝牙 HID。iPadOS 可以作为键盘和鼠标连接，兼容性取决于主机系统版本。

## 投屏说明

- **手机/平板投屏**：一台设备发送，另一台接收，两台设备需要连在同一个 Wi-Fi 下。发送端用系统录屏和 H.264 编码，监听 TCP 7890 端口；接收端填写发送端 IP 后连接。
- **网页投屏**：手机开启本地 HTTPS/WebSocket 服务（端口 8092），用同一局域网下电脑的 Chrome/Edge 或 iPad 的 Safari 打开页面即可。浏览器会提示自签名证书，继续访问即可。网页投屏需要保持页面打开。
- **电脑投屏**：使用 `pc-server/` 里的 Python 服务发送电脑画面，手机端填写电脑 IP 和端口后连接。
- **浮窗**：开启“浮窗模式”需要“显示在其他应用上层”权限。浮窗出现后，即使切到其他输入模式也会继续投屏；关闭浮窗或关闭投屏会停止录屏并释放资源。

## 构建与安装

需要 Android Studio 或兼容的 JDK、Android SDK 36.1，以及项目自带的 Gradle Wrapper。

```bash
git clone https://github.com/arnav-kr/Bluke.git
cd Bluke
```

```bash
./gradlew assembleDebug      # Linux / macOS
.\gradlew.bat assembleDebug  # Windows PowerShell
```

开启手机的 USB 调试后，可以运行：

```bash
./gradlew installDebug
```

调试包输出在 `app/build/outputs/apk/debug/app-debug.apk`。

## 许可

项目使用 [AGPL-3.0](LICENSE) 许可。

## 致谢

- **[kbsim](https://github.com/tplai/kbsim)**：部分机械键盘音频素材来自 [kbs.im](https://kbs.im)。

## 参与翻译

翻译说明见 [docs/TRANSLATING.md](docs/TRANSLATING.md)。
