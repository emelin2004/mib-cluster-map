package local.clustermap;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.dsi.ifc.carplay.CallState;

/**
 * mib-cluster-map: CarPlay calls on the cockpit's own phone screen, on the
 * AU57x (A6/A7 C7.5, MHI2_ER_AU57x_K3663, DDP2 cockpit, lsd.jxe 44688282
 * bytes). With a CarPlay iPhone the stock cockpit phone tab shows "not
 * connected" during a call: the cockpit phone screens follow only the
 * Bluetooth phone app.
 *
 * During a CarPlay call this does what the Bluetooth phone app does for its
 * own calls, with the stock models and services only:
 *   - the call list comes from DSICarplay attribute 8 (call state), which the
 *     stock terminal-mode code never subscribes: CarPlayCallListener is
 *     added to the DSICarplay service with DSIBase.setNotification;
 *   - name or number in labels 30135 / 30012 / 30163 / 30213, the call state
 *     in system choice 102 (1 ringing, 2 active, 3 dialing, 5 held) and
 *     CombiService.updateCallStatus, as PhoneKombiServiceHandler sends it for
 *     a Bluetooth call (the cockpit switches to its phone tab);
 *   - the cockpit phone state machine (CombiD4STPhoneSMM) is led to the call
 *     screens instead of "not connected": its guards are stock and still
 *     checked, only where eight of its transitions lead changes while the
 *     call lasts (Retarget). The SOS guards keep their own targets;
 *   - Accept / Hang up chosen with the roller (button models 30007 / 30179)
 *     go to the iPhone as DSICarplay.postButtonEvent 13 / 14 (Hook Switch /
 *     Drop: dio_manager.json's hid.descriptor must allow them, green menu
 *     ClusterMapCarPlayCalls > HID keys), microphone off / on (30520 / 30517)
 *     to the unit's microphone processing as the Bluetooth mute does.
 * With no CarPlay call, everything is stock: the buttons' stock listeners get
 * every event, the targets are the stock ones.
 *
 * Settings: the unit's gal_dualscreen.conf, read again when it changes.
 *   CLUSTERMAP_CARPLAY_CALLS=1    on
 *   CLUSTERMAP_CARPLAY_CALLS=log  only the call list logged, nothing changed
 *   0 or no line                  off (the default)
 * touch /tmp/clustermap-carplaycalls-off: back to stock until the next boot.
 * Log: /tmp/clustermap-carplaycalls.log. Made from the CPKOMBICALL mod,
 * which runs on an A6 C7.5 K3663_1 (MU1425) with an iPhone; that mod patched
 * two stock classes, this changes none.
 * Stock classes are reached by reflection, except the DSI listener interface
 * and CallState (compile-time stubs). Java 1.2 class library and language.
 */
public final class CarPlayCalls implements Runnable {
    /* Models, buttons, events (K3663 lsd.jxe). */
    static final int M_CALLSTATE = 102;      // SystemModelBank.KOMBI_CALLSTATE_CHOICE
    static final int M_SMARTPHONE = 1122;    // ACTIVE_SMARTPHONE_DEVICE_CHOICE, 1 = CarPlay
    static final int M_NAME = 30135;         // COMBI_INCOMING_NAME_NUMBER_LABEL
    static final int M_ACTIVE_NAME = 30012, M_DIALING_NAME = 30163, M_HOLD_NAME = 30213;
    static final int M_MUTE = 30472;         // cockpit mute choice, 1 = muted
    static final int B_ACCEPT = 30007, B_HANGUP = 30179, B_MUTE = 30520, B_UNMUTE = 30517;
    static final int EV_REEVALUATE = 1361;   // CombiD4STPhoneSMM root trigger

