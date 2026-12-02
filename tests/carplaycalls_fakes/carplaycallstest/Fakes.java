package carplaycallstest;

import java.util.Hashtable;
import java.util.Vector;

import de.audi.atip.hmi.model.ButtonListener;
import org.dsi.ifc.base.DSIListener;
import org.osgi.framework.ServiceReference;

/* A fake framework: OSGi services, HMI models and the CarPlay DSI, each
 * recording what is done to it in Fakes.calls. */
public final class Fakes {
    public static final Vector calls = new Vector();

    static void rec(String s) {
        calls.addElement(s);
    }

    public static final class Ref implements ServiceReference {
        final Object service;

        Ref(Object s) {
            service = s;
        }
    }

    public static final class Framework {
        public final BundleContext bc = new BundleContext();
        public final Hmi hmi = new Hmi();
        public final SysApp sys = new SysApp();

        public BundleContext getBundleCxt() { return bc; }
        public Hmi getHmiServiceApp() { return hmi; }
        public SysApp getSysApp() { return sys; }
    }

    public static final class BundleContext {
        public final Hashtable services = new Hashtable();

        public ServiceReference getServiceReference(String name) {
            Object s = services.get(name);
            return s == null ? null : new Ref(s);
        }

        public ServiceReference[] getServiceReferences(String name, String filter) {
            Object s = services.get(name);
            return s == null ? null : new ServiceReference[] {new Ref(s)};
        }

        public Object getService(ServiceReference r) {
            return ((Ref) r).service;
        }
    }

    public static final class Carplay {
        public DSIListener listener;

        public void setNotification(int[] attrs, DSIListener l) {
            listener = l;
            rec("dsi subscribe " + attrs[0]);
        }

        public void postButtonEvent(int key, int state) {
            rec("key " + key + " " + state);
        }
    }

    public static final class Combi {
        public void updateCallStatus(int v, int type) { rec("cluster call " + v + " " + type); }
        public void updateMicMuteState(int v) { rec("cluster mute " + v); }
    }

    public static final class Audio {
        public void setSSEMicMuteState(int v) { rec("sse mute " + v); }
    }

    public static final class Label {
        final int id;
        public String text = "";
        Label(int id) { this.id = id; }
        public void setText(String t) { text = t; rec("label " + id + " '" + t + "'"); }
        public String getText() { return text; }
    }

    public static final class Choice {
        final int id;
        public int value;
        Choice(int id, int v) { this.id = id; value = v; }
        public void setValue(int v) { value = v; rec("choice " + id + " " + v); }
        public int getValue() { return value; }
    }

    /* As the stock ButtonModel: the listener in a private field. */
    public static final class Button {
        private ButtonListener buttonListener;
        Button(ButtonListener l) { buttonListener = l; }
        public void setButtonListener(ButtonListener l) { buttonListener = l; }
        public void type() { buttonListener.keyTyped(0, 20, 1); }
    }

    public static final class StockButton implements ButtonListener {
        final int id;
        StockButton(int id) { this.id = id; }
        public void keyPressed(int m, int a, int b) { rec("stock " + id + " pressed"); }
        public void keyReleased(int m, int a, int b) { rec("stock " + id + " released"); }
        public void keyTyped(int m, int a, int b) { rec("stock " + id + " typed"); }
    }

    public static final class Hmi {
        public final Hashtable models = new Hashtable();

        Object model(int id) {
            Object m = models.get(String.valueOf(id));
            if (m == null) {
                m = id >= 30000 && id != 30472 && id != 30007 && id != 30179 && id != 30520 && id != 30517
                        ? (Object) new Label(id) : id == 30472 ? (Object) new Choice(id, 0) : (Object) new Button(new StockButton(id));
                models.put(String.valueOf(id), m);
            }
            return m;
        }

        public Button getButtonModel(int id) { return (Button) model(id); }
        public Label getLabelModel(int id) { return (Label) model(id); }
        public Choice getChoiceModel(int id) { return (Choice) model(id); }
    }

    public static final class SysApp {
        public final Choice callState = new Choice(102, 0);
        public final Choice smartphone = new Choice(1122, 1);

        public Choice getChoiceModelApp(int id) {
            return id == 102 ? callState : id == 1122 ? smartphone : null;
        }
    }
}
