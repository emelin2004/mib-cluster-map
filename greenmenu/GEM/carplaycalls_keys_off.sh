#!/bin/sh
# Green menu: dio_manager.json's HID keys for Accept / Hang up on the cockpit
# (scripts/carplay_call_keys.sh). Reboot afterwards.
. "`dirname "$0"`/common.sh"
sh "$PKG/scripts/carplay_call_keys.sh" off
exit 0
