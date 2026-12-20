import glob
import xml.etree.ElementTree as ET

files = sorted(glob.glob('**/build/test-results/testDebugUnitTest/TEST-*.xml', recursive=True))
roots = [ET.parse(f).getroot() for f in files]
assert roots
print("U31 totals", {k: sum(int(r.get(k,0)) for r in roots) for k in ('tests','skipped','failures','errors')})
for r in roots:
    for t in r.findall('testcase'):
        for status in ('failure', 'error', 'skipped'):
            e = t.find(status)
            if e is not None:
                loc = next((l.strip() for l in (e.text or '').splitlines() if 'Test.kt:' in l), '')
                print('U31', status, t.get('classname'), t.get('name'), e.get('message','').replace('\n',' ')[:260], loc)
