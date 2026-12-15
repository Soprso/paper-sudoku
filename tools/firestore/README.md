Run the rules regression with a dedicated local Firestore emulator (Java, Node and Firebase CLI).
From the repository root:

```sh
deps=$(mktemp -d)
npm install --prefix "$deps" @firebase/rules-unit-testing@3 firebase@10
NODE_PATH="$deps/node_modules" firebase emulators:exec --only firestore --project demo-paper-sudoku "node --test tools/firestore/sync.test.cjs"
```

The tests load two rules versions into the disposable emulator. They use a demo project and do not connect to production.

For release, publish `firestore.rules` to the app's Firebase project before rolling out Mini sync.
Use the Firebase console or `firebase deploy --only firestore:rules --project <project-id>` after reviewing the deployed rules against this file.
The app logs failed operations, codes and exception chains under `PaperSync`.
