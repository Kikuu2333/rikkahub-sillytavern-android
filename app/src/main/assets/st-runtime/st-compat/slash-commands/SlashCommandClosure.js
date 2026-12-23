// rikkaST st-compat: scripts/slash-commands/SlashCommandClosure.js
export class SlashCommandClosure {
    constructor(scope) {
        this.scope = scope || null;
        this.argumentList = [];
        this.executor = [];
        this.rawText = '';
        this.providedArgumentList = [];
    }

    substituteWithMacroEngine(text = '') {
        const s = String(text ?? '');
        try {
            if (typeof window !== 'undefined' && window.RikkaBridge && typeof window.RikkaBridge.substituteParams === 'function') {
                return String(window.RikkaBridge.substituteParams(s, JSON.stringify({ variableKey: window.__rikkaVariables?.key })) ?? s);
            }
        } catch (_e) { /* noop */ }
        return s;
    }

    substituteNamedArguments(namedArgs = {}) {
        const out = {};
        if (!namedArgs || typeof namedArgs !== 'object') return out;
        for (const [k, v] of Object.entries(namedArgs)) {
            out[k] = typeof v === 'string' ? this.substituteWithMacroEngine(v) : v;
        }
        return out;
    }

    substituteUnnamedArgument(unnamedArg = '') {
        if (typeof unnamedArg === 'string') {
            return this.substituteWithMacroEngine(unnamedArg);
        }
        return unnamedArg;
    }

    toString() { return String(this.rawText || ''); }

    async execute() {
        const raw = String(this.rawText || '').trim();
        if (raw && typeof window !== 'undefined' && window.RikkaBridge && typeof window.RikkaBridge.triggerSlash === 'function') {
            try {
                const pipe = String(await (window.__rikkaBoundSlash || ((key, text) => window.RikkaBridge.triggerBoundSlash(key, text)))(window.__rikkaVariables?.key || '', raw) ?? '');
                if (pipe.startsWith('(slash error:') || pipe.startsWith('命令执行失败') || pipe === '(slash runner not ready)') {
                    return { pipe: '', isError: true, errorMessage: pipe, isAborted: false };
                }
                return { pipe, isError: false, isAborted: false };
            } catch (error) {
                return { pipe: '', isError: true, errorMessage: String(error), isAborted: false };
            }
        }
        return { pipe: '' };
    }
}
export default SlashCommandClosure;
