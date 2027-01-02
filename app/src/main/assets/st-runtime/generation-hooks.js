// Chat Completion only. Interceptors and the pre-combine events belong before this boundary.
export function installGenerationHooks(bus, types, bridge, getRun, current, prepareMessageVariables) {
    const prompt = types.CHAT_COMPLETION_PROMPT_READY;
    const after = types.GENERATE_AFTER_DATA;
    const settings = types.CHAT_COMPLETION_SETTINGS_READY;
    const stages = [prompt, after, settings];
    const listening = () => stages.some(name => bus.events[name]?.length);
    function publish() {
        const run = getRun();
        if (run?.ready && run.hookKey && current(run)) {
            bridge('generationListeners', run.hookKey, listening());
        }
    }
    // Covers ST on/once/makeFirst/makeLast and the per-frame shim's disposal.
    for (const method of ['on', 'makeFirst', 'makeLast', 'removeListener']) {
        const original = bus[method];
        bus[method] = function (name, ...args) {
            const result = original.call(this, name, ...args);
            if (stages.includes(name)) publish();
            return result;
        };
    }

    // The bundled ST once wrapper drops the returned promise. Limit this fix to these events.
    const once = bus.once;
    bus.once = function (name, fn) {
        if (!stages.includes(name)) return once.call(this, name, fn);
        let consumed = false;
        this.on(name, function single(...args) {
            // Concurrent dispatches may already hold the same wrapper in their snapshots.
            if (consumed) return;
            consumed = true;
            this.removeListener(name, single);
            return fn.apply(this, args);
        });
    };

    // A settings listener can itself await sendOpenAIRequest. Exclude only re-entered
    // callbacks from that JS path. Independent native requests always get a full snapshot.
    const active = new Map();
    async function invoke(fn, args, valid) {
        const call = {};
        active.set(call, { fn, valid });
        // An extension can return a never-settling promise. Do not retain its iframe/closure.
        const expiry = setTimeout(() => active.delete(call), 5000);
        try {
            return await fn.apply(bus, args);
        } finally {
            clearTimeout(expiry);
            active.delete(call);
        }
    }
    bus.emitJsSettings = async data => {
        for (const fn of [...(bus.events[settings] || [])]) {
            if ([...active.values()].some(entry => entry.fn === fn && entry.valid())) continue;
            try { await invoke(fn, [data], () => true); } catch { /* ST continues after listener errors */ }
        }
    };

    async function execute(run, id) {
        const key = run.hookKey;
        let settled = false;
        const valid = () => !settled && run.ready && current(run) && bridge('generationHookActive', key, id) === true;
        const finish = value => {
            if (settled) return;
            settled = true;
            bridge('onGenerationHooksResult', key, id, value);
        };
        const abort = () => { if (valid()) finish('ABORTED'); };
        try {
            if (!valid()) return finish('STALE');
            if (!listening() && !prepareMessageVariables) return finish('NO_LISTENERS');
            const input = JSON.parse(bridge('readGenerationHook', key, id));
            if (!input || !valid()) return finish('STALE');
            // Spread keeps this request-local identity. Nested JSON requests never serialize it.
            const identity = Symbol();
            let messages = input.messages;
            for (const row of messages) {
                row[identity] = row._rikkaId;
                delete row._rikkaId;
            }
            const sampling = input.sampling;
            for (const name of stages) {
                if (name === after && prepareMessageVariables) {
                    if (!normalize(messages)) return finish('INVALID');
                    if (!await prepareMessageVariables(run, messages, valid) || !valid()) return finish('STALE');
                }
                const field = name === prompt ? 'chat' : name === after ? 'prompt' : 'messages';
                const data = name === prompt ? { chat: messages, dryRun: false }
                    : name === after ? { prompt: messages }
                        : { messages, model: input.model, stream: input.stream, type: input.type, ...sampling };
                Object.defineProperty(data, 'abort', { value: abort });
                Object.defineProperty(data, Symbol.for('rikka.nativeGeneration'), { value: true });
                for (const fn of [...(bus.events[name] || [])]) {
                    if (!valid()) return finish('STALE');
                    if (!normalize(data[field])) return finish('INVALID');
                    try {
                        if (name === settings) await invoke(fn, [data], valid);
                        else await fn.apply(bus, name === after ? [data, false] : [data]);
                    } catch {
                        return finish('LISTENER_ERROR');
                    }
                    if (!valid()) return finish('STALE');
                }
                messages = data[field];
                if (!normalize(messages)) return finish('INVALID');
                if (name === settings) {
                    for (const param of Object.keys(sampling)) {
                        const value = data[param];
                        if (value !== null && !Number.isFinite(value)) return finish('INVALID');
                        sampling[param] = value;
                    }
                }
            }
            const rows = messages.map(row => ({ ...row, _rikkaId: row[identity] }));
            // ST-Prompt-Template exposes EjsTemplate even when generation is disabled.
            // Its own switches must win. Never use a host pass to retry its output.
            const owner = typeof globalThis.EjsTemplate?.evalTemplate === 'function';
            finish(JSON.stringify({ messages: rows, sampling, extensionEjs: owner || undefined }));
        } catch {
            finish('INVALID');
        }
    }
    return {
        publish,
        start(id) {
            const run = getRun();
            if (!run?.hookKey || !run.ready || !current(run)) return false;
            void execute(run, id);
            return true;
        },
    };
}

// Keep the alias non-enumerable so {...row, content: newText} never copies stale mes.
function normalize(rows) {
    if (!Array.isArray(rows)) return false;
    for (const row of rows) {
        if (!row || typeof row !== 'object' || Array.isArray(row)) return false;
        if (row.content === undefined && typeof row.mes === 'string') row.content = row.mes;
        if (typeof row.content !== 'string' || typeof row.role !== 'string') return false;
        if (!Object.getOwnPropertyDescriptor(row, 'mes')?.get) {
            Object.defineProperty(row, 'mes', {
                configurable: true, enumerable: false,
                get() { return this.content; },
                set(value) { this.content = value; },
            });
        }
    }
    return true;
}
