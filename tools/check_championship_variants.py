"""Run after :app:assembleDebug and :app:assembleRelease. No device required."""
from pathlib import Path
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1] / "app/build/outputs/apk"
markers = (
    b"ChampionshipPanelModel",
    b"ChampionshipSandbox",
    b"SubmissionScenariosKt",
    b"https://sandbox.invalid",
    b"clientRecoveryCheck",
    b"SubmissionPanelKt",
    b"DEVELOPER TESTING",
    b"com/paper/sudoku/championship/ChampionshipService",
    b"com/paper/sudoku/championship/MondaySettlement",
)

for variant in ("debug", "release"):
    apk, = (root / variant).glob("*.apk")
    with ZipFile(apk) as archive:
        found = set()
        for name in archive.namelist():
            if name.endswith(".dex"):
                dex = archive.read(name)
                for server in (b"Lpaper/server/", b"Lcom/google/firebase/auth/FirebaseToken;",
                               b"Lio/ktor/server/", b"Lcom/google/firebase/cloud/FirestoreClient;"):
                    if server in dex:
                        raise SystemExit(f"{variant}: backend dependency in APK: {server}")
                found.update(marker for marker in markers if marker in dex)
    expected = set(markers) if variant == "debug" else set()
    if found != expected:
        raise SystemExit(f"{variant}: unexpected championship symbols: {found ^ expected}")
    print(f"{apk.name}: variant boundary verified")
