// Test-only counters in Chromium. Run from the repository root, optionally FRAMES=36000.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const asset = 'app/src/main/assets/st-runtime/panel-scroll.js';
const frames = Number(process.env.FRAMES || 600);
const depth = Number(process.env.DEPTH || 64);
const before = process.argv.includes('--before');
const script = before ? require('node:child_process').execFileSync('git',
    ['show', 'ad214142cd15341712805d06e383491a74ae9f2e:' + asset], {encoding:'utf8'})
    : require('node:fs').readFileSync(asset,'utf8');
assert.ok(script.includes('function refresh() {'));
const counted = script.replace('function refresh() {', 'function refresh() { stats.refresh++;');

async function fixture(page) {
    await page.goto('about:blank');
    await page.setContent(`<!doctype html><style>body{margin:0}#box{overflow:auto;height:260px}
        #elsewhere{animation:fade 1s infinite}@keyframes fade{to{opacity:0.5}}</style>
        <div id="box">${'<div>'.repeat(depth)}<div style="height:260px">hit</div>${'</div>'.repeat(depth)}
        <pre id="tail">end</pre></div><div id="elsewhere"></div>`);
    await page.evaluate(() => {
        const s = window.stats = {refresh:0, styles:0, bridge:0, mutations:0, records:0, raf:0,
            pending:0, resizeObserve:0, resizeOff:0, mutationObserve:0, mutationOff:0};
        const style = window.getComputedStyle;
        window.getComputedStyle = (...args) => { s.styles++; return style(...args); };
        window.RikkaPanelScroll = {range(){s.bridge++;}, rangeV2(){s.bridge++;}};
        for (const kind of ['resize','mutation']) {
            const name = kind === 'resize' ? 'ResizeObserver' : 'MutationObserver';
            window[name] = class extends window[name] {
                nodes = new Set();
                constructor(callback) {
                    super((entries, observer) => {
                        if (kind === 'mutation') { s.mutations++; s.records += entries.length; }
                        callback(entries,observer);
                    });
                }
                observe(node,...args) {
                    s[kind+'Observe']++;
                    this.nodes.add(node);
                    super.observe(node,...args);
                }
                unobserve(node) {
                    if (this.nodes.delete(node)) s[kind+'Off']++;
                    super.unobserve(node);
                }
                disconnect() {
                    s[kind+'Off'] += this.nodes.size;
                    this.nodes.clear();
                    super.disconnect();
                }
            };
        }
        const raf = requestAnimationFrame.bind(window), cancel = cancelAnimationFrame.bind(window);
        window.tick = () => new Promise(resolve => raf(resolve));
        const jobs = new Set();
        window.requestAnimationFrame = fn => {
            const id = raf(t => {
                jobs.delete(id);
                s.pending = jobs.size;
                s.raf++;
                fn(t);
            });
            jobs.add(id);
            s.pending = jobs.size;
            return id;
        };
        window.cancelAnimationFrame = id => {
            jobs.delete(id);
            s.pending = jobs.size;
            cancel(id);
        };
    });
    await page.evaluate(counted);
}

async function stress(page) {
    const data = await page.evaluate(async frames => {
        const start = performance.now();
        __rikkaScroll.begin(1,0.1,0.1);
        await tick();
        await tick();
        const init = {...stats};
        const long = 'long text\n'.repeat(2000);
        for (let i=0;i<frames;i++) {
            for (let j=0;j<20;j++) {
                tail.firstChild.data = long + i + '-' + j;
                box.style.opacity = String(1 - j/100);
                box.dataset.pulse = i + '-' + j;
                elsewhere.style.transform = 'translateX(' + j + 'px)';
                elsewhere.dataset.pulse = i + '-' + j;
            }
            await tick();
        }
        await tick();
        await tick();
        const stop = {...stats};
        for (let i=0;i<10;i++) {
            elsewhere.dataset.noise = i;
            await tick();
        }
        const noise = stats.refresh - stop.refresh;
        box.dataset.final = '1';
        tail.firstChild.data = 'short';
        await Promise.resolve();
        __rikkaScroll.end(1);
        const end = {...stats};
        await tick();
        await tick();
        return {frames, ms:Math.round(performance.now()-start), noise, init, stop, end, after:{...stats}};
    }, frames);
    const {init,stop,end,after} = data;
    console.log(JSON.stringify(data));
    assert.equal(data.noise,0);
    assert.equal(stop.resizeObserve,init.resizeObserve);
    assert.equal(stop.mutationObserve,init.mutationObserve);
    assert.equal(stop.refresh - init.refresh,stop.raf - init.raf);
    assert.ok(stop.raf >= frames / 2 && stop.raf <= frames);
    assert.ok(stop.styles - init.styles <= (init.resizeObserve + 1) * stop.raf);
    assert.equal(stop.bridge,1);
    assert.deepEqual(after,end);
    clean(end);
}

function clean(s) {
    assert.equal(s.pending,0);
    assert.equal(s.mutationObserve,s.mutationOff);
    assert.equal(s.resizeObserve,s.resizeOff);
}

(async () => {
    const browser = await chromium.launch({executablePath:process.env.CHROMIUM || '/usr/bin/chromium'});
    try {
        console.log(browser.version(),before?'R1':'R2',{depth,frames});
        const pages = [await browser.newPage(),await browser.newPage()];
        for (const page of pages) await fixture(page);
        await Promise.all(pages.map(stress));
        // Equal tokens in separate documents. Alternate repeated starts, queued
        // invalidations, stale end, detach-equivalent stop, navigation and rebind.
        for (let pass=0;pass<2;pass++) {
            if (pass) for (const page of pages) await fixture(page);
            for (let batch=0;batch<10;batch++) {
                for (const page of pages) {
                    clean(await page.evaluate(async batch => {
                        for (let i=0;i<50;i++) {
                            const id = batch*50+i+2;
                            __rikkaScroll.begin(id,0.1,0.1);
                            __rikkaScroll.end(id-1);
                            tail.firstChild.data = String(i);
                            await Promise.resolve();
                            __rikkaScroll.end(id);
                        }
                        return {...stats};
                    },batch));
                }
            }
            for (const page of pages) console.log('cycles',pass,await page.evaluate(() => stats));
        }
        console.log('PASS observer cleanup and rebind');
    } finally {
        await browser.close();
    }
})().catch(e => { console.error(e); process.exitCode = 1; });
