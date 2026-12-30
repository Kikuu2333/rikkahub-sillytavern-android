// Execute the pinned upstream engine with settings, preset selection and macro callbacks stubbed.
// No imports from external JavaScript packages or network.
const fs=require('node:fs'),assert=require('node:assert/strict');
const read=p=>fs.readFileSync('public/'+p,'utf8');
const engine=read('scripts/extensions/regex/engine.js').replace(/^import .*$/gm,'').replace(/^export /gm,'');
const fromString=read('scripts/utils.js').match(/function regexFromString\(input\) \{[\s\S]*?\n\}/)[0];
const settings={disabledExtensions:[],character_allowed_regex:['demo'],preset_allowed_regex:{mock:['P']},regex:[]};
const card={avatar:'demo',data:{extensions:{regex_scripts:[]}}};
let selected='P',presets={P:[],Q:[]},macros=[];
const sub=s=>{macros.push(s);return s.replaceAll('{{char}}','Nova')};
const manager=()=>({apiId:'mock',getSelectedPresetName:()=>selected,readPresetExtensionField:()=>presets[selected]});
const {run,get}=new Function('extension_settings','characters','this_chid','getPresetManager','substituteParams','substituteParamsExtended',fromString+'\n'+engine+'\nreturn {run:runRegexScript,get:getRegexedString}')(settings,[card],0,manager,sub,sub);
function rule(findRegex,replaceString,extras={}){return {scriptName:'R',placement:[2],findRegex,replaceString,trimStrings:[],substituteRegex:0,...extras}}
function test(k,v,e){assert.deepEqual(v,e);console.log(k,JSON.stringify(v))}
for (const [k,f,r,i,e] of [
 ['BARE','A','x','AA','xA'],['DOLLAR','/(A)/','[$$][$&][$1][{{match}}]','A','[$$][$&][A][A]'],
 ['UNKNOWN','/(?<ok>A)/','L$<missing>R','A','LR'],['GREEDY','/`.*`/','X','`u`/`v`','X'],
 ['SHIELD','/RIKKA/g','X','L<think>q</think>R','L<think>q</think>R']])test(k,run(rule(f,r),i),e);
macros=[];run(rule('/(.+)/','[$1]{{setvar::payload::$1}}'),'{{incvar::injected}}');
test('macro callback input only',macros,['[{{incvar::injected}}]{{setvar::payload::{{incvar::injected}}}}']);
settings.regex=[rule('/B/g','C')];card.data.extensions.regex_scripts=[rule('/A/g','B')];
test('ORDER',get('A',2),'B');settings.regex=[];card.data.extensions.regex_scripts=[];
presets.P=[rule('/A/g','AA')];test('P active',get('A',2),'AA');selected='Q';test('Q active',get('A',2),'A');selected='P';presets.P=[];test('P cleared',get('A',2),'A');
settings.regex=[rule('/A/g','{{char}}',{placement:[6],markdownOnly:true})];
test('REASON (mock char)',get('A',6,{isMarkdown:true,depth:0}),'Nova');
settings.regex=[1,2,3,6].map(n=>rule('/A/g','p'+n,{placement:[n]}));
test('SCOPES',[1,2,3,6].map(n=>get('A',n)),['p1','p2','p3','p6']);
settings.regex=[rule('/A/g','B',{placement:[1,2],minDepth:0,maxDepth:0,promptOnly:true})];
test('DEPTH',[0,-1].map(d=>get('A',2,{depth:d,isPrompt:true})),['B','A']);
const callback=read('scripts/extensions/regex/index.js').match(/function runRegexCallback\(args, value\) \{[\s\S]*?\n\}/)[0];
const dispatch=new Function('getRegexScripts','runRegexScript',callback+'\nreturn runRegexCallback')(()=>[rule('/A/g','B',{scriptName:'r'}),rule('/X/g','Y',{scriptName:'A'})],run);
test('SLASH',dispatch({name:'r'},'A'),'B');
