# Daily login rewards

`POST /v1/rewards/status` accepts only `{}` and a Firebase bearer token. The resumed activity sends it after the account and local partition agree. It records the authenticated visit and freezes the day's offer without changing either wallet. This separate route prevents the app from contacting an older auto-grant backend. Network recovery only rechecks status.

Only a tap on **Collect Reward** sends `POST /v1/rewards/collect` with `{"expectedDay":<server epoch day>}`. The server checks the day against UTC at admission and the stored offer, then atomically marks collection and credits the existing wallets. An in-flight tap can finish after the activity closes; the next status request recovers the outcome. Replays never credit twice.

At midnight UTC uncollected gifts expire. Streaks, longest streak, cycles and login days depend on visits only. `sightWallets/{uid}/login/current` holds the latest day, counters, schedule and collection flags for this cycle (`claimedMask`, bit zero = Day 1). Records without that field were already paid by the original implementation. A missed visit or new cycle starts a fresh mask. The document is removed by the existing wallet-tree deletion. The app uses elapsed realtime for the countdown and device timezone only to display reset time.

## Schedule configuration

The optional server-only Firestore document `rewardConfig/daily` contains two arrays of exactly seven integer quantities. The built-in defaults are:

```json
{
  "pencils": [1, 0, 1, 2, 0, 2, 3],
  "sights":  [0, 1, 1, 0, 2, 1, 2]
}
```

Use 0–100 for each entry, with at least one item per day. A missing document uses defaults. An invalid document blocks new claims without partial grants. Changes apply on the next new eligible visit; a same-day retry uses its saved schedule. Before verification the app shows only a preview of the default schedule.

Fast Pencil spends complimentary, earned, then paid credits. Existing reservations keep their original bucket. Future Sight rewards add to the ordinary balance independently of the welcome gift. `SudokuApplication.consumables` exposes the two live, account-filtered available amounts, not a second wallet.

The consolidated staging APK uses the local inventory API over `adb reverse tcp:18080 tcp:18080` when no separate staging purchase origin is configured. The local server must be running and the phone online. Keep Play billing disabled for this configuration.
