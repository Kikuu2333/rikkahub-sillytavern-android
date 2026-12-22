/**
 * rikkaST st-compat: variables.js
 * ============================================================
 * 对齐 SillyTavern 1.19.0 `public/scripts/variables.js` 的局部（chat）与全局（global）变量读写及全部 19+ 导出面。
 * 注意：setLocalVariable / setGlobalVariable 在原变量表上增量合并，严禁整表覆写抹除既有键！
 */

// Also served at /scripts/variables.js. Resolve the current document on each call.
const variablePort = () => {
    if (!window.__rikkaVariables) throw Error('No active variable document');
    return window.__rikkaVariables;
};

function scopeApi(type) {
    const read = () => variablePort().read(type);
    const update = fn => variablePort().update(type, fn);
    const get = (key, args = {}) => {
        const vars = read();
        if (!Object.prototype.hasOwnProperty.call(vars, key)) return undefined;
        const value = vars[key];
        if (args?.index == null) return value;
        try {
            const root = typeof value === 'string' ? JSON.parse(value) : value;
            const child = root?.[args.index];
            return child && typeof child === 'object' ? JSON.stringify(child) : child;
        } catch (_) { return undefined; }
    };
    const set = (key, value, args = {}) => update(vars => {
        if (args?.index == null) return { ...vars, [key]: value };
        const current = vars[key];
        const root = typeof current === 'string' ? JSON.parse(current || '{}') : current ?? {};
        if (!root || typeof root !== 'object') throw Error('Invalid variable container');
        if (Array.isArray(root) && (!/^(0|[1-9]\d*)$/.test(args.index) || Number(args.index) > root.length)) {
            throw Error('Invalid array index');
        }
        Object.defineProperty(root, args.index, { value, enumerable: true, writable: true, configurable: true });
        return { ...vars, [key]: typeof current === 'string' ? JSON.stringify(root) : root };
    })[key];
    const del = key => {
        update(vars => { delete vars[key]; return vars; });
        return '';
    };
    const exists = key => Object.prototype.hasOwnProperty.call(read(), key);
    const add = (key, value) => variablePort().add(type, key, value);
    return { get, set, del, exists, add, inc: key => add(key, 1), dec: key => add(key, -1) };
}

export const {
    get: getLocalVariable, set: setLocalVariable, del: deleteLocalVariable, exists: existsLocalVariable,
    add: addLocalVariable, inc: incrementLocalVariable, dec: decrementLocalVariable,
} = scopeApi('chat');
export const {
    get: getGlobalVariable, set: setGlobalVariable, del: deleteGlobalVariable, exists: existsGlobalVariable,
    add: addGlobalVariable, inc: incrementGlobalVariable, dec: decrementGlobalVariable,
} = scopeApi('global');

export function resolveVariable(name, scope = null) {
    const k = String(name ?? '').trim();
    if (!k) return '';
    if (scope && typeof scope === 'object' && typeof scope.getVariable === 'function') {
        const sv = scope.getVariable(k);
        if (sv !== undefined) return sv;
    }
    if (existsLocalVariable(k)) return getLocalVariable(k);
    if (existsGlobalVariable(k)) return getGlobalVariable(k);
    return name;
}

export function parseBooleanOperands(args = {}) {
    const a = resolveVariable(args.a ?? args.left ?? '');
    const b = resolveVariable(args.b ?? args.right ?? '');
    const rule = String(args.rule ?? args.op ?? 'eq').trim().toLowerCase();
    return { a, b, rule };
}

export function evalBoolean(expressionOrArgs, scope = null) {
    if (expressionOrArgs && typeof expressionOrArgs === 'object') {
        const { a, b, rule } = parseBooleanOperands(expressionOrArgs);
        const na = Number(a);
        const nb = Number(b);
        const bothNum = !Number.isNaN(na) && !Number.isNaN(nb) && String(a).trim() !== '' && String(b).trim() !== '';
        switch (rule) {
            case 'eq': case '==': return bothNum ? na === nb : String(a) === String(b);
            case 'neq': case '!=': return bothNum ? na !== nb : String(a) !== String(b);
            case 'gt': case '>': return bothNum ? na > nb : String(a) > String(b);
            case 'gte': case '>=': return bothNum ? na >= nb : String(a) >= String(b);
            case 'lt': case '<': return bothNum ? na < nb : String(a) < String(b);
            case 'lte': case '<=': return bothNum ? na <= nb : String(a) <= String(b);
            case 'in': return String(a).toLowerCase().includes(String(b).toLowerCase());
            case 'nin': return !String(a).toLowerCase().includes(String(b).toLowerCase());
            case 'not': return !evalBoolean(a, scope);
            default: return Boolean(a);
        }
    }
    const resolved = resolveVariable(expressionOrArgs, scope);
    const s = String(resolved ?? '').trim().toLowerCase();
    return s.length > 0 && s !== '0' && s !== 'false' && s !== 'off' && s !== 'no' && s !== 'null' && s !== 'undefined';
}

export function listVariables({ scope = 'local' } = {}) {
    return variablePort().read(scope === 'global' ? 'global' : 'chat');
}

export function flushVariables({ scope = 'local' } = {}) {
    variablePort().replace(scope === 'global' ? 'global' : 'chat', {});
}

export function getVariableMacros() {
    return {
        getvar: getLocalVariable,
        setvar: setLocalVariable,
        addvar: addLocalVariable,
        incvar: incrementLocalVariable,
        decvar: decrementLocalVariable,
        getglobalvar: getGlobalVariable,
        setglobalvar: setGlobalVariable,
        addglobalvar: addGlobalVariable,
        incglobalvar: incrementGlobalVariable,
        decglobalvar: decrementGlobalVariable,
    };
}

export function registerVariableCommands() {}

export const localVariable = {
    get: getLocalVariable,
    set: setLocalVariable,
    add: addLocalVariable,
    del: deleteLocalVariable,
    exists: existsLocalVariable,
    inc: incrementLocalVariable,
    dec: decrementLocalVariable,
};
