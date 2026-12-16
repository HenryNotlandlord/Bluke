<div align="center">

<img src="Logo.svg" width="128" height="128" alt="Bluke Logo" />

# Bluke

Bluke turns your Android phone into a Bluetooth keyboard, touchpad, and multimedia remote without needing a host companion app.

[![Android](https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/kotlin-%237F52FF.svg?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License: AGPL v3](https://img.shields.io/badge/License-AGPL%20v3-blue.svg?style=for-the-badge)](LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/arnav-kr/Bluke?style=for-the-badge&color=orange)](https://github.com/arnav-kr/Bluke/releases)

</div>

---

## Features

- Direct Bluetooth HID connection with no companion apps or server software running on the host
- Input modes: Keyboard, Touchpad, Multimedia remote, Phone Keyboard, and Floating Screen Cast
- 12 mechanical switch sound profiles, plus support for importing custom Mechvibes sound packs
- Multiple typing layouts (QWERTY, AZERTY, QWERTZ, Dvorak, Colemak, Russian ЙЦУКЕН) with `Shift + Space` cycling
- Multiple keyboard geometries (60%, 65%, 75%) and custom themes with case, plate, and keycap styling
- Multimedia remote with presentation controls, touchpad, and phone volume button forwarding
- Phone Keyboard mode: type with your own keyboard app, with a configurable bar of Ctrl, Alt, Esc, arrows, F-keys and host shortcuts
- Phone/tablet screen casting: the sender captures with MediaProjection, encodes H.264 with MediaCodec and listens on TCP port 7890. The receiver connects to port 7890 and renders the decoded video on a SurfaceView. Quality and frame-rate settings map to encoder settings. Optional audio sends PCM 16-bit 48 kHz mono through the same connection and plays on the receiver with AudioTrack.
- Built for peak UX with haptic feedback, OLED black mode, and Material You dynamic theming


[Usage & troubleshooting guide](docs/USAGE.md) · [Changelog](CHANGELOG.md)

## Requirements

- **Android 9 (API level 28) or higher** with firmware supporting the Bluetooth HID Device profile. Profile availability depends on device chipset and OEM ROM.
- A compatible Bluetooth host with support for Bluetooth HID Device. iPadOS can connect as a keyboard and mouse; compatibility depends on the host OS version and Bluetooth implementation.

## Floating Screen Cast

Select **Floating Screen Cast** with the home screen's mode button or the in-mode selector. The phone/tablet page has sender and receiver roles.

On the sender, choose quality (Smooth, Standard, High, Original), frame rate (15, 30 or 60 fps) and the phone portrait / tablet landscape switch, then start casting and approve the Android screen-capture prompt. Bluke captures the screen with MediaProjection, encodes H.264 with MediaCodec (key frame about every second) and listens on TCP port 7890. The top overlay switch can show the stream in a floating window.

The shared TCP protocol is defined in `ScreenCastProtocol`: a 32-byte handshake/config packet (resolution, frame rate, orientation, video codec and audio info), then packets with length prefix, frame type, flags, timestamp and H.264 data. Audio frames carry a header with sample rate, channel count, bit depth, timestamp and data length, followed by 20 ms of PCM data. Control frames toggle remote audio; heartbeat frames are sent every 4 seconds.

On the receiver, enter the sender IP address and connect. Bluke connects to port 7890, decodes H.264 with MediaCodec and renders the video on a SurfaceView that keeps the video aspect ratio. Both devices must be on the same Wi-Fi network.

### Web cast

The **Web cast** tab starts a local HTTPS and WebSocket server on port 8092. The page shows an address like `https://192.168.1.20:8092`; tap the address to copy it. Open that address on a computer with Chrome or Edge on the same local network. The server uses a self-signed certificate, so the browser warns that the connection is not private: click **Advanced**, then **Continue to…**. Keep the browser page open while casting. Do not hide or close the browser window, because the capture pauses or disconnects. Move the window to the bottom edge of the computer screen instead. Some apps block browser capture; use Computer cast in that case.

In the browser page, click **Start casting service**, choose **Entire screen** or **Window**, and share. Check **Share system audio** to send sound. The browser scales and encodes JPEG frames with the quality and frame-rate settings from Bluke, sends them with length-prefixed video headers, and sends 16-bit PCM audio frames when audio is on. Android decodes the frames into the preview and the floating window, keeps the display orientation switch working, and plays audio with AudioTrack. Stopping the browser share, closing the tab, stopping the service, or leaving the screen-cast page without a floating window releases WebSocket connections, audio players, frames and the HTTPS port.

Audio casting is controlled by the **Enable audio** switch and takes effect immediately. On the sender, **System audio** uses `AudioPlaybackCaptureConfiguration` on Android 10 or newer with `USAGE_MEDIA`, `USAGE_GAME` and `USAGE_UNKNOWN`. **Microphone** uses the MIC source. If system capture fails or the version is below Android 10, Bluke falls back to the MIC source. Audio needs the RECORD_AUDIO permission and the microphone foreground-service type on Android 14. Some video or music apps, and DRM content, block system audio capture, so the stream may be silent or only microphone audio works. When audio is off, video still streams normally. On the receiver, AudioTrack uses stream mode with low latency and is released when audio is turned off or the connection ends.

#### Cast from Android to a browser (iPad or computer)

The **Web cast** tab also has a **Device → browser (iPad)** direction. Start casting on the phone, allow screen capture, then open `https://<phone-ip>:8092` in Safari on the iPad or in a browser on a computer. The phone serves a receiver page (`WebCastBrowserServer`), captures its screen with `MediaProjection` + `ImageReader`, scales it with the chosen quality (Smooth, Standard, High, Original) and frame rate (15/30/60 fps), and sends JPEG frames over WebSocket using the same binary message format as above (`WebCastProtocol.buildVideoMessage`). Optional audio is captured as 48 kHz mono 16-bit PCM (`WebCastBrowserSender`) and played by the page with Web Audio. Browsers need one tap on the page sound button to unlock audio; some apps and DRM content block system audio capture. The page is served with a self-signed certificate, so accept the warning once.

While the phone casts to a browser, it holds a partial wake lock and the screen-cast page keeps the display on. **Dim screen** sets the phone screen to the lowest brightness and shows a black overlay that stays awake; tap the screen to restore brightness. Android stops providing the screen picture if the display actually turns off, so the phone must stay awake (not locked) while casting.

### Computer cast (pc-server)

The **Computer cast** tab receives screen frames from the bundled server in the `pc-server/` folder. The third-party `lbds-dntp-v1.0.0.exe` in the reference screenshot uses a private protocol and is not compatible; `pc-server/` provides equivalent features with the same length-prefixed TCP frame protocol as the Android receiver (JPEG image frames, PCM audio frames, config and heartbeat frames).

- **Install:** install Python 3.10+ and run `py -3 -m pip install -r requirements.txt` in `pc-server/`. `Pillow` captures the screen; `numpy` and `sounddevice` add optional microphone audio.
- **Start (Windows):** double-click `pc-server/start_pc_cast.bat`, or run `py -3 pc_server.py`. Choose quality, frame rate and optional microphone audio, then click **Start Server**. The window shows the local IP, status and log.
- **Firewall:** allow Python on private networks when Windows asks, or run `netsh advfirewall firewall add rule name="Bluke PC Cast 7890" dir=in action=allow protocol=TCP localport=7890` as administrator.
- **Connect:** keep phone and computer on the same Wi-Fi or hotspot. In Bluke's Computer cast tab enter the computer's local IP and port `7890` (the default), then tap **Connect**. The preview, floating window, audio switch, quality, frame rate and portrait/landscape switch work the same way as on other tabs.
- **Protocol:** Android reads the 32-byte handshake and dispatches by codec: H.264 (`videoCodec=1`) uses MediaCodec on a SurfaceView, while JPEG/WebP image streams (`videoCodec=2/3`) use the shared image decoder and PcCastFrameBus. Audio uses the shared PCM AudioTrack player.
- **Troubleshooting:** if the connection times out, check Wi-Fi/hotspot, firewall port 7890, computer IP and VPN; if the port is busy, change it on both sides; if audio is silent, enable **Enable audio** on the phone and microphone capture on the PC; keep the computer unlocked and awake. See `pc-server/README.md` for details.

## Floating overlay and lifecycle

The **Floating mode** switch shows the active cast in a floating window. Android requires the **Display over other apps** permission (`SYSTEM_ALERT_WINDOW`): if it is not granted, Bluke opens the system permission page and shows a message. After permission is granted the floating window appears with **Back** and **Close** controls. Drag the window to move it. Drag the bottom-right resize handle to change its size while keeping the aspect ratio. The **Back** button brings Bluke to the front and keeps the cast running; the **Close** button or the Floating mode switch off stops the cast service and releases the projection, receiver, web server, audio and port.

Phone/tablet casting (H.264 or receiver), web casting (browser JPEG frames and PCM audio), and computer casting (pc-server JPEG frames and PCM audio) all display in the floating window. Phone/tablet video resizes to the decoded video aspect ratio. Web and computer image frames use fit-center scaling without stretching. When the device rotates, the window stays inside the safe screen bounds and resizes to fit. A running overlay keeps the screen-casting foreground service active while Bluke is in the background, so video and audio continue.

**Mode switching:** If no floating window is visible, leaving the Floating Screen Cast page for Keyboard, Touchpad, Multimedia or Phone Keyboard stops the projection, web server and page receivers, which releases the ports and foreground service. If the floating window is visible, the foreground service continues in the background with the overlay and sound; switching input modes does not stop it. Bluetooth HID connections, keyboard, mouse, wheel and multimedia controls remain available in both cases. The bottom-left mode button on the home screen and the in-mode selector still cycle through every enabled mode, including Floating Screen Cast. The mode-name button only switches between Keyboard and Touchpad and ignores other modes.

**Permissions and errors:** Bluke handles a denied or revoked screen-capture permission, a denied microphone permission (casting continues without audio), a denied overlay permission, no Wi-Fi/network connection, a busy TCP port, network disconnects, and a sender or receiver that quits unexpectedly. Receiver errors show a banner and stop cleanly. On Android 13 and newer, notification permission is requested once for foreground-service notifications; casting still works if it is denied. The service declares `mediaProjection`, `microphone` and `connectedDevice` foreground-service types for Android 14+ and only uses the microphone type when RECORD_AUDIO is granted. Bluetooth HID stays in its own `BluetoothSessionService` and is not stopped by screen casting.

**Audio limits:** On Android 10+ the sender can capture system media audio, but apps and DRM content may block playback capture, so some content is silent or only microphone audio works. Audio needs RECORD_AUDIO; when it is off, video still streams. On receivers, the **Enable audio** switch controls AudioTrack playback and is shared by phone/tablet, web, computer and floating-window casts.

## Build and Installation

### Prerequisites

- Android Studio / JDK compatible with the project's Android Gradle Plugin.
- Android SDK 36.1, as configured in `app/build.gradle.kts`.
- The included Gradle Wrapper.

### Setup and Compilation

1. **Clone the repository**:
   ```bash
   git clone https://github.com/arnav-kr/Bluke.git
   cd Bluke
   ```

2. **Build with Gradle**:
   ```bash
   ./gradlew assembleDebug      # Linux / macOS
   .\gradlew.bat assembleDebug  # Windows PowerShell
   ```

3. **Install on device**:
   Enable USB Debugging on your Android phone and run:
   ```bash
   ./gradlew installDebug
   ```

The debug APK is output to `app/build/outputs/apk/debug/app-debug.apk`.

## Star History

<a href="https://www.star-history.com/?repos=arnav-kr%2FBluke&type=date&legend=top-left">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=arnav-kr/Bluke&type=date&theme=dark&legend=top-left" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=arnav-kr/Bluke&type=date&legend=top-left" />
   <img alt="Star History Chart" src="https://api.star-history.com/chart?repos=arnav-kr/Bluke&type=date&legend=top-left" />
 </picture>
</a>

## License

This project is licensed under the [AGPL-3.0](LICENSE).

## Credits

* **[kbsim](https://github.com/tplai/kbsim)**: Part of mechanical switch audio assets are sourced from [kbs.im](https://kbs.im).

## Translation contributions

Help improve existing translations or add another language using the [translation guide](docs/TRANSLATING.md).

## Contributors

<a href="https://github.com/arnav-kr/Bluke/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=arnav-kr/Bluke" alt="Bluke Contributors" />
</a>

 See the [full contributor graph](https://github.com/arnav-kr/Bluke/graphs/contributors).