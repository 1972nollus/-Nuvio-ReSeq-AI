"""Reproducibly stage the offline worker and the three Firefox tiny models."""
import base64
import hashlib
import io
import json
from pathlib import Path
import tarfile
import urllib.request
from concurrent.futures import ThreadPoolExecutor

HERE = Path(__file__).resolve().parent
DEST = HERE.parents[1] / "app/build/generated/live-assets/live"
REGISTRY = "https://registry.npmjs.org/@browsermt/bergamot-translator/-/bergamot-translator-0.4.9.tgz"
SHA512 = "bNuuCwM/JnsIYQCKXcYKFT4Qc5vLMoB8Nbvz8ReIgs7xzebK8Sa+R8iEK8mLvNBe/WaZ6zrPaUQilLsRT/ea8Q=="
CDN = "https://firefox-settings-attachments.cdn.mozilla.net/"


def fetch(url, limit):
    with urllib.request.urlopen(url, timeout=90) as response:
        return response.read(limit)


def worker():
    archive = fetch(REGISTRY, 5_000_000)
    if hashlib.sha512(archive).digest() != base64.b64decode(SHA512):
        raise ValueError("Unexpected Bergamot package")
    with tarfile.open(fileobj=io.BytesIO(archive), mode="r:gz") as tgz:
        for name in ("translator-worker.js", "bergamot-translator-worker.js", "bergamot-translator-worker.wasm"):
            data = tgz.extractfile("package/worker/" + name).read()
            (DEST / name).write_bytes(data)


def model(entry):
    name, (path, checksum) = entry
    file = DEST / name
    if file.exists() and hashlib.sha256(file.read_bytes()).hexdigest() == checksum:
        return
    data = fetch(CDN + path, 24_000_000)
    if hashlib.sha256(data).hexdigest() != checksum:
        raise ValueError("Unexpected model file " + name)
    file.write_bytes(data)


if __name__ == "__main__":
    DEST.mkdir(parents=True, exist_ok=True)
    worker()
    with ThreadPoolExecutor(3) as pool:
        list(pool.map(model, json.loads((HERE / "models.json").read_text()).items()))
