import { deepClone } from './clone-util.js';

const object = value => value !== null && typeof value === 'object' && !Array.isArray(value);
const origins = new WeakMap();

function projection(row, includeSwipes) {
    const { raw, index } = row;
    const swipes = raw.swipes.slice();
    const selected = raw.swipe_id;
    const values = swipes.map((_, i) => deepClone(raw.variables[i] ?? {}));
    const result = {
        message_id: index, name: raw.name,
        role: raw.is_user ? 'user' : raw.is_system ? 'system' : 'assistant',
        is_hidden: !!raw.is_system, swipe_id: selected, swipes, swipes_data: values,
        extra: deepClone(raw.extra || {}),
    };
    if (includeSwipes) {
        result.swipes_info = swipes.map((_, i) => deepClone(raw.swipe_info?.[i] ?? {}));
    } else {
        result.message = swipes[selected];
        result.data = deepClone(values[selected]);
        origins.set(result.data, row);
    }
    origins.set(result, row);
    origins.set(values, row);
    return result;
}

function patch(row, message) {
    const { raw } = row;
    const ids = raw.swipe_ids;
    const changes = [];
    let newVariables;
    function replace(i, value, snapshot = false) {
        if (value === undefined) return; // sparse update
        if (value === null) value = {};
        if (!object(value)) throw TypeError('Expected message variable object');
        if (!ids[i]) {
            if (!Array.isArray(message.swipes) || i >= message.swipes.length) throw RangeError('Unknown swipe');
            (newVariables ??= {})[i] = value;
            return;
        }
        // A returned array is a snapshot. Do not echo unchanged entries over newer writes.
        if (snapshot && JSON.stringify(value) === JSON.stringify(raw.variables[i])) return;
        changes.push({ id: ids[i], revision: raw.revisions[i], value });
    }
    const edits = {};
    // JSR's normal-message branch takes precedence over the swiped branch.
    if (message.data !== undefined || message.message !== undefined || message.mes !== undefined) {
        replace(raw.swipe_id, message.data);
        const text = message.message ?? message.mes;
        if (text !== undefined && text !== raw.mes) edits.mes = String(text);
    } else {
        const values = message.swipes_data;
        if (values !== undefined) {
            if (!Array.isArray(values)) throw TypeError('Expected swipes_data array');
            if (!values.length) ids.forEach((_, i) => replace(i, {}));
            else values.forEach((value, i) => replace(i, value, origins.get(values) === row));
        }
        if (message.swipes !== undefined && JSON.stringify(message.swipes) !== JSON.stringify(raw.swipes)) {
            if (!Array.isArray(message.swipes) || !message.swipes.length) throw TypeError('Invalid swipes');
            edits.swipes = message.swipes.map(String);
        }
        if (message.swipe_id !== undefined && message.swipe_id !== raw.swipe_id) {
            if (!Number.isInteger(message.swipe_id)) throw TypeError('Invalid swipe_id');
            edits.swipe_id = message.swipe_id;
        }
    }
    const hidden = message.is_hidden ?? message.is_system;
    if (typeof hidden === 'boolean' && hidden !== raw.is_system) edits.is_system = hidden;
    if (typeof message.name === 'string' && message.name.trim() && message.name !== raw.name) edits.name = message.name;
    return { message_id: raw.message_id, node: raw.id, selected: raw.swipe_id, ids, changes, edits, newVariables };
}

