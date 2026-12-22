// Only same-origin, packaged files are available to the isolated WebView.
async function openTranslator(to, worker, read) {
    if (!["nl", "de", "fr"].includes(to)) throw Error("Unsupported target");
    let sequence = 0;
    const pending = new Map();
    worker.onmessage = ({ data }) => {
        const callbacks = pending.get(data.id);
        if (!callbacks) return;
        pending.delete(data.id);
        if (data.error) callbacks.reject(Error(data.error.message));
        else callbacks.resolve(data.result);
    };
    worker.onerror = () => {
        for (const { reject } of pending.values()) reject(Error("Worker failed"));
        pending.clear();
    };
    function call(name, args, transfer = []) {
        return new Promise((resolve, reject) => {
            const id = ++sequence;
            pending.set(id, { resolve, reject });
            worker.postMessage({id, name, args}, transfer);
        });
    }
    const pair = { from: "en", to };
    await call("initialize", [{cacheSize: 0}]);
    const [model, shortlist, vocab] = await Promise.all([
        read("model.en" + to + ".intgemm.alphas.bin"),
        read("lex.50.50.en" + to + ".s2t.bin"),
        read("vocab.en" + to + ".spm"),
    ]);
    await call("loadTranslationModel", [pair, {model, shortlist, vocabs: [vocab]}],
        [model, shortlist, vocab]);
    return async text => {
        const results = await call("translate", [{
            models: [pair], texts: [{text, html: false, qualityScores: false}],
        }]);
        return results[0].target.text.trim();
    };
}

if (typeof window !== "undefined") {
    const read = async name => {
        const response = await fetch(name);
        if (!response.ok) throw Error("Missing offline model");
        return response.arrayBuffer();
    };
    const ready = openTranslator(location.search.slice(1), new Worker("translator-worker.js"), read);
    ready.then(() => NativeCaptions.complete(0, "ok"), () => NativeCaptions.complete(0, ""));
    window.caption = (id, text) => ready.then(translate => translate(text)).then(
        result => NativeCaptions.complete(id, result),
        () => NativeCaptions.complete(id, "")
    );
}
if (typeof module !== "undefined") module.exports = openTranslator;
