(function (root, factory) {
    const activity = factory();
    if (typeof module === 'object' && module.exports) module.exports = activity;
    if (root) root.FlashbackParticipantActivity = activity;
})(typeof window !== 'undefined' ? window : null, function () {
    function createTracker(storageProvider = () => null) {
        const memory = new Map();

        function observe(eventId, userId, participants) {
            const key = `flashback-event-joins:${String(userId)}:${String(eventId)}`;
            let storage = null;
            let previous;
            try {
                storage = storageProvider();
                const saved = storage?.getItem(key);
                if (saved !== null && saved !== undefined) {
                    const parsed = JSON.parse(saved);
                    if (Array.isArray(parsed)) previous = parsed.map(String);
                }
            } catch (_error) {
                storage = null;
            }
            if (memory.has(key)) previous = memory.get(key);

            const active = (Array.isArray(participants) ? participants : [])
                .filter(participant => participant && participant.status === 'ACTIVO'
                    && Number(participant.userId) !== Number(userId));
            const currentIds = active.map(participant => String(participant.userId));
            const previouslySeen = new Set(previous || []);
            const newcomers = previous === undefined ? []
                : active.filter(participant => !previouslySeen.has(String(participant.userId)));

            memory.set(key, currentIds);
            try {
                storage?.setItem(key, JSON.stringify(currentIds));
            } catch (_error) {
                storage = null;
            }
            return newcomers;
        }

        return { observe };
    }

    return { createTracker };
});