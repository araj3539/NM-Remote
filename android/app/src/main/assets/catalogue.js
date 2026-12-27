// Runs in the site's document. Only return the catalogue, selected title or a
// standard HTML5 media source. The website handles its own verification.
(function (path, requested, play, stage) {
    if (location.origin !== 'https://net11.cc') return {unavailable:true};
    if (/^\/(verify|login|signin)/i.test(location.pathname) ||
        /^Just a moment/i.test(document.title) || document.querySelector('input[type=password]'))
        return {verify:true};
    const text = el => (el && el.innerText || '').trim().slice(0, 600);
    const poster = image => {
        const art = image.currentSrc || image.src || '';
        const match = /^https:\/\/imgcdn\.kim\/poster\/[\w-]+\/([\w-]{1,47})\.(?:jpg|webp|png)$/.exec(art);
        return match && {id:match[1], art, title:(image.alt || '').trim().slice(0,150)};
    };
    if (stage === 'playing') {
        const visible = Array.from(document.querySelectorAll('video')).filter(v => v.getClientRects().length);
        if (visible.length !== 1) return null;
        const video = visible[0];
        if (video.mediaKeys || video.srcObject) return {unavailable:true};
        const source = video.currentSrc || video.src || video.querySelector('source[src]')?.src;
        if (!source) return null;
        if (!source.startsWith('https://')) return {unavailable:true};
        return {id:requested,source};
    }
    if (location.pathname !== path) return null;
    if (stage === 'details') {
        const dialog = document.querySelector('[role=dialog].previewModal--container, .detail-modal');
        if (!dialog || !dialog.getClientRects().length) return null;
        const cover = Array.from(dialog.querySelectorAll('img')).map(poster).find(Boolean);
        if (!cover || cover.id !== requested) return null;
        const title = text(dialog.querySelector('h3 strong'));
        const series = !!dialog.querySelector('.episodeSelector-label')?.getClientRects().length;
        if (!play) {
            if (!title) return null;
            return {id:requested, title, series, description:text(dialog.querySelector('.preview-modal-synopsis'))};
        }
        const direct = dialog.querySelector('.modal-main-play a[href]');
        if (direct && text(direct) === 'Play' && direct.getClientRects().length)
            return {id:requested,source:direct.href,title};
        const control = dialog.querySelector('.modal-main-play button');
        if (!control || control.disabled || !control.getClientRects().length || text(control) !== 'Play') return null;
        if (Array.from(document.querySelectorAll('video')).some(v => v.getClientRects().length))
            return {unavailable:true};
        // Called only in response to Play on that exact title in the native UI.
        control.click();
        return {stage:'playing',title};
    }
    const rows = [];
    for (const shelf of Array.from(document.querySelectorAll('.lolomoRow')).slice(0,64)) {
        const name = text(shelf.querySelector('h2'));
        if (!name) continue;
        const cards = [];
        for (const image of Array.from(shelf.querySelectorAll('.title-card img')).slice(0,80)) {
            const item = poster(image);
            if (!item) continue;
            if (requested && item.id === requested) {
                const link = image.closest('a.slider-refocus');
                if (!link) return {unavailable:true};
                link.click();
                return {stage:'details'};
            }
            cards.push(item);
        }
        if (cards.length) rows.push({name,cards});
    }
    return !requested && rows.length ? {rows} : null;
})
