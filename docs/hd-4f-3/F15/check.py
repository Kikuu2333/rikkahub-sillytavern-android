"""Verify the decisive observations in a fresh capture or bundled outputs."""
from pathlib import Path
import sys
p=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parent
for name,markers in {
'jvm.txt':['F15 P1 [A, AA, null, 0, 1, AA]','F15 P2 [1, 0]','F15 P3 [2, 0]','F15 P4 true','F15 P5 [a, b, c]','F15 ORDER C','F15 REASON [{{char}}, Nova]','F15 UNKNOWN THREW IllegalArgumentException','F15 SHIELD L<NUL>__X_THINK_SHIELD_0__<NUL>R','F15 REPLAY [X1, X1X2, 2]','F15 PARTIAL [IllegalArgumentException, 1]','F15 PARTIAL [IllegalArgumentException, 2]','F15 DEPTH [B, A]','F15 SLASH [, [true, false], true, true]','OK (27 tests)'],
'upstream.txt':['UNKNOWN "LR"','SLASH "B"','ORDER "B"','Q active "A"','DEPTH ["B","A"]'],
'web.txt':['raw disabled preset wrong placement "undefinedAundefined"','slash literal "A"'],
'extra.txt':['draft for impersonate role=ASSISTANT output=B','same UUID unchanged finish + request + display x3 hits=1','single capture set/read PASS','dual rule x3 no write PASS','preset bound-off, bound-on, unbound-on, alias-raw-bound-no-folder=[A, AA, AA, AA]']
}.items():
 lines=(p/name).read_text().splitlines()
 for m in markers:
  if m not in lines:raise ValueError((name,m))
 print(name,len(markers),'matched')
