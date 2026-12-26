// A read is a detached JSON value. Keep the source document and revision
// outside the script-visible object, including across await and A -> B -> A.
const sources = new WeakMap();
const own = (o, k) => Object.prototype.hasOwnProperty.call(o, k);
const clone = value => JSON.parse(JSON.stringify(value));
function object(value) {
    if (!value || typeof value !== 'object' || Array.isArray(value)) throw Error('Expected variable object');
    return value;
}

export function variablePort() {
    const port = window.__rikkaVariables;
    if (!port) throw Error('No active variable document');
    return port;
}

export function createVariablePort(bridge, key, current) {
    function request(type, edit) {
        if (!current()) throw Error('Expired variable document');
        const raw = bridge.variableRequest(key, type, edit ? JSON.stringify(edit) : '');
        if (!raw) throw Error('Variable request rejected (expired, conflict or capacity)');
        const snap = JSON.parse(raw);
        object(snap.values);
        if (typeof snap.version !== 'string') throw Error('Missing variable revision');
        return snap;
    }

    function read(type) {
        const snap = request(type);
        const copy = clone(snap.values);
        sources.set(copy, { port, type, snap, valid: window.__rikkaVariableGuard });
        return copy;
    }

    function add(type, name, value) {
        return request(type, { add: String(name), value }).values[name];
    }

    function commit(type, value, base, replace = false) {
        object(value);
        const source = sources.get(base);
        if (!source || source.port !== port || source.type !== type || (source.valid && !source.valid())) {
            throw Error('Expired variable source');
        }
        const { version, values } = source.snap;
        const edit = { version, replace, values: Object.create(null), delete: [] };
        const clean = object(clone(value));
        for (const k of Object.keys(clean)) {
            if (replace || JSON.stringify(clean[k]) !== JSON.stringify(values[k])) edit.values[k] = clean[k];
        }
        if (!replace) edit.delete = Object.keys(values).filter(k => !own(clean, k));
        const snap = request(type, edit);
        // A returned updater object can itself later be used for replace.
        // Keep the old revision if concurrent disjoint keys are missing.
        if (replace && !sources.has(value)) return snap;
        if (replace || JSON.stringify(clean) === JSON.stringify(snap.values)) {
            sources.set(value, { ...source, snap });
        } else sources.set(value, source);
        return snap;
    }

    function replace(type, value) {
        commit(type, value, sources.has(value) ? value : read(type), true);
    }

    function update(type, updater) {
        const base = read(type);
        const finish = result => {
            commit(type, result, base);
            return result;
        };
        const result = updater(base);
        return result && typeof result.then === 'function' ? result.then(finish) : finish(result);
    }

    // A clean read may advance while an extension still holds an earlier
    // reference. On mutation select the actual writer and its original revision.
    function mirror(type, parent, name, owner = current) {
        let latest, writer, saved;
        // Raw aliases from ordinary assignments bypass Proxy traps. Compare the
        // last externally assigned draft at read/save, even after a refresh or
        // an unrelated proxy-only save. No timer or registry of object graphs.
        function detectExternalEdit() {
            if (!current() || !owner()) throw Error('Expired variable reference');
            if (!saved || saved.invalid || saved === writer) return;
            const base = saved.source.snap.values;
            const keys = Object.keys(saved.raw);
            if (keys.length === Object.keys(base).length && keys.every(k =>
                own(base, k) && JSON.stringify(saved.raw[k]) === JSON.stringify(base[k]))) return;
            if (writer) throw Error('Concurrent variable drafts: save first');
            writer = saved;
        }
        function view(raw, source, external = false) {
            source = { ...source, valid: owner };
            const entry = { raw, source, external };
            const proxies = new WeakMap();
            function wrap(target, attached) {
                if (!target || typeof target !== 'object') return target;
                if (proxies.has(target)) return proxies.get(target);
                function touch() {
                    if (!current() || !owner() || entry.invalid || !attached()) throw Error('Expired variable reference');
                    if (writer && writer !== entry) throw Error('Concurrent variable drafts: save first');
                    writer = entry;
                }
                const proxy = new Proxy(target, {
                    get(obj, prop) {
                        const child = obj[prop];
                        return own(obj, prop) ? wrap(child, () => attached() && obj[prop] === child) : child;
                    },
                    set(obj, prop, value) {
                        touch();
                        if (value && typeof value === 'object') entry.external = true;
                        return Reflect.set(obj, prop, value);
                    },
                    deleteProperty(obj, prop) { touch(); return Reflect.deleteProperty(obj, prop); },
                    defineProperty(obj, prop, desc) { touch(); return Reflect.defineProperty(obj, prop, desc); },
                });
                proxies.set(target, proxy);
                return proxy;
            }
            entry.proxy = wrap(raw, () => true);
            sources.set(entry.proxy, source);
            return entry;
        }
        function refresh() {
            detectExternalEdit();
            if (writer) return writer.proxy;
            const next = read(type);
            const source = sources.get(next);
            if (!latest || source.snap.version !== latest.source.snap.version) latest = view(next, source);
            return latest.proxy;
        }
        Object.defineProperty(parent, name, {
            configurable: true, enumerable: true, get: refresh,
            set(value) {
                const previous = refresh();
                if (value === previous) return;
                const source = sources.get(value) || sources.get(previous);
                if (source.port !== port || source.type !== type || (source.valid && !source.valid())) {
                    throw Error('Expired variable source');
                }
                if (writer) writer.invalid = true;
                writer = view(object(value), source, true);
            },
        });
        return () => {
            detectExternalEdit();
            if (!writer) return;
            const entry = writer;
            try {
                const snap = commit(type, entry.proxy, entry.proxy);
                // Rebase only changed keys. Unchanged descendants keep identity.
                const raw = entry.raw;
                for (const key of Object.keys(raw)) if (!own(snap.values, key)) delete raw[key];
                for (const [key, value] of Object.entries(snap.values)) {
                    if (!own(raw, key) || JSON.stringify(raw[key]) !== JSON.stringify(value)) {
                        Object.defineProperty(raw, key, {
                            value: clone(value), writable: true, configurable: true, enumerable: true,
                        });
                    }
                }
                entry.source = { ...entry.source, snap };
                sources.set(entry.proxy, entry.source);
                latest = entry;
                if (entry.external) saved = entry;
            } catch (error) {
                entry.invalid = true;
                latest = undefined;
                throw error;
            } finally {
                writer = undefined;
            }
        };
    }
    function aggregate(script = '') {
        if (!current()) throw Error('Expired variable document');
        const raw = bridge.readAllVariables(key, script);
        if (!raw || !current()) throw Error('Variable snapshot rejected');
        // Parsed once, with no source entry, mirror or message write history.
        return object(JSON.parse(raw));
    }
    function scoped(scope, edit) {
        if (!current()) throw Error('Expired variable document');
        const raw = bridge.scopedVariableRequest(key, scope, edit === undefined ? '' : JSON.stringify(edit));
        if (!raw || !current()) throw Error('Scoped variable request rejected');
        return object(JSON.parse(raw));
    }
    const port = { key, read, replace, update, mirror, commit, add, aggregate, scoped };
    return port;
}
