const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');

function browser(url = 'https://example.test/flashback/', authenticated = true, denied = false, intercept = null, initialState = null) {
    const listeners = {};
    const view = { innerHTML: '' };
    const root = { innerHTML: '', addEventListener(name, fn) { listeners[`root:${name}`] = fn; }, querySelector(selector) { return selector === '#view-content' ? view : null; } };
    const modal = { addEventListener() {}, close() { this.open = false; }, showModal() { this.open = true; }, open: false };
    const modalContent = {};
    const location = new URL(url);
    const entries = [{ url: location.href, state: initialState }];
    let index = 0;
    const history = {
        get state() { return entries[index].state; },
        replaceState(state, unused, url) { location.href = new URL(url, location.href); entries[index] = { url: location.href, state }; },
        pushState(state, unused, url) { location.href = new URL(url, location.href); entries.splice(++index, Infinity, { url: location.href, state }); },
        back() { if (index) { const entry = entries[--index]; location.href = entry.url; listeners.popstate?.({ state: entry.state }); } },
        forward() { if (index < entries.length - 1) { const entry = entries[++index]; location.href = entry.url; listeners.popstate?.({ state: entry.state }); } }
    };
    const calls = [];
    const data = new Map();
    const localStorage = { getItem: key => data.get(key) ?? null, setItem: (key, value) => data.set(key, value) };
    const window = {
        location, history, addEventListener(name, fn) { listeners[name] = fn; },
        FlashbackParticipantActivity: { createTracker: () => ({ observe: () => [] }) },
        FlashbackJoinGuard: { create: () => ({ run: async (_id, _code, fn) => ({ started: true, value: await fn() }) }) },
        localStorage, setTimeout() {}, setInterval() {}, cancelAnimationFrame() {}
    };
    const document = { getElementById(id) { return id === 'app' ? root : id === 'modal' ? modal : id === 'modal-content' ? modalContent : { append() {}, replaceChildren() {} }; }, createElement: () => ({ setAttribute() {}, classList: { add() {} } }) };
    const fetch = async (url, options) => {
        calls.push({ url, options });
        if (intercept) { const result = await intercept(url); if (result) return result; }
        if (denied && /\/events\/42$/.test(url)) return { ok: false, status: 403, json: async () => ({ message: 'Acceso denegado' }) };
        let payload = [];
        if (url.endsWith('/auth/session')) payload = { authenticated, user: authenticated ? { id: 1, name: 'Ana' } : null };
        else if (url.endsWith('/events/join')) payload = { id: 42, name: 'Fiesta' };
        else if (/\/events\/\d+$/.test(url)) payload = { id: 42, name: 'Fiesta', hostId: 1, maxPhotos: 10 };
        else if (url.endsWith('/me/stats')) payload = {};
        return { ok: true, status: 200, json: async () => payload };
    };
    const source = fs.readFileSync(path.join(__dirname, '../../main/webapp/assets/js/app.js'), 'utf8')
        .replace('    initialize();', '    window.testApp = { state, navigate, initialize, enterAfterLogin, handleAction, handleFormSubmit };');
    class TestFormData { constructor(form) { this.values = form.values; } entries() { return Object.entries(this.values); } }
    vm.runInNewContext(source, { window, document, fetch, URL, URLSearchParams, Headers, localStorage, navigator: {}, clearInterval() {}, FormData: TestFormData, console });
    return { window, root, view, calls, listeners, entries, modal, modalContent, app: window.testApp };
}

const settle = () => new Promise(resolve => setImmediate(resolve));

test('ganadoras comparten petición pendiente y actualizan perfil sin alterar el historial', async () => {
    let resolveWinners;
    const pending = new Promise(resolve => { resolveWinners = resolve; });
    const response = payload => ({ ok: true, status: 200, json: async () => payload });
    const b = browser(undefined, true, false, url => {
        if (url.endsWith('/me/winning-photos')) return pending;
        if (url.includes('/events?state=')) return response([{ id: 42, name: 'Evento', revealed: true }, { id: 43, name: 'Oculto', revealed: false }]);
        if (url.endsWith('/me')) return response({ id: 1, name: 'Ana' });
        return null;
    });
    await b.app.initialize();
    await settle();
    assert.doesNotMatch(b.view.innerHTML, /photos\/7\/content/);
    b.app.navigate('profile');
    await settle();
    assert.match(b.view.innerHTML, /—/);
    assert.equal(b.calls.filter(call => call.url.endsWith('/me/winning-photos')).length, 1);
    resolveWinners(response([{ photoId: 7, eventId: 42, eventName: '<Fiesta>', authorName: '<Ana>', votes: 3, mine: true }, { photoId: 8, eventId: 43, mine: false }]));
    await settle();
    assert.match(b.view.innerHTML, /<strong>01<\/strong><span>GANADORAS/);
    b.window.history.back();
    await settle();
    assert.equal(b.app.state.view, 'home');
});

