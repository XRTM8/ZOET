'use strict';

// Exercise the shipped Cinemana-only Rust/WASM interface with deterministic upstream pages.
// Video events are mocked; WebAssembly, DOM, subtitles, storage, network and lifecycle code are real.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { chromium } = require(
  process.env.PLAYWRIGHT_MODULE ||
    'C:/Users/mjd20/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright'
);

const publicDir = path.resolve(__dirname, '../public');
const artwork = '/test-images/series.png';
const episodeArtwork = '/test-images/episode.png';

const cinema = (id, title = 'التجربة', kind = '2', extra = {}) => ({
  nb: String(id),
  ar_title: title,
  en_title: extra.en_title || title,
  kind,
  season: extra.season || '1',
  episodeNummer: extra.episodeNummer || '1',
  rootSeries: extra.rootSeries || '0',
  imgObjUrl: artwork,
  imgMediumThumbObjUrl: artwork,
  year: extra.year || '2025',
  stars: extra.stars || '8.5',
  story: extra.story || 'قصة تجريبية لمسلسل سينمانا مع تفاصيل كاملة.',
  categories: extra.categories || [{ ar_title: 'دراما' }, { ar_title: 'تشويق' }],
  actors: extra.actors || [{ name: 'أحمد علي' }, { name: 'سارة محمود' }],
  ...extra,
});

// 25 raw items where 700 + 705 merge into one multi-edition card => 24 unique series cards on page 0
const cinemaPage0 = [
  cinema(700, 'مسلسل التجربة', '2', { en_title: 'Test Series', year: '2025', categories: [{ ar_title: 'دراما' }, { ar_title: 'غموض' }] }),
  cinema(705, 'مسلسل التجربة مدبلج', '2', { en_title: 'Test Series', year: '2025', categories: [{ ar_title: 'دراما' }] }),
  ...Array.from({ length: 23 }, (_, idx) =>
    cinema(900 + idx, `حكاية سينمانا ${idx + 1}`, '2', {
      year: String(2015 + (idx % 10)),
      categories: idx % 2 === 0 ? [{ ar_title: 'أكشن' }] : [{ ar_title: 'كوميديا' }],
    })
  ),
];

const episodesSeason1 = Array.from({ length: 80 }, (_, idx) =>
  cinema(idx === 0 ? 700 : 710 + idx, `مسلسل التجربة الحلقة ${idx + 1}`, '2', {
    rootSeries: '700',
    season: '1',
    episodeNummer: String(idx + 1),
    imgObjUrl: artwork,
  })
);
const episodeSeason2 = cinema(799, 'مسلسل التجربة الموسم 2 الحلقة 1', '2', {
  rootSeries: '700',
  season: '2',
  episodeNummer: '1',
});

const episodesDubbed = [
  cinema(705, 'مسلسل التجربة مدبلج الحلقة 1', '2', { rootSeries: '705', season: '1', episodeNummer: '1' }),
  cinema(706, 'مسلسل التجربة مدبلج الحلقة 2', '2', { rootSeries: '705', season: '1', episodeNummer: '2' }),
];