    /* Model 102 values (CombiD4STPhoneSMM transition 307). */
    static final int K_NONE = 0, K_INCOMING = 1, K_ACTIVE = 2, K_DIALING = 3, K_HELD = 5;
    /* CombiService.updateCallStatus (PhoneKombiServiceHandler.callStateMapper). */
    static final int DDP_NONE = 1, DDP_HELD = 2, DDP_ACTIVE = 3, DDP_DIALING = 5, DDP_INCOMING = 6, DDP_NORMAL = 1;
    /* DSISSE mic mute state. */
    static final int SSE_MUTE_ON = 0, SSE_MUTE_OFF = 1;
    /* DSICarplay: attribute 8, buttons 13 accept / 14 end, pressed 0 / released 1. */
    static final int ATTR_CALLSTATE = 8, KEY_ACCEPT = 13, KEY_END = 14;
    /* CallState status / direction. */
    static final int ST_ACTIVE = 1, ST_HOLDING = 2, ST_CONNECTING = 3, DIR_INCOMING = 0;

    static final String SVC_CARPLAY = "org.dsi.ifc.carplay.DSICarplay";
    static final String SVC_COMBI = "de.audi.atip.interapp.combi.ddp2.CombiService";
    static final String SVC_AUDIO = "de.audi.atip.interapp.audio.ATIPAudioService";
    static final String SVC_SMM = "de.audi.atip.statemachine.SMModule";
    static final String PHONE_SMM = "de.audi.tghu.combi.sm.CombiD4STPhoneSMM";

    static final String KEY = "CLUSTERMAP_CARPLAY_CALLS=";
    /* The properties are for tests/carplaycalls_logic_test.sh only. */
    private static final String CONF = System.getProperty("clustermap.carplaycalls.conf",
            "/mnt/app/eso/lib/gal_dualscreen/gal_dualscreen.conf");
    private static final String OFF = System.getProperty("clustermap.carplaycalls.off",
            "/tmp/clustermap-carplaycalls-off");
    private static final String LOG = System.getProperty("clustermap.carplaycalls.log",
            "/tmp/clustermap-carplaycalls.log");
    private static final int LOG_MAX = 65536;

    static final int OFF_MODE = 0, LOG_MODE = 1, ON_MODE = 2;
    private static final Class[] NONE = new Class[0];
    private static final Object[] NO_ARGS = new Object[0];

    private static final Object LOCK = new Object();
    private static Thread worker;
    private static volatile int mode = OFF_MODE;
    private static long confStamp = -1;

    /* The latest call list, from the DSI thread to the worker. */
    private static CallState[] pending;
    private static int pendingValid;
    private static boolean dirty;

    /* Read by the buttons on the HMI thread. */
    static volatile int shown = K_NONE;
    static volatile boolean muted;

    private static Object carplay;           // the DSICarplay service we listen on
    private static CarPlayCallListener listener;
    private static Retarget retarget;        // set while a call is shown
    private static int goneCount;

    private CarPlayCalls() {
    }

    /** From the wheel-zoom timer's constructor; only the first call counts. */
    public static void start() {
        try {
            synchronized (LOCK) {
                if (worker != null) {
                    return;
                }
                worker = new Thread(new CarPlayCalls(), "ClusterMapCarPlayCalls");
                worker.setDaemon(true);
                worker.start();
            }
        } catch (Throwable t) {
            note("start failed: ", t);
        }
    }

