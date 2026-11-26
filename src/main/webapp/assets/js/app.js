(() => {
    'use strict';

    const APP_BASE = new URL('.', window.location.href).pathname;
    const API = `${APP_BASE}api`;
    const participantActivityTracker = window.FlashbackParticipantActivity.createTracker(() => window.localStorage);
    const joinRequestGuard = window.FlashbackJoinGuard.create();
    const root = document.getElementById('app');
    const modal = document.getElementById('modal');
    const modalContent = document.getElementById('modal-content');
    const toastRegion = document.getElementById('toast-region');
    let avatarVersion = Date.now();
    let avatarUploading = false;
    const state = {
        user: null,
        view: 'home',
        eventId: null,
        events: [],
        eventResults: [],
        eventTypes: [],
        eventFilter: 'all',
        detail: null,
        profile: null,
        stats: null,
        preferences: null,
        cameraStream: null,
        cameraEvents: [],
        qrStream: null,
        qrAnimationFrame: null,
        cameraReceipt: null,
        cameraShots: null,
        countdownTimer: null,
        lastEventStateRefresh: 0,
        onboardingStep: 0,
        draftChallenges: [],
        eventDraft: {},
        editingEvent: null,
        formReturnView: 'home',
        joinReturnView: 'home',
        inviteCode: '',
        invitation: null,
        cameraChallengeId: '',
        permissionCamera: true,
        permissionNotifications: false,
        winningPhotos: [],
        adminFilter: 'all', adminReportFilter: 'PENDIENTE', adminSearch: '', adminPage: 0, pendingReports: null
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

    function relativeTime(value) {
        const date = apiDate(value);
        if (!date) return 'fecha desconocida';
        const seconds = Math.max(0, Math.floor((Date.now() - date.getTime()) / 1000));
        if (seconds < 60) return 'hace menos de 1 min';
        const minutes = Math.floor(seconds / 60);
        if (minutes < 60) return `hace ${minutes} min`;
        const hours = Math.floor(minutes / 60);
        if (hours < 24) return `hace ${hours} h`;
        const days = Math.floor(hours / 24);
        return `hace ${days} ${days === 1 ? 'día' : 'días'}`;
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

    function userAvatar(name, extraClass = '', id = state.user?.id) {
        const userId = Number(id);
        const image = Number.isSafeInteger(userId) && userId > 0
            ? `<img class="avatar-image" data-user-id="${userId}" src="${API}/users/${userId}/avatar?v=${avatarVersion}" alt="" loading="lazy">` : '';
        return `<span class="avatar ${extraClass}" aria-hidden="true">${escapeHtml(initials(name))}${image}</span>`;
    }

    async function uploadAvatar(input) {
        const file = input.files?.[0];
        if (!file || avatarUploading) return;
        if (!['image/jpeg', 'image/png'].includes(file.type) || file.size > 2 * 1024 * 1024 || file.size === 0) {
            input.value = '';
            showToast('Selecciona una imagen JPG o PNG de hasta 2 MiB.', 'error');
            return;
        }
        const userId = state.user?.id;
        avatarUploading = true;
        input.disabled = true;
        try {
            const formData = new FormData();
            formData.append('image', file);
            await request('/me/avatar', { method: 'POST', formData });
            avatarVersion = Math.max(Date.now(), avatarVersion + 1);
            if (state.user?.id === userId) {
                root.querySelectorAll('.avatar-image').forEach(image => {
                    if (image.dataset.userId === String(userId)) {
                        image.hidden = false;
                        image.src = `${API}/users/${userId}/avatar?v=${avatarVersion}`;
                    }
                });
                showToast('Foto de perfil actualizada.', 'success');
            }
        } catch (error) {
            showToast(error.message, 'error');
        } finally {
            avatarUploading = false;
            input.disabled = false;
            input.value = '';
        }
    }

    function iconSvg(name) {
        const paths = {
            bolt: '<path d="M14 2 5 13h7l-1 9 9-12h-7l1-8Z" fill="currentColor" stroke="none"/>',
            home: '<path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1V10Z"/>',
            events: '<rect x="3" y="4" width="18" height="17" rx="3"/><path d="M8 2v4m8-4v4M3 9h18"/>',
            camera: '<path d="M4 8h3l2-3h6l2 3h3a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2Z"/><circle cx="12" cy="14" r="3.5"/>',
            winners: '<path d="m12 3 2.7 5.5 6.1.9-4.4 4.3 1 6.1-5.4-2.9-5.4 2.9 1-6.1-4.4-4.3 6.1-.9L12 3Z"/>',
            profile: '<circle cx="12" cy="8" r="3.5"/><path d="M5 21v-2a7 7 0 0 1 14 0v2H5Z"/>',
            reports: '<path d="M5 21V4m0 1c5-3 9 3 14 0v10c-5 3-9-3-14 0"/>',
            create: '<path d="M12 5v14M5 12h14"/>',
            join: '<rect x="3" y="3" width="6" height="6" rx="1"/><rect x="15" y="3" width="6" height="6" rx="1"/><rect x="3" y="15" width="6" height="6" rx="1"/><path d="M15 15h2v2h-2zm4 0h2v6h-2m-4-2h4"/>',
            logout: '<path d="M10 17l5-5-5-5m5 5H3"/><path d="M12 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-6"/>',
            clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
            arrow: '<path d="M5 12h14m-6-6 6 6-6 6"/>',
            chevron: '<path d="m9 18 6-6-6-6"/>',
            check: '<path d="m5 12 4 4L19 6"/>',
            close: '<path d="m6 6 12 12M18 6 6 18"/>'
        };
        return `<svg class="icon-svg" viewBox="0 0 24 24" aria-hidden="true" focusable="false">${paths[name] || ''}</svg>`;
    }

    function brandMark() {
        return `<span class="brand-mark" aria-hidden="true">${iconSvg('bolt')}</span>`;
    }

    async function request(path, options = {}) {
        const requestUser = state.user;
        const headers = new Headers(options.headers || {});
        const method = options.method || 'GET';
        const init = { method, credentials: 'same-origin', headers };
        if (method === 'GET') init.cache = 'no-store';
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
            if (response.status === 401 && state.user && state.user === requestUser && !options.keepSession) {
                state.user = null;
                stopCamera();
                renderAuth();
                showToast('Tu sesión terminó. Vuelve a iniciar sesión.', 'error');
            }
            throw error;
        }
        return payload;
    }

    async function requestJoin(code) {
        const result = await joinRequestGuard.run(state.user.id, code, () => request('/events/join', {
            method: 'POST',
            body: { code, expectedUserId: state.user.id }
        }));
        return result.started ? result.value : null;
    }

    let winnersRequest = null;
    function fetchWinningPhotos() {
        const user = state.user;
        if (winnersRequest?.user === user) return winnersRequest.promise;
        const pending = { user };
        pending.promise = request('/me/winning-photos').then(photos => {
            if (!Array.isArray(photos)) throw new Error('La respuesta de fotos ganadoras no es válida.');
            if (photos.some(photo => !photo || !Number.isSafeInteger(photo.photoId) || photo.photoId < 1 ||
                !Number.isSafeInteger(photo.eventId) || photo.eventId < 1)) throw new Error('La respuesta de fotos ganadoras no es válida.');
            return photos;
        }).finally(() => { if (winnersRequest === pending) winnersRequest = null; });
        winnersRequest = pending;
        return pending.promise;
    }

    function updateEventCovers(current) {
        if (!state.events.some(eventIsRevealed)) return;
        fetchWinningPhotos().then(photos => {
            if (!current() || !['home', 'events'].includes(state.view)) return;
            state.winningPhotos = photos;
            if (state.view === 'home') renderDashboard();
            else renderEventsPage();
        }).catch(() => {});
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
        const profileViews = ['profile', 'profile-edit', 'account-privacy', 'change-password'];
        const active = state.view === view
            || (view === 'events' && (state.view === 'event' || state.view === 'invite'))
            || (view === 'admin-events' && state.view === 'admin-event')
            || (view === 'camera' && state.view === 'camera')
            || (view === 'profile' && profileViews.includes(state.view));
        return `<button type="button" class="nav-item ${active ? 'active' : ''}" data-nav="${view}" aria-current="${active ? 'page' : 'false'}"><span class="nav-icon">${iconSvg(icon)}</span><span class="nav-label">${label}</span>${view === 'admin-reports' ? `<span class="report-count" ${state.pendingReports > 0 ? '' : 'hidden'} aria-label="${Number(state.pendingReports) || 0} reportes pendientes">${Number(state.pendingReports) || 0}</span>` : ''}</button>`;
    }

    function renderShell() {
        const name = state.user?.name || 'Flashback';
        const email = state.user?.email || '';
        if (state.user?.role === 'ADMIN') {
            const links = `${navItem('admin', 'home', 'Panel')}${navItem('admin-users', 'profile', 'Usuarios')}${navItem('admin-events', 'events', 'Eventos')}${navItem('admin-reports', 'reports', 'Reportes')}`;
            root.innerHTML = `<div class="app-shell admin-shell"><aside class="sidebar" aria-label="Administración"><div class="sidebar-brand"><div class="brand-lockup">${brandMark()}<span class="brand-word">flashback</span><span class="admin-badge">ADMIN</span></div></div><nav class="sidebar-nav">${links}</nav><div class="sidebar-bottom"><div class="sidebar-user">${userAvatar(name)}<div class="sidebar-user-copy"><strong>${escapeHtml(name)}</strong><span>${escapeHtml(email)}</span></div><button class="icon-button" type="button" data-action="logout" aria-label="Cerrar sesión">${iconSvg('logout')}</button></div></div></aside><main class="app-main"><section id="view-content" class="view-content" aria-live="polite"></section></main><nav class="mobile-nav" aria-label="Administración">${links}</nav></div>`;
            return;
        }
        root.innerHTML = `
            <div class="app-shell">
                <aside class="sidebar" aria-label="Navegación principal">
                    <div class="sidebar-brand"><div class="brand-lockup">${brandMark()}<span class="brand-word">flashback</span></div></div>
                    <nav class="sidebar-nav">
                        ${navItem('home', 'home', 'Inicio')}
                        ${navItem('events', 'events', 'Mis eventos')}
                        ${navItem('camera', 'camera', 'Cámara')}
                        ${navItem('winners', 'winners', 'Fotos ganadoras')}
                        ${navItem('profile', 'profile', 'Perfil')}
                    </nav>
                    <button class="button sidebar-create" type="button" data-action="open-create">${iconSvg('create')}<span>Crear evento</span></button>
                    <div class="sidebar-bottom">
                        <div class="sidebar-user">${userAvatar(name)}<div class="sidebar-user-copy"><strong>${escapeHtml(name)}</strong><span>${escapeHtml(email)}</span></div><button class="icon-button sidebar-logout" type="button" data-action="logout" aria-label="Cerrar sesión">${iconSvg('logout')}</button></div>
                    </div>
                </aside>
                <main class="app-main">
                    <section id="view-content" class="view-content" aria-live="polite"></section>
                </main>
                <nav class="mobile-nav" aria-label="Navegación inferior">
                    ${navItem('home', 'home', 'Inicio')}
                    ${navItem('camera', 'camera', 'Cámara')}
                    ${navItem('profile', 'profile', 'Perfil')}
                </nav>
            </div>`;
    }

    function renderAuth(mode = 'login') {
        stopCamera();
        clearInterval(state.countdownTimer);
        state.countdownTimer = null;
        state.user = null;
        state.pendingReports = null;
        const register = mode === 'register';
        root.innerHTML = `
            <main class="auth-screen">
                <section class="auth-story" aria-label="Flashback">
                    <div class="brand-lockup">${brandMark()}<span class="brand-word">flashback</span></div>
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
                        <div class="brand-lockup">${brandMark()}<span class="brand-word">flashback</span></div>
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

    function onboardingStorageKey() {
        const identity = state.user?.id || state.user?.email || 'account';
        return `flashback-onboarding:${String(identity).toLowerCase()}`;
    }

    function onboardingProgress() {
        try {
            return JSON.parse(localStorage.getItem(onboardingStorageKey()) || 'null');
        } catch (_error) {
            return null;
        }
    }

    function saveOnboardingProgress(complete = false) {
        try {
            localStorage.setItem(onboardingStorageKey(), JSON.stringify({ complete, step: state.onboardingStep }));
        } catch (_error) {
            // El recorrido sigue funcionando en memoria si el navegador bloquea el almacenamiento local.
        }
    }

    function beginOnboarding() {
        const progress = onboardingProgress();
        state.onboardingStep = progress?.complete ? 0 : Math.min(2, Math.max(0, Number(progress?.step || 0)));
        state.view = 'onboarding';
        renderOnboarding();
    }

    function renderOnboarding() {
        const slides = [
            { kicker: 'BIENVENIDA', title: 'Una cámara para todo el grupo.', copy: 'Viajes, fiestas, bodas o escapadas: crea un evento, comparte el código y todos hacéis fotos en el mismo carrete.', art: 'group' },
            { kicker: 'COMO UNA DESECHABLE', title: 'Cada foto cuenta.', copy: 'Tienes un número limitado de disparos por evento. Sin repetir, sin filtros, sin posar demasiado.', art: 'shots' },
            { kicker: 'EL REVELADO', title: 'Lo bueno, después.', copy: 'Nadie ve las fotos hasta el revelado. Luego votáis la foto ganadora.', art: 'reveal' }
        ];
        const slide = slides[state.onboardingStep];
        const finalSlide = state.onboardingStep === slides.length - 1;
        root.innerHTML = `<main class="welcome-screen">
            <header class="welcome-header"><div class="brand-lockup">${brandMark()}<span class="brand-word">flashback</span></div><button class="text-button" type="button" data-action="skip-welcome">Saltar</button></header>
            <button class="icon-button welcome-back" type="button" data-action="welcome-previous" aria-label="Volver" ${state.onboardingStep === 0 ? 'disabled' : ''}>${iconSvg('chevron')}</button>
            <section class="welcome-content" aria-live="polite"><div class="welcome-art ${slide.art}" aria-hidden="true"><span class="welcome-polaroid first"></span><span class="welcome-polaroid second"></span><span class="welcome-polaroid third"></span></div>
                <span class="eyebrow">${slide.kicker}</span><h1>${slide.title}</h1><p>${slide.copy}</p>
            </section>
            <footer class="welcome-footer"><div class="welcome-pagination" aria-label="Página ${state.onboardingStep + 1} de 3">${slides.map((_item, index) => `<button type="button" class="pagination-dot ${index === state.onboardingStep ? 'active' : ''}" data-action="welcome-page" data-step="${index}" aria-label="Ir a la página ${index + 1}" aria-current="${index === state.onboardingStep ? 'step' : 'false'}"></button>`).join('')}</div>
                <button class="button button-block" type="button" data-action="welcome-next">${finalSlide ? 'Empezar' : 'Siguiente'} ${iconSvg('arrow')}</button>
            </footer>
        </main>`;
    }

    function renderPermissionScreen() {
        state.view = 'permissions';
        root.innerHTML = `<main class="permission-screen"><header class="welcome-header"><div class="brand-lockup">${brandMark()}<span class="brand-word">flashback</span></div></header>
            <section class="permission-content"><span class="permission-camera-icon">${iconSvg('camera')}</span><span class="eyebrow">ANTES DE EMPEZAR</span><h1>Un último paso.</h1><p>Necesitamos estos permisos para que puedas capturar y enterarte del revelado.</p>
                <div class="permission-list"><label class="permission-row"><span class="permission-row-icon">${iconSvg('camera')}</span><span class="setting-copy"><strong>Cámara</strong><span>Para hacer fotos dentro del evento.</span></span><span class="toggle"><input type="checkbox" data-action="permission-camera" aria-label="Permitir cámara" ${state.permissionCamera ? 'checked' : ''}><span></span></span></label>
                <label class="permission-row"><span class="permission-row-icon">${iconSvg('clock')}</span><span class="setting-copy"><strong>Notificaciones</strong><span>Te avisamos cuando se revele el carrete.</span></span><span class="toggle"><input type="checkbox" data-action="permission-notifications" aria-label="Permitir notificaciones" ${state.permissionNotifications ? 'checked' : ''}><span></span></span></label></div>
                <button class="button button-block" type="button" data-action="allow-permissions">Permitir y empezar</button><button class="text-button permission-skip" type="button" data-action="finish-welcome">Ahora no</button>
            </section></main>`;
    }

    async function finishOnboarding(requestPermissions = false) {
        if (requestPermissions && state.permissionCamera && window.isSecureContext && navigator.mediaDevices?.getUserMedia) {
            try {
                const stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
                stream.getTracks().forEach(track => track.stop());
            } catch (_error) {
                showToast('No se concedió acceso a la cámara. Puedes activarlo más tarde desde el navegador.', 'error');
            }
        }
        if (requestPermissions && state.permissionNotifications && 'Notification' in window && Notification.permission === 'default') {
            try { await Notification.requestPermission(); } catch (_error) { /* La aplicación sigue disponible aunque se deniegue el permiso. */ }
        }
        saveOnboardingProgress(true);
        await enterAfterLogin();
    }

    function eventTypeName(event) {
        return state.eventTypes.find(type => type.id === event.typeId)?.name || 'Evento';
    }

    function eventTypeClass(event) {
        const type = eventTypeName(event).toLowerCase();
        if (type.includes('viaje')) return 'travel';
        if (type.includes('cumple')) return 'birthday';
        if (type.includes('boda')) return 'wedding';
        if (type.includes('festival')) return 'festival';
        if (type.includes('fiesta')) return 'party';
        return 'default-cover';
    }

    function bannerArt(typeName) {
        const type = String(typeName || '').toLowerCase();
        let art;
        if (type.includes('viaje')) art = '<circle cx="176" cy="38" r="18" fill="#f0cfad"/><path d="M20 111 L75 52 Q80 47 85 52 L140 111 Q145 118 136 118 L24 118 Q15 118 20 111 Z" fill="#d89c65"/><path d="M90 111 L139 65 Q144 61 149 65 L210 111 Q218 118 207 118 L94 118 Q84 118 90 111 Z" fill="#e0b547"/><path d="M49 32 Q47 29 51 28 L75 30 L88 17 Q91 14 94 17 L87 33 L99 38 Q102 40 99 42 L82 39 L75 47 Q72 49 71 46 L73 37 Z" fill="#f0cfad"/>';
        else if (type.includes('festival')) art = '<path d="M35 105 L114 28 Q120 22 126 28 L205 105 Q211 113 201 113 L39 113 Q29 113 35 105 Z" fill="#d89c65"/><path d="M76 107 L115 53 Q120 47 125 53 L164 107 Q168 113 160 113 L80 113 Q72 113 76 107 Z" fill="#e0b547"/><rect x="110" y="76" width="20" height="37" rx="9" fill="#f0cfad"/>';
        else if (type.includes('fiesta')) art = '<circle cx="70" cy="72" r="28" fill="#d89c65"/><circle cx="139" cy="61" r="34" fill="#e0b547"/><circle cx="187" cy="91" r="19" fill="#f0cfad"/><path d="M39 28 Q120 69 201 28 L192 45 Q120 77 48 45 Z" fill="#f0cfad"/>';
        else if (type.includes('boda')) art = '<circle cx="93" cy="79" r="36" fill="#e0b547"/><circle cx="147" cy="79" r="36" fill="#d89c65"/><circle cx="93" cy="79" r="22" fill="#f0cfad"/><circle cx="147" cy="79" r="22" fill="#f0cfad"/><path d="M120 43 C95 28 105 13 120 25 C135 13 145 28 120 43 Z" fill="#e0b547"/>';
        else if (type.includes('cumple')) art = '<rect x="58" y="72" width="124" height="45" rx="12" fill="#d89c65"/><rect x="70" y="57" width="100" height="25" rx="10" fill="#f0cfad"/><rect x="85" y="35" width="10" height="26" rx="5" fill="#e0b547"/><rect x="115" y="30" width="10" height="31" rx="5" fill="#e0b547"/><rect x="145" y="35" width="10" height="26" rx="5" fill="#e0b547"/><circle cx="90" cy="27" r="6" fill="#f0cfad"/><circle cx="120" cy="22" r="6" fill="#f0cfad"/><circle cx="150" cy="27" r="6" fill="#f0cfad"/>';
        else art = '<circle cx="70" cy="52" r="16" fill="#f0cfad"/><rect x="48" y="70" width="44" height="48" rx="20" fill="#d89c65"/><circle cx="120" cy="43" r="18" fill="#f0cfad"/><rect x="96" y="63" width="48" height="55" rx="22" fill="#e0b547"/><circle cx="170" cy="52" r="16" fill="#f0cfad"/><rect x="148" y="70" width="44" height="48" rx="20" fill="#d89c65"/>';
        art = art.replaceAll('#f0cfad', '#FFFFFF').replaceAll('#d89c65', '#3DA5D9').replaceAll('#e0b547', '#FFD23F');
        return `<svg class="banner-art" viewBox="0 0 240 140" preserveAspectRatio="xMidYMid meet" aria-hidden="true" focusable="false" opacity=".8">${art}</svg>`;
    }

    function coverPhoto(eventId) {
        return (state.winningPhotos || []).filter(photo => photo.eventId === Number(eventId)).reduce((best, photo) => {
            if (!best) return photo;
            const time = apiDate(photo.takenAt)?.getTime() ?? Infinity;
            const bestTime = apiDate(best.takenAt)?.getTime() ?? Infinity;
            const fraction = (String(photo.takenAt || '').match(/\.(\d+)/)?.[1] || '').padEnd(9, '0');
            const bestFraction = (String(best.takenAt || '').match(/\.(\d+)/)?.[1] || '').padEnd(9, '0');
            return time < bestTime || (time === bestTime && (fraction < bestFraction || (fraction === bestFraction && photo.photoId < best.photoId))) ? photo : best;
        }, null);
    }

    function eventIsRevealed(event) {
        return event?.revealed === true;
    }

    function eventHasStarted(event) {
        return event?.inProgress === true || eventIsRevealed(event);
    }

    function eventIsInProgress(event) {
        return event?.inProgress === true;
    }

    function statusChip(event) {
        return eventIsRevealed(event)
            ? `<span class="status-chip revealed">${iconSvg('check')} Revelado</span>`
            : `<span class="status-chip">${iconSvg('clock')} En carrete</span>`;
    }

    function eventCard(event) {
        const revealed = eventIsRevealed(event);
        const inProgress = eventIsInProgress(event);
        const participantCount = Number(event.participantCount || event.participantsCount || 0);
        const date = apiDate(event.startsAt);
        const stamp = date ? new Intl.DateTimeFormat('es-ES', { day: '2-digit', month: '2-digit', year: '2-digit' }).format(date) : '';
        const countdownTarget = inProgress ? event.revealsAt : event.startsAt;
        const cover = revealed && coverPhoto(event.id);
        return `<a class="event-card ${revealed ? 'event-card-revealed' : inProgress ? 'event-card-active' : 'event-card-upcoming'}" href="${escapeHtml(`${APP_BASE}?event=${Number(event.id)}`)}" data-event-id="${Number(event.id)}" aria-label="Abrir evento ${escapeHtml(event.name)}">
            ${revealed ? `<span class="event-mini-polaroid"><span class="event-mini-photo ${eventTypeClass(event)}">${cover ? `<img class="event-cover-image" src="${API}/photos/${cover.photoId}/content" alt="" loading="lazy">` : bannerArt(eventTypeName(event))}<span class="date-stamp">${escapeHtml(stamp)}</span></span></span>` : `<span class="event-card-cover ${eventTypeClass(event)}"><span class="event-type-chip">${inProgress ? 'EN CURSO' : 'PRÓXIMAMENTE'}</span>${bannerArt(eventTypeName(event))}</span>`}
            <span class="event-card-body"><span class="event-card-heading"><span><span class="event-type-label">${escapeHtml(eventTypeName(event))}${Number(event.hostId) === Number(state.user?.id) ? ' · ANFITRIÓN' : ''}</span><strong>${escapeHtml(event.name)}</strong></span>${revealed ? '<span class="revealed-label">REVELADO</span>' : iconSvg('chevron')}</span>
                <span class="event-meta"><span>${escapeHtml(dateTimeLabel(event.startsAt, { year: undefined, hour: undefined, minute: undefined }))}</span><span>${Number(event.maxPhotos)} fotos por persona${participantCount ? ` · ${participantCount} participantes` : ''}</span></span>
                ${revealed ? '' : `<span class="event-countdown"><span>${iconSvg('clock')} ${inProgress ? 'Se revela en' : 'Empieza en'}</span><strong>${escapeHtml(durationUntil(countdownTarget))}</strong></span>`}
            </span>
        </a>`;
    }

    function pageHeading(kicker, title, subtitle, action = '') {
        return `<div class="page-heading"><div><span class="eyebrow">${escapeHtml(kicker)}</span><h1>${escapeHtml(title)}</h1>${subtitle ? `<p>${escapeHtml(subtitle)}</p>` : ''}</div>${action}</div>`;
    }

    let navigationVersion = 0;
    const loadVersions = {};
    function currentLoad(name) {
        const navigation = navigationVersion;
        const version = loadVersions[name] = (loadVersions[name] || 0) + 1;
        return () => navigation === navigationVersion && loadVersions[name] === version && Boolean(state.user);
    }

    function adminButton(label, operation, id) {
        return `<button type="button" class="button button-secondary button-small" data-action="admin-confirm" data-operation="${operation}" data-id="${Number(id)}">${label}</button>`;
    }

    function adminReports(reports) {
        if (!reports.length) return '<p class="muted">No hay reportes en esta sección.</p>';
        return reports.map(report => `<article class="admin-row">${report.photoRevealed === true && report.photoWithdrawn === false ? `<img class="admin-report-photo" src="${API}/photos/${Number(report.photoId)}/content" alt="Foto reportada #${Number(report.photoId)}" loading="lazy">` : '<span class="admin-report-photo admin-photo-placeholder">Sin imagen</span>'}<div><strong>Foto #${Number(report.photoId)}</strong><p>${escapeHtml(report.reason)}</p><p>Autor: ${escapeHtml(report.authorName || 'Desconocido')} · Evento: ${escapeHtml(report.eventName || 'Desconocido')}</p><small>${escapeHtml(report.status)} · ${escapeHtml(relativeTime(report.createdAt))} · Reportado por ${escapeHtml(report.reporterName || `usuario #${Number(report.userId)}`)}</small></div>${report.status === 'PENDIENTE' ? `<div class="admin-actions">${adminButton('Eliminar foto', 'delete-photo', report.photoId)}${Number.isSafeInteger(Number(report.authorId)) && Number(report.authorId) > 0 && Number(report.authorId) !== Number(state.user.id) ? adminButton('Bloquear autor', 'block', report.authorId) : ''}${adminButton('Ignorar', 'ignore-report', report.id)}</div>` : ''}</article>`).join('');
    }

    function adminEvents(events) {
        if (!events.length) return '<p class="muted">No hay eventos.</p>';
        return events.map(event => `<a class="admin-row admin-event-link" href="${escapeHtml(`${APP_BASE}?view=admin-event&event=${Number(event.id)}`)}" data-admin-event-id="${Number(event.id)}"><div><strong>${escapeHtml(event.name)}</strong><p>${escapeHtml(event.typeName || 'Sin tipo')} · Anfitrión: ${escapeHtml(event.hostName || 'Desconocido')} · ${Number(event.participantCount) || 0} participantes · ${escapeHtml(dateTimeLabel(event.startsAt))}</p></div><span class="admin-badge">${event.revealed ? 'REVELADO' : event.inProgress ? 'EN CURSO' : 'PRÓXIMO'}</span></a>`).join('');
    }

    async function loadAdmin() {
        if (state.user?.role !== 'ADMIN') return;
        const current = currentLoad('admin');
        const view = state.view;
        showLoading('Cargando administración…');
        const statsRequest = request('/admin/stats').then(stats => {
            if (!current()) return stats;
            state.pendingReports = Math.max(0, Number(stats.pendingReports) || 0);
            root.querySelectorAll?.('.report-count').forEach(badge => {
                badge.textContent = state.pendingReports;
                badge.hidden = state.pendingReports === 0;
                badge.setAttribute('aria-label', `${state.pendingReports} reportes pendientes`);
            });
            return stats;
        });
        if (view !== 'admin') statsRequest.catch(() => {});
        try {
            let markup = '';
            if (view === 'admin') {
                const [stats, events, reports] = await Promise.all([statsRequest, request('/admin/events'), request('/admin/reports?state=PENDIENTE')]);
                if (!current()) return;
                const recentEvents = [...events].sort((a, b) => (apiDate(b.startsAt)?.getTime() || 0) - (apiDate(a.startsAt)?.getTime() || 0));
                markup = `<span class="eyebrow">ADMINISTRACIÓN</span><h1>Panel de control</h1><div class="admin-stats">${[['Usuarios', stats.users], ['Eventos', stats.events], ['Eventos activos', stats.activeEvents], ['Fotos', stats.photos], ['Reportes pendientes', stats.pendingReports]].map(([label, count]) => `<div class="admin-card"><span class="eyebrow">${label}</span><strong>${Number(count) || 0}</strong></div>`).join('')}</div><div class="admin-dashboard"><section class="admin-card"><div class="admin-heading"><h2>Eventos recientes</h2><button class="text-button" data-nav="admin-events">Ver todos</button></div>${adminEvents(recentEvents.slice(0, 5))}</section><section class="admin-card"><div class="admin-heading"><h2>Reportes pendientes</h2><button class="text-button" data-nav="admin-reports">Ver todos</button></div>${adminReports(reports.slice(0, 3))}</section></div>`;
            } else if (view === 'admin-event') {
                const events = await request('/admin/events');
                if (!current()) return;
                const event = events.find(item => Number(item.id) === state.eventId);
                markup = event ? `<button class="back-link" type="button" data-nav="admin-events" aria-label="Volver">← Volver</button><span class="eyebrow">EVENTO</span><h1>${escapeHtml(event.name)}</h1><section class="admin-card"><p>Tipo: ${escapeHtml(event.typeName || 'Sin tipo')}</p><p>Anfitrión: ${escapeHtml(event.hostName || 'Desconocido')}</p><p>Participantes: ${Number(event.participantCount) || 0}</p><p>Inicio: ${escapeHtml(dateTimeLabel(event.startsAt))}</p><p>Revelado: ${escapeHtml(dateTimeLabel(event.revealsAt))}</p><p>Fotos por persona: ${Number(event.maxPhotos) || 0}</p><span class="admin-badge">${event.revealed ? 'REVELADO' : event.inProgress ? 'EN CURSO' : 'PRÓXIMO'}</span></section>` : '<h1>Evento no encontrado</h1><button class="text-button" data-nav="admin-events">Ver todos los eventos</button>';
            } else if (view === 'admin-events') {
                const events = await request('/admin/events');
                if (!current()) return;
                markup = `<span class="eyebrow">GESTIÓN</span><h1>Eventos</h1><section class="admin-card">${adminEvents(events)}</section>`;
            } else if (view === 'admin-reports') {
                const reports = await request('/admin/reports');
                if (!current()) return;
                const pending = state.adminReportFilter === 'PENDIENTE';
                markup = `<span class="eyebrow">MODERACIÓN</span><h1>Reportes</h1><div class="admin-filters"><button class="button ${pending ? '' : 'button-secondary'} button-small" data-action="admin-report-filter" data-filter="PENDIENTE">Pendientes</button><button class="button ${!pending ? '' : 'button-secondary'} button-small" data-action="admin-report-filter" data-filter="RESUELTO">Resueltos e ignorados</button></div><section class="admin-card">${adminReports(reports.filter(report => pending ? report.status === 'PENDIENTE' : report.status !== 'PENDIENTE'))}</section>`;
            } else {
                const all = [];
                let page = 0, result;
                do {
                    result = await request(`/admin/users?search=${encodeURIComponent(state.adminSearch)}&page=${page++}&size=100`);
                    if (!current()) return;
                    if (!Array.isArray(result.items)) throw new Error('Respuesta de usuarios no válida.');
                    all.push(...result.items);
                } while (all.length < result.total && result.items.length);
                const filtered = all.filter(user => state.adminFilter === 'all' || (state.adminFilter === 'active' && !user.blocked) || (state.adminFilter === 'blocked' && user.blocked) || (state.adminFilter === 'admins' && user.role === 'ADMIN'));
                const pages = Math.max(1, Math.ceil(filtered.length / 10));
                state.adminPage = Math.min(state.adminPage, pages - 1);
                const rows = filtered.slice(state.adminPage * 10, state.adminPage * 10 + 10);
                markup = `<div class="admin-heading"><div><span class="eyebrow">GESTIÓN</span><h1>Usuarios</h1></div><button class="button button-secondary button-small" data-action="coming-soon">Exportar CSV · Próximamente</button></div><form class="admin-search" data-form="admin-search"><label for="admin-search">Buscar por nombre o email</label><input id="admin-search" name="search" value="${escapeHtml(state.adminSearch)}"><button class="button button-small">Buscar</button></form><div class="admin-filters">${[['all', 'Todos'], ['active', 'Activos'], ['blocked', 'Bloqueados'], ['admins', 'Administradores']].map(([key, label]) => `<button class="button ${state.adminFilter === key ? '' : 'button-secondary'} button-small" data-action="admin-filter" data-filter="${key}">${label}</button>`).join('')}</div><section class="admin-card">${rows.length ? rows.map(user => `<article class="admin-row"><div class="admin-user">${userAvatar(user.name, '', user.id)}<div><strong>${escapeHtml(user.name)}</strong><p>${escapeHtml(user.email)}</p><small>${escapeHtml(user.role)} · ${user.blocked ? 'BLOQUEADO' : 'ACTIVO'} · Alta ${escapeHtml(dateTimeLabel(user.createdAt))}</small></div></div>${Number(user.id) !== Number(state.user.id) ? `<div class="admin-actions">${adminButton(user.blocked ? 'Desbloquear' : 'Bloquear', user.blocked ? 'unblock' : 'block', user.id)}${adminButton('Eliminar', 'delete-user', user.id)}</div>` : ''}</article>`).join('') : '<p class="muted">No hay usuarios que coincidan.</p>'}<div class="admin-pagination"><span>${filtered.length} usuarios · Página ${state.adminPage + 1} de ${pages}</span><button class="button button-secondary button-small" data-action="admin-page" data-page="${state.adminPage - 1}" ${state.adminPage === 0 ? 'disabled' : ''}>Anterior</button><button class="button button-secondary button-small" data-action="admin-page" data-page="${state.adminPage + 1}" ${state.adminPage + 1 >= pages ? 'disabled' : ''}>Siguiente</button></div></section>`;
            }
            setView(`<section class="admin-page">${markup}</section>`);
        } catch (error) {
            if (!current()) return;
            setView(`<div class="events-empty"><h2>No pudimos cargar administración</h2><p>${escapeHtml(error.message)}</p><button class="button" data-action="admin-retry">Intentar de nuevo</button></div>`);
        }
    }

    async function loadDashboard() {
        const current = currentLoad('dashboard');
        showLoading('Cargando tus recuerdos…');
        const [eventsResult, statsResult, typesResult] = await Promise.allSettled([
            request('/events?state=all'), request('/me/stats'), request('/event-types')
        ]);
        if (!current() || state.view !== 'home') return;
        if (eventsResult.status === 'rejected') {
            setView(`<div class="empty-state"><div class="empty-state-inner"><h2>No pudimos cargar tus eventos</h2><p>${escapeHtml(eventsResult.reason.message)}</p><button class="button" data-action="retry-home">Intentar de nuevo</button></div></div>`);
            return;
        }
        state.events = Array.isArray(eventsResult.value) ? eventsResult.value : [];
        state.winningPhotos = [];
        if (statsResult.status === 'fulfilled') state.stats = statsResult.value;
        if (typesResult.status === 'fulfilled') state.eventTypes = typesResult.value || [];
        renderDashboard();
        updateEventCovers(current);
    }

    function renderDashboard() {
        const active = state.events.filter(eventIsInProgress);
        const upcoming = state.events.filter(event => !eventIsInProgress(event) && !eventIsRevealed(event));
        const revealed = state.events.filter(event => eventIsRevealed(event));
        const name = String(state.user?.name || '').split(' ')[0] || 'AMIGA';
        const empty = state.events.length === 0;
        setView(`<section class="home-welcome"><span class="eyebrow">BUENAS NOCHES, ${escapeHtml(name.toLocaleUpperCase('es-ES'))}</span><h1>Mis eventos<span>.</span></h1></section>
            <section class="home-actions" aria-label="Acciones de eventos">
                <button class="home-action home-action-create" type="button" data-action="open-create"><span class="home-action-icon">${iconSvg('create')}</span><span><strong>Crear evento</strong><small>Empieza un carrete</small></span></button>
                <button class="home-action home-action-join" type="button" data-action="open-join"><span class="home-action-icon">${iconSvg('join')}</span><span><strong>Unirme</strong><small>Con código o QR</small></span></button>
            </section>
            ${empty ? `<section class="home-empty-state"><div class="empty-polaroids" aria-hidden="true"><span>+</span><span>+</span></div><h2>Tu carrete está vacío</h2><p>Crea tu primer evento o únete al de un amigo con su código.</p><button class="button button-block" type="button" data-action="open-create">Crear mi primer evento</button><button class="text-button" type="button" data-action="open-join">Tengo un código</button></section>
                <section class="how-it-works"><span class="eyebrow">CÓMO FUNCIONA</span><ol><li><b>1</b><span><strong>Crea un evento</strong><small>Viaje, fiesta, boda… tú eliges.</small></span></li><li><b>2</b><span><strong>Comparte el código</strong><small>Tus amigos se unen al carrete.</small></span></li><li><b>3</b><span><strong>Espera el revelado</strong><small>Las fotos aparecen todas a la vez.</small></span></li></ol></section>` : `<section class="home-events">
                ${active.length ? `<div class="home-section-heading"><span class="eyebrow">ACTIVOS · ${active.length}</span><button class="text-button" type="button" data-nav="events" data-filter="active">Ver todos ${iconSvg('arrow')}</button></div><div class="events-list">${active.slice(0, 3).map(eventCard).join('')}</div>` : ''}
                ${upcoming.length ? `<div class="home-section-heading upcoming-heading"><span class="eyebrow">PRÓXIMAMENTE · ${upcoming.length}</span><button class="text-button" type="button" data-nav="events">Ver todos ${iconSvg('arrow')}</button></div><div class="events-list upcoming-list">${upcoming.slice(0, 3).map(eventCard).join('')}</div>` : ''}
                ${revealed.length ? `<div class="home-section-heading revealed-heading"><span class="eyebrow">REVELADOS · ${revealed.length}</span><button class="text-button" type="button" data-nav="events" data-filter="revealed">Ver todos ${iconSvg('arrow')}</button></div><div class="events-list revealed-list">${revealed.slice(0, 3).map(eventCard).join('')}</div>` : ''}
            </section>`}`);
    }

    function emptyEvents() {
        return `<div class="events-empty"><div class="empty-polaroids" aria-hidden="true"><span>+</span><span>+</span></div><h2>Tu carrete está vacío</h2><p>Crea tu primer evento o únete al de un amigo con su código.</p><button class="button" data-action="open-create">Crear mi primer evento</button><button class="text-button" data-action="open-join">Tengo un código</button></div>`;
    }

    function emptyFilteredEvents(filter) {
        const message = filter === 'active' ? 'No tienes eventos en curso' : 'Aún no tienes eventos revelados';
        return `<div class="events-empty"><div class="empty-polaroids" aria-hidden="true"><span>+</span><span>+</span></div><h2>${message}</h2><p>Prueba otro filtro para ver el resto de tus eventos.</p><button class="button button-secondary" type="button" data-event-filter="all">Ver todos mis eventos</button></div>`;
    }

    async function loadEventsPage() {
        const current = currentLoad('events');
        showLoading('Buscando tus eventos…');
        try {
            const [allEvents, selectedEvents] = await Promise.all([
                request('/events?state=all'),
                state.eventFilter === 'all' ? Promise.resolve(null) : request(`/events?state=${encodeURIComponent(state.eventFilter)}`)
            ]);
            if (!current() || state.view !== 'events') return;
            state.events = Array.isArray(allEvents) ? allEvents : [];
            state.winningPhotos = [];
            state.eventResults = state.eventFilter === 'all'
                ? state.events
                : Array.isArray(selectedEvents) ? selectedEvents : [];
            if (!state.eventTypes.length) {
                const types = await request('/event-types');
                if (!current()) return;
                state.eventTypes = types;
            }
            if (!current() || state.view !== 'events') return;
            renderEventsPage();
            updateEventCovers(current);
        } catch (error) {
            if (!current() || state.view !== 'events') return;
            setView(`<div class="empty-state"><div class="empty-state-inner"><h2>No pudimos cargar tus eventos</h2><p>${escapeHtml(error.message)}</p><button class="button" data-action="retry-events">Volver a intentar</button></div></div>`);
        }
    }

    function renderEventsPage() {
        const filters = [
            ['all', 'Todos'], ['active', 'En curso'], ['revealed', 'Revelados']
        ].map(([value, label]) => `<button class="button button-small ${state.eventFilter === value ? '' : 'button-secondary'}" data-event-filter="${value}">${label}</button>`).join('');
        const filtered = state.eventResults;
        const emptyContent = state.events.length === 0 ? emptyEvents() : emptyFilteredEvents(state.eventFilter);
        setView(`<div class="events-page-heading"><button class="icon-button" type="button" data-nav="home" aria-label="Volver">${iconSvg('chevron')}</button><h1>Mis eventos</h1><button class="icon-button create-event-icon" type="button" data-action="open-create" aria-label="Crear evento">${iconSvg('create')}</button></div>
            <div class="event-filter-tabs">${filters}</div>
            ${filtered.length ? `<div class="events-list">${filtered.map(eventCard).join('')}</div>` : emptyContent}`);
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
        const current = currentLoad('detail');
        showLoading('Abriendo tu evento…');
        try {
            if (!state.eventTypes.length) {
                const types = await request('/event-types');
                if (!current()) return;
                state.eventTypes = types;
            }
            const event = await request(`/events/${eventId}`);
            if (!current()) return;
            const revealedByClock = eventIsRevealed(event);
            if (revealedByClock) stopCamera();
            const results = await Promise.allSettled([
                request(`/events/${eventId}/challenges`),
                request(`/events/${eventId}/participants`),
                revealedByClock ? request(`/events/${eventId}/photos`) : request(`/events/${eventId}/shots`),
                revealedByClock ? request(`/events/${eventId}/results`) : Promise.resolve(null)
            ]);
            if (!current() || !['event', 'camera', 'invite'].includes(state.view) || String(state.eventId) !== String(eventId)) return;
            const participants = results[1].status === 'fulfilled' ? results[1].value : [];
            const newJoins = state.view === 'event' && results[1].status === 'fulfilled'
                ? participantActivityTracker.observe(eventId, state.user.id, participants) : [];
            state.detail = {
                event,
                challenges: results[0].status === 'fulfilled' ? results[0].value : [],
                participants,
                newJoins,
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
            if (!current() || !['event', 'camera', 'invite'].includes(state.view) || String(state.eventId) !== String(eventId)) return;
            if ([400, 403, 404].includes(error.status)) {
                state.detail = null;
                navigate('home', null, 'replace');
                return;
            }
            setView(`<div class="empty-state"><div class="empty-state-inner"><h2>No encontramos este evento</h2><p>${escapeHtml(error.message)}</p><button class="button" data-nav="events">Volver a mis eventos</button></div></div>`);
        }
    }

    function renderEventDetail() {
        const detail = state.detail;
        if (!detail) return;
        if (state.view === 'camera') {
            renderCameraLanding();
            return;
        }
        if (state.view === 'invite') {
            renderInvitationPage();
            return;
        }
        const event = detail.event;
        const host = Number(event.hostId) === Number(state.user.id);
        const revealed = detail.revealed;
        const challenges = Array.isArray(detail.challenges) ? detail.challenges : [];
        const participants = Array.isArray(detail.participants) ? detail.participants : [];
        const completed = new Set(detail.results?.completedChallengeIds || []);
        const activeParticipants = participants.filter(participant => participant.status === 'ACTIVO');
        const recentActivity = activeParticipants.slice().sort((left, right) =>
            (apiDate(right.joinedAt)?.getTime() || 0) - (apiDate(left.joinedAt)?.getTime() || 0))
            .slice(0, 5).map(participant => `<li class="activity-row">${userAvatar(participant.name, 'activity-avatar', participant.userId ?? null)}<span><strong>${escapeHtml(participant.name || 'Participante')}</strong> se ha unido al evento <small>· ${escapeHtml(relativeTime(participant.joinedAt))}</small></span></li>`).join('');
        const newJoinNotice = detail.newJoins?.length ? `<div class="join-notice" role="status"><strong>Desde tu última visita</strong><span>${detail.newJoins.map(participant => `${escapeHtml(participant.name || 'Una persona')} se ha unido al evento · ${escapeHtml(relativeTime(participant.joinedAt))}`).join('<br>')}</span></div>` : '';
        const challengeRows = challenges.length ? challenges.map(challenge => {
            const done = completed.has(challenge.id);
            return `<li class="challenge-row ${done ? 'done' : ''}"><span class="challenge-check" aria-hidden="true">${done ? iconSvg('check') : ''}</span><span style="flex:1">${escapeHtml(challenge.description)}</span>${host && !revealed ? `<button class="text-button small" data-action="edit-challenge" data-challenge-id="${Number(challenge.id)}" aria-label="Editar reto">Editar</button><button class="icon-button challenge-remove" data-action="delete-challenge" data-challenge-id="${Number(challenge.id)}" aria-label="Eliminar reto">${iconSvg('close')}</button>` : ''}</li>`;
        }).join('') : '<li class="muted small">Todavía no hay retos en este evento.</li>';
        const participantRows = activeParticipants.length ? activeParticipants.map(participant => renderParticipantRow(participant, event, host)).join('') : '<p class="muted small">Aún no hay participantes.</p>';
        const actionMarkup = revealed
            ? '<button class="button" data-action="view-reel">Ver el carrete revelado ↓</button>'
            : eventHasStarted(event)
                ? `<button class="button" data-action="open-camera">${iconSvg('camera')} Abrir cámara</button>`
                : '<button class="button" disabled>La cámara se activa al comenzar</button>';
        const management = host ? `<div class="inline-actions">${!revealed ? '<button class="button button-secondary" data-action="edit-event">Editar evento</button><button class="button button-secondary" data-action="add-challenge">＋ Añadir reto</button>' : ''}<button class="button button-quiet" data-action="invite">Invitar personas</button><button class="button button-danger" data-action="delete-event">Eliminar evento</button></div>` : '';
        const shotsOrPhotos = revealed ? renderRevealedPhotos(detail) : renderShotPreview(detail);
        setView(`<button class="back-link" data-nav="events">← Volver a mis eventos</button>
            <section class="event-detail-banner ${eventTypeClass(event)}">
                ${bannerArt(eventTypeName(event))}
                <div class="event-detail-top"><div><span class="event-type-chip">${escapeHtml(eventTypeName(event))}</span><h1>${escapeHtml(event.name)}</h1><p>Empieza ${escapeHtml(dateTimeLabel(event.startsAt))} · ${Number(event.maxPhotos)} disparos por persona</p></div>${statusChip(event)}</div>
                <div class="countdown"><span class="countdown-label">${revealed ? 'ESTE CARRETE YA SE REVELÓ' : eventHasStarted(event) ? 'TIEMPO PARA EL REVELADO' : 'TIEMPO PARA QUE EMPIECE'}</span><div id="countdown-value" class="countdown-value">${escapeHtml(durationUntil(revealed ? event.revealsAt : eventHasStarted(event) ? event.revealsAt : event.startsAt))}</div></div>
                <div class="inline-actions" style="margin-top:22px">${actionMarkup}${management}</div>
            </section>
            ${newJoinNotice}
            <div class="detail-columns">
                <section class="panel-card"><div class="section-header"><div><h2>Retos del evento</h2><p>${revealed ? 'Los retos completados en este carrete.' : '¿Quién se atreve a cumplirlos?'}</p></div></div><ul class="challenge-list">${challengeRows}</ul></section>
                <section class="panel-card"><div class="section-header"><div><h2>Participantes</h2><p>${activeParticipants.length} personas en el carrete</p></div><span class="participant-count">${activeParticipants.length} ACTIVOS</span></div><div class="participant-list">${participantRows}</div><div class="activity-heading"><h3>Actividad reciente</h3><span>ÚLTIMAS INCORPORACIONES</span></div><ul class="activity-list">${recentActivity || '<li class="muted small">Todavía no hay actividad.</li>'}</ul></section>
            </div>
            ${shotsOrPhotos}
            ${!revealed ? `<section class="reveal-banner section">${iconSvg('clock')} <strong>Las fotos permanecen ocultas.</strong> Ni quien las hizo puede verlas antes de la hora de revelado.</section>` : ''}`);
    }

    function renderParticipantRow(participant, event, canExpel) {
        const name = participant.name || 'Participante';
        const participantId = Number(participant.userId);
        const isHost = participantId === Number(event.hostId);
        const role = isHost ? '<span class="host-badge">ANFITRIONA/ANFITRIÓN</span>' : '';
        const expel = canExpel && !isHost
            ? `<button class="button button-danger button-small" type="button" data-action="confirm-expel" data-user-id="${participantId}">Expulsar</button>` : '';
        return `<div class="participant-row">${userAvatar(name, 'participant-avatar', participant.userId ?? null)}<div class="setting-copy"><strong>${escapeHtml(name)}</strong><span>${Number(participant.shotsTaken || 0)}/${Number(event.maxPhotos)} fotos</span></div>${role}${expel}</div>`;
    }

    function renderShotPreview(detail) {
        const summary = detail.photoData;
        const participants = summary?.participants || [];
        const mine = participants.find(participant => Number(participant.userId) === Number(state.user.id));
        const numbers = mine?.shotNumbers || [];
        const otherShots = participants.reduce((sum, participant) => sum + Number(participant.shotsTaken || 0), 0);
        const tiles = numbers.length ? numbers.map(number => `<div class="shot-tile"><span>${String(number).padStart(2, '0')}</span></div>`).join('') : '<p class="muted small">Tus disparos aparecerán aquí.</p>';
        return `<section class="section panel-card"><div class="section-header"><div><h2>Tus disparos</h2><p>${Number(mine?.shotsTaken || 0)} de ${Number(detail.event.maxPhotos)} usados · ${otherShots} en total</p></div><span class="status-chip">${iconSvg('clock')} Ocultos</span></div><div class="shot-grid">${tiles}</div><p class="shot-privacy">Ni tú puedes verlas hasta el revelado</p></section>`;
    }

    function renderRevealedPhotos(detail) {
        const results = detail.results;
        const photos = results?.photos || [];
        const winners = new Set(results?.winningPhotoIds || []);
        if (!photos.length) return `<section class="section empty-state"><div class="empty-state-inner"><span class="empty-illustration">${iconSvg('bolt')}</span><h3>El carrete se reveló</h3><p>Todavía no hay fotos para mostrar.</p></div></section>`;
        const polaroids = photos.map(result => {
            const photo = result.photo;
            const own = Number(photo.userId) === Number(state.user.id);
            const imgUrl = `${API}/photos/${Number(photo.id)}/content`;
            const photoDate = apiDate(photo.takenAt);
            const stamp = photoDate ? new Intl.DateTimeFormat('es-ES', { day: '2-digit', month: '2-digit' }).format(photoDate) : '';
            return `<article class="polaroid"><span class="polaroid-date-stamp">${escapeHtml(stamp)}</span><img class="polaroid-image" src="${imgUrl}" alt="Foto revelada número ${String(photo.shotNumber).padStart(2, '0')}" loading="lazy" data-photo-image>
                <div class="polaroid-caption"><span>DISPARO ${String(photo.shotNumber).padStart(2, '0')}</span><span class="photo-vote-count">${Number(result.votes)} ${iconSvg('winners')}</span></div><div class="polaroid-date">${escapeHtml(dateTimeLabel(photo.takenAt))}${winners.has(photo.id) ? ` · GANADORA${winners.size > 1 ? ' · EMPATE' : ''}` : ''}</div>
                <div class="polaroid-actions"><button class="button ${winners.has(photo.id) ? 'button-secondary' : ''} button-small" data-action="vote" data-photo-id="${Number(photo.id)}">${winners.has(photo.id) ? 'Ganadora' : 'Votar'}</button><button class="button button-secondary button-small" data-action="report-photo" data-photo-id="${Number(photo.id)}">Reportar</button>${own || Number(detail.event.hostId) === Number(state.user.id) ? `<button class="button button-quiet button-small" data-action="delete-photo" data-photo-id="${Number(photo.id)}" aria-label="Eliminar foto">${iconSvg('close')}</button>` : ''}</div>
            </article>`;
        }).join('');
        return `<section class="section" id="revealed-reel"><div class="section-header"><div><span class="eyebrow">YA PUEDES VERLAS</span><h2>El carrete revelado</h2><p>Una foto por persona para elegir la favorita.</p></div></div><div class="photo-grid">${polaroids}</div></section>`;
    }

    function updateCountdown() {
        const detail = state.detail;
        const target = root.querySelector('#countdown-value');
        if (!detail || !target) return;
        const event = detail.event;
        const isStarted = eventHasStarted(event);
        const countdownTarget = detail.revealed || eventIsRevealed(event) || isStarted ? event.revealsAt : event.startsAt;
        target.textContent = durationUntil(countdownTarget);
        const boundary = apiDate(countdownTarget);
        const now = Date.now();
        if (!eventIsRevealed(event) && boundary && boundary.getTime() <= now && now - state.lastEventStateRefresh >= 15000) {
            state.lastEventStateRefresh = now;
            loadEventDetail(event.id);
        }
    }

    async function loadCameraLanding(autoOpen = true) {
        const current = currentLoad('camera');
        stopCamera();
        state.view = 'camera';
        state.eventId = null;
        state.detail = null;
        state.cameraReceipt = null;
        state.cameraShots = null;
        state.cameraChallengeId = '';
        renderShell();
        showLoading('Buscando un evento en curso…');
        try {
            const active = await request('/events?state=active');
            if (!current()) return;
            state.cameraEvents = Array.isArray(active) ? active : [];
            if (!active.length) {
                renderCameraEmpty();
                return;
            }
            if (active.length > 1) {
                renderCameraEventChoices(active);
                return;
            }
            state.eventId = Number(active[0].id);
            await loadEventDetail(state.eventId);
            if (autoOpen && current() && state.view === 'camera' && state.detail && !state.detail.revealed) await openCamera();
        } catch (error) {
            if (!current()) return;
            setView(`<div class="camera-empty-state"><h1>No pudimos buscar tus eventos</h1><p>${escapeHtml(error.message)}</p><button class="button" type="button" data-action="retry-camera">Intentar de nuevo</button></div>`);
        }
    }

    function renderCameraEmpty() {
        setView(`<section class="camera-empty-state"><span class="empty-polaroids" aria-hidden="true"><span>+</span><span>+</span></span><span class="eyebrow">CÁMARA</span><h1>No tienes eventos en curso</h1><p>Únete a un carrete o crea un evento para empezar a capturar momentos.</p><div class="camera-empty-actions"><button class="button" type="button" data-action="open-create">Crear evento</button><button class="button button-secondary" type="button" data-action="open-join">Unirme a un evento</button></div></section>`);
    }

    function renderCameraEventChoices(events) {
        setView(`<section class="camera-event-picker"><span class="eyebrow">CÁMARA</span><h1>Elige tu evento</h1><p>Tienes varios carretes en curso. Selecciona dónde quieres hacer fotos.</p><div class="camera-event-options">${events.map(event => `<button class="camera-event-option" type="button" data-action="select-camera-event" data-camera-event-id="${Number(event.id)}"><span class="camera-event-option-copy"><small>${escapeHtml(eventTypeName(event))}</small><strong>${escapeHtml(event.name)}</strong><span>${escapeHtml(durationUntil(event.revealsAt))} para el revelado</span></span>${iconSvg('chevron')}</button>`).join('')}</div></section>`);
    }

    function renderCameraLanding() {
        const detail = state.detail;
        if (!detail) return renderCameraEmpty();
        const event = detail.event;
        const participants = detail.photoData?.participants || [];
        const mine = participants.find(participant => Number(participant.userId) === Number(state.user.id));
        const shotNumbers = mine?.shotNumbers || [];
        const maxPhotos = Number(event.maxPhotos);
        const taken = Number(mine?.shotsTaken || 0);
        const revealed = detail.revealed || eventIsRevealed(event);
        const host = Number(event.hostId) === Number(state.user.id);
        const challenges = Array.isArray(detail.challenges) ? detail.challenges : [];
        const tiles = Array.from({ length: Math.min(maxPhotos, 24) }, (_item, index) => {
            const number = shotNumbers[index];
            return `<div class="camera-shot-polaroid ${number ? 'taken' : 'empty'}"><span>${number ? String(number).padStart(2, '0') : ''}</span>${number ? `<small>${iconSvg('bolt')}</small>` : ''}</div>`;
        }).join('');
        const progress = maxPhotos > 0 ? Math.min(100, taken / maxPhotos * 100) : 0;
        const selectedChallenge = state.cameraChallengeId;
        setView(`<div class="camera-landing-heading"><div><span class="eyebrow">${escapeHtml(event.name)}</span><h1>${revealed ? 'Carrete terminado' : 'Tu cámara'}</h1></div>${host ? `<button class="button button-secondary button-small" type="button" data-action="invite">${iconSvg('arrow')} Invitar</button>` : ''}</div>
            <section class="camera-countdown-card ${revealed ? 'is-revealed' : ''}"><span class="eyebrow">${revealed ? 'EL CARRETE SE HA REVELADO' : 'EL CARRETE SE REVELA EN'}</span><strong id="countdown-value">${escapeHtml(durationUntil(event.revealsAt))}</strong></section>
            <section class="camera-progress-card"><div><span>${iconSvg('camera')} TE QUEDAN</span><strong>${Math.max(0, maxPhotos - taken)} <small>/ ${maxPhotos}</small></strong></div><div class="camera-progress-track"><span style="--progress:${progress}%"></span></div></section>
            ${revealed ? `<div class="camera-finished-state"><span class="camera-lock">${iconSvg('check')}</span><h2>Carrete terminado</h2><p>Ahora toca disfrutar. Las fotos ya se revelaron.</p><button class="button" type="button" data-nav="event">Ver el carrete</button></div>` : `<section class="camera-shoot-panel">
                <p class="eyebrow">¿QUÉ RETO VAS A CUMPLIR?</p><div class="challenge-pills"><button class="challenge-pill ${selectedChallenge ? '' : 'selected'}" type="button" data-action="select-camera-challenge" data-challenge-id="">Ninguno</button>${challenges.map(challenge => `<button class="challenge-pill ${String(challenge.id) === selectedChallenge ? 'selected' : ''}" type="button" data-action="select-camera-challenge" data-challenge-id="${Number(challenge.id)}">${escapeHtml(challenge.description)}</button>`).join('')}</div>
                ${state.cameraReceipt ? `<div class="capture-confirmation" role="status">Foto guardada · te quedan ${Number(state.cameraReceipt.remainingPhotos)}</div>` : ''}
                <button class="shutter-button" type="button" data-action="open-camera" aria-label="Hacer foto" ${taken >= maxPhotos ? 'disabled' : ''}></button><p class="shot-privacy">${taken >= maxPhotos ? 'Ya has usado todas tus fotos.' : 'No podrás verla hasta el revelado'}</p>
            </section>`}
            <section class="camera-shots-section"><div class="section-header"><div><span class="eyebrow">TUS DISPAROS</span><p>${taken} de ${maxPhotos} fotos</p></div><span class="eyebrow">${Math.max(0, maxPhotos - taken)} FOTOS</span></div><div class="camera-shot-grid">${tiles}</div><p class="shot-privacy">Ni tú puedes verlas hasta el revelado</p></section>`);
        clearInterval(state.countdownTimer);
        state.countdownTimer = window.setInterval(updateCountdown, 1000);
    }

    async function openCamera(addHistory = true) {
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
        if (addHistory && window.history.state?.flashback?.view !== 'camera-viewer') {
            navigationVersion++;
            const url = new URL(window.location.href);
            url.searchParams.delete('view');
            url.searchParams.set('event', eventId);
            const depth = (window.history.state?.flashback?.depth || 0) + 1;
            window.history.pushState({ flashback: { view: 'camera-viewer', eventId, depth } }, '', `${url.pathname}${url.search}${url.hash}`);
        }
        const current = currentLoad('openCamera');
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
        if (!current() || state.view !== 'camera' || String(state.eventId) !== String(eventId)) {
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
        const challengeOptions = (state.cameraChallenges || []).map(challenge => `<option value="${Number(challenge.id)}" ${String(challenge.id) === state.cameraChallengeId ? 'selected' : ''}>${escapeHtml(challenge.description)}</option>`).join('');
        const tiles = shotState.numbers.length ? shotState.numbers.map(number => `<div class="shot-tile"><span>${String(number).padStart(2, '0')}</span></div>`).join('') : '<p class="muted small">Aún no hay disparos.</p>';
        setView(`<button class="back-link" data-action="back-to-camera">← Volver al carrete</button>
            ${pageHeading('CÁMARA COMPARTIDA', event.name, 'Cada disparo cuenta. El carrete se mantiene oculto hasta el revelado.')}
            <div class="camera-layout">
                <section class="camera-card"><div class="camera-card-head"><strong>Visor en directo</strong><span class="camera-live">${state.cameraStream ? 'EN VIVO' : 'LISTA'}</span></div>
                    <div class="camera-viewport">${state.cameraStream ? '<video id="camera-video" autoplay playsinline muted aria-label="Visor en directo de la cámara"></video>' : `<div class="camera-placeholder"><span class="camera-symbol" aria-hidden="true">${iconSvg('camera')}</span><h2>${state.cameraReceipt ? 'Disparo guardado' : 'La cámara está pausada'}</h2><p>${state.cameraReceipt ? 'Tu foto ya forma parte del carrete secreto.' : 'Activa la cámara para hacer tu siguiente foto.'}</p></div>`}</div>
                    ${state.cameraReceipt ? `<div class="capture-confirmation" role="status">Foto guardada · te quedan ${Number(state.cameraReceipt.remainingPhotos)}</div>` : ''}
                    <div class="camera-controls">${state.cameraStream ? `<button class="shutter-button" type="button" data-action="capture" aria-label="Hacer foto" ${remaining <= 0 ? 'disabled' : ''}></button>` : state.cameraReceipt && remaining <= 0 ? '<span class="muted small">Ya usaste todos tus disparos.</span>' : `<button class="button button-secondary" data-action="resume-camera">${state.cameraReceipt ? 'Continuar con la cámara' : 'Iniciar cámara'}</button>`}</div>
                    ${challengeOptions ? `<div class="field" style="padding:0 18px 18px"><label for="camera-challenge">Asociar a un reto (opcional)</label><select id="camera-challenge"><option value="">Sin reto</option>${challengeOptions}</select></div>` : ''}
                </section>
                <aside class="camera-side"><section class="panel-card"><div class="shot-counter"><div><span class="eyebrow">TU CARRETE</span><strong>${shotState.count}<span class="muted"> / ${Number(event.maxPhotos)}</span></strong></div><span>${remaining} restantes</span></div><div class="shot-grid">${tiles}</div><p class="shot-privacy">Ni tú puedes verlas hasta el revelado</p></section><div class="reveal-banner">${iconSvg('clock')} <strong>Sin vista previa.</strong><br>Después de disparar solo verás la confirmación y tus disparos seguirán ocultos.</div></aside>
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
        setView(`<button class="back-link" data-action="back-to-camera">← Volver al carrete</button>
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
                if (state.detail) state.detail.photoData = state.cameraShots || state.detail.photoData;
                state.cameraChallengeId = '';
                renderCameraLanding();
            } catch (error) {
                state.cameraReceipt = null;
                showToast(error.message, 'error');
                renderCameraScreen();
            }
        }, 'image/jpeg', 0.88);
    }

    async function loadProfile() {
        const current = currentLoad('profile');
        showLoading('Abriendo tu perfil…');
        const winners = fetchWinningPhotos();
        winners.catch(() => {});
        const [profile, stats, preferences] = await Promise.allSettled([
            request('/me'), request('/me/stats'), request('/me/preferences')
        ]);
        if (!current()) return;
        if (profile.status === 'rejected') {
            setView(`<div class="empty-state"><div class="empty-state-inner"><h2>No pudimos cargar tu perfil</h2><p>${escapeHtml(profile.reason.message)}</p><button class="button" data-action="retry-profile">Intentar de nuevo</button></div></div>`);
            return;
        }
        state.profile = profile.value;
        state.stats = stats.status === 'fulfilled' ? stats.value : {};
        state.preferences = preferences.status === 'fulfilled' ? preferences.value : { showNameOnPhotos: true };
        state.winningPhotos = null;
        if (state.view === 'profile-edit') renderProfileEdit();
        else if (state.view === 'account-privacy') renderAccountPrivacy();
        else if (state.view === 'change-password') renderPasswordScreen();
        else renderProfile();
        winners.then(photos => {
            if (!current()) return;
            state.winningPhotos = photos;
            if (state.view === 'profile') renderProfile();
        }).catch(() => {
            if (!current()) return;
            state.winningPhotos = null;
            if (state.view === 'profile') renderProfile();
        });
    }

    function renderProfile() {
        const user = state.profile || state.user;
        const stats = state.stats || {};
        const eventCount = Number(stats.participatingEvents || 0);
        const photoCount = Number(stats.photosTaken || 0);
        const winnerCount = Array.isArray(state.winningPhotos) ? state.winningPhotos.filter(photo => photo.mine === true).length.toString().padStart(2, '0') : '—';
        const empty = eventCount === 0 && photoCount === 0;
        setView(`<section class="profile-page"><div class="profile-head"><div class="profile-polaroid" aria-hidden="true">${userAvatar(user?.name)}<small>FLASHBACK</small></div><div class="profile-name"><span class="eyebrow">TU HISTORIA EN FLASHBACK</span><h1>${escapeHtml(user?.name || '')}</h1><p>${escapeHtml(user?.email || '')}</p></div><button class="text-button" type="button" data-nav="profile-edit">Editar</button></div>
            <section class="profile-stats" aria-label="Estadísticas"><div><strong>${eventCount.toString().padStart(2, '0')}</strong><span>EVENTOS</span></div><div><strong>${photoCount}</strong><span>FOTOS</span></div><div><strong>${winnerCount}</strong><span>GANADORAS</span></div></section>
            ${empty ? `<section class="profile-first-reel"><span>${iconSvg('bolt')}</span><div><strong>Empieza tu primer carrete</strong><p>Crea un evento y comparte el código con tus amigos.</p></div><button class="button button-secondary button-small" type="button" data-action="open-create">Crear evento</button></section>` : ''}
            <section class="profile-menu-section"><span class="eyebrow">MI CÁMARA</span><div class="profile-menu-card"><button class="profile-menu-row" type="button" data-nav="events"><span class="profile-menu-icon">${iconSvg('events')}</span><span><strong>Mis eventos</strong><small>Activos y revelados</small></span>${iconSvg('chevron')}</button><button class="profile-menu-row" type="button" data-nav="winners"><span class="profile-menu-icon">${iconSvg('winners')}</span><span><strong>Fotos ganadoras</strong><small>Tus recuerdos favoritos</small></span>${iconSvg('chevron')}</button></div></section>
            <section class="profile-menu-section"><span class="eyebrow">PREFERENCIAS</span><div class="profile-menu-card"><div class="profile-menu-row preference-row"><span class="profile-menu-icon">${iconSvg('clock')}</span><span><strong>Avisos de revelado</strong><small>Próximamente</small></span><span class="coming-soon">PRÓXIMAMENTE</span></div><button class="profile-menu-row" type="button" data-nav="account-privacy"><span class="profile-menu-icon">${iconSvg('profile')}</span><span><strong>Cuenta y privacidad</strong><small>Datos, contraseña y permisos</small></span>${iconSvg('chevron')}</button></div></section>
            <button class="button button-danger button-block profile-logout" type="button" data-action="logout">Cerrar sesión</button>
            </section>`);
    }

    function renderProfileEdit() {
        const user = state.profile || state.user;
        setView(`<div class="form-page-heading"><button class="icon-button" type="button" data-nav="profile" aria-label="Volver">${iconSvg('chevron')}</button><span>Editar perfil</span><span></span></div><section class="account-page">
            <div class="profile-polaroid profile-polaroid-large" aria-hidden="true">${userAvatar(user?.name)}<small>FLASHBACK</small></div><label class="button button-secondary button-small avatar-upload" for="avatar-file">${iconSvg('camera')} Cambiar foto</label><input id="avatar-file" class="avatar-file" type="file" accept="image/jpeg,image/png" aria-describedby="avatar-hint"><span id="avatar-hint" class="field-hint">JPG o PNG, máximo 2 MiB.</span>
            <form class="form-stack account-form" data-form="profile" novalidate><div class="field"><label for="profile-name">Nombre</label><input id="profile-name" name="name" value="${escapeHtml(user?.name || '')}" maxlength="80" required></div><div class="field"><label for="profile-email">Email</label><input id="profile-email" value="${escapeHtml(user?.email || '')}" readonly></div><div class="field"><label for="profile-bio">Bio (opcional)</label><textarea id="profile-bio" name="bio" maxlength="500" placeholder="Unas palabras sobre ti">${escapeHtml(user?.bio || '')}</textarea></div><div class="form-error" data-form-error role="alert"></div><button class="button button-block" type="submit">Guardar cambios</button></form>
            </section>`);
    }

    function renderAccountPrivacy() {
        const isShown = Boolean(state.preferences?.showNameOnPhotos);
        setView(`<div class="form-page-heading"><button class="icon-button" type="button" data-nav="profile" aria-label="Volver">${iconSvg('chevron')}</button><span>Cuenta y privacidad</span><span></span></div><section class="account-page">
            <span class="eyebrow">SEGURIDAD</span><div class="profile-menu-card"><button class="profile-menu-row" type="button" data-action="change-password"><span class="profile-menu-icon">${iconSvg('profile')}</span><span><strong>Cambiar contraseña</strong><small>Actualiza tu contraseña</small></span>${iconSvg('chevron')}</button><div class="profile-menu-row"><span class="profile-menu-icon">${iconSvg('events')}</span><span><strong>Email de la cuenta</strong><small>${escapeHtml(state.profile?.email || state.user?.email || '')}</small></span></div></div>
            <span class="eyebrow account-section-label">PRIVACIDAD</span><div class="profile-menu-card"><div class="profile-menu-row preference-row"><span class="profile-menu-icon">${iconSvg('profile')}</span><span><strong>Mostrar mi nombre en las fotos</strong><small>Al revelarse se ve quién hizo cada foto</small></span><label class="toggle"><input type="checkbox" data-action="toggle-name" aria-label="Mostrar mi nombre en las fotos" ${isShown ? 'checked' : ''}><span></span></label></div><div class="profile-menu-row preference-row"><span class="profile-menu-icon">${iconSvg('clock')}</span><span><strong>Avisos de revelado</strong><small>Notificar cuando el carrete esté listo</small></span><span class="coming-soon">PRÓXIMAMENTE</span></div></div>
            <span class="eyebrow account-section-label">TUS DATOS</span><div class="profile-menu-card"><button class="profile-menu-row" type="button" data-action="coming-soon"><span class="profile-menu-icon">${iconSvg('arrow')}</span><span><strong>Descargar mis fotos</strong><small>Todas tus fotos en un archivo ZIP</small></span><span class="coming-soon">PRÓXIMAMENTE</span></button><button class="profile-menu-row" type="button" data-action="coming-soon"><span class="profile-menu-icon">${iconSvg('events')}</span><span><strong>Términos y privacidad</strong><small>Cómo usamos tus datos</small></span>${iconSvg('chevron')}</button></div>
            <button class="button button-secondary button-block account-logout" type="button" data-action="logout">Cerrar sesión</button><button class="button button-danger button-block" type="button" data-action="delete-account">Eliminar cuenta</button></section>`);
    }

    function renderPasswordScreen() {
        setView(`<div class="form-page-heading"><button class="icon-button" type="button" data-nav="account-privacy" aria-label="Volver">${iconSvg('chevron')}</button><span>Cambiar contraseña</span><span></span></div><section class="account-page password-page"><span class="eyebrow">SEGURIDAD</span><h1>Nueva contraseña.</h1><p>Por seguridad, primero confirma tu contraseña actual.</p><form class="form-stack account-form" data-form="password" novalidate>
            <div class="field"><label for="current-password">Contraseña actual</label><input id="current-password" name="currentPassword" type="password" autocomplete="current-password" required></div><div class="field"><label for="new-password">Nueva contraseña</label><input id="new-password" name="newPassword" type="password" minlength="8" pattern="(?=.*[A-Z])(?=.*[0-9]).{8,}" title="Usa al menos 8 caracteres, una mayúscula y un número." autocomplete="new-password" required><span class="field-hint">Mínimo 8 caracteres, una mayúscula y un número.</span></div><div class="field"><label for="repeat-password">Repite la nueva contraseña</label><input id="repeat-password" name="repeatPassword" type="password" autocomplete="new-password" required></div><div class="form-error" data-form-error role="alert"></div><button class="button button-block" type="submit">Guardar contraseña</button><button class="text-button" type="button" data-action="coming-soon">¿Has olvidado tu contraseña? Próximamente</button></form></section>`);
    }

    async function loadWinners() {
        const current = currentLoad('winners');
        showLoading('Buscando tus fotos ganadoras…');
        try {
            const photos = await fetchWinningPhotos();
            if (!current()) return;
            state.winningPhotos = photos;
            state.winningPhotos = Array.isArray(state.winningPhotos) ? state.winningPhotos : [];
            renderWinners();
        } catch (error) {
            if (!current()) return;
            setView(`<div class="events-empty"><h2>No pudimos cargar tus fotos ganadoras</h2><p>${escapeHtml(error.message)}</p><button class="button" type="button" data-action="retry-winners">Intentar de nuevo</button></div>`);
        }
    }

    function renderWinners() {
        const photos = state.winningPhotos || [];
        const counts = new Map();
        photos.forEach(photo => counts.set(photo.eventId, (counts.get(photo.eventId) || 0) + 1));
        setView(`${pageHeading('TUS RECUERDOS FAVORITOS', `${photos.length} fotos ganadoras.`, 'Las fotos más votadas en cada evento.')}${photos.length ? `<div class="photo-grid winner-grid">${photos.map(photo => `<article class="polaroid winner-polaroid"><img class="polaroid-image" src="${API}/photos/${photo.photoId}/content" alt="Foto ganadora de ${escapeHtml(photo.eventName || 'evento')}" loading="lazy"><div class="polaroid-caption"><span>GANADORA${counts.get(photo.eventId) > 1 ? ' · EMPATE' : ''} · ${Math.max(0, Number(photo.votes) || 0)} votos</span>${iconSvg('winners')}</div><div class="polaroid-date">${escapeHtml(photo.authorName || 'Anónimo')} · ${escapeHtml(dateTimeLabel(photo.takenAt))}</div><a href="${escapeHtml(`${APP_BASE}?event=${photo.eventId}`)}" data-event-id="${photo.eventId}">${escapeHtml(photo.eventName || 'Ver evento')}</a></article>`).join('')}</div>` : `<div class="events-empty"><div class="empty-polaroids" aria-hidden="true"><span>+</span><span>+</span></div><h2>Aún no hay fotos ganadoras</h2><p>Participa en tus eventos y vota después del revelado.</p></div>`}`);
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
        state.formReturnView = state.view;
        state.editingEvent = event;
        state.eventDraft = {};
        if (!event) state.draftChallenges = suggestedChallenges(state.eventTypes[0]?.name || '');
        navigate('event-form');
    }

    function openJoinModal() {
        state.joinReturnView = state.view;
        navigate('join');
    }

    function suggestedChallenges(typeName) {
        const type = String(typeName).toLowerCase();
        if (type.includes('viaje')) return ['Foto con un local', 'El mejor paisaje', 'La comida más rara'];
        if (type.includes('cumple')) return ['El brindis', 'Foto con un desconocido', 'El mejor baile'];
        if (type.includes('boda')) return ['El mejor brindis', 'Un momento de película', 'La pista de baile'];
        return ['La foto más espontánea', 'Un detalle especial', 'El mejor momento'];
    }

    function renderEventForm() {
        const event = state.editingEvent;
        const editing = Boolean(event);
        const now = new Date();
        const starts = apiDate(event?.startsAt) || new Date(now.getTime() + 3600000);
        const reveals = apiDate(event?.revealsAt) || new Date(now.getTime() + 7200000);
        const currentType = state.eventTypes.find(type => Number(type.id) === Number(event?.typeId)) || state.eventTypes[0];
        const typeOptions = state.eventTypes.map(type => `<option value="${Number(type.id)}" ${Number(type.id) === Number(currentType?.id) ? 'selected' : ''}>${escapeHtml(type.name)}</option>`).join('');
        const challengeFields = !editing ? `<section class="suggested-challenges"><div class="section-header"><div><span class="eyebrow">RETOS SUGERIDOS · ${escapeHtml(currentType?.name || 'EVENTO')}</span><p>Opcionales, pero muy recomendables.</p></div><button class="icon-button" type="button" data-action="add-draft-challenge" aria-label="Añadir reto">${iconSvg('create')}</button></div><div class="draft-challenge-list">${state.draftChallenges.map((challenge, index) => `<label class="draft-challenge"><span>${String(index + 1).padStart(2, '0')}</span><input name="challenge-${index}" maxlength="240" value="${escapeHtml(challenge)}" aria-label="Reto ${index + 1}"><button type="button" data-action="remove-draft-challenge" data-index="${index}" aria-label="Eliminar reto">${iconSvg('close')}</button></label>`).join('')}</div></section>` : '';
        const eventStarted = event && eventHasStarted(event);
        const saved = state.eventDraft || {};
        setView(`<div class="form-page-heading"><button class="icon-button" type="button" data-nav="${editing ? 'event' : state.formReturnView || 'home'}" aria-label="Volver">${iconSvg('chevron')}</button><span>${editing ? 'Editar evento' : 'Nuevo evento'}</span><span></span></div>
            <section class="event-form-page"><span class="eyebrow">${editing ? 'SOLO LA ANFITRIONA PUEDE EDITARLO' : 'PASO 1 DE 1'}</span><h1>${editing ? escapeHtml(event.name) : 'Prepara el carrete'}</h1><p>${editing ? 'Ajusta los detalles de tu evento.' : 'Tú pones las reglas. Nosotros guardamos los secretos.'}</p>
                <form class="form-stack" data-form="${editing ? 'event-edit' : 'event-create'}" novalidate>
                    <div class="field"><label for="event-name">Nombre del evento</label><input id="event-name" name="name" required maxlength="120" value="${escapeHtml(saved.name || event?.name || '')}" placeholder="Ej. Escapada a Lisboa"></div>
                    <div class="field"><label for="event-type">Tipo de evento</label><select id="event-type" name="typeId" required>${typeOptions}</select></div>
                    <div class="form-row"><div class="field"><label for="event-start">Empieza</label><input id="event-start" name="startsAt" type="datetime-local" required value="${escapeHtml(saved.startsAt || localDateTimeValue(starts))}"></div><div class="field"><label for="event-reveal">Se revela</label><input id="event-reveal" name="revealsAt" type="datetime-local" required value="${escapeHtml(saved.revealsAt || localDateTimeValue(reveals))}"></div></div>
                    <section class="photo-limit-card"><span class="eyebrow">FOTOS POR PERSONA</span><p>Como un carrete, pero a tu medida.</p><div class="field"><input id="event-max" name="maxPhotos" type="number" min="${eventStarted ? Number(event.maxPhotos) : 1}" max="24" required value="${Number(saved.maxPhotos || event?.maxPhotos || 10)}"><span class="field-hint">${eventStarted ? 'Con el evento en curso solo puedes aumentar el límite.' : 'Elige entre 1 y 24 fotos por persona.'}</span></div></section>
                    ${challengeFields}<input type="hidden" name="eventId" value="${Number(event?.id || 0)}"><div class="form-error" data-form-error role="alert"></div><button class="button button-block" type="submit">${editing ? 'Guardar cambios' : 'Crear evento'}</button>
                </form>
                ${editing ? `<section class="danger-zone"><h2>Zona peligrosa</h2><p>Eliminar el evento borra todas sus fotos para todos los participantes. No se puede deshacer.</p><button class="button button-danger" type="button" data-action="delete-event">Eliminar evento</button></section>` : ''}
            </section>`);
        if (Object.keys(saved).length) {
            for (const [name, value] of Object.entries(saved)) {
                const field = root.querySelector(`[name="${CSS.escape(name)}"]`);
                if (field) field.value = value;
            }
        }
    }

    function renderJoinPage() {
        setView(`<div class="form-page-heading"><button class="icon-button" type="button" data-nav="${state.joinReturnView || 'home'}" aria-label="Volver">${iconSvg('chevron')}</button><span>Unirse a un evento</span><span></span></div>
            <section class="join-page-card"><span class="join-page-icon">${iconSvg('join')}</span><span class="eyebrow">TIENES UNA INVITACIÓN</span><h1>Entra en la cámara</h1><p>Pide el código de 7 caracteres a la anfitriona.</p>
                <form class="form-stack" data-form="join" novalidate><div class="field"><label for="invite-code">Código de invitación</label><input id="invite-code" name="code" required maxlength="7" minlength="7" pattern="[A-Za-z0-9]{7}" autocomplete="off" autocapitalize="characters" placeholder="ABC1234" class="mono invite-code-input" value="${escapeHtml(state.inviteCode)}"></div><div class="form-error" data-form-error role="alert"></div><button class="button button-block" type="submit">Unirme al evento</button></form>
                <div class="join-divider"><span>O TAMBIÉN</span></div><button class="button button-secondary button-block" type="button" data-action="scan-qr">${iconSvg('join')} Escanear código QR</button>
            </section>`);
    }

    function renderQrScanPage() {
        setView(`<div class="form-page-heading"><button class="icon-button" type="button" data-nav="join" aria-label="Volver">${iconSvg('chevron')}</button><span>Escanear QR</span><span>${brandMark()}</span></div>
            <section class="qr-scan-page"><div class="qr-scan-frame"><div id="qr-scan-area"><p class="field-hint">Apunta al código QR de la anfitriona.</p></div></div><h2>Apunta al código QR del anfitrión</h2><p>Te unirás al evento automáticamente.</p><div class="qr-manual-card"><strong>¿No tienes el QR?</strong><p>Pide el código de 7 caracteres e introdúcelo a mano.</p><button class="button button-secondary" type="button" data-nav="join">Introducir código</button></div></section>`);
    }

    function renderInvitationPage() {
        const invitation = state.invitation;
        if (!invitation) return navigate('event', state.eventId);
        const event = state.detail?.event;
        const link = new URL(window.location.href);
        link.search = '';
        link.searchParams.set('invite', invitation.code);
        const participants = (state.detail?.participants || []).filter(participant => participant.status === 'ACTIVO');
        setView(`<div class="form-page-heading"><button class="icon-button" type="button" data-nav="event" aria-label="Volver">${iconSvg('chevron')}</button><span>Invitar al evento</span><span></span></div>
            <section class="invitation-page"><h1>${escapeHtml(event?.name || 'Invita a tu gente')}</h1><p>Comparte el código para que tus amigos se unan a la cámara.</p><div class="invitation-ticket"><div id="invite-qr" class="qr-wrap" aria-label="Código QR de invitación"></div><strong class="mono">${escapeHtml(invitation.code)}</strong><span>Código de invitación</span></div>
                <div class="invitation-actions"><button class="button" type="button" data-action="copy-invite" data-code="${escapeHtml(invitation.code)}">Copiar código</button><button class="button button-secondary" type="button" data-action="copy-invite-link" data-link="${escapeHtml(link.href)}">Copiar enlace</button></div>
                <div class="home-section-heading"><span class="eyebrow">PARTICIPANTES</span><span>${participants.length}</span></div><div class="participant-list">${participants.map(participant => renderParticipantRow(participant, event, true)).join('')}</div></section>`);
        renderQr('invite-qr', link.href, link.href);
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
            if (!area.isConnected) {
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
                            stopQrScanner();
                            state.inviteCode = code;
                            showToast('Código detectado. Confirma para unirte.', 'success');
                            navigate('join');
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

    async function openInviteModal(historyMode = 'push') {
        const eventId = state.eventId;
        try {
            const invitation = await request(`/events/${eventId}/invitation`);
            if (!state.user || state.view !== 'event' || state.eventId !== eventId) return;
            state.invitation = invitation;
            navigate('invite', eventId, historyMode);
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
        navigate('change-password');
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
            if (formName === 'admin-confirm') {
                if (state.user?.role !== 'ADMIN') return;
                const id = Number(values.id);
                if (!Number.isSafeInteger(id) || id < 1) return;
                if (['block', 'unblock', 'delete-user'].includes(values.operation) && id === Number(state.user.id)) return;
                if (values.operation === 'block' || values.operation === 'unblock') await request(`/admin/users/${id}/status`, { method: 'PATCH', body: { blocked: values.operation === 'block' } });
                else if (values.operation === 'delete-user') await request(`/admin/users/${id}`, { method: 'DELETE' });
                else if (values.operation === 'delete-photo') await request(`/admin/photos/${id}`, { method: 'DELETE' });
                else if (values.operation === 'ignore-report') await request(`/admin/reports/${id}`, { method: 'PATCH', body: { status: 'IGNORADO' } });
                else return;
                modal.close();
                showToast('Acción completada.', 'success');
                await loadAdmin();
                return;
            }
            if (formName === 'login' || formName === 'register') {
                if (!form.reportValidity()) return;
                const registering = formName === 'register';
                if (registering) {
                    await request('/auth/register', { method: 'POST', body: { name: values.name, email: values.email, password: values.password }, keepSession: true });
                }
                const user = await request('/auth/login', { method: 'POST', body: { email: values.email, password: values.password }, keepSession: true });
                state.user = user;
                state.profile = user;
                await enterAfterLogin(registering);
                return;
            }
            if (formName === 'join') {
                if (!form.reportValidity()) return;
                const code = String(values.code || '').trim().toUpperCase();
                const joined = await requestJoin(code);
                if (!joined) return;
                if (modal.open) modal.close();
                state.inviteCode = '';
                showToast(`¡Te has unido a ${joined.name || 'este evento'}!`, 'success');
                navigate('event', joined.id);
                await refreshEvents();
                return;
            }
            if (formName === 'event-create' || formName === 'event-edit') {
                if (!form.reportValidity()) return;
                const payload = { typeId: Number(values.typeId), name: values.name.trim(), startsAt: toUtc(values.startsAt), revealsAt: toUtc(values.revealsAt), maxPhotos: Number(values.maxPhotos) };
                const editing = formName === 'event-edit';
                const saved = await request(editing ? `/events/${Number(values.eventId)}` : '/events', { method: editing ? 'PATCH' : 'POST', body: payload });
                if (modal.open) modal.close();
                const savedId = Number(saved.id || values.eventId);
                if (!editing) {
                    const challenges = Object.entries(values).filter(([name]) => /^challenge-\d+$/.test(name)).map(([, description]) => String(description).trim()).filter(Boolean);
                    const challengeResults = await Promise.allSettled(challenges.map(description => request(`/events/${savedId}/challenges`, { method: 'POST', body: { description } })));
                    if (challengeResults.some(result => result.status === 'rejected')) showToast('El evento se creó, pero alguno de los retos no se pudo guardar.', 'error');
                }
                state.eventDraft = {};
                state.draftChallenges = [];
                state.editingEvent = null;
                showToast(editing ? 'Evento actualizado.' : 'Evento creado. Invita a tu gente.', 'success');
                await refreshEvents();
                navigate('event', savedId);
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
                if (!form.reportValidity()) return;
                state.profile = await request('/me', { method: 'PATCH', body: { name: values.name.trim(), bio: values.bio.trim() || null } });
                state.user = state.profile;
                if (modal.open) modal.close();
                showToast('Perfil actualizado.', 'success');
                navigate('profile');
                return;
            }
            if (formName === 'password') {
                if (!form.reportValidity()) return;
                if (values.repeatPassword && values.newPassword !== values.repeatPassword) throw new Error('Las contraseñas nuevas no coinciden.');
                await request('/me/password', { method: 'PUT', body: { currentPassword: values.currentPassword, newPassword: values.newPassword } });
                if (modal.open) modal.close();
                showToast('Contraseña actualizada.', 'success');
                navigate('account-privacy');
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

    async function enterHome() {
        renderShell();
        await refreshEvents();
        navigate('home', null, 'replace');
    }

    function defaultViewForRole(role) {
        return role === 'ADMIN' ? 'admin' : 'home';
    }

    async function enterAfterLogin(fromRegistration = false, restoreRoute = false) {
        if (state.user?.role === 'ADMIN') {
            const route = window.history.state?.flashback?.view;
            const query = new URLSearchParams(window.location.search).get('view');
            const allowed = ['admin', 'admin-users', 'admin-events', 'admin-reports', 'admin-event'];
            const id = Number(new URLSearchParams(window.location.search).get('event'));
            const validDetail = route !== 'admin-event' || (Number.isSafeInteger(id) && id > 0 && id === window.history.state?.flashback?.eventId);
            if (restoreRoute && query === 'admin-event' && Number.isSafeInteger(id) && id > 0 && (!route || (route === query && validDetail))) {
                navigate('admin-event', id, 'replace');
                return;
            }
            navigate(restoreRoute && route === query && allowed.includes(route) && validDetail ? route : 'admin', route === 'admin-event' && validDetail ? id : null, 'replace');
            return;
        }
        const progress = onboardingProgress();
        if (fromRegistration && !progress?.complete) {
            state.onboardingStep = 0;
            saveOnboardingProgress(false);
            window.history.replaceState({ ...window.history.state, flashbackOnboarding: {
                userId: state.user.id, url: window.location.pathname + window.location.search + window.location.hash
            } }, '', window.location.href);
            beginOnboarding();
            return;
        }
        const onboardingEntry = window.history.state?.flashbackOnboarding;
        if (restoreRoute && progress && !progress.complete && onboardingEntry?.userId === state.user.id &&
            onboardingEntry.url === window.location.pathname + window.location.search + window.location.hash) {
            beginOnboarding();
            return;
        }
        renderShell();
        await refreshEvents();
        const params = new URLSearchParams(window.location.search);
        const invitationCode = params.get('invite');
        if (invitationCode) {
            try {
                const joined = await requestJoin(invitationCode.toUpperCase());
                if (!joined) return;
                showToast(`¡Te has unido a ${joined.name || 'este evento'}!`, 'success');
                cleanQuery();
                navigate('event', joined.id, 'replace');
                await refreshEvents();
                return;
            } catch (error) {
                cleanQuery();
                showToast(error.message, 'error');
            }
        }
        const route = restoreRoute ? window.history.state?.flashback : null;
        const eventValue = params.get('event');
        const eventId = Number(eventValue);
        if (route?.view === 'event' && String(route.eventId) === eventValue && /^[1-9]\d*$/.test(eventValue) && Number.isSafeInteger(eventId)) {
            navigate('event', eventId, 'replace');
            return;
        }
        const view = params.get('view');
        if (eventValue === null && route?.view === view && ['events', 'camera', 'profile', 'profile-edit', 'account-privacy', 'change-password', 'winners', 'join'].includes(view)) {
            state.eventFilter = ['all', 'active', 'revealed'].includes(route.eventFilter) ? route.eventFilter : 'all';
            navigate(view, null, 'replace');
            return;
        }
        navigate(defaultViewForRole(state.user?.role), null, 'replace');
    }

    function cleanQuery() {
        const clean = new URL(window.location.href);
        clean.searchParams.delete('invite');
        window.history.replaceState(window.history.state, '', `${clean.pathname}${clean.search}${clean.hash}`);
    }

    async function refreshEvents() {
        try {
            state.events = await request('/events?state=all');
            if (!Array.isArray(state.events)) state.events = [];
        } catch (_error) {
            // La vista específica mostrará el error si necesita recargar los eventos.
        }
    }

    function navigate(view, eventId = null, historyMode = 'push') {
        const adminViews = ['admin', 'admin-users', 'admin-events', 'admin-reports', 'admin-event'];
        if (state.user?.role === 'ADMIN' && !adminViews.includes(view)) { view = 'admin'; historyMode = 'replace'; }
        if (state.user?.role !== 'ADMIN' && adminViews.includes(view)) { view = 'home'; historyMode = 'replace'; }
        navigationVersion++;
        stopCamera();
        stopQrScanner();
        clearInterval(state.countdownTimer);
        state.countdownTimer = null;
        state.view = view === 'camera-viewer' ? 'camera' : view;
        state.eventId = eventId === null ? state.eventId : Number(eventId);
        if (historyMode !== 'none') {
            const url = new URL(window.location.href);
            url.searchParams.delete('event');
            url.searchParams.delete('invite');
            url.searchParams.delete('view');
            if (view === 'event' && state.eventId) url.searchParams.set('event', state.eventId);
            else if (['events', 'camera', 'profile', 'profile-edit', 'account-privacy', 'change-password', 'winners', 'join', ...adminViews].includes(view)) {
                url.searchParams.set('view', view);
                if (view === 'admin-event' && state.eventId) url.searchParams.set('event', state.eventId);
            }
            const previousDepth = window.history.state?.flashback?.depth || 0;
            const entry = { flashback: { view, eventId: state.eventId, eventFilter: state.eventFilter, depth: previousDepth + (historyMode === 'push' ? 1 : 0) } };
            const method = historyMode === 'replace' ? 'replaceState' : 'pushState';
            window.history[method](entry, '', `${url.pathname}${url.search}${url.hash}`);
        }
        renderShell();
        if (adminViews.includes(view)) loadAdmin();
        else if (view === 'home') loadDashboard();
        else if (view === 'events') loadEventsPage();
        else if (view === 'event' && state.eventId) loadEventDetail(state.eventId);
        else if (view === 'camera') loadCameraLanding(historyMode !== 'none');
        else if (view === 'camera-viewer' && state.eventId) {
            const current = currentLoad('cameraViewer');
            state.detail = null;
            loadEventDetail(state.eventId).then(() => {
                if (current() && state.view === 'camera' && state.detail) openCamera(false);
            });
        }
        else if (view === 'profile' || view === 'profile-edit' || view === 'account-privacy' || view === 'change-password') loadProfile();
        else if (view === 'winners') loadWinners();
        else if (view === 'event-form') renderEventForm();
        else if (view === 'join') renderJoinPage();
        else if (view === 'qr-scan') renderQrScanPage();
        else if (view === 'invite') renderInvitationPage();
        else loadDashboard();
    }

    function rememberEventDraft() {
        const form = root.querySelector('[data-form="event-create"]');
        if (!form) return;
        state.eventDraft = Object.fromEntries(new FormData(form).entries());
        state.draftChallenges = Object.entries(state.eventDraft)
            .filter(([name]) => /^challenge-\d+$/.test(name))
            .sort(([left], [right]) => Number(left.split('-')[1]) - Number(right.split('-')[1]))
            .map(([, value]) => String(value));
    }

    function stopCamera() {
        if (state.cameraStream) {
            state.cameraStream.getTracks().forEach(track => track.stop());
            state.cameraStream = null;
        }
        const video = root?.querySelector('#camera-video');
        if (video) video.srcObject = null;
    }

    function goBack() {
        if (window.history.state?.flashback?.depth > 0) window.history.back();
        else navigate('home', null, 'replace');
    }

    async function handleAction(action, element) {
        if (action === 'toggle-auth') { renderAuth(root.querySelector('[data-form="login"]') ? 'register' : 'login'); return; }
        if (action === 'logout') {
            try { await request('/auth/logout', { method: 'POST', keepSession: true }); } catch (_error) { /* Invalida el estado local aunque la red falle. */ }
            renderAuth();
            return;
        }
        if (action === 'admin-retry') { await loadAdmin(); return; }
        if (action === 'admin-filter') { state.adminFilter = element.dataset.filter; state.adminPage = 0; await loadAdmin(); return; }
        if (action === 'admin-report-filter') { state.adminReportFilter = element.dataset.filter; await loadAdmin(); return; }
        if (action === 'admin-page') { state.adminPage = Math.max(0, Number(element.dataset.page) || 0); await loadAdmin(); return; }
        if (action === 'admin-confirm' && state.user?.role === 'ADMIN') {
            const operation = element.dataset.operation;
            const labels = { block: 'Bloquear usuario', unblock: 'Desbloquear usuario', 'delete-user': 'Eliminar usuario', 'delete-photo': 'Eliminar foto', 'ignore-report': 'Ignorar reporte' };
            const id = Number(element.dataset.id);
            if (!labels[operation] || !Number.isSafeInteger(id) || id < 1) return;
            if (['block', 'unblock', 'delete-user'].includes(operation) && id === Number(state.user.id)) return;
            openModal(labels[operation], '¿Confirmas esta acción?', `<input type="hidden" name="operation" value="${operation}"><input type="hidden" name="id" value="${id}">`, labels[operation], 'admin-confirm');
            return;
        }
        if (action === 'open-create') { openCreateEvent(); return; }
        if (action === 'open-join') { openJoinModal(); return; }
        if (action === 'scan-qr') { navigate('qr-scan'); await startQrScanner(); return; }
        if (action === 'retry-home') { loadDashboard(); return; }
        if (action === 'retry-events') { loadEventsPage(); return; }
        if (action === 'retry-profile') { loadProfile(); return; }
        if (action === 'retry-camera') { await loadCameraLanding(); return; }
        if (action === 'retry-winners') { await loadWinners(); return; }
        if (action === 'back-to-event' || action === 'back-to-camera') { goBack(); return; }
        if (action === 'open-camera') { await openCamera(); return; }
        if (action === 'resume-camera') { await openCamera(); return; }
        if (action === 'select-camera-event') {
            const eventId = Number(element.dataset.cameraEventId);
            if (!state.cameraEvents.some(event => Number(event.id) === eventId)) return;
            state.eventId = eventId;
            await loadEventDetail(eventId);
            if (state.view === 'camera' && state.detail && !state.detail.revealed) await openCamera();
            return;
        }
        if (action === 'capture') { await capturePhoto(); return; }
        if (action === 'invite') { await openInviteModal(); return; }
        if (action === 'edit-event') { openCreateEvent(state.detail?.event); return; }
        if (action === 'delete-event') { confirmDeleteEvent(); return; }
        if (action === 'add-draft-challenge') { rememberEventDraft(); state.draftChallenges.push(''); renderEventForm(); return; }
        if (action === 'remove-draft-challenge') { rememberEventDraft(); state.draftChallenges.splice(Number(element.dataset.index), 1); renderEventForm(); return; }
        if (action === 'select-camera-challenge') { state.cameraChallengeId = element.dataset.challengeId || ''; renderCameraLanding(); return; }
        if (action === 'welcome-previous') { state.onboardingStep = Math.max(0, state.onboardingStep - 1); saveOnboardingProgress(false); renderOnboarding(); return; }
        if (action === 'welcome-page') { state.onboardingStep = Math.max(0, Math.min(2, Number(element.dataset.step))); saveOnboardingProgress(false); renderOnboarding(); return; }
        if (action === 'welcome-next') {
            if (state.onboardingStep >= 2) renderPermissionScreen();
            else { state.onboardingStep += 1; saveOnboardingProgress(false); renderOnboarding(); }
            return;
        }
        if (action === 'skip-welcome') { renderPermissionScreen(); return; }
        if (action === 'allow-permissions') { await finishOnboarding(true); return; }
        if (action === 'finish-welcome') { await finishOnboarding(false); return; }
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
        window.addEventListener('popstate', event => {
            if (!state.user) return;
            const route = event.state?.flashback;
            state.eventFilter = ['all', 'active', 'revealed'].includes(route?.eventFilter) ? route.eventFilter : 'all';
            if (route?.view === 'invite' && route.eventId) {
                navigate('event', route.eventId, 'none');
                openInviteModal('none');
                return;
            }
            if (route?.view) navigate(route.view, route.eventId, 'none');
            else {
                const eventId = Number(new URLSearchParams(window.location.search).get('event'));
                navigate(eventId > 0 ? 'event' : 'home', eventId > 0 ? eventId : null, 'none');
            }
        });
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

        root.addEventListener('error', event => {
            if (event.target.matches?.('.admin-report-photo')) event.target.hidden = true;
            if (event.target.matches?.('.avatar-image')) event.target.hidden = true;
            if (event.target.matches?.('.event-cover-image')) event.target.hidden = true;
        }, true);
        root.addEventListener('click', event => {
            const nav = event.target.closest('[data-nav]');
            if (nav) {
                if (nav.getAttribute('aria-label') === 'Volver' || nav.classList?.contains('back-link')) {
                    goBack();
                } else {
                    if (nav.dataset.nav === 'events') state.eventFilter = nav.dataset.filter || 'all';
                    if (nav.dataset.nav === 'admin-reports') state.adminReportFilter = 'PENDIENTE';
                    navigate(nav.dataset.nav);
                }
                return;
            }
            const filter = event.target.closest('[data-event-filter]');
            if (filter) { state.eventFilter = filter.dataset.eventFilter; navigate('events'); return; }
            const action = event.target.closest('[data-action]');
            if (action) { handleAction(action.dataset.action, action); return; }
            const adminEvent = event.target.closest('[data-admin-event-id]');
            if (adminEvent && !event.defaultPrevented && event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey) {
                event.preventDefault();
                navigate('admin-event', adminEvent.dataset.adminEventId);
                return;
            }
            const eventCardElement = event.target.closest('[data-event-id]');
            if (eventCardElement && !event.defaultPrevented && event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey) {
                event.preventDefault();
                navigate('event', eventCardElement.dataset.eventId);
            }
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
            if (form.dataset.form === 'admin-search') { state.adminSearch = String(new FormData(form).get('search') || '').trim(); state.adminPage = 0; loadAdmin(); return; }
            handleFormSubmit(form);
        });
        root.addEventListener('change', event => {
            if (event.target.matches('#avatar-file')) uploadAvatar(event.target);
            if (event.target.matches('[data-action="toggle-name"]')) savePreference(event.target.checked);
            if (event.target.matches('[data-action="permission-camera"]')) state.permissionCamera = event.target.checked;
            if (event.target.matches('[data-action="permission-notifications"]')) state.permissionNotifications = event.target.checked;
            if (event.target.matches('#event-type') && state.view === 'event-form' && !state.editingEvent) {
                rememberEventDraft();
                state.draftChallenges = suggestedChallenges(state.eventTypes.find(type => Number(type.id) === Number(event.target.value))?.name || '');
                for (const key of Object.keys(state.eventDraft)) if (/^challenge-\d+$/.test(key)) delete state.eventDraft[key];
                renderEventForm();
            }
        });
        try {
            const session = await request('/auth/session', { keepSession: true });
            if (session?.authenticated && session.user) {
                state.user = session.user;
                state.profile = session.user;
                await enterAfterLogin(false, true);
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