test('portadas solo en eventos revelados y galería escapa datos del DTO', async () => {
    const response = payload => ({ ok: true, status: 200, json: async () => payload });
    const b = browser(undefined, true, false, url => {
        if (url.endsWith('/me/winning-photos')) return response([{ photoId: 7, eventId: 42, eventName: '<Fiesta>', authorName: '<Ana>', votes: 3, mine: true }, { photoId: 8, eventId: 43, eventName: 'Oculto', mine: false }]);
        if (url.includes('/events?state=')) return response([{ id: 42, name: 'Evento', revealed: true }, { id: 43, name: 'Oculto', revealed: false }]);
        return null;
    });
    await b.app.initialize();
    await settle();
    assert.match(b.view.innerHTML, /photos\/7\/content/);
    assert.doesNotMatch(b.view.innerHTML, /photos\/8\/content/);
    b.app.navigate('winners');
    await settle();
    assert.match(b.view.innerHTML, /&lt;Fiesta&gt;/);
    assert.match(b.view.innerHTML, /&lt;Ana&gt;/);
    assert.match(b.view.innerHTML, /data-event-id="42"/);
});

test('portada determinista y etiqueta empate para cada ganadora del mismo evento', async () => {
    const response = payload => ({ ok: true, status: 200, json: async () => payload });
    const winners = [
        { photoId: 9, eventId: 42, takenAt: '2025-01-02T12:00:00', votes: 2 },
        { photoId: 8, eventId: 42, takenAt: '2025-01-01T12:00:00', votes: 2 },
        { photoId: 7, eventId: 42, takenAt: '2025-01-01T12:00:00', votes: 2 },
        { photoId: 6, eventId: 43, takenAt: '2025-01-01T12:00:00', votes: 1 }
    ];
    const b = browser(undefined, true, false, url => {
        if (url.endsWith('/me/winning-photos')) return response(winners);
        if (url.includes('/events?state=')) return response([{ id: 42, name: 'Evento', revealed: true }]);
        return null;
    });
    await b.app.initialize();
    await settle();
    assert.match(b.view.innerHTML, /photos\/7\/content/);
    winners.reverse();
    b.app.navigate('events');
    await settle();
    assert.match(b.view.innerHTML, /photos\/7\/content/);
    b.app.navigate('winners');
    await settle();
    assert.equal((b.view.innerHTML.match(/EMPATE/g) || []).length, 3);
});

test('ilustraciones de tipos son reutilizables, distintas y seguras', () => {
    const b = browser();
    const source = fs.readFileSync(path.join(__dirname, '../../main/webapp/assets/js/app.js'), 'utf8')
        .replace('    initialize();', '    window.art = bannerArt;');
    const document = { getElementById: () => ({}) };
    vm.runInNewContext(source, { window: b.window, document, URL, URLSearchParams, console });
    const types = ['Viaje', 'Fiesta', 'Boda', 'Cumple', 'Festival', 'Otro'];
    const art = types.map(type => b.window.art(type));
    assert.equal(new Set(art).size, types.length);
    art.forEach(markup => assert.match(markup, /<svg[^>]*aria-hidden="true"/));
    assert.equal(b.window.art('<script>'), b.window.art('Otro'));
});

test('respuesta incompatible muestra error y permite reintentar', async () => {
    let attempts = 0;
    const b = browser(undefined, true, false, url => {
        if (url.endsWith('/me/winning-photos')) {
            attempts++;
            return { ok: true, status: 200, json: async () => attempts === 1 ? [{ id: 7, eventId: 42 }] : [] };
        }
        return null;
    });
    await b.app.initialize();
    b.app.navigate('winners');
    await settle();
    assert.match(b.view.innerHTML, /respuesta de fotos ganadoras no es válida/);
    await b.app.handleAction('retry-winners', {});
    await settle();
    assert.match(b.view.innerHTML, /Aún no hay fotos ganadoras/);
    assert.equal(attempts, 2);
});

