import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import {
    getCurrentCharPrimaryLorebook,
    getLorebookEntries,
    getWorldbook,
} from '../../app/src/main/assets/st-runtime/shims/lorebook-shims.js';

const embeddedBook = 'Embedded character lore';
const externalBook = 'External lore';
const initComment = '[InItVaR] Starting variables';
const initContent = '<initvar>\ncount: 0\n</initvar>';
const ordinaryComment = '  Town description  ';

// Match the host JSON shapes: embedded entries use card IDs, external entries use indices.
const books = {
    [embeddedBook]: {
        name: embeddedBook,
        entries: {
            17: {
                uid: 17,
                comment: initComment,
                content: initContent,
                disable: false,
                constant: true,
                key: ['town', '/^Inn/'],
                keysecondary: ['gate'],
                selectiveLogic: 3,
                scanDepth: null,
                position: 4,
                role: 2,
                depth: 2,
                order: 50,
                probability: 75,
                excludeRecursion: true,
                preventRecursion: true,
                delayUntilRecursion: 3,
                sticky: 2,
                cooldown: 4,
                delay: 1,
            },
        },
    },
    [externalBook]: {
        name: externalBook,
        entries: {
            0: { uid: 0, comment: ordinaryComment, name: 'Different raw name', content: 'An old town.', disable: true },
            1: { uid: 1, comment: '', name: '[initvar] Raw name with empty comment' },
            2: { uid: 2 },
            3: { uid: 3, name: '[initvar] Raw name only' },
            4: { uid: 4, comment: null },
            5: { uid: 5, comment: 42 },
        },
    },
};

const embeddedEntry = {
    uid: 17,
    name: initComment,
    content: initContent,
    enabled: true,
    strategy: {
        type: 'constant',
        keys: ['town', /^Inn/],
        keys_secondary: { logic: 'and_all', keys: ['gate'] },
        scan_depth: 'same_as_global',
    },
    position: { type: 'at_depth', role: 'assistant', depth: 2, order: 50 },
    probability: 75,
    recursion: { prevent_incoming: true, prevent_outgoing: true, delay_until: 3 },
    effect: { sticky: 2, cooldown: 4, delay: 1 },
};

before(() => {
    globalThis.window = {
        RikkaBridge: {
            getLorebookJson: (name) => JSON.stringify(books[name] ?? null),
        },
        SillyTavern: {
            getContext: () => ({
                characterId: 0,
                characters: [{ data: { extensions: { world: embeddedBook } } }],
                loadWorldInfo: async (name) => JSON.parse(window.RikkaBridge.getLorebookJson(name)),
            }),
        },
    };
});

after(() => {
    delete globalThis.window;
});

test('legacy reader exposes the embedded initvar comment and preserves the existing entry fields', async () => {
    assert.equal(getCurrentCharPrimaryLorebook(), embeddedBook);
    const entries = await getLorebookEntries(getCurrentCharPrimaryLorebook());

    // The bundled MVU reader looks for this marker in comment.
    assert.equal(entries.find((entry) => entry.comment?.toLowerCase().includes('[initvar]'))?.content, initContent);
    assert.deepEqual(entries, [{ ...embeddedEntry, comment: initComment }]);
});

test('legacy reader preserves ordinary external comments, indices and disabled entries', async () => {
    const [entry] = await getLorebookEntries(externalBook);

    assert.equal(entry.comment, ordinaryComment);
    assert.equal(entry.name, ordinaryComment);
    assert.equal(entry.uid, 0);
    assert.equal(entry.enabled, false);
    assert.equal(entry.content, 'An old town.');
});

test('legacy reader returns empty comments for empty, missing or malformed comments', async () => {
    const entries = await getLorebookEntries(externalBook);

    assert.deepEqual(entries.slice(1).map(({ uid, name, comment }) => [uid, name, comment]), [
        [1, '', ''],
        [2, '', ''],
        [3, '', ''],
        [4, '', ''],
        [5, 42, ''],
    ]);
});

test('legacy filters can match comment and still match name, uid and enabled', async () => {
    const [entry] = await getLorebookEntries(externalBook, { filter: { uid: 0, enabled: false } });

    assert.ok(entry);
    assert.deepEqual(await getLorebookEntries(externalBook, { filter: { name: ordinaryComment } }), [entry]);
    assert.deepEqual(await getLorebookEntries(externalBook, { filter: { comment: ordinaryComment } }), [entry]);
    const emptyComments = await getLorebookEntries(externalBook, { filter: { comment: '' } });
    assert.deepEqual(emptyComments.map(({ uid }) => uid), [1, 2, 3, 4, 5]);
});

test('structured reader retains its existing fields for embedded and external books', async () => {
    assert.deepEqual(await getWorldbook(embeddedBook), [embeddedEntry]);

    const entries = await getWorldbook(externalBook);
    assert.deepEqual(entries.map(({ uid, name, enabled }) => [uid, name, enabled]), [
        [0, ordinaryComment, false],
        [1, '', true],
        [2, '', true],
        [3, '', true],
        [4, '', true],
        [5, 42, true],
    ]);
    assert.ok(entries.every((entry) => !Object.hasOwn(entry, 'comment')));
});
