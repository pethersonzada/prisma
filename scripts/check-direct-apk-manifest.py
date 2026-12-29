#!/usr/bin/env python3
"""Audit the decoded packaged manifest; never rely only on source XML."""
import pathlib
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
FORBIDDEN = (
    "BIND_NOTIFICATION_LISTENER_SERVICE", "READ_SMS", "RECEIVE_SMS",
    "BIND_ACCESSIBILITY_SERVICE", "XWatchNotificationListener",
    "android.service.notification.NotificationListenerService",
)
def check(path: pathlib.Path):
    root = ET.parse(path).getroot()
    if root.tag != "manifest":
        raise ValueError(f"{path}: not an Android manifest")
    for element in root.iter():
        for value in element.attrib.values():
            if any(token in value for token in FORBIDDEN):
                raise ValueError(f"{path}: forbidden declaration: {value}")
    permissions = sorted({e.attrib[ANDROID+"name"] for e in root
                          if e.tag.startswith("uses-permission") and ANDROID+"name" in e.attrib})
    if "android.permission.BLUETOOTH_CONNECT" not in permissions:
        raise ValueError(f"{path}: missing BLE permission")
    services = root.findall("./application/service")
    if not any(e.get(ANDROID+"name", "").endswith(".XWatchConnectionService") and
               e.get(ANDROID+"foregroundServiceType") in ("connectedDevice", "16", "0x10", "0x00000010") for e in services):
        raise ValueError(f"{path}: missing BLE foreground service")
    print(f"PASS: {path}\nPermissions ({len(permissions)}):")
    print("\n".join(permissions))

if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit("Supply at least one manifest")
    for filename in sys.argv[1:]:
        check(pathlib.Path(filename))
