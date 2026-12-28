// Evaluated in a fresh QuickJS runtime. Only JSON and bundled libraries cross this boundary.
// No WebView, host bridge, filesystem, extension objects or timers.
async function renderPrompts({ global, local, floors, inPlace, texts, userName, charName, generateType }) {
    const current = floors.length - 1 - Number(inPlace);
    const initial = {};
    // ST-PT initializes a new floor from the nearest populated selected swipe. Simulate
    // the copy on the snapshot, never backfill an archived message or combine all floors.
    // mvuData is a complete per-swipe snapshot. Even {} is authoritative after
    // deletion or import, including legacy records with revision zero.
    if (current >= 0 && floors[current].vars == null) {
        const previous = floors.slice(0, current).reverse().find(row => row.vars != null);
        floors[current].vars = _.cloneDeep(previous?.vars ?? {});
    }
    const variables = _.cloneDeep({ ...global, ...initial, ...local, ...floors[current]?.vars, _modify_id: 0 });
    function selected(filter) {
        let row;
        if (filter.id != null) {
            if (!Number.isInteger(filter.id)) return;
            row = floors.at(filter.id);
        } else {
            row = [...floors].reverse().find(item => item.vars != null &&
                (!filter.role || filter.role === 'any' || filter.role === item.role));
        }
        if (!row) return;
        const swipe = filter.swipe_id ?? row.swipe;
        if ((swipe < 0 ? row.count + swipe : swipe) !== row.swipe) return;
        return row.vars;
    }
    function getvar(key, options = {}) {
        const { scope, index, defaults, withMsg, clone } =
            typeof options === 'string' ? { scope: options } : options;
        const store = scope === 'global' ? global : scope === 'local' ? local :
            scope === 'initial' ? initial : scope === 'message' && withMsg ? selected(withMsg) : variables;
        if (store == null) return defaults;
        let value = key == null ? store : _.get(store, key, defaults);
        if (index != null) {
            const data = JSON.parse(_.get(store, key, '{}') || '{}');
            value = _.get(data, Number.isNaN(Number(index)) ? index : Number(index), defaults);
        }
        return clone ? _.cloneDeep(value) : value;
    }
    // Durable writes require a message edit/commit protocol. Never silently redirect
    // a default (message) write into cache or into chat metadata.
    function setvar(key, value, options = {}) {
        if (options !== 'cache' && !(options.scope === 'cache' && Object.keys(options).length === 1)) {
            throw new Error('Unsupported variable write');
        }
        if (key == null) Object.assign(variables, value);
        else if (value === undefined) _.unset(variables, key);
        else _.set(variables, key, value);
        variables._modify_id++;
        return value;
    }
    const env = {
        _, variables, getvar, setvar, userName, charName, assistantName: charName, generateType,
        runType: 'generate', isDryRun: false, lastMessageId: floors.length - 1,
        getLocalVar: (k, o) => getvar(k, { ...o, scope: 'local' }),
        getGlobalVar: (k, o) => getvar(k, { ...o, scope: 'global' }),
        getMessageVar: (k, o) => getvar(k, { ...o, scope: 'message' }),
    };
    const output = [];
    for (const text of texts) {
        const fn = ejs.compile(text, {
            async: true, outputFunctionName: 'print', _with: true, localsName: 'locals', client: true,
        });
        // ST-Prompt-Template 49bc7ed, function/ejs.ts:652. Generation uses an
        // identity escaper for <%=, unlike bare EJS or display-time formatting.
        output.push(await fn.call(env, env, value => value, () => { throw new Error('include'); }));
    }
    return JSON.stringify(output);
}
