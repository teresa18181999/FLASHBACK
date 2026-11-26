(function (root, factory) {
    const guard = factory();
    if (typeof module === 'object' && module.exports) module.exports = guard;
    if (root) root.FlashbackJoinGuard = guard;
})(typeof window !== 'undefined' ? window : null, function () {
    function create() {
        const pending = new Set();

        async function run(userId, code, action) {
            const key = `${String(userId)}:${String(code || '').trim().toUpperCase()}`;
            if (pending.has(key)) return { started: false };

            pending.add(key);
            try {
                return { started: true, value: await action() };
            } finally {
                pending.delete(key);
            }
        }

        return { run };
    }

    return { create };
});