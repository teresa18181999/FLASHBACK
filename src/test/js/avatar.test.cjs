const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function setup(response = { ok: true, status: 204 }) {
    const listeners = {};
    const images = [{ dataset: { userId: '1' }, hidden: true, src: 'old' }, { dataset: { userId: '2' }, src: 'other' }];
    const root = { innerHTML: '', addEventListener: (name, fn) => { listeners[name] = fn; }, querySelectorAll: () => images, querySelector: () => null };
    const toasts = [];
    const modal = { addEventListener() {} };
    const document = { getElementById: id => id === 'app' ? root : id === 'modal' ? modal : id === 'toast-region' ? { append: toast => toasts.push(toast) } : {}, createElement: () => ({ setAttribute() {} }) };
    const window = { location: new URL('https://example.test/flashback/'), addEventListener() {}, setTimeout() {}, FlashbackParticipantActivity: { createTracker: () => ({}) }, FlashbackJoinGuard: { create: () => ({}) } };
    const calls = [];
    class FormData { constructor() { this.values = []; } append(...args) { this.values.push(args); } }
    const fetch = async (url, options) => { calls.push({ url, options }); return response; };
    const source = fs.readFileSync(path.join(__dirname, '../../main/webapp/assets/js/app.js'), 'utf8')
        .replace('    initialize();', '    window.testApp = { state, userAvatar, uploadAvatar, renderProfileEdit, renderParticipantRow, initialize };');
    vm.runInNewContext(source, { window, document, fetch, URL, URLSearchParams, Headers, FormData, navigator: {}, clearInterval() {}, console });
    window.testApp.state.user = { id: 1, name: 'Ana' };
    return { app: window.testApp, calls, images, toasts, listeners, root };
}

test('avatares usan identificadores seguros y conservan iniciales', () => {
    const { app } = setup();
    assert.match(app.userAvatar('Ana Pérez'), /AP<img[^>]+\/users\/1\/avatar\?v=/);
    assert.match(app.renderParticipantRow({ name: 'Luis', userId: 2 }, { hostId: 1, maxPhotos: 5 }, false), /\/users\/2\/avatar/);
    assert.doesNotMatch(app.userAvatar('Sin id', '', null), /<img/);
    assert.doesNotMatch(app.userAvatar('Ana', '', '1/../../x'), /<img/);
});

test('subida multipart válida actualiza solo el avatar propio y evita caché', async () => {
    const { app, calls, images } = setup();
    const file = { type: 'image/png', size: 2 * 1024 * 1024 };
    const input = { files: [file], value: 'image.png' };
    await app.uploadAvatar(input);
    assert.equal(calls[0].url, '/flashback/api/me/avatar');
    assert.equal(calls[0].options.method, 'POST');
    assert.equal(calls[0].options.credentials, 'same-origin');
    assert.equal(calls[0].options.headers.has('Content-Type'), false);
    assert.equal(calls[0].options.body.values[0][0], 'image');
    assert.equal(calls[0].options.body.values[0][1], file);
    assert.match(images[0].src, /\/users\/1\/avatar\?v=\d+/);
    assert.equal(images[0].hidden, false);
    assert.equal(images[1].src, 'other');
    assert.equal(input.value, '');
    const first = images[0].src;
    await app.uploadAvatar(input);
    assert.notEqual(images[0].src, first);
});

test('rechaza archivos inválidos y muestra errores del servidor sin cambiar el avatar', async () => {
    const { app, calls, images, toasts } = setup({ ok: false, status: 400, json: async () => ({ message: 'Imagen inválida' }) });
    for (const file of [{ type: 'image/gif', size: 1 }, { type: 'image/jpeg', size: 2097153 }, { type: 'image/png', size: 0 }]) {
        await app.uploadAvatar({ files: [file], value: 'x' });
    }
    assert.equal(calls.length, 0);
    await app.uploadAvatar({ files: [{ type: 'image/jpeg', size: 1 }], value: 'x' });
    assert.equal(calls.length, 1);
    assert.equal(images[0].src, 'old');
    assert.equal(toasts.at(-1).textContent, 'Imagen inválida');
});

test('fallo de imagen muestra las iniciales sin afectar fotos de eventos', async () => {
    const { app, listeners } = setup({ ok: true, status: 200, json: async () => ({ authenticated: false }) });
    await app.initialize();
    const image = { hidden: false, matches: selector => selector === '.avatar-image' };
    listeners.error({ target: image });
    assert.equal(image.hidden, true);
    const photo = { hidden: false, matches: () => false };
    listeners.error({ target: photo });
    assert.equal(photo.hidden, false);
});