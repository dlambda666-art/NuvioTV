// 666TVF (09/11) : Frank en pause — les titres viennent de TMDB (faux TMDB pour les cas pièges)
function tmdbMock666(u) {
    const j = o => ({ ok: true, json: async () => o, text: async () => JSON.stringify(o) });
    if (u.includes('/find/tt0052520')) return j({ tv_results: [{ id: 6357 }], movie_results: [] });
    if (u.includes('/tv/6357') && u.includes('fr-FR')) return j({ name: 'La Quatrième Dimension', original_name: 'The Twilight Zone', first_air_date: '1959-10-02' });
    if (u.includes('/tv/6357')) return j({ name: 'The Twilight Zone', original_name: 'The Twilight Zone', first_air_date: '1959-10-02' });
    return { ok: false, json: async () => null, text: async () => '' };
}
// 666TV — « cas pièges » des plugins : chaque panne trouvée devient un test.
// Sans réseau : les réponses (TMDB, addon, Frank) sont simulées avec des noms
// de fichiers réels. À lancer avant chaque publication : node tests/pieges.js
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const NOW = Date.parse('2026-10-23T12:00:00Z');

function loadTemplate(fixture, groupes) {
    const src = fs.readFileSync(path.join(__dirname, '..', 'src', 'addon666.js'), 'utf8').replace(/__NAME__/g, 'Test');
    const ctx = {
        console: { log() {} },
        Date: class extends Date { constructor(...a) { super(...(a.length ? a : [NOW])); } static now() { return NOW; } },
        SCRAPER_SETTINGS: Object.assign({ url: 'https://addon.test/cfg' }, groupes ? {
            groups_fr_auto: (groupes.fr || []).join(','), groups_other_auto: (groupes.other || []).join(',')
        } : {}),
        TMDB_API_KEY: 'k',
        module: { exports: {} },
        setTimeout, Promise, JSON, Math, Number, String, Object, Array, RegExp, encodeURIComponent, parseInt, isNaN,
        fetch: async url => {
            const body = fixture(String(url));
            return body === undefined
                ? { ok: false, status: 404, text: async () => '' }
                : { ok: true, status: 200, text: async () => JSON.stringify(body) };
        }
    };
    ctx.Date.parse = Date.parse; ctx.Date.UTC = Date.UTC;
    vm.runInNewContext(src, ctx);
    return ctx.module.exports;
}

const stream = name => ({ name: 'Test', title: name, url: 'https://cdn.test/' + encodeURIComponent(name), behaviorHints: { filename: name } });

const cases = [
    {
        nom: 'AHS S13 (26/10) : MULTi d\'un groupe étranger écarté, d\'un groupe français gardé',
        args: ['tt1844624', 'tv', 13, 1],
        air: '2026-10-20',
        streams: ['American.Horror.Story.S13E01.MULTi.2160p.DSNP.WEB-DL.HEVC-Ralf.mkv', 'American.Horror.Story.S13E01.MULTi.1080p.WEB.H264-QTZ.mkv'],
        groupes: { fr: ['QTZ'], other: ['RALF'] },
        garde: ['-QTZ'], jette: ['-Ralf']
    },
    {
        nom: 'Anthologie : Monstre S04E05 rangé en « S01E05 »',
        args: ['tt13207736', 'tv', 4, 5],
        air: '2026-09-20',
        streams: ['Monster.The.Lizzie.Borden.Story.S01E05.FRENCH.1080p.WEB.mkv'],
        attendu: 1
    },
    {
        nom: 'Série normale : S01E05 écarté quand S04E05 exact existe',
        args: ['tt0000001', 'tv', 4, 5],
        air: '2026-09-20',
        streams: ['Show.S04E05.FRENCH.1080p.mkv', 'Show.S01E05.FRENCH.1080p.mkv'],
        garde: ['Show.S04E05'], jette: ['Show.S01E05']
    },
    {
        nom: 'Émission datée (WWE) : seul le fichier du bon jour',
        args: ['tt0185103', 'tv', 34, 43],
        air: '2026-10-20',
        streams: ['WWE.Raw.2026.10.20.FRENCH.1080p.mkv', 'WWE.Raw.2026.10.13.FRENCH.1080p.mkv'],
        garde: ['2026.10.20'], jette: ['2026.10.13']
    },
    {
        nom: 'Épisode pas encore diffusé : rien',
        args: ['tt0185103', 'tv', 34, 44],
        air: '2026-10-27',
        streams: ['WWE.Raw.2026.10.20.FRENCH.1080p.mkv'],
        attendu: 0
    },
    {
        nom: 'Film français encore au cinéma (Kraken) : rien',
        args: ['1500001', 'movie'],
        movie: { imdb: 'tt90000001', year: '2026-09-30', lang: 'fr', title: 'Kraken', fr: [{ type: 3, release_date: '2026-09-30T00:00:00.000Z' }] },
        streams: ['Kraken.2026.FRENCH.1080p.WEB.mkv'],
        attendu: 0
    },
    {
        nom: 'Homonyme d\'une autre année : écarté',
        args: ['1500002', 'movie'],
        movie: { imdb: 'tt90000002', year: '2026-03-01', lang: 'en', title: 'Kraken', fr: [] },
        streams: ['Kraken.2026.FRENCH.1080p.mkv', 'Kraken.2020.TRUEFRENCH.2160p.mkv'],
        garde: ['Kraken.2026'], jette: ['Kraken.2020']
    },
    {
        nom: 'Année dans le titre (« 1998, l\'été de nos 18 ans ») : gardé',
        args: ['1500003', 'movie'],
        movie: { imdb: 'tt90000003', year: '2026-06-01', lang: 'fr', title: '1998, l\'été de nos 18 ans', fr: [{ type: 3, release_date: '2026-01-10T00:00:00.000Z' }, { type: 4, release_date: '2026-05-10T00:00:00.000Z' }] },
        streams: ['1998.l.ete.de.nos.18.ans.2026.FRENCH.1080p.mkv'],
        attendu: 1
    },
    {
        nom: 'Vieux film (Le Parrain 1972) : gardé',
        args: ['238', 'movie'],
        movie: { imdb: 'tt0068646', year: '1972-03-14', lang: 'en', title: 'Le Parrain', fr: [] },
        streams: ['The.Godfather.1972.MULTi.TRUEFRENCH.1080p.mkv'],
        attendu: 1
    },
    {
        nom: 'Cat Cam (30/12) : « Cam » du titre n\'est pas une version cinéma, un vrai CAM reste écarté',
        args: ['1546530', 'movie'],
        movie: { imdb: 'tt37070274', year: '2026-04-13', lang: 'en', title: 'Cat Cam', fr: [] },
        streams: ['Cat.Cam.2025.TRUEFRENCH.HDLight.1080p.mkv', 'Cat Cam (2026) MULTi VFF 1080p WEB.mkv', 'Cat.Cam.2026.FRENCH.HDCAM.1080p.mkv', 'Cat.Cam.2026.FRENCH.CAM.1080p.mkv', 'Cat.Cam.2026.FRENCH.HDTS.1080p.mkv'],
        attendu: 2, garde: ['HDLight', 'WEB'], jette: ['HDCAM', 'FRENCH.CAM', 'HDTS']
    },
    {
        nom: 'Film « Cam » (un seul mot) : gardé, son vrai CAM écarté',
        args: ['1500005', 'movie'],
        movie: { imdb: 'tt8361196', year: '2018-11-16', lang: 'en', title: 'Cam', fr: [] },
        streams: ['Cam.2018.FRENCH.1080p.WEB.mkv', 'Cam.2018.FRENCH.CAM.1080p.mkv'],
        attendu: 1, garde: ['WEB']
    },
    {
        nom: 'Pas VF / 720p / polonais : écartés',
        args: ['1500004', 'movie'],
        movie: { imdb: 'tt90000004', year: '2025-02-01', lang: 'en', title: 'X', fr: [] },
        streams: ['X.2025.ENG.1080p.mkv', 'X.2025.FRENCH.720p.mkv', 'X.2025.MULTi.POLISH.1080p.mkv', 'X.2025.VOSTFR.1080p.mkv', 'X.2025.FRENCH.1080p.mkv'],
        garde: ['X.2025.FRENCH.1080p'], jette: ['ENG', '720p', 'POLISH', 'VOSTFR']
    }
];