test('perfil, barra lateral y usuarios administrativos usan el avatar correspondiente', async () => {
    const response = payload => ({ ok: true, status: 200, json: async () => payload });
    const b = browser(undefined, true, false, url => {
        if (url.endsWith('/me')) return response({ id: 1, name: 'Ana' });
        if (url.includes('/admin/users?')) return response({ items: [{ id: 9, name: 'Luis', role: 'USER' }], total: 1 });
        if (url.endsWith('/admin/stats')) return response({});
        return null;
    });
    await b.app.initialize();
    b.app.navigate('profile-edit');
    await settle();
    assert.match(b.root.innerHTML, /\/users\/1\/avatar\?v=/);
    assert.match(b.view.innerHTML, /\/users\/1\/avatar\?v=/);
    assert.match(b.view.innerHTML, /id="avatar-file"[^>]+accept="image\/jpeg,image\/png"/);
    b.app.navigate('profile');
    await settle();
    assert.match(b.view.innerHTML, /\/users\/1\/avatar\?v=/);
    b.app.state.user = { id: 1, role: 'ADMIN' };
    b.app.navigate('admin-users');
    await settle();
    assert.match(b.view.innerHTML, /\/users\/9\/avatar\?v=/);
});

test('inicio enlaza tarjetas, anfitrión y filtro activo con historial', async () => {
    const active = { id: 42, name: 'Fiesta', hostId: 1, inProgress: true, maxPhotos: 10 };
    const response = payload => ({ ok: true, json: async () => payload });
    const b = browser(undefined, true, false, url => url.includes('/events?state=') ? response([active]) : null);
    await b.app.initialize();
    await settle();
    assert.match(b.view.innerHTML, /href="\/flashback\/\?event=42"/);
    assert.match(b.view.innerHTML, /ANFITRIÓN/);
    assert.match(b.view.innerHTML, /data-nav="events" data-filter="active"/);
    b.listeners['root:click']({ target: { closest: selector => selector === '[data-nav]' ? { dataset: { nav: 'events', filter: 'active' }, getAttribute: () => null } : null } });
    await settle();
    assert.equal(b.app.state.eventFilter, 'active');
    assert.ok(b.calls.some(call => call.url.endsWith('/events?state=active')));
    b.window.history.back();
    b.window.history.forward();
    assert.equal(b.app.state.eventFilter, 'active');
});

test('detalle administrativo navega con historial y muestra denunciante escapado', async () => {
    const response = payload => ({ ok: true, json: async () => payload });
    const b = browser(undefined, false, false, url => {
        if (url.endsWith('/admin/stats')) return response({ pendingReports: 2 });
        if (url.endsWith('/admin/events')) return response([{ id: 42, name: '<Fiesta>', hostName: '<Ana>', participantCount: 3 }]);
        if (url.includes('/admin/reports')) return response([{ id: 1, photoId: 3, userId: 9, reporterName: '<Denunciante>', status: 'PENDIENTE' }]);
        return null;
    });
    await b.app.initialize();
    b.app.state.user = { id: 1, role: 'ADMIN' };
    b.app.navigate('admin');
    await settle();
    assert.equal(b.app.state.pendingReports, 2);
    assert.match(b.view.innerHTML, /Reportado por &lt;Denunciante&gt;/);
    assert.match(b.view.innerHTML, /data-admin-event-id="42"/);
    const link = { dataset: { adminEventId: '42' } };
    const click = options => b.listeners['root:click']({ target: { closest: selector => selector === '[data-admin-event-id]' ? link : null }, button: 0, preventDefault() {}, ...options });
    click({ ctrlKey: true });
    assert.equal(b.app.state.view, 'admin');
    click({});
    await settle();
    assert.equal(b.window.location.search, '?view=admin-event&event=42');
    assert.match(b.view.innerHTML, /&lt;Fiesta&gt;/);
    assert.match(b.view.innerHTML, /Anfitrión: &lt;Ana&gt;/);
    b.window.history.back();
    assert.equal(b.app.state.view, 'admin');
    b.window.history.forward();
    assert.equal(b.app.state.view, 'admin-event');
    await settle();
});

