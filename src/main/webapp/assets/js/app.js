(() => {
    'use strict';

    const APP_BASE = new URL('.', window.location.href).pathname;
    const API = `${APP_BASE}api`;
    const root = document.getElementById('app');
    const modal = document.getElementById('modal');
    const modalContent = document.getElementById('modal-content');
    const toastRegion = document.getElementById('toast-region');
    const state = {
        user: null,
        view: 'home',
        eventId: null,
        events: [],
        eventTypes: [],
        eventFilter: 'all',
        detail: null,
        profile: null,
        stats: null,
        preferences: null,
        cameraStream: null,
        qrStream: null,
        qrAnimationFrame: null,
        cameraReceipt: null,
        cameraShots: null,
        countdownTimer: null
    };

    class ApiError extends Error {
        constructor(status, code, message) {
            super(message);
            this.status = status;
            this.code = code;
        }
    }

    function escapeHtml(value) {
        return String(value ?? '').replace(/[&<>"']/g, character => ({
            '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
        })[character]);
    }

    function apiDate(value) {
        if (!value) return null;
        const normalized = /(?:Z|[+-]\d\d:\d\d)$/i.test(value) ? value : `${value}Z`;
        const date = new Date(normalized);
        return Number.isNaN(date.getTime()) ? null : date;
    }

    function dateTimeLabel(value, options = {}) {
        const date = apiDate(value);
        if (!date) return 'Fecha por confirmar';
        return new Intl.DateTimeFormat('es-ES', {
            day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', ...options
        }).format(date);
    }

    function localDateTimeValue(date) {
        const local = new Date(date.getTime() - date.getTimezoneOffset() * 60000);
        return local.toISOString().slice(0, 16);
    }

    function toUtc(value) {
        const date = new Date(value);
        if (Number.isNaN(date.getTime())) throw new Error('Revisa la fecha y la hora seleccionadas.');
        return date.toISOString();
    }

    function initials(name) {
        return String(name || 'F').trim().split(/\s+/).slice(0, 2).map(part => part[0] || '').join('').toUpperCase();
    }

    function userAvatar(name, extraClass = '') {
        return `<span class="avatar ${extraClass}" aria-hidden="true">${escapeHtml(initials(name))}</span>`;
    }

    async function request(path, options = {}) {
        const headers = new Headers(options.headers || {});
        const init = { method: options.method || 'GET', credentials: 'same-origin', headers };
        if (options.formData) {
            init.body = options.formData;
        } else if (options.body !== undefined) {
            headers.set('Content-Type', 'application/json');
            init.body = JSON.stringify(options.body);
        }
        let response;
        try {
            response = await fetch(`${API}${path}`, init);
        } catch (_error) {
            throw new ApiError(0, 'NETWORK_ERROR', 'No se pudo conectar con Flashback. Comprueba tu conexión e inténtalo de nuevo.');
        }
        let payload = null;
        if (response.status !== 204) {
            try {
                payload = await response.json();
            } catch (_error) {
                payload = null;
            }
        }
        if (!response.ok) {
            const message = payload && typeof payload.message === 'string'
                ? payload.message : 'No se pudo completar la solicitud. Inténtalo de nuevo.';
            const error = new ApiError(response.status, payload && payload.code || 'REQUEST_FAILED', message);
            if (response.status === 401 && state.user && !options.keepSession) {
                state.user = null;
                stopCamera();
                renderAuth();
                showToast('Tu sesión terminó. Vuelve a iniciar sesión.', 'error');
            }
            throw error;
        }
        return payload;
    }

    function showToast(message, type = '') {
        const toast = document.createElement('div');
        toast.className = `toast ${type}`.trim();
        toast.setAttribute('role', type === 'error' ? 'alert' : 'status');
        toast.textContent = message;
        toastRegion.append(toast);
        window.setTimeout(() => toast.remove(), 4400);
    }

    function showLoading(label = 'Cargando…') {
        const target = root.querySelector('#view-content');
        if (target) target.innerHTML = `<div class="loading-state" role="status"><span class="spinner" aria-hidden="true"></span><p>${escapeHtml(label)}</p></div>`;
    }

    function navItem(view, icon, label) {
        const active = state.view === view || (view === 'events' && state.view === 'event');
        return `<button type="button" class="nav-item ${active ? 'active' : ''}" data-nav="${view}" aria-current="${active ? 'page' : 'false'}"><span class="nav-icon" aria-hidden="true">${icon}</span><span class="nav-label">${label}</span></button>`;
    }

    function renderShell() {
        const name = state.user?.name || 'Flashback';
        const email = state.user?.email || '';
        root.innerHTML = `
            <div class="app-shell">
                <aside class="sidebar" aria-label="Navegación principal">
                    <div class="sidebar-brand"><div class="brand-lockup"><span class="brand-mark" aria-hidden="true">F</span><span class="brand-word">flashback</span></div></div>
                    <nav class="sidebar-nav">
                        ${navItem('home', '⌂', 'Inicio')}
                        ${navItem('events', '▦', 'Mis eventos')}
                        ${navItem('camera', '◉', 'Cámara')}
                        ${navItem('profile', '○', 'Mi perfil')}
                    </nav>
                    <div class="sidebar-bottom">
                        <button class="nav-item" type="button" data-action="logout"><span class="nav-icon" aria-hidden="true">↪</span><span class="nav-label">Cerrar sesión</span></button>
                        <div class="sidebar-user">${userAvatar(name)}<div class="sidebar-user-copy"><strong>${escapeHtml(name)}</strong><span>${escapeHtml(email)}</span></div></div>
                    </div>
                </aside>
                <main class="app-main">
                    <header class="topbar">
                        <div class="topbar-mobile-brand"><span class="brand-mark" aria-hidden="true">F</span><span class="brand-word">flashback</span></div>
                        <span class="topbar-title">Vívelo ahora. Revélalo después.</span>
                        <div class="topbar-actions"><button class="button button-secondary button-small" type="button" data-action="open-join">＋ <span>Unirme</span></button>${userAvatar(name)}</div>
                    </header>
                    <section id="view-content" class="view-content" aria-live="polite"></section>
                </main>
                <nav class="mobile-nav" aria-label="Navegación inferior">
                    ${navItem('home', '⌂', 'Inicio')}
                    ${navItem('events', '▦', 'Eventos')}
                    ${navItem('camera', '◉', 'Cámara')}
                    ${navItem('profile', '○', 'Perfil')}
                </nav>
            </div>`;
    }

    function renderAuth(mode = 'login') {
        stopCamera();
        clearInterval(state.countdownTimer);
        state.countdownTimer = null;
        state.user = null;
        const register = mode === 'register';
        root.innerHTML = `
            <main class="auth-screen">
                <section class="auth-story" aria-label="Flashback">
                    <div class="brand-lockup"><span class="brand-mark" aria-hidden="true">F</span><span class="brand-word">flashback</span></div>
                    <div class="auth-story-copy">
                        <span class="eyebrow">Cámara desechable compartida</span>
                        <h1>Vívelo ahora.<br><em>Revélalo después.</em></h1>
                        <p>Guarda el momento. Deja que la sorpresa espere. Tus recuerdos se revelan cuando todos hayan vivido la historia.</p>
                        <div class="film-strip" aria-hidden="true"><div class="film-frame"><div class="film-frame-art"></div></div><div class="film-frame"><div class="film-frame-art"></div></div><div class="film-frame"><div class="film-frame-art"></div></div></div>
                    </div>
                    <div class="auth-story-foot">HECHO PARA RECORDARLO JUNTOS · 01/24</div>
                </section>
                <section class="auth-panel">
                    <div class="auth-card">
                        <div class="brand-lockup"><span class="brand-mark" aria-hidden="true">F</span><span class="brand-word">flashback</span></div>
                        <h2>${register ? 'Crea tu cuenta' : 'Qué bueno verte'}</h2>
                        <p>${register ? 'Empieza a guardar momentos para revelarlos más tarde.' : 'Entra y vuelve a tus recuerdos compartidos.'}</p>
                        <form class="form-stack" data-form="${register ? 'register' : 'login'}" novalidate>
                            ${register ? `<div class="field"><label for="auth-name">Tu nombre</label><input id="auth-name" name="name" autocomplete="name" maxlength="80" required placeholder="¿Cómo te llamas?"></div>` : ''}
                            <div class="field"><label for="auth-email">Correo electrónico</label><input id="auth-email" name="email" type="email" autocomplete="email" maxlength="254" required placeholder="tu@correo.com"></div>
                            <div class="field"><label for="auth-password">Contraseña</label><input id="auth-password" name="password" type="password" autocomplete="${register ? 'new-password' : 'current-password'}" minlength="8" ${register ? 'pattern="(?=.*[A-Z])(?=.*[0-9]).{8,}" title="Usa al menos 8 caracteres, una mayúscula y un número."' : ''} required placeholder="${register ? 'Al menos 8 caracteres' : 'Tu contraseña'}">${register ? '<span class="field-hint">Usa al menos 8 caracteres, una mayúscula y un número.</span>' : ''}</div>
                            <div class="form-error" data-form-error role="alert"></div>
                            <button class="button button-block" type="submit">${register ? 'Crear cuenta' : 'Iniciar sesión'} <span aria-hidden="true">→</span></button>
                        </form>
                        <div class="auth-switch">${register ? '¿Ya tienes una cuenta?' : '¿Aún no tienes cuenta?'} <button class="text-button" type="button" data-action="toggle-auth">${register ? 'Inicia sesión' : 'Regístrate'}</button></div>
                        ${!register ? '<div class="auth-switch"><span class="muted">¿Olvidaste tu contraseña?</span> <span class="coming-soon">Próximamente</span></div>' : ''}
                    </div>
                </section>
            </main>`;
    }

    function eventTypeName(event) {
        return state.eventTypes.find(type => type.id === event.typeId)?.name || 'Evento';
    }

    function eventTypeClass(event) {
        const type = eventTypeName(event).toLowerCase();
        if (type.includes('viaje')) return 'travel';
        if (type.includes('cumple')) return 'birthday';
        if (type.includes('boda')) return 'wedding';
        if (type.includes('fiesta') || type.includes('festival')) return 'party';
        return 'default-cover';
    }

    function eventIsRevealed(event) {
        const date = apiDate(event?.revealsAt);
        return Boolean(date && Date.now() >= date.getTime());
    }

    function eventHasStarted(event) {
        const date = apiDate(event?.startsAt);
        return Boolean(date && Date.now() >= date.getTime());
    }

    function statusChip(event) {
        return eventIsRevealed(event)
            ? '<span class="status-chip revealed">✦ Revelado</span>'
            : '<span class="status-chip">◷ En carrete</span>';
    }

    function eventCard(event) {
        return `<a class="event-card" href="${escapeHtml(`${APP_BASE}?event=${Number(event.id)}`)}" data-event-id="${Number(event.id)}" aria-label="Abrir evento ${escapeHtml(event.name)}">
            <div class="event-cover ${eventTypeClass(event)}"><span class="event-type-chip">${escapeHtml(eventTypeName(event))}</span><span class="event-cover-mark" aria-hidden="true">✳</span></div>
            <div class="event-card-body"><div class="section-header"><h3>${escapeHtml(event.name)}</h3>${statusChip(event)}</div>
                <div class="event-meta"><span>◷ ${escapeHtml(dateTimeLabel(event.startsAt, { year: undefined }))}</span><span>▣ ${Number(event.maxPhotos)} fotos por persona</span></div>
                <div class="event-card-footer"><span>REVELA ${escapeHtml(dateTimeLabel(event.revealsAt, { year: undefined }))}</span><span>Ver evento&nbsp; →</span></div>
            </div>
        </a>`;
    }

    function pageHeading(kicker, title, subtitle, action = '') {
        return `<div class="page-heading"><div><span class="eyebrow">${escapeHtml(kicker)}</span><h1>${escapeHtml(title)}</h1>${subtitle ? `<p>${escapeHtml(subtitle)}</p>` : ''}</div>${action}</div>`;
    }

    async function loadDashboard() {
        showLoading('Cargando tus recuerdos…');
        const [eventsResult, statsResult, typesResult] = await Promise.allSettled([
            request('/events?state=all'), request('/me/stats'), request('/event-types')
        ]);
        if (eventsResult.status === 'fulfilled') state.events = Array.isArray(eventsResult.value) ? eventsResult.value : [];
        if (statsResult.status === 'fulfilled') state.stats = statsResult.value;
        if (typesResult.status === 'fulfilled') state.eventTypes = typesResult.value || [];
        if (eventsResult.status === 'rejected' && statsResult.status === 'rejected') {
            setView(`<div class="empty-state"><div class="empty-state-inner"><h2>No pudimos cargar tus eventos</h2><p>${escapeHtml(eventsResult.reason.message)}</p><button class="button" data-action="retry-home">Intentar de nuevo</button></div></div>`);
            return;
        }
        renderDashboard();
    }

    function renderDashboard() {
        const stats = state.stats || {};
        const latest = state.events.slice(0, 4);
        setView(`${pageHeading('TU HISTORIA EMPIEZA AQUÍ', `Hola, ${state.user?.name?.split(' ')[0] || 'ahí'} 👋`, 'Crea un evento o vuelve a uno de tus carretes.')}
            <section class="hero-banner"><div class="hero-copy"><span class="eyebrow">VÍVELO AHORA</span><h2>Los mejores momentos<br>no se repiten.</h2><p>Haz fotos sin verlas. La sorpresa llega cuando el evento se revela.</p><div class="hero-actions"><button class="button" data-action="open-create">＋ Crear evento</button><button class="button button-secondary" data-action="open-join">Unirme con código</button></div></div></section>
            <section class="stats-grid" aria-label="Tus estadísticas">
                <article class="stat-card"><div><span>Eventos creados</span><strong>${Number(stats.hostedEvents || 0)}</strong></div><span class="stat-icon" aria-hidden="true">✳</span></article>
                <article class="stat-card"><div><span>Carretes vividos</span><strong>${Number(stats.participatingEvents || 0)}</strong></div><span class="stat-icon" aria-hidden="true">▣</span></article>
                <article class="stat-card"><div><span>Fotos guardadas</span><strong>${Number(stats.photosTaken || 0)}</strong></div><span class="stat-icon" aria-hidden="true">◉</span></article>
            </section>
            <section class="section"><div class="section-header"><div><h2>Tus eventos</h2><p>Un carrete compartido, mil formas de recordarlo.</p></div><button class="text-button" data-nav="events">Ver todos →</button></div>
                ${latest.length ? `<div class="event-grid">${latest.map(eventCard).join('')}</div>` : emptyEvents()}
            </section>
            <section class="quick-actions" aria-label="Acciones rápidas">
                <button class="quick-card" data-action="open-create"><span class="quick-icon" aria-hidden="true">＋</span><span><strong>Crear evento</strong><span>Prepara una cámara para compartir.</span></span></button>
                <button class="quick-card" data-action="open-join"><span class="quick-icon" aria-hidden="true">↗</span><span><strong>Unirme a un evento</strong><span>Introduce el código de invitación.</span></span></button>
            </section>`);
    }

    function emptyEvents() {
        return `<div class="empty-state"><div class="empty-state-inner"><span class="empty-illustration" aria-hidden="true">✳</span><h3>Tu primer carrete empieza aquí</h3><p>Invita a tus personas favoritas y vivid el momento antes de descubrir las fotos.</p><div class="inline-actions" style="justify-content:center"><button class="button" data-action="open-create">Crear mi primer evento</button><button class="button button-secondary" data-action="open-join">Tengo un código</button></div></div></div>`;
    }

    async function loadEventsPage() {
        showLoading('Buscando tus eventos…');
        try {
            state.events = await request('/events?state=all');
            state.events = Array.isArray(state.events) ? state.events : [];
            if (!state.eventTypes.length) state.eventTypes = await request('/event-types');
            renderEventsPage();
        } catch (error) {
            setView(`<div class="empty-state"><div class="empty-state-inner"><h2>No pudimos cargar tus eventos</h2><p>${escapeHtml(error.message)}</p><button class="button" data-action="retry-events">Volver a intentar</button></div></div>`);
        }
    }

    function renderEventsPage() {
        const filters = [
            ['all', 'Todos'], ['active', 'En curso'], ['revealed', 'Revelados']
        ].map(([value, label]) => `<button class="button button-small ${state.eventFilter === value ? '' : 'button-secondary'}" data-event-filter="${value}">${label}</button>`).join('');
        const now = Date.now();
        const filtered = state.events.filter(event => {
            const reveal = apiDate(event.revealsAt)?.getTime() || 0;
            const start = apiDate(event.startsAt)?.getTime() || 0;
            if (state.eventFilter === 'active') return now >= start && now < reveal;
            if (state.eventFilter === 'revealed') return now >= reveal;
            return true;
        });
        setView(`${pageHeading('EL ÁLBUM COMPARTIDO', 'Mis eventos', 'Todos tus carretes, en un mismo lugar.', '<button class="button" data-action="open-create">＋ Crear evento</button>')}
            <div class="inline-actions" style="margin-bottom:20px">${filters}</div>
            ${filtered.length ? `<div class="event-grid">${filtered.map(eventCard).join('')}</div>` : emptyEvents()}`);
    }

    function setView(markup) {
        const target = root.querySelector('#view-content');
        if (target) target.innerHTML = markup;
    }

    function durationUntil(value) {
        const date = apiDate(value);
        if (!date) return 'Hora por confirmar';
        const remaining = Math.max(0, date.getTime() - Date.now());
        const days = Math.floor(remaining / 86400000);
        const hours = Math.floor((remaining % 86400000) / 3600000);
        const minutes = Math.floor((remaining % 3600000) / 60000);
        const seconds = Math.floor((remaining % 60000) / 1000);
        if (remaining === 0) return 'El carrete está revelado';
        return `${days ? `${days}d ` : ''}${String(hours).padStart(2, '0')}h ${String(minutes).padStart(2, '0')}m ${String(seconds).padStart(2, '0')}s`;
    }

    async function loadEventDetail(eventId) {
        showLoading('Abriendo tu evento…');
        try {
            if (!state.eventTypes.length) state.eventTypes = await request('/event-types');
            const event = await request(`/events/${eventId}`);
            const revealedByClock = eventIsRevealed(event);
            const results = await Promise.allSettled([
                request(`/events/${eventId}/challenges`),
                request(`/events/${eventId}/participants`),
                revealedByClock ? request(`/events/${eventId}/photos`) : request(`/events/${eventId}/shots`),
                revealedByClock ? request(`/events/${eventId}/results`) : Promise.resolve(null)
            ]);
            if (state.view !== 'event' || String(state.eventId) !== String(eventId)) return;
            state.detail = {
                event,
                challenges: results[0].status === 'fulfilled' ? results[0].value : [],
                participants: results[1].status === 'fulfilled' ? results[1].value : [],
                photoData: results[2].status === 'fulfilled' ? results[2].value : null,
                results: results[3].status === 'fulfilled' ? results[3].value : null,
                revealed: revealedByClock && results[2].status === 'fulfilled'
            };
            for (const result of results) {
                if (result.status === 'rejected' && result.reason.status !== 403) showToast(result.reason.message, 'error');
            }
            renderEventDetail();
            clearInterval(state.countdownTimer);
            state.countdownTimer = window.setInterval(updateCountdown, 1000);
        } catch (error) {
            setView(`<div class="empty-state"><div class="empty-state-inner"><h2>No encontramos este evento</h2><p>${escapeHtml(error.message)}</p><button class="button" data-nav="events">Volver a mis eventos</button></div></div>`);
        }
    }

    function renderEventDetail() {
        const detail = state.detail;
        if (!detail) return;
        const event = detail.event;
        const host = Number(event.hostId) === Number(state.user.id);
        const revealed = detail.revealed;
        const challenges = Array.isArray(detail.challenges) ? detail.challenges : [];
        const participants = Array.isArray(detail.participants) ? detail.participants : [];
        const completed = new Set(detail.results?.completedChallengeIds || []);
        const activeParticipants = participants.filter(participant => participant.status === 'ACTIVO');
        const challengeRows = challenges.length ? challenges.map(challenge => {
            const done = completed.has(challenge.id);
            return `<li class="challenge-row ${done ? 'done' : ''}"><span class="challenge-check" aria-hidden="true">${done ? '✓' : ''}</span><span style="flex:1">${escapeHtml(challenge.description)}</span>${host && !revealed ? `<button class="text-button small" data-action="edit-challenge" data-challenge-id="${Number(challenge.id)}" aria-label="Editar reto">Editar</button><button class="text-button small" data-action="delete-challenge" data-challenge-id="${Number(challenge.id)}" aria-label="Eliminar reto">×</button>` : ''}</li>`;
        }).join('') : '<li class="muted small">Todavía no hay retos en este evento.</li>';
        const participantRows = activeParticipants.length ? activeParticipants.map(participant => `<div class="setting-row"><div class="setting-copy"><strong>${Number(participant.userId) === Number(event.hostId) ? 'Anfitrión' : 'Participante'} · #${Number(participant.userId)}</strong><span>${Number(participant.shotsTaken)} de ${Number(event.maxPhotos)} fotos usadas</span></div>${host && Number(participant.userId) !== Number(state.user.id) ? `<button class="button button-quiet button-small" data-action="confirm-expel" data-user-id="${Number(participant.userId)}">Expulsar</button>` : ''}</div>`).join('') : '<p class="muted small">Aún no hay participantes.</p>';
        const actionMarkup = revealed
            ? '<button class="button" data-action="view-reel">Ver el carrete revelado ↓</button>'
            : eventHasStarted(event)
                ? '<button class="button" data-action="open-camera">Abrir cámara <span aria-hidden="true">◉</span></button>'
                : '<button class="button" disabled>La cámara se activa al comenzar</button>';
        const management = host ? `<div class="inline-actions">${!revealed ? '<button class="button button-secondary" data-action="edit-event">Editar evento</button><button class="button button-secondary" data-action="add-challenge">＋ Añadir reto</button>' : ''}<button class="button button-quiet" data-action="invite">Invitar personas</button><button class="button button-danger" data-action="delete-event">Eliminar evento</button></div>` : '';
        const shotsOrPhotos = revealed ? renderRevealedPhotos(detail) : renderShotPreview(detail);
        setView(`<button class="back-link" data-nav="events">← Volver a mis eventos</button>
            <section class="event-detail-banner">
                <div class="event-detail-top"><div><span class="event-type-chip">${escapeHtml(eventTypeName(event))}</span><h1>${escapeHtml(event.name)}</h1><p>Empieza ${escapeHtml(dateTimeLabel(event.startsAt))} · ${Number(event.maxPhotos)} disparos por persona</p></div>${statusChip(event)}</div>
                <div class="countdown"><span class="countdown-label">${revealed ? 'ESTE CARRETE YA SE REVELÓ' : eventHasStarted(event) ? 'TIEMPO PARA EL REVELADO' : 'TIEMPO PARA QUE EMPIECE'}</span><div id="countdown-value" class="countdown-value">${escapeHtml(durationUntil(revealed ? event.revealsAt : eventHasStarted(event) ? event.revealsAt : event.startsAt))}</div></div>
                <div class="inline-actions" style="margin-top:22px">${actionMarkup}${management}</div>
            </section>
            <div class="detail-columns">
                <section class="panel-card"><div class="section-header"><div><h2>Retos del evento</h2><p>${revealed ? 'Los retos completados en este carrete.' : '¿Quién se atreve a cumplirlos?'}</p></div></div><ul class="challenge-list">${challengeRows}</ul></section>
                <section class="panel-card"><div class="section-header"><div><h2>Participantes</h2><p>${activeParticipants.length} personas en el carrete</p></div><span class="participant-count">${activeParticipants.length} ACTIVOS</span></div>${participantRows}</section>
            </div>
            ${shotsOrPhotos}
            ${!revealed ? `<section class="reveal-banner section">🔒 <strong>Las fotos permanecen ocultas.</strong> Ni quien las hizo puede verlas antes de la hora de revelado.</section>` : ''}`);
    }

    function renderShotPreview(detail) {
        const summary = detail.photoData;
        const participants = summary?.participants || [];
        const mine = participants.find(participant => Number(participant.userId) === Number(state.user.id));
        const numbers = mine?.shotNumbers || [];
        const otherShots = participants.reduce((sum, participant) => sum + Number(participant.shotsTaken || 0), 0);
        const tiles = numbers.length ? numbers.map(number => `<div class="shot-tile"><span>${String(number).padStart(2, '0')}</span></div>`).join('') : '<p class="muted small">Tus disparos aparecerán aquí.</p>';
        return `<section class="section panel-card"><div class="section-header"><div><h2>Tus disparos</h2><p>${Number(mine?.shotsTaken || 0)} de ${Number(detail.event.maxPhotos)} usados · ${otherShots} en total</p></div><span class="status-chip">🔒 Ocultos</span></div><div class="shot-grid">${tiles}</div><p class="shot-privacy">Ni tú puedes verlas hasta el revelado</p></section>`;
    }

    function renderRevealedPhotos(detail) {
        const results = detail.results;
        const photos = results?.photos || [];
        const winners = new Set(results?.winningPhotoIds || []);
        if (!photos.length) return `<section class="section empty-state"><div class="empty-state-inner"><span class="empty-illustration">✦</span><h3>El carrete se reveló</h3><p>Todavía no hay fotos para mostrar.</p></div></section>`;
        const polaroids = photos.map(result => {
            const photo = result.photo;
            const own = Number(photo.userId) === Number(state.user.id);
            const imgUrl = `${API}/photos/${Number(photo.id)}/content`;
            return `<article class="polaroid"><img class="polaroid-image" src="${imgUrl}" alt="Foto revelada número ${String(photo.shotNumber).padStart(2, '0')}" loading="lazy" data-photo-image>
                <div class="polaroid-caption"><span>DISPARO ${String(photo.shotNumber).padStart(2, '0')}</span><span>${Number(result.votes)} ♥</span></div><div class="polaroid-date">${escapeHtml(dateTimeLabel(photo.takenAt))}${winners.has(photo.id) ? ' · ✦ GANADORA' : ''}</div>
                <div class="polaroid-actions"><button class="button ${winners.has(photo.id) ? 'button-secondary' : ''} button-small" data-action="vote" data-photo-id="${Number(photo.id)}">${winners.has(photo.id) ? '✦ Ganadora' : 'Votar'}</button><button class="button button-secondary button-small" data-action="report-photo" data-photo-id="${Number(photo.id)}">Reportar</button>${own || Number(detail.event.hostId) === Number(state.user.id) ? `<button class="button button-quiet button-small" data-action="delete-photo" data-photo-id="${Number(photo.id)}" aria-label="Eliminar foto">×</button>` : ''}</div>
            </article>`;
        }).join('');
        return `<section class="section" id="revealed-reel"><div class="section-header"><div><span class="eyebrow">YA PUEDES VERLAS</span><h2>El carrete revelado ✨</h2><p>Una foto por persona para elegir la favorita.</p></div></div><div class="photo-grid">${polaroids}</div></section>`;
    }

    function updateCountdown() {
        const detail = state.detail;
        const target = root.querySelector('#countdown-value');
        if (!detail || !target) return;
        const event = detail.event;
        const isStarted = eventHasStarted(event);
        target.textContent = durationUntil(detail.revealed ? event.revealsAt : isStarted ? event.revealsAt : event.startsAt);
        if (!detail.revealed && eventIsRevealed(event)) loadEventDetail(event.id);
    }

    async function openCamera() {
        const eventId = state.eventId;
        if (!eventId || !state.detail) return;
        if (!eventHasStarted(state.detail.event)) {
            showToast('La cámara estará disponible cuando empiece el evento.', 'error');
            return;
        }
        if (eventIsRevealed(state.detail.event)) {
            showToast('El evento ya se reveló. Abre el carrete para ver las fotos.', 'error');
            return;
        }
        stopCamera();
        state.view = 'camera';
        state.cameraReceipt = null;
        state.cameraShots = null;
        renderShell();
        showLoading('Preparando la cámara…');
        let cameraPromise;
        if (window.isSecureContext && navigator.mediaDevices?.getUserMedia) {
            cameraPromise = navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
        } else {
            cameraPromise = Promise.reject(new Error('La cámara necesita HTTPS o localhost.'));
        }
        const [cameraResult, shotsResult, challengesResult] = await Promise.allSettled([
            cameraPromise,
            request(`/events/${eventId}/shots`),
            request(`/events/${eventId}/challenges`)
        ]);
        if (state.view !== 'camera' || String(state.eventId) !== String(eventId)) {
            if (cameraResult.status === 'fulfilled') cameraResult.value.getTracks().forEach(track => track.stop());
            return;
        }
        state.cameraShots = shotsResult.status === 'fulfilled' ? shotsResult.value : null;
        state.cameraChallenges = challengesResult.status === 'fulfilled' ? challengesResult.value : [];
        if (cameraResult.status === 'rejected') {
            renderNoCamera(state.detail.event, cameraResult.reason.message);
            return;
        }
        state.cameraStream = cameraResult.value;
        renderCameraScreen();
    }

    function cameraNumbers() {
        const current = state.cameraShots?.participants?.find(participant => Number(participant.userId) === Number(state.user.id));
        return { count: Number(current?.shotsTaken || 0), numbers: current?.shotNumbers || [] };
    }

    function renderCameraScreen() {
        const event = state.detail?.event;
        if (!event) return;
        const shotState = cameraNumbers();
        const remaining = state.cameraReceipt ? state.cameraReceipt.remainingPhotos : Math.max(0, event.maxPhotos - shotState.count);
        const challengeOptions = (state.cameraChallenges || []).map(challenge => `<option value="${Number(challenge.id)}">${escapeHtml(challenge.description)}</option>`).join('');
        const tiles = shotState.numbers.length ? shotState.numbers.map(number => `<div class="shot-tile"><span>${String(number).padStart(2, '0')}</span></div>`).join('') : '<p class="muted small">Aún no hay disparos.</p>';
        setView(`<button class="back-link" data-action="back-to-event">← Volver al evento</button>
            ${pageHeading('CÁMARA COMPARTIDA', event.name, 'Cada disparo cuenta. El carrete se mantiene oculto hasta el revelado.')}
            <div class="camera-layout">
                <section class="camera-card"><div class="camera-card-head"><strong>Visor en directo</strong><span class="camera-live">${state.cameraStream ? 'EN VIVO' : 'LISTA'}</span></div>
                    <div class="camera-viewport">${state.cameraStream ? '<video id="camera-video" autoplay playsinline muted aria-label="Visor en directo de la cámara"></video>' : `<div class="camera-placeholder"><span class="camera-symbol" aria-hidden="true">◉</span><h2>${state.cameraReceipt ? 'Disparo guardado' : 'La cámara está pausada'}</h2><p>${state.cameraReceipt ? 'Tu foto ya forma parte del carrete secreto.' : 'Activa la cámara para hacer tu siguiente foto.'}</p></div>`}</div>
                    ${state.cameraReceipt ? `<div class="capture-confirmation" role="status">Foto guardada · te quedan ${Number(state.cameraReceipt.remainingPhotos)}</div>` : ''}
                    <div class="camera-controls">${state.cameraStream ? `<button class="shutter-button" type="button" data-action="capture" aria-label="Hacer foto" ${remaining <= 0 ? 'disabled' : ''}></button>` : state.cameraReceipt && remaining <= 0 ? '<span class="muted small">Ya usaste todos tus disparos.</span>' : `<button class="button button-secondary" data-action="resume-camera">${state.cameraReceipt ? 'Continuar con la cámara' : 'Iniciar cámara'}</button>`}</div>
                    ${challengeOptions ? `<div class="field" style="padding:0 18px 18px"><label for="camera-challenge">Asociar a un reto (opcional)</label><select id="camera-challenge"><option value="">Sin reto</option>${challengeOptions}</select></div>` : ''}
                </section>
                <aside class="camera-side"><section class="panel-card"><div class="shot-counter"><div><span class="eyebrow">TU CARRETE</span><strong>${shotState.count}<span class="muted"> / ${Number(event.maxPhotos)}</span></strong></div><span>${remaining} restantes</span></div><div class="shot-grid">${tiles}</div><p class="shot-privacy">Ni tú puedes verlas hasta el revelado</p></section><div class="reveal-banner">🔒 <strong>Sin vista previa.</strong><br>Después de disparar solo verás la confirmación y tus disparos seguirán ocultos.</div></aside>
            </div>`);
        if (state.cameraStream) {
            const video = root.querySelector('#camera-video');
            video.srcObject = state.cameraStream;
            video.play().catch(() => { /* El autoplay puede quedar pendiente hasta que el navegador habilite el visor. */ });
        }
    }

    function renderNoCamera(event, reason) {
        const link = new URL(window.location.href);
        link.search = '';
        link.searchParams.set('event', event.id);
        const message = /https|localhost/i.test(reason || '')
            ? 'Para usar la cámara, abre Flashback mediante HTTPS o localhost.'
            : 'No pudimos acceder a una cámara en este dispositivo. Abre el enlace en tu móvil para continuar.';
        setView(`<button class="back-link" data-action="back-to-event">← Volver al evento</button>
            <section class="no-camera-card"><div><span class="eyebrow">CÁMARA NO DISPONIBLE</span><h2>Sin cámara</h2><p>${escapeHtml(message)}</p><p>Escanea este código con tu móvil. Tendrás que iniciar sesión allí para hacer tus disparos.</p><a class="button button-secondary" href="${escapeHtml(link.href)}">Abrir enlace del evento</a></div><div id="camera-qr" class="qr-wrap" aria-label="Código QR para abrir este evento en móvil"></div></section>`);
        renderQr('camera-qr', link.href, link.href);
    }

    function renderQr(targetId, text, fallbackLink) {
        const target = document.getElementById(targetId);
        if (!target) return;
        target.replaceChildren();
        if (typeof window.QRCode === 'function') {
            try {
                new window.QRCode(target, { text, width: 192, height: 192, colorDark: '#111111', colorLight: '#ffffff', correctLevel: window.QRCode.CorrectLevel?.M || 0 });
                return;
            } catch (_error) {
                // Deja el enlace accesible si el generador no puede dibujar el QR.
            }
        }
        const fallback = document.createElement('a');
        fallback.className = 'qr-fallback';
        fallback.href = fallbackLink;
        fallback.textContent = 'No se pudo cargar el código QR. Abre este enlace en tu móvil.';
        target.append(fallback);
    }

    async function capturePhoto() {
        const video = root.querySelector('#camera-video');
        if (!video || !state.cameraStream || video.videoWidth < 1 || video.videoHeight < 1) {
            showToast('Espera a que la cámara esté lista para disparar.', 'error');
            return;
        }
        const canvas = document.createElement('canvas');
        canvas.width = video.videoWidth;
        canvas.height = video.videoHeight;
        const context = canvas.getContext('2d');
        if (!context) {
            showToast('Este navegador no pudo preparar la foto.', 'error');
            return;
        }
        context.drawImage(video, 0, 0, canvas.width, canvas.height);
        const challengeId = root.querySelector('#camera-challenge')?.value || '';
        stopCamera();
        canvas.toBlob(async blob => {
            canvas.width = 0;
            canvas.height = 0;
            if (!blob) {
                showToast('No se pudo capturar la foto. Inténtalo de nuevo.', 'error');
                renderCameraScreen();
                return;
            }
            const formData = new FormData();
            formData.append('image', blob, 'flashback.jpg');
            const query = challengeId ? `?challengeId=${encodeURIComponent(challengeId)}` : '';
            try {
                state.cameraReceipt = await request(`/events/${state.eventId}/photos${query}`, { method: 'POST', formData });
                try { state.cameraShots = await request(`/events/${state.eventId}/shots`); } catch (_error) { /* Mantén el recibo de captura y la última cuenta conocida. */ }
                renderCameraScreen();
            } catch (error) {
                state.cameraReceipt = null;
                showToast(error.message, 'error');
                renderCameraScreen();
            }
        }, 'image/jpeg', 0.88);
    }

    async function loadProfile() {
        showLoading('Abriendo tu perfil…');
        const [profile, stats, preferences, winners] = await Promise.allSettled([
            request('/me'), request('/me/stats'), request('/me/preferences'), request('/me/winning-photos')
        ]);
        if (profile.status === 'rejected') {
            setView(`<div class="empty-state"><div class="empty-state-inner"><h2>No pudimos cargar tu perfil</h2><p>${escapeHtml(profile.reason.message)}</p><button class="button" data-action="retry-profile">Intentar de nuevo</button></div></div>`);
            return;
        }
        state.profile = profile.value;
        state.stats = stats.status === 'fulfilled' ? stats.value : {};
        state.preferences = preferences.status === 'fulfilled' ? preferences.value : { showNameOnPhotos: true };
        state.winningPhotos = winners.status === 'fulfilled' ? winners.value : [];
        renderProfile();
    }

    function renderProfile() {
        const user = state.profile || state.user;
        const stats = state.stats || {};
        const isShown = Boolean(state.preferences?.showNameOnPhotos);
        setView(`${pageHeading('TU ESPACIO', 'Mi perfil', 'Gestiona tus datos y preferencias de privacidad.')}
            <section class="profile-cover" aria-hidden="true"></section>
            <div class="profile-identity">${userAvatar(user?.name || 'F', 'profile-avatar')}<div><h1>${escapeHtml(user?.name || '')}</h1><p>${escapeHtml(user?.email || '')}</p></div><button class="button button-secondary button-small" data-action="coming-soon">Cambiar avatar · Próximamente</button></div>
            <div class="stats-grid"><article class="stat-card"><div><span>Eventos creados</span><strong>${Number(stats.hostedEvents || 0)}</strong></div></article><article class="stat-card"><div><span>Eventos vividos</span><strong>${Number(stats.participatingEvents || 0)}</strong></div></article><article class="stat-card"><div><span>Fotos ganadoras</span><strong>${Array.isArray(state.winningPhotos) ? state.winningPhotos.length : 0}</strong></div></article></div>
            <div class="profile-grid">
                <section class="panel-card"><div class="section-header"><div><h2>Datos personales</h2><p>Actualiza cómo te ven en Flashback.</p></div></div>
                    <form class="form-stack" data-form="profile"><div class="field"><label for="profile-name">Nombre</label><input id="profile-name" name="name" value="${escapeHtml(user?.name || '')}" maxlength="80" required></div><div class="field"><label for="profile-bio">Sobre mí</label><textarea id="profile-bio" name="bio" maxlength="500" placeholder="Unas palabras sobre ti">${escapeHtml(user?.bio || '')}</textarea></div><div class="form-error" data-form-error role="alert"></div><button class="button" type="submit">Guardar cambios</button></form>
                </section>
                <section class="panel-card"><div class="section-header"><div><h2>Privacidad y cuenta</h2><p>Tú decides cómo compartir tu historia.</p></div></div>
                    <div class="settings-list"><div class="setting-row"><div class="setting-copy"><strong>Mostrar mi nombre en las fotos</strong><span>El ajuste se guarda en tu cuenta.</span></div><label class="toggle"><input type="checkbox" data-action="toggle-name" aria-label="Mostrar mi nombre en las fotos" ${isShown ? 'checked' : ''}><span></span></label></div>
                        <div class="setting-row"><div class="setting-copy"><strong>Avisos de revelado</strong><span>Notificaciones cuando llegue el momento.</span></div><span class="coming-soon">Próximamente</span></div>
                        <div class="setting-row"><div class="setting-copy"><strong>Descargar mis fotos</strong><span>Guarda tus recuerdos revelados.</span></div><button class="text-button small" data-action="coming-soon">Próximamente</button></div></div>
                    <div class="inline-actions" style="margin-top:18px"><button class="button button-secondary" data-action="change-password">Cambiar contraseña</button><button class="button button-danger" data-action="delete-account">Eliminar cuenta</button></div>
                </section>
            </div>`);
    }

    function openModal(title, description, body, submitLabel = 'Guardar', formName = '') {
        modalContent.innerHTML = `<h2 id="modal-title" class="modal-title">${escapeHtml(title)}</h2><p class="modal-description">${escapeHtml(description)}</p>${formName ? `<form class="form-stack" data-form="${escapeHtml(formName)}">${body}<div class="form-error" data-form-error role="alert"></div><div class="modal-actions"><button class="button button-quiet" type="button" data-close-modal>Cancelar</button><button class="button" type="submit">${escapeHtml(submitLabel)}</button></div></form>` : body}`;
        if (!modal.open) modal.showModal();
    }

    function openCreateEvent(event = null) {
        if (!state.eventTypes.length) {
            request('/event-types').then(types => { state.eventTypes = types || []; openCreateEvent(event); })
                .catch(error => showToast(error.message, 'error'));
            return;
        }
        const editing = Boolean(event);
        const now = new Date();
        const starts = apiDate(event?.startsAt) || new Date(now.getTime() + 3600000);
        const reveals = apiDate(event?.revealsAt) || new Date(now.getTime() + 7200000);
        const typeOptions = state.eventTypes.map(type => `<option value="${Number(type.id)}" ${Number(type.id) === Number(event?.typeId || state.eventTypes[0]?.id) ? 'selected' : ''}>${escapeHtml(type.name)}</option>`).join('');
        const body = `<div class="field"><label for="event-name">Nombre del evento</label><input id="event-name" name="name" required maxlength="120" value="${escapeHtml(event?.name || '')}" placeholder="Ej. Escapada a Lisboa"></div>
            <div class="field"><label for="event-type">Tipo</label><select id="event-type" name="typeId" required>${typeOptions}</select></div>
            <div class="form-row"><div class="field"><label for="event-start">Empieza</label><input id="event-start" name="startsAt" type="datetime-local" required value="${localDateTimeValue(starts)}"></div><div class="field"><label for="event-reveal">Se revela</label><input id="event-reveal" name="revealsAt" type="datetime-local" required value="${localDateTimeValue(reveals)}"></div></div>
            <div class="field"><label for="event-max">Fotos por persona</label><input id="event-max" name="maxPhotos" type="number" min="1" max="24" required value="${Number(event?.maxPhotos || 10)}"><span class="field-hint">Entre 1 y 24 disparos. El límite no podrá reducirse cuando empiece el evento.</span></div>
            <input type="hidden" name="eventId" value="${Number(event?.id || 0)}">`;
        openModal(editing ? 'Editar evento' : 'Crear un evento', editing ? 'Actualiza los detalles del carrete.' : 'Prepara el carrete que compartirás con tu gente.', body, editing ? 'Guardar cambios' : 'Crear evento', editing ? 'event-edit' : 'event-create');
    }

    function openJoinModal() {
        const body = `<div class="field"><label for="invite-code">Código de invitación</label><input id="invite-code" name="code" required maxlength="7" minlength="7" autocomplete="off" autocapitalize="characters" placeholder="ABC1234" class="mono"></div><p class="field-hint">Pide el código de 7 caracteres a quien creó el evento.</p><button class="button button-secondary" type="button" data-action="scan-qr">Escanear código QR</button><div id="qr-scan-area" class="section" hidden></div>`;
        openModal('Únete a un carrete', 'Introduce el código que te han compartido.', body, 'Unirme al evento', 'join');
    }

    async function startQrScanner() {
        const area = document.getElementById('qr-scan-area');
        if (!area) return;
        area.hidden = false;
        if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia || typeof window.BarcodeDetector !== 'function') {
            area.innerHTML = '<p class="field-hint">Este navegador no permite escanear QR. Puedes introducir el código de 7 caracteres manualmente.</p>';
            return;
        }
        try {
            stopQrScanner();
            const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
            if (!modal.open || !document.getElementById('qr-scan-area')) {
                stream.getTracks().forEach(track => track.stop());
                return;
            }
            state.qrStream = stream;
            area.innerHTML = '<video id="qr-scan-video" autoplay playsinline muted style="width:100%;max-height:240px;border-radius:12px;background:#080808"></video><p class="field-hint">Centra el código QR dentro del visor.</p>';
            const video = document.getElementById('qr-scan-video');
            video.srcObject = stream;
            video.play().catch(() => { /* El visor se activa cuando el navegador habilita la reproducción. */ });
            const detector = new window.BarcodeDetector({ formats: ['qr_code'] });
            const scan = async () => {
                if (!state.qrStream || !video.isConnected) return;
                try {
                    const codes = await detector.detect(video);
                    if (codes.length) {
                        const raw = String(codes[0].rawValue || '').trim();
                        let code = '';
                        try {
                            const url = new URL(raw);
                            code = (url.searchParams.get('invite') || url.searchParams.get('code') || '').toUpperCase();
                        } catch (_error) {
                            if (/^[A-Z0-9]{7}$/i.test(raw)) code = raw.toUpperCase();
                        }
                        if (/^[A-Z0-9]{7}$/.test(code)) {
                            const field = document.getElementById('invite-code');
                            if (field) field.value = code;
                            area.innerHTML = '<p class="field-hint">Código detectado. Confirma para unirte.</p>';
                            stopQrScanner();
                            return;
                        }
                    }
                } catch (_error) {
                    area.innerHTML = '<p class="field-hint">No se pudo leer este código. Introduce el código de 7 caracteres manualmente.</p>';
                    stopQrScanner();
                    return;
                }
                state.qrAnimationFrame = window.requestAnimationFrame(scan);
            };
            state.qrAnimationFrame = window.requestAnimationFrame(scan);
        } catch (_error) {
            stopQrScanner();
            area.innerHTML = '<p class="field-hint">No se pudo acceder a la cámara. Introduce el código de 7 caracteres manualmente.</p>';
        }
    }

    function stopQrScanner() {
        if (state.qrAnimationFrame !== null) {
            window.cancelAnimationFrame(state.qrAnimationFrame);
            state.qrAnimationFrame = null;
        }
        if (state.qrStream) {
            state.qrStream.getTracks().forEach(track => track.stop());
            state.qrStream = null;
        }
    }

    async function openInviteModal() {
        try {
            const invitation = await request(`/events/${state.eventId}/invitation`);
            const link = new URL(window.location.href);
            link.search = '';
            link.searchParams.set('invite', invitation.code);
            const body = `<div class="qr-wrap" id="invite-qr" aria-label="Código QR de invitación"></div><div class="section" style="text-align:center"><span class="eyebrow">CÓDIGO DE INVITACIÓN</span><p class="mono" style="font-size:26px;letter-spacing:.18em;margin:10px 0">${escapeHtml(invitation.code)}</p><p class="field-hint">Al abrir el enlace en móvil, inicia sesión y te uniremos al evento.</p><div class="inline-actions" style="justify-content:center;margin-top:16px"><button class="button button-secondary" type="button" data-action="copy-invite" data-code="${escapeHtml(invitation.code)}">Copiar código</button><button class="button button-quiet" type="button" data-action="copy-invite-link" data-link="${escapeHtml(link.href)}">Copiar enlace</button></div></div>`;
            openModal('Invita a tu gente', 'Comparte el código o escanea el QR para unirse al carrete.', body);
            renderQr('invite-qr', link.href, link.href);
        } catch (error) {
            showToast(error.message, 'error');
        }
    }

    function confirmExpel(userId) {
        const body = `<input type="hidden" name="userId" value="${Number(userId)}"><input type="hidden" name="eventId" value="${Number(state.eventId)}"><div class="reveal-banner">La persona perderá el acceso y sus fotos se retirarán del evento. No podrá volver a entrar con el mismo código.</div>`;
        openModal('¿Expulsar a esta persona?', 'Esta acción también retirará sus fotos del carrete.', body, 'Expulsar participante', 'confirm-expel');
    }

    function confirmDeleteEvent() {
        const body = `<input type="hidden" name="eventId" value="${Number(state.eventId)}"><div class="reveal-banner">Se eliminarán el evento, sus participantes y las fotos asociadas. Esta acción no se puede deshacer.</div>`;
        openModal('Eliminar este evento', 'Confirma que quieres borrar este carrete completo.', body, 'Eliminar evento', 'confirm-delete-event');
    }

    function editChallenge(challengeId) {
        const challenge = state.detail?.challenges?.find(item => Number(item.id) === Number(challengeId));
        if (!challenge) return;
        const body = `<div class="field"><label for="challenge-description">Descripción del reto</label><input id="challenge-description" name="description" maxlength="240" required value="${escapeHtml(challenge.description)}"></div><input type="hidden" name="challengeId" value="${Number(challenge.id)}">`;
        openModal('Editar reto', 'El reto debe pertenecer a este evento.', body, 'Guardar reto', 'challenge-edit');
    }

    function confirmDeleteChallenge(challengeId) {
        const body = `<input type="hidden" name="challengeId" value="${Number(challengeId)}"><div class="reveal-banner">Un reto asociado a una foto no se puede eliminar.</div>`;
        openModal('Eliminar reto', '¿Quieres quitar este reto del evento?', body, 'Eliminar reto', 'confirm-delete-challenge');
    }

    function openReportModal(photoId) {
        const body = `<div class="field"><label for="report-reason">Motivo del reporte</label><textarea id="report-reason" name="reason" maxlength="500" required placeholder="Cuéntanos qué debemos revisar"></textarea></div><input type="hidden" name="photoId" value="${Number(photoId)}">`;
        openModal('Reportar fotografía', 'El equipo de administración revisará el reporte.', body, 'Enviar reporte', 'report-photo');
    }

    function openPasswordModal() {
        const body = `<div class="field"><label for="current-password">Contraseña actual</label><input id="current-password" name="currentPassword" type="password" autocomplete="current-password" required></div><div class="field"><label for="new-password">Nueva contraseña</label><input id="new-password" name="newPassword" type="password" minlength="8" pattern="(?=.*[A-Z])(?=.*[0-9]).{8,}" title="Usa al menos 8 caracteres, una mayúscula y un número." autocomplete="new-password" required><span class="field-hint">Al menos 8 caracteres, una mayúscula y un número.</span></div>`;
        openModal('Cambiar contraseña', 'Usa una contraseña segura y diferente a la actual.', body, 'Actualizar contraseña', 'password');
    }

    function confirmDeleteAccount() {
        const body = '<div class="reveal-banner">Se borrarán tu cuenta y los eventos que organizaste, junto con sus dependencias. Esta acción no se puede deshacer.</div>';
        openModal('Eliminar mi cuenta', 'Antes de continuar, asegúrate de que quieres borrar tus datos.', body, 'Eliminar cuenta', 'confirm-delete-account');
    }

    async function handleFormSubmit(form) {
        const formData = new FormData(form);
        const values = Object.fromEntries(formData.entries());
        const formName = form.dataset.form;
        const errorTarget = form.querySelector('[data-form-error]');
        const submit = form.querySelector('button[type="submit"]');
        if (submit) { submit.disabled = true; submit.dataset.originalText = submit.textContent; submit.textContent = 'Un momento…'; }
        if (errorTarget) errorTarget.textContent = '';
        try {
            if (formName === 'login' || formName === 'register') {
                if (!form.reportValidity()) return;
                if (formName === 'register') {
                    await request('/auth/register', { method: 'POST', body: { name: values.name, email: values.email, password: values.password }, keepSession: true });
                }
                const user = await request('/auth/login', { method: 'POST', body: { email: values.email, password: values.password }, keepSession: true });
                state.user = user;
                state.profile = user;
                await enterAfterLogin();
                return;
            }
            if (formName === 'join') {
                const code = String(values.code || '').trim().toUpperCase();
                const joined = await request('/events/join', { method: 'POST', body: { code } });
                modal.close();
                showToast('Ya formas parte del evento.', 'success');
                await refreshEvents();
                navigate('event', joined.id);
                return;
            }
            if (formName === 'event-create' || formName === 'event-edit') {
                const payload = { typeId: Number(values.typeId), name: values.name.trim(), startsAt: toUtc(values.startsAt), revealsAt: toUtc(values.revealsAt), maxPhotos: Number(values.maxPhotos) };
                const editing = formName === 'event-edit';
                const saved = await request(editing ? `/events/${Number(values.eventId)}` : '/events', { method: editing ? 'PATCH' : 'POST', body: payload });
                modal.close();
                showToast(editing ? 'Evento actualizado.' : 'Evento creado. Invita a tu gente.', 'success');
                await refreshEvents();
                navigate('event', saved.id || Number(values.eventId));
                return;
            }
            if (formName === 'challenge-create' || formName === 'challenge-edit') {
                const editing = formName === 'challenge-edit';
                const path = `/events/${state.eventId}/challenges${editing ? `/${Number(values.challengeId)}` : ''}`;
                await request(path, { method: editing ? 'PATCH' : 'POST', body: { description: values.description.trim() } });
                modal.close();
                showToast(editing ? 'Reto actualizado.' : 'Reto añadido.', 'success');
                await loadEventDetail(state.eventId);
                return;
            }
            if (formName === 'confirm-expel') {
                await request(`/events/${Number(values.eventId)}/participants/${Number(values.userId)}`, { method: 'DELETE' });
                modal.close();
                showToast('Participante expulsado y fotos retiradas.', 'success');
                await refreshEvents();
                await loadEventDetail(state.eventId);
                return;
            }
            if (formName === 'confirm-delete-event') {
                await request(`/events/${Number(values.eventId)}`, { method: 'DELETE' });
                modal.close();
                showToast('Evento eliminado.', 'success');
                await refreshEvents();
                navigate('events');
                return;
            }
            if (formName === 'confirm-delete-challenge') {
                await request(`/events/${state.eventId}/challenges/${Number(values.challengeId)}`, { method: 'DELETE' });
                modal.close();
                showToast('Reto eliminado.', 'success');
                await loadEventDetail(state.eventId);
                return;
            }
            if (formName === 'confirm-delete-photo') {
                await request(`/photos/${Number(values.photoId)}`, { method: 'DELETE' });
                modal.close();
                showToast('Foto eliminada.', 'success');
                await loadEventDetail(state.eventId);
                return;
            }
            if (formName === 'report-photo') {
                await request(`/photos/${Number(values.photoId)}/reports`, { method: 'POST', body: { reason: values.reason.trim() } });
                modal.close();
                showToast('Reporte enviado. Gracias por ayudarnos a cuidar la comunidad.', 'success');
                return;
            }
            if (formName === 'profile') {
                state.profile = await request('/me', { method: 'PATCH', body: { name: values.name.trim(), bio: values.bio.trim() || null } });
                state.user = state.profile;
                modal.close();
                showToast('Perfil actualizado.', 'success');
                loadProfile();
                return;
            }
            if (formName === 'password') {
                await request('/me/password', { method: 'PUT', body: { currentPassword: values.currentPassword, newPassword: values.newPassword } });
                modal.close();
                showToast('Contraseña actualizada.', 'success');
                return;
            }
            if (formName === 'confirm-delete-account') {
                await request('/me', { method: 'DELETE' });
                modal.close();
                showToast('Tu cuenta ha sido eliminada.', 'success');
                renderAuth();
            }
        } catch (error) {
            if (errorTarget) errorTarget.textContent = error.message;
            else showToast(error.message, 'error');
        } finally {
            if (submit?.isConnected) {
                submit.disabled = false;
                submit.textContent = submit.dataset.originalText || 'Guardar';
            }
        }
    }

    async function enterAfterLogin() {
        renderShell();
        await refreshEvents();
        const params = new URLSearchParams(window.location.search);
        const invitationCode = params.get('invite');
        if (invitationCode) {
            try {
                const joined = await request('/events/join', { method: 'POST', body: { code: invitationCode.toUpperCase() } });
                showToast('Te uniste al evento desde la invitación.', 'success');
                cleanQuery();
                navigate('event', joined.id);
                return;
            } catch (error) {
                cleanQuery();
                showToast(error.message, 'error');
            }
        }
        const eventId = Number(params.get('event'));
        if (eventId > 0) {
            navigate('event', eventId);
            return;
        }
        navigate('home');
    }

    function cleanQuery() {
        const clean = new URL(window.location.href);
        clean.search = '';
        window.history.replaceState({}, '', clean.pathname);
    }

    async function refreshEvents() {
        try {
            state.events = await request('/events?state=all');
            if (!Array.isArray(state.events)) state.events = [];
        } catch (_error) {
            // La vista específica mostrará el error si necesita recargar los eventos.
        }
    }

    function navigate(view, eventId = null) {
        stopCamera();
        clearInterval(state.countdownTimer);
        state.countdownTimer = null;
        state.view = view;
        state.eventId = eventId === null ? state.eventId : Number(eventId);
        if (view === 'event' && state.eventId) {
            const url = new URL(window.location.href);
            url.search = '';
            url.searchParams.set('event', state.eventId);
            window.history.replaceState({}, '', `${url.pathname}${url.search}`);
        }
        renderShell();
        if (view === 'home') loadDashboard();
        else if (view === 'events') loadEventsPage();
        else if (view === 'event' && state.eventId) loadEventDetail(state.eventId);
        else if (view === 'camera' && state.eventId) openCamera();
        else if (view === 'profile') loadProfile();
        else loadEventsPage();
    }

    function stopCamera() {
        if (state.cameraStream) {
            state.cameraStream.getTracks().forEach(track => track.stop());
            state.cameraStream = null;
        }
        const video = root?.querySelector('#camera-video');
        if (video) video.srcObject = null;
    }

    async function handleAction(action, element) {
        if (action === 'toggle-auth') { renderAuth(root.querySelector('[data-form="login"]') ? 'register' : 'login'); return; }
        if (action === 'logout') {
            try { await request('/auth/logout', { method: 'POST', keepSession: true }); } catch (_error) { /* Invalida el estado local aunque la red falle. */ }
            renderAuth();
            return;
        }
        if (action === 'open-create') { openCreateEvent(); return; }
        if (action === 'open-join') { openJoinModal(); return; }
        if (action === 'scan-qr') { await startQrScanner(); return; }
        if (action === 'retry-home') { loadDashboard(); return; }
        if (action === 'retry-events') { loadEventsPage(); return; }
        if (action === 'retry-profile') { loadProfile(); return; }
        if (action === 'back-to-event') { navigate('event', state.eventId); return; }
        if (action === 'open-camera') { await openCamera(); return; }
        if (action === 'resume-camera') { await openCamera(); return; }
        if (action === 'capture') { await capturePhoto(); return; }
        if (action === 'invite') { await openInviteModal(); return; }
        if (action === 'edit-event') { openCreateEvent(state.detail?.event); return; }
        if (action === 'delete-event') { confirmDeleteEvent(); return; }
        if (action === 'add-challenge') {
            const body = '<div class="field"><label for="challenge-description">Descripción del reto</label><input id="challenge-description" name="description" maxlength="240" required placeholder="Ej. El mejor paisaje"></div>';
            openModal('Añadir un reto', 'Propón una misión para compartir durante el evento.', body, 'Añadir reto', 'challenge-create');
            return;
        }
        if (action === 'edit-challenge') { editChallenge(element.dataset.challengeId); return; }
        if (action === 'delete-challenge') { confirmDeleteChallenge(element.dataset.challengeId); return; }
        if (action === 'confirm-expel') { confirmExpel(element.dataset.userId); return; }
        if (action === 'view-reel') { root.querySelector('#revealed-reel')?.scrollIntoView({ behavior: 'smooth', block: 'start' }); return; }
        if (action === 'vote') {
            try {
                await request(`/events/${state.eventId}/votes`, { method: 'POST', body: { photoId: Number(element.dataset.photoId) } });
                showToast('Tu voto quedó guardado.', 'success');
                await loadEventDetail(state.eventId);
            } catch (error) { showToast(error.message, 'error'); }
            return;
        }
        if (action === 'report-photo') { openReportModal(element.dataset.photoId); return; }
        if (action === 'delete-photo') {
            const photoId = Number(element.dataset.photoId);
            const body = `<input type="hidden" name="photoId" value="${photoId}"><div class="reveal-banner">La foto y sus votos se eliminarán del carrete. Esta acción no se puede deshacer.</div>`;
            openModal('Eliminar fotografía', 'Confirma que quieres borrar esta foto revelada.', body, 'Eliminar foto', 'confirm-delete-photo');
            return;
        }
        if (action === 'change-password') { openPasswordModal(); return; }
        if (action === 'delete-account') { confirmDeleteAccount(); return; }
        if (action === 'coming-soon') { showToast('Esta función estará disponible próximamente.'); return; }
        if (action === 'copy-invite' || action === 'copy-invite-link') {
            const text = action === 'copy-invite' ? element.dataset.code : element.dataset.link;
            try {
                await navigator.clipboard.writeText(text);
                showToast(action === 'copy-invite' ? 'Código copiado.' : 'Enlace copiado.', 'success');
            } catch (_error) { showToast(`Copia este dato: ${text}`); }
        }
    }

    async function savePreference(checked) {
        try {
            state.preferences = await request('/me/preferences', { method: 'PATCH', body: { showNameOnPhotos: checked } });
            showToast('Preferencia guardada.', 'success');
        } catch (error) {
            const checkbox = root.querySelector('[data-action="toggle-name"]');
            if (checkbox) checkbox.checked = !checked;
            showToast(error.message, 'error');
        }
    }

    async function initialize() {
        modal.addEventListener('click', event => {
            if (event.target.closest('[data-close-modal]')) modal.close();
            const action = event.target.closest('[data-action]');
            if (action) handleAction(action.dataset.action, action);
        });
        modal.addEventListener('submit', event => {
            const form = event.target.closest('form[data-form]');
            if (!form) return;
            event.preventDefault();
            handleFormSubmit(form);
        });
        modal.addEventListener('close', () => { stopQrScanner(); modalContent.replaceChildren(); });

        root.addEventListener('click', event => {
            const nav = event.target.closest('[data-nav]');
            if (nav) { navigate(nav.dataset.nav); return; }
            const filter = event.target.closest('[data-event-filter]');
            if (filter) { state.eventFilter = filter.dataset.eventFilter; renderEventsPage(); return; }
            const action = event.target.closest('[data-action]');
            if (action) { handleAction(action.dataset.action, action); return; }
            const eventCardElement = event.target.closest('[data-event-id]');
            if (eventCardElement) { event.preventDefault(); navigate('event', eventCardElement.dataset.eventId); return; }
        });
        root.addEventListener('keydown', event => {
            const card = event.target.closest('.event-card[data-event-id]');
            if (card && (event.key === 'Enter' || event.key === ' ')) {
                event.preventDefault();
                navigate('event', card.dataset.eventId);
            }
        });
        root.addEventListener('submit', event => {
            const form = event.target.closest('form[data-form]');
            if (!form) return;
            event.preventDefault();
            handleFormSubmit(form);
        });
        root.addEventListener('change', event => {
            if (event.target.matches('[data-action="toggle-name"]')) savePreference(event.target.checked);
        });
        try {
            const session = await request('/auth/session', { keepSession: true });
            if (session?.authenticated && session.user) {
                state.user = session.user;
                state.profile = session.user;
                await enterAfterLogin();
            } else {
                renderAuth();
            }
        } catch (_error) {
            renderAuth();
            showToast('No se pudo comprobar la sesión. Puedes intentar iniciar sesión.', 'error');
        }
    }

    initialize();
})();
