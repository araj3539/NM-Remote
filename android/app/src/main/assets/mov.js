// Read the same visible catalogue and season controls that a visitor uses.
// The full player is a separate page. Never select a trailer or read a provider frame.
(function (request, tick) {
    const {pathname, search, origin} = location;
    if (origin !== 'https://netmirror.mov') return {error:'origin'};
    const text = el => (el && el.innerText || '').trim().replace(/\s+/g,' ');
    const all = (root, selector) => Array.from(root.querySelectorAll(selector));
    const norm = value => value.trim().toLowerCase().replace(/\s+/g,' ');
    const cardInfo = el => {
        const title = text(el.querySelector('.textBlock .title'));
        const year = text(el.querySelector('.date')).match(/\b(19|20)\d{2}\b/) ||
            el.innerText.match(/\b(?:19|20)\d{2}\b/);
        const image = el.querySelector('img');
        const art = image && (image.currentSrc || image.src) || '';
        return {title,year:year ? year[0] : '',art:art.startsWith('https://')?art:''};
    };
    const list = (root,selector) => all(root,selector).slice(0,100).map(cardInfo).filter(c=>c.title);
    const grid = '.movieCard';
    const tile = '.carouselItem';
    const shelf = '.carouselSection';
    const home = pathname === '/';
    if (request.mode === 'list' || request.mode === 'search') {
        if (pathname !== request.path && !pathname.startsWith('/search/')) return null;
        const sections = all(document,shelf).slice(0,32);
        const cards = all(document,home?shelf+' '+tile:grid);
        if (!cards.length) {
            if (request.mode === 'search' && /no results|no matches|results of .*?\(0\)/i.test(text(document.body)))
                return {cards:[]};
            return null;
        }
        // Visit the rows in order to let the site's lazy poster images render.
        const step = request.scroll || 0;
        const steps = home ? 9 : 5;
        if (step < steps) {
            if (home) {
                for (const section of sections) {
                    const row = section.querySelector('.carouselItems');
                    if (row) row.scrollLeft = step%2 ? row.scrollWidth : 0;
                }
            }
            const targets = home ? sections : cards;
            const target = targets[Math.floor(step * (targets.length-1) / (steps-1))];
            if (target) target.scrollIntoView({block:'start'});
            return {scroll:step+1};
        }
        if (request.mode === 'search') return {cards:list(document,grid)};
        if (!home) {
            const cards = list(document,grid);
            if (!cards.length) return null;
            const rows = [];
            for (let i=0;i<cards.length;i+=14) {
                const name=pathname.endsWith('/tv')?'Series':'Movies';
                rows.push({name:i ? name+' · '+(i+1)+'–'+Math.min(i+14,cards.length):name,cards:cards.slice(i,i+14)});
            }
            return {rows};
        }
        const rows = sections.map(section => ({
            name:text(section.querySelector('.carouselTitle')).replace(/\s*-\s*NetMirror$/i,''),
            cards:list(section,tile)
        })).filter(row=>row.name&&row.cards.length);
        return rows.length?{rows}:null;
    }
    const route = pathname.replace(/\/$/,'');
    if (request.mode === 'detail') {
        if (!/^\/(movie|tv)\/\d+$/.test(route)) {
            const cards = all(document,home?shelf+' '+tile:grid);
            if (!cards.length) return tick>18?{missing:true}:null;
            const matching = cards.filter(el=>{
                const card=cardInfo(el);
                return norm(card.title)===norm(request.title) &&
                    (!request.year || !card.year || request.year===card.year);
            });
            if (!matching.length) return tick>8?{missing:true}:null;
            if (!request.clicked) {
                matching[0].click();
                return {clicked:true};
            }
            return null;
        }
        const title=text(document.querySelector('h1'));
        if (!title || norm(title)!==norm(request.title)) return tick>16?{missing:true}:null;
        const info = all(document,'.info-section').map(text).find(s=>/^About:/i.test(s))||'';
        if (!info && tick<10) return null;
        const cover=document.querySelector('.cover img');
        const block=text(document.querySelector('.content .right'));
        const date=block.match(/Release Date:\s*([^:]*?\d{4})/i);
        if(request.year && date && !date[1].endsWith(request.year))return {missing:true};
        return {route,title,summary:info.replace(/^About:\s*/i,'').replace(/^"|"$/g,'').slice(0,1400),
            art:cover && cover.src || '',meta:date?date[1]:request.year};
    }
    if (pathname+search!==request.path || search!=='?embed=1')return null;
    const seasons=all(document,'.tabs button');
    const numbers=seasons.map(el=>Number(text(el).replace(/^SE\s*/i,''))).filter(n=>n>0);
    const selected=text(document.querySelector('.selected-episode h4')).match(/Season\s+(\d+).*?Episode:\s*(\d+)/i);
    const season=selected?Number(selected[1]):0;
    const ep=selected?Number(selected[2]):0;
    if (request.season && season!==request.season) {
        const btn=seasons.find(el=>text(el)==='SE'+request.season);
        if (btn && selected && !request.pickedSeason) {
            btn.click();
            return {pickedSeason:true};
        }
        return null;
    }
    const episodes=all(document,'.episodes > div');
    const episodeNumbers=episodes.map(el=>el.classList.contains('selected')?ep:Number(text(el))).filter(n=>n>0);
    if (request.mode==='seasons') {
        if (!numbers.length && tick<14) return null;
        if (numbers.length && (!episodeNumbers.length || !season))return null;
        return {seasons:numbers,season,episodes:episodeNumbers};
    }
    if (request.episode && ep!==request.episode) {
        const btn=episodes.find(el=>text(el)===String(request.episode));
        if (btn && !request.pickedEpisode) {
            btn.click();
            return {pickedEpisode:true};
        }
        return null;
    }
    const frame=document.querySelector('iframe#idIframe');
    if (request.mode==='select') return frame && frame.getClientRects().length ? {ready:true} : null;
    if (request.mode!=='play') return {error:'mode'};
    const media=all(document,'video').filter(v=>v.getClientRects().length && !v.closest('.info-section'));
    if (media.length===1 && !media[0].srcObject && !media[0].mediaKeys) {
        const url=media[0].currentSrc || media[0].src || '';
        if (/^https:\/\/netmirror\.mov\/[^?#]*\.(m3u8|mp4|webm)(\?|$)/i.test(url)) return {source:url};
    }
    if (frame && frame.getClientRects().length) return {embedded:true};
    return null;
})
