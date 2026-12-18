"""Send reproducible Consumer Page reports with Android's developer HID test tool."""
import argparse
import json
import subprocess
import time

USAGE = {"up": 0x42, "down": 0x43, "left": 0x44, "right": 0x45,
         "center": 0x41, "back": 0x224, "youtube": 0x77, "netflix": 0x78, "source": 0x89, "home": 0x223}
DESCRIPTOR = [
    0x05, 0x0C,       # Consumer Page
    0x09, 0x01,       # Consumer Control
    0xA1, 0x01,       # Application collection
    0x19, 0x00, 0x2A, 0xFF, 0x03,
    0x15, 0x00, 0x26, 0xFF, 0x03,
    0x75, 0x10, 0x95, 0x01, 0x81, 0x00,
    0xC0,
]


def run(keys):
    with subprocess.Popen(["adb", "shell", "hid", "-"], stdin=subprocess.PIPE, text=True) as hid:
        def send(command, **fields):
            hid.stdin.write(json.dumps({"id": 1, "command": command, **fields}) + "\n")
            hid.stdin.flush()

        send("register", name="Pad Remote HID Test", vid=0x18D1, pid=0x9450,
             bus="bluetooth", descriptor=DESCRIPTOR)
        time.sleep(1.3)
        for item in keys:
            key, _, kind = item.partition(":")
            usage = USAGE[key]
            for _ in range(2 if kind == "double" else 1):
                send("report", report=[usage & 255, usage >> 8])
                time.sleep(0.65 if kind == "long" else 0.065)
                send("report", report=[0, 0])
                if kind == "double":
                    time.sleep(0.06)
            time.sleep(0.55)
        hid.stdin.close()
        if hid.wait(timeout=5) != 0:
            raise RuntimeError("Android's HID test command failed")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("key", nargs="+", help="e.g. center:double up:long netflix back")
    run(parser.parse_args().key)
