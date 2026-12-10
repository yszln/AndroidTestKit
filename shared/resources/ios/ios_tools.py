#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""AndroidKit iOS 一次性工具脚本。成功时在 stdout 输出一行 JSON，失败时退出码为 1 并向 stderr 写入原因。

用法
  ios_tools.py devices
  ios_tools.py location --udid UDID --lat 39.9 --lon 116.4     # 常驻，stdin 收到 quit 或关闭后恢复真实定位并退出
  ios_tools.py pcap --udid UDID --out FILE [--process NAME]    # 常驻，stdin 收到 quit 或关闭后结束抓包
  ios_tools.py fs --udid UDID --domain media|crash|app|appdocs [--bundle BUNDLE_ID] OP [参数...]
      OP: ls PATH | cat PATH | pull REMOTE LOCAL | push LOCAL REMOTE | rm PATH | mkdir PATH | mv SRC DST
"""
import argparse
import asyncio
import contextlib
import json
import posixpath
import sys
from datetime import datetime

MAX_CAT_BYTES = 2 * 1024 * 1024


def out(obj) -> None:
    sys.stdout.buffer.write((json.dumps(obj, ensure_ascii=False) + "\n").encode("utf-8"))
    sys.stdout.buffer.flush()


async def cmd_devices(_args) -> None:
    from pymobiledevice3 import usbmux

    devices = await usbmux.list_devices()
    result = []
    for d in devices:
        result.append({"udid": d.serial, "connection": d.connection_type})
    out(result)


@contextlib.asynccontextmanager
async def open_afc(lockdown, domain: str, bundle: str):
    if domain == "media":
        from pymobiledevice3.services.afc import AfcService

        async with AfcService(lockdown) as afc:
            yield afc
    elif domain == "crash":
        from pymobiledevice3.services.crash_reports import CrashReportsManager

        async with CrashReportsManager(lockdown) as manager:
            with contextlib.suppress(Exception):
                await manager.flush()
            yield manager.afc
    elif domain in ("app", "appdocs"):
        from pymobiledevice3.services.house_arrest import HouseArrestService

        if not bundle:
            raise ValueError("应用沙盒需要指定 --bundle")
        service = await HouseArrestService.create(lockdown=lockdown, bundle_id=bundle, documents_only=(domain == "appdocs"))
        try:
            yield service
        finally:
            with contextlib.suppress(Exception):
                await service.aclose()
    else:
        raise ValueError(f"未知的文件域: {domain}")


def _iso(value) -> str:
    if isinstance(value, datetime):
        return value.isoformat(timespec="seconds")
    return ""


async def op_ls(afc, path: str) -> dict:
    names = await afc.listdir(path)
    sem = asyncio.Semaphore(16)

    async def one(name: str) -> dict:
        full = posixpath.join(path, name)
        async with sem:
            try:
                st = await afc.stat(full)
            except Exception:  # noqa: BLE001
                st = {}
        kind = st.get("st_ifmt", "")
        is_dir = kind == "S_IFDIR"
        if kind == "S_IFLNK":  # 符号链接指向目录时也当目录处理
            with contextlib.suppress(Exception):
                is_dir = await afc.isdir(await afc.resolve_path(full))
        return {
            "name": name,
            "isDir": is_dir,
            "isLink": kind == "S_IFLNK",
            "size": int(st.get("st_size", 0) or 0),
            "mtime": _iso(st.get("st_mtime")),
        }

    entries = await asyncio.gather(*(one(n) for n in names if n not in (".", "..")))
    entries.sort(key=lambda e: (not e["isDir"], e["name"].lower()))
    return {"path": path, "entries": entries}


async def op_cat(afc, path: str) -> dict:
    data = await afc.get_file_contents(path)
    truncated = len(data) > MAX_CAT_BYTES
    return {"path": path, "truncated": truncated, "text": data[:MAX_CAT_BYTES].decode("utf-8", errors="replace")}


async def cmd_fs(args) -> None:
    from pymobiledevice3.lockdown import create_using_usbmux

    lockdown = await create_using_usbmux(serial=args.udid)
    try:
        async with open_afc(lockdown, args.domain, args.bundle) as afc:
            op, params = args.op, args.params
            if op == "ls":
                out(await op_ls(afc, params[0] if params else "/"))
            elif op == "cat":
                out(await op_cat(afc, params[0]))
            elif op == "pull":
                await afc.pull(params[0], params[1], progress_bar=False)
                out({"ok": True})
            elif op == "push":
                await afc.push(params[0], params[1], progress_bar=False)
                out({"ok": True})
            elif op == "rm":
                await afc.rm(params[0])
                out({"ok": True})
            elif op == "mkdir":
                await afc.makedirs(params[0])
                out({"ok": True})
            elif op == "mv":
                await afc.rename(params[0], params[1])
                out({"ok": True})
            else:
                raise ValueError(f"未知操作: {op}")
    finally:
        with contextlib.suppress(Exception):
            await lockdown.close()


def _block_until_quit() -> None:
    for line in sys.stdin:
        if line.strip() == "quit":
            return


async def _wait_quit() -> None:
    await asyncio.get_running_loop().run_in_executor(None, _block_until_quit)


async def cmd_location(args) -> None:
    """保持定位模拟直到 stdin 收到 quit / 被关闭，随后恢复真实定位。iOS 17+ 经 DVT，旧系统经 DtSimulateLocation。"""
    from pymobiledevice3.lockdown import create_using_usbmux

    lockdown = await create_using_usbmux(serial=args.udid)
    tunnel = None
    try:
        major = int(str(lockdown.product_version).split(".")[0])
        if major >= 17:
            from pymobiledevice3.remote.userspace_tunnel import UserspaceRsdTunnel
            from pymobiledevice3.services.dvt.instruments.dvt_provider import DvtProvider
            from pymobiledevice3.services.dvt.instruments.location_simulation import LocationSimulation

            tunnel = UserspaceRsdTunnel(serial=args.udid)
            rsd = await tunnel.aopen()
            async with DvtProvider(rsd) as dvt, LocationSimulation(dvt) as sim:
                await sim.set(args.lat, args.lon)
                out({"ok": True, "state": "running"})
                await _wait_quit()
                with contextlib.suppress(Exception):
                    await sim.clear()
        else:
            from pymobiledevice3.services.simulate_location import DtSimulateLocation

            sim = DtSimulateLocation(lockdown)
            await sim.set(args.lat, args.lon)
            out({"ok": True, "state": "running"})
            await _wait_quit()
            with contextlib.suppress(Exception):
                await sim.clear()
    finally:
        if tunnel is not None:
            with contextlib.suppress(Exception):
                await tunnel.aclose()
        with contextlib.suppress(Exception):
            await lockdown.close()


async def cmd_pcap(args) -> None:
    from pymobiledevice3.lockdown import create_using_usbmux
    from pymobiledevice3.services.pcapd import PcapdService

    lockdown = await create_using_usbmux(serial=args.udid)
    try:
        service = PcapdService(lockdown=lockdown)
        packets = service.watch(packets_count=-1, process=args.process or None)
        with open(args.out, "wb") as fh:
            writer = asyncio.create_task(service.write_to_pcap(fh, packets))
            quitter = asyncio.ensure_future(_wait_quit())
            out({"ok": True, "state": "running", "path": args.out})
            await asyncio.wait({writer, quitter}, return_when=asyncio.FIRST_COMPLETED)
            writer.cancel()
            with contextlib.suppress(asyncio.CancelledError, Exception):
                await writer
            if writer.done() and not writer.cancelled() and writer.exception() is not None:
                raise writer.exception()
    finally:
        with contextlib.suppress(Exception):
            await lockdown.close()

def main() -> int:
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("devices")
    fs = sub.add_parser("fs")
    fs.add_argument("--udid", required=True)
    fs.add_argument("--domain", default="media")
    fs.add_argument("--bundle", default="")
    fs.add_argument("op")
    fs.add_argument("params", nargs="*")
    loc = sub.add_parser("location")
    loc.add_argument("--udid", required=True)
    loc.add_argument("--lat", type=float, required=True)
    loc.add_argument("--lon", type=float, required=True)
    cap = sub.add_parser("pcap")
    cap.add_argument("--udid", required=True)
    cap.add_argument("--out", required=True)
    cap.add_argument("--process", default="")
    args = parser.parse_args()

    if sys.platform == "win32":
        asyncio.set_event_loop_policy(asyncio.WindowsSelectorEventLoopPolicy())
    try:
        handlers = {"devices": cmd_devices, "fs": cmd_fs, "location": cmd_location, "pcap": cmd_pcap}
        asyncio.run(handlers[args.command](args))
        return 0
    except Exception as exc:  # noqa: BLE001
        print(f"{type(exc).__name__}: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
