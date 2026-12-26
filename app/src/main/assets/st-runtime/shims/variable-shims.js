/**
 * MVU Standalone — 变量系统 Shim
 * 精确复制 JS-Slash-Runner variables.ts 的存储布局
 *
 * 存储位置:
 *   type:'message' → chat[msg_index].variables[swipe_id]
 *   type:'chat'    → chat_metadata.variables
 *   type:'global'  → extension_settings.variables.global
 */

import { variablePort } from './variable-port.js';
import { deepClone } from './clone-util.js';
import { messages } from './message-data.js';


function resolveScopeKey(option) {
    const t = String((option && option.type) || 'chat');
    if (t === 'character') {
        const cid = option.character_id ?? option.character ?? '';
        return 'char:' + String(cid);
    }
    if (t === 'preset') {
        const pid = option.preset_id ?? option.preset_name ?? option.preset ?? 'default';
        return 'preset:' + String(pid);
    }
    if (t === 'script') {
        let sid = option.script_id ?? window.__rikkaVariableGuard?.scriptId;
        if (!sid && typeof window.getScriptId === 'function') {
            try { sid = window.getScriptId(); } catch (_e) { /* noop */ }
        }
        return 'script:' + String(sid || 'default');
    }
    return t + ':default';
}

function cleanScoped(value) {
    return value && typeof value === 'object' && !Array.isArray(value) ? value : {};
}

function getCtx() {
    return window.SillyTavern.getContext();
}

function get_variables_without_clone(option) {
    const ctx = getCtx();

    switch (option.type) {
        case 'message': return messages().getVariables(option);
        case 'chat':
        case 'global':
            return variablePort().read(option.type);
        case 'character':
        case 'preset':
        case 'script': {
            return variablePort().scoped(resolveScopeKey(option));
        }
        case 'extension': {
            return _.get(ctx.extensionSettings, option.extension_id, {});
        }
        default:
            return {};
    }
}

export function getVariables(option = { type: 'chat' }) {
    if (option?.type === 'message') return messages().getVariables(option);
    if (option.type === 'chat' || option.type === 'global') return variablePort().read(option.type);
    return deepClone(get_variables_without_clone(option));
}

export function getAllVariables() {
    return variablePort().aggregate();
}

export function replaceVariables(variables, option = { type: 'chat' }) {
    if (option?.type === 'message') return messages().replaceVariables(variables, option);
    const ctx = getCtx();

    switch (option.type) {
        case 'chat':
        case 'global':
            return variablePort().replace(option.type, variables);
        case 'character':
        case 'preset':
        case 'script': {
            variablePort().scoped(resolveScopeKey(option), cleanScoped(variables));
            break;
        }
        case 'extension': {
            _.set(ctx.extensionSettings, option.extension_id, variables);
            if (ctx.saveSettingsDebounced) ctx.saveSettingsDebounced();
            break;
        }
    }
}

export function updateVariablesWith(updater, option = { type: 'chat' }) {
    if (option?.type === 'message') return messages().updateVariablesWith(updater, option);
    if (option.type === 'chat' || option.type === 'global') return variablePort().update(option.type, updater);
    if (['character', 'preset', 'script'].includes(option.type)) {
        const port = variablePort();
        const guard = window.__rikkaVariableGuard;
        const scope = resolveScopeKey(option);
        const finish = value => {
            if (window.__rikkaVariables !== port || (guard && !guard())) throw Error('Expired scoped variable source');
            port.scoped(scope, cleanScoped(value));
            return value;
        };
        const result = updater(port.scoped(scope));
        return result?.then ? result.then(finish) : finish(result);
    }
    const variables = getVariables(option);
    const result = updater(variables);
    if (result && typeof result.then === 'function') {
        return result.then(r => {
            replaceVariables(r, option);
            return r;
        });
    }
    replaceVariables(result, option);
    return result;
}

export function insertOrAssignVariables(variables, option = { type: 'chat' }) {
    return updateVariablesWith(
        oldVars => _.mergeWith(oldVars, variables, (_lhs, rhs) => (_.isArray(rhs) ? rhs : undefined)),
        option,
    );
}

export function insertVariables(variables, option = { type: 'chat' }) {
    return updateVariablesWith(
        oldVars => _.mergeWith({}, variables, oldVars, (_lhs, rhs) => (_.isArray(rhs) ? rhs : undefined)),
        option,
    );
}

export function deleteVariable(variablePath, option = { type: 'chat' }) {
    let deleteOccurred = false;
    const variables = updateVariablesWith(oldVars => {
        deleteOccurred = _.unset(oldVars, variablePath);
        return oldVars;
    }, option);
    return { variables, delete_occurred: deleteOccurred };
}