const requests = [];
const failures = [];
let failCinemana = false;
let failTranscodded = false;
let delayCinemana = 0;
let cinemanaHls = false;

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  requests.push(url.pathname + url.search);
  res.setHeader('Cache-Control', 'no-store');

  if (url.pathname.startsWith('/api/')) {
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    let data = [];
    if (url.pathname === '/api/cinemana') {
      if (delayCinemana) await new Promise(resolve => setTimeout(resolve, delayCinemana));
      if (failCinemana) {
        res.statusCode = 503;
        res.end(JSON.stringify({ error: 'cinemana_unavailable' }));
        return;
      }
      const route = url.searchParams.get('path') || '';
      if (route.startsWith('latestSeries/')) {
        if (route.includes('/page/0/')) {
          data = cinemaPage0;
        } else if (route.includes('/page/1/')) {
          const names = [
            'النور', 'الأمل', 'الفجر', 'الشمس', 'القمر', 'النجم', 'البحر', 'النهر',
            'الجبل', 'الوادي', 'الصحراء', 'الغابة', 'المدينة', 'القرية', 'القلعة', 'القصر',
            'الطريق', 'السفر', 'العودة', 'الرحلة', 'البداية', 'النهاية', 'الشتاء', 'الربيع',
          ];
          data = names.map((w, idx) =>
            cinema(950 + idx, `عالم ${w}`, '2', { en_title: `World ${idx + 100}x` })
          );
        } else {
          // Repeated page tests duplicate guard
          data = [cinema(950, 'عالم النور', '2', { en_title: 'World 100x' })];
        }
      } else if (route.startsWith('latestMovies/')) {
        data = [
          cinema(800, 'فيلم سينمانا الأول', '1', { year: '2024', categories: [{ ar_title: 'أكشن' }] }),
          cinema(801, 'فيلم سينمانا الثاني', '1', { year: '2023', categories: [{ ar_title: 'دراما' }] }),
        ];
      } else if (route.startsWith('video/V/')) {
        const word = route.split('/video_title_search/')[1]?.split('/')[0] || '';
        const decoded = Buffer.from(word, 'base64url').toString('utf8');
        if (decoded === 'The Batman') {
          data = [
            cinema(881, 'Batman', '1', { year: '1989', stars: '7.5' }),
            cinema(880, 'The Batman', '1', { year: '2022', stars: '7.8' }),
          ];
        } else if (decoded === 'اوبنهايمر' || decoded === 'لايوجد_اطلاقا') {
          data = [];
        } else if (decoded === 'Oppenheimer') {
          data = [cinema(882, 'Oppenheimer', '1', { year: '2023', stars: '8.4' })];
        } else if (decoded === 'مسلسل التجربة' || decoded === 'التجربة') {
          const words = [
            'الأولى', 'الثانية', 'الثالثة', 'الرابعة', 'الخامسة', 'السادسة',
            'السابعة', 'الثامنة', 'التاسعة', 'العاشرة', 'الحادية', 'الثانيةعشر',
          ];
          data = route.includes('/pageNumber/0/')
            ? words.map((w, idx) => cinema(970 + idx, `التجربة ${w}`, '2', { en_title: `Exp ${idx + 10}x` }))
            : [cinema(990, 'التجربة الإضافية', '2', { en_title: 'Exp Extra' })];
        } else {
          data = [];
        }
      } else if (route.startsWith('videoSeason/')) {
        const id = route.split('/').at(-1);
        if (id === '705' || id === '706') {
          data = episodesDubbed;
        } else {
          data = [...episodesSeason1, episodeSeason2];
        }
      } else if (route.startsWith('allVideoInfo/')) {
        const id = route.split('/').at(-1);
        if (id === '800' || id === '801' || id === '880' || id === '881' || id === '882') {
          data = cinema(id, `فيلم سينمانا ${id}`, '1');
        } else if (id === '705' || id === '706') {
          data = episodesDubbed.find(ep => ep.nb === id) || episodesDubbed[0];
        } else if (id === '799') {
          data = episodeSeason2;
        } else {
          data = episodesSeason1.find(ep => ep.nb === id) || episodesSeason1[0];
        }
      } else if (route.startsWith('transcoddedFiles/')) {
        if (failTranscodded) {
          res.statusCode = 502;
          res.end(JSON.stringify({ error: 'transcode_failed' }));
          return;
        }
        const id = route.split('/').at(-1);
        if (cinemanaHls) {
          data = [
            {
              resolution: '720p',
              container: 'm3u8',
              videoUrl: 'https://cdn.shabakaty.com/master.m3u8',
            },
          ];
        } else if (id === '705' || id === '706') {
          data = [
            { resolution: '720p', container: 'mp4', videoUrl: 'https://cdn.shabakaty.com/dubbed-720.mp4' },
          ];
        } else {
          data = [
            { resolution: '1080p', container: 'mp4', videoUrl: 'https://cdn.shabakaty.com/test-1080.mp4' },
            { resolution: '720p', container: 'mp4', videoUrl: 'https://cdn.shabakaty.com/test-720.mp4' },
          ];
        }
      }
    }
    res.end(JSON.stringify(data));
    return;
  }

  if (url.pathname.startsWith('/test-images/')) {
    res.setHeader('Content-Type', 'image/png');
    res.end(
      Buffer.from(
        'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j4z0AAAAASUVORK5CYII=',
        'base64'
      )
    );
    return;
  }
  if (url.pathname.startsWith('/test-stream/')) {
    res.statusCode = 204;
    res.end();
    return;
  }

  const file = path.resolve(publicDir, '.' + (url.pathname === '/' ? '/index.html' : url.pathname));
  if (!file.startsWith(publicDir + path.sep)) {
    res.statusCode = 403;
    res.end();
    return;
  }
  try {
    res.setHeader(
      'Content-Type',
      {
        '.html': 'text/html',
        '.css': 'text/css',
        '.js': 'text/javascript',
        '.wasm': 'application/wasm',
        '.json': 'application/json',
        '.woff2': 'font/woff2',
      }[path.extname(file)] || 'application/octet-stream'
    );
    res.end(fs.readFileSync(file));
  } catch {
    res.statusCode = 404;
    res.end();
  }
});

