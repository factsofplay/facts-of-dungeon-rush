import re,sys,os
HERE=os.path.dirname(os.path.abspath(__file__))
APP=os.path.join(HERE,'..','..','app','src','main','java')
S={}
ns={'S':S}
src=''
for f in ('strings_a.py','strings_b.py','strings_c.py'):
    src+=open(os.path.join(HERE,f),encoding='utf8').read()+'\n'
# k() defined in part a; run all in one namespace
exec(src, ns)
S=ns['S']
# placeholder check
bad=0
for key,v in S.items():
    ph=sorted(set(re.findall(r'\{\d\}',v[0])))
    for i,t in enumerate(v):
        if sorted(set(re.findall(r'\{\d\}',t)))!=ph: print('PH',key,i,t); bad+=1
        if not t.strip(): print('EMPTY',key,i); bad+=1
# keys used in code
code=''
for root,_,fs in os.walk(APP):
    for f in fs:
        if f.endswith('.java') and f!='Strings.java': code+=open(os.path.join(root,f),encoding='utf8').read()
used=set(re.findall(r'T\.(?:t|m|en)\(\s*"([a-z0-9_.]+)"',code))
used|=set(re.findall(r'"((?:tab|head|auto|last|cape|note|pick|own|tour|tip|slot|setup|loot)\.[a-zA-Z0-9_.]+)"',code))
dyn={'slot.'+s for s in 'WEAPON HELMET GLOVES WINGS OFFHAND NECKLACE RING CLOAK'.split()}
dyn|={'tip.'+s for s in 'pick profile list clan cape mastery'.split()}
dyn|={'tour.p%d.title'%i for i in range(5)}
dyn|={'tour.f.'+s for s in 'pick auto gear pets mastery pvp cape clan'.split()}|{'tour.f.'+s+'.d' for s in 'pick auto gear pets mastery pvp cape clan'.split()}
dyn|={'tour.perm.'+s for s in 'overlay capture usage acc'.split()}|{'tour.perm.'+s+'.d' for s in 'overlay capture usage acc'.split()}
need=(used|dyn)
need={x for x in need if not x.endswith('.') and x not in ('tour.f.','tour.perm.','tour.p')}
missing=sorted(need-set(S)); unused=sorted(set(S)-need)
print('keys',len(S),'missing',missing); print('unused',unused)
if bad or missing: sys.exit(1)
def j(s): return '"'+s.replace('\\','\\\\').replace('"','\\"')+'"'
out=['package com.factsofplay.dungeonrush.engine;','','/** Generated from tools/texts/strings_*.py (gen_strings.py): edit those, not this file. Columns: key, then T.CODES order. */',
     'final class Strings {','    private Strings() { }','','    static final String[][] ROWS = {']
for key,v in S.items():
    out.append('        {'+', '.join(j(x) for x in [key]+v)+'},')
out+=['    };','}','']
open(os.path.join(APP,'com','factsofplay','dungeonrush','engine','Strings.java'),'w',encoding='utf8').write('\n'.join(out))
print('written')