    public void run() {
        try {
            Thread.sleep(Long.parseLong(System.getProperty("clustermap.carplaycalls.delay", "20000")));
        } catch (Throwable ignored) {
        }
        long lastLook = 0;
        while (true) {
            try {
                long now = System.currentTimeMillis();
                if (now - lastLook >= 3000L) {
                    lastLook = now;
                    reload();
                    if (mode != OFF_MODE) {
                        subscribe();
                    }
                }
                CallState[] calls = null;
                int valid = 0;
                boolean work = false;
                synchronized (LOCK) {
                    if (!dirty) {
                        LOCK.wait(1000L);
                    }
                    if (dirty) {
                        dirty = false;
                        calls = pending;
                        valid = pendingValid;
                        work = true;
                    }
                }
                if (work) {
                    apply(calls, valid);
                } else if (shown != K_NONE && (!active() || carplayGone())) {
                    log("call shown but switched off or CarPlay gone: cockpit back to stock");
                    apply(null, 0);
                }
            } catch (Throwable t) {
                note("round failed: ", t);
                try {
                    Thread.sleep(5000L);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    static boolean active() {
        return mode == ON_MODE && !new File(OFF).exists();
    }

    /* ---- the call list ---------------------------------------------------- */

    /** From CarPlayCallListener, on the DSI's thread: logged and handed over. */
    static void onCallState(CallState[] calls, int valid) {
        if (mode == OFF_MODE) {
            return;
        }
        StringBuffer s = new StringBuffer(160).append("call state valid=").append(valid);
        if (calls == null) {
            s.append(" none");
        } else {
            for (int i = 0; i < calls.length; i++) {
                CallState c = calls[i];
                if (c != null) {
                    s.append(" [status ").append(c.status).append(" dir ").append(c.direction).append(']');
                }
            }
        }
        log(s.toString());
        synchronized (LOCK) {
            pending = calls;
            pendingValid = valid;
            dirty = true;
            LOCK.notifyAll();
        }
    }

    /* CallState -> model 102. A ringing call is Connecting + Incoming (seen in the car). */
    static int kombiValue(int status, int direction) {
        switch (status) {
            case ST_ACTIVE:
                return K_ACTIVE;
            case ST_HOLDING:
                return K_HELD;
            case ST_CONNECTING:
                return direction == DIR_INCOMING ? K_INCOMING : K_DIALING;
            default:
                return K_NONE;
        }
    }

    /* The call the cockpit shows: active before ringing before dialing before held. */
    static int best(int[] values) {
        int best = -1, bestRank = 0;
        for (int i = 0; i < values.length; i++) {
            int k = values[i];
            int rank = k == K_ACTIVE ? 4 : k == K_INCOMING ? 3 : k == K_DIALING ? 2 : k == K_HELD ? 1 : 0;
            if (rank > bestRank) {
                bestRank = rank;
                best = i;
            }
        }
        return best;
    }

    static int ddpValue(int k) {
        return k == K_INCOMING ? DDP_INCOMING : k == K_ACTIVE ? DDP_ACTIVE : k == K_DIALING ? DDP_DIALING
                : k == K_HELD ? DDP_HELD : DDP_NONE;
    }

    private static void apply(CallState[] calls, int valid) {
        int want = K_NONE;
        String name = "", number = "";
        if (active() && valid == 1 && calls != null) {
            int[] values = new int[calls.length];
            for (int i = 0; i < calls.length; i++) {
                values[i] = calls[i] == null ? K_NONE : kombiValue(calls[i].status, calls[i].direction);
            }
            int b = best(values);
            if (b >= 0) {
                want = values[b];
                name = calls[b].callerName == null ? "" : calls[b].callerName;
                number = calls[b].phoneNumber == null ? "" : calls[b].phoneNumber;
            }
        }
        int was = shown;
        if (want != K_NONE) {
            if (was == K_NONE) {
                wrapButtons();
                goneCount = 0;
            }
            setNames(want, name.length() > 0 ? name : number);
            setChoice(true, M_CALLSTATE, want);
            if (want != was) {
                combiCall(ddpValue(want));
            }
            shown = want;
            if (was == K_NONE) {
                Object smm = phoneSMM();
                retarget = smm == null ? null : Retarget.apply(smm);
                if (smm != null) {
                    fire(smm);
                }
            }
            log(new StringBuffer(48).append("cockpit call state ").append(was).append(" -> ").append(want).toString());
        } else if (was != K_NONE) {
            if (muted) {
                mute(false);
            }
            setChoice(true, M_CALLSTATE, K_NONE);
            combiCall(DDP_NONE);
            setNames(K_NONE, "");
            shown = K_NONE;
            Retarget r = retarget;
            retarget = null;
            if (r != null) {
                r.restore();
                fire(r.smm);
            }
            log(new StringBuffer(48).append("cockpit call state ").append(was).append(" -> 0 (call over)").toString());
        }
    }

    /* The cockpit call screens' name labels (CombiScreenFactory, K3663):
     * ringing 30135; active 30012 + 30135; dialing 30163; held 30213 + 30135. */
    private static void setNames(int k, String text) {
        setLabel(M_NAME, text);
        setLabel(M_ACTIVE_NAME, k == K_ACTIVE ? text : "");
        setLabel(M_DIALING_NAME, k == K_DIALING ? text : "");
        setLabel(M_HOLD_NAME, k == K_HELD ? text : "");
    }

    /* Two rounds without CarPlay (1122 != 1): gone, e.g. the cable pulled mid-call. */
    private static boolean carplayGone() {
        try {
            Object m = sysChoice(M_SMARTPHONE);
            int v = m == null ? 1 : intOf(call(m, "getValue"));
            goneCount = v == 1 ? 0 : goneCount + 1;
            return goneCount >= 2;
        } catch (Throwable t) {
            return false;
        }
    }

    /* ---- DSICarplay --------------------------------------------------------- */

    /* Our listener on the DSICarplay service, again whenever the service is a new one. */
    private static void subscribe() {
        try {
            Object s = service(SVC_CARPLAY);
            if (s == null || s == carplay) {
                return;
            }
            if (listener == null) {
                listener = new CarPlayCallListener();
            }
            call(s, "setNotification", new Class[] {Class.forName("[I"), Class.forName("org.dsi.ifc.base.DSIListener")},
                    new Object[] {new int[] {ATTR_CALLSTATE}, listener});
            carplay = s;
            log(new StringBuffer(96).append("listening to CarPlay call state on ").append(s.getClass().getName()).toString());
        } catch (Throwable t) {
            note("CarPlay call state not subscribed: ", t);
        }
    }

    /** One press and release of a DSICarplay button, off the HMI thread. */
    static void send(final int key) {
        final Object s = carplay;
        if (s == null) {
            log("no CarPlay service: key not sent");
            return;
        }
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    Class[] ii = new Class[] {Integer.TYPE, Integer.TYPE};
                    call(s, "postButtonEvent", ii, new Object[] {new Integer(key), new Integer(0)});
                    Thread.sleep(120L);
                    call(s, "postButtonEvent", ii, new Object[] {new Integer(key), new Integer(1)});
                    log(new StringBuffer(32).append("sent CarPlay key ").append(key).toString());
                } catch (Throwable e) {
                    note("CarPlay key not sent: ", e);
                }
            }
        }, "ClusterMapCarPlayCallKey");
        t.setDaemon(true);
        t.start();
    }

