#!/usr/bin/env python3
"""从 twoyi 官方 release APK 提取 rootfs.7z 与 rom.ini 到 app/src/main/assets。

由于 rootfs.7z 约 200MB，超过 GitHub 单文件 100MB 限制，本仓库不包含它。
构建前运行本脚本即可获取官方 ROM（与本项目已自编译的 libtwoyi.so 配套）。
"""
import json
import os
import sys
import urllib.request
import zipfile

ASSETS = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets")
API = "https://api.github.com/repos/twoyi/twoyi/releases/latest"


def main():
    os.makedirs(ASSETS, exist_ok=True)
    rootfs = os.path.join(ASSETS, "rootfs.7z")
    if os.path.exists(rootfs) and os.path.getsize(rootfs) > 100_000_000:
        print("rootfs.7z already present, skip.")
        return

    req = urllib.request.Request(API, headers={"User-Agent": "ChatYUE-build"})
    with urllib.request.urlopen(req, timeout=60) as r:
        release = json.load(r)
    apk = next((a for a in release["assets"] if a["name"].endswith(".apk")), None)
    if not apk:
        print("No APK asset found in latest release", file=sys.stderr)
        sys.exit(1)
    url = apk["browser_download_url"]
    print("Downloading", url)
    tmp = os.path.join(ASSETS, "_twoyi.apk")
    urllib.request.urlretrieve(url, tmp)
    with zipfile.ZipFile(tmp) as z:
        z.extract("assets/rootfs.7z", os.path.dirname(ASSETS))
        z.extract("assets/rom.ini", os.path.dirname(ASSETS))
    os.remove(tmp)
    print("Done. rootfs.7z size =", os.path.getsize(rootfs))


if __name__ == "__main__":
    main()
