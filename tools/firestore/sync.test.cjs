// Run with the Firestore emulator only. See README.md in this directory.
const { test } = require('node:test')
const assert = require('node:assert/strict')
const { createHash } = require('node:crypto')
const { readFileSync } = require('node:fs')
const { join } = require('node:path')
const { initializeTestEnvironment } = require('@firebase/rules-unit-testing')
const {
  collection, doc, getDocsFromServer, getDocFromServer, runTransaction, setDoc,
  writeBatch, deleteDoc, query, orderBy, documentId, limit, startAfter, getCountFromServer, where
} = require('firebase/firestore')

const rules = readFileSync(join(__dirname, '../../firestore.rules'), 'utf8')
const hash = key => createHash('sha256').update(key).digest('hex')
const owner = 'sync-player'
const root = `users/${owner}`
const google = { firebase: { sign_in_provider: 'google.com' } }

test('Account closure fences queued writes without freezing other owners', async t => {
  const env = await initializeTestEnvironment({
    projectId: 'demo-paper-sudoku',
    firestore: { host: '127.0.0.1', port: 18787, rules }
  })
  t.after(() => env.cleanup())
  const a = env.authenticatedContext('closing', google).firestore()
  const b = env.authenticatedContext('independent', google).firestore()
  const marker = 'accountClosures/closing'
  const denied = { code: 'permission-denied' }
  const root = { schemaVersion: 1, updatedAt: 100 }
  await setDoc(doc(a, 'users/closing'), root)
  await assert.rejects(setDoc(doc(a, marker), { stage: 'DONE' }), denied)
  await env.withSecurityRulesDisabled(c => setDoc(doc(c.firestore(), marker), { stage: 'FROZEN' }))
  await assert.rejects(getDocFromServer(doc(a, marker)), denied)
  await assert.rejects(setDoc(doc(a, 'users/closing'), { ...root, updatedAt: 101 }), denied)
  await assert.rejects(deleteDoc(doc(a, marker)), denied)
  await setDoc(doc(b, 'users/independent'), root)
})

test('Championship: even authenticated owners cannot write or read server records', async t => {
  const db = await environment(t, rules)
  const event = 'championships/2026-12-19'
  const denied = { code: 'permission-denied' }
  for (const path of [
    event, `${event}/private/paper`, `${event}/private/validation`, `${event}/private/solutions`,
    `${event}/registrations/${owner}`, `${event}/drafts/${owner}`, `${event}/attempts/${owner}`,
    `${event}/audit/published`, `${root}/championship/credits`,
    `${event}/attempts/other`, `${event}/standings/publicId`, `${event}/private/settlement`,
    `${root}/championship/registration`, `${root}/championship/credits/events/2026-12-19`,
    'users/other/championship/credits'
  ]) {
    const ref = doc(db, path)
    await assert.rejects(getDocFromServer(ref), denied)
    await assert.rejects(setDoc(ref, { score: 20000, deadline: 9999999999999, completed: true }), denied)
    await assert.rejects(deleteDoc(ref), denied)
  }
  await assert.rejects(getDocsFromServer(collection(db, `${event}/standings`)), denied)
})