    /* ---- the cockpit -------------------------------------------------------- */

    private static void wrapButtons() {
        wrap(B_ACCEPT, CarPlayCallButton.ACCEPT);
        wrap(B_HANGUP, CarPlayCallButton.HANGUP);
        wrap(B_MUTE, CarPlayCallButton.MUTE);
        wrap(B_UNMUTE, CarPlayCallButton.UNMUTE);
    }

    /* Our listener in front of the stock one; the stock one gets everything
     * while no CarPlay call is shown. Once per button model. */
    private static void wrap(int id, int kind) {
        try {
            Object m = hmiModel("getButtonModel", id);
            if (m == null) {
                log(new StringBuffer(48).append("button ").append(id).append(": no model").toString());
                return;
            }
            Object holder = m;
            Field f = field(holder.getClass(), "buttonListener");
            if (f == null) {
                Field inner = field(m.getClass(), "buttonModel");
                holder = inner == null ? null : inner.get(m);
                f = holder == null ? null : field(holder.getClass(), "buttonListener");
            }
            if (f == null) {
                log(new StringBuffer(64).append("button ").append(id).append(": stock listener not found, left as it is").toString());
                return;
            }
            Object stock = f.get(holder);
            if (stock instanceof CarPlayCallButton) {
                return;
            }
            call(m, "setButtonListener", new Class[] {Class.forName("de.audi.atip.hmi.model.ButtonListener")},
                    new Object[] {new CarPlayCallButton(id, kind, (de.audi.atip.hmi.model.ButtonListener) stock)});
            log(new StringBuffer(64).append("button ").append(id).append(": listening").toString());
        } catch (Throwable t) {
            note(new StringBuffer(24).append("button ").append(id).append(": ").toString(), t);
        }
    }

