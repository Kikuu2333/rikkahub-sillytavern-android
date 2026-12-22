// Only for a bound shim-only host. A loaded helper owns its own MacroLike settings.
const marker = /\{\{(?:get|format)_message_variable::/i;

export function needsMessageVariables(messages) {
    return messages.some(row => marker.test(row.content));
}

export function expandMessageVariables(messages, rows, lodash, yaml) {
    const last = rows.findLast(row => lodash.isObject(row.variables?.[row.swipe_id ?? 0]));
    const variables = last?.variables[last.swipe_id ?? 0] ?? {};
    function read(path, format) {
        const key = lodash.unescape(path);
        const value = lodash.has(variables, key) ? lodash.get(variables, key) : null;
        if (typeof value === 'string') return value;
        const json = JSON.stringify(value, (name, child) => name.startsWith('$') ? undefined : child);
        return format ? yaml.stringify(JSON.parse(json), { blockQuote: 'literal' }).trimEnd() : json;
    }
    for (const row of messages) {
        // Keep replacement values opaque. Indent subsequent YAML lines to the actual column.
        let output = '', cursor = 0;
        for (const match of row.content.matchAll(/\{\{(get|format)_message_variable::(.*?)\}\}/gi)) {
            output += row.content.slice(cursor, match.index);
            const format = match[1].toLowerCase() === 'format';
            const value = read(match[2], format);
            const column = output.length - output.lastIndexOf('\n') - 1;
            output += format ? value.replaceAll('\n', '\n' + ' '.repeat(column)) : value;
            cursor = match.index + match[0].length;
        }
        if (cursor) row.content = output + row.content.slice(cursor);
    }
}
