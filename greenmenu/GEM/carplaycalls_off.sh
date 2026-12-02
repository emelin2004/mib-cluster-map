#!/bin/sh
# Green menu switch for CarPlay calls on the cockpit (scripts/menu_switch.sh;
# CarPlayCalls in ClusterMapWheelZoom.jar reads the line again within a few
# seconds).
. "`dirname "$0"`/common.sh"
sh "$PKG/lsd_jar.sh" loaded ClusterMapWheelZoom.jar ||
    echo "Note: the steering-wheel zoom jar is not loaded, so CarPlay calls stay stock. Install again (ClusterMap > 2) and reboot."
sh "$PKG/scripts/menu_switch.sh" CLUSTERMAP_CARPLAY_CALLS 0 now "CarPlay calls on the cockpit: OFF (stock)"
exit 0
