#!/usr/bin/env python3
"""校验 JRS 正式 APK，并输出可粘贴到 Gitee 发行说明末尾的校验行。"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

CERT = "e626f254b36fa6b44a59628a8be64c6e1c7378df1f5e54a95c2907310ebd358c"


def sdk_tool(name):
    sdk = os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME")
    local = Path(__file__).resolve().parents[1] / "local.properties"
    if not sdk and local.exists():
        sdk = next((line.split("=", 1)[1] for line in local.read_text().splitlines()
                    if line.startswith("sdk.dir=")), None)
    if sdk:
        for tool in sorted((Path(sdk) / "build-tools").glob("*/" + name), reverse=True):
            if tool.is_file():
                return str(tool)
    if shutil.which(name):
        return shutil.which(name)
    sys.exit("找不到 " + name + "，请设置 ANDROID_HOME。")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    apk = parser.parse_args().apk.resolve(strict=True)
    info = subprocess.check_output([sdk_tool("aapt"), "dump", "badging", apk], text=True)
    match = re.search(r"^package: name='com\.jrsapp' versionCode='(\d+)' versionName='(\d+\.\d+\.\d+)'", info, re.M)
    if not match or "application-debuggable" in info:
        sys.exit("请选择 JRS直播 正式版 APK。")
    code, version = match.groups()
    if apk.name != f"jrskan-{version}.apk":
        sys.exit(f"请将安装包命名为 jrskan-{version}.apk。")
    report = subprocess.check_output([sdk_tool("apksigner"), "verify", "--print-certs", apk], text=True)
    if re.findall(r"Signer #\d+ certificate SHA-256 digest: (\w+)", report) != [CERT]:
        sys.exit("安装包与已发布的正式签名不一致。")
    digest = hashlib.sha256()
    with apk.open("rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(block)
    print(f"Gitee 标签 {version}，版本代码 {code}，附件 {apk.name}", file=sys.stderr)
    print("请将下面一行原样放在发行说明末尾，前面留一个空行。", file=sys.stderr)
    print(f"JRS-APK: {apk.stat().st_size} {digest.hexdigest()}")


if __name__ == "__main__":
    main()
