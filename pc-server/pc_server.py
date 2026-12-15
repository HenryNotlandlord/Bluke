#!/usr/bin/env python3
"""Bluke PC cast server.

Captures the computer screen as JPEG frames and optional microphone PCM16 audio,
then serves them over TCP (default 7890) to the Bluke Android app.

Protocol (big-endian, same length-prefixed frame format as Android ScreenCastProtocol):
  Handshake, 32 bytes: "BLK2", version, videoCodec, orientation, audioCodec,
                       width, height, fps, audioSampleRate, audioChannels, reserved.
  Packet: uint32 bodyLength, uint8 type, uint8 flags, int64 timestampUs, payload.
  FRAME_CONFIG payload: "jpeg WxH@fps"
  FRAME_VIDEO payload: JPEG bytes
  FRAME_AUDIO payload: uint32 sampleRate, uint32 channels, uint32 bitDepth,
                       int64 timestampUs, uint32 dataLength, PCM16 little-endian bytes
  FRAME_HEARTBEAT payload: empty
  Client FRAME_CONTROL payload: JSON {"type":"config","quality":0..3,"fps":0..2,"audioEnabled":true}
"""

import io
import json
import queue
import socket
import struct
import sys
import threading
import time

try:
    from PIL import ImageGrab
except Exception as exc:  # Pillow is optional at import time, checked on start.
    ImageGrab = None
    PIL_IMPORT_ERROR = exc
else:
    PIL_IMPORT_ERROR = None

try:
    import numpy as np  # noqa: F401
    import sounddevice as sd
    AUDIO_AVAILABLE = True
except Exception:
    np = None
    sd = None
    AUDIO_AVAILABLE = False

MAGIC = b"BLK2"
PROTOCOL_VERSION = 1
VIDEO_CODEC_IMAGE_JPEG = 2
AUDIO_CODEC_NONE = 0
AUDIO_CODEC_PCM = 2

FRAME_VIDEO = 1
FRAME_CONFIG = 2
FRAME_AUDIO = 3
FRAME_CONTROL = 4
FRAME_HEARTBEAT = 5
FLAG_KEY_FRAME = 1

AUDIO_SAMPLE_RATE = 48000
AUDIO_CHANNELS = 1
AUDIO_BIT_DEPTH = 16
AUDIO_BLOCK_FRAMES = 960  # 20 ms at 48 kHz mono.
AUDIO_CHUNK_BYTES = AUDIO_BLOCK_FRAMES * 2 * AUDIO_CHANNELS
QUALITY_EDGES = [640, 960, 1280, 0]
JPEG_QUALITY = [60, 70, 80, 88]
FPS_VALUES = [15, 30, 60]
HEARTBEAT_INTERVAL = 4.0
DEFAULT_PORT = 7890


def clamp(value, low, high):
    try:
        number = int(value)
    except Exception:
        number = low
    return max(low, min(high, number))


def local_ipv4():
    try:
        probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        probe.connect(("8.8.8.8", 80))
        ip = probe.getsockname()[0]
        probe.close()
        if ip and not ip.startswith("127."):
            return ip
    except Exception:
        pass
    try:
        ip = socket.gethostbyname(socket.gethostname())
        if ip:
            return ip
    except Exception:
        pass
    return "127.0.0.1"


