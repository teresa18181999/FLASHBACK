const test = require('node:test');
const assert = require('node:assert/strict');
const { create } = require('../../main/webapp/assets/js/join-guard.js');

test('duplicate in-flight join for the same user and code is ignored', async () => {
    const guard = create();
    let resolveFirst;
    let requests = 0;
    const first = guard.run(12, '8t4nj06', () => {
        requests += 1;
        return new Promise(resolve => { resolveFirst = resolve; });
    });

    const duplicate = await guard.run(12, '8T4NJ06', async () => {
        requests += 1;
        return { id: 100 };
    });

    assert.deepEqual(duplicate, { started: false });
    assert.equal(requests, 1);
    resolveFirst({ id: 100 });
    assert.deepEqual(await first, { started: true, value: { id: 100 } });

    const laterAttempt = await guard.run(12, '8T4NJ06', async () => {
        requests += 1;
        return { id: 100 };
    });
    assert.deepEqual(laterAttempt, { started: true, value: { id: 100 } });
    assert.equal(requests, 2);
});

test('pending joins for different users are not mixed', async () => {
    const guard = create();
    let finishFirst;
    let finishSecond;
    const first = guard.run(1, '8T4NJ06', () => new Promise(resolve => { finishFirst = resolve; }));
    const second = guard.run(2, '8T4NJ06', () => new Promise(resolve => { finishSecond = resolve; }));

    finishFirst('first');
    finishSecond('second');
    assert.deepEqual(await first, { started: true, value: 'first' });
    assert.deepEqual(await second, { started: true, value: 'second' });
});

test('failed join releases its guard so the user can retry', async () => {
    const guard = create();

    await assert.rejects(guard.run(1, '8T4NJ06', async () => {
        throw new Error('network error');
    }), /network error/);
    assert.deepEqual(await guard.run(1, '8T4NJ06', async () => 'retried'),
        { started: true, value: 'retried' });
});