    /* The cluster's call status over DDP2, as for a Bluetooth call. */
    private static void combiCall(int v) {
        try {
            Object s = service(SVC_COMBI);
            if (s == null) {
                log("no CombiService: cockpit call status not sent");
                return;
            }
            call(s, "updateCallStatus", new Class[] {Integer.TYPE, Integer.TYPE},
                    new Object[] {new Integer(v), new Integer(DDP_NORMAL)});
        } catch (Throwable t) {
            note("updateCallStatus failed: ", t);
        }
    }

    /* Microphone off / on in the unit's microphone processing (SSE), where the
     * Bluetooth mute ends up; the iPhone has no CarPlay mute command. */
    static void mute(boolean on) {
        try {
            Object a = service(SVC_AUDIO);
            if (a == null) {
                log("no ATIPAudioService: microphone left as it is");
                return;
            }
            call(a, "setSSEMicMuteState", new Class[] {Integer.TYPE}, new Object[] {new Integer(on ? SSE_MUTE_ON : SSE_MUTE_OFF)});
            muted = on;
            log(on ? "microphone off" : "microphone on");
        } catch (Throwable t) {
            note("microphone not switched: ", t);
            return;
        }
        setChoice(false, M_MUTE, on ? 1 : 0);
        try {
            Object s = service(SVC_COMBI);
            if (s != null) {
                call(s, "updateMicMuteState", new Class[] {Integer.TYPE}, new Object[] {new Integer(on ? 1 : 0)});
            }
        } catch (Throwable t) {
            note("updateMicMuteState failed: ", t);
        }
    }

    private static void fire(Object smm) {
        try {
            call(smm, "fireEvent", new Class[] {Integer.TYPE}, new Object[] {new Integer(EV_REEVALUATE)});
        } catch (Throwable t) {
            note("event 1361 not fired: ", t);
        }
    }

    /* The cockpit phone state machine: an OSGi service like every SMM. */
    private static Object phoneSMM() {
        try {
            Object bc = bundleContext();
            Object[] refs = (Object[]) call(bc, "getServiceReferences", new Class[] {Class.forName("java.lang.String"),
                    Class.forName("java.lang.String")}, new Object[] {SVC_SMM, null});
            for (int i = 0; refs != null && i < refs.length; i++) {
                Object s = call(bc, "getService", new Class[] {Class.forName("org.osgi.framework.ServiceReference")},
                        new Object[] {refs[i]});
                if (s != null && s.getClass().getName().equals(PHONE_SMM)) {
                    return s;
                }
            }
            log("no cockpit phone state machine: the phone tab stays as it is");
        } catch (Throwable t) {
            note("cockpit phone state machine not found: ", t);
        }
        return null;
    }

    /* ---- the stock framework ----------------------------------------------- */

    private static Object framework() throws Exception {
        return Class.forName("de.audi.tghu.navi.app.Navigation").getMethod("getFramework", NONE).invoke(null, NO_ARGS);
    }

    private static Object bundleContext() throws Exception {
        return call(framework(), "getBundleCxt");
    }

    private static Object service(String name) {
        try {
            Object bc = bundleContext();
            Object r = call(bc, "getServiceReference", new Class[] {Class.forName("java.lang.String")}, new Object[] {name});
            return r == null ? null : call(bc, "getService",
                    new Class[] {Class.forName("org.osgi.framework.ServiceReference")}, new Object[] {r});
        } catch (Throwable t) {
            note(new StringBuffer(48).append("service ").append(name).append(": ").toString(), t);
            return null;
        }
    }

    private static Object hmiModel(String getter, int id) throws Exception {
        Object h = call(framework(), "getHmiServiceApp");
        return h == null ? null : call(h, getter, new Class[] {Integer.TYPE}, new Object[] {new Integer(id)});
    }

    private static Object sysChoice(int id) throws Exception {
        Object s = call(framework(), "getSysApp");
        return s == null ? null : call(s, "getChoiceModelApp", new Class[] {Integer.TYPE}, new Object[] {new Integer(id)});
    }

