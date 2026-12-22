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

    // ST extensions edit a mutable object directly, then call save*Debounced.
    // Pin the original revision while dirty. Refresh clean views on every
    // access. Never submit a detached view as an unconditional replacement.
    function mirror(type, parent, name) {
        let base, draft;
        const changed = () => base && JSON.stringify(draft) !== JSON.stringify(sources.get(base).snap.values);
        function refresh() {
            if (!changed()) {
                const next = read(type);
                if (!base || sources.get(next).snap.version !== sources.get(base).snap.version) base = draft = next;
            }
            return draft;
        }
        Object.defineProperty(parent, name, {
            configurable: true, enumerable: true, get: refresh,
            set(value) {
                if (!base) refresh();
                const source = sources.get(value);
                if (source && (source.port !== port || source.type !== type)) throw Error('Expired variable source');
                if (source) base = value;
                draft = object(value);
            },
        });
        return () => {
            if (!changed()) return;
            try {
                commit(type, draft, base);
                base = draft;
                if (changed()) base = draft = undefined;
            } catch (error) {
                base = draft = undefined;
                throw error;
            }
        };
    }
    const port = { key, read, replace, update, mirror, commit, add };
    return port;
}