test('enlace administrativo directo abre detalle con sesión de administrador', async () => {
    const response = payload => ({ ok: true, json: async () => payload });
    const b = browser('https://example.test/flashback/?view=admin-event&event=42', true, false, url => {
        if (url.endsWith('/auth/session')) return response({ authenticated: true, user: { id: 1, role: 'ADMIN' } });
        if (url.endsWith('/admin/events')) return response([{ id: 42, name: 'Fiesta' }]);
        return null;
    });
    await b.app.initialize();
    await settle();
    assert.equal(b.app.state.view, 'admin-event');
    assert.match(b.view.innerHTML, /Fiesta/);
});

test('panel muestra estadísticas y eventos recientes ordenados con sus datos', async () => {
    const response = payload => ({ ok: true, json: async () => payload });
    const events = Array.from({ length: 6 }, (_, i) => ({ id: i + 1, name: `Evento ${i + 1}`, startsAt: `2025-01-0${i + 1}T12:00:00Z`, typeName: '<Fiesta>', hostName: '<Ana>', participantCount: 3, inProgress: true }));
    const b = browser(undefined, false, false, url => url.endsWith('/admin/stats') ? response({ activeEvents: 7 }) : url.endsWith('/admin/events') ? response(events) : url.includes('/admin/reports') ? response([]) : null);
    await b.app.initialize();
    b.app.state.user = { id: 1, role: 'ADMIN' };
    b.app.navigate('admin');
    await settle();
    assert.match(b.view.innerHTML, /Eventos activos<\/span><strong>7/);
    assert.ok(b.view.innerHTML.indexOf('Evento 6') < b.view.innerHTML.indexOf('Evento 5'));
    assert.doesNotMatch(b.view.innerHTML, /Evento 1</);
    assert.match(b.view.innerHTML, /&lt;Fiesta&gt;/);
    assert.match(b.view.innerHTML, /&lt;Ana&gt;/);
    assert.match(b.view.innerHTML, /3 participantes/);
    assert.match(b.view.innerHTML, /EN CURSO/);
});

