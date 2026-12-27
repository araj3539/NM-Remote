const test=require('node:test');
const assert=require('node:assert/strict');
const vm=require('node:vm');
const fs=require('node:fs');
const path=require('node:path');
const script=fs.readFileSync(path.join(__dirname,'../app/src/main/assets/mov.js'),'utf8');

function page(url,one={},many={}) {
    const document={querySelector:k=>one[k],querySelectorAll:k=>many[k]||[]};
    const location=new URL(url,'https://netmirror.mov');
    const read=vm.runInNewContext(script,{document,location});
    return request=>read({path:location.pathname+location.search,...request},15);
}
const frame={getClientRects:()=>[{}]};
const title={innerText:'Forest'};
const card={innerText:'Forest\n2026',querySelector:k=>({'.textBlock .title':title,'.date':{innerText:'2026'},
    img:{src:'https://pacdn.aoneroom.com/image/forest.jpg'}})[k]};
test('Home rows use titles and years instead of category navigation',()=>{
    const row={querySelector:()=>({innerText:'Trending Now - NetMirror'}),querySelectorAll:()=>[card]};
    const read=page('/',{},{'.carouselSection':[row],'.carouselSection .carouselItem':[card]});
    const result=read({mode:'list',scroll:9});
    assert.equal(result.rows[0].name,'Trending Now');
    assert.equal(result.rows[0].cards[0].title,'Forest');
    assert.equal(result.rows[0].cards[0].year,'2026');
});
test('Both listings and search read the movie grid',()=>{
    for(const path of ['/explore/movie','/explore/tv','/search/forest']){
        const read=page(path,{},{'.movieCard':[card]});
        const search=path.startsWith('/search');
        const result=read({mode:search?'search':'list',scroll:5});
        assert.equal((search?result.cards:result.rows[0].cards)[0].title,'Forest');
    }
});
test('Movie details never send a trailer to the player',()=>{
    const read=page('/movie/42',{h1:title},{'.info-section':[{innerText:'About: Test film'},{innerText:'Trailer:'}]});
    const info=read({mode:'detail',title:'Forest'});
    assert.equal(info.route,'/movie/42');
    assert.equal(info.summary,'Test film');
    assert.equal(read({mode:'play'}),null);
    assert.equal(page('/movie/42/?embed=1',{'iframe#idIframe':frame})({mode:'play'}).embedded,true);
    const video={...frame,closest:()=>null,currentSrc:'https://netmirror.mov/media/sample.mp4'};
    assert.equal(page('/movie/42/?embed=1',{}, {video:[video]})({mode:'play'}).source,video.currentSrc);
});
test('Season and episode controls must both match before showing the frame',()=>{
    const state={innerText:'Season 2 Selected Episode: 1'};
    const season={innerText:'SE1',click(){state.innerText='Season 1 Selected Episode: 1'}};
    const episodes=[{classList:{contains:()=>true}},{innerText:'2',classList:{contains:()=>false},
        click(){state.innerText='Season 1 Selected Episode: 2'}}];
    const read=page('/tv/30/?embed=1',{'iframe#idIframe':frame,'.selected-episode h4':state},
        {'.tabs button':[season,{innerText:'SE2'}],'.episodes > div':episodes});
    assert.equal(read({mode:'seasons'}).season,2);
    const choose={mode:'select',season:1,episode:2};
    assert.equal(read(choose).pickedSeason,true);
    assert.equal(read(choose).pickedEpisode,true);
    assert.equal(read(choose).ready,true);
    assert.equal(read({...choose,episode:5}),null);
});
test('A redirect to another host is rejected',()=>{
    assert.equal(page('https://invalid.example/')({mode:'list'}).error,'origin');
});
