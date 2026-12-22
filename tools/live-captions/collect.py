"""Find the ARM32 APK from either a normal Gradle build or an injected single-ABI build."""
from pathlib import Path
import shutil
import zipfile
import json
import hashlib

required = {
    "lib/armeabi-v7a/libsherpa-onnx-jni.so",
    "lib/armeabi-v7a/libonnxruntime.so",
    "assets/live/index.html", "assets/live/bridge.js",
    "assets/live/translator-worker.js", "assets/live/bergamot-translator-worker.js",
    "assets/live/bergamot-translator-worker.wasm",
}
models = json.loads(Path(__file__).with_name("models.json").read_text())
required.update("assets/live/" + name for name in models)
candidates = []
for apk in Path("app/build").rglob("*.apk"):
    print("Checking", apk)
    with zipfile.ZipFile(apk) as package:
        missing = required.difference(package.namelist())
        if missing:
            print("Missing", sorted(missing))
            continue
        for name, (_, digest) in models.items():
            if hashlib.sha256(package.read("assets/live/" + name)).hexdigest() != digest:
                raise ValueError("Wrong language file " + name)
        candidates.append(apk)
if not candidates:
    raise SystemExit("No ARM32 APK with the expected offline engine and models")
source = min(candidates, key=lambda p: p.stat().st_size)
print("Selected", source)
shutil.copyfile(source, "ReSeq-AI-arm32.apk")
