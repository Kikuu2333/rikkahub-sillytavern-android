// Use the shipped WebChat helper body unchanged. The bridge returns the same shapes as WebChatSurface.
const fs=require('fs'),assert=require('node:assert/strict');
const source=fs.readFileSync('app/src/main/assets/webui/app.js','utf8');
const body=source.slice(source.indexOf('    formatAsTavernRegexedString: function (text, source'),source.indexOf('    sendMessage: function (text)',source.indexOf('    formatAsTavernRegexedString: function (text, source')));
const buckets={global:[],character:[],preset:[]};
const api={getTavernRegexes:({type})=>buckets[type]};
const format=Function('tavernApi','return ({'+body+'}).formatAsTavernRegexedString')(api);
function test(k,expected){
 const actual=format('A','ai_output','display',{depth:0});
 assert.equal(actual,expected);console.log(k,JSON.stringify(actual))
}
buckets.global=[{find_regex:'/A/g',replace_string:'X',enabled:true,source:{ai_output:true},destination:{display:true}}];
test('slash literal', 'A');
buckets.global[0].find_regex='A';
test('bare control','X');
buckets.global=[];
buckets.preset=[{scriptName:'r',findRegex:'/A/g',replaceString:'X',disabled:true,placement:[6],promptOnly:true}];
test('raw disabled preset wrong placement','undefinedAundefined');
buckets.preset=[];buckets.character=[{enabled:true,find_regex:'A',replace_string:'AA'}];
buckets.global=[{enabled:true,find_regex:'A',replace_string:'AA'}];
test('two distinct owners','AAAA');
