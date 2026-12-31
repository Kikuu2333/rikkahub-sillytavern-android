// Inline Android host calls begin once per finger DOWN. Never cancel or synthesize DOM input.
(() => {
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

    // Android's handle hit regions are not exposed to JS. Protect a narrow area below
    // either endpoint, not the entire selected paragraph or every subsequent DOWN.
    function nearHandle(range, x, y) {
        if (!range) return false;
        const radius = 20 / (window.visualViewport?.scale || 1);
        let lines;
        return [true, false].some(start => {
            const edge = range.cloneRange();
            edge.collapse(start);
            let rect = edge.getBoundingClientRect();
            let anchor = rect.left;
            if (!rect.height) {
                // An element-boundary caret can have no box (e.g. selectNodeContents).
                lines ??= range.getClientRects();
                rect = lines[start ? 0 : lines.length - 1];
                if (!rect) return false;
                anchor = start ? rect.left : rect.right;
            }
            return rect.height > 0 && Math.abs(x - anchor) <= radius &&
                y >= rect.bottom && y <= rect.bottom + 2 * radius;
        });
    }

    function begin(id, x, y) {
        if (active) end(active.id);
        // Both screen coordinates are fractions of WebView width (same scale on both axes).
        const width = window.visualViewport?.width || innerWidth;
        const px = x * width, py = y * width;
        let hit = document.elementFromPoint(px, py);
        const initial = selectionRange();
        let selecting = nearHandle(initial, px, py);
        let latched = null;
        let panBlocked = false;
        let previous = '';
        let chain = [];
        const offsets = new WeakMap();
        let frame = 0;
        const resize = new ResizeObserver(publish);
        // A distant text node can change scrollHeight without resizing the scroller.
        // Coalesce layout reads, never defer actual scroll or selection events.
        const mutations = new MutationObserver(() => {
            if (!frame) frame = requestAnimationFrame(() => {
                frame = 0;
                refresh();
            });
        });

        function onSelection() {
            const range = selectionRange();
            if (!range) selecting = false;
            else if (!selecting && hit && range.intersectsNode(hit)) {
                // A queued selectionchange for the already existing range isn't a drag.
                selecting = !initial || range.compareBoundaryPoints(Range.START_TO_START, initial) !== 0 ||
                    range.compareBoundaryPoints(Range.END_TO_END, initial) !== 0;
            }
            publish();
        }

        function publish() {
            if (active?.id !== id) return;
            let up = false, down = false, blocksRoot = panBlocked;
            // Blink resolves touch-action at gesture start. A later style mutation
            // must not suddenly give the same pan to both Blink and the host.
            let checkPan = !previous;
            let locked = false;
            for (const node of chain) {
                if (panBlocked) break;
                const style = getComputedStyle(node);
                // Direct manipulation intersects touch-action up to the panning element.
                // Disabling browser pan does not cancel native input or scroll the DOM.
                if (checkPan && !/\b(auto|manipulation|pan-y|pan-up|pan-down)\b/.test(style.touchAction || 'auto')) {
                    blocksRoot = panBlocked = true;
                    break;
                }
                if (node === document.scrollingElement) break;
                if (!/^(auto|scroll|overlay)$/.test(style.overflowY)) continue;
                const max = node.scrollHeight - node.clientHeight;
                if (max > 0) {
                    checkPan = false;
                    const min = style.flexDirection === 'column-reverse' ? -max : 0;
                    const canUp = node.scrollTop > min + 0.5;
                    const canDown = node.scrollTop < min + max - 0.5;
                    if (node === latched) {
                        // Blink can stay on this element even at its edge until the next DOWN.
                        locked = true;
                        up = canUp;
                        down = canDown;
                        break;
                    }
                    up ||= canUp;
                    down ||= canDown;
                }
                // Include this container's own room, but never credit an unreachable
                // ancestor (including Android's separate canScrollVertically fallback).
                if (/^(contain|none)$/.test(style.overscrollBehaviorY)) {
                    blocksRoot = true;
                    break;
                }
            }
            if (!locked && latched !== document) latched = null;
            if (latched === document && !blocksRoot) up = down = false;
            if (selecting) up = down = true;
            const state = [up, down, locked, blocksRoot].join();
            if (state !== previous) {
                previous = state;
                window.RikkaPanelScroll.range(id, up, down, locked, blocksRoot);
            }
        }

        function refresh() {
            if (active?.id !== id) return;
            if (!hit?.isConnected) {
                hit = document.elementFromPoint(px, py);
                selecting = false;
            }
            const next = [];
            for (let node = hit; node; node = node.parentElement) next.push(node);
            if (next.length !== chain.length || next.some((node, i) => node !== chain[i])) {
                for (const node of chain) if (!next.includes(node)) resize.unobserve(node);
                for (const node of next) {
                    if (chain.includes(node)) continue;
                    offsets.set(node, node.scrollTop);
                    resize.observe(node);
                }
                chain = next;
            }
            publish();
        }

        function onScroll(event) {
            if (event.target !== document && !chain.includes(event.target)) return;
            // A previous gesture or layout clamp may have queued a scroll before
            // this DOWN. It cannot latch the new gesture without a new offset.
            const node = event.target === document ? document.scrollingElement : event.target;
            if (!node || offsets.get(node) === node.scrollTop) return;
            offsets.set(node, node.scrollTop);
            latched = event.target;
            publish();
        }

        active = { id, stop() {
            if (frame) cancelAnimationFrame(frame);
            resize.disconnect();
            mutations.disconnect();
            document.removeEventListener('scroll', onScroll, true);
            document.removeEventListener('selectionchange', onSelection);
        }};
        document.addEventListener('selectionchange', onSelection);
        document.addEventListener('scroll', onScroll, {capture: true, passive: true});
        mutations.observe(document.documentElement, {subtree: true, childList: true, characterData: true,
            attributes: true, attributeFilter: ['class', 'style', 'hidden']});
        refresh();
        return true;
    }
    window.__rikkaScroll = {begin, end};
})();
