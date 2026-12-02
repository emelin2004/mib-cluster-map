#!/bin/bash
# CarPlayCalls (CarPlay calls on the AU57x cockpit's phone tab) against fakes
# (tests/carplaycalls_fakes): the OSGi services, the HMI models, the CarPlay
# DSI and a phone state machine with the stock K3663 target lists of the
# eight transitions it changes (shared arrays included).
#   on:    a ringing call fills 102 / 30135 / the cluster call status, gets
#          the call-screen targets on fresh arrays (the stock ones and the
#          SOS targets untouched) and fires 1361; Accept while ringing and
#          Hang up go to the iPhone as keys 13 / 14, microphone off to the
#          SSE; Accept while active and every key with no call go to stock;
#          the call's end, CarPlay going away and switching off mid-call all
#          put the stock arrays back.
#   log:   the call is logged, nothing changed.
#   0 / no line: not even subscribed.
# Then the menu: every ClusterMapCarPlayCalls entry names a script that
# exists, and the setting is one scripts/menu_switch.sh accepts.
#
#   tests/carplaycalls_logic_test.sh [ClusterMapWheelZoom.jar]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JAR=${1:-"$ROOT/build/ClusterMapWheelZoom.jar"}
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
mkdir -p "$T/fakes"
SRCS=()
while IFS= read -r -d '' f; do SRCS+=("$f"); done < <(find "$ROOT/tests/carplaycalls_fakes" \
    "$ROOT/java/wheelzoom/stubs/org" "$ROOT/java/wheelzoom/stubs/de/audi/atip/hmi/model" -name '*.java' -print0)
javac --release 8 -nowarn -cp "$JAR" -d "$T/fakes" "${SRCS[@]}" 2>/dev/null
fail=0
check() { # what, expected, got
    if [ "$2" = "$3" ]; then echo "ok    $1"; else echo "FAIL  $1: expected [$2], got [$3]"; fail=1; fi
}
run() { # conf text, on|quiet
    printf '%s' "$1" > "$T/conf"
    rm -f "$T/log"
    java -cp "$T/fakes:$JAR" -Dclustermap.carplaycalls.conf="$T/conf" -Dclustermap.carplaycalls.log="$T/log" \
        -Dclustermap.carplaycalls.off="$T/off" -Dclustermap.carplaycalls.delay=0 \
        carplaycallstest.Driver "$T/conf" "$2" > "$T/out"
}
line() { sed -n "s/^$1: //p" "$T/out"; }

run 'X=1
CLUSTERMAP_CARPLAY_CALLS=1
' on
check "subscribed to call state" "yes" "$(line subscribed)"
check "Accept with no call: stock" "stock 30007 typed;" "$(line 'accept with no call')"
check "ringing: name, 102, cluster status" "label 30135 'Anna'; label 30012 ''; label 30163 ''; label 30213 ''; choice 102 1; cluster call 6 1;" "$(line ringing)"
check "312 to the phone screens, own array" "257,257,257,257 own" "$(line '312 targets')"
check "313 / 382 too" "257,257,257,257 257,257,257,257" "$(line '313 382 targets')"
check "255: SOS kept, the rest to 265" "319,265,265,265,265,265,265,265,265,265,265" "$(line '255 targets')"
check "255 flags follow" "0,0,0,0,0,0,0,0,0,0,0" "$(line '255 flags')"
check "248 / 242" "259,319,259 277,277" "$(line '248 242 targets')"
check "stock arrays untouched" "407,333,257,333 319,285,308,307,316,313,265,258,327,305,285 278,277" "$(line 'stock arrays untouched')"
check "1361 fired" "1361" "$(line events)"
check "Accept while ringing: key 13" "key 13 0; key 13 1;" "$(line 'accept while ringing')"
check "active: number when no name" "label 30135 '+49 1'; label 30012 '+49 1'; label 30163 ''; label 30213 ''; choice 102 2; cluster call 3 1;" "$(line active)"
check "Accept while active: stock" "stock 30007 typed;" "$(line 'accept while active')"
check "microphone off" "sse mute 0; choice 30472 1; cluster mute 1;" "$(line mute)"
check "Hang up: key 14" "key 14 0; key 14 1;" "$(line 'hang up')"
check "call over: microphone on, all cleared" "sse mute 1; choice 30472 0; cluster mute 0; choice 102 0; cluster call 1 1; label 30135 ''; label 30012 ''; label 30163 ''; label 30213 '';" "$(line over)"
check "stock arrays back" "same arrays" "$(line restored)"
check "1361 fired again" "1361" "$(line 'events after')"
check "Hang up with no call: stock" "stock 30179 typed;" "$(line 'hang up with no call')"
check "dialing" "3 Bob" "$(line dialing)"
check "CarPlay gone mid-call: stock" "0 stock" "$(line 'CarPlay gone')"
check "switched off mid-call: stock" "0 stock" "$(line 'switched off')"
check "Hang up when off: stock" "stock 30179 typed;" "$(line 'hang up when off')"
[ "$fail" = 0 ] || { echo "--- log"; cat "$T/log"; echo "--- out"; cat "$T/out"; }

run 'CLUSTERMAP_CARPLAY_CALLS=log
' quiet
check "log: subscribed" "yes" "$(line subscribed)"
check "log: nothing changed" "(nothing)" "$(line changes)"
grep -q 'call state valid=1 \[status 3 dir 0\]' "$T/log" && echo "ok    log: call logged" || { echo "FAIL  log: call not logged"; fail=1; }
run '#CLUSTERMAP_CARPLAY_CALLS=1
' quiet
check "off by default: not subscribed" "no" "$(line subscribed)"
check "off: nothing changed" "(nothing)" "$(line changes)"

for s in `sed -n 's|.*"/fs/sda0/ClusterMap/GEM/\(carplaycalls_[a-z_]*\.sh\)".*|\1|p' "$ROOT/greenmenu/cluster-map.esd"`; do
    [ -f "$ROOT/greenmenu/GEM/$s" ] || { echo "FAIL  menu names $s, which does not exist"; fail=1; }
done
for v in 0 1 log; do
    grep -q "CLUSTERMAP_CARPLAY_CALLS=$v[|)]" "$ROOT/scripts/menu_switch.sh" || { echo "FAIL  menu_switch.sh refuses CLUSTERMAP_CARPLAY_CALLS=$v"; fail=1; }
done
[ "$fail" = 0 ] && echo "carplaycalls_logic_test: OK"
exit $fail