test('reportes protegen fotos y autor propio, filtran y confirman bloqueo', async () => {
    const reports = [
        { id: 1, photoId: 11, authorId: 2, authorName: '<Autor>', eventName: '<Evento>', photoRevealed: true, photoWithdrawn: false, status: 'PENDIENTE' },
        { id: 2, photoId: 12, authorId: 1, photoRevealed: false, photoWithdrawn: false, status: 'PENDIENTE' },
        { id: 3, photoId: 13, authorId: 3, photoRevealed: true, photoWithdrawn: true, status: 'PENDIENTE' },
        { id: 4, photoId: 14, authorId: 4, status: 'RESUELTO' }
    ];
    const b = browser(undefined, false, false, url => url.endsWith('/admin/reports') ? { ok: true, json: async () => reports } : null);
    await b.app.initialize();
    b.app.state.user = { id: 1, role: 'ADMIN' };
    b.app.navigate('admin-reports');
    await settle();
    assert.match(b.view.innerHTML, /photos\/11\/content/);
    assert.doesNotMatch(b.view.innerHTML, /photos\/(12|13|14)\/content/);
    assert.match(b.view.innerHTML, /&lt;Autor&gt;/);
    assert.match(b.view.innerHTML, /&lt;Evento&gt;/);
    assert.match(b.view.innerHTML, /Sin imagen/);
    assert.match(b.view.innerHTML, /data-operation="block" data-id="2"/);
    assert.doesNotMatch(b.view.innerHTML, /data-operation="block" data-id="1"/);
    await b.app.handleAction('admin-confirm', { dataset: { operation: 'block', id: '2' } });
    assert.match(b.modalContent.innerHTML, /Bloquear usuario/);
    assert.equal(b.calls.some(c => c.url.endsWith('/admin/users/2/status')), false);
    await b.app.handleFormSubmit({ dataset: { form: 'admin-confirm' }, values: { operation: 'block', id: '2' }, querySelector: () => null });
    const call = b.calls.find(c => c.url.endsWith('/admin/users/2/status'));
    assert.equal(call.options.method, 'PATCH');
    assert.deepEqual(JSON.parse(call.options.body), { blocked: true });
    await b.app.handleFormSubmit({ dataset: { form: 'admin-confirm' }, values: { operation: 'block', id: '1' }, querySelector: () => null });
    assert.equal(b.calls.some(c => c.url.endsWith('/admin/users/1/status')), false);
    await b.app.handleAction('admin-report-filter', { dataset: { filter: 'RESUELTO' } });
    assert.match(b.view.innerHTML, /Foto #14/);
    assert.doesNotMatch(b.view.innerHTML, /Foto #11/);
    assert.doesNotMatch(b.view.innerHTML, /photos\/14\/content/);
});

test('login normal ignora una ruta previa y abre Inicio', async () => {
    for (const query of ['?event=42', '?view=profile']) {
        const b = browser(`https://example.test/flashback/${query}`, false);
        await b.app.initialize();
        b.app.state.user = { id: 1, name: 'Ana' };
        await b.app.enterAfterLogin();
        assert.equal(b.app.state.view, 'home');
        assert.equal(b.window.location.search, '');
    }
});

test('login normal ignora onboarding incompleto y abre la vista del rol', async () => {
    for (const role of ['USER', 'ADMIN']) {
        const b = browser('https://example.test/flashback/?view=profile', false);
        b.window.localStorage.setItem('flashback-onboarding:1', JSON.stringify({ complete: false, step: 2 }));
        await b.app.initialize();
        b.app.state.user = { id: 1, name: 'Ana', role };
        await b.app.enterAfterLogin();
        assert.equal(b.app.state.view, role === 'ADMIN' ? 'admin' : 'home');
        assert.equal(b.window.location.search, role === 'ADMIN' ? '?view=admin' : '');
        assert.equal(b.window.localStorage.getItem('flashback-onboarding:1'), '{"complete":false,"step":2}');
    }
});

test('rutas de administración están restringidas por rol y conservan historial', async () => {
    const b = browser(undefined, false);
    await b.app.initialize();
    b.app.state.user = { id: 1, name: 'Admin', role: 'ADMIN' };
    await b.app.enterAfterLogin();
    b.app.navigate('admin-users');
    b.app.navigate('admin-reports');
    b.window.history.back();
    assert.equal(b.app.state.view, 'admin-users');
    b.app.navigate('profile');
    assert.equal(b.app.state.view, 'admin');
    b.app.state.user = { id: 2, role: 'USER' };
    b.app.navigate('admin-reports');
    assert.equal(b.app.state.view, 'home');
});

test('administración muestra usuarios y reportes escapados y gestiona errores', async () => {
    const response = payload => ({ ok: true, status: 200, json: async () => payload });
    const b = browser(undefined, false, false, url => {
        if (url.includes('/admin/users?')) return response({ items: [{ id: 2, name: '<Ana>', email: 'a@test', role: 'USER', blocked: true }], total: 1 });
        if (url.endsWith('/admin/reports')) return response([{ id: 4, photoId: 5, userId: 2, reason: '<motivo>', status: 'PENDIENTE' }]);
        if (url.endsWith('/admin/events')) return { ok: false, status: 500, json: async () => ({ message: 'Error de carga' }) };
        return null;
    });
    await b.app.initialize();
    b.app.state.user = { id: 1, role: 'ADMIN' };
    b.app.navigate('admin-users');
    await settle();
    assert.match(b.view.innerHTML, /&lt;Ana&gt;/);
    assert.match(b.view.innerHTML, /Desbloquear/);
    b.app.navigate('admin-reports');
    await settle();
    assert.match(b.view.innerHTML, /&lt;motivo&gt;/);
    assert.match(b.view.innerHTML, /Eliminar foto/);
    b.app.navigate('admin-events');
    await settle();
    assert.match(b.view.innerHTML, /Error de carga/);
    assert.match(b.view.innerHTML, /Intentar de nuevo/);
});

test('recarga autenticada ignora onboarding incompleto antiguo', async () => {
    const b = browser();
    b.window.localStorage.setItem('flashback-onboarding:1', JSON.stringify({ complete: false, step: 2 }));
    await b.app.initialize();
    assert.equal(b.app.state.view, 'home');
});

test('login normal con onboarding incompleto sigue en Inicio al recargar', async () => {
    const b = browser(undefined, false);
    b.window.localStorage.setItem('flashback-onboarding:1', JSON.stringify({ complete: false, step: 2 }));
    await b.app.initialize();
    b.app.state.user = { id: 1, name: 'Ana' };
    await b.app.enterAfterLogin();
    const reload = browser(b.window.location.href, true, false, null, b.window.history.state);
    reload.window.localStorage.setItem('flashback-onboarding:1', b.window.localStorage.getItem('flashback-onboarding:1'));
    await reload.app.initialize();
    assert.equal(reload.app.state.view, 'home');
});

test('recarga de registro en curso en la misma entrada conserva onboarding e invitación', async () => {
    const b = browser('https://example.test/flashback/?invite=abc1234', false);
    await b.app.initialize();
    b.app.state.user = { id: 1, name: 'Ana' };
    await b.app.enterAfterLogin(true);
    await b.app.handleAction('welcome-next', {});
    const reload = browser(b.window.location.href, true, false, null, b.window.history.state);
    reload.window.localStorage.setItem('flashback-onboarding:1', b.window.localStorage.getItem('flashback-onboarding:1'));
    await reload.app.initialize();
    assert.equal(reload.app.state.view, 'onboarding');
    assert.equal(reload.app.state.onboardingStep, 1);
    await reload.app.handleAction('finish-welcome', {});
    assert.equal(reload.app.state.view, 'event');
    assert.equal(reload.calls.filter(c => c.url.endsWith('/events/join')).length, 1);
});

test('una entrada de registro de otro usuario o URL no reanuda onboarding', async () => {
    for (const entry of [
        { userId: 2, url: '/flashback/' },
        { userId: 1, url: '/flashback/?view=profile' }
    ]) {
        const b = browser(undefined, true, false, null, { flashbackOnboarding: entry });
        b.window.localStorage.setItem('flashback-onboarding:1', JSON.stringify({ complete: false, step: 2 }));
        await b.app.initialize();
        assert.equal(b.app.state.view, 'home');
    }
});

test('login con invitación y onboarding incompleto procesa la invitación', async () => {
    const b = browser('https://example.test/flashback/?invite=abc1234', false);
    b.window.localStorage.setItem('flashback-onboarding:1', JSON.stringify({ complete: false, step: 1 }));
    await b.app.initialize();
    b.app.state.user = { id: 1, name: 'Ana' };
    await b.app.enterAfterLogin();
    assert.equal(b.app.state.view, 'event');
    assert.equal(b.calls.filter(c => c.url.endsWith('/events/join')).length, 1);
});

test('una ruta concreta abierta en una pestaña nueva comienza en Inicio', async () => {
    const b = browser('https://example.test/flashback/?view=profile');
    await b.app.initialize();
    assert.equal(b.app.state.view, 'home');
    assert.equal(b.window.location.search, '');
});

test('ADMIN entra en el panel', async () => {
    const b = browser('https://example.test/flashback/?view=admin', false);
    await b.app.initialize();
    b.app.state.user = { id: 1, name: 'Ana', role: 'ADMIN' };
    await b.app.enterAfterLogin();
    assert.equal(b.app.state.view, 'admin');
    assert.equal(b.window.location.search, '?view=admin');
});

test('login con invitación explícita se une al evento', async () => {
    const b = browser('https://example.test/flashback/?invite=abc1234', false);
    await b.app.initialize();
    b.app.state.user = { id: 1, name: 'Ana' };
    await b.app.enterAfterLogin();
    assert.equal(b.app.state.view, 'event');
    assert.equal(b.calls.filter(c => c.url.endsWith('/events/join')).length, 1);
});

test('al terminar onboarding se ignora la ruta anterior', async () => {
    const b = browser('https://example.test/flashback/?view=profile', false);
    await b.app.initialize();
    b.app.state.user = { id: 1, name: 'Ana' };
    await b.app.handleAction('finish-welcome', {});
    assert.equal(b.app.state.view, 'home');
    assert.equal(b.window.location.search, '');
});

test('invitación sobrevive al registro y al onboarding', async () => {
    const b = browser('https://example.test/flashback/?invite=abc1234', false);
    await b.app.initialize();
    b.app.state.user = { id: 1, name: 'Ana' };
    await b.app.enterAfterLogin(true);
    assert.equal(b.app.state.view, 'onboarding');
    assert.equal(b.window.location.search, '?invite=abc1234');
    await b.app.handleAction('finish-welcome', {});
    assert.equal(b.app.state.view, 'event');
    assert.equal(b.calls.filter(c => c.url.endsWith('/events/join')).length, 1);
    assert.equal(b.window.localStorage.getItem('flashback-onboarding:1'), '{"complete":true,"step":0}');
});

test('recarga autenticada recupera una entrada propia pero no una ruta obsoleta en raíz', async () => {
    const original = browser();
    await original.app.initialize();
    original.app.navigate('event', 42);
    const reload = browser(original.window.location.href, true, false, null, original.window.history.state);
    await reload.app.initialize();
    assert.equal(reload.app.state.view, 'event');
    const root = browser('https://example.test/flashback/', true, false, null, original.window.history.state);
    await root.app.initialize();
    assert.equal(root.app.state.view, 'home');
});

test('inicio, navegación, atrás y adelante mantienen la vista y URL', async () => {
    const b = browser();
    await b.app.initialize();
    assert.equal(b.app.state.view, 'home');
    b.app.navigate('events');
    b.app.navigate('event', 42);
    assert.equal(b.window.location.search, '?event=42');
    b.window.history.back();
    assert.equal(b.app.state.view, 'events');
    assert.equal(b.window.location.search, '?view=events');
    b.window.history.forward();
    assert.equal(b.app.state.view, 'event');
    assert.equal(b.app.state.eventId, 42);
    b.app.navigate('home');
    assert.equal(b.window.location.search, '');
    await settle();
});

test('enlace concreto sin sesión vuelve a Inicio tras autenticación', async () => {
    const b = browser('https://example.test/flashback/?event=42', false);
    await b.app.initialize();
    assert.equal(b.calls.some(c => /\/events\/42$/.test(c.url)), false);
    b.app.state.user = { id: 1, name: 'Ana' };
    await b.app.enterAfterLogin();
    await settle();
    assert.equal(b.app.state.view, 'home');
    assert.equal(b.calls.some(c => /\/events\/42$/.test(c.url)), false);
});

test('invitación se consume una vez y atrás no repite la unión', async () => {
    const b = browser('https://example.test/flashback/?invite=abc1234');
    await b.app.initialize();
    await settle();
    assert.equal(b.window.location.search, '?event=42');
    assert.equal(b.calls.filter(c => c.url.endsWith('/events/join')).length, 1);
    b.app.navigate('home');
    b.window.history.back();
    await settle();
    assert.equal(b.app.state.view, 'event');
    assert.equal(b.calls.filter(c => c.url.endsWith('/events/join')).length, 1);
});

test('botón volver y enlace de evento respetan URL y clic modificado', async () => {
    const b = browser();
    await b.app.initialize();
    const click = (element, options = {}) => {
        let prevented = false;
        b.listeners['root:click']({ target: { closest: selector => element[selector] || null }, button: 0,
            preventDefault() { prevented = true; }, ...options });
        return prevented;
    };
    const card = { '[data-event-id]': { dataset: { eventId: '42' } } };
    assert.equal(click(card, { ctrlKey: true }), false);
    assert.equal(b.app.state.view, 'home');
    assert.equal(click(card), true);
    assert.equal(b.window.location.search, '?event=42');
    click({ '[data-nav]': { dataset: { nav: 'events' }, getAttribute: () => 'Volver' } });
    assert.equal(b.app.state.view, 'home');
    assert.equal(b.window.location.search, '');
    b.window.history.forward();
    assert.equal(b.app.state.view, 'event');
    await settle();
});

test('un enlace de evento no concede acceso si el servidor responde 403', async () => {
    const b = browser('https://example.test/flashback/?event=42', true, true, null, { flashback: { view: 'event', eventId: 42, depth: 0 } });
    await b.app.initialize();
    await settle();
    assert.equal(b.app.state.view, 'home');
    assert.equal(b.window.location.search, '');
    assert.equal(b.app.state.detail, null);
});

test('recarga una vista concreta y volver sin historial previo vuelve a inicio', async () => {
    const b = browser('https://example.test/flashback/?view=profile-edit', true, false, null, { flashback: { view: 'profile-edit', depth: 0 } });
    await b.app.initialize();
    await settle();
    assert.equal(b.app.state.view, 'profile-edit');
    b.listeners['root:click']({ target: { closest: selector => selector === '[data-nav]' ? { dataset: { nav: 'profile' }, getAttribute: () => 'Volver' } : null } });
    assert.equal(b.app.state.view, 'home');
    assert.equal(b.window.location.search, '');
});

test('una carga antigua de perfil no reemplaza la vista actual', async () => {
    let release;
    const pending = new Promise(resolve => { release = resolve; });
    const b = browser(undefined, true, false, url => url.endsWith('/me') ? pending : null);
    await b.app.initialize();
    b.app.navigate('profile');
    b.app.navigate('home');
    await settle();
    release({ ok: true, json: async () => ({ name: 'Ana' }) });
    await settle();
    assert.equal(b.app.state.view, 'home');
    assert.match(b.view.innerHTML, /home-welcome/);
});

test('volver respeta un origen diferente y conserva adelante', async () => {
    const b = browser();
    await b.app.initialize();
    b.app.navigate('profile');
    b.app.navigate('events');
    b.app.navigate('event', 42);
    const back = { dataset: { nav: 'events' }, getAttribute: () => 'Volver' };
    const clickBack = () => b.listeners['root:click']({ target: { closest: selector => selector === '[data-nav]' ? back : null } });
    clickBack();
    assert.equal(b.app.state.view, 'events');
    clickBack();
    assert.equal(b.app.state.view, 'profile');
    b.window.history.forward();
    assert.equal(b.app.state.view, 'events');
    b.window.history.forward();
    assert.equal(b.app.state.view, 'event');
    await settle();
});

test('enlaces de evento inválidos y 404 vuelven a Inicio', async () => {
    for (const value of ['abc', '-1', '1.5', '999999999999999999999']) {
        const b = browser(`https://example.test/flashback/?event=${value}`);
        await b.app.initialize();
        assert.equal(b.app.state.view, 'home');
        assert.equal(b.window.location.search, '');
    }
    const b = browser('https://example.test/flashback/?event=42', true, false,
        url => /\/events\/42$/.test(url) ? { ok: false, status: 404, json: async () => ({}) } : null, { flashback: { view: 'event', eventId: 42, depth: 0 } });
    await b.app.initialize();
    await settle();
    assert.equal(b.app.state.view, 'home');
    assert.equal(b.window.location.search, '');
});

test('las vistas públicas de la aplicación conservan su URL al recargar', async () => {
    for (const name of ['events', 'profile', 'profile-edit', 'account-privacy', 'change-password', 'winners', 'join', 'camera']) {
        const b = browser(`https://example.test/flashback/?view=${name}`, true, false, null, { flashback: { view: name, depth: 0 } });
        await b.app.initialize();
        await settle();
        assert.equal(b.app.state.view, name);
        assert.equal(b.window.location.search, `?view=${name}`);
    }
});

test('volver del visor de cámara restaura el evento de origen y permite avanzar', async () => {
    const b = browser(undefined, true, false, url => /\/events\/42$/.test(url)
        ? { ok: true, json: async () => ({ id: 42, name: 'Fiesta', hostId: 1, maxPhotos: 10, inProgress: true }) } : null);
    await b.app.initialize();
    b.app.navigate('profile');
    b.app.navigate('event', 42);
    await settle();
    await b.app.handleAction('open-camera', {});
    assert.match(b.view.innerHTML, /data-action="back-to-camera"/);
    await b.app.handleAction('back-to-camera', {});
    assert.equal(b.app.state.view, 'event');
    assert.equal(b.window.location.search, '?event=42');
    b.window.history.forward();
    await settle();
    assert.match(b.view.innerHTML, /data-action="back-to-camera"/);
});

test('acción de volver al evento usa el historial y no añade entradas', async () => {
    const b = browser();
    await b.app.initialize();
    b.app.navigate('profile');
    b.app.navigate('join');
    await b.app.handleAction('back-to-event', {});
    assert.equal(b.app.state.view, 'profile');
    b.window.history.forward();
    assert.equal(b.app.state.view, 'join');
    await settle();
});

test('volver del visor abierto desde cámara recupera su pantalla sin reabrir el visor', async () => {
    const active = { id: 42, name: 'Fiesta', hostId: 1, maxPhotos: 10, inProgress: true };
    const b = browser(undefined, true, false, url => {
        if (url.endsWith('/events?state=active')) return { ok: true, json: async () => [active] };
        if (/\/events\/42$/.test(url)) return { ok: true, json: async () => active };
        return null;
    });
    await b.app.initialize();
    b.app.navigate('camera');
    await settle();
    assert.match(b.view.innerHTML, /data-action="back-to-camera"/);
    await b.app.handleAction('back-to-camera', {});
    await settle();
    assert.equal(b.window.location.search, '?view=camera');
    assert.match(b.view.innerHTML, /Tu cámara/);
    b.window.history.forward();
    await settle();
    assert.match(b.view.innerHTML, /data-action="back-to-camera"/);
});

test('acciones de regreso sin historial propio vuelven a Inicio', async () => {
    for (const action of ['back-to-event', 'back-to-camera']) {
        const b = browser('https://example.test/flashback/?view=join');
        await b.app.initialize();
        await b.app.handleAction(action, {});
        assert.equal(b.app.state.view, 'home');
        assert.equal(b.window.location.search, '');
    }
});