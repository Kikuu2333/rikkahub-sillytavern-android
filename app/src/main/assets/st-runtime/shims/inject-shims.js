// Host capabilities are scoped to one openTavernEvents epoch. Child realms capture
// their own capability rather than looking up whichever chat happens to be active.
let main;
function unavailable() { throw new Error('No active injection host'); }
export function injectPrompts(...args) { return (main?.injectPrompts ?? unavailable)(...args); }
export function uninjectPrompts(...args) { return (main?.uninjectPrompts ?? unavailable)(...args); }

export function installInjections(bus, bridge, getRun, current) {
    const event = 'GENERATION_AFTER_COMMANDS';
    const callbacks = new Map();
    // Mirror writes stay private until the host applies the entire batch.
    // A later immediate edit takes precedence over an in-flight reply.
    const pending = new Map();
    function mirror(key, write) {
        const lane = getRun()?.injectionWindow;
        if (lane) lane.mirrors.set(key, write);
        else {
            for (const changes of pending.values()) changes.delete(key);
            write();
        }
    }
    function settle(id, committed) {
        const changes = pending.get(id);
        pending.delete(id);
        if (changes && committed) for (const write of changes.values()) write();
    }
    // One JS realm, even when activeRun changes. An outstanding listener may
    // still resolve a bare global through the new window. Fail closed until it settles.
    let windowOwner = null;
    // A timeout ends the host wait, not the JS function. Bare window calls have
    // no async caller identity, even after abort/rebind. Keep only pending tokens
    // until actual settlement or realm destruction, never a run or a frame.
    const unsettled = new Set();
    let warned = false;
    const release = tokens => tokens.forEach(token => callbacks.delete(token));
    const valid = run => !!run?.hookKey && current(run);
    function publish() {
        const run = getRun();
        if (valid(run) && run.ready) bridge('injectionListeners', run.hookKey, !!bus.events[event]?.length);
    }
    for (const method of ['on', 'makeFirst', 'makeLast', 'removeListener']) {
        const original = bus[method];
        bus[method] = function (name, ...args) {
            const result = original.call(this, name, ...args);
            if (name === event) publish();
            return result;
        };
    }
    const once = bus.once;
    bus.once = function (name, fn) {
        if (name !== event) return once.call(this, name, fn);
        this.on(name, function single(...args) {
            this.removeListener(name, single);
            return fn.apply(this, args);
        });
    };

    function bind(run, w, connected) {
        const key = run.hookKey;
        const frame = bridge('openInjectionFrame', key);
        let live = !!frame;
        const alive = () => live && valid(run) && connected();
        function dispose() {
            if (!live) return;
            live = false;
            for (const [token, entry] of callbacks) if (entry.frame === frame) callbacks.delete(token);
            bridge('detachInjectionFrame', key, frame);
            run.controller.signal.removeEventListener('abort', dispose);
            w.removeEventListener('pagehide', dispose);
        }
        run.controller.signal.addEventListener('abort', dispose, { once: true });
        w.addEventListener('pagehide', dispose, { once: true });
        w.__rikkaDisposeInjections = dispose;
        function edit(rows) {
            if (unsettled.size) throw new Error('Injection edit denied: unresolved filter');
            if (!alive() || (windowOwner && windowOwner !== run)) return unavailable();
            const lane = run.injectionWindow;
            if (lane) {
                if (!lane.active()) return unavailable();
                lane.edits.push(...rows);
            } else if (!bridge('editInjections', key, JSON.stringify(rows))) return unavailable();
        }
        function injectPrompts(prompts, options = {}) {
            const list = (Array.isArray(prompts) ? prompts : [prompts]).map(raw => {
                const id = String(raw.id ?? crypto.randomUUID());
                const depth = raw.depth ?? 0;
                const position = raw.position ?? 'in_chat';
                const role = raw.role ?? 'system';
                if (!id.trim() || !Number.isInteger(depth) || depth < 0 || depth > 10000 ||
                    !['none', 'in_chat', 'before', 'after'].includes(position) ||
                    !['user', 'assistant', 'system'].includes(role) ||
                    (raw.filter != null && typeof raw.filter !== 'function')) {
                    throw new TypeError('Invalid injection');
                }
                const token = crypto.getRandomValues(new Uint32Array(4)).join('-');
                return { frame, id, token, position, depth, role, content: String(raw.content ?? ''),
                    shouldScan: !!raw.should_scan, once: !!options.once, hasFilter: !!raw.filter };
            });
            edit(list);
            const input = Array.isArray(prompts) ? prompts : [prompts];
            list.forEach(({id, token, hasFilter}, i) => {
                if (hasFilter) callbacks.set(token, { frame, id, alive, fn: input[i].filter });
            });
            return { uninject() {
                if (alive()) edit(list.map(({id, token}) => ({ frame, id, token })));
            } };
        }
        function uninjectPrompts(ids) {
            edit((Array.isArray(ids) ? ids : [ids]).map(id => ({ frame, id: String(id), token: '' })));
        }
        const api = { injectPrompts, uninjectPrompts };
        if (w === window) main = api;
        return api;
    }

    async function evaluate(item) {
        const entry = callbacks.get(item.token);
        if (!entry?.alive() || entry.id !== item.id || entry.frame !== item.frame) return false;
        if (unsettled.has(item.token)) return false;
        unsettled.add(item.token);
        try {
            const fn = entry.fn;
            return (await fn()) === true && entry.alive();
        } catch (_) { return false; }
        finally {
            unsettled.delete(item.token);
            if (!unsettled.size) warned = false;
        }
    }

    function start(id) {
        const run = getRun();
        if (!valid(run) || !run.ready || windowOwner) return false;
        const key = run.hookKey;
        const read = () => valid(run) && bridge('readInjection', key, id);
        const payload = read();
        if (!payload) return false;
        const request = JSON.parse(payload);
        // Do not let an orphaned filter enter a new registration lane. No
        // listener edits this turn, but the native operation can still proceed.
        if (!request.filters && unsettled.size) {
            if (!warned) console.warn('Dynamic registration skipped: unresolved filter');
            warned = true;
            bridge('completeInjection', key, id, '[]');
            return true;
        }
        const lane = { edits: [], mirrors: new Map(), active: () => !request.filters && !!read() };
        windowOwner = run;
        run.injectionWindow = lane;
        void (async () => {
            let reply = '';
            try {
                if (request.filters) {
                    const passed = [];
                    let collecting = true;
                    let timer;
                    await Promise.race([
                        Promise.all(request.filters.map(async item => {
                            if (await evaluate(item) && collecting) passed.push(item);
                        })),
                        new Promise(resolve => { timer = setTimeout(resolve, 1000); }),
                    ]);
                    collecting = false;
                    clearTimeout(timer);
                    reply = JSON.stringify(passed);
                } else {
                    for (const fn of [...(bus.events[event] || [])]) {
                        if (!lane.active()) return;
                        await fn.call(bus, request.type, {}, false);
                    }
                    reply = JSON.stringify(lane.edits);
                }
            } catch (_) {
                // A failed listener cannot commit a partial registration batch.
            } finally {
                windowOwner = null;
                run.injectionWindow = null;
                const open = read();
                if (open && reply && lane.mirrors.size) {
                    if (pending.size >= 16) pending.delete(pending.keys().next().value);
                    pending.set(id, lane.mirrors);
                }
                const accepted = open && bridge('completeInjection', key, id, reply);
                if (!accepted) pending.delete(id);
                if (!accepted || !reply) release(lane.edits.filter(row => row.hasFilter).map(row => row.token));
            }
        })();
        return true;
    }
    return { publish, bind, start, release, mirror, settle, reset: () => pending.clear() };
}
