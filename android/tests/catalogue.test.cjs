const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// Simulate the site controls with local, fictional titles. No network or site account required.
const script = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/catalogue.js'), 'utf8');
function fixture() {
    let state = {card:0, play:0, videos:[], location:{origin:'https://net11.cc',pathname:'/home'}};
    const visible = {getClientRects:()=>[{}]};
    const image = {src:'https://imgcdn.kim/poster/341/42.jpg', alt:'Mountain',
        closest:selector=>selector==='a.slider-refocus'?{click:()=>state.card++}:null};
    const row = {querySelector:()=>({innerText:'Nature'}),querySelectorAll:()=>[image]};
    const button = {...visible,innerText:'Play',click:()=>state.play++};
    const dialog = {...visible,querySelectorAll:()=>[image],querySelector:key=>({
        'h3 strong':{innerText:'Mountain'},'.preview-modal-synopsis':{innerText:'A sunrise'},
        '.modal-main-play button':button
    })[key]};
    const document = {title:'Home',querySelector:key=>key.includes('.detail-modal')?dialog:null,
        querySelectorAll:key=>key==='video'?state.videos:[row]};
    const read = vm.runInNewContext(script,{location:state.location,document});
    state.read=(id='',play=false,stage='catalogue')=>read('/home',id,play,stage);
    state.video=src=>({...visible,currentSrc:src});
    return state;
}

test('browse and inspect the selected poster without playing',()=>{
    const s=fixture();
    assert.equal(s.read().rows[0].cards[0].id,'42');
    assert.equal(s.read('99'),null);
    assert.equal(s.card,0);
    assert.equal(s.read('42').stage,'details');
    assert.equal(s.read('42',false,'details').title,'Mountain');
    assert.equal(s.read('99',true,'details'),null);
    assert.equal(s.play,0);
});
test('verification and foreign pages stop before any clicks',()=>{
    const s=fixture();
    s.location.pathname='/verify2';
    assert.ok(s.read('42',true).verify);
    s.location.origin='https://other.invalid';
    assert.ok(s.read('42',true).unavailable);
    assert.equal(s.card+s.play,0);
});
test('only a single portable video is handed off after a Play request',()=>{
    const s=fixture();
    assert.equal(s.read('42',true,'details').stage,'playing');
    assert.equal(s.play,1);
    const source='https://net11.cc/sample/clip.m3u8';
    s.videos=[s.video(source)];
    assert.equal(s.read('42',true,'playing').source,source);
    s.videos.push(s.video(source));
    assert.equal(s.read('42',true,'playing'),null);
    s.videos=[s.video('blob:https://net11.cc/test')];
    assert.ok(s.read('42',true,'playing').unavailable);
    s.videos=[{...s.video(source),mediaKeys:{}}];
    assert.ok(s.read('42',true,'playing').unavailable);
});