(async () => {
    let fails = 0;
    for (const c of cases) {
        const fixture = url => {
            if (url.includes('/external_ids')) return { imdb_id: c.args[0].startsWith('tt') ? c.args[0] : 'tt' + c.args[0] };
            if (url.includes('/season/')) return { air_date: c.air };
            if (url.includes('api.themoviedb.org/3/movie/') && c.movie) return {
                original_language: c.movie.lang, release_date: c.movie.year, title: c.movie.title, original_title: c.movie.title,
                external_ids: { imdb_id: c.movie.imdb }, release_dates: { results: [{ iso_3166_1: 'FR', release_dates: c.movie.fr }] }
            };
            if (url.includes('hf.space')) throw new Error('Frank appelé alors qu\'il est en pause');
            if (url.includes('/find/')) return { tv_results: [{ id: 1 }] };
            if (url.startsWith('https://addon.test/cfg/stream/')) return { streams: c.streams.map(stream) };
            return undefined;
        };
        // 666TVF (09/11) : les groupes viennent de l'appli (réglages prêtés), plus de Frank
        const plugin = loadTemplate(fixture, c.groupes);
        const out = await plugin.getStreams(...c.args);
        const titles = out.map(s => s.title.split('\n')[0]);
        const problems = [];
        if (c.attendu !== undefined && out.length !== c.attendu) problems.push(`attendu ${c.attendu} flux, reçu ${out.length}`);
        for (const g of c.garde || []) if (!titles.some(t => t.includes(g))) problems.push(`manque « ${g} »`);
        for (const j of c.jette || []) if (titles.some(t => t.includes(j))) problems.push(`« ${j} » aurait dû être écarté`);
        if (problems.length) { fails++; console.log(`✗ ${c.nom} — ${problems.join(' ; ')} — reçu : ${titles.join(' | ') || 'rien'}`); }
        else console.log(`✓ ${c.nom}`);
    }
    // Config morte en silence (Wastream, 26/10) : le lien répond mais 0 flux →
    // au bouton Tester, la 1re ligne doit le dire clairement.
    {
        const plugin = loadTemplate(url => {
            if (url.includes('api.themoviedb.org/3/movie/603')) return { title: 'Matrix', original_title: 'The Matrix', release_date: '1999-03-31', external_ids: { imdb_id: 'tt0133093' }, release_dates: { results: [] } };
            if (url.startsWith('https://addon.test/cfg/stream/')) return { streams: [] };
            return undefined;
        });
        const out = await plugin.getStreams('603', 'movie');
        const first = (out[0] && out[0].title) || '';
        if (!/^0 flux reçus/.test(first)) { fails++; console.log(`✗ Config morte : 1re ligne du test = « ${first} »`); }
        else console.log('✓ Config morte (0 flux) signalée en 1re ligne du test');
    }
    // Comet666 : règle saison/épisode
    const comet = require(path.join(__dirname, '..', 'comet666.js'));
    // 11/11 : Malfaisante (VFQ) — les fichiers déjà en cache TorBox passent devant (les 2 formes de réponse)
    {
        const pc = comet._parseTorboxCached;
        const a = pc({ data: [{ hash: 'AAA' }, 'bbb'] }), b = pc({ data: { ccc: { name: 'x' }, ddd: false } });
        if (!(a.aaa && a.bbb && b.ccc && !b.ddd)) { fails++; console.log('✗ Comet666 cache TorBox mal lu'); }
        else console.log('✓ Comet666 cache TorBox (liste et objet)');
    }
    const m = comet._matchesEpisode;
    const ce = [
        ['Monster.The.Lizzie.Borden.Story.S01E05', 4, 5, true],
        ['Show.S04E05', 4, 5, true],
        ['Show.S03E05', 4, 5, false],
        ['Show.S01E06', 1, 5, false],
        ['Show.S04.FRENCH.1080p', 4, 5, true],
        ['Show.INTEGRALE.FRENCH', 2, 3, true],
        ['American.Horror.Story.S13E01-06.MULTi.1080p', 13, 5, true],
        ['American.Horror.Story.S13E01-06.MULTi.1080p', 13, 7, false],
        ['Show.S02E01-E04.FRENCH', 2, 3, true]
    ];
    for (const [t, s, e, want] of ce) {
        const got = m(t, s, e);
        if (got !== want) { fails++; console.log(`✗ Comet666 ${t} (S${s}E${e}) → ${got}, attendu ${want}`); }
        else console.log(`✓ Comet666 ${t} (S${s}E${e})`);
    }
    // AHS S13 (26/10) : « MULTi » sans mot français = incertain, signalé « (VF ?) »
    // (le calendrier 666TVF ne compte pas ces flux comme de la VF).
    if (comet._frenchLabel('American.Horror.Story.S13E01-06.MULTi.2160p.DSNP.WEB-DL.DD5.1.HEVC-Ralf') !== 'MULTi (VF ?)') {
        fails++; console.log('✗ AHS S13 MULTi doit rester « (VF ?) »');
    } else console.log('✓ AHS S13 MULTi marqué « (VF ?) » (non compté par le calendrier)');
    // Sources françaises reprises de Frenchio : C411 (avec clé) et YGG (via Frank)
    {
        const saved = { fetch: global.fetch, settings: global.SCRAPER_SETTINGS };
        global.SCRAPER_SETTINGS = { c411: 'CLE' };
        const xml = '<rss><channel><item><title>The.Matrix.1999.MULTi.VFF.2160p.UHD-QTZ</title><size>5</size><torznab:attr name="infohash" value="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"/></item></channel></rss>';
        const urls = [];
        global.fetch = async u => {
            u = String(u); urls.push(u);
            const ok = body => ({ ok: true, status: 200, text: async () => typeof body === 'string' ? body : JSON.stringify(body), json: async () => body });
            if (u.startsWith('https://c411.org/api')) return ok(xml);
            if (u.includes('/ygg/movie/')) return ok({ titles: ['Matrix', 'The Matrix'], year: 1999, items: [
                { title: 'The.Matrix.1999.MULTi.TRUEFRENCH.1080p.BluRay-FW', hash: 'bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb', size: 9 },
                { title: 'The.Matrix.Resurrections.2021.MULTi.VFF.1080p-FW', hash: 'cccccccccccccccccccccccccccccccccccccccc', size: 9 }
            ] });
            return { ok: false, status: 404, text: async () => '', json: async () => null };
        };
        const out = await comet.getStreams('tt0133093', 'movie');
        const lines = out.map(x => x.title);
        const has = k => lines.some(t => t.includes(k));
        const keyHidden = !out.some(x => JSON.stringify(x).includes('CLE'));
        if (!has('C411') || has('Resurrections') || !keyHidden || !urls.some(u => u.includes('apikey=CLE'))) {
            fails++; console.log('✗ Sources françaises : ' + lines.map(t => t.split('\n')[0] + ' / ' + (t.split('\n')[2] || '')).join(' | '));
        } else console.log('✓ Sources françaises : C411 (clé jamais affichée)');
        global.SCRAPER_SETTINGS = {};
        urls.length = 0;
        await comet.getStreams('tt0133093', 'movie');
        if (urls.some(u => u.includes('c411.org'))) { fails++; console.log('✗ C411 interrogé sans clé'); }
        else console.log('✓ Sans clé, C411 n\'est pas interrogé');
        // 666TVF (09/11) : Frank mis en pause par Hugging Face — Comet666 ne l'appelle plus jamais
        if (urls.some(u => u.includes('hf.space'))) { fails++; console.log('✗ Comet666 appelle encore Frank'); }
        else console.log('✓ Comet666 n\'appelle plus Frank (titres via TMDB)');
        delete global.wsRequest;
        global.fetch = saved.fetch; global.SCRAPER_SETTINGS = saved.settings;
    }
    // 30/12 : étiquettes collées ou rares (TSRip, HDTSRip, HQCAM, DVDSCR…) écartées par tous les cavaliers
    for (const n of ['comet666', 'lumio666', 'streamfusion666', 'wastream666', 'case4666', 'case5666']) {
        const p = require(path.join(__dirname, '..', n + '.js'));
        const rate = [];
        for (const [titre, nom] of [['Cat Cam', 'Cat.Cam.2026'], ['Cam', 'Cam.2018'], ['Resident Evil', 'Resident.Evil.2026']]) {
            p._camTitles([titre]);
            for (const g of ['CAM', 'HDCAM', 'HDTS', 'TS', 'CAMRip', 'HDCAMRip', 'HQCAM', 'TSRip', 'HDTSRip', 'HDTC', 'TELESYNC', 'MD', 'DVDSCR', 'SCREENER'])
                if (p._frenchLabel(nom + '.FRENCH.' + g + '.1080p')) rate.push(nom + ' ' + g);
            for (const g of ['HDLight', 'WEB', 'BDRip.DTS-HD', 'HDTV']) if (!p._frenchLabel(nom + '.FRENCH.1080p.' + g)) rate.push('jeté à tort ' + nom + ' ' + g);
        }
        p._camTitles([]);
        if (rate.length) { fails++; console.log('✗ ' + n + ' étiquettes : ' + rate.join(', ')); } else console.log('✓ ' + n + ' : étiquettes rares écartées, bons fichiers gardés');
    }
    // 30/12 : Cat Cam par Comet666, de bout en bout, sans clé de tracker
    {
        const saved = { fetch: global.fetch, key: global.TMDB_API_KEY, settings: global.SCRAPER_SETTINGS };
        global.TMDB_API_KEY = 'K'; global.SCRAPER_SETTINGS = {};
        const json = o => ({ ok: true, status: 200, json: async () => o, text: async () => JSON.stringify(o) });
        global.fetch = async u => {
            u = String(u);
            if (u.includes('/external_ids')) return json({ imdb_id: 'tt37070274' });
            if (u.includes('/movie/1546530')) return json({ title: 'Cat Cam', original_title: 'Cat Cam', release_date: '2026-04-13', external_ids: { imdb_id: 'tt37070274' } });
            if (u.includes('torrentio')) return json({ streams: [
                { infoHash: 'a'.repeat(40), title: 'Cat.Cam.2025.TRUEFRENCH.HDLight.1080p\n👤 5 💾 3 GB' },
                { infoHash: 'b'.repeat(40), title: 'Cat.Cam.2026.FRENCH.HDCAM.1080p\n👤 5 💾 3 GB' }] });
            return { ok: false, status: 404, json: async () => null, text: async () => '' };
        };
        const out = (await comet.getStreams('1546530', 'movie')).filter(x => x.infoHash);
        if (out.length !== 1 || out[0].infoHash !== 'a'.repeat(40)) { fails++; console.log('✗ Comet666 Cat Cam → ' + out.map(x => x.title).join(' | ')); }
        else console.log('✓ Comet666 : Cat Cam trouvé, son HDCAM écarté');
        global.fetch = saved.fetch; global.TMDB_API_KEY = saved.key; global.SCRAPER_SETTINGS = saved.settings;
        comet._camTitles([]);
        if (!comet._isCam('Autre.Film.2026.FRENCH.CAM.1080p')) { fails++; console.log('✗ un CAM ordinaire passe'); }
    }
    // Qualité (06/11) : 1080p, 1440p et 4K gardés, jamais de 720p
    if (comet._qualityOf ? (comet._qualityOf('Film.2026.FRENCH.1440p.WEB') !== '1440p' || comet._qualityOf('Film.2026.FRENCH.720p.WEB') !== '720p') : false) {
        fails++; console.log('✗ Qualité 1440p / 720p mal lue');
    } else console.log('✓ 1440p reconnu, 720p toujours écarté');
    // YggReborn (06/11) : recherche par titre avec la passkey, clé jamais affichée, bon titre seulement
    {
        const saved = { fetch: global.fetch, settings: global.SCRAPER_SETTINGS, key: global.TMDB_API_KEY };
        global.SCRAPER_SETTINGS = { yggreborn: 'PASSKEY' }; global.TMDB_API_KEY = 'K';
        const xml = '<rss><channel>' +
            '<item><title>La.Quatrieme.Dimension.S03E04.FRENCH.1080p.WEB</title><size>9</size><torznab:attr name="infohash" value="dddddddddddddddddddddddddddddddddddddddd"/></item>' +
            '<item><title>Twilight.Zone.2019.S03E04.MULTi.VFF.1080p</title><size>9</size><torznab:attr name="infohash" value="eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"/></item>' +
            '<item><title>La.Quatrieme.Dimension.S03E05.FRENCH.1080p.WEB</title><size>9</size><torznab:attr name="infohash" value="ffffffffffffffffffffffffffffffffffffffff"/></item>' +
            '</channel></rss>';
        const urls = [];
        global.fetch = async u => {
            u = String(u); urls.push(u);
            const ok = body => ({ ok: true, status: 200, text: async () => typeof body === 'string' ? body : JSON.stringify(body), json: async () => body });
            if (u.startsWith('https://www.yggreborn.org/api')) return ok(xml);
            if (u.includes('themoviedb')) return tmdbMock666(u);
            return { ok: false, status: 404, text: async () => '', json: async () => null };
        };
        const out = await comet.getStreams('tt0052520', 'tv', 3, 4);
        const keyHidden = !out.some(x => JSON.stringify(x).includes('PASSKEY'));
        const hashes = out.map(x => String(x.infoHash || x.url || '')).join(' ');
        const okFound = hashes.includes('dddd') && !hashes.includes('ffff');
        if (!okFound || !keyHidden || !urls.some(u => u.includes('apikey=PASSKEY') && u.includes('t=search'))) {
            fails++; console.log('✗ YggReborn : ' + out.map(x => (x.title || '').split('\n')[0]).join(' | '));
        } else console.log('✓ YggReborn : bon épisode trouvé par le titre, passkey jamais affichée');
        global.SCRAPER_SETTINGS = {};
        urls.length = 0;
        await comet.getStreams('tt0052520', 'tv', 3, 4);
        if (urls.some(u => u.includes('yggreborn'))) { fails++; console.log('✗ YggReborn interrogé sans passkey'); }
        else console.log('✓ Sans passkey, YggReborn n\'est pas interrogé');
        global.fetch = saved.fetch; global.SCRAPER_SETTINGS = saved.settings; global.TMDB_API_KEY = saved.key;
    }
    // WWE Raw (27/10) : Comet666 avait lancé un vieux Raw (fichier daté d'un autre jour)
    {
        const dm = comet._dateMismatch;
        const cases = [
            ['WWE.Monday.Night.Raw.2026.10.19.FRENCH.1080p', '2026-10-26', true],
            ['WWE.Monday.Night.Raw.2026.10.26.FRENCH.1080p', '2026-10-26', false],
            ['WWE.Monday.Night.Raw.2026.10.27.FRENCH.1080p', '2026-10-26', false],
            ['Show.S01E05.FRENCH.1080p', '2026-10-26', false]
        ];
        for (const [t, d, want] of cases) {
            if (dm(t, d) !== want) { fails++; console.log(`✗ Date ${t} / ${d} → ${!want}`); }
            else console.log(`✓ Date ${t} / ${d}`);
        }
        const saved = { fetch: global.fetch, key: global.TMDB_API_KEY, settings: global.SCRAPER_SETTINGS };
        global.TMDB_API_KEY = 'K'; global.SCRAPER_SETTINGS = {};
        const json = o => ({ ok: true, json: async () => o, text: async () => JSON.stringify(o) });
        global.fetch = async u => {
            if (u.includes('/find/')) return json({ tv_results: [{ id: 4656 }] });
            if (u.includes('/episode/')) return json({ air_date: '2026-10-26' });
            if (u.includes('torrentio')) return json({ streams: [
                { infoHash: 'a'.repeat(40), title: 'WWE.Monday.Night.Raw.2026.10.19.FRENCH.1080p.WEB.h264\n👤 50 💾 3 GB' },
                { infoHash: 'b'.repeat(40), title: 'WWE.Monday.Night.Raw.2026.10.26.FRENCH.1080p.WEB.h264\n👤 20 💾 3 GB' }
            ] });
            return { ok: false, json: async () => null, text: async () => '' };
        };
        const out = await comet.getStreams('tt0185103', 'tv', 2026, 43);
        const titles = out.map(x => x.title.split('\n')[0]).join(' | ');
        if (titles.includes('2026.10.19') || !titles.includes('2026.10.26')) { fails++; console.log('✗ Raw : vieux Raw gardé → ' + titles); }
        else console.log('✓ Raw : seul le Raw du bon jour est gardé');
        global.fetch = saved.fetch; global.TMDB_API_KEY = saved.key; global.SCRAPER_SETTINGS = saved.settings;
    }
    // TorBox search (07/11) : nouvelle source, clé passée par 666TVF uniquement
    {
        const p = comet._parseTorboxSearch;
        const data = { success: true, data: { torrents: [
            { hash: 'C'.repeat(40), raw_title: 'The.Twilight.Zone.S01E05.MULTi.1080p.WEB-TEAM', size: 2e9, last_known_seeders: 12, cached: true },
            { hash: 'd'.repeat(40), raw_title: 'The.Twilight.Zone.S01E06.MULTi.1080p.WEB-TEAM', size: 2e9, last_known_seeders: 3 },
            { hash: 'pasunhash', raw_title: 'The.Twilight.Zone.S01E05.FRENCH.1080p', size: 1 }
        ] } };
        const out = p(data, true, 1, 5);
        if (out.length !== 1 || out[0].hash !== 'c'.repeat(40) || out[0].source !== 'TorBox ⚡') { fails++; console.log('✗ TorBox search mal lu → ' + JSON.stringify(out)); }
        else console.log('✓ TorBox search : bon épisode, hash valide, marqué ⚡ si en cache');
        if (p(null, false).length !== 0 || p({ success: false, data: null }, false).length !== 0) { fails++; console.log('✗ TorBox search : réponse vide mal gérée'); }
        else console.log('✓ TorBox search : réponse vide ou en erreur → rien');
        const saved = { fetch: global.fetch, settings: global.SCRAPER_SETTINGS };
        const urls = [];
        global.SCRAPER_SETTINGS = {};
        global.fetch = async u => { urls.push(u); return { ok: false, json: async () => null, text: async () => '' }; };
        await comet.getStreams('tt0052520', 'tv', 1, 5);
        if (urls.some(u => u.includes('torbox'))) { fails++; console.log('✗ TorBox search interrogé sans clé'); }
        else console.log('✓ Sans clé, TorBox search n\'est pas interrogé');
        global.fetch = saved.fetch; global.SCRAPER_SETTINGS = saved.settings;
    }
    // 4e dimension S03E06 (07/11) : YggReborn sans accents et avec l'année
    {
        const q = comet._yggQueries(['La Quatrième Dimension S03E06', 'La Quatrième Dimension S03', 'The Twilight Zone S03E06', 'The Twilight Zone S03'],
            ['La Quatrième Dimension', 'The Twilight Zone'], 1959, true, 3, 6);
        const want = ['La Quatrième Dimension S03E06', 'La Quatrieme Dimension S03E06', 'La 4eme Dimension S03E06', 'The Twilight Zone S03E06',
            'La Quatrième Dimension S03', 'La Quatrieme Dimension S03', 'La 4eme Dimension S03', 'The Twilight Zone S03'];
        if (JSON.stringify(q) !== JSON.stringify(want)) { fails++; console.log('✗ Requêtes YggReborn → ' + JSON.stringify(q)); }
        else console.log('✓ YggReborn : variantes sans accents et « 4eme », épisode exact d\'abord, 8 max');
        const f = comet._yggQueries(['Dune Deuxième Partie 2024'], ['Dune : Deuxième partie', 'Dune: Part Two'], 2024, false);
        if (JSON.stringify(f.slice(0, 3)) !== JSON.stringify(['Dune Deuxième Partie 2024', 'Dune Deuxieme Partie 2024', 'Dune 2eme Partie 2024']) || f.indexOf('Dune: Part Two 2024') < 0) { fails++; console.log('✗ Requêtes film → ' + JSON.stringify(f)); }
        else console.log('✓ YggReborn film : titre + variante sans accents');
    }
    // 4e dimension (07/11) : « La 4eme dimension REMUX S03 » trouvé par StreamFusion, pas par Comet666
    {
        const rel = 'La 4eme dimension REMUX S03';
        const titles = ['La Quatrième Dimension', 'The Twilight Zone'];
        const checks = [
            [comet._releaseMatches(rel, titles, 1959, true), true, 'titre « 4eme » reconnu'],
            [comet._matchesEpisode(rel, 3, 6), true, 'pack S03 garde S03E06'],
            [comet._qualityOf(rel), '1080p', 'REMUX sans définition = 1080p'],
            [comet._qualityOf('Film DVD REMUX'), null, 'REMUX DVD jamais en 1080p'],
            [comet._frenchTitleOnly(rel, titles), true, 'titre français seul = VF probable'],
            [comet._frenchTitleOnly('The.Twilight.Zone.1961.S03.1080p.BluRay', titles), false, 'titre original = pas de VF supposée'],
            [comet._normTitle('La 4e Dimension'), 'la 4eme dimension', '« 4e » = « 4eme »']
        ];
        for (const [got, want, label] of checks) {
            if (got !== want) { fails++; console.log('✗ 4e dimension : ' + label + ' → ' + got); }
            else console.log('✓ 4e dimension : ' + label);
        }
        const saved = { fetch: global.fetch, key: global.TMDB_API_KEY, settings: global.SCRAPER_SETTINGS };
        global.TMDB_API_KEY = 'K'; global.SCRAPER_SETTINGS = { yggreborn: 'PK' };
        const json = o => ({ ok: true, json: async () => o, text: async () => (typeof o === 'string' ? o : JSON.stringify(o)) });
        global.fetch = async u => {
            if (u.includes('themoviedb')) return tmdbMock666(u);
            // les 1res requêtes répondent 3 VOSTFR / 720p : la recherche doit continuer jusqu'à « 4eme »
            if (u.includes('yggreborn') && !decodeURIComponent(u).includes('4eme'))
                return json('<rss>' + [1, 2, 3].map(i => '<item><title>La Quatrieme Dimension S03E06 VOSTFR 720p v' + i + '</title><torznab:attr name="infohash" value="' + String(i).repeat(40) + '"/></item>').join('') + '</rss>');
            if (u.includes('yggreborn') && decodeURIComponent(u).includes('La 4eme Dimension S03'))
                return json('<rss><item><title>La 4eme dimension REMUX S03</title><size>148000000000</size><torznab:attr name="infohash" value="' + 'e'.repeat(40) + '"/></item></rss>');
            return { ok: false, json: async () => null, text: async () => '' };
        };
        const out = await comet.getStreams('tt0052520', 'tv', 3, 6);
        const hit = out.find(x => x.infoHash === 'e'.repeat(40));
        if (!hit || !/VF \?/.test(hit.title)) { fails++; console.log('✗ 4e dimension S03E06 pas proposé (ou pas en « VF ? ») → ' + JSON.stringify(out.map(x => x.title))); }
        else console.log('✓ 4e dimension S03E06 proposé en « VF ? » via YggReborn');
        global.fetch = saved.fetch; global.TMDB_API_KEY = saved.key; global.SCRAPER_SETTINGS = saved.settings;
    }
    // Mode enquête (07/11) : rien de lisible → Comet666 dit pourquoi, source par source
    {
        const saved = { fetch: global.fetch, key: global.TMDB_API_KEY, settings: global.SCRAPER_SETTINGS };
        global.TMDB_API_KEY = 'K'; global.SCRAPER_SETTINGS = { yggreborn: 'PK' };
        const json = o => ({ ok: true, json: async () => o, text: async () => (typeof o === 'string' ? o : JSON.stringify(o)) });
        global.fetch = async u => {
            if (u.includes('themoviedb')) return tmdbMock666(u);
            if (u.includes('yggreborn')) return json('<rss>'
                + '<item><title>La Quatrieme Dimension S03E06 VOSTFR 1080p</title><torznab:attr name="infohash" value="' + '1'.repeat(40) + '"/></item>'
                + '<item><title>La Quatrieme Dimension S03E07 FRENCH 1080p</title><torznab:attr name="infohash" value="' + '2'.repeat(40) + '"/></item>'
                + '</rss>');
            if (u.includes('torrentio')) return json({ streams: [{ infoHash: '3'.repeat(40), title: 'The.Twilight.Zone.S03E06.FRENCH.720p.WEB\n👤 5' }] });
            return { ok: false, json: async () => null, text: async () => '' };
        };
        const out = await comet.getStreams('tt0052520', 'tv', 3, 6);
        const txt = out.map(x => x.title).join(' | ');
        const okLines = out.length === 1 && out.every(x => x.name === 'Comet666 enquête' && !x.infoHash);
        if (!okLines || !/YggReborn : \d+ recherche/.test(txt) || !/1 VOSTFR/.test(txt) || !/autre épisode/.test(txt) || !/720p/.test(txt)) {
            fails++; console.log('✗ Mode enquête → ' + txt);
        } else console.log('✓ Mode enquête : VOSTFR, autre épisode et 720p expliqués, aucun lien lançable');
        // un lien proposable → pas de ligne d'enquête
        global.fetch = async u => {
            if (u.includes('torrentio')) return json({ streams: [{ infoHash: '4'.repeat(40), title: 'The.Twilight.Zone.S03E06.FRENCH.1080p.WEB\n👤 5' }] });
            return { ok: false, json: async () => null, text: async () => '' };
        };
        global.SCRAPER_SETTINGS = {};
        const out2 = await comet.getStreams('tt0052520', 'tv', 3, 6);
        if (out2.some(x => x.name === 'Comet666 enquête')) { fails++; console.log('✗ Ligne d\'enquête alors qu\'un lien existe'); }
        else console.log('✓ Pas d\'enquête quand un lien VF 1080p existe');
        global.fetch = saved.fetch; global.TMDB_API_KEY = saved.key; global.SCRAPER_SETTINGS = saved.settings;
    }
    // 4e dimension (07/11) : sources lentes → Comet666 ne dépasse jamais son budget, et le dit
    {
        const saved = { fetch: global.fetch, key: global.TMDB_API_KEY, settings: global.SCRAPER_SETTINGS };
        global.TMDB_API_KEY = 'K'; global.SCRAPER_SETTINGS = { yggreborn: 'PK' };
        comet._budget(300);
        const json = o => ({ ok: true, json: async () => o, text: async () => (typeof o === 'string' ? o : JSON.stringify(o)) });
        global.fetch = async u => {
            if (u.includes('themoviedb')) return tmdbMock666(u);
            if (u.includes('yggreborn')) { await new Promise(r => setTimeout(r, 200)); return json('<rss></rss>'); }
            return { ok: false, json: async () => null, text: async () => '' };
        };
        const t0 = Date.now();
        const out = await comet.getStreams('tt0052520', 'tv', 3, 6);
        const ms = Date.now() - t0;
        const txt = out.map(x => x.title).join(' | ');
        if (ms > 1500 || !/pas interrogé \(temps écoulé\)|coupées/.test(txt)) { fails++; console.log('✗ Budget de temps (' + ms + ' ms) → ' + txt); }
        else console.log('✓ Sources lentes : Comet666 s\'arrête à temps et le dit (' + ms + ' ms)');
        comet._budget(55000);
        global.fetch = saved.fetch; global.TMDB_API_KEY = saved.key; global.SCRAPER_SETTINGS = saved.settings;
    }
    // Traces d'enquête envoyées à Frank (07/11) : jamais une clé ni une passkey
    {
        const saved = { fetch: global.fetch, key: global.TMDB_API_KEY, settings: global.SCRAPER_SETTINGS };
        global.TMDB_API_KEY = 'K'; global.SCRAPER_SETTINGS = { yggreborn: 'PASSKEY-SECRETE', c411: 'CLE-C411', torbox_auto: 'CLE-TORBOX' };
        const bodies = [];
        const json = o => ({ ok: true, json: async () => o, text: async () => (typeof o === 'string' ? o : JSON.stringify(o)) });
        global.fetch = async (u, opts) => {
            if (u.includes('/comet/trace')) { bodies.push(String(opts && opts.body)); return json({ ok: true }); }
            if (u.includes('themoviedb')) return tmdbMock666(u);
            if (u.includes('yggreborn')) return json('<rss><item><title>La 4eme dimension REMUX S03</title><torznab:attr name="infohash" value="' + 'e'.repeat(40) + '"/></item></rss>');
            return { ok: false, json: async () => null, text: async () => '' };
        };
        await comet.getStreams('tt0052520', 'tv', 3, 6);
        const all = bodies.join(' ');
        if (bodies.length !== 0) {
            fails++; console.log('✗ Traces Frank → ' + bodies.length + ' envois · ' + all.slice(0, 300));
        } else console.log('✓ Frank en pause : plus aucune trace envoyée');
        global.fetch = saved.fetch; global.TMDB_API_KEY = saved.key; global.SCRAPER_SETTINGS = saved.settings;
    }
    // 4e dimension (07/11) : le REMUX est dans le compte AllDebrid (ajouté par StreamFusion), pas sur YggReborn
    {
        const titles = ['La Quatrième Dimension', 'The Twilight Zone'];
        const H = 'f'.repeat(40);
        const acct = { status: 'success', data: { magnets: [
            { hash: H, filename: 'La 4eme dimension REMUX S03', size: 148e9, statusCode: 4, status: 'Ready' },
            { hash: 'a'.repeat(40), filename: 'The.Matrix.1999.2160p.UHD.BLURAY.REMUX-tlub.mkv', size: 5e10, statusCode: 4 },
            { hash: 'b'.repeat(40), filename: 'La 4eme dimension REMUX S04', size: 1e11, statusCode: 4 },
            { hash: 'c'.repeat(40), filename: 'La 4eme dimension REMUX S03', size: 1e11, statusCode: 1, status: 'Downloading' }
        ] } };
        const got = comet._parseAllDebridAccount(acct, titles, 1959, true, 3, 6);
        if (got.length !== 1 || got[0].hash !== H || !got[0].frTitle) { fails++; console.log('✗ Compte AllDebrid mal lu → ' + JSON.stringify(got)); }
        else console.log('✓ Compte AllDebrid : seul le REMUX S03 prêt correspond à S03E06');
        const saved = { fetch: global.fetch, key: global.TMDB_API_KEY, settings: global.SCRAPER_SETTINGS };
        global.TMDB_API_KEY = 'K'; global.SCRAPER_SETTINGS = { alldebrid_auto: 'CLE-AD' };
        const json = o => ({ ok: true, json: async () => o, text: async () => JSON.stringify(o) });
        let bodies = [];
        global.fetch = async (u, o) => {
            if (u.includes('/comet/trace')) { bodies.push(String(o && o.body)); return json({ ok: true }); }
            if (u.includes('themoviedb')) return tmdbMock666(u);
            if (u.includes('api.alldebrid.com')) return (o && o.headers && o.headers.Authorization === 'Bearer CLE-AD') ? json(acct) : { ok: false };
            return { ok: false, json: async () => null, text: async () => '' };
        };
        const out = await comet.getStreams('tt0052520', 'tv', 3, 6);
        const hit = out.find(x => x.infoHash === H);
        if (!hit || !/VF \?/.test(hit.title) || /CLE-AD/.test(bodies.join(' '))) { fails++; console.log('✗ 4e dimension via compte AllDebrid → ' + JSON.stringify(out.map(x => x.title))); }
        else console.log('✓ 4e dimension S03E06 sort de ton compte AllDebrid (VF ?), clé jamais envoyée à Frank');
        global.fetch = saved.fetch; global.TMDB_API_KEY = saved.key; global.SCRAPER_SETTINGS = saved.settings;
    }
    // SmackDown S28E45 (07/11) : YggReborn ne cherchait que « S28E45 », la release est datée
    {
        const q = comet._yggQueries(['WWE SmackDown S28E45', 'WWE SmackDown S28'], ['WWE SmackDown'], 1999, true, 28, 45, '2026-11-06');
        if (q.indexOf('WWE SmackDown 2026.11.06') < 0 || q.indexOf('WWE SmackDown 2026.11.06') > 2) { fails++; console.log('✗ Recherche par date → ' + JSON.stringify(q)); }
        else console.log('✓ YggReborn cherche aussi « WWE SmackDown 2026.11.06 », juste après l\'épisode');
        const f = comet._yggQueries(['Show S01E02'], ['Show'], 2020, true, 1, 2, null);
        if (f.some(x => /20\d\d\.\d\d/.test(x))) { fails++; console.log('✗ Date ajoutée sans date de diffusion'); }
        else console.log('✓ Sans date de diffusion, pas de recherche par date');
    }
    // SmackDown (07/11) : la release datée du bon jour est le bon épisode ; une autre date non
    {
        comet._setAirDate('2026-11-06');
        const ok = comet._matchesEpisode('WWE.SmackDown.2026.11.06.MULTI.VFF.1080p.WEB.AAC.h265-HEEL.mkv', 28, 45);
        const old = comet._matchesEpisode('WWE.SmackDown.2026.10.31.MULTI.VFF.1080p.WEB.AAC.h265-HEEL.mkv', 28, 45);
        comet._setAirDate(null);
        const none = comet._matchesEpisode('WWE.SmackDown.2026.11.06.MULTI.VFF.1080p.WEB-HEEL', 28, 45);
        if (!ok || old || none) { fails++; console.log('✗ Épisode daté → bon jour ' + ok + ' · autre date ' + old + ' · sans date connue ' + none); }
        else console.log('✓ SmackDown daté : bon jour gardé, 31/10 écarté, rien sans date de diffusion');
    }
    // Raw du 24/11 (26/11) : release à la française « WWE.RAW.24.11.2026.FRENCH » écartée → pas de cri
    {
        comet._setAirDate('2026-11-24');
        const ok = comet._matchesEpisode('WWE.RAW.24.11.2026.FRENCH.1080p.WEB.H264-TFA', 34, 47);
        const old = comet._matchesEpisode('WWE.RAW.17.11.2026.FRENCH.1080p.WEB.H264-TFA', 34, 47);
        const space = comet._matchesEpisode('WWE Raw 24 11 2026 VFF 1080p', 34, 47);
        comet._setAirDate(null);
        const q = comet._yggQueries(['WWE Raw S34E47'], ['WWE Raw'], 1993, true, 34, 47, '2026-11-24');
        if (!ok || old || !space || q.indexOf('WWE Raw 24.11.2026') < 0) { fails++; console.log('✗ Raw à la française → bon jour ' + ok + ' · 17/11 ' + old + ' · espaces ' + space + ' · ' + JSON.stringify(q)); }
        else console.log('✓ Raw « 24.11.2026 » reconnu (17/11 écarté), et YGG cherché aussi « WWE Raw 24.11.2026 »');
    }
    // Raw du 24/11 rangé « WWE.RAW.2026.11.23 » sur YGG (photo de David, 26/11) : veille + titre seul cherchés,
    // « WWE.Monday.Night.Raw » reconnu le bon jour
    {
        const q = comet._yggQueries(['WWE Raw S34E47'], ['WWE Raw'], 1993, true, 34, 47, '2026-11-24');
        const okQ = q.indexOf('WWE Raw 2026.11.23') >= 0 && q.indexOf('WWE Raw') >= 0 && q.indexOf('WWE Raw 2026.11.24') >= 0;
        comet._setAirDate('2026-11-24');
        const sky = comet._matchesEpisode('WWE.RAW.2026.11.23.1080p.NF.WEB-DL.MULTi.AAC2.0.HFR.H.265-SkY', 34, 47);
        const monday = comet._releaseMatches('WWE.Monday.Night.Raw.2026.11.23.1080p.NF.WEB-DL.MULTi.AAC2.0.HFR.H.265-SkY', ['WWE Raw'], 1993, true);
        const mondayOld = comet._releaseMatches('WWE.Monday.Night.Raw.2026.11.16.1080p.NF.WEB-DL.MULTi-SkY', ['WWE Raw'], 1993, true);
        comet._setAirDate(null);
        if (!okQ || !sky || !monday || mondayOld || q.length > 8) { fails++; console.log('✗ Raw YGG → ' + JSON.stringify(q) + ' · 23/11 ' + sky + ' · Monday Night ' + monday + ' · 16/11 ' + mondayOld); }
        else console.log('✓ Raw du 24/11 : YGG cherché aussi la veille (2026.11.23) et par titre seul ; « Monday Night Raw » reconnu, le 16/11 écarté');
    }
    // 26/11 : le Raw de SkY ajouté par David dans son compte TorBox (pris sur YGG) doit sortir chez Comet666
    {
        comet._setAirDate('2026-11-24');
        const data = { success: true, data: [
            { hash: 'a'.repeat(40), name: 'WWE.RAW.2026.11.23.1080p.NF.WEB-DL.MULTi.AAC2.0.HFR.H.265-SkY', download_finished: true, size: 5e9 },
            { hash: 'b'.repeat(40), name: 'WWE.Monday.Night.Raw.2026.11.16.1080p.NF.WEB-DL.MULTi.AAC2.0.HFR.H.265-SkY', download_finished: true },
            { hash: 'c'.repeat(40), name: 'WWE.RAW.2026.11.23.1080p.NF.WEB-DL.MULTi-SkY', download_finished: false, download_state: 'downloading' },
            { hash: 'd'.repeat(40), name: 'Dune.Part.Two.2024.MULTi.1080p', download_finished: true }
        ] };
        const got = comet._parseTorboxAccount(data, ['WWE Raw'], 1993, true, 34, 47);
        comet._setAirDate(null);
        if (got.length !== 1 || got[0].hash !== 'a'.repeat(40) || !got[0].cached) { fails++; console.log('✗ Compte TorBox → ' + JSON.stringify(got.map(g => g.release))); }
        else console.log('✓ Compte TorBox : le Raw du 23/11 prêt sort (⚡), le 16/11, celui en cours et Dune non');
    }
    // 26/11 (David : « auto depuis YGG ») : Raw seulement sur YggReborn, pas en cache → envoyé à TON TorBox
    {
        const xml = '<rss><channel><item><title>WWE.RAW.2026.11.23.1080p.NF.WEB-DL.MULTi.AAC2.0.HFR.H.265-SkY</title>' +
            '<size>11000000000</size><torznab:attr name="infohash" value="' + 'e'.repeat(40) + '"/>' +
            '<torznab:attr name="magneturl" value="magnet:?xt=urn:btih:' + 'e'.repeat(40) + '&amp;tr=https%3A%2F%2Ftracker.test%2FPASSKEY123%2Fannounce"/></item></channel></rss>';
        comet._setAirDate('2026-11-24');
        const items = comet._parseTorznab(xml, true, 34, 47, 'YggReborn');
        comet._setAirDate(null);
        const t = Object.assign({}, items[0] || {}, { lang: 'MULTi (VF ?)', quality: '1080p' });
        const now = Date.parse('2026-11-26T08:00:00Z');
        const pick = comet._pushCandidate([t], '2026-11-24', now);
        const old = comet._pushCandidate([t], '2026-10-01', now);                       // trop vieux : non
        const cached = comet._pushCandidate([Object.assign({}, t, { cached: true })], '2026-11-24', now);
        const other = comet._pushCandidate([Object.assign({}, t, { source: 'Torrentio' })], '2026-11-24', now);
        const body = comet._multipartBody({ magnet: 'magnet:?xt=x', seed: '3' }, 'B');
        const okMagnet = items.length === 1 && /PASSKEY123/.test(items[0].magnet || '') && (items[0].magnet || '').indexOf('&amp;') < 0;
        if (!okMagnet || !pick || old || cached || other || body.indexOf('name="magnet"\r\n\r\nmagnet:?xt=x\r\n') < 0 || !/--B--\r\n$/.test(body)) {
            fails++; console.log('✗ Envoi auto TorBox → magnet ' + okMagnet + ' · choisi ' + !!pick + ' · vieux ' + !!old + ' · en cache ' + !!cached + ' · autre source ' + !!other);
        } else console.log('✓ Envoi auto à TorBox : Raw récent de YggReborn pas en cache choisi ; vieux, déjà prêt ou autre source : non');
    }
    // 9/12 (David) : le Raw du 07/12 de SkY écrit « Multi » n'a pas crié → VF sûre (groupe français connu, tracker FR)
    {
        const r = 'WWE.Monday.Night.Raw.2026.12.07.WEB.1080p.Multi.H265-SkY';
        const ygg = comet._langFor({ release: r, text: r, source: 'YggReborn' });
        const ygg2 = comet._langFor({ release: 'WWE.RAW.2026.11.23.1080p.NF.WEB-DL.MULTi.AAC2.0.HFR.H.265-SkY', text: 'WWE.RAW.2026.11.23.1080p.NF.WEB-DL.MULTi.AAC2.0.HFR.H.265-SkY', source: 'YGG' });
        const other = comet._langFor({ release: r, text: r, source: 'Torrentio' });
        const vostfr = comet._langFor({ release: 'WWE.Raw.2026.12.07.VOSTFR.1080p-SkY', text: 'WWE.Raw.2026.12.07.VOSTFR.1080p-SkY', source: 'YggReborn' });
        if (ygg !== 'VF (groupe SKY)' || ygg2 !== 'VF (groupe SKY)' || other !== 'MULTi (VF ?)' || vostfr) { fails++; console.log('✗ Raw SkY « Multi » → ' + [ygg, ygg2, other, vostfr].join(' | ')); }
        else console.log('✓ Raw SkY « Multi » / « MULTi » sur YGG = VF sûre (cri) ; ailleurs « VF ? » ; VOSTFR jamais');
    }
    // 26/11 : la carte d'enquête citait « WWE.NXT.2026.11.18 » → 666TVF l'écartait (autre date) → écran vide
    {
        const n = comet._noDates('proche : WWE.NXT.2026.11.18.1080p · v1.1.38 · 2026-11-25 · WWE.RAW.24.11.2026');
        if (/20\d\d[ ._-]\d\d[ ._-]\d\d/.test(n) || /\d{1,2}[ ._-]\d{1,2}[ ._-]20\d\d/.test(n) || n.indexOf('18/11') < 0) { fails++; console.log('✗ Dates dans l\'enquête → ' + n); }
        else console.log('✓ Enquête sans date complète (18/11) : la carte n\'est plus écartée comme « autre jour »');
    }
    // 26/11 : NXT S20E47 — la date prêtée par Frank passe avant TMDB (numérotation différente)
    {
        const saved = global.SCRAPER_SETTINGS;
        global.SCRAPER_SETTINGS = { air_dates_auto: JSON.stringify({ '20:47': '2026-11-25' }) };
        const d = comet._frankAirDate(20, 47), none = comet._frankAirDate(20, 46);
        global.SCRAPER_SETTINGS = { air_dates_auto: 'pas du json' };
        const bad = comet._frankAirDate(20, 47);
        global.SCRAPER_SETTINGS = saved;
        if (d !== '2026-11-25' || none !== null || bad !== null) { fails++; console.log('✗ Date prêtée par Frank → ' + d + ' / ' + none + ' / ' + bad); }
        else console.log('✓ NXT : la date de Frank (25/11) passe avant celle de TMDB');
    }
    // 26/11 : SmackDown de HEEL sur YggReborn, sans mot de langue → VF (groupe français connu)
    {
        const saved = { fetch: global.fetch, key: global.TMDB_API_KEY, settings: global.SCRAPER_SETTINGS };
        global.TMDB_API_KEY = 'K';
        global.SCRAPER_SETTINGS = { yggreborn: 'PK', air_dates_auto: JSON.stringify({ '28:47': '2026-11-20' }) };
        const json = o => ({ ok: true, json: async () => o, text: async () => (typeof o === 'string' ? o : JSON.stringify(o)) });
        global.fetch = async u => {
            if (u.includes('themoviedb') && u.includes('/find/')) return json({ tv_results: [{ id: 4325 }] });
            if (u.includes('themoviedb')) return json({ name: 'WWE SmackDown', original_name: 'WWE SmackDown', first_air_date: '1999-04-29' });
            if (u.includes('yggreborn')) return json('<rss><item><title>WWE.SmackDown.2026.11.20.NF.iNT.1080p.WEB.h265-HEEL</title><size>6000000000</size>'
                + '<torznab:attr name="infohash" value="' + '7'.repeat(40) + '"/></item>'
                + '<item><title>WWE.SmackDown.2026.11.13.NF.iNT.1080p.WEB.h265-HEEL</title><torznab:attr name="infohash" value="' + '8'.repeat(40) + '"/></item></rss>');
            return { ok: false, json: async () => null, text: async () => '' };
        };
        const out = await comet.getStreams('tt0227972', 'tv', 28, 47);
        global.fetch = saved.fetch; global.TMDB_API_KEY = saved.key; global.SCRAPER_SETTINGS = saved.settings;
        const ok = out.some(x => x.infoHash === '7'.repeat(40) && /VF \(groupe HEEL\)/.test(x.title)) && !out.some(x => x.infoHash === '8'.repeat(40));
        if (!ok) { fails++; console.log('✗ SmackDown HEEL → ' + out.map(x => x.title.split('\n').join(' / ')).join(' | ')); }
        else console.log('✓ SmackDown de HEEL (sans mot de langue) gardé en VF, celui du 13/11 écarté');
    }
    // Guetteur films (08/11) : une seule recherche YggReborn (titre FR) → releases au titre original ratées
    {
        const q = comet._yggQueries(["L'Odyssée 2026"], ["L'Odyssée", 'The Odyssey'], 2026, false);
        if (q.indexOf('The Odyssey 2026') < 0 || q.indexOf("L'Odyssee 2026") < 0 || q.length > 8) { fails++; console.log('✗ Recherches film → ' + JSON.stringify(q)); }
        else console.log('✓ Film : titre français ET titre original (avec l\'année) cherchés sur YggReborn');
    }
    // Frank en pause (09/11) : recherches et groupes sans lui
    {
        const q = comet._baseQueries(['La Quatrième Dimension', 'The Twilight Zone'], 1959, true, 3, 6);
        const want = ['La Quatrième Dimension S03E06', 'The Twilight Zone S03E06', 'La Quatrième Dimension S03', 'The Twilight Zone S03'];
        const f = comet._baseQueries(["L'Odyssée", 'The Odyssey'], 2026, false);
        if (JSON.stringify(q) !== JSON.stringify(want) || JSON.stringify(f) !== JSON.stringify(["L'Odyssée 2026", 'The Odyssey 2026'])) { fails++; console.log('✗ Recherches sans Frank → ' + JSON.stringify([q, f])); }
        else console.log('✓ Sans Frank : recherches TMDB (titre français + original, épisode puis saison)');
        const saved = global.SCRAPER_SETTINGS;
        global.SCRAPER_SETTINGS = { groups_fr_auto: 'NEWFR, mixio', groups_other_auto: 'BADTEAM' };
        const g = comet._groupsLists();
        global.SCRAPER_SETTINGS = saved;
        const ok = g.other.includes('BADTEAM') && g.fr.includes('NEWFR') && g.fr.includes('HEEL') && !g.other.includes('MIXIO') && g.fr.includes('MIXIO');
        const base = comet._groupsLists();
        if (!ok || !base.other.includes('MIXIO')) { fails++; console.log('✗ Groupes sans Frank → ' + JSON.stringify(g).slice(0, 300)); }
        else console.log('✓ Groupes : base intégrée (Mixio étranger) + ce que la Shield apprend (la lecture l\'emporte)');
    }
    // 16/11 (Cauldron) : autre film du même nom → écarté ; titre absent du nom → gardé
    {
        const tpl = loadTemplate(() => undefined);
        const comet = require(path.join(__dirname, '..', 'comet666.js'));
        for (const f of [tpl._sequelMismatch, comet._sequelMismatch]) {
            const cases = [
                ['Avatar.2.2022.MULTi.VFF.1080p.WEB', ['Avatar'], true],
                ['Dune.Part.Two.2024.MULTi.2160p', ['Dune'], true],
                ['Avatar.2009.MULTi.VFF.1080p.BluRay', ['Avatar'], false],
                ['Taken.2.2012.TRUEFRENCH.1080p', ['Taken 2'], false],
                ['Dune.Part.Two.2024.MULTi.2160p', ['Dune : Deuxième partie', 'Dune: Part Two'], false],
                ['Avatar.2.La.Voie.de.l.Eau.2022.MULTi.1080p', ["Avatar : La Voie de l'eau", 'Avatar: The Way of Water'], false],
                ['Street.Fighter.2026.MULTi.VFF.1080p.WEB', ['Street Fighter'], false]
            ];
            for (const [rel, titles, want] of cases) {
                if (f(rel, titles) !== want) { fails++; console.log('✗ Suite / même nom → ' + rel + ' attendu ' + want); }
            }
        }
        if (comet._releaseMatches('Avatar.2.2022.MULTi.1080p', ['Avatar'], 2009, false)) { fails++; console.log('✗ Comet : Avatar 2 gardé pour Avatar'); }
        console.log('✓ Autre film du même nom (suite) écarté, titre étranger ou absent gardé');
    }
    // 18/11 : plus de « HTTP 0 » muet : la cause donnée par Frank, sans adresse
    {
        const tpl = loadTemplate(() => undefined);
        const w = tpl._httpWhy;
        if (w({ status: 0, statusText: 'adresse introuvable (site fermé, déplacé ou bloqué par le fournisseur d\'accès)' }).indexOf('adresse introuvable') !== 0) { fails++; console.log('✗ cause réseau'); }
        if (w({ status: 404 }) !== 'HTTP 404') { fails++; console.log('✗ HTTP 404'); }
        if (w({ status: 0, statusText: 'https://secret.example/abc/manifest.json' }).indexOf('http') >= 0) { fails++; console.log('✗ adresse dans le diag'); }
        if (w(null) !== 'pas de réponse du serveur') { fails++; console.log('✗ réponse vide'); }
        console.log('✓ Diagnostic : la vraie cause au lieu de HTTP 0');
    }
    // 01/12 : Survivor Series jamais crié : le nom TMDB (« …: WarGames 2026 ») n'est pas celui des trackers
    {
        const T = ['WWE Survivor Series: WarGames 2026'];
        const ok = ['WWE.Survivor.Series.2026.FRENCH.1080p.WEB.H264-HEEL', 'Survivor Series War Games 2026 MULTi 1080p',
            'WWE Survivor Series WarGames 2026 FRENCH 2160p'];
        const ko = ['WWE.Survivor.Series.2025.FRENCH.1080p.WEB', 'WWE.Royal.Rumble.2026.FRENCH.1080p', 'WWE.Survivor.Series.FRENCH.1080p'];
        ok.forEach(r => { if (!comet._releaseMatches(r, T, 2026, false)) { fails++; console.log('✗ PLE non reconnu : ' + r); } });
        ko.forEach(r => { if (comet._releaseMatches(r, T, 2026, false)) { fails++; console.log('✗ PLE à tort : ' + r); } });
        if (comet._pleMatches('Survivor.2026.FRENCH.1080p', ['Survivor'], 2026)) { fails++; console.log('✗ film « Survivor » pris pour un PLE'); }
        const q = comet._yggQueries(['WWE Survivor Series: WarGames 2026 2026'], T, 2026, false);
        if (q[0] !== 'WWE survivor series 2026' || q[1] !== 'survivor series 2026') { fails++; console.log('✗ recherches PLE : ' + q.slice(0, 3).join(' | ')); }
        console.log('✓ PLE de la WWE : nom de l\'événement + bonne année');
    }
    // 01/12 : test du jour, source par source (C411, YggReborn, compte TorBox, AllDebrid)
    {
        const h = comet._sourceHealth([
            { name: 'Trackers', calls: 1, fails: 1, last: 'HTTP 502', items: 0 },
            { name: 'YggReborn', calls: 3, fails: 0, items: 30 },
            { name: 'TorBox', calls: 1, fails: 0, items: 0 },
            { name: 'AllDebrid', calls: 0, fails: 0, items: 0, skipped: true }
        ], k => k !== 'nope');
        const want = { C411: 'panne (HTTP 502)', YggReborn: 'ok 30', TorBox: 'vide', AllDebrid: 'pas interrogé' };
        if (JSON.stringify(h) !== JSON.stringify(want)) { fails++; console.log('✗ santé des sources : ' + JSON.stringify(h)); }
        const n = comet._sourceHealth([], k => k === 'yggreborn');
        if (n.C411 !== 'sans clé' || n.YggReborn !== 'pas interrogé') { fails++; console.log('✗ santé sans clé : ' + JSON.stringify(n)); }
        console.log('✓ Santé des sources : panne / vide / ok / sans clé');
    }
    {
        // 23/12 : Raw du 21/12 revenu chez HEEL sans « Monday Night » : trouvé avec le nom court, les vieux écartés
        const comet = require(path.join(__dirname, '..', 'comet666.js'));
        comet._setAirDate('2026-12-22');
        const t = ['WWE Monday Night RAW'];
        const ok = 'WWE.RAW.2026.12.21.NF.DEF.1080p.WEB.h265-HEEL';
        const q = comet._yggQueries([], t, 1993, true, 34, 52, '2026-12-22');
        if (!comet._releaseMatches(ok, t, 1993, true) || comet._dateMismatch(ok, '2026-12-22') || q.indexOf('WWE RAW 2026.12.21') < 0) { fails++; console.log('✗ Raw HEEL du 21/12 : ' + JSON.stringify(q)); }
        if (!comet._dateMismatch('WWE.RAW.2025.12.22.NF.DEF.1080p.WEB.h265-HEEL', '2026-12-22')) { fails++; console.log('✗ Raw HEEL de 2025 pas écarté'); }
        if (comet._showAliases(['WWE Smackdown!']).length) { fails++; console.log('✗ alias SmackDown inventé'); }
        console.log('✓ Raw HEEL : « WWE RAW » cherché et reconnu, l\'ancien écarté');
    }
    console.log(fails ? `\n${fails} cas piège(s) cassé(s)` : '\nTous les cas pièges passent');
    process.exit(fails ? 1 : 0);
})();