    private static void setChoice(boolean system, int id, int value) {
        try {
            Object m = system ? sysChoice(id) : hmiModel("getChoiceModel", id);
            if (m != null) {
                call(m, "setValue", new Class[] {Integer.TYPE}, new Object[] {new Integer(value)});
            }
        } catch (Throwable t) {
            note(new StringBuffer(32).append("model ").append(id).append(" not set: ").toString(), t);
        }
    }

    private static void setLabel(int id, String text) {
        try {
            Object m = hmiModel("getLabelModel", id);
            if (m != null) {
                call(m, "setText", new Class[] {Class.forName("java.lang.String")}, new Object[] {text});
            }
        } catch (Throwable t) {
            note(new StringBuffer(32).append("label ").append(id).append(" not set: ").toString(), t);
        }
    }

    /* ---- reflection --------------------------------------------------------- */

    static Object call(Object target, String name) throws Exception {
        return call(target, name, NONE, NO_ARGS);
    }

    static Object call(Object target, String name, Class[] types, Object[] args) throws Exception {
        Method m = method(target.getClass(), name, types);
        if (m == null) {
            throw new NoSuchMethodException(name);
        }
        return m.invoke(target, args);
    }

    /* Public methods first (an interface method on a non-public class), then
     * declared ones up the class chain. */
    static Method method(Class c, String name, Class[] types) {
        try {
            Method m = c.getMethod(name, types);
            m.setAccessible(true);
            return m;
        } catch (Throwable e) {
            // declared below
        }
        for (; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, types);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException e) {
                // try the superclass
            }
        }
        return null;
    }

    static Field field(Class c, String name) {
        for (; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                // try the superclass
            }
        }
        return null;
    }

    static int intOf(Object o) {
        return o instanceof Integer ? ((Integer) o).intValue() : -1;
    }

    /* ---- settings ------------------------------------------------------------ */

    private static void reload() {
        File f = new File(CONF);
        long stamp = f.exists() ? f.lastModified() ^ f.length() : 0;
        if (stamp == confStamp) {
            return;
        }
        confStamp = stamp;
        int m = OFF_MODE;
        FileInputStream in = null;
        try {
            if (f.exists()) {
                in = new FileInputStream(f);
                byte[] b = new byte[(int) Math.min(f.length(), 262144L)];
                int n = 0;
                while (n < b.length) {
                    int r = in.read(b, n, b.length - n);
                    if (r <= 0) break;
                    n += r;
                }
                String text = new String(b, 0, n);
                int pos = 0;
                while (pos < text.length()) {
                    int end = pos;
                    while (end < text.length() && text.charAt(end) != '\n') end++;
                    String line = text.substring(pos, end).trim();
                    pos = end + 1;
                    if (line.startsWith(KEY)) { // the first active line counts
                        String v = line.substring(KEY.length()).trim();
                        m = v.equals("1") ? ON_MODE : v.equals("log") ? LOG_MODE : OFF_MODE;
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            note("settings unreadable, CarPlay calls off: ", t);
            m = OFF_MODE;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
        if (m != mode) {
            mode = m;
            log(m == ON_MODE ? "CarPlay calls on the cockpit: on" : m == LOG_MODE ? "CarPlay calls: log only" : "CarPlay calls: off");
        }
    }

    /* ---- log ------------------------------------------------------------------ */

    static void log(String what) {
        FileOutputStream out = null;
        try {
            File f = new File(LOG);
            if (f.length() >= LOG_MAX) {
                return; // full: keep the first part, which has the setup lines
            }
            out = new FileOutputStream(LOG, true);
            out.write(new StringBuffer(what.length() + 16).append(System.currentTimeMillis()).append(' ')
                    .append(what).append('\n').toString().getBytes());
        } catch (Throwable ignored) {
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    static void note(String what, Throwable t) {
        Throwable c = t;
        if (t instanceof java.lang.reflect.InvocationTargetException) {
            Throwable x = ((java.lang.reflect.InvocationTargetException) t).getTargetException();
            if (x != null) {
                c = x;
            }
        }
        log(new StringBuffer(what).append(String.valueOf(c)).toString());
    }
}
