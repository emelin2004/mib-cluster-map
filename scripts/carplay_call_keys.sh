#!/bin/sh
# CarPlay calls on the cockpit (CLUSTERMAP_CARPLAY_CALLS): Accept and Hang up
# on the cockpit are sent to the iPhone as the HID telephony keys Hook Switch
# and Drop. The unit passes those only where dio_manager.json's
# hid.descriptor says "hookSwitch":true and "drop":true; stock both are false
# (only "flash" is true). This switches those two words and nothing else.
#
#   carplay_call_keys.sh on       hookSwitch and drop true (backup first)
#   carplay_call_keys.sh off      the file as it was, from that backup
#   carplay_call_keys.sh status   the three values
# Reboot afterwards: dio_manager reads the file when it starts.
#
# Rule 14: everything checked and the backup made before the file is
# written. The backup stays on the unit next to the file (it survives a
# card swap) and is used by "off" and by the uninstall.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:$PATH
SYSTEM_MOUNT=${CLUSTERMAP_SYSTEM_MOUNT:-/mnt/system}
F=$SYSTEM_MOUNT/etc/eso/production/dio_manager.json
BAK=$F.clustermap.original
TMP=/tmp/dio_manager.json.clustermap.$$

value() { # key: true, false or ? from the first match
    v=`sed -n "s/.*\"$1\"[ 	]*:[ 	]*\([a-z]*\).*/\1/p" "$F" 2>/dev/null | sed -n '1p'`
    echo "${v:-?}"
}
lines() { awk 'END { print NR }' "$1" 2>/dev/null; }
size() { if [ -r "$1" ]; then wc -c < "$1" | sed 's/ //g'; fi; }
finish() { rm -f "$TMP"; mount -ur "$SYSTEM_MOUNT" 2>/dev/null; }

case "${1:-}" in
status)
    if [ ! -r "$F" ]; then echo "No dio_manager.json on this unit."; exit 1; fi
    echo "dio_manager.json HID keys: hookSwitch=`value hookSwitch` drop=`value drop` flash=`value flash`"
    if [ -r "$BAK" ]; then echo "  changed by this package (backup $BAK)"; fi
    ;;
on)
    [ -r "$F" ] || { echo "No dio_manager.json on this unit. Nothing changed."; exit 1; }
    if [ "`value hookSwitch`" = true ] && [ "`value drop`" = true ]; then
        echo "HID keys for CarPlay calls: already on. Nothing changed."; exit 3
    fi
    n1=`grep -c '"hookSwitch":false' "$F"`; n2=`grep -c '"drop":false' "$F"`
    if [ "$n1" != 1 ] || [ "$n2" != 1 ]; then
        echo "dio_manager.json is not laid out as expected (hookSwitch $n1, drop $n2 matches). Nothing changed."; exit 1
    fi
    sed -e 's/"hookSwitch":false/"hookSwitch":true/' -e 's/"drop":false/"drop":true/' "$F" > "$TMP" 2>/dev/null
    if [ "`lines "$TMP"`" != "`lines "$F"`" ] || [ "`grep -c '"hookSwitch":true' "$TMP"`" != 1 ] ||
       [ "`grep -c '"drop":true' "$TMP"`" != 1 ] ||
       [ "`sed -e 's/"hookSwitch":true/"hookSwitch":false/' -e 's/"drop":true/"drop":false/' "$TMP"`" != "`cat "$F"`" ]; then
        rm -f "$TMP"; echo "The edited copy does not look right. Nothing changed."; exit 1
    fi
    trap finish EXIT
    mount -uw "$SYSTEM_MOUNT" 2>/dev/null || { echo "Cannot make $SYSTEM_MOUNT writable. Nothing changed."; exit 1; }
    if [ ! -r "$BAK" ]; then
        if ! cp "$F" "$BAK" 2>/dev/null || [ "`size "$BAK"`" != "`size "$F"`" ]; then
            rm -f "$BAK" 2>/dev/null; echo "Could not back up dio_manager.json. Nothing changed."; exit 1
        fi
        echo "Backed up: $BAK"
    fi
    if ! cp "$TMP" "$F" 2>/dev/null || [ "`size "$F"`" != "`size "$TMP"`" ]; then
        cp "$BAK" "$F" 2>/dev/null
        echo "Writing dio_manager.json failed; the backup was put back."; exit 1
    fi
    echo "HID keys for CarPlay calls: on (hookSwitch=`value hookSwitch` drop=`value drop`). Reboot the MMI."
    ;;
off)
    if [ ! -r "$BAK" ]; then echo "HID keys for CarPlay calls: not changed by this package. Nothing to put back."; exit 3; fi
    trap finish EXIT
    mount -uw "$SYSTEM_MOUNT" 2>/dev/null || { echo "Cannot make $SYSTEM_MOUNT writable. Nothing changed."; exit 1; }
    if ! cp "$BAK" "$F" 2>/dev/null || [ "`size "$F"`" != "`size "$BAK"`" ]; then
        echo "Putting dio_manager.json back failed. The backup is still at $BAK."; exit 1
    fi
    rm -f "$BAK"
    echo "HID keys for CarPlay calls: stock again (hookSwitch=`value hookSwitch` drop=`value drop`). Reboot the MMI."
    ;;
*)
    echo "usage: $0 on|off|status" >&2; exit 2 ;;
esac
exit 0
