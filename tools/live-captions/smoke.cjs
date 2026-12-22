const {Worker} = require("node:worker_threads");
const {readFile} = require("node:fs/promises");
const path = require("node:path");
const assert = require("node:assert/strict");
const openTranslator = require("../../app/src/main/assets/live/bridge.js");
const dir = path.resolve(__dirname, "../../app/build/generated/live-assets/live");

async function smoke(lang, expected) {
    const worker = new Worker(path.join(dir, "translator-worker.js"));
    worker.on("message", data => worker.onmessage({data}));
    worker.on("error", err => {console.error(err);worker.onerror();});
    const timer = setTimeout(() => { throw Error("Worker timeout"); }, 30000);
    try {
        const translate = await openTranslator(lang, worker, async name => {
            const buf = await readFile(path.join(dir,name));
            return buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength);
        });
        const result = await translate("Where is the train station?");
        console.log(lang, result);
        assert.match(result, expected);
    } finally {
        clearTimeout(timer);
        await worker.terminate();
    }
}
(async () => {
    await smoke("nl", /station/i);
    await smoke("de", /bahnhof/i);
    await smoke("fr", /gare/i);
})().catch(err => {console.error(err);process.exitCode = 1;});
