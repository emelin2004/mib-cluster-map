package carplaycallstest;

import java.io.FileOutputStream;

import de.audi.tghu.combi.sm.CombiD4STPhoneSMM;
import org.dsi.ifc.carplay.CallState;
import org.dsi.ifc.carplay.DSICarplayListener;

/* Drives CarPlayCalls against the fakes and prints one line per check:
 *   name: what happened
 * tests/carplaycalls_logic_test.sh compares the lines.
 * args: conf file, then "on" (a call through) or "quiet" (no call). */
public final class Driver {
    static Fakes.Framework fw;
    static Fakes.Carplay carplay;
    static CombiD4STPhoneSMM smm;

    public static void main(String[] a) throws Exception {
        fw = new Fakes.Framework();
        carplay = new Fakes.Carplay();
        smm = new CombiD4STPhoneSMM();
        fw.bc.services.put("org.dsi.ifc.carplay.DSICarplay", carplay);
        fw.bc.services.put("de.audi.atip.interapp.combi.ddp2.CombiService", new Fakes.Combi());
        fw.bc.services.put("de.audi.atip.interapp.audio.ATIPAudioService", new Fakes.Audio());
        fw.bc.services.put("de.audi.atip.statemachine.SMModule", smm);
        de.audi.tghu.navi.app.Navigation.fw = fw;
        int[] stock312 = smm.targets(312), stock255 = smm.targets(255), stock242 = smm.targets(242);

        local.clustermap.CarPlayCalls.start();
        Thread.sleep(1500);
        out("subscribed", carplay.listener == null ? "no" : "yes");
        take();
        if (a.length > 1 && a[1].equals("quiet")) {
            if (carplay.listener != null) {
                call(1, 3, 0, "Anna", "+49 1");
                Thread.sleep(800);
            }
            out("changes", take());
            return;
        }
        DSICarplayListener l = (DSICarplayListener) carplay.listener;

        // A button before any call: stock.
        fw.hmi.getButtonModel(30007).type();
        out("accept with no call", take());

        call(1, 3, 0, "Anna", "+49 1"); // ringing
        Thread.sleep(800);
        out("ringing", take());
        out("102", String.valueOf(fw.sys.callState.value));
        out("312 targets", list(smm.targets(312)) + (smm.targets(313) == smm.targets(312) ? " shared" : " own"));
        out("313 382 targets", list(smm.targets(313)) + " " + list(smm.targets(382)));
        out("255 targets", list(smm.targets(255)));
        out("255 flags", list(smm.flags(255)));
        out("248 242 targets", list(smm.targets(248)) + " " + list(smm.targets(242)));
        out("stock arrays untouched", list(stock312) + " " + list(stock255) + " " + list(stock242));
        out("events", list(smm.events));
        smm.events.removeAllElements();

        fw.hmi.getButtonModel(30007).type();
        Thread.sleep(400);
        out("accept while ringing", take());

        call(1, 1, 0, "", "+49 1"); // active, number only
        Thread.sleep(800);
        out("active", take());
        fw.hmi.getButtonModel(30007).type();
        Thread.sleep(400);
        out("accept while active", take());
        fw.hmi.getButtonModel(30520).type();
        Thread.sleep(300);
        out("mute", take());
        fw.hmi.getButtonModel(30179).type();
        Thread.sleep(400);
        out("hang up", take());

        call(1, 0, 0, "", ""); // over
        Thread.sleep(800);
        out("over", take());
        out("restored", (smm.targets(312) == stock312 && smm.targets(313) == stock312 && smm.targets(382) == stock312
                && smm.targets(255) == stock255 && smm.targets(258) == stock255 && smm.targets(242) == stock242) ? "same arrays" : "NOT");
        out("events after", list(smm.events));
        fw.hmi.getButtonModel(30179).type();
        out("hang up with no call", take());

        // A call, then CarPlay goes away without a last update.
        call(1, 3, 1, "Bob", ""); // dialing
        Thread.sleep(800);
        out("dialing", String.valueOf(fw.sys.callState.value) + " " + ((Fakes.Label) fw.hmi.getLabelModel(30163)).text);
        take();
        fw.sys.smartphone.value = 2;
        Thread.sleep(3500);
        out("CarPlay gone", String.valueOf(fw.sys.callState.value) + " " + (smm.targets(312) == stock312 ? "stock" : "NOT"));
        take();

        // Switched off in the settings during a call: stock again.
        fw.sys.smartphone.value = 1;
        call(1, 1, 0, "Anna", "");
        Thread.sleep(800);
        take();
        FileOutputStream o = new FileOutputStream(a[0]);
        o.write("CLUSTERMAP_CARPLAY_CALLS=0\n".getBytes());
        o.close();
        Thread.sleep(4500);
        out("switched off", String.valueOf(fw.sys.callState.value) + " " + (smm.targets(312) == stock312 ? "stock" : "NOT"));
        take();
        fw.hmi.getButtonModel(30179).type();
        out("hang up when off", take());
    }

    static void call(int valid, int status, int dir, String name, String number) {
        CallState c = new CallState();
        c.status = status;
        c.direction = dir;
        c.callerName = name;
        c.phoneNumber = number;
        ((DSICarplayListener) carplay.listener).updateCallState(new CallState[] {c}, valid);
    }

    static String take() {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < Fakes.calls.size(); i++) {
            b.append(Fakes.calls.elementAt(i)).append("; ");
        }
        Fakes.calls.removeAllElements();
        return b.length() == 0 ? "(nothing)" : b.toString().trim();
    }

    static String list(int[] x) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < x.length; i++) b.append(i == 0 ? "" : ",").append(x[i]);
        return b.toString();
    }

    static String list(java.util.Vector v) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < v.size(); i++) b.append(i == 0 ? "" : ",").append(v.elementAt(i));
        return b.toString();
    }

    static void out(String k, String v) {
        System.out.println(k + ": " + v);
    }
}