// Per owner, not per active chat. A new iframe never inherits an old read stamp.
export function createMessageApi(bridge, valid = () => true, self = () => null, onWrite = () => {}) {
    const seen = new Map();
    const ambiguous = new Set();
    const replaced = new Set();
    function remember(key, row) {
        const prior = seen.get(key);
        if (prior && !sameSnapshot(prior, row)) {
            ambiguous.add(key);
            if (prior.raw.id !== row.raw.id || prior.token !== row.token || prior.chat !== row.chat) {
                replaced.add(key);
            }
        }
        seen.set(key, row);
    }
    function sameSnapshot(a, b) {
        return a.owner === b.owner && a.chat === b.chat && a.token === b.token &&
            a.raw.id === b.raw.id && a.raw.swipe_id === b.raw.swipe_id &&
            JSON.stringify(a.raw.swipe_ids) === JSON.stringify(b.raw.swipe_ids) &&
            JSON.stringify(a.raw.revisions) === JSON.stringify(b.raw.revisions);
    }
    function previousTarget(key) {
        if (ambiguous.has(key)) throw Error('Ambiguous message snapshot, use the returned message object');
        return seen.get(key);
    }
    function check() {
        if (!valid()) throw Error('Expired message context');
    }
    function snapshot(query) {
        check();
        const reply = JSON.parse(bridge.readMessageRows(JSON.stringify(query)) || 'null');
        check();
        if (!reply) throw Error('Unbound message context');
        return reply;
    }
    function read(query) {
        const { token, snapshot: { chat, rows, offset } } = snapshot(query);
        return rows.map(raw => {
            const index = raw.message_id - offset;
            const row = { raw, index, token, chat, owner: seen, query };
            remember(index, row);
            if (Number.isInteger(query.range) && query.range < 0) remember(query.range, row);
            return row;
        });
    }
    let lastAddress;
    function getLastMessageId() {
        const { token, snapshot: { count, chat, last } } = snapshot({ count: true });
        lastAddress = { token, chat, id: last, index: count - 1 };
        return count - 1;
    }
    function structuralRows(range) {
        const query = { range, identities: true };
        const { token, snapshot: { chat, rows, offset } } = snapshot(query);
        return rows.map(raw => {
            const index = raw.message_id - offset;
            if (replaced.has(index)) throw Error('Stale message structure');
            const prior = seen.get(index);
            if (prior && (prior.chat !== chat || prior.token !== token || prior.raw.id !== raw.id ||
                prior.raw.swipe_id !== raw.swipe_id ||
                JSON.stringify(prior.raw.swipe_ids) !== JSON.stringify(raw.swipe_ids))) {
                throw Error('Stale message structure');
            }
            if (lastAddress?.index === index &&
                (lastAddress.id !== raw.id || lastAddress.chat !== chat || lastAddress.token !== token)) {
                throw Error('Stale last message');
            }
            return { raw, index, token, chat, owner: seen, query };
        });
    }
    function commit(entries, rotate, remove = false) {
        if (!entries.length) return;
        const [{ row: { token, chat } }] = entries;
        const patches = entries.map(({ row, message }) => {
            if (row.owner !== seen || row.token !== token || row.chat !== chat) throw Error('Mixed message contexts');
            const result = patch(row, message);
            if (Number(message.message_id) < 0) result.relative = Number(message.message_id);
            return result;
        });
        const request = JSON.stringify({ token, chat, patches, rotate, delete: remove || undefined, owner: self() || undefined });
        check();
        if (!bridge.commitMessageRows(request)) throw Error('Stale or invalid message update');
        if (remove || rotate) {
            // A detached initializer may still hold values for the previous occupants.
            const first = entries[0].row.index;
            const last = entries[entries.length - 1].row.index;
            for (const [key, prior] of seen) {
                if (prior.index >= first && (remove || prior.index <= last)) {
                    ambiguous.add(key);
                    seen.delete(key);
                }
            }
        }
        for (const { row } of entries) {
            for (const key of [row.index, row.query.range, row.query.self, 'latest', -1]) {
                if (seen.get(key) === row) seen.delete(key);
            }
        }
        if (rotate || remove) lastAddress = undefined;
        onWrite(patches, rotate || remove);
    }
    function target(option, usePrevious = false) {
        const id = option?.message_id;
        const key = (id == null || id === 'latest') ? self() : id;
        const query = key == null ? { latest: true } :
            typeof key === 'string' && !/^-?\d+$/.test(key) ? { self: key } : { range: Number(key) };
        if ('range' in query && !Number.isInteger(query.range)) throw RangeError('Invalid message');
        if (usePrevious) {
            const previous = previousTarget(query.range ?? query.self ?? 'latest');
            if (previous) return previous;
        }
        const [row] = read(query);
        if (!row) throw RangeError('Unknown message');
        if (query.self || query.latest) remember(query.self ?? 'latest', row);
        return row;
    }
    function variables(row) {
        const value = deepClone(row.raw.variables[row.raw.swipe_id] ?? {});
        origins.set(value, row);
        return value;
    }
    return {
        getChatMessages(range = 'all', options = {}) {
            const opts = options || {};
            return read({ range: range ?? 'all' }).map(row => projection(row, opts.include_swipes))
                .filter(m => (!opts.role || opts.role === 'all' || opts.role === m.role) &&
                    !(opts.hide_state === 'hidden' && !m.is_hidden) && !(opts.hide_state === 'unhidden' && m.is_hidden));
        },
        async setChatMessages(messages, options = {}) {
            if (!Array.isArray(messages)) return;
            const merged = new Map();
            for (const m of messages) {
                if (!object(m)) continue;
                const key = m.message_id ?? m.id;
                const id = typeof key === 'string' && /^-?\d+$/.test(key) ? Number(key) : key;
                if (!Number.isInteger(id)) continue;
                const source = origins.get(m) || origins.get(m.data) || origins.get(m.swipes_data);
                // A value can be copied. Only an origin addressing the requested slot
                // can supply its optimistic stamp, including relative addresses.
                const same = source && (source.index === id || source.query.range === id);
                if (!source && m.swipes_data !== undefined && replaced.has(id)) {
                    throw Error('Ambiguous swipe array after message replacement');
                }
                const row = same ? source : previousTarget(id) || read({ range: id })[0];
                if (!row || (id >= 0 && row.index !== id)) throw RangeError('Unknown message');
                const previous = merged.get(row.index);
                if (previous && !sameSnapshot(previous.row, row)) {
                    // Both stamped reads were explicitly supplied and rejected together.
                    seen.delete(row.index);
                    ambiguous.delete(row.index);
                    throw Error('Mixed message snapshots');
                }
                merged.set(row.index, { row, message: { ...previous?.message, ...m } });
            }
            const entries = Array.from(merged.values());
            commit(entries);
            if (options?.refresh === 'none') return;
            const bus = window.SillyTavern?.getContext?.()?.eventSource;
            for (const { row, message } of entries) {
                bus?.emit?.('message_updated', row.index);
                if (message.swipe_id !== undefined && message.swipe_id !== row.raw.swipe_id) {
                    bus?.emit?.('message_swiped', row.index);
                }
            }
        },
        async createChatMessages(items, options = {}) {
            if (!Array.isArray(items) || !items.length) return;
            const at = options?.insert_at ?? options?.insert_before ?? 'end';
            const { token, snapshot: { chat, rows } } = snapshot({ range: at === 'end' ? [] : at });
            if (at !== 'end' && rows.length !== 1) throw RangeError('Invalid insert position');
            const inserts = items.map(m => ({
                role: m?.role ?? (m?.is_user ? 'user' : 'assistant'), name: m?.name,
                message: String(typeof m === 'string' ? m : m?.message ?? m?.mes ?? ''),
                data: object(m?.data) ? m.data : undefined,
            }));
            const request = JSON.stringify({ chat, token, inserts, before: rows[0]?.id, owner: self() || undefined });
            check();
            if (!bridge.commitMessageRows(request)) throw Error('Rejected message insertion');
            for (const [key, prior] of seen) {
                if (key === 'latest' || key < 0 || (at !== 'end' && prior.raw.message_id >= rows[0].message_id)) {
                    ambiguous.add(key);
                }
            }
            lastAddress = undefined;
            onWrite([], true);
        },
        getLastMessageId,
        async deleteChatMessages(ids) {
            if (ids == null || ids === '' || (Array.isArray(ids) && !ids.length)) return;
            const values = Array.isArray(ids) ? ids : [ids];
            if (!values.every(value => typeof value === 'number' ? Number.isInteger(value) :
                typeof value === 'string' && /^-?\d+(?:\s*-\s*-?\d+)?$/.test(value.trim()))) {
                throw RangeError('Invalid deletion range');
            }
            const rows = structuralRows(ids);
            if (lastAddress && values.some(value => Number(value) === -1) &&
                !rows.some(row => row.raw.id === lastAddress.id && row.token === lastAddress.token &&
                    row.chat === lastAddress.chat)) throw Error('Stale last message');
            for (const key of values.map(Number).filter(i => i < 0)) {
                const prior = seen.get(key);
                if (prior && !rows.some(row => row.token === prior.token && row.chat === prior.chat &&
                    row.raw.id === prior.raw.id)) throw Error('Stale relative message');
            }
            if (!rows.length) throw RangeError('Unknown message');
            commit(rows.map(row => ({ row, message: {} })), undefined, true);
        },
        rotate(begin, middle, end) {
            const length = getLastMessageId() + 1;
            const [b, m, e] = [begin, middle, end].map(Number).map(i => i < 0 ? length + i : i);
            if (![b, m, e].every(Number.isInteger) || b < 0 || b >= m || m >= e || e > length) {
                throw RangeError('Invalid rotation');
            }
            const rows = structuralRows(b + '-' + (e - 1));
            if (rows.length !== e - b) throw RangeError('Invalid rotation');
            commit(rows.map(row => ({ row, message: {} })), m - b);
        },
        getMvuData(option) {
            const row = target(option);
            if (row.raw.variables_present?.[row.raw.swipe_id] === false) {
                const preview = deepClone(bridge.messageDefaults?.() ?? {});
                origins.set(preview, row);
                return preview;
            }
            return variables(row);
        },
        getVariables(option) { return variables(target(option)); },
        replaceVariables(data, option) {
            const origin = origins.get(data);
            const id = option?.message_id;
            const same = origin && (id === origin.index || (id != null && id === origin.query.range) ||
                ((id == null || id === 'latest') && (origin.query.latest || origin.query.self)));
            const row = same ? origin : target(option, true);
            commit([{ row, message: { data, message_id: option?.message_id } }]);
        },
        updateVariablesWith(updater, option) {
            const row = target(option);
            const finish = data => {
                commit([{ row, message: { data, message_id: option?.message_id } }]);
                return data;
            };
            const value = updater(variables(row));
            return value?.then ? value.then(finish) : finish(value);
        },
    };
}

let shared;
export function messages() {
    return window.__rikkaMessages || (shared ??= createMessageApi(window.RikkaBridge));
}
