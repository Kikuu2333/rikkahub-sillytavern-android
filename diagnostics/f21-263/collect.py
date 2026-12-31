"""F21 offline collector. No logcat clear, disk dump, network or app data reads."""
import re,sys,subprocess,datetime,pathlib
stamp=r'\[(\d\d-\d\d \d\d:\d\d:\d\d\.\d{3})\]\[(?:info|debug)\] '
card=r'(?:\[panel\] )?\[F21\] [AB] \d{1,6} (?:OPEN|READ|STOP|GROW|FOLD|WAIT|IMG|FONT|IMGERR|FONTERR|LONG|SHORT|PAD|DONE|ERR) -?\d+(?:,-?\d+){5}'
life=r'\[P2F\] g=\d+ n=\d+ p=-?\d+ req=\d+ (?:id=\d+ )?(?:create inline=(?:true|false)|height=\d+|park|take|attach|detach|evict|release|mount|acquire|grant|enqueue|reload|slotGranted=(?:true|false) hibernated=(?:true|false))'
dom=r'\[P2D\] id=[0-9/]+ \[injectedCss,vhCss,dpr,inner,root,width,rootScroll,docScroll,client\]=(?:null|\[[\d., -]+\])'
native=r'\[P2B\] \[P2D\] id=[0-9/]+ mode=(?:fullscreen|inline) '
field=r'(?:density|windowDp|raw|limitDp|restored|ownerMatch|owner|gen|reportedDp|capped|h|reqDp|boxPx|slotPx|framePx|webPx|rectPx|alpha|hw|layer)=(?:true|false|fill|none|[-0-9.,/#x ]+)(?= |$)'
def clean(line):
 line=line.strip()
 match=re.match(stamp,line)
 if not match:return
 s=line[match.end():]
 if any(re.fullmatch(k,s) for k in [card,life,dom,r'\[panel\] (?:\[panel\] )?height=\d+']):
  return match[1]+' '+s
 prefix=re.match(native,s)
 if prefix:
  return match[1]+' '+prefix[0]+' '.join(i.strip() for i in re.findall(field,s[prefix.end():]))
def run():
 live=len(sys.argv)==1
 proc=None
 if live:
  # Start at the device clock so no previous log buffer is dumped.
  now=subprocess.check_output(['adb','shell','date','+%s.000'],text=True).strip()
  assert re.fullmatch(r'\d+\.000',now)
  proc=subprocess.Popen(['adb','logcat','-v','raw','-T',now,'TavernRuntime:D','*:S'],stdout=subprocess.PIPE,text=True,encoding='utf-8',errors='replace')
  source=proc.stdout
 else:source=open(sys.argv[1],encoding='utf-8',errors='replace')
 dest=pathlib.Path('F21-'+datetime.datetime.now().strftime('%Y%m%d-%H%M%S')+'.txt')
 print(dest,' | Ctrl+C to finish' if live else '')
 n=0
 try:
  with dest.open('x',encoding='utf-8') as out:
   for line in source:
    safe=clean(line)
    if safe:
     print(safe,file=out,flush=True)
     if '[F21]' in safe:
      n+=1
      if n==1: print('F21 detected')
 except KeyboardInterrupt: pass
 finally:
  if proc and proc.poll() is None:proc.terminate();proc.wait()
  source.close()
 print('F21 events',n)
 if not n:raise SystemExit('No F21 events. Check connection and test in a fresh F21 chat.')

def stats():
 # Save only numeric summaries. No raw dumpsys output, frame reset or device IDs.
 package='me.rerere.rikkahub.huadeng.debug'
 def query(*args):
  return subprocess.check_output(['adb','shell',*args],encoding='utf-8',errors='replace',timeout=20)
 def number(text,pattern):
  m=re.search(pattern,text,re.M)
  return m[1] if m else 'NA'
 version=number(query('dumpsys','package',package),r'^\s*versionCode=(\d+)')
 if version not in ('262','263'):raise SystemExit('Expected installed 262 or 263')
 gfx=query('dumpsys','gfxinfo',package)
 mem=query('dumpsys','meminfo',package)
 cpu=query('dumpsys','cpuinfo')
 fields=dict(version=version,
  frames=number(gfx,r'^\s*Total frames rendered:\s*(\d+)'),
  janky=number(gfx,r'^\s*Janky frames:\s*(\d+)'),
  p95_ms=number(gfx,r'^\s*95th percentile:\s*(\d+)ms'),
  pss_kb=number(mem,r'TOTAL PSS:\s*(\d+)'),
  cpu_percent=number(cpu,r'^\s*([0-9.]+)%\s+\d+/'+re.escape(package)+':'))
 line=datetime.datetime.now().isoformat(timespec='seconds')+' '+' '.join(f'{k}={v}' for k,v in fields.items())
 print(line)
 with open('F21-stats.txt','a',encoding='utf-8') as out:print(line,file=out)

if __name__=='__main__':
 if sys.argv[1:]==['--stats']:stats()
 else:run()
