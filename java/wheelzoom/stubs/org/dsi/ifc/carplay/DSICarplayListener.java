package org.dsi.ifc.carplay;

import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.global.ResourceLocator;

/* Compile-time stand-in for the stock interface (lsd.jxe, DSICarplay 2.11.9);
 * not packaged. Every method of the stock interface, so a listener built
 * against it implements them all. */
public interface DSICarplayListener extends DSIListener {
    void updateMode(Resource[] resources, AppState[] states, int valid);

    void responseModeChange(Resource[] resources, AppState[] states, int valid);

    void requestBTDeactivation(String address, int valid);

    void updateDeviceInfo(DeviceInfo info, int valid);

    void updateCallState(CallState[] calls, int valid);

    void updateTelephonyState(TelephonyState state, int valid);

    void updateNowPlayingData(TrackData data, int valid);

    void updatePlaybackState(PlaybackInfo info, int valid);

    void updatePlayposition(int position, int valid);

    void updateCoverArtUrl(ResourceLocator url, int valid);

    void updateTextInputState(int state, int valid);

    void duckAudio(int ms, double volume);

    void unduckAudio(int ms);

    void oemAppSelected();

    void updateMainAudioType(int type, int valid);
}
