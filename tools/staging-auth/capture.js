// Served only by capture.py. No persistence, analytics, token display or console logging.
const challenge = location.hash.slice(1)
history.replaceState(null, '', '/')
const button = document.querySelector('button')
const message = document.querySelector('p')
const fail = () => {
  button.disabled = true
  button.textContent = 'Stopped'
  message.textContent = 'Close this tab and check the staging prerequisites.'
}

async function prepare() {
  if (location.hostname !== 'localhost' || !/^[\w-]{43}$/.test(challenge)) throw Error()
  const session = async (path, capability) => {
    const response = await fetch(path, {
      headers: { 'X-Challenge': capability }, credentials: 'omit', redirect: 'error', cache: 'no-store'
    })
    if (!response.ok) throw Error()
    return response.json()
  }
  const [config, proof, ready, secret, account] = await session('/config', challenge)
  if (!['A', 'B'].includes(account) || ![proof, ready].every(x => /^[\w-]{43}$/.test(x))) throw Error()
  const key = await crypto.subtle.importKey('raw', Uint8Array.from(atob(secret), c => c.charCodeAt(0)),
    'AES-GCM', false, ['encrypt'])
  if (config.projectId !== 'paper-sudoku-staging' ||
      config.authDomain !== 'paper-sudoku-staging.firebaseapp.com') throw Error()
  // Check the Web key's project and authorized origins before presenting sign-in.
  const response = await fetch(`https://identitytoolkit.googleapis.com/v1/projects?key=${config.apiKey}`,
    { credentials: 'omit', redirect: 'error', cache: 'no-store' })
  if (!response.ok) throw Error()
  const project = await response.json()
  if (![config.projectId, config.messagingSenderId].includes(String(project.projectId)) ||
      !project.authorizedDomains.includes('localhost') ||
      !project.authorizedDomains.includes(config.authDomain)) throw Error()

  const app = await import('https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js')
  const sdk = await import('https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js')
  app.setLogLevel('silent')
  const auth = sdk.initializeAuth(app.initializeApp(config), {
    persistence: sdk.inMemoryPersistence,
    popupRedirectResolver: sdk.browserPopupRedirectResolver
  })
  const provider = new sdk.GoogleAuthProvider()
  provider.setCustomParameters({ prompt: 'select_account' })
  button.disabled = false
  button.textContent = `Sign in as disposable tester ${account} only`
  message.textContent = 'Stop if a different account appears. Check the full address before continuing.'
  button.onclick = async () => {
    button.disabled = true
    try {
      const result = await sdk.signInWithPopup(auth, provider)
      const token = await sdk.getIdToken(result.user, true)
      await sdk.signOut(auth)
      await submit(token, key, proof, ready, session)
      message.textContent = 'Saved. Close this tab.'
    } catch {
      fail()
      await sdk.signOut(auth).catch(fail)
    }
  }
}

async function submit(token, key, proof, ready, session) {
  const encode = text => new TextEncoder().encode(text)
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const sealed = new Uint8Array(await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv, additionalData: encode(proof) }, key, encode(token)))
  // Detach IV + authentication tag so the encrypted body keeps the 8192-byte limit.
  const seal = btoa(String.fromCharCode(...iv, ...sealed.slice(-16)))
  if (performance.now() >= 295000 || await session('/ready', ready) !== proof) throw Error()
  const saved = await fetch('/save', {
    method: 'POST', credentials: 'omit', redirect: 'error', cache: 'no-store',
    headers: { 'Content-Type': 'text/plain', 'X-Challenge': proof, 'X-Seal': seal },
    body: sealed.slice(0, -16)
  })
  if (!saved.ok) throw Error()
}

prepare().catch(fail)
