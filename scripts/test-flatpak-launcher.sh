#!/usr/bin/env bash
# DEB-8301 / DEB-9164 FR-R333-9 — flatpak/ravilo starts the JVM itself (jpackage's bin/Ravilo forks a child that aborts at
# every launch, and the desktop reports a crash whatever the core limit is): the runtime's own `java`, the JVM options,
# the classpath and the main class from lib/app/Ravilo.cfg, then every argument the viewer gave, as given. It never runs
# bin/Ravilo, and leaves the core limit alone.
set -uo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
fail=0
check() { if ! eval "$2"; then echo "FAIL: $1"; fail=1; fi; }

app=$tmp/app
mkdir -p "$app/bin" "$app/lib/app" "$app/lib/runtime/bin"
cat >"$app/lib/app/Ravilo.cfg" <<'C'
[Application]
app.classpath=$APPDIR/ravilo-desktop.jar
app.mainclass=dev.jellystructure.ravilo.desktop.MainKt
app.classpath=$APPDIR/kotlin-stdlib.jar

[JavaOptions]
java-options=-Dcompose.application.resources.dir=$APPDIR/resources
java-options=-Xmx1g
java-options=-Dskiko.library.path=$APPDIR
C
# The stub `java` prints what it was started with, one argument per line, and the core limit it inherited.
cat >"$app/lib/runtime/bin/java" <<'S'
#!/bin/sh
echo "soft=$(ulimit -S -c)"
for a in "$@"; do echo "arg:$a"; done
S
printf '#!/bin/sh\necho RAN-JPACKAGE-LAUNCHER\n' >"$app/bin/Ravilo"
chmod +x "$app/lib/runtime/bin/java" "$app/bin/Ravilo"

grep -q '^exec "\$root/lib/runtime/bin/java" "\$@"$' flatpak/ravilo || { echo "FAIL: flatpak/ravilo no longer execs the runtime's java with \"\$@\""; exit 1; }
grep -q '^root=/app/ravilo$' flatpak/ravilo || { echo "FAIL: flatpak/ravilo no longer roots at /app/ravilo"; exit 1; }
sed "s#^root=/app/ravilo#root=$app#" flatpak/ravilo >"$tmp/ravilo"

# A desktop session's soft limit, so a launcher that changed it would show.
out=$( (ulimit -S -c unlimited 2>/dev/null; sh "$tmp/ravilo" "a b" --mpv-bench) 2>&1 )
want=$(printf 'arg:%s\n' \
  "-Dcompose.application.resources.dir=$app/lib/app/resources" -Xmx1g "-Dskiko.library.path=$app/lib/app" \
  -cp "$app/lib/app/ravilo-desktop.jar:$app/lib/app/kotlin-stdlib.jar" dev.jellystructure.ravilo.desktop.MainKt "a b" --mpv-bench)
check "java gets the options, classpath, main class and the viewer's arguments, in that order" '[ "$(grep ^arg: <<<"$out")" = "$want" ]'
check "jpackage's own launcher is not run" '! grep -q RAN-JPACKAGE-LAUNCHER <<<"$out"'
check "the core limit is left as the session had it" 'grep -q "^soft=unlimited" <<<"$out"'

out=$( (sh "$tmp/ravilo") 2>&1 )
check "no arguments is just the JVM's part" '[ "$(grep -c ^arg: <<<"$out")" = 6 ] && grep -q "^arg:dev.jellystructure.ravilo.desktop.MainKt$" <<<"$out"'

grep -q 'install -Dm755 /usr/lib/sdk/openjdk21/jvm/openjdk-21/bin/java /app/ravilo/lib/runtime/bin/java' flatpak/net.jebster.Ravilo.yml \
  || { echo "FAIL: the manifest no longer installs the runtime's java where flatpak/ravilo execs it"; fail=1; }

[ "$fail" = 0 ] && echo "test-flatpak-launcher: ok"
exit "$fail"