test('Global: opt-in pairs, participant-only reads, ranking, withdrawal and rejoin', async t => {
  const env = await initializeTestEnvironment({
    projectId: 'demo-paper-sudoku',
    firestore: { host: '127.0.0.1', port: 18787, rules }
  })
  t.after(() => env.cleanup())
  const alice = env.authenticatedContext('alice', google).firestore()
  const bob = env.authenticatedContext('bob', google).firestore()
  const guest = env.unauthenticatedContext().firestore()
  const denied = { code: 'permission-denied' }
  const entry = (db, id) => doc(db, `globalPlayers/${id}`)
  const member = (db, uid) => doc(db, `users/${uid}/global/member`)
  const first = 'A'.repeat(20)
  const second = 'B'.repeat(20)
  const data = { name: 'Paper Fox', score: 5000, badges: ['puzzles_1'] }
  const join = (db, uid, id, fields = data) => {
    const batch = writeBatch(db)
    batch.set(member(db, uid), { id, name: fields.name })
    batch.set(entry(db, id), fields)
    return batch.commit()
  }
  await env.withSecurityRulesDisabled(async context => {
    const db = context.firestore()
    for (const uid of ['alice', 'bob']) {
      await setDoc(doc(db, `users/${uid}/meta/statistics`), { totalScore: 5000 })
      await setDoc(doc(db, `users/${uid}/achievements/main`), { unlocked: { puzzles_1: 12345 } })
    }
  })
  await assert.rejects(setDoc(member(alice, 'alice'), { id: first, name: data.name }), denied)
  await assert.rejects(setDoc(entry(alice, first), data), denied)
  await assert.rejects(join(alice, 'alice', first, { ...data, name: 'a@example.org' }), denied)
  await join(alice, 'alice', first)
  await assert.rejects(getDocFromServer(entry(guest, first)), denied)
  await assert.rejects(getDocFromServer(entry(bob, first)), denied)
  await assert.rejects(join(bob, 'bob', first), denied)
  await join(bob, 'bob', second)
  const award = { place: 1, awardedAt: Date.UTC(2026, 11, 21, 2, 30) }
  const privatePath = 'users/alice/championshipMedals/2026-12-19'
  const publicPath = `globalMedals/${first}/events/2026-12-19`
  for (const path of [privatePath, publicPath, `globalMedals/${first}`]) {
    await assert.rejects(setDoc(doc(alice, path), award), denied)
  }
  await env.withSecurityRulesDisabled(async context => {
    const db = context.firestore()
    await setDoc(doc(db, `globalMedals/${first}`), { reserved: true })
    for (const path of [privatePath, publicPath]) await setDoc(doc(db, path), award)
  })
  assert.deepEqual((await getDocFromServer(doc(alice, privatePath))).data(), award)
  assert.deepEqual((await getDocFromServer(doc(bob, publicPath))).data(), award)
  await assert.rejects(getDocFromServer(doc(bob, privatePath)), denied)
  await assert.rejects(getDocFromServer(doc(guest, publicPath)), denied)
  for (const path of [privatePath, publicPath]) {
    await assert.rejects(setDoc(doc(alice, path), { ...award, place: 2 }), denied)
    await assert.rejects(deleteDoc(doc(alice, path)), denied)
  }
  assert.deepEqual((await getDocFromServer(entry(bob, first))).data(), data)
  await assert.rejects(getDocFromServer(member(bob, 'alice')), denied)
  await assert.rejects(getDocFromServer(doc(bob, 'users/alice/meta/statistics')), denied)
  await assert.rejects(setDoc(entry(bob, first), data), denied)
  await assert.rejects(deleteDoc(entry(bob, first)), denied)
  for (const change of [{ score: 5001 }, { uid: 'alice' }, { badges: ['score_1000'] }]) {
    await assert.rejects(setDoc(entry(alice, first), { ...data, ...change }), denied)
  }
  const players = collection(alice, 'globalPlayers')
  const ordered = query(players, orderBy('score', 'desc'), orderBy(documentId(), 'desc'), limit(1))
  assert.equal((await getDocsFromServer(ordered)).docs[0].id, second)
  assert.equal((await getDocsFromServer(query(ordered, startAfter(5000, second)))).docs[0].id, first)
  assert.equal((await getCountFromServer(query(players, where('score', '>', 5000)))).data().count, 0)
  const summary = 'users/alice/championshipSummary/current'
  await assert.rejects(setDoc(doc(alice, summary), { total: 10000 }), denied)
  for (const [total, score] of [[-15, 4985], [-5100, 0]]) {
    await env.withSecurityRulesDisabled(async context => {
      await setDoc(doc(context.firestore(), summary), { schema: 1, total })
    })
    await setDoc(entry(alice, first), { ...data, score })
    await assert.rejects(setDoc(entry(alice, first), data), denied)
  }
  await env.withSecurityRulesDisabled(async context => {
    await setDoc(doc(context.firestore(), summary), { schema: 1, total: 10000 })
  })
  assert.equal((await getDocFromServer(doc(alice, summary))).data().total, 10000)
  await assert.rejects(getDocFromServer(doc(bob, summary)), denied)
  await assert.rejects(getDocsFromServer(collection(alice, 'users/alice/championshipSummary')), denied)
  await assert.rejects(deleteDoc(doc(alice, summary)), denied)
  await assert.rejects(setDoc(entry(alice, first), data), denied)
  await setDoc(entry(alice, first), { ...data, score: 15000 })
  await assert.rejects(setDoc(entry(alice, first), { ...data, score: 25000 }), denied)
  await assert.rejects(deleteDoc(member(alice, 'alice')), denied)
  await assert.rejects(deleteDoc(entry(alice, first)), denied)
  const leave = writeBatch(alice)
  leave.delete(member(alice, 'alice'))
  leave.delete(entry(alice, first))
  await leave.commit()
  await assert.rejects(getDocFromServer(doc(bob, publicPath)), denied)
  await assert.rejects(join(alice, 'alice', first), denied)
  assert.equal((await getDocFromServer(entry(bob, first))).exists(), false)
  await assert.rejects(getDocsFromServer(players), denied)
  await join(alice, 'alice', 'C'.repeat(20), { ...data, score: 15000 })
})