class PcCastServer:
    def __init__(self, port, quality_index, fps_index, audio_enabled, log, on_status):
        self.port = port
        self.quality_index = clamp(quality_index, 0, 3)
        self.fps_index = clamp(fps_index, 0, 2)
        self.audio_enabled = bool(audio_enabled)
        self.log = log
        self.on_status = on_status
        self.stop_event = threading.Event()
        self.server_socket = None
        self.accept_thread = None
        self.client_lock = threading.Lock()
        self.current_client = None
        self.current_state = None

    def start(self):
        self.stop_event.clear()
        self.accept_thread = threading.Thread(target=self._accept_loop, daemon=True)
        self.accept_thread.start()

    def stop(self):
        self.stop_event.set()
        server = self.server_socket
        self.server_socket = None
        if server is not None:
            try:
                server.close()
            except Exception:
                pass
        with self.client_lock:
            client = self.current_client
            self.current_client = None
        if client is not None:
            try:
                client.shutdown(socket.SHUT_RDWR)
            except Exception:
                pass
            try:
                client.close()
            except Exception:
                pass
        if self.accept_thread is not None and self.accept_thread is not threading.current_thread():
            self.accept_thread.join(timeout=1.0)
        self.accept_thread = None
        self.on_status("已停止")

    def update_live_settings(self, quality_index, fps_index, audio_enabled):
        self.quality_index = clamp(quality_index, 0, 3)
        self.fps_index = clamp(fps_index, 0, 2)
        self.audio_enabled = bool(audio_enabled)
        state = self.current_state
        if state is not None:
            state["quality"] = self.quality_index
            state["fps"] = self.fps_index

    def _accept_loop(self):
        try:
            server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            server.bind(("0.0.0.0", self.port))
            server.listen(1)
            server.settimeout(0.5)
            self.server_socket = server
        except OSError as exc:
            self.log(f"无法监听 TCP {self.port}：{exc}（端口可能被占用，或被防火墙拦截）")
            self.on_status("启动失败")
            self.stop_event.set()
            return
        self.log(f"正在监听 TCP {self.port}，本机 IP：{local_ipv4()}")
        self.on_status(f"监听中（端口 {self.port}），等待手机连接")
        try:
            while not self.stop_event.is_set():
                try:
                    client, address = server.accept()
                except socket.timeout:
                    continue
                except OSError:
                    break
                self.log(f"手机已连接：{address[0]}:{address[1]}")
                self.on_status(f"已连接：{address[0]}")
                with self.client_lock:
                    previous = self.current_client
                    self.current_client = client
                if previous is not None:
                    try:
                        previous.shutdown(socket.SHUT_RDWR)
                    except Exception:
                        pass
                    try:
                        previous.close()
                    except Exception:
                        pass
                try:
                    self._handle_client(client, address)
                except Exception as exc:
                    self.log(f"连接处理失败：{exc}")
                finally:
                    with self.client_lock:
                        if self.current_client is client:
                            self.current_client = None
                    try:
                        client.close()
                    except Exception:
                        pass
                    self.log("手机连接已断开")
                    if not self.stop_event.is_set():
                        self.on_status(f"监听中（端口 {self.port}），等待手机连接")
        finally:
            try:
                server.close()
            except Exception:
                pass
            if self.server_socket is server:
                self.server_socket = None

    def _send_packet(self, client, send_lock, frame_type, flags, payload):
        header = struct.pack(">IBBq", 10 + len(payload), frame_type, flags, time.time_ns() // 1000)
        with send_lock:
            client.sendall(header + payload)

    def _handle_client(self, client, address):
        if ImageGrab is None:
            self.log(f"缺少 Pillow：{PIL_IMPORT_ERROR}")
            return
        try:
            client.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        except Exception:
            pass
        send_lock = threading.Lock()
        stop_local = threading.Event()
        probe = ImageGrab.grab()
        width, height = probe.size
        orientation = 0 if height >= width else 1
        fps = FPS_VALUES[self.fps_index]
        audio_on = self.audio_enabled and AUDIO_AVAILABLE
        handshake = struct.pack(
            ">4sBBBBIIIIII",
            MAGIC,
            PROTOCOL_VERSION,
            VIDEO_CODEC_IMAGE_JPEG,
            orientation,
            AUDIO_CODEC_PCM if audio_on else AUDIO_CODEC_NONE,
            width,
            height,
            fps,
            AUDIO_SAMPLE_RATE if audio_on else 0,
            AUDIO_CHANNELS if audio_on else 0,
            0,
        )
        state = {
            "connected": True,
            "quality": self.quality_index,
            "fps": self.fps_index,
            "client_audio": True,
        }
        self.current_state = state
        try:
            with send_lock:
                client.sendall(handshake)
            config_payload = f"jpeg {width}x{height}@{fps}".encode("utf-8")
            self._send_packet(client, send_lock, FRAME_CONFIG, 0, config_payload)
            self.log(f"已发送握手：{width}x{height}，{fps} fps，音频={'开' if audio_on else '关'}")
        except OSError as exc:
            self.log(f"发送握手失败：{exc}")
            state["connected"] = False
            return

        reader = threading.Thread(
            target=self._control_reader,
            args=(client, state, stop_local),
            daemon=True,
        )
        heartbeat = threading.Thread(
            target=self._heartbeat_loop,
            args=(client, state, send_lock, stop_local),
            daemon=True,
        )
        audio_thread = threading.Thread(
            target=self._audio_loop,
            args=(client, state, send_lock, stop_local),
            daemon=True,
        )
        reader.start()
        heartbeat.start()
        audio_thread.start()

        first_image = probe
        try:
            while not self.stop_event.is_set() and state["connected"] and not stop_local.is_set():
                loop_start = time.monotonic()
                quality_index = clamp(state["quality"], 0, 3)
                fps_index = clamp(state["fps"], 0, 2)
                target_fps = FPS_VALUES[fps_index]
                try:
                    image = first_image if first_image is not None else ImageGrab.grab()
                    first_image = None
                    image = resize_for_quality(image, quality_index)
                    buffer = io.BytesIO()
                    image.convert("RGB").save(
                        buffer,
                        format="JPEG",
                        quality=JPEG_QUALITY[quality_index],
                    )
                    payload = buffer.getvalue()
                    self._send_packet(client, send_lock, FRAME_VIDEO, FLAG_KEY_FRAME, payload)
                except OSError:
                    break
                except Exception as exc:
                    self.log(f"画面捕获或编码失败：{exc}")
                    break
                elapsed = time.monotonic() - loop_start
                delay = max(0.0, (1.0 / target_fps) - elapsed)
                if delay > 0:
                    stop_local.wait(delay)
        finally:
            state["connected"] = False
            stop_local.set()
            self.current_state = None
            reader.join(timeout=0.5)
            heartbeat.join(timeout=0.5)
            audio_thread.join(timeout=1.0)

    def _control_reader(self, client, state, stop_local):
        try:
            while not self.stop_event.is_set() and state["connected"] and not stop_local.is_set():
                header = recv_exact(client, 14)
                if header is None:
                    break
                body_length, frame_type, _flags, _timestamp = struct.unpack(">IBBq", header)
                payload_length = body_length - 10
                if payload_length < 0 or payload_length > 65536:
                    break
                payload = recv_exact(client, payload_length) if payload_length > 0 else b""
                if payload is None:
                    break
                if frame_type != FRAME_CONTROL or not payload:
                    continue
                try:
                    message = json.loads(payload.decode("utf-8"))
                except Exception:
                    continue
                if not isinstance(message, dict) or message.get("type") != "config":
                    continue
                if "quality" in message:
                    state["quality"] = clamp(message["quality"], 0, 3)
                if "fps" in message:
                    state["fps"] = clamp(message["fps"], 0, 2)
                if "audioEnabled" in message:
                    state["client_audio"] = bool(message["audioEnabled"])
                self.log(
                    "手机设置：画质={}，帧率={}，声音={}".format(
                        state["quality"],
                        FPS_VALUES[state["fps"]],
                        "开" if state["client_audio"] else "关",
                    )
                )
        except Exception:
            pass
        finally:
            state["connected"] = False
            stop_local.set()

    def _heartbeat_loop(self, client, state, send_lock, stop_local):
        while not self.stop_event.is_set() and state["connected"] and not stop_local.is_set():
            if stop_local.wait(HEARTBEAT_INTERVAL):
                break
            if not state["connected"]:
                break
            try:
                self._send_packet(client, send_lock, FRAME_HEARTBEAT, 0, b"")
            except Exception:
                state["connected"] = False
                stop_local.set()
                break

    def _audio_loop(self, client, state, send_lock, stop_local):
        if not AUDIO_AVAILABLE:
            return
        audio_queue = queue.Queue(maxsize=30)
        pending = bytearray()
        stream = None
        warned = False

        def callback(indata, _frames, _time_info, _status):
            try:
                audio_queue.put_nowait(bytes(indata))
            except queue.Full:
                pass

        try:
            while not self.stop_event.is_set() and state["connected"] and not stop_local.is_set():
                should_send = self.audio_enabled and state["client_audio"]
                if not should_send:
                    if stream is not None:
                        try:
                            stream.stop()
                            stream.close()
                        except Exception:
                            pass
                        stream = None
                        self.log("电脑麦克风音频已暂停")
                    pending.clear()
                    stop_local.wait(0.1)
                    continue
                if stream is None:
                    try:
                        stream = sd.InputStream(
                            samplerate=AUDIO_SAMPLE_RATE,
                            channels=AUDIO_CHANNELS,
                            dtype="int16",
                            blocksize=AUDIO_BLOCK_FRAMES,
                            callback=callback,
                        )
                        stream.start()
                        self.log("电脑麦克风音频采集已启动")
                    except Exception as exc:
                        if not warned:
                            self.log(f"麦克风不可用，音频关闭：{exc}")
                            warned = True
                        stream = None
                        stop_local.wait(0.5)
                        continue
                try:
                    chunk = audio_queue.get(timeout=0.2)
                except queue.Empty:
                    continue
                pending.extend(chunk)
                while len(pending) >= AUDIO_CHUNK_BYTES and state["connected"]:
                    pcm = bytes(pending[:AUDIO_CHUNK_BYTES])
                    del pending[:AUDIO_CHUNK_BYTES]
                    timestamp = time.time_ns() // 1000
                    payload = struct.pack(
                        ">IIIqI",
                        AUDIO_SAMPLE_RATE,
                        AUDIO_CHANNELS,
                        AUDIO_BIT_DEPTH,
                        timestamp,
                        len(pcm),
                    ) + pcm
                    try:
                        self._send_packet(client, send_lock, FRAME_AUDIO, 0, payload)
                    except Exception:
                        state["connected"] = False
                        stop_local.set()
                        break
        finally:
            if stream is not None:
                try:
                    stream.stop()
                    stream.close()
                except Exception:
                    pass


def resize_for_quality(image, quality_index):
    edge = QUALITY_EDGES[clamp(quality_index, 0, 3)]
    if edge <= 0:
        return image
    width, height = image.size
    long_edge = max(width, height)
    if long_edge <= edge or long_edge <= 0:
        return image
    scale = edge / float(long_edge)
    new_width = max(2, int(width * scale) // 2 * 2)
    new_height = max(2, int(height * scale) // 2 * 2)
    return image.resize((new_width, new_height))


def recv_exact(sock, length):
    data = bytearray()
    while len(data) < length:
        try:
            chunk = sock.recv(length - len(data))
        except OSError:
            return None
        if not chunk:
            return None
        data.extend(chunk)
    return bytes(data)


def run_gui():
    try:
        import tkinter as tk
        from tkinter import messagebox, scrolledtext, ttk
    except Exception as exc:
        print("Tkinter is not available:", exc)
        print("On Windows install the standard Python 3 installer, then run pc_server.py.")
        sys.exit(1)

    class PcCastApp:
        QUALITY_NAMES = ["流畅", "标清", "高清", "原画"]
        FPS_NAMES = ["15", "30", "60"]

        def __init__(self, root):
            self.root = root
            self.server = None
            root.title("Bluke 电脑投屏服务端（TCP 7890）")
            root.geometry("700x600")
            root.minsize(620, 520)

            frame = ttk.Frame(root, padding=12)
            frame.pack(fill="both", expand=True)

            self.ip_label = ttk.Label(
                frame,
                text=f"本机局域网 IP：{local_ipv4()}（手机端填写此 IP 和端口，默认 7890）",
                font=("Microsoft YaHei UI", 11, "bold"),
            )
            self.ip_label.pack(anchor="w", pady=(0, 8))

            settings = ttk.LabelFrame(frame, text="投屏设置", padding=8)
            settings.pack(fill="x", pady=(0, 8))

            ttk.Label(settings, text="端口：").grid(row=0, column=0, sticky="w")
            self.port_var = tk.StringVar(value=str(DEFAULT_PORT))
            ttk.Entry(settings, textvariable=self.port_var, width=8).grid(row=0, column=1, sticky="w", padx=(0, 12))

            ttk.Label(settings, text="画质：").grid(row=0, column=2, sticky="w")
            self.quality_var = tk.StringVar(value="标清")
            quality_box = ttk.Combobox(
                settings,
                textvariable=self.quality_var,
                values=self.QUALITY_NAMES,
                state="readonly",
                width=7,
            )
            quality_box.grid(row=0, column=3, sticky="w", padx=(0, 12))
            quality_box.bind("<<ComboboxSelected>>", self.on_settings_changed)

            ttk.Label(settings, text="帧率：").grid(row=0, column=4, sticky="w")
            self.fps_var = tk.StringVar(value="30")
            fps_box = ttk.Combobox(
                settings,
                textvariable=self.fps_var,
                values=self.FPS_NAMES,
                state="readonly",
                width=5,
            )
            fps_box.grid(row=0, column=5, sticky="w")
            fps_box.bind("<<ComboboxSelected>>", self.on_settings_changed)

            self.audio_var = tk.BooleanVar(value=False)
            audio_check = ttk.Checkbutton(
                settings,
                text="采集电脑麦克风声音（PCM16，需允许麦克风权限）",
                variable=self.audio_var,
                command=self.on_audio_changed,
            )
            audio_check.grid(row=1, column=0, columnspan=6, sticky="w", pady=(8, 0))

            controls = ttk.Frame(frame)
            controls.pack(fill="x", pady=(0, 8))
            self.start_btn = ttk.Button(controls, text="开始服务", command=self.start_server)
            self.start_btn.pack(side="left")
            self.stop_btn = ttk.Button(controls, text="停止服务", command=self.stop_server, state="disabled")
            self.stop_btn.pack(side="left", padx=(8, 0))
            self.status_var = tk.StringVar(value="未启动")
            ttk.Label(controls, text="状态：").pack(side="left", padx=(16, 2))
            ttk.Label(controls, textvariable=self.status_var, foreground="#1677ff").pack(side="left")

            tip = ttk.Label(
                frame,
                text="首次运行若 Windows 弹出防火墙提示，请勾选“专用网络”并允许；或手动允许 Python / TCP 7890 端口。",
                foreground="#ad6800",
                wraplength=660,
            )
            tip.pack(anchor="w", pady=(0, 8))

            self.log_text = scrolledtext.ScrolledText(frame, height=18, state="disabled", wrap="word")
            self.log_text.pack(fill="both", expand=True)

            root.protocol("WM_DELETE_WINDOW", self.on_close)
            self.log("服务端已就绪。请点击“开始服务”，然后在手机端填写上方 IP 和端口后连接。")
            if not AUDIO_AVAILABLE:
                self.log("提示：未检测到 sounddevice/numpy，麦克风音频不可用；视频仍可正常投屏。")
            if ImageGrab is None:
                self.log(f"错误：未安装 Pillow（{PIL_IMPORT_ERROR}）。请运行 pip install -r requirements.txt。")

        def log(self, message):
            line = f"[{time.strftime('%H:%M:%S')}] {message}\n"

            def append():
                try:
                    self.log_text.configure(state="normal")
                    self.log_text.insert("end", line)
                    self.log_text.see("end")
                    self.log_text.configure(state="disabled")
                except Exception:
                    pass

            try:
                self.root.after(0, append)
            except Exception:
                pass

        def set_status(self, text):
            def apply():
                try:
                    self.status_var.set(text)
                except Exception:
                    pass

            try:
                self.root.after(0, apply)
            except Exception:
                pass

        def current_quality_index(self):
            try:
                return self.QUALITY_NAMES.index(self.quality_var.get())
            except ValueError:
                return 1

        def current_fps_index(self):
            try:
                return self.FPS_NAMES.index(self.fps_var.get())
            except ValueError:
                return 1

        def on_settings_changed(self, _event=None):
            if self.server is not None:
                self.server.update_live_settings(
                    self.current_quality_index(),
                    self.current_fps_index(),
                    bool(self.audio_var.get()),
                )
                self.log(
                    f"设置更新：画质={self.quality_var.get()}，帧率={self.fps_var.get()} fps"
                )

        def on_audio_changed(self):
            enabled = bool(self.audio_var.get())
            if enabled and not AUDIO_AVAILABLE:
                self.log("未安装 sounddevice/numpy，无法采集麦克风音频。")
            if self.server is not None:
                self.server.update_live_settings(
                    self.server.quality_index,
                    self.server.fps_index,
                    enabled,
                )
            self.log("电脑麦克风音频：" + ("开启" if enabled else "关闭"))

        def start_server(self):
            if self.server is not None:
                return
            if ImageGrab is None:
                messagebox.showerror("缺少 Pillow", "请先运行：pip install -r requirements.txt")
                return
            try:
                port = int(self.port_var.get().strip())
            except ValueError:
                messagebox.showerror("端口错误", "请输入 1 到 65535 之间的端口号。")
                return
            if not (1 <= port <= 65535):
                messagebox.showerror("端口错误", "请输入 1 到 65535 之间的端口号。")
                return
            self.server = PcCastServer(
                port,
                self.current_quality_index(),
                self.current_fps_index(),
                bool(self.audio_var.get()),
                self.log,
                self.set_status,
            )
            self.start_btn.configure(state="disabled")
            self.stop_btn.configure(state="normal")
            self.server.start()

        def stop_server(self):
            server = self.server
            self.server = None
            if server is not None:
                server.stop()
                self.log("服务已停止。")
            self.start_btn.configure(state="normal")
            self.stop_btn.configure(state="disabled")

        def on_close(self):
            try:
                self.stop_server()
            finally:
                self.root.destroy()

    root = tk.Tk()
    PcCastApp(root)
    root.mainloop()


if __name__ == "__main__":
    run_gui()