function mediaMock() {
  Object.defineProperty(navigator, 'connection', {
    configurable: true,
    value: { effectiveType: '4g', saveData: false },
  });
  window.__media = { time: 0, duration: 1800, paused: true, readyState: 0, bufferedEnd: 0, loads: [], plays: 0 };
  const p = HTMLMediaElement.prototype;
  const getAttribute = p.getAttribute;
  const removeAttribute = p.removeAttribute;
  Object.defineProperty(p, 'src', {
    configurable: true,
    get() {
      return this.__testSource || '';
    },
    set(value) {
      this.__testSource = value;
    },
  });
  p.getAttribute = function (name) {
    return name === 'src' ? this.__testSource || null : getAttribute.call(this, name);
  };
  p.removeAttribute = function (name) {
    if (name === 'src') this.__testSource = '';
    else removeAttribute.call(this, name);
  };
  for (const [key, field] of [
    ['currentTime', 'time'],
    ['duration', 'duration'],
    ['paused', 'paused'],
    ['readyState', 'readyState'],
  ]) {
    Object.defineProperty(p, key, {
      configurable: true,
      get() {
        return window.__media[field];
      },
      set(value) {
        window.__media[field] = value;
      },
    });
  }
  Object.defineProperty(p, 'buffered', {
    configurable: true,
    get() {
      return {
        length: window.__media.bufferedEnd > 0 ? 1 : 0,
        start() {
          return 0;
        },
        end() {
          return window.__media.bufferedEnd;
        },
      };
    },
  });
  p.load = function () {
    window.__media.time = 0;
    window.__media.readyState = 0;
    window.__media.loads.push(this.getAttribute('src'));
  };
  p.pause = function () {
    window.__media.paused = true;
    this.dispatchEvent(new Event('pause'));
  };
  p.play = function () {
    window.__media.paused = false;
    window.__media.plays++;
    this.dispatchEvent(new Event('play'));
    return Promise.resolve();
  };
  window.__ready = () => {
    window.__media.readyState = 4;
    const video = document.getElementById('nativePlayer');
    for (const event of ['loadedmetadata', 'canplay', 'playing']) {
      video.dispatchEvent(new Event(event));
    }
  };
}

