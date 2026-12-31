// Inline host calls begin once per DOWN. Never cancel, synthesize or replay DOM input.
(() => {
    const NEG = 1, POS = 2, BOTH = NEG | POS; // sign of previous rawY - rawY
    const bit = dy => dy > 0 ? POS : NEG;
    const passive = {capture: true, passive: true};
    let active;
    function end(id) {
        if (active?.id !== id) return;
        active.stop();
        active = null;
    }

    function selectionRange() {
        const selection = document.getSelection();
        return selection && !selection.isCollapsed && selection.rangeCount
            ? selection.getRangeAt(0).cloneRange() : null;
    }

    function nearHandle(range, x, y) {
        if (!range) return false;
        const radius = 20 / (window.visualViewport?.scale || 1);
        const near = (r, anchor) => Math.abs(x - anchor) <= radius &&
            y >= r.bottom && y <= r.bottom + 2 * radius;
        return [true, false].some(start => {
            const edge = range.cloneRange();
            edge.collapse(start);
            const caret = edge.getBoundingClientRect();
            if (caret.height) return near(caret, caret.left);

            // Element boundary (e.g. selectNodeContents). Descend only on this
            // side of the selection. A bidi run can disagree with its parent.
            const container = edge.startContainer;
            let node = container.childNodes[edge.startOffset - (start ? 0 : 1)];
            for (let i = 0; node && i < 64 && range.intersectsNode(node); i++) {
                if (node.nodeType === Node.TEXT_NODE && node.length) {
                    edge.setStart(node, start ? 0 : node.length);
                    edge.collapse(true);
                    const rect = edge.getBoundingClientRect();
                    if (rect.height) return near(rect, rect.left);
                    // Ambiguous affinity: bound the fallback to the adjacent glyph.
                    const text = node.data;
                    const index = start ? 0 : text.length - 1;
                    const glyphs = typeof Intl.Segmenter === 'function'
                        ? new Intl.Segmenter(undefined, {granularity: 'grapheme'}).segment(text) : null;
                    const length = glyphs?.containing?.(index)?.segment.length || 1;
                    if (start) edge.setEnd(node, length);
                    else edge.setStart(node, text.length - length);
                    const glyph = edge.getBoundingClientRect();
                    if (glyph.height) return near(glyph, glyph.left) || near(glyph, glyph.right);
                }
                const child = start ? node.firstChild : node.lastChild;
                if (child) {
                    node = child;
                } else {
                    while (node && node !== container && !(start ? node.nextSibling : node.previousSibling)) {
                        node = node.parentNode;
                    }
                    if (!node || node === container) break;
                    node = start ? node.nextSibling : node.previousSibling;
                }
            }
            return false;
        });
    }

    function permission(value) {
        if (!value || value === 'auto' || value === 'manipulation') return BOTH;
        let mask = 0;
        for (const token of value.split(/\s+/)) {
            if (token === 'pan-y') return BOTH;
            if (token === 'pan-up') mask |= NEG;
            if (token === 'pan-down') mask |= POS;
        }
        return mask;
    }

    function direct(overflow) {
        return overflow === 'auto' || overflow === 'scroll' || overflow === 'overlay';
    }

    function hasBox(node, style) {
        return style.display !== 'contents' && style.display !== 'none' &&
            !(style.display === 'inline' && !node.matches('img,svg,canvas,video,input,textarea,select,button')) &&
            !/^table-(row|column)/.test(style.display);
    }

    function viewportBody(root, body) {
        return root.overflowX === 'visible' && root.overflowY === 'visible' &&
            root.contain === 'none' && body.contain === 'none';
    }

    // Blink restores panning per user-scrollable axis, including zero-range
    // auto boxes. A hidden box can stop chaining without restoring pan-y.
    function startMask(hit) {
        let mask = BOTH;
        for (let node = hit; node; node = node.parentElement) {
            const style = getComputedStyle(node);
            if (!hasBox(node, style)) continue;
            mask &= permission(style.touchAction);
            if (!mask || node === document.scrollingElement ||
                (direct(style.overflowY) &&
                    (node !== document.body || !viewportBody(getComputedStyle(document.documentElement), style)))) break;
        }
        return mask;
    }

    // A later capture (or scroll) sees the previous dispatch's final veto.
    // Reentrant dispatch is ambiguous too. Keep that evidence until a new DOWN.
    function recordVeto(t) {
        if (t.move && (t.move.eventPhase !== Event.NONE || t.move.defaultPrevented)) t.ambiguous = true;
    }

    // Native touch dispatch and evaluateJavascript(begin) can arrive in either
    // order. Keep only the live contact, never an old DOM path. No MOVE IPC.
    let contact;
    if (window.RikkaPanelScroll) {
        document.addEventListener('touchstart', event => {
            contact = null;
            if (event.touches.length !== 1) return;
            const t = event.touches[0];
            contact = {x: t.clientX, y: t.clientY, last: t.screenY, serial: 0, dir: 0, takeover: false};
            contact.mask = active?.bind(contact) ?? startMask(event.target);
        }, passive);
        document.addEventListener('touchmove', event => {
            if (!contact || event.touches.length !== 1) return;
            const t = event.touches[0];
            recordVeto(contact);
            contact.move = event;
            const dy = contact.last - t.screenY;
            contact.last = t.screenY;
            if (dy) {
                if (contact.dir !== Math.sign(dy)) contact.run = contact.serial;
                contact.dir = Math.sign(dy);
                contact.serial++;
            }
        }, passive);
        document.addEventListener('pointercancel', event => {
            if (contact && event.pointerType === 'touch') contact.takeover = true;
        }, passive);
        for (const name of ['touchend', 'touchcancel']) {
            document.addEventListener(name, () => { contact = null; }, passive);
        }
    }

    function begin(id, x, y) {
        if (active) end(active.id);
        if (!window.RikkaPanelScroll?.rangeV2) return false;
        const width = window.visualViewport?.width || innerWidth;
        const px = x * width, py = y * width;
        let hit = document.elementFromPoint(px, py);
        const matches = t => t && Math.abs(t.x - px) < 4 && Math.abs(t.y - py) < 4;
        let input = matches(contact) ? contact : null;
        // Freeze once. Never revisit touch-action from publish/refresh.
        const mask = input?.mask ?? startMask(hit);
        const initial = selectionRange();
        let selecting = nearHandle(initial, px, py);
        let previous = '', seq = 0, frame = 0;
        let chain = [], samples = new Map();
        let candidate, owner, ownerDir = 0, used = 0, drift = false;

        function dirty() {
            if (active?.id !== id || frame) return;
            frame = requestAnimationFrame(() => {
                frame = 0;
                refresh();
            });
        }
        const resize = new ResizeObserver(() => publish());
        const mutations = new MutationObserver(dirty);
        const attributes = new MutationObserver(dirty);

        function onSelection() {
            const range = selectionRange();
            if (!range) selecting = false;
            else if (!selecting && hit && range.intersectsNode(hit)) {
                selecting = !initial || range.compareBoundaryPoints(Range.START_TO_START, initial) !== 0 ||
                    range.compareBoundaryPoints(Range.END_TO_END, initial) !== 0;
            }
            publish();
        }

        function sample(node, reverse) {
            const height = node.scrollHeight, viewport = node.clientHeight;
            const extent = Math.max(0, height - viewport);
            const min = reverse ? -extent : 0;
            const top = node.scrollTop;
            const room = (top > min + 0.5 ? NEG : 0) | (top < min + extent - 0.5 ? POS : 0);
            return {top, height, viewport, min, room};
        }

        function stable(a, b) {
            return a && b && a.height === b.height && a.viewport === b.viewport && a.min === b.min;
        }

        function infer(node, next) {
            const old = samples.get(node), now = next.get(node);
            if (!stable(old, now) || old.top === now.top) return;
            const dir = Math.sign(now.top - old.top);
            if (!input || input !== contact || !input.serial) {
                drift = true;
                candidate = null;
                return;
            }
            // Kotlin checks the initial over-slop direction. Blink can reverse
            // after takeover even when only one start direction was allowed.
            recordVeto(input);
            // Pre-MOVE drift also invalidates repeated same-direction samples:
            // they can all belong to a fling that started before begin().
            if (drift || input.ambiguous || input.dir !== dir || !mask ||
                (!input.takeover && !(mask & bit(dir)))) {
                candidate = null;
                return;
            }
            if (used === input.serial) return;
            // Choose the first reachable target with room BEFORE this scroll.
            for (const [key, prev] of samples) {
                if (!stable(prev, next.get(key))) return;
                if (!(prev.room & bit(dir))) continue;
                if (key !== node) {
                    candidate = null;
                    return;
                }
                used = input.serial;
                const repeated = candidate?.node === node && candidate.dir === dir && candidate.run === input.run;
                // Crossing either boundary plus a matching browser takeover
                // can resolve a single coalesced movement (including a fast edge).
                const edge = !(now.room & bit(dir)) || old.room === bit(dir);
                if (repeated || (edge && input.takeover)) {
                    owner = node;
                    ownerDir = dir;
                } else {
                    candidate = {node, dir, run: input.run};
                }
                return;
            }
        }

        function publish(scrolled) {
            if (active?.id !== id) return;
            const root = document.scrollingElement;
            const next = new Map();
            let chainRoom = 0, barrier = false, bodyOverflow, htmlStyle;
            for (const node of chain) {
                const style = node === document.documentElement && htmlStyle ? htmlStyle : getComputedStyle(node);
                if (node === root) {
                    const overflow = bodyOverflow || style.overflowY;
                    barrier = overflow === 'hidden' || overflow === 'clip';
                    if (!barrier) next.set(node, sample(node, false));
                    break;
                }
                if (!hasBox(node, style)) continue;
                if (node === document.body) {
                    htmlStyle = getComputedStyle(document.documentElement);
                    if (viewportBody(htmlStyle, style)) {
                        bodyOverflow = style.overflowY;
                        continue;
                    }
                }
                const user = direct(style.overflowY);
                if (!user && style.overflowY !== 'hidden') continue;
                if (user) {
                    const current = sample(node, style.flexDirection === 'column-reverse');
                    if (current.height > current.viewport) {
                        next.set(node, current);
                        chainRoom |= current.room;
                    }
                }
                // Even a zero-range or programmatic-only container can cut the chain.
                if (/^(contain|none)$/.test(style.overscrollBehaviorY)) {
                    barrier = true;
                    break;
                }
            }
            if (selecting || !stable(samples.get(owner), next.get(owner))) owner = null;
            if (selecting || !stable(samples.get(candidate?.node), next.get(candidate?.node))) candidate = null;
            if (!selecting && !owner && scrolled) infer(scrolled, next);
            // A resize or unrelated notification may precede the queued scroll.
            // Keep its comparison point until the matching event or geometry change.
            for (const [node, now] of next) {
                const old = samples.get(node);
                if (node !== scrolled && stable(old, now)) next.set(node, old);
            }
            samples = next;
            // Never change owners in place. Releasing to the full chain
            // publishes kind=0 before any subsequent grant.
            const kind = !owner ? 0 : owner === root ? -1 : 1;
            const room = owner ? next.get(owner).room : 0;
            const state = [mask, chainRoom, barrier, selecting, kind, room, owner ? ownerDir : 0];
            const key = state.join();
            if (key !== previous) {
                previous = key;
                window.RikkaPanelScroll.rangeV2(id, ++seq, ...state);
            }
        }

        function refresh() {
            if (active?.id !== id) return;
            if (!hit?.isConnected || !hit.getClientRects().length) {
                hit = document.elementFromPoint(px, py);
                selecting = false;
            }
            const next = [];
            for (let node = hit; node; node = node.parentElement) next.push(node);
            if (next.length !== chain.length || next.some((node, i) => node !== chain[i])) {
                const old = new Set(chain), current = new Set(next);
                attributes.disconnect();
                for (const node of chain) if (!current.has(node)) resize.unobserve(node);
                for (const node of next) {
                    if (!old.has(node)) resize.observe(node);
                    attributes.observe(node, {attributes: true});
                }
                chain = next;
                samples.clear();
                candidate = owner = null;
                if (seq) used = input?.serial || 0;
            }
            publish();
        }

        function onScroll(event) {
            const node = event.target === document ? document.scrollingElement : event.target;
            if (samples.has(node)) publish(node);
        }

        active = { id, bind(t) {
            if (input || !matches(t)) return;
            input = t;
            return mask;
        }, stop() {
            if (input === contact) contact = null;
            if (frame) cancelAnimationFrame(frame);
            resize.disconnect();
            mutations.disconnect();
            attributes.disconnect();
            document.removeEventListener('scroll', onScroll, true);
            document.removeEventListener('selectionchange', onSelection);
        }};
        document.addEventListener('selectionchange', onSelection);
        document.addEventListener('scroll', onScroll, passive);
        mutations.observe(document.documentElement, {subtree: true, childList: true, characterData: true,
            attributes: true, attributeFilter: ['class', 'style', 'hidden']});
        // Establish the unowned snapshot synchronously before any scroll handler runs.
        refresh();
        return true;
    }
    window.__rikkaScroll = {begin, end};
})();
