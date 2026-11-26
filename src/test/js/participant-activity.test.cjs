const test = require('node:test');
const assert = require('node:assert/strict');
const { createTracker } = require('../../main/webapp/assets/js/participant-activity.js');

class MemoryStorage {
    values = new Map();

    getItem(key) {
        return this.values.get(key) ?? null;
    }

    setItem(key, value) {
        this.values.set(key, String(value));
    }
}

const host = { userId: 1, name: 'Teresa', status: 'ACTIVO' };
const ian = { userId: 2, name: 'Ian', status: 'ACTIVO' };
const nora = { userId: 3, name: 'Nora', status: 'ACTIVO' };

test('first visit establishes a baseline and later joins are reported once', () => {
    const tracker = createTracker(() => new MemoryStorage());

    assert.deepEqual(tracker.observe(100, 1, [host]), []);
    assert.deepEqual(tracker.observe(100, 1, [host, ian]), [ian]);
    assert.deepEqual(tracker.observe(100, 1, [host, ian]), []);
});

test('activity baselines are isolated by user and event', () => {
    const storage = new MemoryStorage();
    const tracker = createTracker(() => storage);

    assert.deepEqual(tracker.observe(100, 1, [host]), []);
    assert.deepEqual(tracker.observe(100, 2, [host, ian]), []);
    assert.deepEqual(tracker.observe(101, 1, [host]), []);
    assert.deepEqual(tracker.observe(100, 1, [host, ian, nora]), [ian, nora]);
    assert.deepEqual(tracker.observe(101, 1, [host, nora]), [nora]);
});

test('blocked storage falls back to in-memory tracking without throwing', () => {
    const tracker = createTracker(() => {
        throw new Error('Storage unavailable');
    });

    assert.deepEqual(tracker.observe(100, 1, [host]), []);
    assert.deepEqual(tracker.observe(100, 1, [host, ian]), [ian]);
    assert.deepEqual(tracker.observe(100, 1, [host, ian]), []);
});