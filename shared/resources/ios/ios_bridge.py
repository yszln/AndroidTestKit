#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""AndroidKit iOS 屏幕桥（常驻进程）。

由桌面端拉起，负责：
  * 持续截屏并以 JPEG 帧推送（优先 DVT 截图服务，其次 WebDriverAgent 截图）
  * 通过 WebDriverAgent 注入点按 / 滑动 / 按键 / 输入（设备已安装并运行 WDA 时可用）
  * 录屏（把帧编码成 MP4）、保存当前帧为 PNG

通信协议
  stdout（二进制）：重复的 [1 字节类型][4 字节大端长度][负载]
      类型 b"F"：JPEG 帧；类型 b"E"：UTF-8 JSON 事件
  stdin（文本）：每行一条 JSON 指令，例如 {"cmd": "tap", "x": 0.5, "y": 0.3}（坐标为 0~1 的归一化值）
  stderr：诊断日志
"""
import argparse
import asyncio
import contextlib
import io
import json
import struct
import sys
import threading
import time

_OUT = sys.stdout.buffer
_OUT_LOCK = threading.Lock()
# 防止任何第三方库误写 stdout 污染二进制协议
sys.stdout = sys.stderr


def emit(kind: bytes, payload: bytes) -> None:
    with _OUT_LOCK:
        _OUT.write(kind + struct.pack(">I", len(payload)) + payload)
        _OUT.flush()


def event(_event_name: str, **fields) -> None:
    fields["event"] = _event_name
    emit(b"E", json.dumps(fields, ensure_ascii=False).encode("utf-8"))


def log(message: str) -> None:
    print(message, file=sys.stderr, flush=True)


class Recorder:
    """把最近一帧按固定帧率编码为 H.264 MP4（屏幕截图流本身是不定帧率的）。"""

    def __init__(self, path: str, fps: int = 10):
        import av  # 延迟导入

        self.path = path
        self.fps = fps
        self.av = av
        self.container = av.open(path, "w")
        self.stream = self.container.add_stream("libx264", rate=fps)
        self.stream.pix_fmt = "yuv420p"
        self.stream.options = {"preset": "veryfast", "crf": "28"}
        self.size = None
        self.frames = 0
        self.task = None

    def _encode(self, img) -> None:
        longest = max(img.size)
        if longest > 1280:  # 录屏不需要原始 Retina 分辨率，降低编码压力
            ratio = 1280.0 / longest
            img = img.resize((max(2, int(img.width * ratio)), max(2, int(img.height * ratio))))
        w, h = img.size
        w -= w % 2
        h -= h % 2
        if self.size is None:
            self.size = (w, h)
            self.stream.width, self.stream.height = w, h
        if img.size != self.size:
            img = img.resize(self.size)
        frame = self.av.VideoFrame.from_image(img.convert("RGB"))
        for packet in self.stream.encode(frame):
            self.container.mux(packet)
        self.frames += 1

    async def run(self, get_image):
        loop = asyncio.get_running_loop()
        interval = 1.0 / self.fps
        next_tick = time.monotonic()
        while True:
            img = get_image()
            if img is not None:
                await loop.run_in_executor(None, self._encode, img)
            next_tick += interval
            await asyncio.sleep(max(0.0, next_tick - time.monotonic()))

    def close(self) -> int:
        with contextlib.suppress(Exception):
            if self.size is not None:
                for packet in self.stream.encode():
                    self.container.mux(packet)
        with contextlib.suppress(Exception):
            self.container.close()
        return self.frames


class Bridge:
    def __init__(self, args):
        self.args = args
        self.udid = args.udid
        self.fake = args.fake
        self.fps = max(1, min(30, args.fps))
        self.scale = max(0.2, min(1.0, args.scale))
        self.quality = max(30, min(95, args.quality))

        self.lockdown = None
        self.tunnel = None
        self.rsd = None
        self.stack = None
        self.shot = None
        self.wda = None
        self.wda_session = None
        self.wda_size = None
        self.runner_task = None

        self.last_png = None
        self.last_image = None
        self.recorder = None
        self.recorder_task = None
        self.quit = asyncio.Event()
        self.mode = "fake" if args.fake else None
        self._reported = set()
        self._fake_counter = 0

    # ---------- 连接 ----------
    async def open_device(self) -> None:
        if self.fake:
            return
        from pymobiledevice3.lockdown import create_using_usbmux

        self.lockdown = await create_using_usbmux(serial=self.udid)
        try:
            major = int(str(self.lockdown.product_version).split(".")[0])
        except ValueError:
            major = 0
        if major >= 17:
            from pymobiledevice3.remote.userspace_tunnel import UserspaceRsdTunnel

            self.tunnel = UserspaceRsdTunnel(serial=self.udid)
            self.rsd = await self.tunnel.aopen()
        else:
            self.rsd = self.lockdown

    async def open_dvt(self) -> bool:
        if self.fake:
            return True
        from pymobiledevice3.services.dvt.instruments.dvt_provider import DvtProvider
        from pymobiledevice3.services.dvt.instruments.screenshot import Screenshot

        stack = contextlib.AsyncExitStack()
        try:
            dvt = await stack.enter_async_context(DvtProvider(self.rsd))
            self.shot = await stack.enter_async_context(Screenshot(dvt))
            self.stack = stack
            self.mode = "dvt"
            return True
        except Exception as exc:  # noqa: BLE001
            with contextlib.suppress(Exception):
                await stack.aclose()
            self.shot = None
            self.stack = None
            self._report_error("dvt", f"开发者截图服务不可用：{type(exc).__name__}: {exc}")
            return False

    async def close_dvt(self) -> None:
        self.shot = None
        if self.stack is not None:
            with contextlib.suppress(Exception):
                await self.stack.aclose()
            self.stack = None

    def _report_error(self, code: str, message: str) -> None:
        key = (code, message)
        if key not in self._reported:
            self._reported.add(key)
            event("error", code=code, message=message)

    # ---------- WDA ----------
    def _wda_client(self):
        if self.wda is None and self.lockdown is not None:
            from pymobiledevice3.services.wda import WdaServiceClient

            self.wda = WdaServiceClient(service_provider=self.lockdown, port=self.args.wda_port, timeout=8.0)
        return self.wda

    async def wda_available(self) -> bool:
        if self.fake:
            return True
        client = self._wda_client()
        if client is None:
            return False
        try:
            await client.get_status()
            return True
        except Exception:  # noqa: BLE001
            return False

    async def ensure_wda_session(self):
        client = self._wda_client()
        if client is None:
            raise RuntimeError("设备未连接")
        if self.wda_session is None:
            self.wda_session = await client.start_session()
        if self.wda_size is None:
            data = await client.get_window_size(session_id=self.wda_session)
            value = data.get("value", data) if isinstance(data, dict) else {}
            self.wda_size = (float(value["width"]), float(value["height"]))
        return client

    async def wda_call(self, action):
        """执行一次 WDA 动作；会话失效时自动重建并重试一次。"""
        if self.fake:
            return await action(None)
        try:
            client = await self.ensure_wda_session()
            return await action(client)
        except Exception as first:  # noqa: BLE001
            log(f"WDA 调用失败，重建会话: {first}")
            self.wda_session = None
            self.wda_size = None
            client = await self.ensure_wda_session()
            return await action(client)

    async def start_runner(self, bundle_id: str) -> None:
        if self.fake:
            event("wda", state="started", bundle=bundle_id)
            return
        if self.runner_task is not None:
            self.runner_task.cancel()
            self.runner_task = None
        from pymobiledevice3.cli.developer.wda import wait_for_xctest_app

        self.runner_task = await wait_for_xctest_app(self.rsd, bundle_id)
        self.wda_session = None
        self.wda_size = None
        event("wda", state="started", bundle=bundle_id)

    # ---------- 控制 ----------
    async def tap(self, nx: float, ny: float) -> None:
        if self.fake:
            return event("fake", action="tap", x=nx, y=ny)

        async def action(client):
            w, h = self.wda_size
            await client._request_json(
                "POST", f"/session/{self.wda_session}/wda/tap/0", {"x": nx * w, "y": ny * h}
            )

        await self.wda_call(action)

    async def swipe(self, x1: float, y1: float, x2: float, y2: float, duration: float) -> None:
        if self.fake:
            return event("fake", action="swipe", x1=x1, y1=y1, x2=x2, y2=y2)

        async def action(client):
            w, h = self.wda_size
            await client.swipe(
                int(x1 * w), int(y1 * h), int(x2 * w), int(y2 * h),
                duration=max(0.05, duration), session_id=self.wda_session,
            )

        await self.wda_call(action)

    async def long_press(self, nx: float, ny: float, duration: float) -> None:
        if self.fake:
            return event("fake", action="long_press", x=nx, y=ny)

        async def action(client):
            w, h = self.wda_size
            await client._request_json(
                "POST", f"/session/{self.wda_session}/wda/touchAndHold",
                {"x": nx * w, "y": ny * h, "duration": duration},
            )

        await self.wda_call(action)

    async def press(self, name: str) -> None:
        if self.fake:
            return event("fake", action="press", name=name)

        async def action(client):
            await client.press_button(name, session_id=self.wda_session)

        await self.wda_call(action)

    async def type_text(self, text: str) -> None:
        if self.fake:
            return event("fake", action="type", text=text)

        async def action(client):
            await client.send_keys(text, session_id=self.wda_session)

        await self.wda_call(action)

    # ---------- 取帧 ----------
    def _fake_png(self) -> bytes:
        from PIL import Image, ImageDraw

        self._fake_counter += 1
        img = Image.new("RGB", (390, 844), (30 + self._fake_counter % 200, 90, 160))
        ImageDraw.Draw(img).text((20, 20), f"frame {self._fake_counter}", fill=(255, 255, 255))
        buf = io.BytesIO()
        img.save(buf, "PNG")
        return buf.getvalue()

    async def grab(self) -> bytes:
        if self.fake:
            return self._fake_png()
        if self.shot is not None:
            try:
                return await self.shot.get_screenshot()
            except Exception as exc:  # noqa: BLE001
                log(f"DVT 截图失败: {exc}")
                await self.close_dvt()
        if await self.wda_available():
            client = await self.ensure_wda_session()
            self.mode = "wda"
            return await client.get_screenshot(session_id=self.wda_session)
        raise RuntimeError("没有可用的截图来源")

    def _encode(self, png: bytes):
        from PIL import Image

        img = Image.open(io.BytesIO(png))
        img.load()
        full = img.convert("RGB")
        out = full
        if self.scale < 0.999:
            out = full.resize((max(2, int(full.width * self.scale)), max(2, int(full.height * self.scale))))
        buf = io.BytesIO()
        out.save(buf, "JPEG", quality=self.quality)
        return buf.getvalue(), full

    async def stream(self) -> None:
        loop = asyncio.get_running_loop()
        announced = False
        while not self.quit.is_set():
            started = time.monotonic()
            try:
                if self.shot is None and self.mode != "wda" and not self.fake:
                    await self.open_dvt()
                png = await self.grab()
                jpeg, full = await loop.run_in_executor(None, self._encode, png)
                self.last_png, self.last_image = png, full
                emit(b"F", jpeg)
                self._reported.clear()
                if not announced:
                    announced = True
                    event("ready", mode=self.mode, wda=await self.wda_available(), width=full.width, height=full.height)
            except asyncio.CancelledError:
                raise
            except Exception as exc:  # noqa: BLE001
                self._report_error("capture", f"截屏失败：{type(exc).__name__}: {exc}")
                announced = False
                await asyncio.sleep(2.0)
                continue
            await asyncio.sleep(max(0.0, 1.0 / self.fps - (time.monotonic() - started)))

    # ---------- 指令 ----------
    async def handle(self, cmd: dict) -> None:
        name = cmd.get("cmd")
        try:
            if name == "tap":
                await self.tap(float(cmd["x"]), float(cmd["y"]))
            elif name == "swipe":
                await self.swipe(float(cmd["x1"]), float(cmd["y1"]), float(cmd["x2"]), float(cmd["y2"]), float(cmd.get("duration", 0.25)))
            elif name == "long_press":
                await self.long_press(float(cmd["x"]), float(cmd["y"]), float(cmd.get("duration", 1.0)))
            elif name == "press":
                await self.press(str(cmd["name"]))
            elif name == "type":
                await self.type_text(str(cmd["text"]))
            elif name == "set":
                if "fps" in cmd:
                    self.fps = max(1, min(30, int(cmd["fps"])))
                if "scale" in cmd:
                    self.scale = max(0.2, min(1.0, float(cmd["scale"])))
                if "quality" in cmd:
                    self.quality = max(30, min(95, int(cmd["quality"])))
            elif name == "snap":
                if self.last_png is None:
                    raise RuntimeError("还没有可用的画面")
                with open(cmd["path"], "wb") as fh:
                    fh.write(self.last_png)
                event("snap", path=cmd["path"])
            elif name == "record_start":
                if self.recorder is not None:
                    raise RuntimeError("正在录制中")
                self.recorder = Recorder(cmd["path"], int(cmd.get("fps", 10)))
                self.recorder_task = asyncio.create_task(self.recorder.run(lambda: self.last_image))
                event("record", state="started", path=cmd["path"])
            elif name == "record_stop":
                await self.stop_record()
            elif name == "wda_start":
                await self.start_runner(str(cmd["bundle"]))
            elif name == "quit":
                self.quit.set()
            else:
                raise RuntimeError(f"未知指令: {name}")
        except Exception as exc:  # noqa: BLE001
            event("error", code="command", command=name, message=f"{type(exc).__name__}: {exc}")

    async def stop_record(self) -> None:
        if self.recorder is None:
            return
        if self.recorder_task is not None:
            self.recorder_task.cancel()
            with contextlib.suppress(asyncio.CancelledError, Exception):
                await self.recorder_task
        loop = asyncio.get_running_loop()
        recorder, path = self.recorder, self.recorder.path
        self.recorder = self.recorder_task = None
        frames = await loop.run_in_executor(None, recorder.close)
        event("record", state="stopped", path=path, frames=frames)

    async def shutdown(self) -> None:
        with contextlib.suppress(Exception):
            await self.stop_record()
        if self.runner_task is not None:
            self.runner_task.cancel()
        await self.close_dvt()
        if self.tunnel is not None:
            with contextlib.suppress(Exception):
                await self.tunnel.aclose()
        if self.lockdown is not None:
            with contextlib.suppress(Exception):
                await self.lockdown.close()


def start_stdin_reader(loop: asyncio.AbstractEventLoop, queue: "asyncio.Queue[dict]") -> None:
    def run():
        for line in sys.stdin:
            line = line.strip()
            if not line:
                continue
            try:
                loop.call_soon_threadsafe(queue.put_nowait, json.loads(line))
            except Exception:  # noqa: BLE001
                continue
        loop.call_soon_threadsafe(queue.put_nowait, {"cmd": "quit"})

    threading.Thread(target=run, daemon=True).start()


async def main(args) -> int:
    bridge = Bridge(args)
    queue: "asyncio.Queue[dict]" = asyncio.Queue()
    start_stdin_reader(asyncio.get_running_loop(), queue)
    try:
        await bridge.open_device()
    except Exception as exc:  # noqa: BLE001
        event("error", code="connect", message=f"连接设备失败：{type(exc).__name__}: {exc}", fatal=True)
        return 2

    stream_task = asyncio.create_task(bridge.stream())
    try:
        while not bridge.quit.is_set():
            cmd = await queue.get()
            if cmd.get("cmd") == "quit":
                break
            # 指令各自独立执行，避免一次慢操作（如启动 WDA）阻塞后续指令
            asyncio.create_task(bridge.handle(cmd))
    finally:
        stream_task.cancel()
        with contextlib.suppress(asyncio.CancelledError, Exception):
            await stream_task
        await bridge.shutdown()
    return 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--udid", default="")
    parser.add_argument("--fps", type=int, default=8)
    parser.add_argument("--scale", type=float, default=0.5)
    parser.add_argument("--quality", type=int, default=70)
    parser.add_argument("--wda-port", type=int, default=8100)
    parser.add_argument("--fake", action="store_true", help="测试模式：生成合成画面，不连接设备")
    if sys.platform == "win32":
        asyncio.set_event_loop_policy(asyncio.WindowsSelectorEventLoopPolicy())
    sys.exit(asyncio.run(main(parser.parse_args())))