async function environment(t, source) {
  const env = await initializeTestEnvironment({
    projectId: 'demo-paper-sudoku',
    firestore: { host: '127.0.0.1', port: 18787, rules: source }
  })
  t.after(() => env.cleanup())
  return env.authenticatedContext(owner, google).firestore()
}

test('pre-Mini rules allow shared reads but deny even an empty Mini list', async t => {
  const previous = rules.replace(/match \/miniGames\/\{documentId\} \{[^]*?\n      \}/, '')
  const db = await environment(t, previous)
  for (const name of ['completedGames', 'sessions']) {
    await getDocsFromServer(collection(db, `${root}/${name}`))
  }
  await assert.rejects(getDocsFromServer(collection(db, `${root}/miniGames`)),
    { code: 'permission-denied' })
})

test('16×16 records require their own collection, owner and symbol alphabet', async t => {
  const db = await environment(t, rules)
  const solution = Array.from({ length: 256 }, (_, i) => {
    const row = Math.floor(i / 16)
    return '123456789ABCDEFG'[(4 * row + Math.floor(row / 4) + i % 16) % 16]
  }).join('')
  const key = '0' + solution.slice(1)
  const payload = JSON.stringify({
    difficulty: 'EASY', elapsed: 0, previous: 0, boardOrder: 12345,
    game: { clues: key, solution, grid: key, notes: {}, removed: {}, hinted: '',
      mistakes: 0, hints: 0, status: 'IN_PROGRESS', score: 0 }
  })
  const record = { key, payload, schemaVersion: 1, updatedAt: 12345 }
  const ref = doc(db, `${root}/hexGames/${hash(key)}`)
  await setDoc(ref, record)
  assert.deepEqual((await getDocFromServer(ref)).data(), record)
  const denied = { code: 'permission-denied' }
  await assert.rejects(setDoc(ref, { ...record, key: 'H' + key.slice(1) }), denied)
  await assert.rejects(setDoc(doc(db, `${root}/miniGames/${hash(key)}`), record), denied)
  await assert.rejects(setDoc(doc(db, `users/other/hexGames/${hash(key)}`), record), denied)
  await assert.rejects(getDocsFromServer(collection(db, 'users/other/hexGames')), denied)
})

