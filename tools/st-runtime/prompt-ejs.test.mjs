import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const asset = name => readFileSync(new URL('../../app/src/main/assets/st-runtime/' + name, import.meta.url), 'utf8');
function engine(ready = true) {
    const realm = vm.createContext({});
    vm.runInContext(asset('vendor/lib/lodash.min.js'), realm);
    if (ready) vm.runInContext(asset('vendor/lib/ejs.umd.js'), realm);
    vm.runInContext(asset('prompt-ejs.js'), realm);
    return async (texts, state = {}) => JSON.parse(await realm.renderPrompts({
        texts, global: {}, local: {}, floors: [], inPlace: false, ...structuredClone(state),
    }));
}
const state = {
    global: { item: { g: 1 }, n: 4, packed: '["a","b"]' },
    local: { item: { a: 2 }, n: 3 },
    floors: [
        { role: 'assistant', swipe: 0, count: 1, vars: { n: 2, obsolete: 1 } },
        { role: 'assistant', swipe: 1, count: 2, vars: { n: 1, item: { b: null } } },
        { role: 'user', swipe: 0, count: 1 },
    ],
};

test('F20 cache is a shallow projection, distinct from status-bar history and local/global', async () => {
    assert.deepEqual(await engine()([
        "<%=getvar('n')%>/<%=getLocalVar('n')%>/<%=getGlobalVar('n')%>/<%=getMessageVar('n')%>",
        "<%=getvar('item.b',{defaults:8})===null%>/<%=getvar('item.a',{defaults:7})%>/<%=getvar('obsolete',{defaults:6})%>",
        "<%=getvar('packed',{scope:'global',index:1})%>/<%=getvar(null).n%>/<%=getvar('n','initial')%>",
    ], state), ['1/3/4/1', 'true/7/6', 'b/1/']);
});

test('F20 floor selection, negative indices, absent and non-selected swipe', async () => {
    const reads = [{ id: 0 }, { id: -2 }, { role: 'assistant', swipe_id: -1 }, { id: 1, swipe_id: 0 }, { id: 4 }];
    assert.deepEqual(await engine()(reads.map(filter =>
        `<%=getMessageVar('n',{withMsg:${JSON.stringify(filter)},defaults:'absent'})%>`), state),
    ['2', '1', '1', 'absent', 'absent']);
    const updated = structuredClone(state);
    updated.floors[2].vars = { n: 10 };
    assert.deepEqual(await engine()(["<%=variables.n%>"], updated), ['10']);
    assert.deepEqual(await engine()(["<%=variables.n%>"], { ...updated, inPlace: true }), ['1']);
});

test('F20 cache writes stay within one batch, escaped EJS is not re-evaluated', async () => {
    const render = engine();
    assert.deepEqual(await render(["<% setvar('n',9,'cache') %><%=variables.n%>", "<%=getvar('n')%><%%=7%>"], state),
        ['9', '9<%=7%>']);
    assert.deepEqual(await render(["<%=getvar('n')%>"], state), ['1']);
    assert.equal(state.floors[1].vars.n, 1);
    await assert.rejects(render(["<% setvar('n', 0) %>"], state), /Unsupported/);
});

test('F20 missing engine, malformed syntax and runtime failures reject', async () => {
    await assert.rejects(engine(false)(['<%=1%>']), /ejs/);
    await assert.rejects(engine()(['<% if ( %>']));
    await assert.rejects(engine()(['<% throw Error("fixture") %>']), /fixture/);
});

test('R1 only an absent swipe snapshot inherits, including after re-selection', async () => {
    const render = engine();
    const read = "<%=getvar('score',{defaults:'none'})%>/<%=getvar('deleted',{defaults:'none'})%>";
    const previous = { role: 'assistant', swipe: 0, count: 1, vars: { score: 1, deleted: 'old' } };
    const current = { role: 'user', swipe: 0, count: 2 };
    for (const [row, expected] of [
        [current, '1/old'],
        [{ ...current, vars: {} }, 'none/none'],
        [{ ...current, vars: { score: 2 } }, '2/none'],
        [{ ...current, swipe: 1, vars: { score: 3 } }, '3/none'],
        [current, '1/old'],
    ]) {
        assert.deepEqual(await render([read], { floors: [previous, row] }), [expected]);
    }
    assert.deepEqual(await render([read], { inPlace: true, floors: [
        previous, { ...current, vars: {} }, { ...previous, vars: { score: 4 } },
    ] }), ['none/none']);
});

test('R1 ST-Prompt-Template 49bc7ed preserves both outputs, unlike bare EJS', async () => {
    const value = "&<>\"'";
    const source = '<xml><b><%= value %></b><i><%- value %></i></xml>';
    const realm = vm.createContext({});
    vm.runInContext(asset('vendor/lib/ejs.umd.js'), realm);
    assert.equal(realm.ejs.render(source, { value }),
        '<xml><b>&amp;&lt;&gt;&#34;&#39;</b><i>' + value + '</i></xml>');
    assert.deepEqual(await engine()([
        "<% const value = getvar('value'); %>" + source,
        '<%=getvar("entity")%>|<%-getvar("entity")%>',
    ], { local: { value, entity: '&amp;' } }), [
        '<xml><b>' + value + '</b><i>' + value + '</i></xml>', '&amp;|&amp;',
    ]);
});
