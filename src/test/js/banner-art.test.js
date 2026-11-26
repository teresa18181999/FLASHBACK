const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const root = path.resolve(__dirname, '../../main/webapp/assets');
const source = fs.readFileSync(path.join(root, 'js/app.js'), 'utf8');
const css = fs.readFileSync(path.join(root, 'css/app.css'), 'utf8');
const functionSource = source.match(/    function bannerArt\(typeName\) \{[\s\S]*?\n    \}/)[0];
const bannerArt = vm.runInNewContext(`(${functionSource})`);
const types = ['Viaje', 'Festival', 'Fiesta', 'Boda', 'Cumpleaños', 'Evento', '', null];

test('cada ilustración conserva formato, paleta y margen interior', () => {
    for (const type of types) {
        const svg = bannerArt(type);
        assert.match(svg, /viewBox="0 0 240 140" preserveAspectRatio="xMidYMid meet"/);
        assert.match(svg, /aria-hidden="true" focusable="false"/);
        const elements = [...svg.matchAll(/<(circle|rect|path) ([^>]+)\/>/g)];
        assert.ok(elements.length, String(type));
        const colors = new Set();
        for (const [, tag, attributes] of elements) {
            const attr = Object.fromEntries([...attributes.matchAll(/(\w+)="([^"]*)"/g)].map(match => [match[1], match[2]]));
            assert.match(attr.fill, /^#(?:0E0E0E|1A1A1A|2A2A2A|FFD23F|FF4D4D|3DA5D9|FFFFFF|A0A0A0)$/);
            colors.add(attr.fill);
            if (tag === 'circle') {
                const { cx, cy, r } = Object.fromEntries(Object.entries(attr).map(([key, value]) => [key, Number(value)]));
                assert.ok(cx - r >= 12 && cx + r <= 228 && cy - r >= 12 && cy + r <= 128);
            } else if (tag === 'rect') {
                const { x, y, width, height, rx } = Object.fromEntries(Object.entries(attr).map(([key, value]) => [key, Number(value)]));
                assert.ok(rx > 0 && x >= 12 && x + width <= 228 && y >= 12 && y + height <= 128);
            } else {
                const coordinates = attr.d.match(/-?\d+(?:\.\d+)?/g).map(Number);
                assert.equal(coordinates.length % 2, 0);
                for (let i = 0; i < coordinates.length; i += 2) {
                    assert.ok(coordinates[i] >= 12 && coordinates[i] <= 228 && coordinates[i + 1] >= 12 && coordinates[i + 1] <= 128);
                }
            }
        }
        assert.ok(colors.size <= 3);
    }
});

test('viaje incluye sol, montañas y avión; el fallback muestra tres figuras', () => {
    const travel = bannerArt('VIAJE');
    assert.equal((travel.match(/<circle /g) || []).length, 1);
    assert.equal((travel.match(/<path /g) || []).length, 3);
    assert.equal((bannerArt('otro').match(/<circle /g) || []).length, 3);
    assert.equal((bannerArt('otro').match(/<rect /g) || []).length, 3);
    assert.equal(bannerArt(null), bannerArt('otro'));
});

test('las tres ubicaciones centran la ilustración y limitan su altura', () => {
    assert.match(css, /\.banner-art \{[^}]*height: 60%;[^}]*max-height: 60%;[^}]*filter: drop-shadow\(0 8px 16px rgba\(0,0,0,\.35\)\)/);
    assert.match(css, /\.event-card-cover \{[^}]*place-items: center/);
    for (const selector of ['.event-mini-photo .banner-art', '.event-detail-banner > .banner-art']) {
        const rule = css.slice(css.indexOf(selector)).split('}')[0];
        assert.match(rule, /top: 50%; left: 50%; transform: translate\(-50%, -50%\)/);
    }
    assert.match(css, /\.event-card-cover::before, \.event-card-cover::after/);
    assert.match(source, /cover \? `<img[^`]+` : bannerArt\(eventTypeName\(event\)\)/);
});

test('viaje usa fondos azules y el detalle conserva círculos decorativos', () => {
    for (const selector of ['.event-card-cover.travel', '.event-mini-photo.travel', '.event-detail-banner.travel']) {
        const rule = css.slice(css.indexOf(selector)).split('}')[0];
        assert.ok(css.includes(selector), selector);
        assert.match(rule, /background: linear-gradient\([^}]*#[0-9a-f]{6}/i);
        const color = rule.match(/#[0-9a-f]{6}/i)[0];
        assert.ok(parseInt(color.slice(5, 7), 16) > parseInt(color.slice(3, 5), 16), selector);
    }
    assert.match(css, /\.event-detail-banner::before, \.event-detail-banner::after \{[^}]*border-radius: 50%/);
});