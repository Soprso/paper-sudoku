// Run with the Firestore emulator only. See README.md in this directory.
const { test } = require('node:test')
const assert = require('node:assert/strict')
const { createHash } = require('node:crypto')
const { readFileSync } = require('node:fs')
const { join } = require('node:path')
const { initializeTestEnvironment } = require('@firebase/rules-unit-testing')
const {
  collection, doc, getDocsFromServer, getDocFromServer, runTransaction, setDoc
} = require('firebase/firestore')

const rules = readFileSync(join(__dirname, '../../firestore.rules'), 'utf8')
const hash = key => createHash('sha256').update(key).digest('hex')
const owner = 'sync-player'
const root = `users/${owner}`
const google = { firebase: { sign_in_provider: 'google.com' } }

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
