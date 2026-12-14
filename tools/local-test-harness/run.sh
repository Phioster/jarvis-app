#!/data/data/com.termux/files/usr/bin/bash
# Lokales JVM-Harness fuer J.A.R.V.I.S.
#
# Auf diesem Geraet gibt es weder Gradle noch das Android-SDK. Dieses Skript
# uebersetzt die reine Kotlin-Teilmenge der App plus die genannten Tests mit
# kotlinc und laesst sie unter JUnit laufen — Sekunden statt CI-Minuten.
# Verbindliches Tor bleibt `gradle testDebugUnitTest` in GitHub Actions.
#
# Ein fehlgeschlagener Compile bricht hier ab, statt zu JUnit durchzufallen.
# Genau das ist in Glyphsmith am 2026-08-05 passiert: `testclasses/` enthielt
# noch die Klassen des vorigen Laufs, JUnit lief die alten Tests und meldete
# OK — ein roter Lauf, der gruen berichtet, ist der eine Fehlerfall, den ein
# Testharness nicht haben darf. Deshalb werden beide Ausgabeverzeichnisse
# zuerst geloescht und beide Compile-Laeufe auf "error:" geprueft (im Log,
# nicht ueber den Exit-Status — der ist unzuverlaessig, sobald kotlinc-Ausgabe
# durch eine Pipe geht).
#
# Aufruf, aus dem Repo-Wurzelverzeichnis:
#   tools/local-test-harness/run.sh session/MicArbiterTest.kt
#   tools/local-test-harness/run.sh brain/SentenceSplitterTest.kt session/AssistantSessionTest.kt
#
# Ohne Argumente laufen alle Tests aus srcfiles-tests.txt.
set -e

T="${T:-$(cd "$(dirname "$0")" && pwd)}"
APP="$(cd "$T/../.." && pwd)/app/src"
KLIB=$(dirname $(readlink -f $(which kotlinc)))/../lib
PKG=org/phioster/jarvis

CP="$T/libs/junit-4.13.2.jar"
CP="$CP:$T/libs/hamcrest-core-1.3.jar"
CP="$CP:$T/libs/kotlinx-serialization-json-jvm-1.7.3.jar"
CP="$CP:$T/libs/kotlinx-serialization-core-jvm-1.7.3.jar"
CP="$CP:$T/libs/kotlinx-coroutines-test-jvm-1.9.0.jar"
CP="$CP:$KLIB/kotlinx-coroutines-core-jvm.jar"
CP="$CP:$KLIB/kotlin-test.jar"
CP="$CP:$KLIB/kotlin-test-junit.jar"

LOG="$T/compile.log"

compile() {
  local what="$1"; shift
  set +e
  kotlinc -nowarn "$@" > "$LOG" 2>&1
  set -e
  grep -v "^warning:\|jansi\|UnsatisfiedLink" "$LOG" || true
  if grep -q "error:" "$LOG"; then
    echo
    echo "*** $what wurde nicht uebersetzt — es liefen keine Tests ***"
    exit 1
  fi
}

TESTS=("$@")
if [ ${#TESTS[@]} -eq 0 ]; then
  mapfile -t TESTS < <(grep -v '^\s*#\|^\s*$' "$T/srcfiles-tests.txt")
fi

rm -rf "$T/classes" "$T/testclasses"
mkdir -p "$T/classes"

SRC=$(grep -v '^\s*#\|^\s*$' "$T/srcfiles.txt" || true)
if [ -n "$SRC" ]; then
  cd "$APP/main/kotlin/$PKG"
  compile "die App" -cp "$CP" -d "$T/classes" $SRC
else
  # Noch keine reinen Kotlin-Quellen eingetragen (Aufgabe 1). Die Tests
  # uebersetzen trotzdem, solange sie nichts aus der App brauchen.
  echo "(srcfiles.txt ist leer — App-Uebersetzung uebersprungen)"
fi

cd "$APP/test/kotlin/$PKG"
# -Xfriend-paths bildet nach, was Gradle fuer Unit-Tests tut: die Test-Uebersetzung
# ist ein "friend" der Haupt-Uebersetzung, damit `internal` sichtbar bleibt.
compile "die Tests" -Xfriend-paths="$T/classes" -cp "$CP:$T/classes" -d "$T/testclasses" \
  fakes/Fakes.kt "${TESTS[@]}"

CLASSES=""
for f in "${TESTS[@]}"; do
  CLASSES="$CLASSES org.phioster.jarvis.$(echo "${f%.kt}" | tr '/' '.')"
done

java -cp "$CP:$T/classes:$T/testclasses:$KLIB/kotlin-stdlib.jar" \
  org.junit.runner.JUnitCore $CLASSES 2>&1 | tail -40
