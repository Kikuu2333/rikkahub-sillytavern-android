/**
 * MVU Standalone — 变量系统 Shim
 * 精确复制 JS-Slash-Runner variables.ts 的存储布局
 *
 * 存储位置:
 *   type:'message' → chat[msg_index].variables[swipe_id]
 *   type:'chat'    → chat_metadata.variables
 *   type:'global'  → extension_settings.variables.global
 */

import { deepClone } from './clone-util.js';
import { messages } from './message-data.js';


const _scopedVarMemory = {};

function resolveScopeKey(option) {
    const t = String((option && option.type) || 'chat');
    const ctx = getCtx() || {};
    if (t === 'character') {
        const cid = option.character_id ?? option.character ?? ctx.characterId ?? ctx.name2 ?? 'default';
        return 'char:' + String(cid);
    }
    if (t === 'preset') {
        const pid = option.preset_id ?? option.preset_name ?? option.preset ?? 'default';
        return 'preset:' + String(pid);
    }
    if (t === 'script') {
        let sid = option.script_id;
        if (!sid && typeof window.getScriptId === 'function') {
            try { sid = window.getScriptId(); } catch (_e) { /* noop */ }
        }
        return 'script:' + String(sid || 'default');
    }
    return t + ':default';
}

function getScopedVariablesMap(option) {
    const key = resolveScopeKey(option);
    try {
        const b = window.RikkaBridge || (window.parent && window.parent.RikkaBridge);
        if (b && typeof b.getScopedVariablesJson === 'function') {
            const raw = b.getScopedVariablesJson(key);
            if (raw) {
                const parsed = JSON.parse(raw);
                if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
                    _scopedVarMemory[key] = parsed;
                    return parsed;
                }
            }
        }
    } catch (_e) { /* noop */ }
    if (!_scopedVarMemory[key] || typeof _scopedVarMemory[key] !== 'object') {
        _scopedVarMemory[key] = {};
    }
    return _scopedVarMemory[key];
}

function setScopedVariablesMap(option, variables) {
    const key = resolveScopeKey(option);
    const clean = (variables && typeof variables === 'object' && !Array.isArray(variables)) ? deepClone(variables) : {};
    _scopedVarMemory[key] = clean;
    try {
        const b = window.RikkaBridge || (window.parent && window.parent.RikkaBridge);
        if (b && typeof b.replaceScopedVariables === 'function') {
            b.replaceScopedVariables(key, JSON.stringify(clean));
        }
    } catch (_e) { /* noop */ }
}

function getCtx() {
    return window.SillyTavern.getContext();
}

function get_variables_without_clone(option) {
    const ctx = getCtx();

    switch (option.type) {
        case 'message': return messages().getVariables(option);
        case 'chat': {
            return _.get(ctx.chatMetadata, 'variables', {});
        }
        case 'global': {
            return _.get(ctx.extensionSettings, 'variables.global', {});
        }
        case 'character':
        case 'preset':
        case 'script': {
            return getScopedVariablesMap(option);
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
    return deepClone(get_variables_without_clone(option));
}

export function getAllVariables() {
    let result = _({});
    result = result.assign(
        get_variables_without_clone({ type: 'global' }),
        get_variables_without_clone({ type: 'chat' }),
    );
    return deepClone(result.value());
}

export function replaceVariables(variables, option = { type: 'chat' }) {
    if (option?.type === 'message') return messages().replaceVariables(variables, option);
    const ctx = getCtx();

    switch (option.type) {
        case 'chat': {
            _.set(ctx.chatMetadata, 'variables', variables);
            if (ctx.saveMetadataDebounced) ctx.saveMetadataDebounced();
            break;
        }
        case 'global': {
            if (!ctx.extensionSettings.variables) {
                ctx.extensionSettings.variables = {};
            }
            _.set(ctx.extensionSettings.variables, 'global', variables);
            if (ctx.saveSettingsDebounced) ctx.saveSettingsDebounced();
            break;
        }
        case 'character':
        case 'preset':
        case 'script': {
            setScopedVariablesMap(option, variables);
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
