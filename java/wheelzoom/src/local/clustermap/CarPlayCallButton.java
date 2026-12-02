package local.clustermap;

import de.audi.atip.hmi.model.ButtonListener;

/**
 * In front of the stock listener of a cockpit phone button model: 30007
 * Accept, 30179 Hang up, 30520 microphone off, 30517 microphone on. With no
 * CarPlay call on the cockpit, every event goes to the stock listener
 * unchanged (Bluetooth calls work as before). During a CarPlay call the
 * event is kept from the stock phone app, which has no call to act on:
 * Accept (only while ringing) and Hang up go to the iPhone, the microphone
 * ones to the unit's microphone processing. Acted on at keyTyped, the event
 * the stock phone buttons use.
 */
final class CarPlayCallButton implements ButtonListener {
    static final int ACCEPT = 0, HANGUP = 1, MUTE = 2, UNMUTE = 3;

    private final int id;
    private final int kind;
    private final ButtonListener stock;

    CarPlayCallButton(int id, int kind, ButtonListener stock) {
        this.id = id;
        this.kind = kind;
        this.stock = stock;
    }

    private boolean ours() {
        int k = CarPlayCalls.shown;
        if (k == CarPlayCalls.K_NONE || !CarPlayCalls.active()) {
            return false;
        }
        return this.kind != ACCEPT || k == CarPlayCalls.K_INCOMING;
    }

    public void keyPressed(int model, int a, int b) {
        if (!ours() && this.stock != null) {
            this.stock.keyPressed(model, a, b);
        }
    }

    public void keyReleased(int model, int a, int b) {
        if (!ours() && this.stock != null) {
            this.stock.keyReleased(model, a, b);
        }
    }

    public void keyTyped(int model, int a, int b) {
        if (!ours()) {
            if (this.stock != null) {
                this.stock.keyTyped(model, a, b);
            }
            return;
        }
        CarPlayCalls.log(new StringBuffer(48).append("cockpit button ").append(this.id).append(" during a CarPlay call").toString());
        switch (this.kind) {
            case ACCEPT:
                CarPlayCalls.send(CarPlayCalls.KEY_ACCEPT);
                break;
            case HANGUP:
                CarPlayCalls.send(CarPlayCalls.KEY_END);
                break;
            case MUTE:
                CarPlayCalls.mute(true);
                break;
            default:
                CarPlayCalls.mute(false);
                break;
        }
    }
}
