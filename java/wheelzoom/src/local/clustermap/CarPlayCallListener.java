package local.clustermap;

import org.dsi.ifc.carplay.AppState;
import org.dsi.ifc.carplay.CallState;
import org.dsi.ifc.carplay.DSICarplayListener;
import org.dsi.ifc.carplay.DeviceInfo;
import org.dsi.ifc.carplay.PlaybackInfo;
import org.dsi.ifc.carplay.Resource;
import org.dsi.ifc.carplay.TelephonyState;
import org.dsi.ifc.carplay.TrackData;
import org.dsi.ifc.global.ResourceLocator;

/**
 * mib-cluster-map's own listener on the DSICarplay service, for attribute 8
 * (call state) only: CarPlayCalls subscribes it with
 * DSIBase.setNotification(new int[] {8}, this). The stock terminal-mode
 * listener is not touched; it never subscribes attribute 8. Every other
 * method of the interface is empty.
 */
final class CarPlayCallListener implements DSICarplayListener {
    public void updateCallState(CallState[] calls, int valid) {
        try {
            CarPlayCalls.onCallState(calls, valid);
        } catch (Throwable t) {
            // never throw into the DSI's dispatcher
        }
    }

    public void asyncException(int code, String text, int requestType) {
    }

    public void updateMode(Resource[] resources, AppState[] states, int valid) {
    }

    public void responseModeChange(Resource[] resources, AppState[] states, int valid) {
    }

    public void requestBTDeactivation(String address, int valid) {
    }

    public void updateDeviceInfo(DeviceInfo info, int valid) {
    }

    public void updateTelephonyState(TelephonyState state, int valid) {
    }

    public void updateNowPlayingData(TrackData data, int valid) {
    }

    public void updatePlaybackState(PlaybackInfo info, int valid) {
    }

    public void updatePlayposition(int position, int valid) {
    }

    public void updateCoverArtUrl(ResourceLocator url, int valid) {
    }

    public void updateTextInputState(int state, int valid) {
    }

    public void duckAudio(int ms, double volume) {
    }

    public void unduckAudio(int ms) {
    }

    public void oemAppSelected() {
    }

    public void updateMainAudioType(int type, int valid) {
    }
}
