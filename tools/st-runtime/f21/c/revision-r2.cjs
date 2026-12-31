// Run from repository root. --before always reads the immutable R1 asset.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const asset = 'app/src/main/assets/st-runtime/panel-scroll.js';
const before = process.argv.includes('--before');
const source = before ? require('node:child_process').execFileSync('git',
    ['show', 'ad214142cd15341712805d06e383491a74ae9f2e:' + asset], { encoding: 'utf8' })
    : require('node:fs').readFileSync(asset, 'utf8');

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try {
        console.log(browser.version(), before ? 'R1' : 'R2');
        const page = await browser.newPage({viewport: {width: 390, height: 780},
            hasTouch: true, isMobile: true, deviceScaleFactor: 3});
        const session = await page.context().newCDPSession(page);
        const touch = (type, y) => session.send('Input.dispatchTouchEvent', {
            type: 'touch' + type, touchPoints: y ? [{x: 90, y}] : [],
        });
        const frames = () => page.evaluate(() => new Promise(r =>
            requestAnimationFrame(() => requestAnimationFrame(() => r()))));
        let token = 0;
        const begin = (x = 90, y = 165) => page.evaluate(([id, x, y]) =>
            window.__rikkaScroll.begin(id, x / visualViewport.width, y / visualViewport.width),
            [++token, x, y]);
        const load = async (css, child = '', height = 700, top = 0, parent = '') => {
            await page.goto('about:blank');
            await page.setContent(`<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>body{margin:0}#box[data-locked=true],#box.locked,#box[aria-busy=true]{overscroll-behavior-y:contain}</style>
                <div id="outer" style="height:360px;overflow:auto;${parent}">
                <div id="box" style="height:320px;overflow:auto;${css}">
                <div id="leaf" style="height:${height}px;${child}">text</div></div>
                <div style="height:900px"></div></div><div style="height:1600px"></div>`);
            await page.evaluate(top => {
                box.scrollTop = top;
                window.reports = [];
                window.events = [];
                for (const name of ['pointerdown','touchstart','pointermove','pointercancel','touchmove','scroll']) {
                    document.addEventListener(name, e => events.push([name,e.target.id,box.scrollTop]),
                        {capture:true, passive:true});
                }
                window.RikkaPanelScroll = {
                    range: (id, up, down, locked, barrier) => reports.push({id, up, down, locked, barrier}),
                    rangeV2: (id, seq, start, chain, barrier, selecting, owner, room, dir) =>
                        reports.push({id, seq, start, chain, barrier, selecting, owner, room, dir}),
                };
            }, top);
            await page.addScriptTag({content:source});
            await frames();
            await begin();
        };
        const read = () => page.evaluate(() => ({inner:box.scrollTop, outer:outer.scrollTop, root:scrollY,
            state:reports.at(-1)}));
        const swipe = async dir => {
            await touch('Start',165);
            for (let i = 1; i <= 5; ++i) await touch('Move',165 - dir * i * 20);
            await frames();
        };
        for (const [css, allowed] of [['pan-up',-1], ['pan-down',1]]) {
            for (const dir of [1,-1]) {
                await load('', 'touch-action:' + css, 700, 180);
                await swipe(dir);
                const a = await read();
                console.log(css, dir, a.inner, a.state);
                assert.equal(a.outer + a.root, 0);
                assert.equal(Math.sign(a.inner - 180), allowed === dir ? dir : 0);
                if (before) assert.ok(a.state.down && a.state.up && !a.state.barrier);
                else assert.equal(a.state.start, allowed === 1 ? 2 : 1);
                for (let i = 4; i >= 0; --i) await touch('Move',165 - dir * i * 20);
                await frames();
                const b = await read();
                assert.equal(Math.sign(b.inner - a.inner), allowed === dir ? -dir : 0);
                await touch('Cancel');
            }
        }
        for (const [overflow, behavior, height] of [
            ['hidden','contain',700], ['hidden','none',700], ['hidden','auto',700],
            ['clip','contain',700], ['auto','contain',200], ['hidden','contain',200],
        ]) {
            await load(`overflow:${overflow};overscroll-behavior-y:${behavior}`, '', height, 45);
            const initial = await read();
            await swipe(1);
            const a = await read();
            console.log(overflow, behavior, height, initial.state, a.inner, a.outer, a.root);
            assert.equal(a.inner, initial.inner);
            assert.equal(a.root, 0);
            const blocked = overflow !== 'clip' && behavior !== 'auto';
            assert.equal(a.outer === 0, blocked);
            assert.equal(initial.state.barrier, blocked && !(before && overflow === 'hidden'));
            if (!before) assert.equal(initial.state.chain, blocked ? 0 : 2);
            await touch('Cancel');
        }
        await load('');
        await touch('Start',165);
        await page.evaluate(() => { box.scrollTop = 380; });
        await frames();
        const a = await read();
        console.log('stationary script scroll', a);
        assert.equal(a.inner,380);
        assert.equal(before ? a.state.locked : !!a.state.owner, before);
        for (let y=145; y>=45; y-=20) await touch('Move',y);
        await frames();
        assert.ok((await read()).outer > 0);
        await touch('Cancel');
        console.log('PASS controls');
        if (before) return;
        const state = () => page.evaluate(() => reports.at(-1));
        for (const [box, leaf, expected, dir] of [
            ['pan-y','pan-up',1,-1], ['pan-up','pan-down',0,1],
            ['pan-x pan-down pinch-zoom','auto',2,1], ['auto','pan-left pan-up',1,1],
            ['manipulation','pan-y pinch-zoom',3,1], ['auto','pan-x',0,-1],
            ['auto','pan-right pinch-zoom',0,1], ['auto','pinch-zoom',0,-1],
        ]) {
            await load('touch-action:' + box, 'touch-action:' + leaf, 700, 180,'touch-action:none');
            await swipe(dir);
            const result = await read();
            assert.equal(result.state.start, expected, box + ' / ' + leaf);
            assert.equal(Math.sign(result.inner - 180), expected & (dir > 0 ? 2 : 1) ? dir : 0);
            assert.equal(result.outer + result.root, 0);
            await touch('Cancel');
        }
        await load('', 'touch-action:pan-up', 700, 180);
        await touch('Start',165);
        await page.evaluate(() => { leaf.style.touchAction = 'pan-down'; });
        for (let y=145; y>=45; y-=20) await touch('Move',y);
        await frames();
        assert.equal((await state()).start,1);
        assert.equal((await read()).inner,180);
        await touch('Cancel');
        await begin();
        await swipe(1);
        assert.equal((await state()).start,2);
        assert.ok((await read()).inner > 180);
        await touch('Cancel');
        // DOM touchstart can precede the asynchronous native begin.
        await page.evaluate(id => __rikkaScroll.end(id), token);
        await touch('Start',165);
        await page.evaluate(() => { leaf.style.touchAction = 'none'; });
        await begin();
        assert.equal((await state()).start,2);
        await touch('Cancel');
        console.log('PASS combinations, intersection, frozen permission in both delivery orders');

        await load('', '', 700, 180);
        await touch('Start',165);
        for (const op of ['instant','smooth']) {
            await page.evaluate(behavior => box.scrollTo({top:behavior === 'instant' ? 300 : 210,behavior}),op);
            await page.waitForFunction(top => box.scrollTop === top, op === 'instant' ? 300 : 210);
            await frames();
            assert.equal((await state()).owner,0);
        }
        await page.evaluate(() => { leaf.style.height='400px'; });
        await frames();
        assert.equal((await read()).inner,80);
        assert.equal((await state()).owner,0);
        await page.evaluate(() => { leaf.style.height='700px'; });
        await frames();
        assert.equal((await state()).owner,0);
        await touch('Cancel');

        // A real vertical contact but default handling intercepted by the fixture.
        // Move a non-first ancestor, then the first box in the wrong direction.
        await load('', '', 700, 180);
        await page.evaluate(() => {
            document.addEventListener('touchmove',e => {
                e.preventDefault();
                outer.scrollTo(0,outer.scrollTop + 2);
                box.scrollTop -= 4;
            },{passive:false});
        });
        await swipe(1);
        const opposite = await read();
        assert.ok(opposite.outer > 0 && opposite.inner < 180);
        assert.equal(opposite.state.owner,0);
        await touch('Cancel');

        // Only one matching script displacement in a series of valid MOVE events.
        await load('', '', 700, 180);
        await page.evaluate(() => {
            let once = true;
            document.addEventListener('touchmove',e => {
                e.preventDefault();
                if (once) box.scrollTo(0,380);
                once = false;
            },{passive:false});
        });
        await swipe(1);
        assert.equal((await read()).inner,380);
        assert.equal((await state()).owner,0);
        await touch('Cancel');

        // Author and native scroll race. Capture the observation, not an invented source.
        await load('');
        await page.evaluate(() => document.addEventListener('touchmove',() => {
            outer.scrollTo(0,4);
            box.scrollTop += 2;
        }, {once:true, passive:true}));
        await swipe(1);
        const race = await read();
        console.log('race',race);
        assert.ok(race.inner > 2 && race.outer >= 4);
        assert.equal(race.state.owner,1);
        await page.evaluate(() => outer.scrollTo(0,540));
        await frames();
        assert.equal((await state()).room,3);
        assert.equal((await state()).owner,1);
        await touch('Cancel');
        await begin();
        assert.equal((await state()).owner,0);
        // New DOWN overlaps actual post-UP animation. Host begin precedes Blink DOWN.
        await load('', '', 4800);
        await begin(90,260);
        await touch('Start',260);
        for (const y of [210,160,110,60]) await touch('Move',y);
        await touch('End');
        await begin();
        const prior = (await read()).inner;
        await page.waitForFunction(y => box.scrollTop > y, prior, {timeout:3000});
        await frames();
        const overlap = await read();
        console.log('post-UP displacement',prior,overlap.inner);
        assert.equal(overlap.state.owner,0);
        await touch('Start',165);
        await frames();
        assert.equal((await state()).owner,0);
        await touch('Cancel');
        console.log('PASS programmatic, clamp, growth, competing sources and new DOWN');

        // Repeated same-direction script writes with cancelled default movement.
        await load('');
        await page.evaluate(() => document.addEventListener('touchmove',e => {
            e.preventDefault();
            box.scrollTop += 10;
        }, {passive:false}));
        await swipe(1);
        assert.ok((await read()).inner >= 20);
        assert.equal((await state()).owner,0);
        await touch('Cancel');

        // Mid-gesture loss of the current owner's range must revoke exclusion.
        await load('');
        await swipe(1);
        assert.equal((await state()).owner,1);
        await page.evaluate(() => { leaf.style.height = '320px'; });
        await frames();
        assert.equal((await state()).owner,0);
        assert.equal((await state()).chain,2);
        await touch('Cancel');

        // Nested CSS: hidden between an actual scroller and a reachable outer.
        await load('overflow:hidden;overscroll-behavior-y:contain');
        await page.evaluate(() => {
            leaf.style.cssText = 'height:300px;overflow:auto';
            leaf.innerHTML = '<div style="height:360px"></div>';
        });
        await frames();
        await begin();
        assert.equal((await state()).chain,2);
        assert.equal((await state()).barrier,true);
        await swipe(1);
        assert.deepEqual(await page.evaluate(() => [leaf.scrollTop,box.scrollTop,outer.scrollTop,scrollY]),
            [60,0,0,0]);
        assert.equal((await state()).owner,1);
        assert.equal((await state()).room,1);
        await touch('Move',45);
        await frames();
        assert.equal((await read()).outer,0);
        await touch('Move',105);
        await frames();
        assert.ok(await page.evaluate(() => leaf.scrollTop < 60));
        await touch('Cancel');
        // Zero-range auto restores pan on this axis, even with a restrictive
        // ancestor. Chromium treats hidden differently: verify both actual paths.
        for (const overflow of ['auto','hidden']) {
            await load('overflow:' + overflow, '', 200, 0,'touch-action:none');
            await swipe(1);
            const actual = await read();
            console.log('ancestor none across',overflow,actual);
            assert.equal(actual.state.start, overflow === 'auto' ? 3 : 0);
            assert.equal(actual.outer > 0, overflow === 'auto');
            await touch('Cancel');
        }
        await load('', '', 700, 180);
        await page.evaluate(() => {
            leaf.innerHTML = '<span style="touch-action:none">inline</span>';
            leaf.style.paddingTop = '180px';
        });
        assert.equal(await page.evaluate(() => document.elementFromPoint(10,5).tagName),'SPAN');
        await begin(10,5);
        assert.equal((await state()).start,3);
        console.log('PASS cancelled defaults, target loss, nested barrier, permission cutoff');

        await load('', '', 200);
        const mutate = async (fn, barrier, chain) => {
            await page.evaluate(fn);
            await frames();
            const s = await state();
            assert.deepEqual([s.barrier,s.chain,s.start],[barrier,chain,3]);
        };
        await mutate(() => { box.dataset.locked = 'true'; },true,0);
        await mutate(() => { delete box.dataset.locked; },false,2);
        await mutate(() => { box.className = 'locked'; },true,0);
        await mutate(() => { box.className = ''; },false,2);
        await mutate(() => box.setAttribute('aria-busy','true'),true,0);
        await mutate(() => { box.style.overflow='clip'; },false,2);
        await mutate(() => { box.style.overflow='hidden'; },true,0);
        await mutate(() => { box.hidden=true; },false,2);
        await mutate(() => { outer.outerHTML='<div id="newBox" style="height:300px;overflow:auto;overscroll-behavior:contain;touch-action:none"></div>'; },true,0);
        await begin();
        assert.equal((await state()).start,0);
        await load('', '', 200);
        await frames();
        await page.evaluate(() => {
            document.styleSheets[0].insertRule('#box{overscroll-behavior-y:contain;touch-action:none}');
        });
        await frames();
        assert.equal((await state()).start,3);
        await mutate(() => { leaf.dataset.tick='1'; },true,0);
        await begin();
        assert.equal((await state()).start,0);
        await page.evaluate(() => {
            const s = new CSSStyleSheet();
            document.adoptedStyleSheets = [s];
            s.replaceSync('#box{overscroll-behavior:auto!important;touch-action:pan-down!important}');
        });
        await begin();
        assert.deepEqual([(await state()).start,(await state()).barrier],[2,false]);
        console.log('PASS dynamic attributes, replacement, insertRule and replaceSync');

        for (const [dir,text] of [['ltr','abc def'],['rtl','مرحبا שלום'],['ltr','中文 abc\n第二行 xyz'],
            ['rtl','אבג 123 abc\nשלום XYZ'], ['ltr','אבג English مرحبا']]) {
            await load('');
            const points = await page.evaluate(([dir,text]) => {
                leaf.style.cssText = 'white-space:pre-wrap;font:20px/36px sans-serif;padding:32px';
                leaf.dir = dir;
                leaf.textContent = text;
                const range = document.createRange();
                range.selectNodeContents(leaf);
                const selection = getSelection();
                selection.removeAllRanges();
                selection.addRange(range);
                return [0,text.length].map(i => {
                    const point = document.createRange();
                    point.setStart(leaf.firstChild,i);
                    point.collapse(true);
                    const r = point.getBoundingClientRect();
                    return [r.x, r.bottom + 8];
                });
            }, [dir,text]);
            for (const point of points) {
                await begin(...point);
                assert.ok((await state()).selecting, JSON.stringify([dir,text,point]));
            }
            await begin(150,200);
            assert.ok(!(await state()).selecting);
            await begin(...points[0]);
            await page.evaluate(() => getSelection().collapseToStart());
            await frames();
            assert.ok(!(await state()).selecting);
        }
        await load('');
        await session.send('Emulation.setPageScaleFactor',{pageScaleFactor:2});
        await frames();
        const anchor = await page.evaluate(() => {
            leaf.style.cssText = 'font:20px/32px sans-serif;padding:20px';
            leaf.textContent = 'hello';
            const range = document.createRange();
            range.selectNodeContents(leaf.firstChild);
            getSelection().removeAllRanges();
            getSelection().addRange(range);
            range.collapse(true);
            const r = range.getBoundingClientRect();
            // Restore a noncollapsed selection without changing the anchor.
            getSelection().selectAllChildren(leaf);
            return [r.x,r.bottom,visualViewport.scale];
        });
        assert.equal(anchor[2],2);
        await begin(anchor[0],anchor[1]+10);
        assert.ok((await state()).selecting);
        await begin(anchor[0],anchor[1]+30);
        assert.ok(!(await state()).selecting);
        console.log('PASS LTR, RTL, multiline, Chinese/English, bidi, both ends, collapse and 2x zoom');

    } finally {
        await browser.close();
    }
})().catch(e => { console.error(e); process.exitCode = 1; });
