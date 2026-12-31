// From repository root. Synthetic DOM input controls event ordering only.
// CDP supplies actual browser pan and fling for the positive controls.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const before = process.argv.includes('--before');
const asset = 'app/src/main/assets/st-runtime/panel-scroll.js';
const source = before ? require('node:child_process').execFileSync('git',
    ['show', '0ed698d6ececfa4b0c925ebfab331870d594117a:' + asset], {encoding:'utf8'})
    : require('node:fs').readFileSync(asset, 'utf8');

(async () => {
    const browser = await chromium.launch({executablePath:process.env.CHROMIUM || '/usr/bin/chromium'});
    try {
        console.log(browser.version(), before ? 'R2' : 'R2.1');
        const page = await browser.newPage({viewport:{width:390,height:780}, isMobile:true, hasTouch:true});
        const session = await page.context().newCDPSession(page);
        const touch = (type, y) => session.send('Input.dispatchTouchEvent', {
            type:'touch' + type, touchPoints:y ? [{x:90,y}] : [],
        });
        const load = async (contain, root = '') => {
            await page.goto('about:blank');
            await page.setContent(`<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>html{${root}}body{margin:0;height:400px;overflow:auto;contain:${contain}}</style>
                <div style="height:20000px">drag</div>`);
            await page.evaluate(() => {
                window.states = [];
                window.events = [];
                window.RikkaPanelScroll = {rangeV2(id, seq, start, chain, barrier, selecting, owner) {
                    states.push({id,seq,start,chain,barrier,owner});
                }};
                document.addEventListener('scroll', e => events.push(e.target === document ? 'document' : e.target.tagName), true);
                window.begin = id => __rikkaScroll.begin(id,90/innerWidth,300/innerWidth);
                window.input = (type,y) => {
                    const target = document.querySelector('div');
                    const point = new Touch({identifier:1,target,clientX:90,clientY:y,screenY:y});
                    return target.dispatchEvent(new TouchEvent(type, {bubbles:true, cancelable:true, touches:[point]}));
                };
                window.frames = () => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r)));
            });
            await page.addScriptTag({content:source});
            await page.evaluate(() => begin(1));
        };
        const drag = async () => {
            await touch('Start',300);
            for (const y of [255,210,165,120,75]) await touch('Move',y);
            await page.evaluate(() => frames());
        };
        for (const contain of ['none','layout','paint']) {
            await load(contain);
            await drag();
            const data = await page.evaluate(() => ({
                root:document.scrollingElement.tagName, y:scrollY, body:document.body.scrollTop,
                targets:[...new Set(events)], first:states[0], last:states.at(-1),
            }));
            console.log(contain,JSON.stringify(data));
            const independent = contain !== 'none';
            assert.equal(data.root,'HTML');
            assert.equal(data.y > 0,!independent);
            assert.equal(data.body > 0,independent);
            assert.deepEqual(data.targets,[independent ? 'BODY':'document']);
            assert.equal(data.first.chain, independent && !before ? 2 : 0);
            assert.equal(data.last.owner, independent ? (before ? 0 : 1) : -1);
            await touch('Cancel');
        }

        // Two writes, each in a cancelled MOVE followed by an uncancelled
        // MOVE in the same task. Real queued scroll runs after both listeners.
        await load('none','contain:layout');
        const delayed = await page.evaluate(async () => {
            input('touchstart',300);
            const results = [];
            for (const y of [270,210]) {
                const target = document.querySelector('div');
                target.addEventListener('touchmove', e => {
                    e.preventDefault();
                    document.body.scrollTop += 24;
                }, {once:true,passive:false});
                results.push(input('touchmove',y),input('touchmove',y-25));
                if (events.length !== results.length / 2 - 1) throw Error('scroll delivered too early');
                await frames();
            }
            return {results,events,owner:states.at(-1).owner};
        });
        console.log('RV-01',delayed);
        assert.deepEqual(delayed.results,[false,true,false,true]);
        assert.deepEqual(delayed.events,['BODY','BODY']);
        assert.equal(delayed.owner,before ? 1 : 0);
        await page.evaluate(() => { __rikkaScroll.end(1); begin(2); });
        await drag();
        assert.equal(await page.evaluate(() => states.at(-1).owner),1);
        await touch('Cancel');

        // Actual Chromium fling. Replay only the new DOM input, since another
        // CDP DOWN normally stops the fling before the race can be observed.
        await load('none','contain:layout');
        await touch('Start',300);
        for (const y of [240,180,120,60]) await touch('Move',y);
        await touch('End');
        const overlap = await page.evaluate(async () => {
            __rikkaScroll.end(1);
            begin(2);
            input('touchstart',300);
            window.stopped = new Promise(resolve =>
                document.body.addEventListener('scrollend', () => resolve(true), {once:true}));
            const offsets = [document.body.scrollTop];
            await new Promise((resolve,reject) => {
                const timer = setTimeout(() => reject(Error('insufficient actual fling samples')),3000);
                document.body.addEventListener('scroll', function trace() {
                    const y = document.body.scrollTop;
                    if (y <= offsets.at(-1)) return;
                    offsets.push(y);
                    if (offsets.length < 4) input('touchmove',300 - offsets.length*20);
                    else {
                        document.body.removeEventListener('scroll',trace);
                        clearTimeout(timer);
                        resolve();
                    }
                });
            });
            return {offsets,owners:states.filter(s => s.id === 2).map(s => s.owner)};
        });
        console.log('RV-02',overlap);
        assert.equal(overlap.owners.includes(1),before);
        // A separate document with the same token must still be able to pan.
        const peer = await browser.newPage();
        await peer.setContent('<!doctype html><div style="height:200px;overflow:auto"><p style="height:900px">peer</p></div>');
        await peer.evaluate(() => {
            window.RikkaPanelScroll = {rangeV2(...args) { window.owner = args[6]; }};
        });
        await peer.addScriptTag({content:source});
        await peer.evaluate(() => __rikkaScroll.begin(2,90/innerWidth,150/innerWidth));
        const other = await peer.context().newCDPSession(peer);
        for (const y of [150,120,90,60,30]) {
            await other.send('Input.dispatchTouchEvent', {
                type:y === 150 ? 'touchStart' : 'touchMove',touchPoints:[{x:90,y}],
            });
        }
        await peer.waitForFunction(() => window.owner === 1 && document.querySelector('div').scrollTop > 0);
        await peer.close();
        await page.waitForFunction(() => window.stopped, null, {timeout:5000});
        assert.equal(await page.evaluate(() => states.at(-1).owner),before ? 1 : 0);
        await page.evaluate(() => { __rikkaScroll.end(2); begin(3); });
        await drag();
        assert.equal(await page.evaluate(() => states.at(-1).owner),1);
        await touch('Cancel');
        await load('layout','touch-action:none');
        await page.evaluate(() => {
            document.body.style.overscrollBehaviorY = 'contain';
            begin(2);
        });
        const boundary = await page.evaluate(() => states.at(-1));
        assert.equal(boundary.start,before ? 0 : 3);
        assert.equal(boundary.barrier,!before);
        await drag();
        assert.ok(await page.evaluate(() => document.body.scrollTop > 0 && scrollY === 0));
        await touch('Cancel');
        console.log('PASS controls, independent page, fresh DOWN and body barrier');
    } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exitCode=1; });
