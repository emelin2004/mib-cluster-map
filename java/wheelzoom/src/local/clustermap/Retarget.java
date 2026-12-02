package local.clustermap;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Where eight transitions of the cockpit phone state machine
 * (CombiD4STPhoneSMM, K3663 lsd.jxe) lead while a CarPlay call is shown.
 *
 * A guarded transition has one target per guard; the state machine takes
 * the target of the first guard that holds (AbstractStateMachine.
 * determineTrgtState), and each of these ends with a guard that always
 * holds. The guards are not touched: only the targets of the guards that
 * would lead away from the call screens are set to the call screens' target,
 * in a copy of the transition's target list that replaces the stock one in
 * AbstractSMM.transTrgtStateList (and transTrgtFlagList) until the call ends.
 * getTransition builds each transition from these lists every time.
 *
 *   312, 313, 382  phone tab root: [0] 1122==1 (CarPlay) -> not connected,
 *                  [1] no BT phone, [2] 245==1 -> phone screens, [3] else.
 *                  All to [2].
 *   255, 258, 268  [0] 30475==1 SOS (kept), [1..9] 57 == 0..8 (BT phone
 *                  state), [10] else. All but [0] to [6] (57 == 5, a call).
 *   248            [0] 30471==2 -> call screens, [1] SOS (kept), [2] else. [2] to [0].
 *   242            [0] 30481==1 -> response-and-hold screen, [1] else -> Accept /
 *                  Decline. [0] to [1].
 * The same results the CPKOMBICALL mod forced in checkGuard, without changing
 * a stock class. Nothing is changed unless all eight lists have the stock
 * lengths.
 */
final class Retarget {
    /* {transition, guards, wanted index, kept index or -1} */
    static final int[][] RULES = {
        {312, 4, 2, -1}, {313, 4, 2, -1}, {382, 4, 2, -1},
        {255, 11, 6, 0}, {258, 11, 6, 0}, {268, 11, 6, 0},
        {248, 3, 0, 1},
        {242, 2, 1, -1},
    };

    final Object smm;
    private final int[][] states, flags;
    private final int[] index;
    private final int[][] oldStates, oldFlags;

    private Retarget(Object smm, int[][] states, int[][] flags, int[] index) {
        this.smm = smm;
        this.states = states;
        this.flags = flags;
        this.index = index;
        this.oldStates = new int[index.length][];
        this.oldFlags = new int[index.length][];
    }

    /** The list with every entry but the kept one pointing where the wanted one does. */
    static int[] retargeted(int[] list, int wanted, int kept) {
        int[] r = new int[list.length];
        for (int i = 0; i < list.length; i++) {
            r[i] = i == kept ? list[i] : list[wanted];
        }
        return r;
    }

    /* The lists' layout as written for, or null with the reason logged. */
    static String check(int[][] states, int[][] flags, int[] index) {
        for (int i = 0; i < RULES.length; i++) {
            int n = RULES[i][1], x = index[i];
            if (x < 0 || x >= states.length || states[x] == null || states[x].length != n) {
                return new StringBuffer(48).append("transition ").append(RULES[i][0]).append(" has not ").append(n)
                        .append(" targets").toString();
            }
            if (flags != null && x < flags.length && flags[x] != null && flags[x].length != n) {
                return new StringBuffer(48).append("transition ").append(RULES[i][0]).append(" has odd target flags").toString();
            }
        }
        return null;
    }

    /** Applied on the phone state machine, or null (nothing changed). */
    static Retarget apply(Object smm) {
        try {
            Field fs = CarPlayCalls.field(smm.getClass(), "transTrgtStateList");
            Field ff = CarPlayCalls.field(smm.getClass(), "transTrgtFlagList");
            Method idx = CarPlayCalls.method(smm.getClass(), "id2ArrayIdx", new Class[] {Integer.TYPE});
            if (fs == null || ff == null || idx == null) {
                CarPlayCalls.log("phone state machine: not the one this was written for, phone tab left stock");
                return null;
            }
            int[][] states = (int[][]) fs.get(smm);
            int[][] flags = (int[][]) ff.get(smm);
            int[] index = new int[RULES.length];
            for (int i = 0; i < RULES.length; i++) {
                index[i] = CarPlayCalls.intOf(idx.invoke(smm, new Object[] {new Integer(RULES[i][0])}));
            }
            String bad = states == null ? "no target lists" : check(states, flags, index);
            if (bad != null) {
                CarPlayCalls.log(new StringBuffer(96).append("phone state machine: ").append(bad)
                        .append(", phone tab left stock").toString());
                return null;
            }
            Retarget r = new Retarget(smm, states, flags, index);
            for (int i = 0; i < RULES.length; i++) {
                int x = index[i];
                r.oldStates[i] = states[x];
                states[x] = retargeted(states[x], RULES[i][2], RULES[i][3]);
                if (flags != null && x < flags.length && flags[x] != null) {
                    r.oldFlags[i] = flags[x];
                    flags[x] = retargeted(flags[x], RULES[i][2], RULES[i][3]);
                }
            }
            CarPlayCalls.log("phone state machine: call screens for the CarPlay call");
            return r;
        } catch (Throwable t) {
            CarPlayCalls.note("phone state machine not changed: ", t);
            return null;
        }
    }

    /** The stock lists back. */
    void restore() {
        for (int i = 0; i < this.index.length; i++) {
            int x = this.index[i];
            if (this.oldFlags[i] != null) {
                this.flags[x] = this.oldFlags[i];
            }
            if (this.oldStates[i] != null) {
                this.states[x] = this.oldStates[i];
            }
        }
        CarPlayCalls.log("phone state machine: stock targets back");
    }
}