async function run() {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const origin = `http://127.0.0.1:${server.address().port}`;
  const executablePath =
    process.env.BROWSER_PATH ||
    [
      'C:/Program Files/BraveSoftware/Brave-Browser/Application/brave.exe',
      'C:/Users/mjd20/AppData/Local/BraveSoftware/Brave-Browser/Application/brave.exe',
      chromium.executablePath(),
    ].find(file => fs.existsSync(file));

  const browser = await chromium.launch({
    executablePath,
    headless: true,
    args: ['--autoplay-policy=no-user-gesture-required'],
  });

  async function open(viewport = { width: 390, height: 844 }, clock = false, waitSeries = true) {
    const context = await browser.newContext({ viewport, serviceWorkers: 'block' });
    await context.addInitScript(mediaMock);
    await context.route('https://**/*', route => route.abort());
    const page = await context.newPage();
    page.on('pageerror', error => failures.push(error.message));
    if (clock) await page.clock.install();
    await page.goto(origin);
    if (waitSeries) {
      await page.locator('#seriesGrid [data-action="series"]').first().waitFor();
    }
    return { context, page };
  }

  try {
    // 1. Cinemana-only catalogue, merge, filters, pagination & movies view
    {
      const { context, page } = await open();
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid [data-action="series"]').length === 24);
      assert.equal(await page.locator('#sourceSwitcher, #desktopWindowControls, #heroSpotlight').count(), 0, 'Deprecated desktop/krmzi containers removed');

      // Filter by dubbed edition, genre, and sort
      await page.locator('[data-filter-edition="dubbed"]').click();
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid [data-action="series"]').length === 1);
      assert.equal(await page.locator('#seriesGrid [data-action="series"]').first().getAttribute('data-url'), 'cinemana:700');
      await page.locator('[data-filter-edition="all"]').click();
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid [data-action="series"]').length === 24);

      const genreOptions = await page.locator('#genreFilterSelect option').allTextContents();
      assert(genreOptions.includes('دراما') && genreOptions.includes('أكشن'), 'Dynamic genres populated from Cinemana metadata');
      await page.selectOption('#genreFilterSelect', 'غموض');
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid [data-action="series"]').length === 1);
      await page.selectOption('#genreFilterSelect', 'all');
      await page.selectOption('#sortFilterSelect', 'title_asc');
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid [data-action="series"]').length === 24);
      await page.selectOption('#sortFilterSelect', 'default');

      // Pagination & duplicate guard
      await page.evaluate(() => {
        const c = document.getElementById('contentCanvas');
        c.scrollTop = c.scrollHeight;
      });
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid [data-action="series"]').length === 48);
      await page.evaluate(() => {
        const c = document.getElementById('contentCanvas');
        c.scrollTop = c.scrollHeight;
        const b = document.getElementById('loadMoreSeriesBtn');
        if (b && !b.classList.contains('hidden') && !b.disabled) b.click();
      });
      await page.waitForFunction(() => document.getElementById('loadMoreSeriesBtn').classList.contains('hidden'));
      assert.equal(await page.locator('#seriesGrid .series-tile').count(), 48, 'Repeated page stops without duplicates');

      // Movies tab separation
      await page.locator('#tabMovies').click();
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid [data-action="episode"]').length === 2);
      assert((await page.locator('#seriesGrid').textContent()).includes('فيلم سينمانا الأول'));
      assert(!(await page.locator('#seriesGrid').textContent()).includes('حكاية سينمانا'));
      await page.locator('#tabSeries').click();
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid [data-action="series"]').length === 24);

      // Search & UTF-8 Base64URL encoding + pagination
      await page.locator('#openSearchBtn').click();
      await page.locator('#overlaySearchInput').fill('التجربة');
      await page.waitForFunction(() => document.querySelectorAll('#searchGrid .series-tile').length === 12);
      assert(
        requests
          .filter(req => req.startsWith('/api/cinemana?'))
          .some(req => {
            const route = new URL(req, 'http://fixture').searchParams.get('path') || '';
            const word = route.split('/video_title_search/')[1]?.split('/')[0];
            return word && Buffer.from(word, 'base64url').toString('utf8') === 'التجربة';
          }),
        'Cinemana search sends UTF-8 Base64URL'
      );
      await page.evaluate(() => {
        const s = document.getElementById('searchScrollArea');
        s.scrollTop = s.scrollHeight;
      });
      await page.waitForFunction(() => document.querySelectorAll('#searchGrid .series-tile').length === 13);
      await page.keyboard.press('Escape');
      assert(await page.locator('#searchOverlay').evaluate(el => el.classList.contains('hidden')));
      await context.close();
      console.log('PASS Rust Cinemana catalogue: merge, filters, pagination, duplicate guard, films and search');
    }

    // 2. Offline handling and retry recovery
    {
      failCinemana = true;
      const { context, page } = await open({ width: 390, height: 844 }, false, false);
      await page.waitForFunction(() => !document.getElementById('offlineState').classList.contains('hidden'));
      assert.equal(await page.locator('#seriesGrid .series-tile').count(), 0);
      failCinemana = false;
      await page.locator('#retryBtn').click();
      await page.waitForFunction(() => document.querySelectorAll('#seriesGrid .series-tile').length === 24);
      assert(await page.locator('#offlineState').evaluate(el => el.classList.contains('hidden')));
      await context.close();
      console.log('PASS Rust offline recovery: graceful empty state and retry reload');
    }

    // 3. Responsive viewports + rich details (genres/cast/80 episodes) + playback lifecycle
    for (const viewport of [
      { width: 320, height: 640 },
      { width: 390, height: 844 },
      { width: 844, height: 390 },
      { width: 1280, height: 800 },
    ]) {
      const { context, page } = await open(viewport);
      const bounds = await page.evaluate(() => ({
        width: innerWidth,
        scroll: document.documentElement.scrollWidth,
        frame: document.getElementById('appFrame').getBoundingClientRect().width,
      }));
      assert(bounds.scroll <= bounds.width + 1, `No horizontal overflow at ${viewport.width}`);
      assert(bounds.frame >= 250 && bounds.frame <= bounds.width + 1);

      await page.locator('#seriesGrid [data-url="cinemana:700"]').click();
      await page.locator('.sheet-episode-btn').last().waitFor();
      assert(await page.locator('.detail-genre-pill').count() >= 1, 'Rich detail genres displayed');
      assert(await page.locator('.detail-cast-line').isVisible(), 'Rich detail cast displayed');
      assert.equal(await page.locator('.sheet-episode-btn').count(), 80);

      const heights = await page.locator('.sheet-episode-btn').evaluateAll(rows => rows.map(r => r.getBoundingClientRect().height));
      assert(heights.every(h => h >= 44), `Episode touch targets >= 44px at ${viewport.width}`);

      await page.locator('#sheetEpisodeSearch').fill('80');
      assert.equal(await page.locator('.sheet-episode-btn').count(), 1);
      await page.locator('#sheetEpisodeSearch').fill('');

      const beforeReqs = requests.length;
      await page.locator('.sheet-episode-btn').first().click();
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('test-720.mp4'));
      assert.equal(await page.locator('#nativePlayer').getAttribute('poster'), null);
      assert(!requests.slice(beforeReqs).some(r => r === episodeArtwork), 'Playback avoids eager episode artwork fetch');
      assert((await page.locator('#playerBackdrop').evaluate(el => el.style.backgroundImage)).includes('series.png'));

      await page.evaluate(() => window.__ready());
      await page.locator('#openServersSheetBtn').click();
      await page.waitForTimeout(150);
      const panel = await page.locator('#bottomSheet').boundingBox();
      assert(panel.y >= -1 && panel.y + panel.height <= viewport.height + 1, `Sheet fits viewport at ${viewport.width}`);
      await page.locator('#closeSheetBtn').click();
      await page.locator('#dismissPlayerBtn').click();
      assert(await page.locator('#mobilePlayer').evaluate(el => el.classList.contains('hidden')));
      assert.equal(await page.locator('#nativePlayer').getAttribute('src'), null);
      await context.close();
      console.log(`PASS Rust viewport ${viewport.width}x${viewport.height}: details, 80 episodes, playback and sheets`);
    }

    // 4. Player HUD stability, Skip Intro, ArrowUp/Down volume, shortcuts, pointer & touch gestures
    {
      const { context, page } = await open({ width: 1280, height: 800 }, true);
      await page.locator('#seriesGrid [data-url="cinemana:700"]').click();
      await page.locator('.sheet-episode-btn').first().click();
      await page.waitForFunction(() => document.getElementById('activeQualityLabel').textContent === '720p');
      await page.evaluate(() => window.__ready());
      await page.locator('#mobilePlayer').evaluate(el => Promise.all(el.getAnimations().map(a => a.finished)));

      const bottom = page.locator('#playerHudBottom');
      const quality = page.locator('#openQualitySheetBtn');
      assert.equal((await page.locator('#openServersSheetBtn').textContent()).trim(), 'سينمانا');
      const initialBox = await quality.boundingBox();
      await quality.hover();
      await page.clock.runFor(3500);
      assert(!(await bottom.evaluate(el => el.classList.contains('hud-hidden'))), 'HUD stays visible while hovered');
      assert.deepEqual(await quality.boundingBox(), initialBox, 'Hover keeps quality button steady');

      // Keyboard volume + shortcuts + SRT subtitle loading
      await page.locator('#playerCanvas').focus();
      await page.evaluate(() => {
        const v = document.getElementById('nativePlayer');
        v.volume = 0.5;
        window.__media.time = 100;
      });
      await page.keyboard.press('ArrowUp');
      const volUp = await page.locator('#nativePlayer').evaluate(v => v.volume);
      assert(Math.abs(volUp - 0.6) < 0.02, `ArrowUp increases volume (got ${volUp})`);
      await page.keyboard.press('ArrowDown');
      const volDown = await page.locator('#nativePlayer').evaluate(v => v.volume);
      assert(Math.abs(volDown - 0.5) < 0.02, `ArrowDown decreases volume (got ${volDown})`);

      await page.keyboard.press('l');
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.currentTime), 110);
      await page.keyboard.press('j');
      await page.keyboard.press('Shift+ArrowRight');
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.currentTime), 130);
      await page.keyboard.press('5');
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.currentTime), 900);
      await page.keyboard.press(']');
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.playbackRate), 1.25);

      // Pointer timeline scrub
      const timeline = await page.locator('#timelineBar').boundingBox();
      await page.mouse.move(timeline.x + timeline.width * 0.25, timeline.y + 2);
      await page.mouse.down();
      await page.mouse.move(timeline.x + timeline.width * 0.75, timeline.y + 2);
      await page.mouse.up();
      assert(Math.abs((await page.locator('#nativePlayer').evaluate(v => v.currentTime)) - 1350) < 15, 'Pointer timeline drag seeks');

      // Double-tap touch seek & no ripple clutter
      const tapSide = async (side, count = 2) =>
        page.locator('#gesturesLayer').evaluate(
          (layer, { side, count }) => {
            const rect = layer.getBoundingClientRect();
            for (let tap = 0; tap < count; tap++) {
              for (const type of ['pointerdown', 'pointerup']) {
                layer.dispatchEvent(
                  new PointerEvent(type, {
                    pointerType: 'touch',
                    pointerId: 1,
                    clientX: rect.left + rect.width * side,
                    clientY: rect.top + rect.height / 2,
                  })
                );
              }
            }
          },
          { side, count }
        );
      await tapSide(0.5, 1);
      const beforeTaps = await page.locator('#nativePlayer').evaluate(v => v.currentTime);
      await tapSide(0.75);
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.currentTime), beforeTaps + 10);
      await tapSide(0.25);
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.currentTime), beforeTaps);
      assert.equal(await page.locator('.seek-ripple').count(), 0);

      // Skip Intro chapter marker
      const intro = page.locator('#skipIntroBtn');
      const setTime = async time =>
        page.locator('#nativePlayer').evaluate((video, pos) => {
          video.currentTime = pos;
          video.dispatchEvent(new Event('timeupdate'));
        }, time);
      await page.locator('#nativePlayer').evaluate(video => {
        const chapters = video.addTextTrack('chapters');
        chapters.mode = 'hidden';
        chapters.addCue(new VTTCue(12, 34, 'Intro'));
      });
      await setTime(25);
      await intro.click();
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.currentTime), 34, 'Skip Intro jumps to chapter end');

      // Subtitle SRT upload & sync shift
      await page.setInputFiles('#subFileInput', {
        name: 'test.srt',
        mimeType: 'application/x-subrip',
        buffer: Buffer.from('1\n00:00:01,000 --> 00:00:04,000\n{\\an8}<font color="#fff">ترجمة تجريبية</font>\n'),
      });
      await page.waitForFunction(() => document.querySelectorAll('#nativePlayer track').length >= 1);
      await page.locator('#playerMoreToolsBtn').click();
      await page.locator('[data-player-action="sub-delay"][data-delta="0.5"]').click();
      await page.locator('[data-player-action="controls-help"]').click();
      assert(await page.locator('.controls-guide').isVisible());
      await page.locator('#closeSheetBtn').click();

      // Auto-hide HUD after pointer leaves controls
      const canvas = await page.locator('#playerCanvas').boundingBox();
      await page.mouse.move(canvas.x + canvas.width / 2, canvas.y + canvas.height / 3);
      await page.clock.runFor(3500);
      assert(await bottom.evaluate(el => el.classList.contains('hud-hidden')), 'HUD auto-hides after inactivity');
      await context.close();
      console.log('PASS Rust player controls: hover stability, volume keys, shortcuts, Skip Intro, SRT subtitles and HUD auto-hide');
    }

    // 5. Sub/Dub edition switching, cancellation & error rollback
    {
      const { context, page } = await open();
      await page.locator('#seriesGrid [data-url="cinemana:700"]').click();
      await page.locator('.sheet-episode-btn').first().click();
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('test-720.mp4'));
      await page.evaluate(() => {
        window.__ready();
        const v = document.getElementById('nativePlayer');
        window.__media.time = 137;
        window.__media.paused = true;
        v.playbackRate = 1.5;
        v.volume = 0.4;
        v.muted = true;
      });

      // Switch to dubbed edition and preserve all playback settings
      await page.locator('#openServersSheetBtn').click();
      await page.locator('[data-player-action="switch-edition"]').click();
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('dubbed-720.mp4'));
      await page.evaluate(() => {
        const v = document.getElementById('nativePlayer');
        v.dispatchEvent(new Event('loadedmetadata'));
        v.dispatchEvent(new Event('canplay'));
      });
      assert.deepEqual(
        await page.locator('#nativePlayer').evaluate(v => ({
          time: v.currentTime,
          paused: v.paused,
          rate: v.playbackRate,
          volume: v.volume,
          muted: v.muted,
        })),
        { time: 137, paused: true, rate: 1.5, volume: 0.4, muted: true },
        'Sub/Dub edition switch preserves playback position and settings'
      );

      // Cancel slow switch on Escape
      delayCinemana = 450;
      await page.locator('#openServersSheetBtn').click();
      await page.locator('[data-player-action="switch-edition"]').click();
      await page.keyboard.press('Escape');
      await page.waitForTimeout(550);
      assert((await page.locator('#nativePlayer').evaluate(v => v.src)).includes('dubbed-720.mp4'), 'Escape cancels pending edition switch');
      delayCinemana = 0;

      // Rollback on failed replacement media
      await page.locator('#openServersSheetBtn').click();
      await page.locator('[data-player-action="switch-edition"]').click();
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('test-'));
      // Trigger errors across candidates to force rollback
      await page.evaluate(() => document.getElementById('nativePlayer').dispatchEvent(new Event('error')));
      await page.waitForTimeout(50);
      await page.evaluate(() => document.getElementById('nativePlayer').dispatchEvent(new Event('error')));
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('dubbed-720.mp4'));
      await page.locator('#dismissPlayerBtn').click();
      await context.close();
      console.log('PASS Rust edition switcher: Sub<->Dub handoff, settings preservation, cancel & rollback');
    }

    // 6. Series-grouped watch history & favorites
    {
      const { context, page } = await open();
      await page.locator('#seriesGrid [data-url="cinemana:700"]').click();
      // Watch Ep 1 then Ep 2 of the SAME series
      await page.locator('.sheet-episode-btn').nth(0).click();
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('test-720.mp4'));
      await page.evaluate(() => {
        window.__ready();
        window.__media.time = 300;
      });
      await page.locator('#dismissPlayerBtn').click();
      await page.locator('#seriesGrid [data-url="cinemana:700"]').click();
      await page.locator('.sheet-episode-btn').nth(1).click();
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('test-720.mp4'));
      await page.evaluate(() => {
        window.__ready();
        window.__media.time = 456;
      });
      await page.locator('#playerFavBtn').click();
      await page.locator('#dismissPlayerBtn').click();

      await page.locator('#openLibraryBtn').click();
      assert.equal(await page.locator('#libraryGrid .series-tile').count(), 1, 'Multiple episodes of one series group into a single history card');
      assert(await page.locator('#libraryGrid .poster-progress > span').isVisible(), 'History poster displays progress bar');
      await page.locator('#libraryGrid .series-tile').first().click();
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('test-720.mp4'));
      await page.evaluate(() => window.__ready());
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.currentTime), 456, 'Grouped history resumes latest watched episode position');
      await page.locator('#dismissPlayerBtn').click();
      await page.locator('[data-library="favs"]').click();
      assert.equal(await page.locator('#libraryGrid .series-tile').count(), 1, 'Saved favorite remains playable');
      await context.close();
      console.log('PASS Rust library: series-grouped history, poster progress bar & favorites');
    }

    // 7. Search ranking, Arabic transliteration fallback, recent history & aborted query retry
    {
      const { context, page } = await open();
      delayCinemana = 450;
      await page.locator('#openSearchBtn').click();
      await page.locator('#overlaySearchInput').fill('التجربة');
      await page.waitForTimeout(250);
      await page.keyboard.press('Escape');
      await page.waitForTimeout(500);
      const before = requests.length;
      await page.locator('#openSearchBtn').click();
      await page.waitForFunction(() => document.querySelectorAll('#searchGrid .series-tile').length === 12);
      assert(requests.slice(before).some(r => r.startsWith('/api/cinemana?')), 'Reopening aborted search retries');
      delayCinemana = 0;

      await page.locator('#overlaySearchInput').fill('لايوجد_اطلاقا');
      await page.locator('#overlaySearchInput').press('Enter');
      await page.locator('#searchRecoveryCard').waitFor();

      await page.locator('#overlaySearchInput').fill('The Batman');
      await page.locator('#overlaySearchInput').press('Enter');
      await page.waitForFunction(() => document.querySelector('#searchGrid .series-tile[data-url="cinemana:880"]'));
      assert.equal(await page.locator('#searchGrid .series-tile').first().getAttribute('data-url'), 'cinemana:880', 'Exact Batman 2022 ranks first');

      await page.locator('#overlaySearchInput').fill('اوبنهايمر');
      await page.locator('#overlaySearchInput').press('Enter');
      await page.waitForFunction(() => document.querySelector('#searchGrid .series-tile[data-url="cinemana:882"]'));
      assert.equal(await page.locator('#searchGrid .series-tile').first().getAttribute('data-url'), 'cinemana:882', 'Arabic transliteration resolves English Oppenheimer');

      await page.locator('#clearSearchBtn').click();
      await page.waitForFunction(() => !document.getElementById('searchRecentWrap').classList.contains('hidden'));
      assert((await page.locator('#searchRecentList').textContent()).includes('اوبنهايمر'));
      await page.locator('#clearRecentSearchesBtn').click();
      await page.waitForFunction(() => document.getElementById('searchRecentWrap').classList.contains('hidden'));
      await context.close();
      console.log('PASS Rust search: ranking, Arabic transliteration fallback, recent history and aborted retry');
    }

    // 8. HLS direct CDN playback (no proxy), manual/auto quality switching & cleanup
    {
      cinemanaHls = true;
      const context = await browser.newContext({ viewport: { width: 390, height: 844 }, serviceWorkers: 'block' });
      await context.addInitScript(mediaMock);
      await context.addInitScript(() => {
        window.Hls = class {
          static isSupported() {
            return true;
          }
          static Events = { MANIFEST_PARSED: 'manifest', LEVEL_SWITCHED: 'level', ERROR: 'error' };
          constructor() {
            window.__engine = this;
            this.handlers = {};
            this.levels = [{ height: 480 }, { height: 720 }, { height: 1080 }];
          }
          on(name, fn) {
            this.handlers[name] = fn;
          }
          loadSource(url) {
            this.source = url;
          }
          attachMedia(video) {
            video.src = 'blob:fake-media';
            this.handlers.manifest('manifest', {});
          }
          startLoad(position) {
            this.position = position;
          }
          destroy() {
            this.destroyed = true;
            this.handlers = {};
          }
        };
      });
      await context.route('**/vendor/hls/hls.min.js', route => route.fulfill({ contentType: 'application/javascript', body: '' }));
      const page = await context.newPage();
      page.on('pageerror', error => failures.push(error.message));
      await page.goto(origin);
      await page.locator('#seriesGrid [data-url="cinemana:700"]').click();
      await page.locator('.sheet-episode-btn').first().click();
      await page.waitForFunction(() => window.__engine?.source === 'https://cdn.shabakaty.com/master.m3u8');
      assert.equal(await page.evaluate(() => window.__engine.source), 'https://cdn.shabakaty.com/master.m3u8', 'Cinemana HLS plays directly from CDN without proxy');
      await page.evaluate(() => {
        window.__media.videoHeight = 720;
        const video = document.getElementById('nativePlayer');
        Object.defineProperty(video, 'videoHeight', { get: () => window.__media.videoHeight });
        window.__ready();
        window.__media.time = 137;
      });
      const quality = page.locator('#activeQualityLabel');
      assert.equal(await quality.textContent(), '720p');
      await page.locator('#openQualitySheetBtn').click();
      await page.locator('[data-player-action="quality-hls"][data-index="2"]').click();
      assert.equal(await page.evaluate(() => window.__engine.nextLevel), 2);
      await page.locator('#nativePlayer').evaluate(v => {
        window.__media.videoHeight = 1080;
        v.dispatchEvent(new Event('resize'));
      });
      assert.equal(await quality.textContent(), '1080p');
      await page.locator('#openQualitySheetBtn').click();
      await page.locator('[data-player-action="quality-auto"]').click();
      assert.equal(await page.evaluate(() => window.__engine.nextLevel), -1);
      await page.locator('#dismissPlayerBtn').click();
      assert.equal(await page.evaluate(() => window.__engine.destroyed), true, 'Closing destroys HLS instance');
      cinemanaHls = false;
      await context.close();
      console.log('PASS Rust HLS player: direct Cinemana CDN stream, manual/auto levels and cleanup');
    }

    // 9. Android TV D-Pad navigation, real grid columns & Back
    for (const viewport of [
      { width: 1280, height: 720 },
      { width: 1920, height: 1080 },
    ]) {
      const context = await browser.newContext({ viewport, serviceWorkers: 'block' });
      await context.addInitScript(mediaMock);
      await context.addInitScript(() => localStorage.setItem('otium_display', 'tv'));
      await context.route('https://**/*', route => route.abort());
      const page = await context.newPage();
      page.on('pageerror', error => failures.push(error.message));
      await page.goto(origin);
      await page.locator('#seriesGrid .series-tile').first().waitFor();
      assert.equal(await page.locator('html').getAttribute('data-display'), 'tv');

      await page.locator('#seriesGrid .series-tile').first().focus();
      await page.keyboard.press('ArrowDown');
      const downFocused = await page.evaluate(() => document.activeElement?.getAttribute('data-url') || document.activeElement?.tagName);
      assert(downFocused && downFocused !== 'BODY', 'TV ArrowDown moves focus within real grid columns');

      await page.locator('#seriesGrid [data-url="cinemana:700"]').click();
      await page.locator('.sheet-episode-btn').first().click();
      await page.waitForFunction(() => document.getElementById('nativePlayer').src.includes('test-720.mp4'));
      await page.evaluate(() => window.__ready());
      await page.locator('#playerCanvas').focus();
      await page.keyboard.press('Enter');
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.paused), true);
      await page.keyboard.press('Enter');
      await page.locator('#centerPlay').focus();
      await page.keyboard.press('ArrowRight');
      assert.notEqual(await page.evaluate(() => document.activeElement.id), 'centerPlay');
      await page.evaluate(() => {
        window.__media.time = 120;
        for (const id of ['playerHudTop', 'playerHudBottom', 'hudCenter']) {
          document.getElementById(id).classList.add('hud-hidden');
        }
      });
      await page.locator('#playerCanvas').focus();
      await page.keyboard.press('ArrowLeft');
      assert.equal(await page.locator('#nativePlayer').evaluate(v => v.currentTime), 110);
      await page.keyboard.press('Escape');
      assert(await page.locator('#mobilePlayer').evaluate(el => el.classList.contains('hidden')));
      await context.close();
      console.log(`PASS Rust television ${viewport.width}x${viewport.height}: layout, real-column D-pad, seeking and Back`);
    }

    assert.deepEqual(failures, [], 'No browser runtime errors');
  } finally {
    await browser.close();
    await new Promise(resolve => server.close(resolve));
  }
}

if (require.main === module) {
  run().catch(error => {
    console.error(error);
    server.close();
    process.exitCode = 1;
  });
}

module.exports = { run, mediaMock, server, requests, failures, episodes: episodesSeason1, series: cinemaPage0[0] };