test('current schema supports retries for Classic, Daily and Mini under one UID', async t => {
  const db = await environment(t, rules)
  const games = collection(db, `${root}/completedGames`)
  const minis = collection(db, `${root}/miniGames`)
  const base = {
    schemaVersion: 1, difficulty: 'EASY', durationMillis: 60000, mistakes: 0, hintsUsed: 0,
    completedAt: 12345, wasPerfect: true, score: 300, manualEntryPoints: 100,
    rowBonusPoints: 0, columnBonusPoints: 0, boxBonusPoints: 0, puzzleCompletionBonus: 200,
    difficultyMultiplier: 1, finalScore: 300
  }
  const key = '010002002050000500003040000000204030'
  const solution = '315462642351426513153246531624264135'
  const payload = JSON.stringify({
    difficulty: 'HARD', elapsed: 45000, previous: 0, day: '2026-12-15',
    game: { clues: key, solution, grid: solution, notes: {}, removed: {}, hinted: '',
      mistakes: 0, hints: 0, status: 'COMPLETED', score: 1100 + key.match(/0/g).length * 10 }
  })
  const mini = doc(minis, hash(key))
  const achievements = doc(db, `${root}/achievements/main`)
  const metadata = { schemaVersion: 1, updatedAt: 12345 }
  for (let attempt = 0; attempt < 2; ++attempt) {
    for (const row of [
      { sessionKey: 'level:EASY:1', level: 1, isDaily: false },
      { sessionKey: 'daily:2026-12-15', dailyDate: '2026-12-15', isDaily: true }
    ]) await setDoc(doc(games, hash(row.sessionKey)), { ...base, ...row }, { merge: true })
    await runTransaction(db, async tx => {
      if (!(await tx.get(mini)).exists()) tx.set(mini, { ...metadata, key, payload })
    })
    await setDoc(achievements, { ...metadata, unlocked: { mini_solves_1: 12345 } }, { merge: true })
  }
  const completed = await getDocsFromServer(games)
  const miniGames = await getDocsFromServer(minis)
  assert.equal(completed.size, 2)
  assert.equal(miniGames.size, 1)
  assert.deepEqual((await getDocFromServer(achievements)).data().unlocked, { mini_solves_1: 12345 })
  const totalScore = completed.docs.reduce((n, d) => n + d.data().score, 0) +
    JSON.parse(miniGames.docs[0].data().payload).game.score
  assert.equal(totalScore, 600 + JSON.parse(payload).game.score)
  const mode = { totalPuzzles: 1, lifetimeScore: 300, highestScore: 300, averageScore: 300, perfectWins: 1 }
  await setDoc(doc(db, `${root}/meta/statistics`), {
    ...metadata, totalScore, totalCompleted: 2, totalGamesPlayed: 2, winRatePercent: 100,
    currentStreak: 1, longestStreak: 1, totalSolvingTimeMillis: 120000, totalHintsUsed: 0,
    highestSingleScore: 300, averageScore: 300, dailyCompletionDates: ['2026-12-15'],
    classic: mode, daily: mode, shop: { ...mode, totalPuzzles: 0, lifetimeScore: 0,
      highestScore: 0, averageScore: 0, perfectWins: 0 }
  })
  await setDoc(doc(db, root), { ...metadata, lastSyncedAt: 12345 })
})

test('Battle signals: only the assigned Google owner can get an inbox, all writes and game reads denied', async t => {
  const env = await initializeTestEnvironment({ projectId: 'demo-paper-sudoku',
    firestore: { host: '127.0.0.1', port: 18787, rules } })
  t.after(() => env.cleanup())
  const me = env.authenticatedContext('battle-a', google).firestore()
  const peer = env.authenticatedContext('battle-b', google).firestore()
  const path = 'battleSignals/battle-a'
  const denied = { code: 'permission-denied' }
  await env.withSecurityRulesDisabled(c => setDoc(doc(c.firestore(), path), { rev: 2 }))
  assert.equal((await getDocFromServer(doc(me, path))).data().rev, 2)
  await assert.rejects(getDocFromServer(doc(peer, path)), denied)
  await assert.rejects(getDocFromServer(doc(env.unauthenticatedContext().firestore(), path)), denied)
  await assert.rejects(getDocsFromServer(collection(me, 'battleSignals')), denied)
  await assert.rejects(setDoc(doc(me, path), { rev: 7 }), denied)
  for (const name of ['battleGames', 'battleSeats', 'battleCodes', 'battleQueue']) {
    const ref = doc(me, `${name}/battle-a`)
    await assert.rejects(getDocFromServer(ref), denied)
    await assert.rejects(setDoc(ref, { points: 1000 }), denied)
  }
})
