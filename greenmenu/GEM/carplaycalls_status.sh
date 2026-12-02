#!/bin/sh
# Green menu: CarPlay calls on the cockpit, its HID keys and the last log lines.
. "`dirname "$0"`/common.sh"
CONF=/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.conf
MODE=`sed -n 's/^CLUSTERMAP_CARPLAY_CALLS=\([^ 	]*\).*/\1/p' "$CONF" 2>/dev/null | sed -n '1p'`
if sh "$PKG/lsd_jar.sh" loaded ClusterMapWheelZoom.jar; then
    echo "Steering-wheel zoom jar: loaded (it carries the CarPlay calls)"
else
    echo "Steering-wheel zoom jar: not loaded; CarPlay calls need it (AU57x K3663)."
fi
case "$MODE" in
    1) echo "CarPlay calls on the cockpit: ON" ;;
    log) echo "CarPlay calls: log only (the cockpit as stock)" ;;
    *) echo "CarPlay calls on the cockpit: OFF" ;;
esac
sh "$PKG/scripts/carplay_call_keys.sh" status
[ -f /tmp/clustermap-carplaycalls-off ] && echo "  /tmp/clustermap-carplaycalls-off is there: stock until a reboot"
if [ -r /tmp/clustermap-carplaycalls.log ]; then
    echo "Last lines of /tmp/clustermap-carplaycalls.log:"
    tail -8 /tmp/clustermap-carplaycalls.log | sed 's/^/  /'
else
    echo "No CarPlay calls log yet (it starts about 20 s after the centre screen, once ON)."
fi
exit 0
