import { deepClone } from './clone-util.js';

const object = value => value !== null && typeof value === 'object' && !Array.isArray(value);
const origins = new WeakMap();
const hasOwn = (value, key) => Object.prototype.hasOwnProperty.call(value, key);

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
    // Preserve the read receipt across the parent/iframe boundary, but never
    // serialize it into ST messages, prompt copies or provider requests.
    Object.defineProperty(result, Symbol.for('rikka.mvuRow'), { value: {
        chat: row.chat, token: row.token, floor: raw.message_id, node: raw.id,
        selected: raw.swipe_id, ids: raw.swipe_ids,
    } });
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
export function createMessageApi(bridge, valid = () => true, self = () => null, onWrite = () => {}, eventTarget = () => null, arrayHistory) {
    const seen = new Map();
    const ambiguous = new Set();
    const structureConflicts = new Set();
    // Count-only reads also hand out absolute addresses. Retain the node
    // until a full observation takes over, even if the tail moves meanwhile.
    const counted = new Map();
    function observeAddress(index, chat, token, id) {
        const prior = counted.get(index) ?? seen.get(index);
        if (prior && (prior.chat !== chat || prior.token !== token || (prior.raw?.id ?? prior.id) !== id)) {
            structureConflicts.add(index);
        }
    }
    const replaced = new Set();
    // A successful stamped write rebinds structural operations. It cannot vouch
    // for detached Promise.all results still in flight. Keep those fences separate.
    const arrayGuards = arrayHistory?.guards ?? new Map();
    const scope = Symbol();
    function blockDetachedArrays(key) {
        ambiguous.add(key);
        structureConflicts.add(key);
        arrayGuards.set(key, null);
    }
    function identity(row) {
        return JSON.stringify([row.chat, row.token, row.raw.id, row.raw.swipe_id, row.raw.swipe_ids]);
    }
    function remember(key, row) {
        if (key === row.index && counted.has(key)) {
            observeAddress(key, row.chat, row.token, row.raw.id);
            counted.delete(key);
        }
        if (arrayHistory) {
            // Only share negative evidence, never a row or its write stamp.
            // A transition may be the first observation of a replacement.
            const last = arrayHistory.reads.get(key);
            const stamp = JSON.stringify([identity(row), row.raw.revisions]);
            if (last && last.scope !== scope && last.stamp !== stamp) arrayGuards.set(key, null);
            arrayHistory.reads.set(key, { scope, stamp });
        }
        const prior = seen.get(key);
        if (prior && !sameSnapshot(prior, row)) {
            if (identity(prior) !== identity(row)) {
                blockDetachedArrays(key);
                if (prior.raw.id !== row.raw.id || prior.token !== row.token || prior.chat !== row.chat) {
                    replaced.add(key);
                }
            } else {
                // Acknowledgement retires the write target, not the evidence
                // needed to recognize clones detached before that write.
                if (!prior.acknowledged) ambiguous.add(key);
                // Repeated local initialization can write identical values.
                // Still require the rebuilt array to retain all current fields.
                const canExtend = row.raw.revisions.every((revision, i) => {
                    if (revision === prior.raw.revisions[i]) return true;
                    const before = prior.raw.variables[i] ?? {};
                    const after = row.raw.variables[i] ?? {};
                    if (Object.keys(before).some(k => !hasOwn(after, k))) return false;
                    return prior.acknowledged ||
                        Object.keys(after).some(k => JSON.stringify(before[k]) !== JSON.stringify(after[k]));
                });
                if (arrayGuards.get(key) !== null) arrayGuards.set(key, canExtend ? identity(row) : null);
            }
        }
        seen.set(key, row);
    }
    // MVU clones each object, merges defaults and builds a new array. On
    // revision divergence only allow extensions retaining all current fields
    // of every branch. Destructive replacements need a stamped read.
    function reconstructedTarget(key, values) {
        // Refresh a consumed address BEFORE deciding whether the array is safe.
        // A relative address also has to respect its absolute floor's guard.
        const previous = seen.get(key);
        const row = !previous || previous.acknowledged ? read({ range: key })[0] : previous;
        if (!row) throw RangeError('Unknown message');
        if (arrayGuards.has(key)) validateArray(key, row, values);
        if (key !== row.index && arrayGuards.has(row.index)) validateArray(row.index, row, values);
        return row;
    }
    function validateArray(key, row, values) {
        const guard = arrayGuards.get(key);
        if (!guard || guard !== identity(row) ||
            !Array.isArray(values) || values.length !== row.raw.swipe_ids.length) {
            throw Error('Ambiguous swipe array, use a freshly returned message');
        }
        for (const i of row.raw.swipe_ids.keys()) {
            const current = Object.entries(row.raw.variables[i] ?? {});
            if (!object(values[i]) || !current.every(([k, v]) =>
                hasOwn(values[i], k) && JSON.stringify(values[i][k]) === JSON.stringify(v))) {
                throw Error('Ambiguous swipe replacement, use a freshly returned message');
            }
        }
    }
    function sameSnapshot(a, b) {
        return a.owner === b.owner && a.chat === b.chat && a.token === b.token &&
            a.raw.id === b.raw.id && a.raw.swipe_id === b.raw.swipe_id &&
            JSON.stringify(a.raw.swipe_ids) === JSON.stringify(b.raw.swipe_ids) &&
            JSON.stringify(a.raw.revisions) === JSON.stringify(b.raw.revisions);
    }
    function previousTarget(key) {
        if (ambiguous.has(key)) throw Error('Ambiguous message snapshot, use the returned message object');
        const prior = seen.get(key);
        return prior?.acknowledged ? undefined : prior;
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
        if (lastAddress && lastAddress.index >= count) structureConflicts.add(lastAddress.index);
        lastAddress = { token, chat, id: last, index: count - 1 };
        if (count > 0) {
            observeAddress(count - 1, chat, token, last);
            counted.set(count - 1, lastAddress);
        }
        return count - 1;
    }
    function checkStructure(key) {
        if (structureConflicts.has(key) || replaced.has(key)) throw Error('Stale message structure');
    }
    // A selection consumes the current structural stamp only. read records
    // transitions before we check both aliases, including after a local write.
    function selectionTarget(id) {
        const [row] = read({ range: id });
        if (!row) throw RangeError('Unknown message');
        checkStructure(row.index);
        if (id !== row.index) checkStructure(id);
        if (lastAddress?.index === row.index &&
            (lastAddress.id !== row.raw.id || lastAddress.chat !== row.chat || lastAddress.token !== row.token)) {
            throw Error('Stale last message');
        }
        return row;
    }
    function structuralRows(range, deletionEndpoints) {
        // Identity snapshots omit count. Native unions and sorts ranges, so a
        // tail probe gives the visible length in the very same projection.
        const probe = deletionEndpoints && !deletionEndpoints.has(-1);
        const query = { range: probe ? [].concat(range, -1) : range, identities: true };
        const { token, snapshot: { chat, rows, offset } } = snapshot(query);
        let count;
        if (deletionEndpoints && rows.length) {
            count = rows[rows.length - 1].message_id - offset + 1;
            // A positive endpoint can already name the tail. Only discard a probe
            // outside the requested batch, before checking absolute conflicts.
            if (probe && !deletionEndpoints.has(count - 1)) rows.pop();
        }
        const checked = rows.map(raw => {
            const index = raw.message_id - offset;
            // An identity-only lookup must not consume a count stamp or rebind
            // a slot. Compare its occupant before trusting the current projection.
            if (counted.has(index)) observeAddress(index, chat, token, raw.id);
            const row = { raw, index, token, chat, owner: seen, query };
            const prior = seen.get(index);
            checkStructure(index);
            if (prior && identity(prior) !== identity(row)) {
                throw Error('Stale message structure');
            }
            if (lastAddress?.index === index &&
                (lastAddress.id !== raw.id || lastAddress.chat !== chat || lastAddress.token !== token)) {
                throw Error('Stale last message');
            }
            return row;
        });
        return { rows: checked, count };
    }
    function commit(entries, rotate, remove = false, silent = false, refreshVariables = false) {
        if (!entries.length) return;
        const [{ row: { token, chat } }] = entries;
        const patches = entries.map(({ row, message }) => {
            if (row.owner !== seen || row.token !== token || row.chat !== chat) throw Error('Mixed message contexts');
            const result = patch(row, message);
            if (Number(message.message_id) < 0) result.relative = Number(message.message_id);
            return result;
        });
        // MVU re-reads the floor after asynchronous parsing. A fresh read alone
        // cannot authorize transferring an earlier listener to a replacement.
        const target = eventTarget();
        const pinned = target && patches.find(p => p.message_id === target.index);
        if (pinned) {
            const raw = entries[patches.indexOf(pinned)].row.raw;
            // Structural reads carry only identities. Native validates the
            // text and revision atomically even for those requests.
            const mismatches = [];
            if (raw.id !== target.node) mismatches.push('node');
            if (raw.swipe_ids[raw.swipe_id] !== target.branch) mismatches.push('branch');
            if (raw.revisions && raw.mes !== target.text) {
                mismatches.push(`text(length=${target.text.length}->${raw.mes.length})`);
            }
            if (raw.revisions && raw.revisions[raw.swipe_id] !== target.revision) {
                mismatches.push(`revision(${target.revision}->${raw.revisions[raw.swipe_id]})`);
            }
            if (mismatches.length) throw Error('Expired event target: ' + mismatches.join(', '));
            pinned.expected = { mes: target.text, revision: target.revision };
            if (pinned.edits.mes !== undefined && target.editSuffix !== undefined) {
                pinned.expected.editSuffix = target.editSuffix;
            }
        }
        const request = JSON.stringify({
            token, chat, patches, silent: silent || undefined, refreshVariables: refreshVariables || undefined,
            rotate, delete: remove || undefined, owner: self() || undefined,
        });
        check();
        if (!bridge.commitMessageRows(request)) throw Error('Stale or invalid message update');
        if (pinned) {
            // Advance only from this accepted edit and the native projection
            // checked under the session lock. Never adopt a later snapshot.
            if (pinned.edits.mes !== undefined) target.text = pinned.edits.mes + (pinned.expected.editSuffix ?? '');
            if (pinned.changes.some(change => change.id === target.branch)) {
                target.revision = String(Number(target.revision) + 1);
            }
        }
        if (remove || rotate) {
            // A detached initializer may still hold values for the previous occupants.
            for (const { row } of entries) structureConflicts.add(row.index);
            const first = entries[0].row.index;
            const last = entries[entries.length - 1].row.index;
            for (const [key, prior] of seen) {
                if (prior.index >= first && (remove || prior.index <= last)) {
                    blockDetachedArrays(key);
                    seen.delete(key);
                }
            }
        }
        if (rotate || remove) lastAddress = undefined;
        else entries.forEach(({ row }, i) => {
            const { edits } = patches[i];
            // Only a validated write to the most recently observed target can
            // retire its address conflict. Never rebind from a rejected batch.
            for (const key of [row.index, row.query.range, row.query.self, 'latest', -1]) {
                const latest = seen.get(key);
                if (!latest || !sameSnapshot(latest, row)) continue;
                if (lastAddress?.index === row.index) lastAddress = undefined;
                // Preserve the immutable read baseline through the next lookup.
                // Only the structural selection is rebound immediately.
                const { id, message_id, swipe_ids, swipe_id, variables, revisions } = row.raw;
                if (edits.swipe_id !== undefined || (edits.swipes && edits.swipes.length !== swipe_ids.length)) {
                    arrayGuards.set(key, null);
                }
                seen.set(key, {
                    ...row, acknowledged: true,
                    raw: { id, message_id, swipe_ids, swipe_id: edits.swipe_id ?? swipe_id, variables, revisions },
                });
                // A selection cannot acknowledge an ambiguous variable snapshot.
                if (!entries[i].selectionOnly) {
                    ambiguous.delete(key);
                    counted.delete(key);
                    structureConflicts.delete(key);
                    replaced.delete(key);
                }
            }
        });
        onWrite(patches, rotate || remove);
        return patches;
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
        // A post-commit lookup can itself discover a replacement.
        return usePrevious ? previousTarget(query.range ?? query.self ?? 'latest') : row;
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
            // Classify the same fields we will commit. A duplicate floor or
            // relative alias in a mixed batch must not inherit relaxed checks.
            const inputs = messages.filter(object).map(input => ({ input, fields: { ...input } }));
            const selectionOnly = inputs.every(({ input, fields }) =>
                !origins.has(input) && Number.isInteger(fields.swipe_id) &&
                Object.keys(fields).every(k => k === 'message_id' || k === 'id' || k === 'swipe_id'));
            for (const { input, fields: m } of inputs) {
                const key = m.message_id ?? m.id;
                const id = typeof key === 'string' && /^-?\d+$/.test(key) ? Number(key) : key;
                if (!Number.isInteger(id)) continue;
                const source = origins.get(input) || origins.get(m.data) || origins.get(m.swipes_data);
                // A value can be copied. Only an origin addressing the requested slot
                // can supply its optimistic stamp, including relative addresses.
                const same = source && (source.index === id || source.query.range === id);
                // Explicit sparse patches address individual branches. A rebuilt
                // full array has no such intent and must pass the clone guard.
                const values = m.swipes_data;
                const detached = !source && Array.isArray(values) && values.length > 0 &&
                    !values.includes(undefined);
                const row = selectionOnly ? selectionTarget(id) : same ? source : detached ? reconstructedTarget(id, m.swipes_data) :
                    target({ message_id: id }, true);
                if (!row || (id >= 0 && row.index !== id)) throw RangeError('Unknown message');
                const previous = merged.get(row.index);
                if (previous && !sameSnapshot(previous.row, row)) {
                    // Both stamped reads were explicitly supplied and rejected together.
                    seen.delete(row.index);
                    ambiguous.delete(row.index);
                    throw Error('Mixed message snapshots');
                }
                merged.set(row.index, { row, selectionOnly, message: { ...previous?.message, ...m } });
            }
            const entries = Array.from(merged.values());
            const patches = commit(entries, undefined, false, options?.refresh === 'none', true);
            if (options?.refresh === 'none') return;
            // Native content edits notify both surfaces after the full save.
            // Keep the local refresh-only API (including MVU's affected refresh).
            const bus = window.SillyTavern?.getContext?.()?.eventSource;
            entries.forEach(({ row }, i) => {
                if (!patches[i].changes.length && !Object.keys(patches[i].edits).length) {
                    bus?.emit?.('message_updated', row.index);
                }
            });
        },
        async createChatMessages(items, options = {}) {
            if (!Array.isArray(items) || !items.length) return;
            const at = options?.insert_at ?? options?.insert_before ?? 'end';
            const { token, snapshot: { chat, rows, offset } } = snapshot({ range: at === 'end' ? [] : at });
            if (at !== 'end' && rows.length !== 1) throw RangeError('Invalid insert position');
            const inserts = items.map(m => ({
                role: m?.role ?? (m?.is_user ? 'user' : 'assistant'), name: m?.name,
                message: String(typeof m === 'string' ? m : m?.message ?? m?.mes ?? ''),
                data: object(m?.data) ? m.data : undefined,
            }));
            const request = JSON.stringify({ chat, token, inserts, before: rows[0]?.id, owner: self() || undefined });
            check();
            if (!bridge.commitMessageRows(request)) throw Error('Rejected message insertion');
            if (at !== 'end') structureConflicts.add(rows[0].message_id - offset);
            for (const [key, prior] of seen) {
                if (key === 'latest' || key < 0 || (at !== 'end' && prior.raw.message_id >= rows[0].message_id)) {
                    blockDetachedArrays(key);
                }
            }
            lastAddress = undefined;
            onWrite([], true);
        },
        getLastMessageId,
        async deleteChatMessages(ids) {
            if (ids == null || ids === '' || (Array.isArray(ids) && !ids.length)) return;
            const values = Array.isArray(ids) ? ids : [ids];
            const endpoints = new Set();
            for (const value of values) {
                const parts = Number.isInteger(value) ? [value] : typeof value === 'string' &&
                    /^(-?\d+)(?:\s*-\s*(-?\d+))?$/.exec(value.trim())?.slice(1);
                if (!parts) throw RangeError('Invalid deletion range');
                for (const part of parts) if (part !== undefined) endpoints.add(Number(part));
            }
            const relatives = [...endpoints].filter(key => key < 0);
            const { rows, count } = structuralRows(ids, relatives.length ? endpoints : undefined);
            const positions = new Map();
            const entries = rows.map(row => {
                const entry = { row, message: {} };
                if (relatives.length) positions.set(row.index, entry);
                return entry;
            });
            for (const key of relatives) {
                // A removal can drop seen while the alias remains invalid.
                checkStructure(key);
                const entry = positions.get(count + key);
                if (!entry) throw Error('Stale relative message');
                const { row } = entry;
                if (key === -1 && lastAddress && (row.raw.id !== lastAddress.id ||
                    row.token !== lastAddress.token || row.chat !== lastAddress.chat)) {
                    throw Error('Stale last message');
                }
                const prior = seen.get(key);
                if (prior && identity(prior) !== identity(row)) throw Error('Stale relative message');
                // Forward the endpoint so native can recheck its position at commit.
                entry.message.message_id = key;
            }
            if (!rows.length) throw RangeError('Unknown message');
            commit(entries, undefined, true);
        },
        rotate(begin, middle, end) {
            const length = getLastMessageId() + 1;
            const bounds = [begin, middle, end].map(Number);
            const [b, m, e] = bounds.map(i => i < 0 ? length + i : i);
            if (![b, m, e].every(Number.isInteger) || b < 0 || b >= m || m >= e || e > length) {
                throw RangeError('Invalid rotation');
            }
            // Only begin and middle address nodes inside the half-open range.
            const relatives = [[bounds[0], b], [bounds[1], m]].filter(([key]) => key < 0);
            for (const [key] of relatives) checkStructure(key);
            const { rows } = structuralRows(b + '-' + (e - 1));
            if (rows.length !== e - b) throw RangeError('Invalid rotation');
            // An external append can move a relative boundary without replacing any absolute slot.
            for (const [key, index] of relatives) {
                const prior = seen.get(key);
                const row = rows[index - b];
                if (prior && (row.index !== index || identity(prior) !== identity(row))) {
                    throw Error('Stale relative message');
                }
            }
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
