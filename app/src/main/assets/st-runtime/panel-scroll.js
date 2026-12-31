// Inline Android host calls begin once per finger DOWN. Never cancel or synthesize DOM input.
(() => {
    let active;
    function end(id) {
        if (active?.id !== id) return;
        active.stop();
        active = null;
    }

    function begin(id, x, y) {
        if (active) end(active.id);
        // Both screen coordinates are fractions of WebView width (same scale on both axes).
        const width = window.visualViewport?.width || innerWidth;
        const hit = document.elementFromPoint(x * width, y * width);
        let latched = null;
        let previous = '';
        let selecting = false;
        let chain = [];
        const resize = new ResizeObserver(publish);
        const mutations = new MutationObserver(records => {
            if (records.some(record => record.type === 'childList')) refresh();
            else if (records.some(record => chain.includes(record.target))) publish();
        });

        function onSelection() {
            const selection = document.getSelection();
            selecting = !!hit && !!selection && !selection.isCollapsed && selection.containsNode(hit, true);
            publish();
        }

        function range(node) {
            if (!node?.isConnected || node === document) return null;
            const style = getComputedStyle(node);
            if (!/^(auto|scroll|overlay)$/.test(style.overflowY)) return null;
            const max = node.scrollHeight - node.clientHeight;
            if (max <= 0) return null;
            const min = style.flexDirection === 'column-reverse' ? -max : 0;
            return { up: node.scrollTop > min + 0.5, down: node.scrollTop < min + max - 0.5 };
        }

        function publish() {
            if (active?.id !== id) return;
            const locked = range(latched);
            if (!locked && latched !== document) latched = null;
            let up = selecting || !!locked?.up;
            let down = selecting || !!locked?.down;
            if (!latched) {
                for (const node of chain) {
                    const room = range(node);
                    if (room?.up) up = true;
                    if (room?.down) down = true;
                }
            }
            const inner = !!locked;
            const state = [up, down, inner].join();
            if (state !== previous) {
                previous = state;
                window.RikkaPanelScroll.range(id, up, down, inner);
            }
        }

        function refresh() {
            if (active?.id !== id) return;
            chain = [];
            resize.disconnect();
            for (let node = hit; node?.isConnected && node !== document.scrollingElement;
                 node = node.parentElement) {
                chain.push(node);
                resize.observe(node);
            }
            if (latched !== document && !chain.includes(latched)) latched = null;
            if (!chain.length) selecting = false;
            publish();
        }

        function onScroll(event) {
            // Blink can keep scrolling the same element all the way to the edge. A new DOWN
            // at that edge can instead chain to an ancestor, including the root document.
            if (event.target !== document && !chain.includes(event.target)) return;
            latched = event.target;
            publish();
        }

        active = { id, stop() {
            resize.disconnect();
            mutations.disconnect();
            document.removeEventListener('scroll', onScroll, true);
            document.removeEventListener('selectionchange', onSelection);
        }};
        document.addEventListener('selectionchange', onSelection);
        document.addEventListener('scroll', onScroll, {capture: true, passive: true});
        mutations.observe(document.documentElement, {subtree: true, childList: true,
            attributes: true, attributeFilter: ['class', 'style', 'hidden']});
        refresh();
        return true;
    }
    window.__rikkaScroll = {begin, end};
})();
